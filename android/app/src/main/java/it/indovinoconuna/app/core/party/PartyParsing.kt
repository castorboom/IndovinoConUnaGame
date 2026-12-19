package it.indovinoconuna.app.core.party

import it.indovinoconuna.app.core.model.Answer
import it.indovinoconuna.app.core.model.PartyMode
import it.indovinoconuna.app.core.model.Phase
import it.indovinoconuna.app.core.model.Player
import it.indovinoconuna.app.core.model.Reveal
import it.indovinoconuna.app.core.model.RoomState
import it.indovinoconuna.app.core.model.Score
import it.indovinoconuna.app.core.model.ScreenAudio
import it.indovinoconuna.app.core.model.ScreenPlayer
import it.indovinoconuna.app.core.model.ScreenSnapshot
import it.indovinoconuna.app.core.net.PREVIEW_HOSTS
import it.indovinoconuna.app.core.net.httpsUrl
import it.indovinoconuna.app.core.net.safeArtwork
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * Validazione dei dati letti dal database: mai fidarsi della rete.
 * Su Android gli array possono arrivare come List o Map e i numeri come Long o Double.
 */

const val MAX_SCREEN_PLAYERS = 30
const val MAX_OPTION = 160
const val MAX_TITLE = 200
const val MAX_SNAPSHOT = 12_000

private fun str(value: Any?, max: Int): String? = (value as? String)?.takeIf { it.length <= max }

private fun num(value: Any?): Double? = (value as? Number)?.toDouble()?.takeIf { it.isFinite() }

private fun long(value: Any?): Long? = value as? Long ?: num(value)?.toLong()

private fun int(value: Any?): Int? = num(value)?.toInt()

private fun fourOptions(values: List<Any?>): List<String>? =
    values.mapNotNull { str(it, MAX_OPTION) }.takeIf { values.size == 4 && it.size == 4 }

private fun parseReveal(value: Any?): Reveal? {
    val map = value as? Map<*, *> ?: return null
    return Reveal(
        correct = int(map["correct"]) ?: return null,
        title = str(map["title"], MAX_TITLE) ?: return null,
        artist = str(map["artist"], MAX_TITLE) ?: return null,
        artwork = safeArtwork(map["artwork"] as? String),
    )
}

fun parseState(value: Any?): RoomState? {
    val map = value as? Map<*, *> ?: return null
    val options = when (val raw = map["options"]) {
        is List<*> -> raw
        is Map<*, *> -> raw.entries.sortedBy { it.key.toString().toIntOrNull() ?: Int.MAX_VALUE }.map { it.value }
        else -> null
    }
    return RoomState(
        phase = Phase.of(map["phase"] as? String) ?: return null,
        round = int(map["round"]) ?: return null,
        total = int(map["total"]) ?: return null,
        roundId = str(map["roundId"], 8),
        options = options?.let(::fourOptions),
        startedAt = long(map["startedAt"]),
        durationMs = long(map["durationMs"]),
        reveal = parseReveal(map["reveal"]),
    )
}

fun parsePlayer(value: Any?): Player? {
    val map = value as? Map<*, *> ?: return null
    return Player(
        name = str(map["name"], MAX_NAME) ?: return null,
        avatar = str(map["avatar"], 8) ?: return null,
        joinedAt = long(map["joinedAt"]) ?: return null,
    )
}

private fun parseScore(value: Any?): Score? {
    val map = value as? Map<*, *> ?: return null
    return Score(
        score = int(map["score"]) ?: return null,
        delta = int(map["delta"]) ?: return null,
        correct = map["correct"] == true,
        streak = int(map["streak"]) ?: return null,
    )
}

fun parseAnswer(value: Any?): Answer? {
    val map = value as? Map<*, *> ?: return null
    return Answer(choice = int(map["choice"]) ?: return null, at = long(map["at"]) ?: return null)
}

private fun <T : Any> parseMap(value: Any?, parse: (Any?) -> T?): Map<String, T> {
    val out = LinkedHashMap<String, T>()
    for ((key, raw) in value as? Map<*, *> ?: return out) {
        if (key is String) parse(raw)?.let { out[key] = it }
    }
    return out
}

fun parsePlayers(value: Any?): Map<String, Player> = parseMap(value, ::parsePlayer)

fun parseScores(value: Any?): Map<String, Score> = parseMap(value, ::parseScore)

fun parseAnswers(value: Any?): Map<String, Answer> = parseMap(value, ::parseAnswer)

// ---- Istantanea per lo Schermo ----------------------------------------------

/** JSON → valori Kotlin semplici. Oltre la profondità prevista si taglia: un JSON ostile non deve esaurire lo stack. */
private fun plain(element: JsonElement?, depth: Int = 0): Any? = when (element) {
    null, JsonNull -> null
    is JsonPrimitive -> when {
        element.isString -> element.content
        element.content == "true" -> true
        element.content == "false" -> false
        else -> element.content.toLongOrNull() ?: element.content.toDoubleOrNull()
    }
    is JsonArray -> if (depth > 4) null else element.map { plain(it, depth + 1) }
    is JsonObject -> if (depth > 4) null else element.mapValues { plain(it.value, depth + 1) }
}

private fun parseScreenPlayer(value: Any?): ScreenPlayer? {
    val map = value as? Map<*, *> ?: return null
    return ScreenPlayer(
        id = str(map["id"], 128) ?: return null,
        name = str(map["name"], MAX_NAME) ?: return null,
        avatar = str(map["avatar"], 8) ?: return null,
        score = int(map["score"]) ?: return null,
        delta = int(map["delta"]) ?: return null,
        streak = int(map["streak"]) ?: return null,
        position = int(map["position"]) ?: return null,
    )
}

private fun parseScreenAudio(value: Any?): ScreenAudio? {
    val map = value as? Map<*, *> ?: return null
    return ScreenAudio(
        id = str(map["id"], 40) ?: return null,
        src = httpsUrl(map["src"] as? String, PREVIEW_HOSTS) ?: return null,
        limit = int(map["limit"])?.coerceIn(0, 30) ?: return null,
        playing = map["playing"] == true,
    )
}

/** Valida un'istantanea ricevuta: la sorgente non è fidata. */
fun parseSnapshot(json: String?): ScreenSnapshot? {
    if (json == null || json.length > MAX_SNAPSHOT) return null
    val map = plain(runCatching { Json.parseToJsonElement(json) }.getOrNull()) as? Map<*, *> ?: return null
    return ScreenSnapshot(
        mode = PartyMode.entries.firstOrNull { it.wire == map["mode"] } ?: return null,
        phase = Phase.of(map["phase"] as? String) ?: return null,
        round = int(map["round"]) ?: return null,
        total = int(map["total"]) ?: return null,
        players = (map["players"] as? List<*> ?: return null).take(MAX_SCREEN_PLAYERS).mapNotNull(::parseScreenPlayer),
        screenAudio = map["screenAudio"] == true,
        code = (map["code"] as? String)?.takeIf { it.length == CODE_LENGTH && cleanCode(it) == it },
        options = (map["options"] as? List<*>)?.let(::fourOptions),
        answered = int(map["answered"]),
        step = int(map["step"]),
        reveal = parseReveal(map["reveal"])?.copy(winner = str((map["reveal"] as? Map<*, *>)?.get("winner"), MAX_NAME)),
        audio = parseScreenAudio(map["audio"]),
    )
}

/**
 * Istantanea come la scrive il sito: i campi assenti si omettono (mai `null`) e, se il
 * testo supera il limite delle regole del database, si tolgono gli ultimi giocatori.
 */
fun encodeSnapshot(snap: ScreenSnapshot): String {
    var players = snap.players.take(MAX_SCREEN_PLAYERS)
    while (true) {
        val json = snapshotJson(snap, players).toString()
        if (json.length <= MAX_SNAPSHOT || players.isEmpty()) return json
        players = players.dropLast(1)
    }
}

private fun snapshotJson(snap: ScreenSnapshot, players: List<ScreenPlayer>): JsonObject = buildJsonObject {
    put("mode", snap.mode.wire)
    put("phase", snap.phase.wire)
    snap.code?.let { put("code", it) }
    put("round", snap.round)
    put("total", snap.total)
    put("players", JsonArray(players.map(::playerJson)))
    snap.options?.let { options -> put("options", JsonArray(options.map { JsonPrimitive(it.take(MAX_OPTION)) })) }
    snap.answered?.let { put("answered", it) }
    snap.step?.let { put("step", it) }
    snap.reveal?.let { put("reveal", revealJson(it)) }
    snap.audio?.let { put("audio", audioJson(it)) }
    put("screenAudio", snap.screenAudio)
}

private fun playerJson(p: ScreenPlayer) = buildJsonObject {
    put("id", p.id)
    put("name", p.name)
    put("avatar", p.avatar)
    put("score", p.score)
    put("delta", p.delta)
    put("streak", p.streak)
    put("position", p.position)
}

private fun revealJson(r: Reveal) = buildJsonObject {
    put("correct", r.correct)
    put("title", r.title.take(MAX_TITLE))
    put("artist", r.artist.take(MAX_TITLE))
    r.artwork?.let { put("artwork", it) }
    r.winner?.let { put("winner", it) }
}

private fun audioJson(a: ScreenAudio) = buildJsonObject {
    put("id", a.id)
    put("src", a.src)
    put("limit", a.limit)
    put("playing", a.playing)
}
