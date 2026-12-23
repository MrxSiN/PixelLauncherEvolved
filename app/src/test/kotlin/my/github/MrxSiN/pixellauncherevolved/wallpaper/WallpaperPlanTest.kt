package my.github.MrxSiN.pixellauncherevolved.wallpaper

import my.github.MrxSiN.pixellauncherevolved.focus.FocusMode
import my.github.MrxSiN.pixellauncherevolved.focus.FocusSnapshot
import my.github.MrxSiN.pixellauncherevolved.focus.SharedPreferencesFocusStore
import my.github.MrxSiN.pixellauncherevolved.focus.forgetModesMissingFrom
import my.github.MrxSiN.pixellauncherevolved.focus.renumber
import my.github.MrxSiN.pixellauncherevolved.icons.FakePreferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which picture shows where, how it is stored and followed, and how pages hand over while scrolling. */
class WallpaperPlanTest {

    private val own = WallpaperSpec("00000000aaaaaaaa.jpg", dim = 20, x = 10, y = 90, zoom = 150)
    private val other = WallpaperSpec("00000000bbbbbbbb.jpg")

    @Test
    fun aModePagesPictureBeatsTheModesWhichBeatsAnOrdinaryPagesOwn() {
        val pages = mapOf(1 to "page one", 2 to "page two")
        val modePages = setOf(2, 3)
        assertEquals("page two", WallpaperPlan.pick(2, pages, modePages, "mode"))
        assertEquals("mode", WallpaperPlan.pick(3, pages, modePages, "mode"))
        assertEquals("mode", WallpaperPlan.pick(1, pages, modePages, "mode"))
        assertEquals("page one", WallpaperPlan.pick(1, pages, modePages, null))
        assertNull(WallpaperPlan.pick(4, pages, modePages, null))
    }

    @Test
    fun theStoredFormGoesThereAndBack() {
        assertEquals("00000000aaaaaaaa.jpg|20|10|90|150", own.encode())
        assertEquals(own, WallpaperSpec.decode(own.encode()))
        assertEquals(WallpaperSpec(own.file, dim = 60, x = 0, y = 100, zoom = 300), WallpaperSpec.decode("${own.file}|99|-4|500|900"))
    }

    @Test
    fun aStoredValueThatIsNotOursIsRefused() {
        assertNull(WallpaperSpec.decode(null))
        assertNull(WallpaperSpec.decode(""))
        assertNull(WallpaperSpec.decode("../shared_prefs/x.jpg|0|50|50|100"))
        assertNull(WallpaperSpec.decode("${own.file}|a|50|50|100"))
        assertNull(WallpaperSpec.decode("${own.file}|0|50|50"))
    }

    @Test
    fun picturesFollowTheirPagesWhenTheyAreRenumberedEvenWhenTwoSwap() {
        val preferences = FakePreferences()
        val store = PageWallpaperStore(preferences)
        store.setPage(1, own)
        store.setPage(2, other)
        store.setMode("work", own)
        SharedPreferencesFocusStore(preferences).renumber(mapOf(1 to 2, 2 to 1))
        assertEquals(mapOf(1 to other, 2 to own), store.pages())
        assertEquals(mapOf("work" to own), store.modes())
    }

    @Test
    fun aRemovedPageAndADeletedModeTakeTheirPicturesWithThem() {
        val preferences = FakePreferences()
        val store = PageWallpaperStore(preferences)
        store.setPage(1, own)
        store.setPage(2, other)
        store.setMode("work", own)
        store.setMode("gone", other)
        val focus = SharedPreferencesFocusStore(preferences)
        focus.forgetPageWallpapers(setOf(2))
        focus.forgetModesMissingFrom(FocusSnapshot(isReadable = true, modes = listOf(FocusMode("work", "Work", false))))
        assertEquals(mapOf(1 to own), store.pages())
        assertEquals(mapOf("work" to own), store.modes())
        assertEquals(setOf(own.file), store.files())
    }

    @Test
    fun aReadThatFailedForgetsNoModesPicture() {
        val preferences = FakePreferences()
        val store = PageWallpaperStore(preferences)
        store.setMode("work", own)
        SharedPreferencesFocusStore(preferences).forgetModesMissingFrom(FocusSnapshot(isReadable = false, modes = emptyList()))
        assertEquals(mapOf("work" to own), store.modes())
    }

    @Test
    fun theSystemWallpaperNeverShowsBetweenTwoPictures() {
        // With a picture ahead the one behind stays whole; with none it fades out with the scroll.
        assertEquals(1f, WallpaperPlan.leavingAlpha(hasNext = true, fraction = 0.7f), 0f)
        assertEquals(0.3f, WallpaperPlan.leavingAlpha(hasNext = false, fraction = 0.7f), 0.001f)
    }

    @Test
    fun picturesDriftWithinTheirMarginAndRestInTheMiddle() {
        val margin = 80f
        assertEquals(-40f, WallpaperPlan.leavingX(margin, 0f), 0f)
        assertEquals(-80f, WallpaperPlan.leavingX(margin, 1f), 0f)
        assertEquals(0f, WallpaperPlan.arrivingX(margin, 0f), 0f)
        assertEquals(-40f, WallpaperPlan.arrivingX(margin, 1f), 0f)
    }

    @Test
    fun aCropCoversTheScreenAndStaysInsideThePicture() {
        // A wide picture on a tall screen: the whole height, a slice across.
        val middle = WallpaperPlan.crop(400, 200, 100, 200, 50, 50, 100)
        assertEquals(listOf(150f, 0f, 250f, 200f), middle.toList())
        val end = WallpaperPlan.crop(400, 200, 100, 200, 100, 0, 200)
        assertEquals(listOf(350f, 0f, 400f, 100f), end.toList())
    }

    @Test
    fun aBrightPictureUnderWhiteLabelsStartsDimmedAndOthersDoNot() {
        assertEquals(0, WallpaperPlan.startingDim(0.2f, lightText = true))
        assertEquals(0, WallpaperPlan.startingDim(0.9f, lightText = false))
        val white = WallpaperPlan.startingDim(1f, lightText = true)
        assertTrue("$white", white in 40..WallpaperSpec.MAX_DIM)
        assertTrue(WallpaperPlan.startingDim(0.5f, lightText = true) in 1 until white)
        // The dim it picks brings the picture under the limit.
        assertTrue(1.0 * Math.pow(1.0 - white / 100.0, 2.2) <= 0.3)
    }

    @Test
    fun luminanceRunsFromBlackToWhite() {
        assertEquals(0f, WallpaperPlan.luminance(0xFF000000.toInt()), 0.001f)
        assertEquals(1f, WallpaperPlan.luminance(0xFFFFFFFF.toInt()), 0.001f)
    }
}
