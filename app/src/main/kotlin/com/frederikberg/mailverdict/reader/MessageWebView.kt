package com.frederikberg.mailverdict.reader

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView
import com.frederikberg.mailverdict.kit.reader.HtmlFindLocator
import com.frederikberg.mailverdict.kit.reader.MatchBounds
import com.frederikberg.mailverdict.kit.reader.ReaderNavigation
import com.frederikberg.mailverdict.kit.reader.ReaderPage
import com.frederikberg.mailverdict.kit.reader.ReaderRequest
import com.frederikberg.mailverdict.kit.reader.ReaderRequestPolicy
import com.frederikberg.mailverdict.kit.reader.ReaderResource
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream

/** What a message page needs from the app around it. */
class MessageWebContext(
    val serverUrl: String,
    /** Fetches an inline attachment with the app's credential. */
    val loadResource: suspend (ReaderRequest.Attachment) -> ReaderResource?,
    val onNavigate: (ReaderNavigation) -> Unit,
)

/**
 * One message body in a web view with page script off. Every request the page makes goes through
 * [ReaderRequestPolicy]: inline attachments are fetched by the app with its credential, remote
 * content is answered empty unless the person asked for images (and then only images), and a tapped
 * link leaves through [MessageWebContext.onNavigate] instead of navigating the page. [find] highlights
 * a search in the page with the web view's own find; the number of matches comes back through [onFindCount]
 * and the active match's box, in pixels from the top of the view, through [onMatch]. The view is as tall as its
 * page, so only the column around it can scroll to a match.
 *
 * Page script stays off for everything the message carries. Locating a match is the one exception: script
 * is switched on for the single read-only lookup of [HtmlFindLocator] and off again when it answers.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MessageWebView(
    page: ReaderPage,
    remoteImages: Boolean,
    context: MessageWebContext,
    modifier: Modifier = Modifier,
    find: FindQuery? = null,
    onFindCount: (Int) -> Unit = {},
    onMatch: (top: Float, height: Float) -> Unit = { _, _ -> },
) {
    val client = remember { MessageWebViewClient() }
    client.context = context
    client.remoteImages = remoteImages
    val search = remember { FindState() }
    search.onCount = onFindCount
    search.onMatch = onMatch
    client.onPageFinished = search::pageFinished
    AndroidView(
        // The web view paints its page canvas across whatever clip it is drawn under, which here is the
        // whole scrolling column unless the view is clipped to its own bounds.
        modifier = modifier.clipToBounds(),
        factory = { android ->
            WebView(android).apply {
                layoutParams =
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                isVerticalScrollBarEnabled = false
                overScrollMode = WebView.OVER_SCROLL_NEVER
                settings.apply {
                    javaScriptEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    domStorageEnabled = false
                    @Suppress("DEPRECATION")
                    databaseEnabled = false
                    setSupportMultipleWindows(false)
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    cacheMode = WebSettings.LOAD_NO_CACHE
                }
                webViewClient = client
                setFindListener { active, count, done -> if (done) search.result(this, active, count) }
            }
        },
        update = { view ->
            val key = page.html to remoteImages
            if (view.tag != key) {
                view.tag = key
                view.setBackgroundColor(Color.parseColor(page.canvas.background))
                search.loading = true
                view.loadDataWithBaseURL(context.serverUrl, page.html, "text/html", "utf-8", null)
            }
            search.apply(view, find)
        },
        onRelease = { it.destroy() },
    )
}

/** Which search the web view is showing, so a recomposition only moves the highlight when the search did. */
private class FindState {
    var query: String? = null
    var index = 0
    var onCount: (Int) -> Unit = {}
    var onMatch: (top: Float, height: Float) -> Unit = { _, _ -> }

    /** A page being loaded has nothing to search yet; the search runs once it has finished. */
    var loading = false

    fun pageFinished(view: WebView) {
        loading = false
        query?.let(view::findAllAsync)
        index = 0
    }

    /** The web view finished a find: report the count and where the active match lies. */
    fun result(
        view: WebView,
        active: Int,
        count: Int,
    ) {
        onCount(count)
        val needle = query
        if (count == 0 || needle == null) return
        view.settings.javaScriptEnabled = true
        view.evaluateJavascript(HtmlFindLocator.script(needle, active)) { result ->
            view.settings.javaScriptEnabled = false
            val box: MatchBounds = HtmlFindLocator.parse(result) ?: return@evaluateJavascript
            val density = view.resources.displayMetrics.density
            onMatch(box.top * density, box.height * density)
        }
    }

    fun apply(
        view: WebView,
        find: FindQuery?,
    ) {
        val wanted = find?.query?.trim()?.takeIf { it.isNotEmpty() }
        if (loading) {
            query = wanted
            index = find?.index ?: 0
        } else if (wanted != query) {
            query = wanted
            index = find?.index ?: 0
            if (wanted == null) view.clearMatches() else view.findAllAsync(wanted)
        } else if (find != null && wanted != null && find.index != index) {
            view.findNext(find.index > index)
            index = find.index
        }
    }
}

private class MessageWebViewClient : WebViewClient() {
    lateinit var context: MessageWebContext
    var remoteImages: Boolean = false
    var onPageFinished: (WebView) -> Unit = {}

    override fun onPageFinished(
        view: WebView,
        url: String?,
    ) {
        onPageFinished(view)
    }

    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest,
    ): WebResourceResponse? =
        when (
            val decision =
                ReaderRequestPolicy.decide(
                    request.url.toString(),
                    context.serverUrl,
                    remoteImages,
                    request.requestHeaders["Accept"],
                )
        ) {
            // This runs on the web view's own network thread, so waiting here blocks no UI.
            is ReaderRequest.Attachment ->
                runBlocking { context.loadResource(decision) }
                    ?.let { WebResourceResponse(it.mimeType, null, ByteArrayInputStream(it.data)) }
                    ?: blocked()
            ReaderRequest.Network, ReaderRequest.Local -> null
            ReaderRequest.Block -> blocked()
        }

    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean {
        val url = request.url.toString()
        // A link to a place in the message itself: the page scrolls to it, nothing leaves.
        if (request.url.fragment != null &&
            url.substringBefore('#').trimEnd('/') == context.serverUrl.trimEnd('/')
        ) {
            return false
        }
        context.onNavigate(ReaderNavigation.classify(url, request.hasGesture()))
        return true
    }

    private fun blocked() =
        WebResourceResponse(
            "text/plain",
            "utf-8",
            403,
            "Blocked",
            emptyMap(),
            ByteArrayInputStream(ByteArray(0)),
        )
}
