package com.affm.clipflow

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.viewModelScope
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Pembaruan dari bucket publik "releases": latest.json berisi versionCode, versionName, sha256.
 * Android tetap memeriksa tanda tangan APK dan meminta konfirmasi pemasangan.
 */
class Updater(private val model: AppViewModel) {
    var status by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var ready by mutableStateOf<File?>(null)
        private set
    private var found: JSONObject? = null
    var available by mutableStateOf(false)
        private set
    val releaseNotes: String
        get() = found?.optString("releaseNotes")?.takeIf { it.isNotBlank() }
            ?: "Perbaikan stabilitas dan peningkatan performa."

    private fun open(name: String): HttpURLConnection = (URL(BASE + name).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 60_000
        useCaches = false
    }

    fun check(quiet: Boolean = false) {
        if (busy) return
        busy = true
        if (!quiet) status = "Memeriksa..."
        model.viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val c = open("latest.json?t=" + System.currentTimeMillis())
                    try {
                        if (c.responseCode != 200) null else JSONObject(c.inputStream.bufferedReader().readText())
                    } finally {
                        c.disconnect()
                    }
                }
            }
            val info = result.getOrNull()
            found = info
            available = info != null && info.optInt("versionCode") > BuildConfig.VERSION_CODE
            status = when {
                available -> "Versi ${info!!.optString("versionName")} tersedia."
                quiet -> ""
                result.isFailure -> "Tidak bisa memeriksa. Sambungkan internet lalu coba lagi."
                info == null -> "Belum ada rilis yang diterbitkan."
                else -> "Sudah versi terbaru (${BuildConfig.VERSION_NAME})."
            }
            busy = false
        }
    }

    fun download() {
        val info = found ?: return
        if (busy) return
        busy = true
        model.viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val folder = File(model.getApplication<android.app.Application>().cacheDir, "update").apply { mkdirs() }
                    val file = File(folder, "ClipFlow.apk")
                    val c = open("ClipFlow.apk?v=" + info.optInt("versionCode"))
                    try {
                        check(c.responseCode == 200)
                        val total = c.contentLength.toLong()
                        val digest = MessageDigest.getInstance("SHA-256")
                        var done = 0L
                        var shown = -1L
                        c.inputStream.use { input ->
                            file.outputStream().use { out ->
                                val buffer = ByteArray(65536)
                                while (true) {
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    done += n
                                    check(done <= 200L * 1024 * 1024)
                                    digest.update(buffer, 0, n)
                                    out.write(buffer, 0, n)
                                    val percent = if (total > 0) done * 100 / total else 0
                                    if (percent != shown) {
                                        shown = percent
                                        model.viewModelScope.launch { if (busy) status = "Mengunduh $percent%" }
                                    }
                                }
                            }
                        }
                        val hash = digest.digest().joinToString("") { "%02x".format(it) }
                        if (!hash.equals(info.optString("sha256"), ignoreCase = true)) {
                            file.delete()
                            error("hash")
                        }
                        file
                    } finally {
                        c.disconnect()
                    }
                }
            }
            busy = false
            ready = result.getOrNull()
            status = if (ready != null) "Unduhan selesai. Membuka pemasang Android..." else "Unduhan gagal atau file tidak utuh. Coba lagi."
        }
    }

    private companion object {
        const val BASE = "https://ywntfkkkghdzkgzpswch.supabase.co/storage/v1/object/public/releases/"
    }
}

@Composable
fun UpdateInstaller(model: AppViewModel) {
    val context = LocalContext.current
    var pendingFile by remember { mutableStateOf<File?>(null) }

    fun openInstaller(file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        val file = pendingFile
        if (file != null && context.packageManager.canRequestPackageInstalls()) {
            openInstaller(file)
        } else if (file != null) {
            model.toast("Izin pemasangan belum diberikan. Aktifkan izin untuk melanjutkan.")
        }
    }

    LaunchedEffect(model.updater.ready) {
        val file = model.updater.ready ?: return@LaunchedEffect
        pendingFile = file
        if (context.packageManager.canRequestPackageInstalls()) {
            openInstaller(file)
        } else {
            permissionLauncher.launch(
                Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)),
            )
        }
    }
}

@Composable
fun UpdateButton(model: AppViewModel) {
    val updater = model.updater
    // Setelah unduhan selesai, UpdateInstaller mengambil alih. Jangan tampilkan
    // tombol atau teks "Pasang" di dalam UI ClipFlow.
    if (updater.ready != null) return
    when {
        updater.available -> Btn(if (updater.busy) "Mengunduh..." else "Perbarui", icon = Ic.Download, enabled = !updater.busy) { updater.download() }
        else -> Btn("Cek pembaruan", style = Style.SECONDARY, enabled = !updater.busy) { updater.check() }
    }
}
