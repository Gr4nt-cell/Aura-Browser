package com.gr4nt.aurabrowser.engine.gecko

import com.gr4nt.aurabrowser.download.core.HttpRequest
import com.gr4nt.aurabrowser.download.core.HttpResponse
import com.gr4nt.aurabrowser.download.core.HttpTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebResponse
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Download requests go through Gecko's own network stack, so they carry the same cookies,
 * user agent and TLS settings as the page that started the download.
 */
internal class GeckoTransport(private val runtime: () -> GeckoRuntime) : HttpTransport {
    private var executor: GeckoWebExecutor? = null

    override suspend fun open(request: HttpRequest): HttpResponse = withContext(Dispatchers.Main) {
        val exec = executor ?: GeckoWebExecutor(runtime()).also { executor = it }
        val builder = WebRequest.Builder(request.url)
            .method("GET")
            .cacheMode(WebRequest.CACHE_MODE_NO_STORE)
        for ((k, v) in request.headers) {
            if (k.equals("Referer", true)) builder.referrer(v) else builder.addHeader(k, v)
        }
        val flags = if (request.private) GeckoWebExecutor.FETCH_FLAGS_PRIVATE else GeckoWebExecutor.FETCH_FLAGS_NONE
        val response = exec.fetch(builder.build(), flags).awaitOrThrow()
        response.toHttpResponse()
    }
}

internal fun WebResponse.toHttpResponse(): HttpResponse {
    setReadTimeoutMillis(60_000)
    return HttpResponse(statusCode, headers, body ?: ByteArrayInputStream(ByteArray(0)), uri)
}

private suspend fun <T> GeckoResult<T>.awaitOrThrow(): T = suspendCancellableCoroutine { cont ->
    accept(
        { value ->
            if (!cont.isActive) return@accept
            if (value == null) cont.resumeWithException(IOException("No response")) else cont.resume(value)
        },
        { e -> if (cont.isActive) cont.resumeWithException(e as? IOException ?: IOException(e?.message ?: "Network error", e)) },
    )
}
