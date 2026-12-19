package it.indovinoconuna.app.core.text

import it.indovinoconuna.app.core.model.Track
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.sign

/** Lingua del titolo, per proporre alternative che non si scartino a colpo d'occhio. Uguale a src/lib/language.ts. */
enum class Language { It, Other }

private fun words(list: String): Set<String> = list.split(' ').toHashSet()

/** Parole comuni solo in italiano (senza accenti, come le lascia [normalize]). */
private val ITALIAN = words(
    "a in no su le o all dell dall nell sull quell quel quegli bel il lo gli i un uno una di del dello della " +
    "dei degli delle al allo alla ai agli alle dal dalla dai nel nella nei nelle sul sulla sui col e ed che " +
    "chi cui non piu ma perche quando quanto quanti come dove mai sempre ancora senza con per tra fra se sei " +
    "sono siamo siete e era ero eri ho hai ha abbiamo avete hanno avevo sara saro sarai vorrei voglio vuoi " +
    "vuole posso puoi puo devo devi fare fai faccio fa dire dimmi dammi vieni vado vai va andare mi ti ci vi " +
    "si me te noi voi io tu lui lei loro mio mia miei mie tuo tua tuoi tue suo sua nostro nostra questo questa " +
    "quello quella quelli amore cuore vita notte giorno giorni sole mare cielo luna stella stelle mondo donna " +
    "donne uomo uomini ragazzo ragazza ragazzi bambino bambina anima occhi mano mani bacio baci acqua fuoco " +
    "vento estate inverno primavera citta strada casa canzone canzoni musica parole sogno sogni tempo bella " +
    "bello bellissima grande piccolo piccola nuovo nuova ultimo ultima primo prima solo sola insieme tutto " +
    "tutta tutti tutte niente nulla qualcosa ciao buongiorno addio grazie oggi domani ieri adesso ora allora " +
    "poi gia qui qua cosi bene male meglio troppo tanto poco molto anche fino due tre cento mille anni balla " +
    "ballo ballare canta cantare amare amo ami ama amarti vivere morire volare sognare correre parlami ricordi " +
    "ricordati",
)

/** Parole comuni in inglese, spagnolo, francese e tedesco, ma non in italiano. */
private val OTHER = words(
    "the a an of and or to in on at for from with without into is are was were be been am not no do does did " +
    "dont cant wont aint its im ive youre ill i you he she it we they my your his her our their me him us them " +
    "this that these those what who why how when where all every some any more love baby heart life night day " +
    "days sun sea sky moon star stars world woman women man men boy boys girl girls child soul eyes hand kiss " +
    "fire water wind summer winter city street home house song music words dream dreams time beautiful little " +
    "big new last first only alone together everything nothing something hello goodbye thank please today " +
    "tomorrow yesterday now then here there up down out over under back away never always forever again still " +
    "just like one two three hundred thousand dance dancing sing singing want wanna gonna need know feel live " +
    "die fly run go get got let make take give tell say come stay black white blue red rock roll party king " +
    "queen good bad crazy young old high sweet el los las y con mi tu su que por para muy mas yo corazon vida " +
    "noche dia mundo mujer te quiero amor sin esta este soy eres le les des du et je ne pas une dans pour avec " +
    "sur qui moi toi mon ma ta jour nuit monde amour der die das und ich du nicht ist mit",
)

private val ITALIAN_TAGS = Regex("^(italiani|cantautori|sanremo)$|cantautori italiani")
private const val OTHER_TAG = "internazionale"

private val number = Regex("^\\d+$")
private val foreignHint = Regex("[jkwxy]|th|sh|oo|ee|ck|ght|[^aeiou]$")
private val italianHint =
    Regex("zione|mente|ezza|ita|are|ere|ire|ato|ata|ati|ando|endo|etto|etta|ino|ina|gli|cchi|glia")

/** Positivo = italiano, negativo = straniero, 0 = non si capisce. */
private fun titleScore(title: String): Int {
    // «(From "Robin Hood")» e «(feat. …)» non fanno parte del titolo.
    val list = normalize(baseTitle(title)).split(' ').filter { it.isNotEmpty() }
    var score = 0
    for (word in list) {
        val italian = word in ITALIAN
        // In entrambi gli elenchi («in», «a», «no», «me»…) da sola non dice nulla.
        if (italian == (word in OTHER)) continue
        score += if (italian) 2 else -2
    }
    if (score != 0) return score
    // Nessuna parola nota: quasi tutte le parole italiane finiscono per vocale e non usano queste lettere.
    for (word in list) {
        if (word.length < 3 || number.matches(word)) continue
        if (foreignHint.containsMatchIn(word)) score -= 1 else if (italianHint.containsMatchIn(word)) score += 1
    }
    return score
}

private fun tagScore(tags: List<String>): Int = when {
    OTHER_TAG in tags -> -1
    tags.any(ITALIAN_TAGS::containsMatchIn) -> 1
    else -> 0
}

/**
 * Riconosce la lingua di ogni titolo di una raccolta. Conta prima il titolo, che è ciò che si legge: un brano
 * inglese di un artista italiano va con gli stranieri. Se non basta, i tag e poi gli altri brani dell'artista.
 */
fun languageOf(songs: List<Track>, tags: (Track) -> List<String> = { emptyList() }): (Track) -> Language {
    class Clues(track: Track) {
        val title = titleScore(track.title)
        val tag = tagScore(tags(track))
        val artist = normalize(primaryArtist(track.artist))
    }

    val known = IdentityHashMap<Track, Clues>(songs.size * 2)
    fun clues(track: Track) = known.getOrPut(track) { Clues(track) }

    val artists = HashMap<String, Int>()
    for (song in songs) {
        val clue = clues(song)
        artists[clue.artist] = (artists[clue.artist] ?: 0) + clue.title.sign + 2 * clue.tag
    }
    return { track ->
        val clue = clues(track)
        // Una parola nota decide; un indizio debole cede ai tag e all'artista.
        val score = when {
            abs(clue.title) >= 2 -> clue.title
            clue.tag != 0 -> clue.tag
            else -> artists[clue.artist]?.takeIf { it != 0 } ?: clue.title
        }
        if (score < 0) Language.Other else Language.It
    }
}
