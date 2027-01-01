package com.music.bitchord.auth

import android.annotation.SuppressLint
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.music.bitchord.data.web.QuietWebChromeClient

private const val LOGIN_URL =
    "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F"

private val SPOTIFY_COOKIE_URLS = listOf(
    "https://open.spotify.com",
    "https://accounts.spotify.com",
    "https://www.spotify.com",
    "https://spotify.com",
)

private val LOGIN_HOST_SUFFIXES = listOf(
    "spotify.com", "scdn.co", "google.com", "gstatic.com", "facebook.com", "apple.com",
)

private fun hostMatches(uri: Uri?, suffixes: List<String>): Boolean {
    if (uri?.scheme != "https") return false
    val host = uri.host?.lowercase() ?: return false
    return suffixes.any { host == it || host.endsWith(".$it") }
}

/** Google signs in through its country sites too, accounts.google.co.zm among them. */
private val GOOGLE_COUNTRY_ACCOUNTS = Regex("accounts\\.google\\.(com?\\.)?[a-z]{2,3}")

private fun isLoginHost(uri: Uri?) = hostMatches(uri, LOGIN_HOST_SUFFIXES) ||
    uri?.scheme == "https" && uri.host?.lowercase()?.let {
        it == "accounts.youtube.com" || GOOGLE_COUNTRY_ACCOUNTS.matches(it)
    } == true

/**
 * A WebView names the app in `X-Requested-With` on every request, and since
 * December 2026 Spotify refuses sign-in steps that carry one: the buttons are
 * pressed and nothing happens. As the Meld app does (GPL-3.0): leave the header
 * out where the WebView can, and otherwise have Spotify's pages set it to what
 * a browser would send.
 */
private fun hideAppName(webView: WebView) {
    when {
        WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST) ->
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(webView.settings, emptySet())

        WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) ->
            WebViewCompat.addDocumentStartJavaScript(webView, REQUESTED_WITH_JS, setOf("https://*.spotify.com"))
    }
}

private const val REQUESTED_WITH_JS = """
(() => {
  if (window.__amxRequestedWith) return;
  window.__amxRequestedWith = true;
  const value = 'XMLHttpRequest';
  const sameOrigin = (url) => {
    try { return new URL(url, location.href).origin === location.origin; } catch (e) { return false; }
  };
  const originalFetch = window.fetch;
  window.fetch = function (input, init) {
    const request = new Request(input, init);
    if (!sameOrigin(request.url) || request.headers.has('X-Requested-With')) return originalFetch.call(this, request);
    const headers = new Headers(request.headers);
    headers.set('X-Requested-With', value);
    return originalFetch.call(this, new Request(request, { headers }));
  };
  const open = XMLHttpRequest.prototype.open;
  const send = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.open = function (method, url) {
    this.__amxSameOrigin = sameOrigin(url);
    return open.apply(this, arguments);
  };
  XMLHttpRequest.prototype.send = function () {
    if (this.__amxSameOrigin) {
      try { this.setRequestHeader('X-Requested-With', value); } catch (e) {}
    }
    return send.apply(this, arguments);
  };
})();
"""

/**
 * Signs the login WebView out of Spotify. Disconnecting only forgot the
 * stored cookie, and the WebView's own jar would have signed the next
 * "Sign in" straight back in. Only Spotify's cookies go — the same jar holds
 * the YouTube Music sign-in.
 */
fun clearSpotifyWebSession() {
    val cookies = CookieManager.getInstance()
    for (url in SPOTIFY_COOKIE_URLS) {
        val names = cookies.getCookie(url)?.split(";")
            ?.map { it.substringBefore("=").trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        for (name in names) {
            val expired = "$name=; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/"
            cookies.setCookie(url, expired)
            cookies.setCookie(url, "$expired; Domain=.spotify.com")
        }
    }
    cookies.flush()
    // Spotify's player also keeps session data in WebStorage. Expiring the
    // cookies alone leaves that behind for the next account on a shared device.
    runCatching {
        val storage = WebStorage.getInstance()
        SPOTIFY_COOKIE_URLS.forEach { storage.deleteOrigin(it) }
    }
}

/**
 * In-app Spotify sign-in. Lets the real accounts.spotify.com page handle the
 * login, then hands the `sp_dc` cookie to [onConnected] once the page lands on
 * open.spotify.com.
 *
 * Must be hosted as a root overlay, like [DiscordLoginScreen], never inside the
 * page content: that subtree is the `hazeSource` and the glass backdrop, both of
 * which record it into a layer and draw it a second time. A WebView drawn twice
 * flickers, drops parts of the page, and on some devices takes the app down in
 * Chromium's draw functor.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SpotifyLoginScreen(
    onConnected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                // MATCH_PARENT, not the WRAP_CONTENT Compose hands a bare view:
                // see DiscordLoginScreen — a zero layout viewport collapses
                // any page sized off `height: 100%`, and Spotify's is.
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                // The device's own mobile Chrome, minus the WebView markers. A
                // desktop user agent served the desktop layout scaled into a
                // phone, where part of the page fell off screen.
                settings.userAgentString = browserUserAgent(settings.userAgentString)
                setBackgroundColor(0xFF121212.toInt())
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                hideAppName(this)

                webChromeClient = QuietWebChromeClient()
                var sent = false
                webViewClient = object : WebViewClient() {
                    // Spotify's own pages and the identity providers its sign-in
                    // hands off to; anything else is not part of logging in.
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    // Frames inside a page, the robot check among them, are left alone.
                    ): Boolean = request.isForMainFrame && !isLoginHost(request.url)

                    override fun onPageFinished(view: WebView, url: String?) {
                        canGoBack = view.canGoBack()
                        if (sent || url?.startsWith("https://open.spotify.com") != true) return
                        val raw = CookieManager.getInstance().getCookie("https://open.spotify.com") ?: return
                        val token = raw.split(";")
                            .map { it.trim() }
                            .firstOrNull { it.startsWith("sp_dc=") }
                            ?.substringAfter("=")
                            ?.takeIf { it.isNotBlank() }
                            ?: return
                        sent = true
                        // Hide before handing over, so the web player this
                        // landed on doesn't flash up as the overlay tears down.
                        view.visibility = View.GONE
                        onConnected(token)
                    }
                }
                webView = this
                loadUrl(LOGIN_URL)
            }
        },
        onRelease = { it.destroy() },
    )

    BackHandler(enabled = canGoBack) {
        webView?.goBack()
    }
}
