package it.indovinoconuna.app.core.text

import java.text.Normalizer
import java.util.Locale

/*
 * Niente \s, \b e \w: il motore regex di Android li tratta come Unicode, la JVM dei
 * test no, e JavaScript (il riferimento) fa una terza cosa. Le classi sono esplicite.
 */
private const val WS =
    "\\t\\n\\u000B\\f\\r\\u0020\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"
private const val S = "[$WS]"

/** Il punto di JavaScript: tutto tranne i fine riga. */
private const val ANY = "[^\\n\\r\\u2028\\u2029]"
private const val START = "(?<![A-Za-z0-9_])"
private const val END = "(?![A-Za-z0-9_])"

private val spaces = Regex("$S+")
private val notAlnum = Regex("[^a-z0-9]+")
private val brackets = Regex("$S*[(\\[]$ANY*\\z")
private val dashSuffix = Regex("$S+-$S+$ANY*\\z")
private val artistSeparator = Regex(
    "$S*(?:,|&|${START}feat\\.?|${START}ft\\.?|${START}con$END|${START}with$END)$S*",
    RegexOption.IGNORE_CASE,
)
private val alternate = Regex(
    "$START(?:rmx|remix|mix|unplugged|reprise|remaster(?:ed)?|live|version|versione|edit|concert|concerto|studio|" +
        "registrazione|dal vivo|strumentale|instrumental|karaoke|acoustic|acustica|demo)$END",
    RegexOption.IGNORE_CASE,
)

internal fun isJsSpace(c: Char): Boolean = when (c.code) {
    0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0xA0, 0x1680, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000, 0xFEFF -> true
    else -> c.code in 0x2000..0x200A
}

internal fun String.jsTrim(): String = trim(::isJsSpace)

internal fun String.collapseSpaces(): String = replace(spaces, " ")

/** Minuscole, senza accenti né punteggiatura: "Max Gazzè" → "max gazze". */
fun normalize(value: String): String {
    val plain = StringBuilder(value.length)
    for (c in Normalizer.normalize(value, Normalizer.Form.NFD)) {
        when (c.category) {
            CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK -> Unit
            else -> plain.append(c)
        }
    }
    return plain.toString().lowercase(Locale.ROOT).replace("&", " e ").replace(notAlnum, " ").trim(' ')
}

/** Titolo senza suffissi tipo "(Remastered)", "[Live]", " - Radio Edit". */
fun baseTitle(title: String): String {
    val cut = title.replaceFirst(brackets, "").replaceFirst(dashSuffix, "").jsTrim()
    return cut.ifEmpty { title.jsTrim() }
}

/** Primo artista di una collaborazione: "Elisa & Tizio" → "Elisa". */
fun primaryArtist(artist: String): String {
    val first = artistSeparator.find(artist)?.let { artist.substring(0, it.range.first) } ?: artist
    return first.jsTrim().ifEmpty { artist.jsTrim() }
}

/** Versioni alternative (live, remix, …) che renderebbero ambigua la risposta. */
fun isAlternateVersion(title: String): Boolean = alternate.containsMatchIn(title)

/** Le opzioni sono «Artista – Titolo»: restituisce titolo e artista (null se manca). */
fun splitOption(label: String): Pair<String, String?> {
    val at = label.indexOf(" – ")
    return if (at < 0) label to null else label.substring(at + 3) to label.substring(0, at)
}

/** Stesso hash del sito, così ogni nome ha lo stesso colore ovunque. */
fun stableHash(text: String): Long {
    var h = 0L
    var i = 0
    while (i < text.length) {
        h = (h * 31 + text[i].code) and 0xFFFFFFFFL
        i += Character.charCount(text.codePointAt(i))
    }
    return h
}
