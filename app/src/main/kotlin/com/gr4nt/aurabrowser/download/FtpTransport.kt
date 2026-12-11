package com.gr4nt.aurabrowser.download

import com.gr4nt.aurabrowser.download.core.HttpRequest
import com.gr4nt.aurabrowser.download.core.HttpResponse
import com.gr4nt.aurabrowser.download.core.HttpTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URL

/**
 * Plain FTP through the platform's URL handler. FTP has no ranges here, so these downloads use
 * one connection and start over if interrupted.
 */
class FtpTransport : HttpTransport {
    override suspend fun open(request: HttpRequest): HttpResponse = withContext(Dispatchers.IO) {
        val conn = try {
            URL(request.url).openConnection()
        } catch (e: java.net.MalformedURLException) {
            throw IOException("FTP isn't supported on this device", e)
        }
        conn.connectTimeout = 20_000
        conn.readTimeout = 60_000
        val stream = conn.getInputStream()
        val headers = buildMap {
            conn.contentLengthLong.takeIf { it >= 0 }?.let { put("content-length", it.toString()) }
            conn.contentType?.let { put("content-type", it) }
        }
        HttpResponse(200, headers, stream, request.url)
    }
}
