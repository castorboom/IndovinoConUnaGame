package it.indovinoconuna.app.core.net

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Host delle anteprime audio. */
val PREVIEW_HOSTS = listOf("apple.com", "mzstatic.com")

/** Host delle copertine. */
val ARTWORK_HOSTS = listOf("mzstatic.com")

private val artworkSize = Regex("/[0-9]+x[0-9]+bb\\.")
private val ruleArtwork = Regex("^https://[a-z0-9-]+\\.mzstatic\\.com/")

fun httpsUrl(value: String?, hosts: List<String>): String? {
    val url = value?.toHttpUrlOrNull() ?: return null
    if (!url.isHttps) return null
    return if (hosts.any { url.host == it || url.host.endsWith(".$it") }) url.toString() else null
}

/** Copertina mostrabile: https su un sottodominio di mzstatic.com. */
fun safeArtwork(value: String?): String? {
    if (value == null || value.length > 400) return null
    val url = value.toHttpUrlOrNull() ?: return null
    return if (url.isHttps && url.host.endsWith(".mzstatic.com")) url.toString() else null
}

/** Copertina accettata anche dalle regole del database: una sola etichetta prima di mzstatic.com. */
fun ruleSafeArtwork(value: String?): String? =
    safeArtwork(value)?.takeIf { it.length <= 400 && ruleArtwork.containsMatchIn(it) }

/** La stessa copertina iTunes a un'altra misura (quadrata, in pixel). */
fun thumb(url: String, size: Int): String = url.replaceFirst(artworkSize, "/${size}x${size}bb.")
