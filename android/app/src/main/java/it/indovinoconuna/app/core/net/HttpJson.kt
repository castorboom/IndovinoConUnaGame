package it.indovinoconuna.app.core.net

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class HttpResult(val code: Int, val body: String) {
    val ok: Boolean get() = code in 200..299
}

interface HttpJson {
    /** @throws IOException se la rete non risponde. */
    suspend fun get(url: HttpUrl): HttpResult

    /** @throws IOException se la rete non risponde. */
    suspend fun patch(url: HttpUrl, json: String): HttpResult
}

class OkHttpJson(client: OkHttpClient = OkHttpClient()) : HttpJson {
    private val client = client.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    override suspend fun get(url: HttpUrl): HttpResult = send(Request.Builder().url(url).build())

    override suspend fun patch(url: HttpUrl, json: String): HttpResult =
        send(Request.Builder().url(url).patch(json.toRequestBody("application/json; charset=utf-8".toMediaType())).build())

    private suspend fun send(request: Request): HttpResult = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching { response.use { HttpResult(it.code, readLimited(it)) } }
                if (!cont.isActive) return
                result.fold(
                    { cont.resume(it) },
                    { cont.resumeWithException(it as? IOException ?: IOException(it)) },
                )
            }
        })
    }

    /** La sorgente non è fidata: un corpo enorme non deve esaurire la memoria di un box TV. */
    private fun readLimited(response: Response): String {
        val source = response.body?.source() ?: return ""
        if (source.request(MAX_BODY + 1)) throw IOException("Risposta troppo grande")
        return source.readUtf8()
    }

    private companion object {
        const val MAX_BODY = 8L * 1024 * 1024
    }
}
