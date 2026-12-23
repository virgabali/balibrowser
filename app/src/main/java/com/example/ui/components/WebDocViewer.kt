package com.example.ui.components

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/** Penampil Office offline: semua permintaan dilayani dari aplikasi, tanpa internet. */
@Composable
fun WebDocViewer(uri: Uri, ext: String) = key(uri) {
    AndroidView(modifier = Modifier.fillMaxSize(), onRelease = { it.destroy() }, factory = { ctx ->
        WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                    val data = runCatching {
                        when (request.url.path) {
                            "/index.html" -> "text/html" to ctx.assets.open("viewer/index.html")
                            "/viewer.js" -> "text/javascript" to ctx.assets.open("viewer/viewer.js")
                            "/file" -> "application/octet-stream" to ctx.contentResolver.openInputStream(uri)!!
                            else -> null
                        }
                    }.getOrNull()
                    return WebResourceResponse(data?.first ?: "text/plain", "utf-8", data?.second ?: "".byteInputStream())
                }
            }
            loadUrl("https://viewer.local/index.html#$ext")
        }
    })
}
