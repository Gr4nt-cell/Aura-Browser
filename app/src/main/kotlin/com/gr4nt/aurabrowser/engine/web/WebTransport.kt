package com.gr4nt.aurabrowser.engine.web

import android.webkit.CookieManager
import com.gr4nt.aurabrowser.download.core.HttpRequest
import com.gr4nt.aurabrowser.download.core.HttpResponse
import com.gr4nt.aurabrowser.download.core.HttpTransport
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Downloads use OkHttp with the WebView's cookies (normal or private profile) and user agent,
 * so a file behind a login downloads like it would in the page.
 */
internal class WebTransport(private val engine: WebEngine) : HttpTransport {

    private val base = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private fun jar(manager: () -> CookieManager?) = object : CookieJar {
        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val header = runCatching { manager()?.getCookie(url.toString()) }.getOrNull() ?: return emptyList()
            return header.split(';').mapNotNull { Cookie.parse(url, it.trim()) }
        }

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val cm = manager() ?: return
            for (c in cookies) runCatching { cm.setCookie(url.toString(), c.toString()) }
        }
    }

    private val normal = base.newBuilder().cookieJar(jar { engine.cookieManager(private = false) }).build()
    private val private = base.newBuilder().cookieJar(jar { engine.cookieManager(private = true) }).build()

    override suspend fun open(request: HttpRequest): HttpResponse {
        val builder = Request.Builder().url(request.url)
        var hasUa = false
        for ((k, v) in request.headers) {
            if (k.equals("User-Agent", true)) hasUa = true
            builder.header(k, v)
        }
        if (!hasUa) builder.header("User-Agent", engine.mobileUserAgent)
        val call = (if (request.private) private else normal).newCall(builder.build())
        val response = call.await()
        val headers = HashMap<String, String>()
        for (name in response.headers.names()) headers[name] = response.headers(name).joinToString(", ")
        val body = response.body ?: throw IOException("Empty response")
        return HttpResponse(response.code, headers, body.byteStream(), response.request.url.toString())
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { cancel() } }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }
        })
    }
}
