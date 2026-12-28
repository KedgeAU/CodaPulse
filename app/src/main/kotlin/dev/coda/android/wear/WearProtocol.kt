package dev.coda.android.wear

import dev.coda.core.playback.PlaybackState
import java.nio.charset.StandardCharsets

/** Shared Wearable Data Layer paths, keys, and commands between `:app` and `:wear`. */
object WearProtocol {
    const val PATH_PLAYBACK_STATE = "/codapulse/playback_state"
    const val CMD_PREFIX = "/codapulse/cmd/"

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

    const val THUMBNAIL_MAX_EDGE = 160
    const val MAX_VOLUME_DELTA_STEPS = 5

    fun encodeVolumeDelta(steps: Int): ByteArray =
        steps.coerceIn(-MAX_VOLUME_DELTA_STEPS, MAX_VOLUME_DELTA_STEPS)
            .toString()
            .toByteArray(StandardCharsets.UTF_8)

    fun decodeVolumeDelta(payload: ByteArray): Int =
        payload.toString(StandardCharsets.UTF_8)
            .trim()
            .toIntOrNull()
            ?.coerceIn(-MAX_VOLUME_DELTA_STEPS, MAX_VOLUME_DELTA_STEPS)
            ?: 0

    fun parseCommand(path: String, payload: ByteArray = ByteArray(0)): WearCommand? = when (path) {
        CMD_PLAY_PAUSE -> WearCommand.PlayPause
        CMD_NEXT -> WearCommand.Next
        CMD_PREV -> WearCommand.Prev
        CMD_TOGGLE_FAVOURITE -> WearCommand.ToggleFavourite
        CMD_VOLUME_UP -> WearCommand.VolumeDelta(1)
        CMD_VOLUME_DOWN -> WearCommand.VolumeDelta(-1)
        CMD_VOLUME_DELTA -> decodeVolumeDelta(payload).takeIf { it != 0 }?.let { WearCommand.VolumeDelta(it) }
        CMD_REQUEST_SYNC -> WearCommand.RequestSync
        else -> null
    }
}

sealed interface WearCommand {
    data object PlayPause : WearCommand
    data object Next : WearCommand
    data object Prev : WearCommand
    data object ToggleFavourite : WearCommand
    data class VolumeDelta(val steps: Int) : WearCommand
    data object RequestSync : WearCommand
}

/** Snapshot of phone playback pushed to the Wear OS Data Layer. */
data class WearPlaybackSnapshot(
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
) {
    /** True when all meaningful playback fields match [other] (ignoring timestamp and minor position drift). */
    fun sameContentAs(other: WearPlaybackSnapshot?): Boolean {
        if (other == null) return false
        return hasTrack == other.hasTrack &&
            songId == other.songId &&
            albumId == other.albumId &&
            title == other.title &&
            artist == other.artist &&
            album == other.album &&
            isPlaying == other.isPlaying &&
            isFavourite == other.isFavourite &&
            durationMs == other.durationMs &&
            coverArtId == other.coverArtId
    }

    companion object {
        fun fromPlaybackState(
            state: PlaybackState,
            positionMs: Long,
            favouriteAlbumIds: Set<String>,
            updatedAtMs: Long,
        ): WearPlaybackSnapshot {
            val entry = state.currentEntry ?: return WearPlaybackSnapshot(updatedAtMs = updatedAtMs)
            val albumId = entry.albumId.orEmpty()
            return WearPlaybackSnapshot(
                hasTrack = true,
                songId = entry.songId,
                albumId = albumId,
                title = entry.title,
                artist = entry.artist,
                album = entry.album,
                isPlaying = state.isPlaying && state.status != "Finished",
                isFavourite = albumId.isNotEmpty() && albumId in favouriteAlbumIds,
                durationMs = state.displayDurationMs.coerceAtLeast(0L),
                positionMs = positionMs.coerceAtLeast(0L),
                coverArtId = entry.coverArtId.orEmpty(),
                updatedAtMs = updatedAtMs,
            )
        }
    }
}
