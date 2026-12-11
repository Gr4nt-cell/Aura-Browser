package com.gr4nt.aurabrowser.download.core

import java.io.Closeable
import java.io.InputStream

/** One HTTP(S) request made by the download engine. Header names are case-insensitive. */
data class HttpRequest(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** Use the private-browsing cookie jar. */
    val private: Boolean = false,
)

/** A response whose body is read as a stream. [headers] keys are lower case. */
class HttpResponse(
    val code: Int,
    headers: Map<String, String>,
    val body: InputStream,
    val finalUrl: String,
) : Closeable {
    val headers: Map<String, String> = headers.mapKeys { it.key.lowercase() }

    fun header(name: String): String? = headers[name.lowercase()]

    override fun close() {
        runCatching { body.close() }
    }
}

/** Sends requests for the download engine. The browser engine's network stack (with its cookies) or a test fake. */
fun interface HttpTransport {
    suspend fun open(request: HttpRequest): HttpResponse
}

/** Thrown when the server answered with a status the engine can't use. */
class HttpStatusException(val code: Int, message: String = "Server answered $code") : java.io.IOException(message)

/** Parsed `Content-Range: bytes start-end/total`. */
data class ContentRange(val start: Long, val end: Long, val total: Long?) {
    companion object {
        private val pattern = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)

        fun parse(value: String?): ContentRange? {
            val m = pattern.find(value ?: return null) ?: return null
            val (s, e, t) = m.destructured
            return ContentRange(s.toLong(), e.toLong(), t.toLongOrNull())
        }
    }
}
