package my.github.MrxSiN.pixellauncherevolved.feature.glance

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.SystemLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemLogicTest {

    @Test
    fun powerIsCurrentTimesVoltageWithoutSign() {
        // 1.8 A at 4.12 V is about 7.4 W, whichever sign the device reports.
        assertEquals(7416, SystemLogic.milliwatts(1_800_000, 4120))
        assertEquals(7416, SystemLogic.milliwatts(-1_800_000, 4120))
        assertEquals(SystemLogic.UNKNOWN, SystemLogic.milliwatts(SystemLogic.UNKNOWN, 4120))
        assertEquals(SystemLogic.UNKNOWN, SystemLogic.milliwatts(1_800_000, SystemLogic.UNKNOWN))
        assertEquals(SystemLogic.UNKNOWN, SystemLogic.milliwatts(0, 4120))
        assertEquals(121, SystemLogic.milliamps(-121_250))
        assertEquals(SystemLogic.UNKNOWN, SystemLogic.milliamps(SystemLogic.UNKNOWN))
    }

    @Test
    fun chargerPowerIsMaxCurrentTimesMaxVoltage() {
        // A Pixel on its 9 V, 2.2 A profile: 19.8 W.
        assertEquals(19_800, SystemLogic.chargerMilliwatts(2_200_000, 9_000_000))
        assertEquals(SystemLogic.UNKNOWN, SystemLogic.chargerMilliwatts(0, 9_000_000))
        assertEquals(SystemLogic.UNKNOWN, SystemLogic.chargerMilliwatts(2_200_000, 0))
    }

    @Test
    fun problemPicksSignInOverNoInternet() {
        assertEquals(SystemLogic.PROBLEM_NONE, SystemLogic.problem(false, false, false))
        assertEquals(SystemLogic.PROBLEM_NONE, SystemLogic.problem(true, true, false))
        assertEquals(SystemLogic.PROBLEM_NO_INTERNET, SystemLogic.problem(true, false, false))
        assertEquals(SystemLogic.PROBLEM_SIGN_IN, SystemLogic.problem(true, false, true))
    }

    @Test
    fun heatFollowsThermalStatusThenTemperature() {
        assertEquals(SystemLogic.HEAT_NONE, SystemLogic.heat(0, 399, 40))
        assertEquals(SystemLogic.HEAT_WARM, SystemLogic.heat(0, 400, 40))
        assertEquals(SystemLogic.HEAT_NONE, SystemLogic.heat(1, SystemLogic.UNKNOWN, 40))
        assertEquals(SystemLogic.HEAT_WARM, SystemLogic.heat(2, 300, 40))
        assertEquals(SystemLogic.HEAT_HOT, SystemLogic.heat(3, 300, 40))
    }

    @Test
    fun storageShowsAtOrBelowItsShare() {
        assertTrue(SystemLogic.storageShows(10, 100, 10))
        assertFalse(SystemLogic.storageShows(11, 100, 10))
        assertTrue(SystemLogic.storageShows(90, 100, 100))
        assertFalse(SystemLogic.storageShows(-1, 100, 100))
        assertFalse(SystemLogic.storageShows(5, 0, 10))
        // No overflow on real sizes: 12 GB free of 256 GB is under 5%.
        assertTrue(SystemLogic.storageShows(12L shl 30, 256L shl 30, 5))
    }
}
