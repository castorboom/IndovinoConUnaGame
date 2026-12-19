package it.indovinoconuna.app.core.rooms

/**
 * Ora del server, ancorata a un orologio che scorre soltanto in avanti. Lo scarto dato dall'SDK vale per
 * l'istante del collegamento: se poi il box TV corregge la sua ora, sommarlo a quella nuova darebbe round
 * già scaduti o infiniti.
 */
internal class ServerClock(private val wall: () -> Long, private val monotonic: () -> Long) {
    private var anchor = wall() - monotonic()

    /** [offset]: ora del server meno ora di sistema, appena misurato. */
    fun onOffset(offset: Long) {
        anchor = wall() + offset - monotonic()
    }

    fun now(): Long = monotonic() + anchor
}
