package dev.coda.wear.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.Text
import dev.coda.wear.R
import dev.coda.wear.sync.RotaryVolumeAccumulator
import dev.coda.wear.sync.WearPlaybackState
import kotlinx.coroutines.delay

@Composable
fun NowPlayingScreen(
    state: WearPlaybackState,
    artworkBytes: ByteArray?,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onToggleFavourite: () -> Unit,
    onVolumeDelta: (Int) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val rotaryAccumulator = remember { RotaryVolumeAccumulator() }
    var volumeBadgeText by remember { mutableStateOf<String?>(null) }
    var volumeBadgeTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    LaunchedEffect(volumeBadgeTick) {
        if (volumeBadgeTick > 0) {
            delay(1100L)
            volumeBadgeText = null
        }
    }

    val decodedArt = remember(artworkBytes) {
        artworkBytes?.let { bytes ->
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TokyoStormColors.OledBase)
            .onRotaryScrollEvent { event ->
                // Clockwise crown rotation on Pixel Watch produces positive verticalScrollPixels -> volume up.
                val steps = rotaryAccumulator.onScroll(event.verticalScrollPixels)
                if (steps != 0) {
                    onVolumeDelta(steps)
                    volumeBadgeText = if (steps > 0) "Vol +" else "Vol −"
                    volumeBadgeTick += 1
                }
                true
            }
            .focusRequester(focusRequester)
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        // Thin 2dp circular bezel ring: cyan->blue gradient when playing, muted Storm slate when paused/idle.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 2.dp.toPx()
            val radius = (size.minDimension - strokePx) / 2f
            val brush = if (state.isPlaying) {
                Brush.linearGradient(
                    colors = listOf(TokyoStormColors.RingCyan, TokyoStormColors.RingBlue),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height),
                )
            } else {
                SolidColor(TokyoStormColors.RingIdle)
            }
            drawCircle(
                brush = brush,
                radius = radius,
                center = center,
                style = Stroke(width = strokePx),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top: Album art thumbnail or CodaPulse note+pulse brand fallback
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(TokyoStormColors.SurfaceElevated)
                    .border(
                        width = 1.dp,
                        color = if (state.isPlaying) TokyoStormColors.RingBlue.copy(alpha = 0.45f)
                        else TokyoStormColors.RingIdle.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(12.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (decodedArt != null && state.hasTrack) {
                    Image(
                        bitmap = decodedArt,
                        contentDescription = stringResource(R.string.cd_album_art),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.ic_coda),
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp),
                    )
                }
            }

            // Middle: Track title + artist (or clean idle state)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val primaryText = if (state.hasTrack && state.title.isNotBlank()) {
                    state.title
                } else {
                    stringResource(R.string.idle_title)
                }
                val secondaryText = if (state.hasTrack) {
                    state.artist.ifBlank { state.album }
                } else {
                    stringResource(R.string.idle_subtitle)
                }

                Text(
                    text = primaryText,
                    color = TokyoStormColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp)
                        .basicMarquee(iterations = Int.MAX_VALUE),
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = secondaryText,
                    color = TokyoStormColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                )
            }

            // Controls: Prev, large tactile Play/Pause, Next
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Previous
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(TokyoStormColors.SurfaceElevated)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.cd_previous),
                            onClick = onPrevious,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = stringResource(R.string.cd_previous),
                        tint = TokyoStormColors.TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                // Large tactile Play/Pause (#7aa2f7 fill with #1a1b26 icon)
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(TokyoStormColors.RingBlue)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(if (state.isPlaying) R.string.cd_pause else R.string.cd_play),
                            onClick = onPlayPause,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = stringResource(if (state.isPlaying) R.string.cd_pause else R.string.cd_play),
                        tint = TokyoStormColors.OledBase,
                        modifier = Modifier.size(28.dp),
                    )
                }

                // Next
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(TokyoStormColors.SurfaceElevated)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.cd_next),
                            onClick = onNext,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = stringResource(R.string.cd_next),
                        tint = TokyoStormColors.TextPrimary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Bottom: Compact Heart / Favourite button
            val canFavourite = state.hasTrack && state.albumId.isNotBlank()
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .alpha(if (canFavourite) 1f else 0.35f)
                    .clickable(
                        enabled = canFavourite,
                        role = Role.Button,
                        onClickLabel = stringResource(if (state.isFavourite) R.string.cd_unfavourite else R.string.cd_favourite),
                        onClick = onToggleFavourite,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (state.isFavourite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = stringResource(if (state.isFavourite) R.string.cd_unfavourite else R.string.cd_favourite),
                    tint = if (state.isFavourite) TokyoStormColors.HeartActive else TokyoStormColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // Transient rotary volume indicator pill
        AnimatedVisibility(
            visible = volumeBadgeText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(TokyoStormColors.SurfaceElevated.copy(alpha = 0.92f))
                    .border(1.dp, TokyoStormColors.RingCyan.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = volumeBadgeText.orEmpty(),
                    color = TokyoStormColors.RingCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
