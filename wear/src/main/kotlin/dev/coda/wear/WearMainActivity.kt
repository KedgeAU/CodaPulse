package dev.coda.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.Wearable
import dev.coda.wear.sync.WearCommandClient
import dev.coda.wear.sync.WearProtocol
import dev.coda.wear.sync.WearStateStore
import dev.coda.wear.ui.CodaPulseWearTheme
import dev.coda.wear.ui.NowPlayingScreen
import kotlinx.coroutines.launch

class WearMainActivity : ComponentActivity(), DataClient.OnDataChangedListener {

    private lateinit var commandClient: WearCommandClient
    private val dataClient by lazy { Wearable.getDataClient(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WearStateStore.load(this)
        commandClient = WearCommandClient(this)

        setContent {
            val state by WearStateStore.state.collectAsStateWithLifecycle()
            val artwork by WearStateStore.artworkBytes.collectAsStateWithLifecycle()

            CodaPulseWearTheme {
                NowPlayingScreen(
                    state = state,
                    artworkBytes = artwork,
                    onPlayPause = { lifecycleScope.launch { commandClient.sendPlayPause() } },
                    onNext = { lifecycleScope.launch { commandClient.sendNext() } },
                    onPrevious = { lifecycleScope.launch { commandClient.sendPrevious() } },
                    onToggleFavourite = { lifecycleScope.launch { commandClient.sendToggleFavourite() } },
                    onVolumeDelta = { steps -> lifecycleScope.launch { commandClient.sendVolumeDelta(steps) } },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        dataClient.addListener(this)
        lifecycleScope.launch {
            commandClient.pullLatestState()
            commandClient.requestSync()
        }
    }

    override fun onPause() {
        dataClient.removeListener(this)
        super.onPause()
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val items = dataEvents
            .filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path == WearProtocol.PATH_PLAYBACK_STATE }
            .map { it.dataItem.freeze() }
        if (items.isEmpty()) return
        lifecycleScope.launch {
            for (item in items) {
                WearCommandClient.applyDataItem(this@WearMainActivity, dataClient, item)
            }
        }
    }
}
