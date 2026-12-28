package dev.coda.wear.sync

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * In-memory and persisted store for the latest playback state received from the phone.
 * Shared between [WearPlaybackListenerService], [dev.coda.wear.WearMainActivity], and
 * [dev.coda.wear.tile.NowPlayingTileService].
 */
object WearStateStore {
    private const val PREFS_NAME = "codapulse_wear_state"
    private const val ARTWORK_FILE = "wear_cover_thumb.jpg"

    private val _state = MutableStateFlow(WearPlaybackState())
    val state: StateFlow<WearPlaybackState> = _state.asStateFlow()

    private val _artworkBytes = MutableStateFlow<ByteArray?>(null)
    val artworkBytes: StateFlow<ByteArray?> = _artworkBytes.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(context: Context): WearPlaybackState {
        if (loaded) return _state.value
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val restored = WearPlaybackState(
            hasTrack = prefs.getBoolean(WearProtocol.KEY_HAS_TRACK, false),
            songId = prefs.getString(WearProtocol.KEY_SONG_ID, "").orEmpty(),
            albumId = prefs.getString(WearProtocol.KEY_ALBUM_ID, "").orEmpty(),
            title = prefs.getString(WearProtocol.KEY_TITLE, "").orEmpty(),
            artist = prefs.getString(WearProtocol.KEY_ARTIST, "").orEmpty(),
            album = prefs.getString(WearProtocol.KEY_ALBUM, "").orEmpty(),
            isPlaying = prefs.getBoolean(WearProtocol.KEY_IS_PLAYING, false),
            isFavourite = prefs.getBoolean(WearProtocol.KEY_IS_FAVOURITE, false),
            durationMs = prefs.getLong(WearProtocol.KEY_DURATION_MS, 0L),
            positionMs = prefs.getLong(WearProtocol.KEY_POSITION_MS, 0L),
            coverArtId = prefs.getString(WearProtocol.KEY_COVER_ART_ID, "").orEmpty(),
            updatedAtMs = prefs.getLong(WearProtocol.KEY_UPDATED_AT_MS, 0L),
        )
        _state.value = restored
        val artFile = File(context.applicationContext.cacheDir, ARTWORK_FILE)
        if (restored.hasTrack && restored.coverArtId.isNotEmpty() && artFile.isFile) {
            _artworkBytes.value = runCatching { artFile.readBytes() }.getOrNull()
        } else {
            _artworkBytes.value = null
        }
        loaded = true
        return restored
    }

    fun update(context: Context, next: WearPlaybackState, artwork: ByteArray?) {
        val appCtx = context.applicationContext
        _state.value = next
        loaded = true

        val artFile = File(appCtx.cacheDir, ARTWORK_FILE)
        when {
            !next.hasTrack || next.coverArtId.isEmpty() -> {
                _artworkBytes.value = null
                runCatching { artFile.delete() }
            }
            artwork != null -> {
                _artworkBytes.value = artwork
                runCatching { artFile.writeBytes(artwork) }
            }
            // Keep existing cached artwork if coverArtId did not change and payload omitted asset.
        }

        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(WearProtocol.KEY_HAS_TRACK, next.hasTrack)
            .putString(WearProtocol.KEY_SONG_ID, next.songId)
            .putString(WearProtocol.KEY_ALBUM_ID, next.albumId)
            .putString(WearProtocol.KEY_TITLE, next.title)
            .putString(WearProtocol.KEY_ARTIST, next.artist)
            .putString(WearProtocol.KEY_ALBUM, next.album)
            .putBoolean(WearProtocol.KEY_IS_PLAYING, next.isPlaying)
            .putBoolean(WearProtocol.KEY_IS_FAVOURITE, next.isFavourite)
            .putLong(WearProtocol.KEY_DURATION_MS, next.durationMs)
            .putLong(WearProtocol.KEY_POSITION_MS, next.positionMs)
            .putString(WearProtocol.KEY_COVER_ART_ID, next.coverArtId)
            .putLong(WearProtocol.KEY_UPDATED_AT_MS, next.updatedAtMs)
            .apply()
    }
}
