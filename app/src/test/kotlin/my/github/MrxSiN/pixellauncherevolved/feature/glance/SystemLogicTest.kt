package my.github.MrxSiN.pixellauncherevolved.feature.glance

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.SystemLogic
import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.system.SystemLogic.Charge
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
    fun chargeFollowsTheBatterysProtection() {
        fun charge(level: Int, charging: Boolean = true, state: Int = 1, limitOn: Boolean = true, extreme: Boolean = false) =
            SystemLogic.charge(charging, level == 100, level, state, limitOn, extreme)
        val longLife = SystemLogic.STATE_LONG_LIFE
        val adaptive = SystemLogic.STATE_ADAPTIVE

        // Long life is told all the way up with the limit on: still charging.
        assertEquals(Charge.CHARGING, charge(48, state = longLife))
        assertEquals(Charge.AT_LIMIT, charge(80, state = longLife))
        assertEquals(Charge.AT_LIMIT, charge(80, charging = false, state = longLife))
        assertEquals(Charge.HELD, charge(60, charging = false, state = longLife))
        assertEquals(Charge.RECALIBRATING, charge(81))
        assertEquals(Charge.RECALIBRATING, charge(90, state = longLife))
        assertEquals(Charge.FULL, charge(100, state = longLife))

        assertEquals(Charge.CHARGING, charge(90, limitOn = false))
        assertEquals(Charge.HELD, charge(80, charging = false, state = longLife, limitOn = false))
        assertEquals(Charge.ADAPTIVE, charge(80, charging = false, state = adaptive, limitOn = false))
        assertEquals(Charge.CHARGING, charge(90, state = adaptive, limitOn = false))
        assertEquals(Charge.NOT_CHARGING, charge(60, charging = false, limitOn = false))

        assertEquals(Charge.EXTREME, charge(48, state = longLife, extreme = true))
        assertEquals(Charge.AT_LIMIT, charge(80, charging = false, state = longLife, extreme = true))
        assertEquals(Charge.NOT_CHARGING, charge(48, charging = false, extreme = true))

        assertTrue(SystemLogic.endsAtLimit(79, limitOn = true))
        assertFalse(SystemLogic.endsAtLimit(81, limitOn = true))
        assertFalse(SystemLogic.endsAtLimit(50, limitOn = false))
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
