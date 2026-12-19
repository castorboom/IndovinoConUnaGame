package it.indovinoconuna.app.core.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlsTest {
    @Test
    fun `accetta solo https sugli host previsti`() {
        val ok = "https://audio-ssl.itunes.apple.com/a.m4a"
        assertEquals(ok, httpsUrl(ok, PREVIEW_HOSTS))
        for (bad in listOf(null, "", "http://audio-ssl.itunes.apple.com/a.m4a", "https://evil.example/a.m4a", "https://apple.com.evil.example/a.m4a", "https://notapple.com/a", "javascript:alert(1)")) {
            assertNull(bad, httpsUrl(bad, PREVIEW_HOSTS))
        }
    }

    @Test
    fun `accetta solo copertine https su mzstatic`() {
        val ok = "https://is1-ssl.mzstatic.com/a.jpg"
        assertEquals(ok, safeArtwork(ok))
        assertNull(safeArtwork("https://evil.example/mzstatic.com/a.jpg"))
        assertNull(safeArtwork("javascript:alert(1)"))
        assertNull(safeArtwork("$ok?" + "x".repeat(400)))
    }

    @Test
    fun `verso il database vale la regola più stretta`() {
        assertEquals("https://is1-ssl.mzstatic.com/a.jpg", ruleSafeArtwork("https://is1-ssl.mzstatic.com/a.jpg"))
        assertEquals("https://a.b.mzstatic.com/x", safeArtwork("https://a.b.mzstatic.com/x"))
        assertNull(ruleSafeArtwork("https://a.b.mzstatic.com/x"))
        assertNull(ruleSafeArtwork("https://is1-ssl.mzstatic.com:8443/x"))
        assertNull(ruleSafeArtwork(""))
    }

    @Test
    fun `cambia misura alla copertina`() {
        assertEquals("https://a.mzstatic.com/x/300x300bb.jpg", thumb("https://a.mzstatic.com/x/600x600bb.jpg", 300))
        assertEquals("https://a.mzstatic.com/x.jpg", thumb("https://a.mzstatic.com/x.jpg", 300))
    }
}
