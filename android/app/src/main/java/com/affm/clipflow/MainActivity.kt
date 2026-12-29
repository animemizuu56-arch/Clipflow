package com.affm.clipflow

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import java.io.OutputStream

class MainActivity : ComponentActivity() {
    companion object {
        private const val START_URL = "https://clipflow-affmstudio.vercel.app/"
        private val ALLOWED_HOSTS = setOf(
            "clipflow-affmstudio.vercel.app",
            "clipflow-roan-five.vercel.app",
            "clipflow-git-main-affmstudio.vercel.app",
            "clipflow-3dvzof9wx-affmstudio.vercel.app"
        )
    }

    private lateinit var webView: WebView
    private var fileChooserCallback: android.webkit.ValueCallback<Array<Uri>>? = null
    private val filePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = fileChooserCallback
        fileChooserCallback = null
        callback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(12, 13, 22)
        window.navigationBarColor = android.graphics.Color.rgb(12, 13, 22)

        webView = WebView(this)
        webView.setBackgroundColor(android.graphics.Color.rgb(12, 13, 22))
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = true
            safeBrowsingEnabled = true
            userAgentString = userAgentString + " ClipFlowAndroid/0.5.0"
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false)
        webView.addJavascriptInterface(DownloadBridge(this), "ClipFlowDownloads")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                if (uri.scheme == "about") return false
                if (uri.scheme == "https" && ALLOWED_HOSTS.contains(uri.host ?: "")) return false
                openExternal(uri)
                return true
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                if (ALLOWED_HOSTS.contains(Uri.parse(url).host ?: "")) installBlobDownloadSupport(view)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: android.webkit.ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams
            ): Boolean {
                fileChooserCallback?.onReceiveValue(null)
                fileChooserCallback = filePathCallback
                return try {
                    filePicker.launch(fileChooserParams.createIntent())
                    true
                } catch (_: Exception) {
                    fileChooserCallback = null
                    filePathCallback.onReceiveValue(null)
                    false
                }
            }
        }

        webView.setDownloadListener { url, userAgent, _, mimeType, _ ->
            if (url.startsWith("https://")) {
                try {
                    val request = DownloadManager.Request(Uri.parse(url))
                        .setMimeType(mimeType)
                        .addRequestHeader("User-Agent", userAgent)
                        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "ClipFlow-" + System.currentTimeMillis())
                    getSystemService(DownloadManager::class.java).enqueue(request)
                    Toast.makeText(this, "Unduhan dimulai", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this, "Unduhan tidak dapat dimulai", Toast.LENGTH_SHORT).show()
                }
            }
        }

        if (savedInstanceState != null) webView.restoreState(savedInstanceState)
        else webView.loadUrl(START_URL)
        setContentView(webView)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::webView.isInitialized && webView.canGoBack()) webView.goBack()
                else finish()
            }
        })
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
    }

    private fun openExternal(uri: Uri) {
        if (uri.scheme !in setOf("https", "http", "mailto", "tel")) return
        try { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        catch (_: Exception) { Toast.makeText(this, "Tautan tidak dapat dibuka", Toast.LENGTH_SHORT).show() }
    }

    private fun installBlobDownloadSupport(view: WebView) {
        val script = """
            (function(){
              if(window.__clipFlowBlobBridgeInstalled)return;
              window.__clipFlowBlobBridgeInstalled=true;
              document.addEventListener('click',async function(event){
                const link=event.target.closest('a[download]');
                if(!link||!link.href||!link.href.startsWith('blob:'))return;
                event.preventDefault();event.stopImmediatePropagation();
                try{
                  const blob=await (await fetch(link.href)).blob();
                  const name=(link.download||'clipflow-video.mp4').replace(/[\\/:*?"<>|]/g,'_');
                  if(!window.ClipFlowDownloads.start(name,blob.type||'application/octet-stream'))throw new Error('storage');
                  const bytes=new Uint8Array(await blob.arrayBuffer());
                  const size=196608;
                  for(let offset=0;offset<bytes.length;offset+=size){
                    let binary='';
                    const part=bytes.subarray(offset,Math.min(offset+size,bytes.length));
                    for(let i=0;i<part.length;i++)binary+=String.fromCharCode(part[i]);
                    window.ClipFlowDownloads.chunk(btoa(binary));
                  }
                  window.ClipFlowDownloads.finish();
                }catch(error){window.ClipFlowDownloads.abort();console.error('ClipFlow download failed',error);}
              },true);
            })();
        """.trimIndent()
        view.evaluateJavascript(script, null)
    }

    private inner class DownloadBridge(private val context: Context) {
        private var output: OutputStream? = null
        private var pendingUri: Uri? = null
        private var totalBytes = 0L
        private val maxBytes = 350L * 1024L * 1024L

        @Synchronized
        @JavascriptInterface
        fun start(fileName: String, mimeType: String): Boolean {
            abort()
            return try {
                val safeName = fileName.substringAfterLast('/').substringAfterLast('\\')
                    .replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "clipflow-download" }
                val safeMime = if (mimeType in setOf("video/mp4", "application/json", "audio/mpeg")) mimeType else "application/octet-stream"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
                    put(MediaStore.MediaColumns.MIME_TYPE, safeMime)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                } else null
                if (uri == null) return false
                pendingUri = uri
                output = context.contentResolver.openOutputStream(uri)
                totalBytes = 0
                output != null
            } catch (_: Exception) {
                abort()
                false
            }
        }

        @Synchronized
        @JavascriptInterface
        fun chunk(encoded: String) {
            try {
                val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
                totalBytes += bytes.size
                if (totalBytes > maxBytes) { abort(); return }
                output?.write(bytes)
            } catch (_: Exception) { abort() }
        }

        @Synchronized
        @JavascriptInterface
        fun finish() {
            try {
                output?.flush()
                output?.close()
                output = null
                pendingUri?.let { uri ->
                    val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    context.contentResolver.update(uri, values, null, null)
                }
                pendingUri = null
                runOnUiThread { Toast.makeText(this@MainActivity, "Video tersimpan di folder Download", Toast.LENGTH_LONG).show() }
            } catch (_: Exception) { abort() }
        }

        @Synchronized
        @JavascriptInterface
        fun abort() {
            try { output?.close() } catch (_: Exception) {}
            output = null
            pendingUri?.let { try { context.contentResolver.delete(it, null, null) } catch (_: Exception) {} }
            pendingUri = null
            totalBytes = 0
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::webView.isInitialized) webView.saveState(outState)
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            fileChooserCallback?.onReceiveValue(null)
            fileChooserCallback = null
            webView.removeJavascriptInterface("ClipFlowDownloads")
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
        super.onDestroy()
    }
}
