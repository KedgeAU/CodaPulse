package dev.coda.wear.sync

import android.util.Log
import androidx.wear.tiles.TileService
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import dev.coda.wear.tile.NowPlayingTileService

/**
 * Background Wearable Data Layer listener that auto-detects when music starts, changes,
 * pauses, or gets favourited on the phone, updating [WearStateStore] and refreshing
 * [NowPlayingTileService] immediately without manual refresh.
 */
class WearPlaybackListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val dataClient = Wearable.getDataClient(this)
        var updated = false
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED &&
                event.dataItem.uri.path == WearProtocol.PATH_PLAYBACK_STATE
            ) {
                val map = DataMapItem.fromDataItem(event.dataItem).dataMap
                val state = WearCommandClient.parseDataMap(map)
                val asset = map.getAsset(WearProtocol.KEY_ARTWORK)
                val artBytes = asset?.let {
                    try {
                        Tasks.await(dataClient.getFdForAsset(it)).inputStream.use { stream -> stream.readBytes() }
                    } catch (e: Exception) {
                        Log.d(TAG, "Asset read failed: ${e.javaClass.simpleName}")
                        null
                    }
                }
                WearStateStore.update(applicationContext, state, artBytes)
                updated = true
            }
        }
        if (updated) {
            try {
                TileService.getUpdater(applicationContext)
                    .requestUpdate(NowPlayingTileService::class.java)
            } catch (e: Exception) {
                Log.d(TAG, "Tile refresh skipped: ${e.javaClass.simpleName}")
            }
        }
    }

    private companion object {
        const val TAG = "CodaWearListener"
    }
}
