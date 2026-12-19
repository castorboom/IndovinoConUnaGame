package it.indovinoconuna.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceTest {
    @Test
    fun `riconosce la TV anche senza leanback`() {
        assertTrue(isTvDevice(leanback = true, televisionMode = false, touchscreen = true))
        assertTrue(isTvDevice(leanback = false, televisionMode = true, touchscreen = true))
        assertTrue(isTvDevice(leanback = false, televisionMode = false, touchscreen = false))
        assertFalse(isTvDevice(leanback = false, televisionMode = false, touchscreen = true))
    }

    @Test
    fun `sulla TV la tela è sempre 1920 per 1080`() {
        listOf(1280 to 720, 1920 to 1080, 3840 to 2160).forEach { (w, h) ->
            val info = windowInfo(tv = true, w, h, tvDensity(w, h))
            assertEquals(WindowInfo(FormFactor.Tv, 1920, 1080), info)
        }
        assertEquals(1f, tvDensity(1920, 1080), 0f)
    }

    @Test
    fun `una TV che non è 16 a 9 non taglia i lati`() {
        assertEquals(1920, windowInfo(tv = true, 1024, 768, tvDensity(1024, 768)).widthDp)
        assertEquals(1080, windowInfo(tv = true, 2560, 1080, tvDensity(2560, 1080)).heightDp)
    }

    @Test
    fun `telefono e tablet si distinguono dal lato corto`() {
        assertEquals(FormFactor.Phone, windowInfo(false, 2400, 1080, 2.75f).form)
        assertEquals(FormFactor.Tablet, windowInfo(false, 1600, 2560, 2f).form)
        assertTrue(windowInfo(false, 2400, 1080, 2.75f).landscape)
    }

    @Test
    fun `le forme delle pagine sul touch`() {
        val phone = windowInfo(false, 1080, 2220, 3f)
        assertTrue(phone.narrow && !phone.compact && !phone.wide)
        val lying = windowInfo(false, 2220, 1080, 3f)
        assertTrue(lying.compact && !lying.narrow && !lying.wide)
        val tablet = windowInfo(false, 1280, 800, 1f)
        assertTrue(tablet.wide && !tablet.compact && !tablet.narrow)
        val tv = windowInfo(true, 1920, 1080, 1f)
        assertFalse(tv.wide || tv.compact || tv.narrow)
    }

    @Test
    fun `con i caratteri ingranditi i titoli crescono poco e i testi no`() {
        assertEquals(TvType, indType(FormFactor.Tv, 2f))
        assertEquals(PhoneType, indType(FormFactor.Phone, 1f))
        val big = indType(FormFactor.Phone, 1.3f)
        assertEquals(PhoneType.body, big.body)
        assertEquals(PhoneType.displayL.fontSize.value * 1.15f, big.displayL.fontSize.value * 1.3f, .01f)
    }

    @Test
    fun `livello di animazione`() {
        val gb = 1_000_000_000L
        assertEquals(MotionLevel.Reduced, motionLevel(0f, lowRam = true, tv = true, totalRam = gb))
        assertEquals(MotionLevel.Lite, motionLevel(1f, lowRam = true, tv = false, totalRam = 8 * gb))
        assertEquals(MotionLevel.Lite, motionLevel(1f, lowRam = false, tv = true, totalRam = 3 * gb / 2))
        assertEquals(MotionLevel.Full, motionLevel(1f, lowRam = false, tv = true, totalRam = 19 * gb / 10))
        assertEquals(MotionLevel.Full, motionLevel(1f, lowRam = false, tv = false, totalRam = gb))
    }

    @Test
    fun `gli scatti prolungati si riconoscono, quelli isolati no`() {
        val good = JankMeter(frames = 10, slowNanos = 100)
        assertFalse((0 until 100).any { good.add(if (it % 3 == 0) 200 else 50) })
        val bad = JankMeter(frames = 10, slowNanos = 100)
        val results = (0 until 12).map { bad.add(if (it < 4) 50 else 200) }
        assertEquals(listOf(9, 10, 11), results.indices.filter { results[it] })
    }

    @Test
    fun `lo scorrimento lascia l'elemento fuori dall'overscan`() {
        assertEquals(0f, scrollToReveal(200f, 88f, 1080f, 64f), 0f)
        assertEquals(-54f, scrollToReveal(10f, 88f, 1080f, 64f), 0f)
        assertEquals(72f, scrollToReveal(1000f, 88f, 1080f, 64f), 0f)
        // Più alto dello schermo: si allinea senza oscillare.
        assertEquals(0f, scrollToReveal(-50f, 1300f, 1080f, 64f), 0f)
        assertEquals(40f, scrollToReveal(40f, 1080f, 1080f, 64f), 0f)
    }
}
