package dev.coda.android.wear

import dev.coda.core.playback.PlaybackState
import dev.coda.core.playback.QueueEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WearProtocolTest {

    @Test
    fun parseCommandHandlesTransportAndFavourite() {
        assertEquals(WearCommand.PlayPause, WearProtocol.parseCommand(WearProtocol.CMD_PLAY_PAUSE))
        assertEquals(WearCommand.Next, WearProtocol.parseCommand(WearProtocol.CMD_NEXT))
        assertEquals(WearCommand.Prev, WearProtocol.parseCommand(WearProtocol.CMD_PREV))
        assertEquals(WearCommand.ToggleFavourite, WearProtocol.parseCommand(WearProtocol.CMD_TOGGLE_FAVOURITE))
        assertEquals(WearCommand.RequestSync, WearProtocol.parseCommand(WearProtocol.CMD_REQUEST_SYNC))
        assertEquals(WearCommand.VolumeDelta(1), WearProtocol.parseCommand(WearProtocol.CMD_VOLUME_UP))
        assertEquals(WearCommand.VolumeDelta(-1), WearProtocol.parseCommand(WearProtocol.CMD_VOLUME_DOWN))
        assertNull(WearProtocol.parseCommand("/codapulse/cmd/unknown"))
    }

    @Test
    fun volumeDeltaEncodesDecodesAndClamps() {
        val up = WearProtocol.encodeVolumeDelta(2)
        assertEquals(WearCommand.VolumeDelta(2), WearProtocol.parseCommand(WearProtocol.CMD_VOLUME_DELTA, up))

        val clampedHigh = WearProtocol.encodeVolumeDelta(99)
        assertEquals(
            WearCommand.VolumeDelta(WearProtocol.MAX_VOLUME_DELTA_STEPS),
            WearProtocol.parseCommand(WearProtocol.CMD_VOLUME_DELTA, clampedHigh),
        )

        val clampedLow = WearProtocol.encodeVolumeDelta(-99)
        assertEquals(
            WearCommand.VolumeDelta(-WearProtocol.MAX_VOLUME_DELTA_STEPS),
            WearProtocol.parseCommand(WearProtocol.CMD_VOLUME_DELTA, clampedLow),
        )

        assertNull(WearProtocol.parseCommand(WearProtocol.CMD_VOLUME_DELTA, "0".toByteArray()))
        assertNull(WearProtocol.parseCommand(WearProtocol.CMD_VOLUME_DELTA, "not-a-number".toByteArray()))
    }

    @Test
    fun snapshotCapturesTrackFavouriteAndIgnoresPositionDrift() {
        val entry = QueueEntry(
            songId = "song-1",
            title = "Midnight Pulse",
            artist = "Neon Drift",
            album = "Tokyo Storm",
            albumId = "alb-42",
            coverArtId = "cov-42",
            durationMs = 215_000L,
        )
        val state = PlaybackState(
            queue = listOf(entry),
            currentIndex = 0,
            isPlaying = true,
            isPrepared = true,
        )

        val snap1 = WearPlaybackSnapshot.fromPlaybackState(state, 10_000L, setOf("alb-42"), 1_000L)
        val snap2 = WearPlaybackSnapshot.fromPlaybackState(state, 12_500L, setOf("alb-42"), 3_500L)
        val snapUnfav = WearPlaybackSnapshot.fromPlaybackState(state, 12_500L, emptySet(), 4_000L)

        assertTrue(snap1.hasTrack)
        assertEquals("Midnight Pulse", snap1.title)
        assertEquals("Neon Drift", snap1.artist)
        assertEquals("Tokyo Storm", snap1.album)
        assertTrue(snap1.isPlaying)
        assertTrue(snap1.isFavourite)
        assertEquals(215_000L, snap1.durationMs)
        assertEquals(10_000L, snap1.positionMs)
        assertTrue(snap1.sameContentAs(snap2))
        assertFalse(snap1.sameContentAs(snapUnfav))
    }

    @Test
    fun emptyQueueProducesIdleSnapshot() {
        val idle = WearPlaybackSnapshot.fromPlaybackState(PlaybackState(), 0L, setOf("alb-1"), 500L)
        assertFalse(idle.hasTrack)
        assertFalse(idle.isPlaying)
        assertFalse(idle.isFavourite)
        assertEquals("", idle.title)
    }
}
