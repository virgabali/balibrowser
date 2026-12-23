package com.example.engine

import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.buffer
import okio.source
import org.mozilla.geckoview.WebRequest

/** Mengambil file lewat jaringan Gecko agar cookie login ikut terkirim. */
object GeckoFetchInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val executor = GeckoEngineManager.webExecutor()
        if (executor == null || request.method !in listOf("GET", "HEAD")) return chain.proceed(request)
        return runCatching {
            val builder = WebRequest.Builder(request.url.toString()).method(request.method)
            for ((name, value) in request.headers) {
                if (!name.equals("Cookie", true) && !name.equals("Accept-Encoding", true)) {
                    builder.addHeader(name, value)
                }
            }
            val web = executor.fetch(builder.build()).poll(45_000)!!
            val response = Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(web.statusCode)
                .message("OK")
            val compressed = web.headers.keys.any { it.equals("content-encoding", true) }
            for ((name, value) in web.headers) {
                // Gecko sudah membuka kompresi, jadi panjang lama tidak berlaku
                if (compressed && (name.equals("content-encoding", true) || name.equals("content-length", true))) continue
                runCatching { response.addHeader(name, value) }
            }
            val length = if (compressed) -1L else
                web.headers.entries.firstOrNull { it.key.equals("content-length", true) }?.value?.toLongOrNull() ?: -1L
            val body = web.body?.source()?.buffer() ?: okio.Buffer()
            response.body(body.asResponseBody(null, length)).build()
        }.getOrElse { chain.proceed(request) }
    }
}
