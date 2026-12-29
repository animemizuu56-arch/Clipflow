package com.affm.clipflow

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import java.io.OutputStream

class MainActivity : ComponentActivity() {
    companion object {
        private const val START_URL = "https://clipflow-roan-five.vercel.app/"
        private const val APP_VERSION = "0.6.0"
        private val ALLOWED_HOSTS = setOf("clipflow-roan-five.vercel.app")
        private const val BG = 0xFF0C0D16.toInt()
        private const val PANEL = 0xFF171A27.toInt()
        private const val TEXT = 0xFFF5F6FA.toInt()
        private const val MUTED = 0xFF9BA3B8.toInt()
        private const val ACCENT = 0xFF8B7CFF.toInt()
    }

    private lateinit var root: FrameLayout
    private lateinit var webView: WebView
    private lateinit var loading: ProgressBar
    private lateinit var errorPanel: LinearLayout
    private lateinit var errorTitle: TextView
    private lateinit var errorMessage: TextView
    private lateinit var retryButton: Button
    private var fileChooserCallback: android.webkit.ValueCallback<Array<Uri>>? = null
    private var pageLoaded = false
    private var pageFailed = false
    private var connectivityManager: ConnectivityManager? = null

    private val filePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = fileChooserCallback
        fileChooserCallback = null
        callback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            runOnUiThread {
                if (pageFailed && hasInternet()) {
                    errorTitle.text = "Koneksi kembali"
                    errorMessage.text = "Internet sudah terhubung. Muat ulang ClipFlow untuk melanjutkan."
                    retryButton.text = "Muat ulang"
                }
            }
        }

        override fun onLost(network: Network) {
            runOnUiThread {
                if (!pageLoaded) showNativeError(
                    "Tidak ada koneksi internet",
                    "ClipFlow membutuhkan koneksi internet untuk membuka ruang kerja. Periksa jaringan lalu coba lagi."
                )
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        window.decorView.systemUiVisibility = 0

        root = FrameLayout(this).apply { setBackgroundColor(BG) }
        webView = WebView(this).apply { setBackgroundColor(BG) }
        loading = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = false
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            indeterminateTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            visibility = View.GONE
        }
        buildNativeErrorPanel()
        root.addView(webView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))
        root.addView(loading, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.TOP
        ))
        root.addView(errorPanel, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ).apply { gravity = Gravity.CENTER })
        errorPanel.visibility = View.GONE
        setContentView(root)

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
            userAgentString = userAgentString + " ClipFlowAndroid/$APP_VERSION"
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

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (ALLOWED_HOSTS.contains(Uri.parse(url).host ?: "")) {
                    pageFailed = false
                    loading.visibility = View.VISIBLE
                    loading.progress = 5
                    errorPanel.visibility = View.GONE
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (ALLOWED_HOSTS.contains(Uri.parse(url).host ?: "")) {
                    pageLoaded = true
                    pageFailed = false
                    loading.progress = 100
                    loading.visibility = View.GONE
                    errorPanel.visibility = View.GONE
                    installBlobDownloadSupport(view)
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    pageLoaded = false
                    showNativeError(
                        if (!hasInternet()) "Koneksi internet terputus" else "ClipFlow tidak dapat dibuka",
                        if (!hasInternet()) "Periksa Wi-Fi atau data seluler, lalu coba lagi." else "Terjadi gangguan saat memuat ClipFlow. Coba muat ulang."
                    )
                }
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: android.webkit.WebResourceResponse) {
                if (request.isForMainFrame && errorResponse.statusCode >= 500) {
                    pageLoaded = false
                    showNativeError("Server sedang bermasalah", "Layanan ClipFlow sedang tidak merespons. Tunggu sebentar lalu coba lagi.")
                }
            }

            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                pageLoaded = false
                showNativeError("ClipFlow perlu dimuat ulang", "Komponen tampilan Android berhenti. Muat ulang aplikasi untuk melanjutkan.")
                return true
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, progress: Int) {
                if (!pageFailed) {
                    loading.progress = progress
                    loading.visibility = if (progress in 1..99) View.VISIBLE else View.GONE
                }
            }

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
                    showNativeToast("Pemilih file tidak dapat dibuka")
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
                    showNativeToast("Unduhan dimulai. Cek notifikasi Android.")
                } catch (_: Exception) {
                    showNativeToast("Unduhan gagal dimulai")
                }
            }
        }

        connectivityManager = getSystemService(ConnectivityManager::class.java)
        try { connectivityManager?.registerDefaultNetworkCallback(networkCallback) } catch (_: Exception) {}

        if (savedInstanceState != null && webView.restoreState(savedInstanceState) != null) {
            // Restore the previous native WebView session.
        } else if (hasInternet()) {
            webView.loadUrl(START_URL)
        } else {
            showNativeError("Tidak ada koneksi internet", "Hubungkan perangkat ke internet untuk membuka ClipFlow.")
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    errorPanel.visibility == View.VISIBLE && pageLoaded -> errorPanel.visibility = View.GONE
                    ::webView.isInitialized && webView.canGoBack() -> webView.goBack()
                    else -> finish()
                }
            }
        })
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
    }

    private fun buildNativeErrorPanel() {
        errorPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(24), dp(28), dp(24))
            setBackgroundColor(BG)
        }
        val mark = TextView(this).apply {
            text = "C"
            textSize = 34f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(TEXT)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(ACCENT)
            }
        }
        errorPanel.addView(mark, LinearLayout.LayoutParams(dp(64), dp(64)).apply { bottomMargin = dp(24) })
        errorTitle = TextView(this).apply {
            text = "ClipFlow tidak dapat dibuka"
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(TEXT)
            gravity = Gravity.CENTER
        }
        errorPanel.addView(errorTitle, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })
        errorMessage = TextView(this).apply {
            text = "Periksa koneksi internet lalu coba lagi."
            textSize = 14f
            setTextColor(MUTED)
            gravity = Gravity.CENTER
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        errorPanel.addView(errorMessage, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(24) })
        retryButton = Button(this).apply {
            text = "Coba lagi"
            isAllCaps = false
            textSize = 15f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(ACCENT)
            }
            setOnClickListener {
                if (hasInternet()) {
                    errorPanel.visibility = View.GONE
                    pageFailed = false
                    pageLoaded = false
                    webView.loadUrl(START_URL)
                } else {
                    errorTitle.text = "Masih offline"
                    errorMessage.text = "Internet belum terhubung. Periksa jaringan lalu coba lagi."
                    showNativeToast("Perangkat belum terhubung ke internet")
                }
            }
        }
        errorPanel.addView(retryButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ))
    }

    private fun showNativeError(title: String, message: String) {
        runOnUiThread {
            pageFailed = true
            loading.visibility = View.GONE
            errorTitle.text = title
            errorMessage.text = message
            retryButton.text = "Coba lagi"
            errorPanel.visibility = View.VISIBLE
        }
    }

    private fun hasInternet(): Boolean {
        val cm = connectivityManager ?: getSystemService(ConnectivityManager::class.java)
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun showNativeToast(message: String) {
        runOnUiThread { Toast.makeText(this, message, Toast.LENGTH_LONG).show() }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun openExternal(uri: Uri) {
        if (uri.scheme !in setOf("https", "http", "mailto", "tel")) return
        try { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        catch (_: Exception) { showNativeToast("Tautan tidak dapat dibuka") }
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
                    if(!window.ClipFlowDownloads.chunk(btoa(binary)))throw new Error('write');
                  }
                  if(!window.ClipFlowDownloads.finish())throw new Error('finish');
                }catch(error){
                  try{window.ClipFlowDownloads.abort();}catch(_){}
                  console.error('ClipFlow download failed',error);
                  alert('Unduhan gagal disimpan. Coba lagi atau gunakan file yang lebih kecil.');
                }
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
        fun chunk(encoded: String): Boolean {
            return try {
                val stream = output ?: return false
                val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
                if (totalBytes + bytes.size > maxBytes) {
                    abort()
                    return false
                }
                stream.write(bytes)
                totalBytes += bytes.size
                true
            } catch (_: Exception) {
                abort()
                false
            }
        }

        @Synchronized
        @JavascriptInterface
        fun finish(): Boolean {
            return try {
                val stream = output ?: return false
                val uri = pendingUri ?: return false
                stream.flush()
                stream.close()
                output = null
                val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                context.contentResolver.update(uri, values, null, null)
                pendingUri = null
                runOnUiThread { Toast.makeText(this@MainActivity, "Video tersimpan di Download", Toast.LENGTH_LONG).show() }
                true
            } catch (_: Exception) {
                abort()
                false
            }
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
        try { connectivityManager?.unregisterNetworkCallback(networkCallback) } catch (_: Exception) {}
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
