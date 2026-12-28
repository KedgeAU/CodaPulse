package dev.coda.android.artwork

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import dev.coda.android.net.HttpClientFactory
import dev.coda.android.session.Session
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import androidx.compose.ui.graphics.graphicsLayer
import okhttp3.Request

/** Authenticated URLs are transient: neither cache ever uses them as a key. */
data class CoverArt(val id: String, val size: Int = 472)
object CoverArtKeyer {
    fun key(serverKey: String, art: CoverArt): String = "art:$serverKey:${art.id}:${art.size}"
    fun digest(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    /** The picture cache's account key (server + user), shared with the kept-cover store's copies. */
    fun account(serverUrl: String, username: String): String = digest("$serverUrl|$username")
    fun pictureFile(directory: File, account: String, art: CoverArt): File = File(directory, digest(key(account, art)))
}
class CoverArtFetcher internal constructor(
    context: Context,
    private val session: Session,
    /** Decodes the bytes fetched for a cover requested at the given edge (px). */
    private val decode: (ByteArray, Int) -> android.graphics.Bitmap,
) {
    constructor(context: Context, session: Session) : this(context, session, ::decodeForEdge)

    companion object {
        /**
         * A server may ignore `size` and send the original (a 3000 px cover decoded in full is 36 MB, and a
         * home grid of them held 262 MB). Subsample by powers of two while the result stays at least [edge], so a
         * correctly sized cover decodes unchanged and an oversized one never decodes below the requested size.
         */
        internal fun decodeForEdge(data: ByteArray, edge: Int): android.graphics.Bitmap {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (edge > 0 && longest / (sample * 2) >= edge) sample *= 2
            return (BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: throw IOException("Artwork unavailable")).also { it.prepareToDraw() }
        }
    }
    private val directory by lazy { File(context.cacheDir, "artwork") }
    val serverKey = CoverArtKeyer.account(session.client.configuration.serverUrl, session.client.configuration.username)
    private val app = context.applicationContext as? dev.coda.android.CodaApp
    private val musicKey = session.accountKey
    /** This account's music cache, whose one cover store holds the kept covers (same lock, line and size total as their owners). */
    private fun kept(): dev.coda.core.cache.TrackCache? = app?.trackCache?.takeIf { it.directory.name == musicKey }
    private fun readImage(file: File): ByteArray? = runCatching { file.readBytes().takeIf(::isImage) }.getOrNull()
    private val lock = Mutex()
    private val generations = mutableMapOf<String, Long>()
    private val bitmaps = object : android.util.LruCache<String, android.graphics.Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap) = value.allocationByteCount
    }
    fun cached(art: CoverArt): android.graphics.Bitmap? = bitmaps.get(CoverArtKeyer.key(serverKey, art))
    private val changed = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val revision: kotlinx.coroutines.flow.StateFlow<Long> = changed
    suspend fun refresh(art: CoverArt) {
        // Prepare bytes and decoded pixels before publishing: the existing image stays throughout.
        val result = loadBytes(art, force = true)
        val data = result.data
        val bitmap = withContext(Dispatchers.Default) {
            decodeGate.withPermit {
                decode(data, art.size)
            }
        }
        lock.withLock {
            if ((generations[result.key] ?: 0) == result.generation) {
                bitmaps.put(result.key, bitmap)
                changed.value += 1
            }
        }
    }
    private data class Bytes(val key: String, val generation: Long, val data: ByteArray)
    /**
     * [exact]: only a copy of exactly this size, from the phone or the server, never a larger or smaller one (the
     * accent is always derived from the 472 copy, so it never depends on which other sizes happen to be stored).
     */
    suspend fun bytes(art: CoverArt, force: Boolean = false, exact: Boolean = false): ByteArray = loadBytes(art, force, exact).data
    /** Covers renewed because the server reports another stamp (accent and looks are derived again). */
    private val renewedCovers = kotlinx.coroutines.flow.MutableSharedFlow<CoverArt>(extraBufferCapacity = 16)
    val renewed: kotlinx.coroutines.flow.SharedFlow<CoverArt> = renewedCovers
    /** Moves when covers that failed may load now (back ONLINE with the screen on); [CoverImage] tries again. */
    val retries: kotlinx.coroutines.flow.StateFlow<Int> = app?.coverRetries?.ticks ?: kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Artwork fetches beyond the current and next cover wait for the screen (revalidation is one). */
    private fun screenOn() = app?.screenOn() ?: true
    /** On ART-1: a stale copy is revalidated only while the server answers; otherwise it is shown at once. */
    private fun online() = app?.reachability?.state?.value?.link?.let { it == dev.coda.core.connectivity.Reachability.Link.ONLINE } ?: true
    private suspend fun loadBytes(art: CoverArt, force: Boolean = false, exact: Boolean = false): Bytes = withContext(Dispatchers.IO) {
        dev.coda.android.diag.BatteryLog.count(dev.coda.android.diag.BatteryIds.ARTWORK_LOADS)
        val key = CoverArtKeyer.key(serverKey, art)
        val since = System.currentTimeMillis()
        val store = kept()?.covers
        // The server's coverArt id this session saw for the album (Navidrome `al-<id>_<stamp>`): kept next to the
        // copies, a different one means the cover changed on the server. Memory only, no database here.
        val stamp = session.client.serverCoverArt(art.id)
        var stale: ByteArray? = null
        val started = lock.withLock {
            if (force) generations[key] = (generations[key] ?: 0) + 1
            // Order: the store's exact size, the old picture cache's exact size (moved into the store), the store's
            // larger copy; then the network, then (failed) the store's smaller copy. Never a request from the store.
            if (!force) local(art.id, art.size, exact)?.let { found ->
                // Revalidation: a copy fetched under another stamp is fetched again (online, screen on); offline,
                // with the screen off or on failure it is still served.
                if (store?.stale(art.id, art.size, stamp) == true && screenOn() && online()) stale = found
                else return@withContext Bytes(key, generations[key] ?: 0, found)
            }
            generations[key] ?: 0
        }
        if (dev.coda.android.BuildConfig.DEBUG) android.util.Log.d("CodaArtwork", "network ${art.size}") // Trace: size only
        val call = HttpClientFactory.client.newCall(Request.Builder().url(session.client.coverArtUrl(art.id, art.size)).apply { if (force || stale != null) cacheControl(okhttp3.CacheControl.FORCE_NETWORK) }.build())
        val bytes = try { suspendCancellableCoroutine<ByteArray> { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) { continuation.resumeWith(Result.failure(IOException("Artwork unavailable"))) }
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    val result = runCatching { response.use {
                        if (!it.isSuccessful) throw IOException("Artwork unavailable")
                        it.body?.bytes() ?: throw IOException("Artwork unavailable")
                    } }
                    continuation.resumeWith(result)
                }
            })
        } } catch (e: IOException) {
            stale?.let { return@withContext Bytes(key, started, it) }
            // Offline: a 1440 request falls back to the stored 472 copy.
            if (!force && !exact) store?.fallback(art.id, art.size)?.let(::readImage)?.let { return@withContext Bytes(key, started, it) }
            throw e
        }
        coroutineContext.ensureActive()
        lock.withLock {
            if ((generations[key] ?: 0) != started) return@withContext Bytes(key, started, bytes)
            // A successful HTTP status can still contain a proxy/login/error page. Never poison the cache.
            if (!isImage(bytes)) throw IOException("Artwork unavailable")
            val cache = kept()
            // Every size fetched is kept as delivered in the durable store (songs give way, never the artwork).
            // A pull-to-refresh also drops the older sizes written before it began.
            val stored = cache != null && runCatching { if (force) cache.refreshCover(art.id, art.size, bytes, since, stamp) else cache.putCover(art.id, art.size, bytes, stamp) }.getOrDefault(false)
            // No music cache for this account yet (the first moments after sign-in), or Rex P2-1: the store refused it
            // (below Keep free space, nothing can give way): the old picture cache holds it, and local() moves it in later.
            val kept = stored || (cache?.retired != true && runCatching { writePicture(art, bytes) }.isSuccess)
            // Old disk reads made while this request was in flight must not publish after these bytes.
            generations[key] = started + 1
            // Renewed (accent and looks derived again) only once the new bytes are where the next load finds them.
            if (kept) stale?.let { old -> if (!old.contentEquals(bytes)) renewedCovers.tryEmit(art) }
            Bytes(key, started + 1, bytes)
        }
    }
    /** The old picture cache (`cacheDir/artwork`): written only while this account has no durable store yet. Under [lock]. */
    private fun writePicture(art: CoverArt, bytes: ByteArray) {
        directory.mkdirs()
        val file = CoverArtKeyer.pictureFile(directory, serverKey, art)
        val temp = File.createTempFile(file.name, ".tmp", directory)
        try { temp.writeBytes(bytes); check(temp.renameTo(file)) } finally { temp.delete() }
        var total = directory.listFiles().orEmpty().sumOf { it.length() }
        directory.listFiles().orEmpty().sortedBy { it.lastModified() }.forEach {
            if (total > 256L * 1024 * 1024) { total -= it.length(); it.delete() }
        }
    }
    /**
     * The copies on the phone for [id] at [size], in the order (store exact, old picture cache exact, store larger;
     * [exact]: no larger copy). An old picture-cache copy moves into the store without a download. Call under [lock].
     */
    private fun local(id: String, size: Int, exact: Boolean): ByteArray? {
        val file = CoverArtKeyer.pictureFile(directory, serverKey, CoverArt(id, size))
        val covers = kept()?.covers
        val picture = {
            if (!file.isFile) null else file.readBytes().let { cached ->
                if (isImage(cached)) cached.also { if (covers == null) file.setLastModified(System.currentTimeMillis()) else covers.adopt(id, size, file) }
                // Older builds could persist a 200 response containing an error page forever.
                else { file.delete(); null }
            }
        }
        if (covers == null) return picture()
        return covers.exact(id, size)?.let(::readImage) ?: picture() ?: if (exact) null else covers.larger(id, size)?.let(::readImage)
    }
    private fun isImage(bytes: ByteArray): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }

    /** Decoding is CPU-bound: two at a time keeps a fast flick through a large grid from starving the UI and render threads. */
    private val decodeGate = kotlinx.coroutines.sync.Semaphore(2)
    suspend fun bitmap(art: CoverArt): android.graphics.Bitmap = withContext(Dispatchers.Default) {
        val key = CoverArtKeyer.key(serverKey, art)
        while (true) {
            bitmaps.get(key)?.let { return@withContext it }
            val result = loadBytes(art)
            val bitmap = decodeGate.withPermit {
                decode(result.data, art.size)
            }
            val published = lock.withLock {
                if ((generations[key] ?: 0) != result.generation) false
                else { bitmaps.put(key, bitmap); true }
            }
            if (published) return@withContext bitmap
        }
        @Suppress("UNREACHABLE_CODE")
        error("Unreachable")
    }
}

/** The composed items on the page, including its lazy viewport and artist portraits. */
val LocalPageArtwork = staticCompositionLocalOf<MutableMap<CoverArt, Int>?> { null }

@Composable
fun CoverImage(fetcher: CoverArtFetcher, id: String?, modifier: Modifier = Modifier, size: Int = 472,
    alignment: androidx.compose.ui.Alignment = androidx.compose.ui.Alignment.Center,
    /** Drawn instead of the Coda logo when there is no id or the load failed (artists show their initials). */
    missing: (@Composable BoxScope.() -> Unit)? = null) {
    val page = LocalPageArtwork.current
    DisposableEffect(page, id, size) {
        val art = id?.let { CoverArt(it, size) }
        if (art != null && page != null) page[art] = (page[art] ?: 0) + 1
        onDispose { if (art != null && page != null) {
            val count = (page[art] ?: 1) - 1
            if (count == 0) page.remove(art) else page[art] = count
        } }
    }
    val revision by fetcher.revision.collectAsState()
    val cached = remember(fetcher, id, size, revision) { id?.let { fetcher.cached(CoverArt(it, size)) } }
    var failed by remember(fetcher, id, size) { mutableStateOf(false) }
    // A cover that failed (offline) is tried again when ONLINE returns with the screen on,
    // without being scrolled off and back.
    val retry by fetcher.retries.collectAsState()
    var attempt by remember(fetcher, id, size) { mutableIntStateOf(0) }
    LaunchedEffect(retry) { if (failed) attempt++ }
    val bitmap by produceState<android.graphics.Bitmap?>(cached, fetcher, id, size, revision, attempt) {
        value = cached
        if (id != null && cached == null) try { value = fetcher.bitmap(CoverArt(id, size)); failed = false }
        catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
    }
    // A cached cover draws at once. A late one fades in over the placeholder; a Crossfade per cell is too heavy for a 2,000-cell grid.
    Box(modifier) {
        val image = bitmap
        var settled by remember(fetcher, id, size) { mutableStateOf(cached != null) }
        if (image == null || !settled) {
            val absent = id == null || failed
            if (absent && missing != null) missing() else CoverPlaceholder(missing = absent)
        }
        if (image != null) {
            val alpha = remember(image) { androidx.compose.animation.core.Animatable(if (settled) 1f else 0f) }
            LaunchedEffect(image) { if (!settled) { alpha.animateTo(1f, androidx.compose.animation.core.tween(150)); settled = true } }
            Image(image.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }, alignment = alignment, contentScale = ContentScale.Crop)
        }
    }
}

/** Static loading tile, or the Tokyo Storm CodaPulse eighth-note + pulse waveform placeholder. */
@Composable
internal fun CoverPlaceholder(missing: Boolean) {
    if (!missing) { Box(Modifier.fillMaxSize().background(Color(0xFF1A1B26))); return }
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { drawCodaPlaceholder() }
}

/**
 * The CodaPulse eighth-note + horizontal pulse waveform mark on a Tokyo Storm `#292E42` ground, scaled from its
 * 24-unit coordinate space to the draw size (shared by [CoverPlaceholder] and [placeholderCover]).
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCodaPlaceholder() {
    drawRect(Color(0xFF292E42))
    val markSize = minOf(size.width, size.height) * 0.56f
    val scaleFactor = markSize / 24f
    val dx = (size.width - markSize) / 2f
    val dy = (size.height - markSize) / 2f
    val accent = Brush.linearGradient(
        colors = listOf(Color(0xFF7DCFFF), Color(0xFF7AA2F7)),
        start = Offset(2f, 4f),
        end = Offset(22f, 20f),
    )
    withTransform({
        translate(dx, dy)
        scale(scaleFactor, scaleFactor, Offset.Zero)
    }) {
        val pulseStroke = Stroke(width = 1.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val noteStroke = Stroke(width = 1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val leftPulse = Path().apply {
            moveTo(2.0f, 12.0f)
            lineTo(3.8f, 12.0f)
            lineTo(5.2f, 8.0f)
            lineTo(6.6f, 15.2f)
            lineTo(7.8f, 10.6f)
            lineTo(8.6f, 12.0f)
            lineTo(9.6f, 12.0f)
        }
        drawPath(leftPulse, brush = accent, style = pulseStroke)
        val rightPulse = Path().apply {
            moveTo(14.4f, 12.0f)
            lineTo(15.8f, 12.0f)
            lineTo(17.2f, 8.0f)
            lineTo(18.6f, 15.2f)
            lineTo(19.8f, 10.6f)
            lineTo(20.6f, 12.0f)
            lineTo(22.0f, 12.0f)
        }
        drawPath(rightPulse, brush = accent, style = pulseStroke)
        val stemAndFlag = Path().apply {
            moveTo(12.0f, 16.8f)
            lineTo(12.0f, 4.2f)
            cubicTo(13.8f, 4.9f, 15.6f, 6.4f, 15.3f, 9.2f)
        }
        drawPath(stemAndFlag, brush = accent, style = noteStroke)
        withTransform({ rotate(-22f, pivot = Offset(10.0f, 17.6f)) }) {
            drawOval(
                brush = accent,
                topLeft = Offset(10.0f - 2.6f, 17.6f - 1.9f),
                size = Size(5.2f, 3.8f),
            )
        }
    }
}

/**
 * [CoverPlaceholder] as JPEG bytes at [edge] px, for hosts that read covers through [ArtworkContentProvider]
 * (Android Auto): a cover with no copy on the phone that the server can't send shows what the phone shows, not a failed URI.
 */
internal fun placeholderCover(edge: Int): ByteArray {
    val bitmap = android.graphics.Bitmap.createBitmap(edge, edge, android.graphics.Bitmap.Config.ARGB_8888)
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr,
        androidx.compose.ui.graphics.Canvas(bitmap.asImageBitmap()), Size(edge.toFloat(), edge.toFloat())) { drawCodaPlaceholder() }
    return java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it); bitmap.recycle() }.toByteArray()
}
