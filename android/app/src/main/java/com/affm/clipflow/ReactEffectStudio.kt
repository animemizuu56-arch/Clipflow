package com.affm.clipflow

import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebResourceError
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/**
 * Trusted, bundled React UI. WebViewAssetLoader serves the bundled Vite modules
 * from an HTTPS-like origin so Android WebView can load ES modules without file:// CORS failures.
 */
@Composable
fun ReactEffectStudioPanel(
    model: AppViewModel,
    project: Project,
    clip: Clip,
    playhead: Double,
    onSeek: (Double) -> Unit,
) {
    var webView by remember(clip.id) { mutableStateOf<WebView?>(null) }
    var pageReady by remember(clip.id) { mutableStateOf(false) }
    var loadError by remember(clip.id) { mutableStateOf<String?>(null) }
    val clipIndex = project.clips.indexOfFirst { it.id == clip.id }.coerceAtLeast(0)
    val clipLabel = "Klip ${clipIndex + 1}"
    val projectName = project.name
    val initialEffects = remember(clip.effects) {
        JSONArray(clip.effects.map { it.toJson() }).toString()
    }
    val nativeCatalog = remember {
        val accents = mapOf(
            "blur" to "#91aaff", "glow" to "#ffc56e", "shake" to "#b69aff",
            "glitch" to "#62dce1", "motion_blur" to "#79c9dc",
            "rgb_split" to "#ec8fc6", "vignette" to "#d59bdf", "pixelate" to "#a3d98c",
        )
        JSONArray(EffectCatalog.all.map { definition ->
            JSONObject()
                .put("id", definition.id)
                .put("name", definition.name)
                .put("category", definition.category)
                .put("detail", definition.description)
                .put("accent", accents[definition.id] ?: "#d9f36a")
                .put("rendererReady", EffectRenderer.supportedTypes.contains(definition.id))
                .put("animationReady", definition.id == "shake")
                .put("params", JSONArray(definition.parameters.map { parameter ->
                    JSONObject()
                        .put("id", parameter.id)
                        .put("label", parameter.label)
                        .put("min", parameter.minimum.toDouble())
                        .put("max", parameter.maximum.toDouble())
                        .put("step", if (parameter.maximum <= 1f) 0.01 else if (parameter.id == "rotation") 0.1 else 1.0)
                }))
                .put("defaults", JSONArray(definition.parameters.map { it.default.toDouble() }))
        }).toString()
    }
    val quotedProjectName = JSONObject.quote(projectName)
    val quotedClipLabel = JSONObject.quote(clipLabel)

    Box(modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp, max = 380.dp)) {
    AndroidView(
        modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp, max = 380.dp),
        factory = { ctx ->
            val assetLoader = WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx))
                .build()
            WebView(ctx).apply {
                setBackgroundColor(Color.rgb(11, 13, 18))
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.cacheMode = WebSettings.LOAD_NO_CACHE
                settings.setSupportZoom(false)
                isVerticalScrollBarEnabled = true
                isHorizontalScrollBarEnabled = false
                addJavascriptInterface(EffectStackBridge(model, clip.id, clip.duration, onSeek), "ClipFlowBridge")
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                        Log.e("ClipFlowReact", "${message.message()} (${message.sourceId()}:${message.lineNumber()})")
                        return true
                    }
                }
                webViewClient = object : WebViewClientCompat() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest,
                    ): WebResourceResponse? = assetLoader.shouldInterceptRequest(request.url)

                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        val target = request.url.toString()
                        return !(target.startsWith("https://appassets.androidplatform.net/assets/react-lab/") || target == "about:blank")
                    }

                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) {
                            loadError = "Gagal memuat Effect Studio: ${error.description} (kode ${error.errorCode})"
                            Log.e("ClipFlowReact", loadError ?: "main frame load error")
                        }
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        if (url.startsWith("https://appassets.androidplatform.net/assets/react-lab/")) {
                            pageReady = true
                            loadError = null
                            Log.i("ClipFlowReact", "HTML selesai dimuat: $url")
                        }
                    }
                }
                webView = this
                loadUrl("https://appassets.androidplatform.net/assets/react-lab/index.html")
            }
        },
        update = { view -> webView = view },
    )
    if (loadError != null) Text(text = loadError!!)
    }

    LaunchedEffect(webView, pageReady, initialEffects, clip.duration, projectName, clipLabel) {
        if (pageReady) webView?.evaluateJavascript(
            "window.ClipFlowReact?.setInitialEffects($initialEffects, $playhead, ${clip.duration}, $quotedProjectName, $quotedClipLabel, $nativeCatalog);",
            null,
        )
    }
    LaunchedEffect(webView, pageReady, playhead) {
        if (pageReady) webView?.evaluateJavascript("window.ClipFlowReact?.setPlayhead($playhead);", null)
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
    private val clipDuration: Double,
    private val onSeek: (Double) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun postMessage(message: String) {
        if (message.length > 128_000) return
        main.post { model.replaceEffectStackFromBridge(clipId, message) }
    }

    @JavascriptInterface
    fun seekTo(time: Double) {
        if (!time.isFinite()) return
        main.post {
            val project = model.project ?: return@post
            if (project.clips.none { it.id == clipId }) return@post
            onSeek(time.coerceIn(0.0, clipDuration))
        }
    }
}
