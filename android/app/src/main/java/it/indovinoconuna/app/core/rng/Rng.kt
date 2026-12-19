package it.indovinoconuna.app.core.rng

import java.security.SecureRandom
import kotlin.random.Random

typealias Rng = () -> Double

val systemRng: Rng = { Random.nextDouble() }

/** Generatore deterministico (mulberry32) inizializzato da una stringa. */
fun seeded(seed: String): Rng {
    var a = -2128831035 // 2166136261, base di FNV-1a
    for (c in seed) a = (a xor c.code) * 16777619
    return {
        a += 0x6d2b79f5
        var t = (a xor (a ushr 15)) * (1 or a)
        t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
        ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0
    }
}

fun <T> shuffle(items: List<T>, rnd: Rng = systemRng): List<T> {
    val out = items.toMutableList()
    for (i in out.size - 1 downTo 1) {
        val j = (rnd() * (i + 1)).toInt()
        val tmp = out[i]
        out[i] = out[j]
        out[j] = tmp
    }
    return out
}

fun randomSeed(): String {
    val random = SecureRandom()
    fun next() = random.nextInt().toLong() and 0xFFFFFFFFL
    return "${next()}-${next()}"
}
