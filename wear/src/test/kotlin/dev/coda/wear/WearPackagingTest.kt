package dev.coda.wear

import dev.coda.wear.sync.WearPlaybackState
import dev.coda.wear.sync.WearProtocol
import dev.coda.wear.tile.NowPlayingTileService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WearPackagingTest {

    @Test
    fun defaultApplicationIdMatchesPhoneApp() {
        assertEquals("au.kedge.codapulse", BuildConfig.APPLICATION_ID)
    }

    @Test
    fun volumeDeltaEncodingClampsToBounds() {
        assertEquals("3", WearProtocol.encodeVolumeDelta(3).decodeToString())
        assertEquals("-5", WearProtocol.encodeVolumeDelta(-20).decodeToString())
        assertEquals("5", WearProtocol.encodeVolumeDelta(20).decodeToString())
    }

    @Test
    fun tileResourcesVersionChangesWithArtwork() {
        val idle = WearPlaybackState(hasTrack = false)
        val playing = WearPlaybackState(hasTrack = true, coverArtId = "cov-1")
        val nextTrack = WearPlaybackState(hasTrack = true, coverArtId = "cov-2")

        assertEquals("v2_no_art", NowPlayingTileService.resourcesVersionFor(idle, null))
        assertEquals("v2_no_art", NowPlayingTileService.resourcesVersionFor(playing, null))
        val v1 = NowPlayingTileService.resourcesVersionFor(playing, byteArrayOf(1, 2, 3))
        val v2 = NowPlayingTileService.resourcesVersionFor(nextTrack, byteArrayOf(1, 2, 3))
        assertNotEquals("v2_no_art", v1)
        assertNotEquals(v1, v2)
    }
}
