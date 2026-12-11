package my.github.MrxSiN.pixellauncherevolved.feature.glance

import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneOffset
import java.time.ZonedDateTime

import my.github.MrxSiN.pixellauncherevolved.feature.glance.content.sources.life.LifeLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LifeLogicTest {

    @Test
    fun datesParseOrReadAsNull() {
        assertEquals(LocalDate.of(2026, 12, 25), LifeLogic.date("2026-12-25"))
        assertNull(LifeLogic.date("25/12/2026"))
        assertNull(LifeLogic.date(null))
        assertEquals(14L, LifeLogic.daysUntil(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 25)))
        assertEquals(-1L, LifeLogic.daysUntil(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 10)))
    }

    @Test
    fun zonesMatchIdsOrCitiesIgnoringCase() {
        val ids = listOf("Europe/London", "America/New_York", "America/Indiana/Indianapolis", "Asia/Kuala_Lumpur")
        assertEquals("Europe/London", LifeLogic.zone("london", ids))
        assertEquals("Europe/London", LifeLogic.zone("europe/london", ids))
        assertEquals("America/New_York", LifeLogic.zone(" New York ", ids))
        assertEquals("Asia/Kuala_Lumpur", LifeLogic.zone("Kuala Lumpur", ids))
        assertNull(LifeLogic.zone("Atlantis", ids))
        assertNull(LifeLogic.zone("  ", ids))
        assertEquals("New York", LifeLogic.city("America/New_York"))
    }

    @Test
    fun clipsAreSortedByWhatTheyLookLike() {
        assertEquals(LifeLogic.CLIP_CODE, LifeLogic.clipKind("482913"))
        assertEquals(LifeLogic.CLIP_LINK, LifeLogic.clipKind("https://example.com/a?b=c"))
        assertEquals(LifeLogic.CLIP_LINK, LifeLogic.clipKind("www.example.com"))
        assertEquals(LifeLogic.CLIP_PHONE, LifeLogic.clipKind("+60 12-345 6789"))
        assertEquals(LifeLogic.CLIP_TEXT, LifeLogic.clipKind("Meet at 5"))
        assertEquals(LifeLogic.CLIP_TEXT, LifeLogic.clipKind("123"))
    }

    @Test
    fun birthdaysReadBothContactsFormatsAndWrapTheYear() {
        assertEquals(MonthDay.of(3, 4), LifeLogic.birthday("--03-04"))
        assertEquals(MonthDay.of(3, 4), LifeLogic.birthday("1990-03-04"))
        assertNull(LifeLogic.birthday("soon"))
        val today = LocalDate.of(2026, 12, 11)
        assertEquals(0L, LifeLogic.daysToBirthday(today, MonthDay.of(12, 11)))
        assertEquals(1L, LifeLogic.daysToBirthday(today, MonthDay.of(12, 12)))
        assertEquals(364L, LifeLogic.daysToBirthday(today, MonthDay.of(12, 10)))
        // 29 February falls on the 28th outside a leap year.
        assertEquals(LocalDate.of(2027, 2, 28).toEpochDay() - today.toEpochDay(), LifeLogic.daysToBirthday(today, MonthDay.of(2, 29)))
    }

    @Test
    fun skiesFollowWmoCodes() {
        assertEquals(0, LifeLogic.sky(0))
        assertEquals(1, LifeLogic.sky(3))
        assertEquals(4, LifeLogic.sky(63))
        assertEquals(7, LifeLogic.sky(95))
        assertEquals(8, LifeLogic.sky(-1))
    }

    @Test
    fun rainIsTheFirstLikelyHourInTheWindow() {
        val chances = intArrayOf(10, 20, 70, 90, 10)
        assertEquals(2, LifeLogic.rainAt(chances, 0, 12, 50))
        assertEquals(3, LifeLogic.rainAt(chances, 3, 12, 50))
        assertEquals(-1, LifeLogic.rainAt(chances, 0, 2, 50))
        assertEquals(-1, LifeLogic.rainAt(chances, 4, 12, 50))
    }

    @Test
    fun sunTimesMatchPublishedTablesWithinMinutes() {
        // London, 21 June 2026: sunrise 03:43 UTC, sunset 20:21 UTC.
        val day = LocalDate.of(2026, 6, 21)
        assertNear(ZonedDateTime.of(2026, 6, 21, 3, 43, 0, 0, ZoneOffset.UTC), LifeLogic.sun(day, 51.5074, -0.1278, true))
        assertNear(ZonedDateTime.of(2026, 6, 21, 20, 21, 0, 0, ZoneOffset.UTC), LifeLogic.sun(day, 51.5074, -0.1278, false))
        // Kuala Lumpur, 11 December 2026: sunrise 07:06 local (23:06 UTC the day before), sunset 19:05 local.
        val kl = LocalDate.of(2026, 12, 11)
        assertNear(ZonedDateTime.of(2026, 12, 10, 23, 6, 0, 0, ZoneOffset.UTC), LifeLogic.sun(kl, 3.139, 101.6869, true))
        assertNear(ZonedDateTime.of(2026, 12, 11, 11, 5, 0, 0, ZoneOffset.UTC), LifeLogic.sun(kl, 3.139, 101.6869, false))
        // No sunrise in the polar night.
        assertNull(LifeLogic.sun(LocalDate.of(2026, 12, 21), 78.22, 15.65, true))
    }

    private fun assertNear(expected: ZonedDateTime, actual: Long?) {
        val off = Math.abs((actual ?: error("no time")) - expected.toInstant().toEpochMilli())
        assertTrue("off by ${off / 1000} s", off < 5 * 60_000L)
    }
}
