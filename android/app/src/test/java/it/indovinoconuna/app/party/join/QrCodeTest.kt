package it.indovinoconuna.app.party.join

import com.google.mlkit.common.MlKitException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class QrCodeTest {
    private fun code(content: String, host: String = "indovinoconuna.it") = roomCodeFromQr(content, host)

    @Test
    fun `accetta i link del sito e il solo codice`() {
        listOf(
            "https://indovinoconuna.it/party/play/AB2D",
            "https://www.indovinoconuna.it/party/play/AB2D/",
            "HTTPS://INDOVINOCONUNA.IT/party/play/ab2d",
            "http://indovinoconuna.it/party/play/AB2D?x=1#y",
            " AB2D\n",
            "ab2d",
        ).forEach { assertEquals(it, "AB2D", code(it)) }
        assertEquals("AB2D", code("http://10.0.2.2:5173/party/play/AB2D", "10.0.2.2:5173"))
    }

    @Test
    fun `rifiuta tutto il resto`() {
        listOf(
            "",
            "ciao",
            "AB1D",
            "AB-2D",
            "AB2DE",
            "https://example.com/party/play/AB2D",
            "https://indovinoconuna.it.example.com/party/play/AB2D",
            "https://indovinoconuna.it@example.com/party/play/AB2D",
            "https://x@indovinoconuna.it/party/play/AB2D",
            "https://indovinoconuna.it:8443/party/play/AB2D",
            "https://indovinoconuna.it/party/play",
            "https://indovinoconuna.it/party/play/",
            "https://indovinoconuna.it/party/play/AB2DE",
            "https://indovinoconuna.it/party/play/AB2D/altro",
            "https://indovinoconuna.it/party/play/altro/AB2D",
            "https://indovinoconuna.it/party/screen/AB2D",
            "https://indovinoconuna.it/admin/play/AB2D",
            "javascript:AB2D",
            "intent://indovinoconuna.it/party/play/AB2D",
            "//indovinoconuna.it/party/play/AB2D",
            "WIFI:T:WPA;S:AB2D;P:segreta;;",
            "https://indovinoconuna.it/party/play/AB2D?" + "x".repeat(500),
            "https://indovinoconuna.it/party play/AB2D",
        ).forEach { assertNull(it, code(it)) }
    }

    @Test
    fun `chiudere lo scanner non è un errore`() {
        assertNull(scanProblem(scanFailure(MlKitException.CODE_SCANNER_CANCELLED)))
        assertEquals(ScanResult.Preparing, scanFailure(MlKitException.CODE_SCANNER_UNAVAILABLE))
        assertEquals(ScanResult.Failed, scanFailure(MlKitException.CODE_SCANNER_GOOGLE_PLAY_SERVICES_VERSION_TOO_OLD))
        assertEquals(ScanResult.Failed, scanFailure(null))
        listOf(ScanResult.Preparing, ScanResult.Failed, ScanResult.Read("x")).forEach { assertNotNull(scanProblem(it)) }
    }
}
