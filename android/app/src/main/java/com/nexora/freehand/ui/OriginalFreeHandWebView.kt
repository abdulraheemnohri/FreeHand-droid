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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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

    AndroidView(
        factory = { webView },
        modifier = modifier,
        update = { view ->
            if (view.url != address.url) view.loadUrl(address.url)
        }
    )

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
