package com.nexora.freehand.ui

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.webkit.SslErrorHandler
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.nexora.freehand.runtime.FreeHandServerAddress
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Displays the original upstream web application. No Android-side copy of the FreeHand UI is created.
 * Only the exact authenticated loopback origin is allowed to load inside this WebView.
 */
@Composable
fun OriginalFreeHandWebView(serverUrl: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val address = remember(serverUrl) { FreeHandServerAddress.parse(serverUrl) }
    var pageProgress by remember(serverUrl) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var pageError by remember(serverUrl) { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val webView = remember(context) {
        WebView.setWebContentsDebuggingEnabled(false)
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(true)
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.safeBrowsingEnabled = true

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    pageProgress = newProgress.coerceIn(0, 100) / 100f
                }

                override fun onCreateWindow(
                    view: WebView,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message
                ): Boolean {
                    if (!isUserGesture) return false
                    val popup = WebView(context).apply {
                        settings.javaScriptEnabled = false
                        settings.domStorageEnabled = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.setSupportMultipleWindows(false)
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.safeBrowsingEnabled = true
                        webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                    pageError = null
                    pageProgress = 0f
                }

                override fun onPageFinished(view: WebView, url: String) {
                    pageProgress = 1f
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: android.webkit.WebResourceError
                ) {
                    if (request.isForMainFrame) {
                        pageError = "The FreeHand page could not load. Check that the local service is still running."
                    }
                }

                            private val handled = AtomicBoolean(false)

                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest
                            ): Boolean {
                                if (handled.compareAndSet(false, true)) {
                                    openExternalIfWeb(context, request.url)
                                }
                                view.stopLoading()
                                view.destroy()
                                return true
                            }

                            override fun onPageStarted(
                                view: WebView,
                                url: String,
                                favicon: Bitmap?
                            ) {
                                if (url != "about:blank" && handled.compareAndSet(false, true)) {
                                    openExternalIfWeb(context, Uri.parse(url))
                                    view.stopLoading()
                                    view.destroy()
                                }
                            }
                        }
                    }
                    val transport = resultMsg.obj as? WebView.WebViewTransport ?: run {
                        popup.destroy()
                        return false
                    }
                    transport.webView = popup
                    resultMsg.sendToTarget()
                    return true
                }

                override fun onCloseWindow(window: WebView) {
                    window.stopLoading()
                    window.destroy()
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    val target = request.url
                    val sameOrigin = runCatching {
                        address.isSameOrigin(URI(target.toString()))
                    }.getOrDefault(false)
                    if (sameOrigin) return false
                    openExternalIfWeb(context, target)
                    return true
                }

                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? {
                    val sameOrigin = runCatching {
                        address.isSameOrigin(URI(request.url.toString()))
                    }.getOrDefault(false)
                    if (sameOrigin) return null
                    return WebResourceResponse(
                        "text/plain",
                        "UTF-8",
                        ByteArrayInputStream(ByteArray(0))
                    )
                }

                override fun onReceivedSslError(
                    view: WebView,
                    handler: SslErrorHandler,
                    error: android.net.http.SslError
                ) {
                    handler.cancel()
                }
            }
            loadUrl(address.url)
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize(),
            update = { view ->
                if (view.url != address.url) view.loadUrl(address.url)
            }
        )
        if (pageProgress in 0f..0.99f) {
            LinearProgressIndicator(
                progress = pageProgress,
                modifier = Modifier.fillMaxWidth()
            )
        }
        pageError?.let { message ->
            Column(
                modifier = Modifier.align(androidx.compose.ui.Alignment.Center).padding(24.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
            ) {
                Text(message, color = MaterialTheme.colorScheme.error)
                Button(onClick = {
                    pageError = null
                    pageProgress = 0f
                    webView.reload()
                }) { Text("Retry page") }
            }
        }
    }

    DisposableEffect(webView) {
        onDispose {
            webView.stopLoading()
            webView.destroy()
        }
    }
}

private fun openExternalIfWeb(context: android.content.Context, uri: android.net.Uri) {
    if (uri.scheme != "https" && uri.scheme != "http") return
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    }
}
