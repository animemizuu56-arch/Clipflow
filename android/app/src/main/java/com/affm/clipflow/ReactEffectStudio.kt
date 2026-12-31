package com.affm.clipflow

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import org.json.JSONArray

/**
 * Trusted, bundled React UI. Project state and rendering remain in the native Android layer.
 * JavaScript is enabled only for this local asset and the narrow effect-stack bridge.
 */
@Composable
fun ReactEffectStudioPanel(model: AppViewModel, project: Project, preview: Preview, clip: Clip) {
    var webView by remember(clip.id) { mutableStateOf<WebView?>(null) }
    val clipIndex = project.clips.indexOfFirst { it.id == clip.id }
    val playhead = if (clipIndex >= 0) (preview.time - project.startOf(clipIndex)).coerceIn(0.0, clip.duration) else 0.0
    val initialEffects = remember(clip.effects) {
        JSONArray(clip.effects.map { it.toJson() }).toString()
    }

    AndroidView(
        modifier = Modifier.fillMaxWidth().heightIn(min = 540.dp, max = 760.dp),
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(Color.rgb(11, 13, 18))
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = false
                settings.allowFileAccess = true
                settings.allowContentAccess = false
                settings.allowFileAccessFromFileURLs = false
                settings.allowUniversalAccessFromFileURLs = false
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                settings.setSupportZoom(false)
                isVerticalScrollBarEnabled = true
                isHorizontalScrollBarEnabled = false
                addJavascriptInterface(EffectStackBridge(model, clip.id), "ClipFlowBridge")
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                        val target = request.url.toString()
                        return !(target.startsWith("file:///android_asset/react-lab/") || target == "about:blank")
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        view.evaluateJavascript(
                            "window.ClipFlowReact?.setInitialEffects($initialEffects, $playhead);",
                            null,
                        )
                    }
                }
                webView = this
                loadUrl("file:///android_asset/react-lab/index.html")
            }
        },
        update = { view -> webView = view },
    )

    LaunchedEffect(webView) {
        webView?.evaluateJavascript(
            "window.ClipFlowReact?.setInitialEffects($initialEffects);",
            null,
        )
    }

    DisposableEffect(webView) {
        onDispose {
            webView?.apply {
                stopLoading()
                removeJavascriptInterface("ClipFlowBridge")
                destroy()
            }
            webView = null
        }
    }
}

private class EffectStackBridge(
    private val model: AppViewModel,
    private val clipId: String,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun postMessage(message: String) {
        if (message.length > 128_000) return
        main.post { model.replaceEffectStackFromBridge(clipId, message) }
    }
}
