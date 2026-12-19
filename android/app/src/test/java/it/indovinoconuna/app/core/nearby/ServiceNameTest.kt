package it.indovinoconuna.app.core.nearby

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceNameTest {
    @Test
    fun `codice e dispositivo fanno andata e ritorno`() {
        assertEquals("AB2D TV del salotto", serviceName("AB2D", "TV del salotto"))
        assertEquals(NearbyGame("AB2D", "TV del salotto"), parseServiceName("AB2D TV del salotto"))
    }

    @Test
    fun `un nome lungo sta nei limiti senza spezzare i caratteri`() {
        val name = serviceName("AB2D", "🎸".repeat(40))
        assertTrue(name.toByteArray().size <= 56)
        assertEquals("AB2D " + "🎸".repeat(12), name)
    }

    @Test
    fun `senza nome del dispositivo resta il codice`() {
        assertEquals("AB2D", serviceName("AB2D", " \n"))
        assertEquals(NearbyGame("AB2D", "un dispositivo vicino"), parseServiceName("AB2D"))
        assertEquals(NearbyGame("AB2D", "un dispositivo vicino"), parseServiceName("AB2D \u202E"))
    }

    @Test
    fun `scarta i nomi che non sono nostri`() {
        listOf("", "AB2", "ab2d Salotto", "AB1D Salotto", "AB0D Salotto", "AB2DE Salotto", "Stampante HP", "A\$2D x", "AB2D/../x")
            .forEach { assertNull(it, parseServiceName(it)) }
    }

    @Test
    fun `il nome del dispositivo è testo non fidato`() {
        assertEquals("Salotto evil", cleanHost("Salotto\u202E\n\t evil\u0000"))
        assertEquals(32, cleanHost("x".repeat(10_000)).length)
        assertEquals("", cleanHost("\uD83C"))
    }

    @Test
    fun `la marca non si ripete`() {
        assertEquals("Samsung SM-A536B", modelLabel("samsung", "SM-A536B"))
        assertEquals("TCL Smart TV", modelLabel("TCL", "TCL Smart TV"))
    }
}
