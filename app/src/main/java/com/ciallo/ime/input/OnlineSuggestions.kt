package com.ciallo.ime.input

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.io.IOException
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import javax.net.ssl.HttpsURLConnection

internal object OnlineSuggestions {
    private const val MAX_BYTES = 16_384
    private val query = Regex("[a-z]{2,32}")
    private val englishText = Regex("[a-zA-Z]+(?:[ '’-][a-zA-Z]+)*")
    private val control = Regex("[\\p{Cc}\\p{Cf}]")
    private val legacyEncoding = Charset.forName("GB18030")

    suspend fun request(code: String, english: Boolean): List<String> {
        if (!query.matches(code)) return emptyList()
        return withTimeoutOrNull(3_500) {
            suspendCancellableCoroutine { continuation ->
                val pending = AtomicReference<HttpsURLConnection?>()
                continuation.invokeOnCancellation {
                    pending.getAndSet(null)?.let { connection ->
                        Dispatchers.IO.dispatch(EmptyCoroutineContext) { connection.disconnect() }
                    }
                }
                Dispatchers.IO.dispatch(EmptyCoroutineContext) {
                    if (!continuation.isActive) return@dispatch
                    val result = try {
                        val url = URL("https://suggestion.baidu.com/su?wd=$code&action=opensearch&ie=utf-8&oe=utf-8")
                        val connection = url.openConnection() as HttpsURLConnection
                        pending.set(connection)
                        if (!continuation.isActive) emptyList() else fetch(connection, code, english)
                    } catch (_: IOException) {
                        emptyList()
                    } catch (_: org.json.JSONException) {
                        emptyList()
                    } finally {
                        pending.getAndSet(null)?.disconnect()
                    }
                    continuation.resume(result)
                }
            }
        }.orEmpty()
    }

    private fun fetch(connection: HttpsURLConnection, code: String, english: Boolean): List<String> {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 1_500
        connection.readTimeout = 1_500
        connection.useCaches = false
        if (connection.responseCode != 200) return emptyList()
        val buffer = ByteArray(MAX_BYTES + 1)
        val length = connection.inputStream.use { input ->
            var offset = 0
            while (offset < buffer.size) {
                val read = input.read(buffer, offset, buffer.size - offset)
                if (read < 0) break
                offset += read
            }
            offset
        }
        if (length > MAX_BYTES) return emptyList()
        val body = decode(buffer.copyOf(length), connection.contentType)
        val response = JSONArray(body)
        if (response.optString(0) != code) return emptyList()
        val suggestions = response.optJSONArray(1) ?: return emptyList()
        val words = (0 until suggestions.length()).asSequence().mapNotNull { suggestions.opt(it) as? String }
        return matching(words, code, english)
    }

    internal fun matching(words: Sequence<String>, code: String, english: Boolean): List<String> =
        words.filter { word ->
            word.length in 2..40 && !control.containsMatchIn(word) &&
                if (english) englishText.matches(word) && word.startsWith(code, ignoreCase = true)
                else word.codePoints().anyMatch { Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN }
        }.distinct().take(if (english) 10 else 6).toList()

    internal fun decode(bytes: ByteArray, contentType: String?): String {
        val preferLegacy = contentType?.substringAfter("charset=", "")?.trim()?.lowercase()
            ?.startsWith("gb") == true
        val first = if (preferLegacy) legacyEncoding else Charsets.UTF_8
        val second = if (preferLegacy) Charsets.UTF_8 else legacyEncoding
        return try {
            first.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        } catch (_: CharacterCodingException) {
            second.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        }
    }
}
