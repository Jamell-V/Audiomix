package com.music.bitchord.ui.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView
import com.music.bitchord.data.TrackLog
import kotlinx.coroutines.delay

private const val PAGE_WAIT_MS = 30_000L

private class EmbedBridge(private val onPlaying: () -> Unit, private val onFail: (Int) -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun playing() {
        main.post(onPlaying)
    }

    @JavascriptInterface
    fun failed(code: Int) {
        main.post { onFail(code) }
    }
}

/** A picture only: every touch belongs to the player's own controls above it. */
private class PictureWebView(context: Context) : WebView(context) {
    override fun dispatchTouchEvent(event: MotionEvent?): Boolean = false
}

/**
 * Run on YouTube's watch page: everything but the picture is hidden, the picture fills the box
 * with no sound, an advert is skipped where the page allows, and `sync` keeps it to the song.
 */
private fun dress(fit: Boolean) = """
(function(){
if(window.__am)return;window.__am=1;
var css=document.createElement('style');
css.textContent='html,body{background:#000!important;overflow:hidden!important}'+
'body *{visibility:hidden!important}'+
'#player-container-id,#player,.player-container,.html5-video-player{visibility:visible!important;position:fixed!important;top:0!important;left:0!important;width:100vw!important;height:100vh!important;transform:none!important;z-index:2147483646!important;background:#000!important}'+
'.html5-video-container{visibility:visible!important;width:100%!important;height:100%!important}'+
'video{visibility:visible!important;position:fixed!important;top:0!important;left:0!important;width:100vw!important;height:100vh!important;transform:none!important;object-fit:${if (fit) "contain" else "cover"}!important;z-index:2147483647!important}';
document.documentElement.appendChild(css);
window.__on=true;
setInterval(function(){
var v=document.querySelector('video');if(!v)return;v.muted=true;
if(document.querySelector('.ad-showing')){var s=document.querySelector('.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button');if(s)s.click();if(v.paused)v.play();return;}
if(v.paused&&window.__on)v.play();
if(v.readyState>=2&&v.videoWidth>0)App.playing();
},400);
window.sync=function(t,on,rate){var v=document.querySelector('video');if(!v)return;window.__on=on;v.muted=true;
if(document.querySelector('.ad-showing'))return;
if(!on){if(!v.paused)v.pause();return;}
if(v.paused)v.play();
if(v.playbackRate!=rate)v.playbackRate=rate;
var now=Date.now();if(Math.abs(v.currentTime-t)>0.9&&now-(window.__s||0)>3000){window.__s=now;v.currentTime=t+0.4;}};
})();
""".trimIndent()

/**
 * [videoId]'s picture from YouTube's own watch page, muted, keeping to the song's clock: the
 * same page a browser plays, so it needs no stream address of ours and no permission to embed.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun EmbeddedMusicVideo(
    videoId: String,
    fit: Boolean,
    onRenderedChanged: (Boolean) -> Unit,
    onFailed: (String) -> Unit,
    modifier: Modifier,
) = key(videoId) {
    var view by remember { mutableStateOf<WebView?>(null) }
    var rendered by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
    // A moment for the page to be dressed before it is shown.
    LaunchedEffect(started) {
        if (started) {
            delay(500)
            rendered = true
        }
    }
    val report by rememberUpdatedState(onRenderedChanged)
    val fail by rememberUpdatedState(onFailed)

    LaunchedEffect(rendered) { report(rendered) }
    LaunchedEffect(Unit) {
        delay(PAGE_WAIT_MS)
        if (!started) {
            TrackLog.w("MusicVideo", "watch page: nothing after ${PAGE_WAIT_MS}ms", about = videoId)
            fail("no picture after ${PAGE_WAIT_MS / 1000} seconds")
        }
    }
    LaunchedEffect(view, started) {
        val target = view ?: return@LaunchedEffect
        while (true) {
            // Asked again each time: the page redraws itself without loading anew.
            target.evaluateJavascript(dress(fit), null)
            if (started) {
                MusicVideoEngine.clock(videoId)?.let { (ms, on, rate) ->
                    target.evaluateJavascript("window.sync&&sync(${ms / 1000.0},$on,$rate)", null)
                    target.keepScreenOn = on
                }
            }
            delay(500)
        }
    }

    Box(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { context ->
                PictureWebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    setBackgroundColor(Color.BLACK)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    webChromeClient = WebChromeClient()
                    settings.userAgentString = settings.userAgentString.replace("; wv", "").replace("Version/4.0 ", "")
                    // Answers YouTube's cookie question ahead, so the page opens on the video.
                    android.webkit.CookieManager.getInstance().setCookie("https://m.youtube.com", "SOCS=CAI; Domain=.youtube.com; Path=/")
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean =
                            request.url.host?.endsWith("youtube.com") != true
                    }
                    addJavascriptInterface(
                        EmbedBridge(
                            onPlaying = { started = true },
                            onFail = { code -> fail("error $code") },
                        ),
                        "App",
                    )
                    val start = ((MusicVideoEngine.clock(videoId)?.first ?: 0L) / 1000L).toInt()
                    loadUrl("https://m.youtube.com/watch?v=$videoId&t=${start}s")
                    view = this
                }
            },
            onRelease = {
                if (view === it) view = null
                it.removeJavascriptInterface("App")
                it.destroy()
            },
            modifier = Modifier.alpha(if (rendered) 1f else 0.01f).fillMaxSize(),
        )
    }
}
