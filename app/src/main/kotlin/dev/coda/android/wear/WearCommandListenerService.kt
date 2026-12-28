package dev.coda.android.wear

import android.content.ComponentName
import android.media.AudioManager
import android.os.Bundle
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.google.common.util.concurrent.MoreExecutors
import dev.coda.android.playback.PlaybackService
import dev.coda.android.playback.WEAR_REQUEST_SYNC
import dev.coda.android.playback.WEAR_TOGGLE_FAVOURITE
import kotlin.math.abs

/**
 * Receives playback and volume control commands from the tethered Wear OS companion
 * and routes them directly to [PlaybackService] (Media3) or [AudioManager].
 */
class WearCommandListenerService : WearableListenerService() {

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val command = WearProtocol.parseCommand(messageEvent.path, messageEvent.data) ?: return
        when (command) {
            is WearCommand.VolumeDelta -> adjustVolume(command.steps)
            WearCommand.PlayPause,
            WearCommand.Next,
            WearCommand.Prev,
            WearCommand.ToggleFavourite,
            WearCommand.RequestSync -> dispatchToPlaybackService(command)
        }
    }

    private fun adjustVolume(steps: Int) {
        val audio = getSystemService(AudioManager::class.java) ?: return
        val direction = if (steps > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        repeat(abs(steps)) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        }
    }

    @OptIn(UnstableApi::class)
    private fun dispatchToPlaybackService(command: WearCommand) {
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        future.addListener({
            val controller = try {
                future.get()
            } catch (e: Exception) {
                Log.w(TAG, "Could not connect to PlaybackService: ${e.javaClass.simpleName}")
                return@addListener
            }
            try {
                when (command) {
                    WearCommand.PlayPause -> {
                        if (controller.playWhenReady) controller.pause() else controller.play()
                    }
                    WearCommand.Next -> controller.seekToNext()
                    WearCommand.Prev -> controller.seekToPrevious()
                    WearCommand.ToggleFavourite -> {
                        controller.sendCustomCommand(SessionCommand(WEAR_TOGGLE_FAVOURITE, Bundle.EMPTY), Bundle.EMPTY)
                    }
                    WearCommand.RequestSync -> {
                        controller.sendCustomCommand(SessionCommand(WEAR_REQUEST_SYNC, Bundle.EMPTY), Bundle.EMPTY)
                    }
                    is WearCommand.VolumeDelta -> Unit
                }
            } finally {
                MediaController.releaseFuture(future)
            }
        }, MoreExecutors.directExecutor())
    }

    private companion object {
        const val TAG = "CodaWearCmd"
    }
}
