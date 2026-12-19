package it.indovinoconuna.app.core.nearby

import it.indovinoconuna.app.core.party.CODE_LENGTH
import it.indovinoconuna.app.core.party.cleanCode

/** Un nome mDNS sta in 63 byte; il sistema ne usa qualcuno per « (2)» quando il nome è già preso. */
private const val MAX_NAME_BYTES = 56
private const val MAX_HOST = 32
private const val UNNAMED = "un dispositivo vicino"

/** «ABCD Salotto»: il codice della stanza e il nome del dispositivo che ospita. */
internal fun serviceName(code: String, host: String): String {
    var name = "$code ${cleanHost(host)}".trimEnd()
    while (name.toByteArray().size > MAX_NAME_BYTES) name = name.dropLast(if (name.last().isLowSurrogate()) 2 else 1)
    return name.trimEnd()
}

/** Il contrario di [serviceName]. Sulla rete può annunciarsi chiunque: null se non è un nome dei nostri. */
internal fun parseServiceName(name: String): NearbyGame? {
    val code = name.take(CODE_LENGTH)
    if (code.length < CODE_LENGTH || cleanCode(code) != code) return null
    if (name.length > CODE_LENGTH && name[CODE_LENGTH] != ' ') return null
    return NearbyGame(code, cleanHost(name.drop(CODE_LENGTH)).ifEmpty { UNNAMED })
}

/** Una riga corta, senza caratteri invisibili o che cambiano il verso del testo. */
internal fun cleanHost(input: String): String {
    val text = input.take(MAX_HOST * 4)
    val visible = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        i += Character.charCount(cp)
        when (Character.getType(cp).toByte()) {
            Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED,
            Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SPACE_SEPARATOR,
            -> visible.append(' ')
            else -> visible.appendCodePoint(cp)
        }
    }
    val cut = visible.split(' ').filter { it.isNotEmpty() }.joinToString(" ").take(MAX_HOST)
    return (if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut).trim()
}

/** «Samsung» e «SM-A536B» → «Samsung SM-A536B»; la marca non si ripete se il modello la contiene già. */
internal fun modelLabel(manufacturer: String, model: String): String =
    if (model.startsWith(manufacturer, ignoreCase = true)) model
    else "${manufacturer.replaceFirstChar { it.uppercaseChar() }} $model"
