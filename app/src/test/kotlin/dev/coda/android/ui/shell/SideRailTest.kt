package dev.coda.android.ui.shell

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

/** The rail of a phone in landscape (BP-U-82) and the cover Now Playing grows out of (BP-U-11). */
class SideRailTest {
    private fun rail(status: Dp = 24.dp, bottom: Dp = 396.dp, start: Dp = 0.dp) = railGeometry(status, bottom, start)

    @Test fun theRailNeeds256AndWithPlay324() {
        assertNull("the dock stays", rail(status = 52.dp, bottom = 307.dp))
        rail(status = 52.dp, bottom = 308.dp)!!.run { assertFalse(pause); assertEquals(256.dp, height) }
        assertFalse(rail(bottom = 347.dp)!!.pause)
        rail(bottom = 348.dp)!!.run { assertTrue(pause); assertEquals(308.dp, height) }
    }

    @Test fun eightAfterTheSystemsStartInset() {
        assertEquals(8.dp, rail()!!.start)
        assertEquals("a cutout", 56.dp, rail(start = 48.dp)!!.start)
    }

    @Test fun theCoversPlaceOnTheScreen() {
        val one = Density(1f)
        // Centred between 24 and 396: the capsule (308) from 56, the cover 204 below.
        assertEquals(Rect(18f, 260f, 62f, 304f), rail()!!.cover(915.dp, rtl = false, one))
        assertEquals("right to left", Rect(853f, 260f, 897f, 304f), rail()!!.cover(915.dp, rtl = true, one))
        assertEquals("without play", 262f, rail(bottom = 347.dp)!!.cover(915.dp, rtl = false, one).top)
    }

    /** Every size is rounded to whole pixels on its own, as the layout does it. */
    @Test fun theCoversPlaceAtRealDensities() {
        // 63 px of status bar, 42 below in a 1083 px window: the capsule of 809 px from 148, the cover 537 lower.
        val phone = Density(2.625f)
        assertEquals(Rect(48f, 685f, 164f, 801f), rail((63 / 2.625f).dp, (1041 / 2.625f).dp)!!.cover((2404 / 2.625f).dp, rtl = false, phone))
        assertEquals(Rect(54f, 780f, 186f, 912f), rail()!!.cover(916.dp, rtl = false, Density(3f)))
    }
}
