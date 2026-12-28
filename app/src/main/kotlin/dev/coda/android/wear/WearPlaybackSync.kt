package dev.coda.android.wear

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import dev.coda.android.artwork.CoverGuard
import dev.coda.core.playback.PlaybackController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Pushes live playback state from [PlaybackService] to tethered Wear OS devices via the
 * Wearable Data Layer API (`DataClient.putDataItem` with `.setUrgent()`).
 */
class WearPlaybackSync(
    private val context: Context,
    private val scope: CoroutineScope,
    private val controller: PlaybackController,
    private val favouriteAlbumIds: StateFlow<Set<String>>,
    private val fetchCoverBytes: suspend (String) -> ByteArray?,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val dataClient by lazy { Wearable.getDataClient(context) }
    private var collectorJob: Job? = null
    private var artworkJob: Job? = null

    private var lastPushed: WearPlaybackSnapshot? = null
    private var lastArtCoverId: String = ""
    private var lastArtThumbnail: ByteArray? = null

    fun start() {
        if (collectorJob != null) return
        collectorJob = scope.launch {
            combine(controller.state, favouriteAlbumIds) { state, favs ->
                WearPlaybackSnapshot.fromPlaybackState(
                    state = state,
                    positionMs = controller.positionMs,
                    favouriteAlbumIds = favs,
                    updatedAtMs = nowMs(),
                )
            }.collect { snapshot ->
                onSnapshot(snapshot, force = false)
            }
        }
    }

    /** Forces an immediate state push (e.g. when the watch opens or requests a sync). */
    fun pushNow() {
        val snapshot = WearPlaybackSnapshot.fromPlaybackState(
            state = controller.state.value,
            positionMs = controller.positionMs,
            favouriteAlbumIds = favouriteAlbumIds.value,
            updatedAtMs = nowMs(),
        )
        onSnapshot(snapshot, force = true)
    }

    /** Publishes a paused state before the service stops so the watch does not stay stuck playing. */
    fun stop() {
        collectorJob?.cancel()
        collectorJob = null
        artworkJob?.cancel()
        artworkJob = null
        val current = lastPushed
        if (current != null && current.isPlaying) {
            val paused = current.copy(isPlaying = false, updatedAtMs = nowMs())
            val thumb = lastArtThumbnail.takeIf { lastArtCoverId == paused.coverArtId }
            pushAsync(paused, thumb)
        }
    }

    private fun onSnapshot(snapshot: WearPlaybackSnapshot, force: Boolean) {
        if (!force && snapshot.sameContentAs(lastPushed)) return
        lastPushed = snapshot

        val coverId = snapshot.coverArtId
        val cachedThumb = if (coverId.isNotEmpty() && coverId == lastArtCoverId) lastArtThumbnail else null
        pushAsync(snapshot, cachedThumb)

        if (coverId.isEmpty()) {
            artworkJob?.cancel()
            lastArtCoverId = ""
            lastArtThumbnail = null
        } else if (coverId != lastArtCoverId) {
            artworkJob?.cancel()
            artworkJob = scope.launch {
                val thumb = loadThumbnail(coverId)
                lastArtCoverId = coverId
                lastArtThumbnail = thumb
                val latest = lastPushed
                if (thumb != null && latest != null && latest.coverArtId == coverId) {
                    pushAsync(latest.copy(updatedAtMs = nowMs()), thumb)
                }
            }
        }
    }

    private suspend fun loadThumbnail(coverArtId: String): ByteArray? = try {
        val raw = fetchCoverBytes(coverArtId) ?: return null
        withContext(Dispatchers.Default) {
            CoverGuard.shrinkJpeg(raw, WearProtocol.THUMBNAIL_MAX_EDGE)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Wear thumbnail fetch failed: ${e.javaClass.simpleName}")
        null
    }

    private fun pushAsync(snapshot: WearPlaybackSnapshot, artworkBytes: ByteArray?) {
        scope.launch(Dispatchers.IO) {
            try {
                val request = PutDataMapRequest.create(WearProtocol.PATH_PLAYBACK_STATE).apply {
                    dataMap.putBoolean(WearProtocol.KEY_HAS_TRACK, snapshot.hasTrack)
                    dataMap.putString(WearProtocol.KEY_SONG_ID, snapshot.songId)
                    dataMap.putString(WearProtocol.KEY_ALBUM_ID, snapshot.albumId)
                    dataMap.putString(WearProtocol.KEY_TITLE, snapshot.title)
                    dataMap.putString(WearProtocol.KEY_ARTIST, snapshot.artist)
                    dataMap.putString(WearProtocol.KEY_ALBUM, snapshot.album)
                    dataMap.putBoolean(WearProtocol.KEY_IS_PLAYING, snapshot.isPlaying)
                    dataMap.putBoolean(WearProtocol.KEY_IS_FAVOURITE, snapshot.isFavourite)
                    dataMap.putLong(WearProtocol.KEY_DURATION_MS, snapshot.durationMs)
                    dataMap.putLong(WearProtocol.KEY_POSITION_MS, snapshot.positionMs)
                    dataMap.putString(WearProtocol.KEY_COVER_ART_ID, snapshot.coverArtId)
                    dataMap.putLong(WearProtocol.KEY_UPDATED_AT_MS, snapshot.updatedAtMs)
                    if (artworkBytes != null) {
                        dataMap.putAsset(WearProtocol.KEY_ARTWORK, Asset.createFromBytes(artworkBytes))
                    }
                }.asPutDataRequest().setUrgent()
                dataClient.putDataItem(request).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Phones without Wear companion / Play Services may fail here; never disrupt playback.
                Log.d(TAG, "Wear state push skipped: ${e.javaClass.simpleName}")
            }
        }
    }

    private companion object {
        const val TAG = "CodaWearSync"
    }
}
