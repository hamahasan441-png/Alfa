package org.alfa.mobile

import android.annotation.SuppressLint
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/** Goes first in the page, so nothing written after it can load or send anything. */
internal const val CLOSED = "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; font-src data:; media-src data:; form-action 'none'; base-uri 'none'\">"

/** The doctype stays in front: without it the page would be drawn by old rules. */
internal fun closed(html: String) = first(html, CLOSED)
internal fun first(html: String, head: String): String {
    val type = Regex("^\\s*(<!--[\\s\\S]*?-->\\s*)*<!doctype[^>]*>", RegexOption.IGNORE_CASE).find(html)?.value.orEmpty()
    // As many lines as before, so that an error names the right one.
    return "<!doctype html>$head" + "\n".repeat(type.count { it == '\n' }) + html.drop(type.length)
}

/** A page Alfa made, alive but shut in: its own scripts run, with no network, files or other pages. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun Preview(html: String, modifier: Modifier = Modifier) = AndroidView(
    { context ->
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.blockNetworkLoads = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setGeolocationEnabled(false)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                    if (request.url.scheme in setOf("data", "blob", "about")) null else WebResourceResponse("text/plain", "utf-8", 403, "Closed", emptyMap(), "".byteInputStream())
                // The page's process may end, for want of memory. The app goes on without it.
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail) = true.also { (view.parent as? android.view.ViewGroup)?.removeView(view) }
            }
        }
    },
    modifier,
    onRelease = { it.destroy() },
    update = { if (it.tag != html) { it.tag = html; it.loadDataWithBaseURL(null, closed(html), "text/html", "utf-8", null) } }
)
