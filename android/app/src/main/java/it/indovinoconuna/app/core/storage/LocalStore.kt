package it.indovinoconuna.app.core.storage

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/** Json tollerante: un salvataggio di un'altra versione dell'app non deve bloccare il gioco. */
val storeJson = Json { ignoreUnknownKeys = true }

/** Piccoli salvataggi locali. Non lancia mai. */
interface LocalStore {
    /** null se la chiave manca o il contenuto è corrotto. */
    fun <T> read(key: String, serializer: KSerializer<T>): T?
    fun <T> write(key: String, serializer: KSerializer<T>, value: T)
    fun remove(key: String)
}

inline fun <reified T> LocalStore.read(key: String): T? = read(key, serializer<T>())

inline fun <reified T> LocalStore.write(key: String, value: T) = write(key, serializer<T>(), value)

class PrefsStore(context: Context) : LocalStore {
    private val prefs = context.getSharedPreferences("icu", Context.MODE_PRIVATE)

    override fun <T> read(key: String, serializer: KSerializer<T>): T? = runCatching {
        prefs.getString(key, null)?.let { storeJson.decodeFromString(serializer, it) }
    }.getOrNull()

    override fun <T> write(key: String, serializer: KSerializer<T>, value: T) {
        runCatching {
            val json = storeJson.encodeToString(serializer, value)
            prefs.edit { putString(key, json) }
        }
    }

    override fun remove(key: String) = prefs.edit { remove(key) }
}
