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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/**
 * Trusted, bundled React UI. Clip metadata, effect catalog and effect stack come from
 * the active native project. Playback, persistence and rendering remain native.
 */
@Composable
fun ReactEffectStudioPanel(
    model: AppViewModel,
    project: Project,
    clip: Clip,
    preview: Preview,
    playhead: Double,
) {
    var webView by remember(clip.id) { mutableStateOf<WebView?>(null) }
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

    AndroidView(
        modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp, max = 380.dp),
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
                addJavascriptInterface(EffectStackBridge(model, clip.id, preview), "ClipFlowBridge")
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                        val target = request.url.toString()
                        return !(target.startsWith("file:///android_asset/react-lab/") || target == "about:blank")
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        view.evaluateJavascript(
                            "window.ClipFlowReact?.setInitialEffects($initialEffects, $playhead, ${clip.duration}, $quotedProjectName, $quotedClipLabel, $nativeCatalog);",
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

    LaunchedEffect(webView, initialEffects, playhead, clip.duration, projectName, clipLabel) {
        webView?.evaluateJavascript(
            "window.ClipFlowReact?.setInitialEffects($initialEffects, $playhead, ${clip.duration}, $quotedProjectName, $quotedClipLabel, $nativeCatalog);",
            null,
        )
    }
    LaunchedEffect(webView, playhead) {
        webView?.evaluateJavascript("window.ClipFlowReact?.setPlayhead($playhead);", null)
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
    private val preview: Preview,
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
            val index = project.clips.indexOfFirst { it.id == clipId }
            val clip = project.clips.getOrNull(index) ?: return@post
            preview.pause()
            preview.seek(project.startOf(index) + time.coerceIn(0.0, clip.duration))
        }
    }
}
