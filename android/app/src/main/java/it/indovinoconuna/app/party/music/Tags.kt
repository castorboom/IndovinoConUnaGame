package it.indovinoconuna.app.party.music

import it.indovinoconuna.app.core.catalog.GameTag
import it.indovinoconuna.app.core.catalog.TagIndex
import it.indovinoconuna.app.core.party.MAX_ROUNDS
import it.indovinoconuna.app.core.party.MIN_ROUNDS
import it.indovinoconuna.app.core.party.ROUND_CHOICES
import it.indovinoconuna.app.core.storage.LocalStore
import it.indovinoconuna.app.core.storage.read
import it.indovinoconuna.app.core.storage.write

private const val LAST_TAGS_KEY = "icu:party-tags:v1"

/** Quante canzoni al massimo con i tag scelti (servono abbastanza brani); nessun tag = tutto il catalogo. */
fun maxRounds(index: TagIndex, selected: List<String>): Int =
    if (index.tags.isEmpty()) MAX_ROUNDS else minOf(playable(index, selected), MAX_ROUNDS)

/** Perché qualche numero di canzoni non si può scegliere; null se si possono scegliere tutti quelli rapidi. */
fun roundsHint(index: TagIndex, selected: List<String>): String? {
    val most = maxRounds(index, selected)
    if (most >= ROUND_CHOICES.last()) return null
    return when {
        selected.isEmpty() && most < MIN_ROUNDS -> "Nel catalogo ci sono $most brani: ne servono almeno $MIN_ROUNDS."
        selected.isEmpty() -> "Nel catalogo ci sono $most brani: al massimo $most canzoni per partita."
        most < MIN_ROUNDS -> "Con questi tag ci sono solo $most brani: aggiungi altri album."
        else -> "Con questi album ci sono $most brani: al massimo $most canzoni per partita."
    }
}

/** Tag ancora esistenti fra quelli salvati (un tag può sparire ripubblicando il catalogo). */
fun keepExisting(selected: List<String>, tags: List<GameTag>): List<String> =
    selected.filter { name -> tags.any { it.name == name } }

/** Ultimi tag usati, per riproporli alla partita successiva. */
fun loadLastTags(store: LocalStore): List<String> = store.read<List<String>>(LAST_TAGS_KEY).orEmpty()

fun saveLastTags(store: LocalStore, tags: List<String>) {
    store.write<List<String>>(LAST_TAGS_KEY, tags)
}

internal fun playable(index: TagIndex, selected: List<String>): Int =
    if (selected.isEmpty()) index.total else index.count(selected)

internal fun toggled(selected: List<String>, name: String): List<String> =
    if (name in selected) selected - name else selected + name

/**
 * Album in vista prima di «Mostra tutti»: i primi [size], più quelli già scelti.
 * Con [fixed] restano comunque [size] (i già scelti prendono il posto degli ultimi), così col telecomando
 * i comandi sotto la griglia distano sempre le stesse righe.
 */
internal fun shelfTags(tags: List<GameTag>, chosen: List<String>, size: Int, fixed: Boolean): List<GameTag> {
    val first = tags.take(size)
    val extra = tags.drop(size).filter { it.name in chosen }
    if (!fixed) return first + extra
    val out = first.filter { it.name !in chosen }.takeLast(extra.size).toSet()
    val stay = first.filter { it !in out }
    return stay + extra.take(size - stay.size)
}

internal fun songs(n: Int): String = if (n == 1) "1 brano" else "$n brani"

internal fun years(tag: GameTag): String? = when {
    tag.from == null || tag.to == null -> null
    tag.from == tag.to -> "${tag.from}"
    else -> "${tag.from}–${tag.to}"
}

internal fun choiceSummary(index: TagIndex, selected: List<String>): String {
    val count = songs(playable(index, selected))
    return when (selected.size) {
        0 -> "$count: nessun album scelto, si gioca con tutto il catalogo"
        1 -> "$count da questo album"
        else -> "$count da ${selected.size} album"
    }
}

/** I nomi dei tag sono minuscoli («anni 80»): si mostrano con le iniziali maiuscole. */
internal fun tagTitle(name: String): String = buildString {
    var inWord = false
    for (ch in name) {
        append(if (inWord) ch else ch.titlecaseChar())
        inWord = ch.isLetterOrDigit() || ch == '\'' || ch == '’'
    }
}

/** Tinta stabile per nome: la copertina di riserva di un tag senza immagini. */
internal fun hue(name: String): Int {
    var h = 0
    // Come sul sito: di ogni emoji conta solo la prima metà.
    for (ch in name) if (!ch.isLowSurrogate()) h = (h * 31 + ch.code) % 360
    return h
}
