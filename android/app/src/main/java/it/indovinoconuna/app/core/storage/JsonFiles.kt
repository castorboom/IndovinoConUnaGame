package it.indovinoconuna.app.core.storage

import java.io.File
import kotlinx.serialization.KSerializer

/**
 * Dati grandi (cataloghi) in file JSON: le SharedPreferences li terrebbero tutti in memoria.
 * Scrive su un file temporaneo e poi rinomina, così un'interruzione non lascia file a metà.
 * Non lancia mai; va chiamato fuori dal thread principale.
 */
class JsonFiles(private val dir: File) {
    fun <T> read(name: String, serializer: KSerializer<T>): T? = runCatching {
        File(dir, name).takeIf { it.exists() }?.let { storeJson.decodeFromString(serializer, it.readText()) }
    }.getOrNull()

    fun <T> write(name: String, serializer: KSerializer<T>, value: T) {
        runCatching {
            dir.mkdirs()
            val tmp = File.createTempFile(name, ".tmp", dir)
            try {
                tmp.writeText(storeJson.encodeToString(serializer, value))
                val target = File(dir, name)
                if (!tmp.renameTo(target)) {
                    target.delete()
                    tmp.renameTo(target)
                }
            } finally {
                tmp.delete()
            }
        }
    }
}
