package my.github.MrxSiN.pixellauncherevolved.feature.glance.content.scene

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneLogicTest {

    private fun push(vararg values: Pair<String, String>) = GlancePush.parse(1_000L) { mapOf(*values)[it] }

    @Test fun `a card is read from text, and cut to size`() {
        val card = push("category" to " Home ", "title" to "a\nb\u202Ec" + "x".repeat(200), "progress" to "140%", "values" to "1, 2,x,NaN,3", "items" to "Door=Open;=1;Air=46%;A=1;B=2;C=3", "minutes" to "5")!!
        assertEquals("home", card.category)
        assertEquals(80, card.title.length)
        assertTrue(card.title.startsWith("a b c"))
        assertEquals(1f, card.progress, 0f)
        assertEquals(listOf(1f, 2f, 3f), card.values)
        assertEquals(listOf("Door" to "Open", "Air" to "46%", "A" to "1", "B" to "2"), card.items)
        assertEquals(301_000L, card.until)
    }

    @Test fun `no title is no card, and an unknown category is automation`() {
        assertNull(push("text" to "x"))
        assertNull(push("title" to " \n "))
        val card = push("title" to "x", "category" to "nope", "progress" to "NaN", "minutes" to "-4")!!
        assertEquals("automation", card.category)
        assertEquals(-1f, card.progress, 0f)
        assertEquals(61_000L, card.until)
    }

    @Test fun levels() {
        assertEquals(0.46f, GlancePush.level("46 %"), 0.001f)
        assertEquals(-1f, GlancePush.level("Open"), 0f)
    }

    @Test fun parcels() {
        assertEquals(1f, SceneLogic.parcel("Your parcel was delivered"), 0f)
        assertEquals(2f / 3, SceneLogic.parcel("Will be delivered today"), 0f)
        assertEquals(2f / 3, SceneLogic.parcel("Could not be delivered"), 0f)
        assertEquals(1f / 3, SceneLogic.parcel("Shipped: your order"), 0f)
        assertEquals(-1f, SceneLogic.parcel("50% off everything"), 0f)
    }

    @Test fun `a day's count starts over the next day`() {
        val today = LocalDate.of(2026, 12, 31)
        assertEquals(3, SceneLogic.countToday(SceneLogic.storeToday(3, today), today))
        assertEquals(0, SceneLogic.countToday(SceneLogic.storeToday(3, today), today.plusDays(1)))
        assertEquals(0, SceneLogic.countToday("junk", today))
    }

    @Test fun `the moon was full on 3 January 2026 and new on 18 January`() {
        assertEquals(4, SceneLogic.moonName(SceneLogic.moon(1_767_434_580_000L)))
        assertEquals(0, SceneLogic.moonName(SceneLogic.moon(1_768_765_920_000L)))
        assertEquals(100, SceneLogic.lit(0.5f))
        assertEquals(50, SceneLogic.lit(0.25f))
    }

    @Test fun spans() {
        val now = LocalDateTime.of(2026, 12, 31, 12, 0)
        assertEquals(1, SceneLogic.year(now).left)
        assertEquals(364.5f / 365, SceneLogic.year(now).passed, 0.0001f)
        assertEquals(4, SceneLogic.week(now, DayOfWeek.MONDAY).left)
        assertEquals(0.5f, SceneLogic.day(now).passed, 0f)
    }

    @Test fun pairs() {
        assertEquals("USD" to "MYR", SceneLogic.pair("usd to myr"))
        assertEquals("BTC" to "USD", SceneLogic.pair("BTC/USD"))
        assertNull(SceneLogic.pair("USD USD"))
        assertNull(SceneLogic.pair("USD"))
        assertEquals("98,120", SceneLogic.rate(98_120.4, Locale.US))
        assertEquals("4.05", SceneLogic.rate(4.0512, Locale.US))
    }

    @Test fun `home assistant's address and entities`() {
        assertEquals("http://192.168.1.20:8123", SceneLogic.homeUrl(" 192.168.1.20:8123/ "))
        assertEquals("https://ha.example.org", SceneLogic.homeUrl("https://ha.example.org/"))
        assertNull(SceneLogic.homeUrl("ftp://x"))
        assertNull(SceneLogic.homeUrl("http://user:pass@x"))
        assertEquals(listOf("sensor.a", "light.b_2"), SceneLogic.entities("Sensor.A\n../../config, light.b_2 sensor.a"))
    }

    @Test fun `a device is what its class says, else what its name says`() {
        assertEquals(SceneLogic.Device.EARBUDS, SceneLogic.device(0x0404, "Pixel Buds Pro"))
        assertEquals(SceneLogic.Device.WATCH, SceneLogic.device(0x0704, "Alex"))
        assertEquals(SceneLogic.Device.PHONE, SceneLogic.device(0x020C, "Work"))
        assertEquals(SceneLogic.Device.LAPTOP, SceneLogic.device(0x010C, "Desk"))
        assertEquals(SceneLogic.Device.TABLET, SceneLogic.device(0, "iPad"))
        assertEquals(SceneLogic.Device.WATCH, SceneLogic.device(0, "Pixel Watch 4"))
        assertEquals(SceneLogic.Device.OTHER, SceneLogic.device(0, "Thing"))
    }
}
