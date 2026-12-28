package dev.coda.wear.sync

import java.nio.charset.StandardCharsets

/** Shared Wearable Data Layer paths, keys, and commands matching `:app`. */
object WearProtocol {
    const val PATH_PLAYBACK_STATE = "/codapulse/playback_state"

    const val CMD_PLAY_PAUSE = "/codapulse/cmd/play_pause"
    const val CMD_NEXT = "/codapulse/cmd/next"
    const val CMD_PREV = "/codapulse/cmd/prev"
    const val CMD_TOGGLE_FAVOURITE = "/codapulse/cmd/toggle_favourite"
    const val CMD_VOLUME_UP = "/codapulse/cmd/volume_up"
    const val CMD_VOLUME_DOWN = "/codapulse/cmd/volume_down"
    const val CMD_VOLUME_DELTA = "/codapulse/cmd/volume_delta"
    const val CMD_REQUEST_SYNC = "/codapulse/cmd/request_sync"

    const val KEY_HAS_TRACK = "hasTrack"
    const val KEY_SONG_ID = "songId"
    const val KEY_ALBUM_ID = "albumId"
    const val KEY_TITLE = "title"
    const val KEY_ARTIST = "artist"
    const val KEY_ALBUM = "album"
    const val KEY_IS_PLAYING = "isPlaying"
    const val KEY_IS_FAVOURITE = "isFavourite"
    const val KEY_DURATION_MS = "durationMs"
    const val KEY_POSITION_MS = "positionMs"
    const val KEY_COVER_ART_ID = "coverArtId"
    const val KEY_ARTWORK = "artwork"
    const val KEY_UPDATED_AT_MS = "updatedAtMs"

    const val MAX_VOLUME_DELTA_STEPS = 5

    fun encodeVolumeDelta(steps: Int): ByteArray =
        steps.coerceIn(-MAX_VOLUME_DELTA_STEPS, MAX_VOLUME_DELTA_STEPS)
            .toString()
            .toByteArray(StandardCharsets.UTF_8)
}

/** Watch-side representation of the phone's live playback state. */
data class WearPlaybackState(
    val hasTrack: Boolean = false,
    val songId: String = "",
    val albumId: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val isPlaying: Boolean = false,
    val isFavourite: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val coverArtId: String = "",
    val updatedAtMs: Long = 0L,
)

/**
 * Accumulates rotary crown scroll pixels into discrete volume steps so Pixel Watch 5
 * crown rotation feels tactile and avoids spamming the phone on micro-movements.
 */
class RotaryVolumeAccumulator(
    private val pixelsPerStep: Float = 48f,
    private val maxStepsPerEvent: Int = WearProtocol.MAX_VOLUME_DELTA_STEPS,
) {
    private var residual = 0f

    /**
     * Feeds a rotary scroll delta (positive = clockwise/scroll down on Wear; on Pixel Watch
     * clockwise rotation increases volume, so callers pass the desired signed pixel delta).
     * Returns the number of discrete volume steps to send (0 if below threshold).
     */
    fun onScroll(deltaPixels: Float): Int {
        if (deltaPixels == 0f || !deltaPixels.isFinite()) return 0
        // Reset residual when direction reverses so reversals respond immediately.
        if ((residual > 0f && deltaPixels < 0f) || (residual < 0f && deltaPixels > 0f)) {
            residual = 0f
        }
        residual += deltaPixels
        val rawSteps = (residual / pixelsPerStep).toInt()
        if (rawSteps == 0) return 0
        residual -= rawSteps * pixelsPerStep
        return rawSteps.coerceIn(-maxStepsPerEvent, maxStepsPerEvent)
    }

    fun reset() {
        residual = 0f
    }
}
