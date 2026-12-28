package dev.coda.wear.tile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.degrees
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.TypeBuilders.FloatProp
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import dev.coda.wear.R
import dev.coda.wear.WearMainActivity
import dev.coda.wear.sync.WearCommandClient
import dev.coda.wear.sync.WearPlaybackState
import dev.coda.wear.sync.WearStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future
import java.nio.ByteBuffer

/**
 * CodaPulse Now Playing Tile for Wear OS, mirroring [dev.coda.wear.ui.NowPlayingScreen]:
 * - Deep #1A1B26 OLED base with 2dp circular bezel ring (#7DCFFF -> #7AA2F7 playing gradient, #414868 idle)
 * - Rounded album art thumbnail (falling back to the CodaPulse note+pulse mark)
 * - Crisp track title + artist (tapping opens the watch app)
 * - Symmetrical Prev / Play-Pause / Next row + compact Heart toggle underneath
 */
class NowPlayingTileService : TileService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var commandClient: WearCommandClient

    override fun onCreate() {
        super.onCreate()
        commandClient = WearCommandClient(this)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        serviceScope.future {
            var state = WearStateStore.load(applicationContext)
            when (requestParams.currentState.lastClickableId) {
                CLICK_PLAY_PAUSE -> {
                    commandClient.sendPlayPause()
                    if (state.hasTrack) {
                        state = state.copy(isPlaying = !state.isPlaying)
                    }
                }
                CLICK_NEXT -> commandClient.sendNext()
                CLICK_PREV -> commandClient.sendPrevious()
                CLICK_TOGGLE_FAVOURITE -> {
                    if (state.hasTrack && state.albumId.isNotBlank()) {
                        commandClient.sendToggleFavourite()
                        state = state.copy(isFavourite = !state.isFavourite)
                    }
                }
                else -> {
                    commandClient.pullLatestState()
                    state = WearStateStore.state.value
                }
            }

            val artBytes = WearStateStore.artworkBytes.value
            val hasArt = state.hasTrack && artBytes != null && artBytes.isNotEmpty()
            val resVersion = resourcesVersionFor(state, artBytes)

            val root = buildTileLayout(state, hasArt)
            val timeline = TimelineBuilders.Timeline.Builder()
                .addTimelineEntry(
                    TimelineBuilders.TimelineEntry.Builder()
                        .setLayout(LayoutElementBuilders.Layout.Builder().setRoot(root).build())
                        .build()
                )
                .build()

            TileBuilders.Tile.Builder()
                .setResourcesVersion(resVersion)
                .setTileTimeline(timeline)
                .build()
        }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> = serviceScope.future {
        val state = WearStateStore.load(applicationContext)
        val artBytes = WearStateStore.artworkBytes.value
        val builder = ResourceBuilders.Resources.Builder()
            .setVersion(requestParams.version.ifBlank { resourcesVersionFor(state, artBytes) })
            .addAndroidDrawable(RES_BRAND, R.drawable.ic_coda)
            .addAndroidDrawable(RES_PLAY, R.drawable.ic_tile_play)
            .addAndroidDrawable(RES_PAUSE, R.drawable.ic_tile_pause)
            .addAndroidDrawable(RES_NEXT, R.drawable.ic_tile_next)
            .addAndroidDrawable(RES_PREV, R.drawable.ic_tile_prev)
            .addAndroidDrawable(RES_HEART_FILLED, R.drawable.ic_tile_heart_filled)
            .addAndroidDrawable(RES_HEART_OUTLINE, R.drawable.ic_tile_heart_outline)

        if (state.hasTrack && artBytes != null && artBytes.isNotEmpty()) {
            buildRoundedCoverResource(artBytes)?.let { inlineArt ->
                builder.addIdToImageMapping(
                    RES_ALBUM_ART,
                    ResourceBuilders.ImageResource.Builder()
                        .setInlineResource(inlineArt)
                        .build()
                )
            }
        }

        builder.build()
    }

    private fun ResourceBuilders.Resources.Builder.addAndroidDrawable(
        id: String,
        resId: Int,
    ): ResourceBuilders.Resources.Builder = addIdToImageMapping(
        id,
        ResourceBuilders.ImageResource.Builder()
            .setAndroidResourceByResId(
                ResourceBuilders.AndroidImageResourceByResId.Builder()
                    .setResourceId(resId)
                    .build()
            )
            .build()
    )

    private fun buildRoundedCoverResource(rawBytes: ByteArray): ResourceBuilders.InlineImageResource? {
        val decoded = runCatching { BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) }.getOrNull()
            ?: return null
        val size = ART_BITMAP_PX
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(output)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val rect = RectF(0f, 0f, size.toFloat(), size.toFloat())
            val radius = size * 0.24f // Matches 12dp corner radius on 50dp thumbnail.
            canvas.drawRoundRect(rect, radius, radius, paint)

            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            // Center-crop source into square target.
            val srcSize = minOf(decoded.width, decoded.height)
            val srcLeft = (decoded.width - srcSize) / 2
            val srcTop = (decoded.height - srcSize) / 2
            val srcRect = Rect(srcLeft, srcTop, srcLeft + srcSize, srcTop + srcSize)
            val dstRect = Rect(0, 0, size, size)
            canvas.drawBitmap(decoded, srcRect, dstRect, paint)

            val buffer = ByteBuffer.allocate(output.byteCount)
            output.copyPixelsToBuffer(buffer)
            return ResourceBuilders.InlineImageResource.Builder()
                .setWidthPx(size)
                .setHeightPx(size)
                .setFormat(ResourceBuilders.IMAGE_FORMAT_ARGB_8888)
                .setData(buffer.array())
                .build()
        } finally {
            decoded.recycle()
            output.recycle()
        }
    }

    private fun buildTileLayout(state: WearPlaybackState, hasArt: Boolean): LayoutElementBuilders.LayoutElement {
        val launchAppClickable = ModifiersBuilders.Clickable.Builder()
            .setId(CLICK_OPEN_APP)
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(packageName)
                            .setClassName(WearMainActivity::class.java.name)
                            .build()
                    )
                    .build()
            )
            .build()

        val arcLineBuilder = LayoutElementBuilders.ArcLine.Builder()
            .setLength(degrees(360f))
            .setThickness(dp(2f))
        if (state.isPlaying) {
            arcLineBuilder.setBrush(
                ColorBuilders.SweepGradient.Builder(
                    ColorBuilders.ColorStop.Builder(argb(COLOR_RING_CYAN), FloatProp.Builder(0f).build()).build(),
                    ColorBuilders.ColorStop.Builder(argb(COLOR_RING_BLUE), FloatProp.Builder(0.5f).build()).build(),
                    ColorBuilders.ColorStop.Builder(argb(COLOR_RING_CYAN), FloatProp.Builder(1f).build()).build(),
                ).build()
            )
        } else {
            arcLineBuilder.setColor(argb(COLOR_RING_IDLE))
        }

        val bezelRing = LayoutElementBuilders.Arc.Builder()
            .setAnchorAngle(degrees(0f))
            .addContent(arcLineBuilder.build())
            .build()

        val content = if (state.hasTrack) {
            buildActiveContent(state, hasArt, launchAppClickable)
        } else {
            buildIdleContent(launchAppClickable)
        }

        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(COLOR_OLED_BASE))
                            .build()
                    )
                    .build()
            )
            .addContent(bezelRing)
            .addContent(content)
            .build()
    }

    private fun buildActiveContent(
        state: WearPlaybackState,
        hasArt: Boolean,
        launchAppClickable: ModifiersBuilders.Clickable,
    ): LayoutElementBuilders.LayoutElement {
        val artBorderColor = if (state.isPlaying) COLOR_ART_BORDER_PLAYING else COLOR_ART_BORDER_IDLE
        val thumbnailBox = LayoutElementBuilders.Box.Builder()
            .setWidth(dp(48f))
            .setHeight(dp(48f))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(COLOR_SURFACE))
                            .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(12f)).build())
                            .build()
                    )
                    .setBorder(
                        ModifiersBuilders.Border.Builder()
                            .setWidth(dp(1f))
                            .setColor(argb(artBorderColor))
                            .build()
                    )
                    .build()
            )
            .addContent(
                if (hasArt) {
                    LayoutElementBuilders.Image.Builder()
                        .setResourceId(RES_ALBUM_ART)
                        .setWidth(dp(46f))
                        .setHeight(dp(46f))
                        .setContentScaleMode(LayoutElementBuilders.CONTENT_SCALE_MODE_CROP)
                        .build()
                } else {
                    LayoutElementBuilders.Image.Builder()
                        .setResourceId(RES_BRAND)
                        .setWidth(dp(38f))
                        .setHeight(dp(38f))
                        .setContentScaleMode(LayoutElementBuilders.CONTENT_SCALE_MODE_FIT)
                        .build()
                }
            )
            .build()

        val header = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(launchAppClickable)
                    .setPadding(
                        ModifiersBuilders.Padding.Builder()
                            .setStart(dp(20f))
                            .setEnd(dp(20f))
                            .build()
                    )
                    .build()
            )
            .addContent(thumbnailBox)
            .addContent(spacer(5f))
            .addContent(
                LayoutElementBuilders.Text.Builder()
                    .setText(state.title.ifBlank { getString(R.string.idle_title) })
                    .setMaxLines(1)
                    .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END)
                    .setFontStyle(
                        LayoutElementBuilders.FontStyle.Builder()
                            .setSize(sp(14f))
                            .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                            .setColor(argb(COLOR_TEXT_PRIMARY))
                            .build()
                    )
                    .build()
            )
            .addContent(spacer(1f))
            .addContent(
                LayoutElementBuilders.Text.Builder()
                    .setText(state.artist.ifBlank { state.album })
                    .setMaxLines(1)
                    .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END)
                    .setFontStyle(
                        LayoutElementBuilders.FontStyle.Builder()
                            .setSize(sp(11f))
                            .setColor(argb(COLOR_TEXT_SECONDARY))
                            .build()
                    )
                    .build()
            )
            .build()

        val prevButton = circleActionButton(
            clickId = CLICK_PREV,
            iconResId = RES_PREV,
            sizeDp = 34f,
            iconDp = 18f,
            bgColor = COLOR_SURFACE,
            tintColor = COLOR_TEXT_PRIMARY,
        )

        val playPauseButton = circleActionButton(
            clickId = CLICK_PLAY_PAUSE,
            iconResId = if (state.isPlaying) RES_PAUSE else RES_PLAY,
            sizeDp = 46f,
            iconDp = 24f,
            bgColor = COLOR_RING_BLUE,
            tintColor = COLOR_OLED_BASE,
        )

        val nextButton = circleActionButton(
            clickId = CLICK_NEXT,
            iconResId = RES_NEXT,
            sizeDp = 34f,
            iconDp = 18f,
            bgColor = COLOR_SURFACE,
            tintColor = COLOR_TEXT_PRIMARY,
        )

        val controlsRow = LayoutElementBuilders.Row.Builder()
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(prevButton)
            .addContent(hSpacer(10f))
            .addContent(playPauseButton)
            .addContent(hSpacer(10f))
            .addContent(nextButton)
            .build()

        val canFavourite = state.albumId.isNotBlank()
        val heartTint = when {
            !canFavourite -> COLOR_HEART_DISABLED
            state.isFavourite -> COLOR_HEART_ACTIVE
            else -> COLOR_TEXT_SECONDARY
        }
        val heartModifiers = ModifiersBuilders.Modifiers.Builder().apply {
            if (canFavourite) {
                setClickable(
                    ModifiersBuilders.Clickable.Builder()
                        .setId(CLICK_TOGGLE_FAVOURITE)
                        .setOnClick(ActionBuilders.LoadAction.Builder().build())
                        .build()
                )
            }
        }.build()

        val heartButton = LayoutElementBuilders.Box.Builder()
            .setWidth(dp(28f))
            .setHeight(dp(28f))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(heartModifiers)
            .addContent(
                LayoutElementBuilders.Image.Builder()
                    .setResourceId(if (state.isFavourite) RES_HEART_FILLED else RES_HEART_OUTLINE)
                    .setWidth(dp(17f))
                    .setHeight(dp(17f))
                    .setColorFilter(
                        LayoutElementBuilders.ColorFilter.Builder()
                            .setTint(argb(heartTint))
                            .build()
                    )
                    .build()
            )
            .build()

        return LayoutElementBuilders.Column.Builder()
            .setWidth(expand())
            .setHeight(wrap())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .addContent(header)
            .addContent(spacer(6f))
            .addContent(controlsRow)
            .addContent(spacer(4f))
            .addContent(heartButton)
            .build()
    }

    private fun buildIdleContent(
        launchAppClickable: ModifiersBuilders.Clickable,
    ): LayoutElementBuilders.LayoutElement = LayoutElementBuilders.Column.Builder()
        .setWidth(expand())
        .setHeight(expand())
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setClickable(launchAppClickable)
                .setPadding(
                    ModifiersBuilders.Padding.Builder()
                        .setTop(dp(40f))
                        .setStart(dp(20f))
                        .setEnd(dp(20f))
                        .build()
                )
                .build()
        )
        .addContent(
            LayoutElementBuilders.Box.Builder()
                .setWidth(dp(56f))
                .setHeight(dp(56f))
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                .setModifiers(
                    ModifiersBuilders.Modifiers.Builder()
                        .setBackground(
                            ModifiersBuilders.Background.Builder()
                                .setColor(argb(COLOR_SURFACE))
                                .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(14f)).build())
                                .build()
                        )
                        .setBorder(
                            ModifiersBuilders.Border.Builder()
                                .setWidth(dp(1f))
                                .setColor(argb(COLOR_ART_BORDER_IDLE))
                                .build()
                        )
                        .build()
                )
                .addContent(
                    LayoutElementBuilders.Image.Builder()
                        .setResourceId(RES_BRAND)
                        .setWidth(dp(44f))
                        .setHeight(dp(44f))
                        .build()
                )
                .build()
        )
        .addContent(spacer(10f))
        .addContent(
            LayoutElementBuilders.Text.Builder()
                .setText(getString(R.string.idle_title))
                .setMaxLines(1)
                .setFontStyle(
                    LayoutElementBuilders.FontStyle.Builder()
                        .setSize(sp(15f))
                        .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                        .setColor(argb(COLOR_TEXT_PRIMARY))
                        .build()
                )
                .build()
        )
        .addContent(spacer(3f))
        .addContent(
            LayoutElementBuilders.Text.Builder()
                .setText(getString(R.string.idle_subtitle))
                .setMaxLines(1)
                .setFontStyle(
                    LayoutElementBuilders.FontStyle.Builder()
                        .setSize(sp(12f))
                        .setColor(argb(COLOR_TEXT_SECONDARY))
                        .build()
                )
                .build()
        )
        .build()

    private fun circleActionButton(
        clickId: String,
        iconResId: String,
        sizeDp: Float,
        iconDp: Float,
        bgColor: Int,
        tintColor: Int,
    ): LayoutElementBuilders.LayoutElement = LayoutElementBuilders.Box.Builder()
        .setWidth(dp(sizeDp))
        .setHeight(dp(sizeDp))
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setBackground(
                    ModifiersBuilders.Background.Builder()
                        .setColor(argb(bgColor))
                        .setCorner(
                            ModifiersBuilders.Corner.Builder()
                                .setRadius(dp(sizeDp / 2f))
                                .build()
                        )
                        .build()
                )
                .setClickable(
                    ModifiersBuilders.Clickable.Builder()
                        .setId(clickId)
                        .setOnClick(ActionBuilders.LoadAction.Builder().build())
                        .build()
                )
                .build()
        )
        .addContent(
            LayoutElementBuilders.Image.Builder()
                .setResourceId(iconResId)
                .setWidth(dp(iconDp))
                .setHeight(dp(iconDp))
                .setColorFilter(
                    LayoutElementBuilders.ColorFilter.Builder()
                        .setTint(argb(tintColor))
                        .build()
                )
                .build()
        )
        .build()

    private fun spacer(heightDp: Float): LayoutElementBuilders.Spacer =
        LayoutElementBuilders.Spacer.Builder().setHeight(dp(heightDp)).build()

    private fun hSpacer(widthDp: Float): LayoutElementBuilders.Spacer =
        LayoutElementBuilders.Spacer.Builder().setWidth(dp(widthDp)).build()

    companion object {
        private const val ART_BITMAP_PX = 96

        private const val RES_BRAND = "res_brand"
        private const val RES_ALBUM_ART = "res_album_art"
        private const val RES_PLAY = "res_play"
        private const val RES_PAUSE = "res_pause"
        private const val RES_NEXT = "res_next"
        private const val RES_PREV = "res_prev"
        private const val RES_HEART_FILLED = "res_heart_filled"
        private const val RES_HEART_OUTLINE = "res_heart_outline"

        private const val CLICK_OPEN_APP = "click_open_app"
        private const val CLICK_PLAY_PAUSE = "click_play_pause"
        private const val CLICK_NEXT = "click_next"
        private const val CLICK_PREV = "click_prev"
        private const val CLICK_TOGGLE_FAVOURITE = "click_toggle_favourite"

        private const val COLOR_OLED_BASE = 0xFF1A1B26.toInt()
        private const val COLOR_SURFACE = 0xFF24283B.toInt()
        private const val COLOR_RING_CYAN = 0xFF7DCFFF.toInt()
        private const val COLOR_RING_BLUE = 0xFF7AA2F7.toInt()
        private const val COLOR_RING_IDLE = 0xFF414868.toInt()
        private const val COLOR_ART_BORDER_PLAYING = 0x737AA2F7
        private const val COLOR_ART_BORDER_IDLE = 0x99414868.toInt()
        private const val COLOR_TEXT_PRIMARY = 0xFFC0CAF5.toInt()
        private const val COLOR_TEXT_SECONDARY = 0xFFA9B1D6.toInt()
        private const val COLOR_HEART_ACTIVE = 0xFFF7768E.toInt()
        private const val COLOR_HEART_DISABLED = 0x59A9B1D6

        internal fun resourcesVersionFor(state: WearPlaybackState, artBytes: ByteArray?): String =
            if (state.hasTrack && artBytes != null && artBytes.isNotEmpty()) {
                "v2_${state.coverArtId}_${artBytes.size}"
            } else {
                "v2_no_art"
            }
    }
}
