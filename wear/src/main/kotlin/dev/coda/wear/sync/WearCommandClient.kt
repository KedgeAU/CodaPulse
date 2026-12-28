package dev.coda.wear.sync

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Sends playback/volume commands from the watch to the tethered phone and reads the
 * latest playback DataItem from the Wearable Data Layer.
 */
class WearCommandClient(private val context: Context) {
    private val nodeClient by lazy { Wearable.getNodeClient(context) }
    private val messageClient by lazy { Wearable.getMessageClient(context) }
    private val dataClient by lazy { Wearable.getDataClient(context) }

    suspend fun sendCommand(path: String, payload: ByteArray = ByteArray(0)) = withContext(Dispatchers.IO) {
        try {
            val nodes = nodeClient.connectedNodes.await()
            for (node in nodes) {
                messageClient.sendMessage(node.id, path, payload).await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Command $path failed: ${e.javaClass.simpleName}")
        }
    }

    suspend fun sendPlayPause() = sendCommand(WearProtocol.CMD_PLAY_PAUSE)
    suspend fun sendNext() = sendCommand(WearProtocol.CMD_NEXT)
    suspend fun sendPrevious() = sendCommand(WearProtocol.CMD_PREV)
    suspend fun sendToggleFavourite() = sendCommand(WearProtocol.CMD_TOGGLE_FAVOURITE)
    suspend fun sendVolumeDelta(steps: Int) {
        if (steps == 0) return
        sendCommand(WearProtocol.CMD_VOLUME_DELTA, WearProtocol.encodeVolumeDelta(steps))
    }

    suspend fun requestSync() = sendCommand(WearProtocol.CMD_REQUEST_SYNC)

    /** Reads the latest playback DataItem cached by Play Services on the watch. */
    suspend fun pullLatestState() = withContext(Dispatchers.IO) {
        try {
            val uri = Uri.parse("wear://*${WearProtocol.PATH_PLAYBACK_STATE}")
            val items = dataClient.getDataItems(uri, DataClient.FILTER_PREFIX).await()
            try {
                val latest = items.firstOrNull { it.uri.path == WearProtocol.PATH_PLAYBACK_STATE }
                if (latest != null) {
                    applyDataItem(context, dataClient, latest)
                }
            } finally {
                items.release()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Pull state failed: ${e.javaClass.simpleName}")
        }
    }

    companion object {
        private const val TAG = "CodaWearClient"

        fun parseDataMap(map: DataMap): WearPlaybackState = WearPlaybackState(
            hasTrack = map.getBoolean(WearProtocol.KEY_HAS_TRACK, false),
            songId = map.getString(WearProtocol.KEY_SONG_ID, ""),
            albumId = map.getString(WearProtocol.KEY_ALBUM_ID, ""),
            title = map.getString(WearProtocol.KEY_TITLE, ""),
            artist = map.getString(WearProtocol.KEY_ARTIST, ""),
            album = map.getString(WearProtocol.KEY_ALBUM, ""),
            isPlaying = map.getBoolean(WearProtocol.KEY_IS_PLAYING, false),
            isFavourite = map.getBoolean(WearProtocol.KEY_IS_FAVOURITE, false),
            durationMs = map.getLong(WearProtocol.KEY_DURATION_MS, 0L),
            positionMs = map.getLong(WearProtocol.KEY_POSITION_MS, 0L),
            coverArtId = map.getString(WearProtocol.KEY_COVER_ART_ID, ""),
            updatedAtMs = map.getLong(WearProtocol.KEY_UPDATED_AT_MS, 0L),
        )

        suspend fun loadAssetBytes(dataClient: DataClient, asset: Asset?): ByteArray? {
            if (asset == null) return null
            return try {
                val result = dataClient.getFdForAsset(asset).await()
                result.inputStream.use { it.readBytes() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

        suspend fun applyDataItem(context: Context, dataClient: DataClient, item: DataItem) {
            val map = DataMapItem.fromDataItem(item).dataMap
            val state = parseDataMap(map)
            val asset = map.getAsset(WearProtocol.KEY_ARTWORK)
            val artBytes = loadAssetBytes(dataClient, asset)
            WearStateStore.update(context, state, artBytes)
        }
    }
}
