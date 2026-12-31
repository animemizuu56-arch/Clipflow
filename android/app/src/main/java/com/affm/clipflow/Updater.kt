package com.affm.clipflow

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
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
 * Pembaruan dari bucket publik "releases" (latest.json: versionCode, versionName, sha256).
 *
 * Ukuran ditampilkan dulu; satu ketukan "Perbarui" mengunduh lalu memasang lewat PackageInstaller.
 * Di Android 12 ke atas tidak ada dialog pemasangan setelah izin diberikan sekali.
 * Android tetap menolak APK yang tanda tangannya berbeda.
 */
class Updater(private val model: AppViewModel) {
    var status by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var ready by mutableStateOf<File?>(null)
        private set
    var available by mutableStateOf(false)
        private set
    var installing by mutableStateOf(false)
        private set
    var allowed by mutableStateOf(false)
        private set
    private var found: JSONObject? = null
    private var checkedAt = 0L
    /** Lembar pemberitahuan sedang ditampilkan. */
    var show by mutableStateOf(false)
    var total by mutableStateOf(0L)
        private set
    var done by mutableStateOf(0L)
        private set

    private val context: Context get() = model.getApplication<android.app.Application>()

    val versionName: String get() = found?.optString("versionName").orEmpty()
    val releaseNotes: String
        get() = found?.optString("releaseNotes")?.takeIf { it.isNotBlank() }
            ?: "Perbaikan stabilitas dan peningkatan performa."

    private fun open(name: String): HttpURLConnection = (URL(BASE + name).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 60_000
        useCaches = false
    }

    fun refreshPermission() {
        allowed = context.packageManager.canRequestPackageInstalls()
    }

    /** Dipanggil tiap aplikasi tampil lagi. */
    fun resumed() {
        refreshPermission()
        installing = false
        InstallReceiver.takeConfirm()?.let { runCatching { context.startActivity(it) } }
        if (SystemClock.elapsedRealtime() - checkedAt > 30 * 60_000) check(quiet = true)
    }

    fun check(quiet: Boolean = false) {
        if (busy) return
        busy = true
        checkedAt = SystemClock.elapsedRealtime()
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
            val newer = info != null && info.optInt("versionCode") > BuildConfig.VERSION_CODE
            total = if (newer) withContext(Dispatchers.IO) { sizeOf(info!!) } else 0L
            available = newer
            status = when {
                available -> "Versi ${info!!.optString("versionName")} tersedia" + if (total > 0) ", ${megabytes(total)}." else "."
                quiet -> ""
                result.isFailure -> "Tidak bisa memeriksa. Sambungkan internet lalu coba lagi."
                info == null -> "Belum ada rilis yang diterbitkan."
                else -> "Sudah versi terbaru (${BuildConfig.VERSION_NAME})."
            }
            busy = false
            if (available) show = true
            else if (info != null) withContext(Dispatchers.IO) { File(context.cacheDir, "update").deleteRecursively() }
        }
    }

    /** Ukuran APK dari server tanpa mengunduhnya. */
    private fun sizeOf(info: JSONObject): Long = runCatching {
        val c = open("ClipFlow.apk?v=" + info.optInt("versionCode"))
        try {
            c.requestMethod = "HEAD"
            c.setRequestProperty("Accept-Encoding", "identity")
            if (c.responseCode == 200) c.contentLengthLong.coerceAtLeast(0) else 0L
        } finally {
            c.disconnect()
        }
    }.getOrDefault(0L)

    /** Satu ketukan: unduh lalu langsung perbarui. */
    fun update() {
        if (!allowed || installing) return
        if (ready != null) install() else download(then = ::install)
    }

    fun download(then: () -> Unit = {}) {
        val info = found ?: return
        if (busy) return
        busy = true
        done = 0
        model.viewModelScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { fetch(info) } }
            busy = false
            ready = result.getOrNull()
            status = if (ready != null) "Versi baru sudah diunduh." else "Unduhan gagal atau file tidak utuh. Coba lagi."
            if (ready != null) then()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun fetch(info: JSONObject): File {
        val expected = info.optString("sha256")
        val folder = File(context.cacheDir, "update").apply { mkdirs() }
        val file = File(folder, "ClipFlow.apk")
        if (file.isFile && sha256(file).equals(expected, ignoreCase = true)) return file
        val part = File(folder, "ClipFlow.apk.part")
        val c = open("ClipFlow.apk?v=" + info.optInt("versionCode"))
        try {
            check(c.responseCode == 200)
            val length = c.contentLengthLong
            var received = 0L
            var shown = -1L
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        received += n
                        check(received <= 200L * 1024 * 1024)
                        out.write(buffer, 0, n)
                        val percent = if (length > 0) received * 100 / length else 0
                        if (percent != shown) {
                            shown = percent
                            val now = received
                            model.viewModelScope.launch {
                                done = now
                                if (length > 0) total = length
                            }
                        }
                    }
                }
            }
            check(sha256(part).equals(expected, ignoreCase = true))
            check(part.renameTo(file))
            return file
        } finally {
            c.disconnect()
            part.delete()
        }
    }

    /** Serahkan APK ke Android. Bila berhasil, ClipFlow tertutup dan sudah menjadi versi baru. */
    fun install() {
        val file = ready ?: return
        if (!available || installing || !allowed) return
        installing = true
        model.viewModelScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val installer = context.packageManager.packageInstaller
                    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                    params.setAppPackageName(context.packageName)
                    params.setSize(file.length())
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    }
                    val id = installer.createSession(params)
                    try {
                        installer.openSession(id).use { session ->
                            session.openWrite("clipflow.apk", 0, file.length()).use { out ->
                                file.inputStream().use { it.copyTo(out) }
                                session.fsync(out)
                            }
                            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                            val reply = PendingIntent.getBroadcast(
                                context, id, Intent(context, InstallReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or mutable,
                            )
                            session.commit(reply.intentSender)
                        }
                    } catch (e: Exception) {
                        runCatching { installer.abandonSession(id) }
                        throw e
                    }
                }
            }
            if (result.isFailure) installFailed()
        }
    }

    fun installFailed() {
        installing = false
        status = "Pembaruan gagal. Coba lagi."
    }

    companion object {
        fun megabytes(bytes: Long): String = String.format(java.util.Locale("id", "ID"), "%.1f MB", bytes / 1048576.0)

        const val BASE = "https://ywntfkkkghdzkgzpswch.supabase.co/storage/v1/object/public/releases/"
    }
}

/** Menerima jawaban Android tentang pemasangan pembaruan. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            // Android lama atau sebagian merek masih meminta konfirmasi.
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (MainActivity.visible) runCatching { context.startActivity(confirm) } else pending = confirm
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> onFailure?.invoke()
        }
    }

    companion object {
        private var pending: Intent? = null
        var onFailure: (() -> Unit)? = null
        fun takeConfirm(): Intent? = pending.also { pending = null }
    }
}

/** Izin "pasang aplikasi" cukup diberikan sekali; mengembalikan aksi yang membuka setelannya. */
@Composable
fun rememberInstallPermission(model: AppViewModel): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        model.updater.refreshPermission()
        if (model.updater.allowed) model.updater.update() else model.toast("Izin belum diaktifkan.")
    }
    return {
        launcher.launch(Intent(AndroidSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName)))
    }
}

@Composable
fun UpdateButton(model: AppViewModel) {
    val updater = model.updater
    if (updater.available) Btn("Perbarui", icon = Ic.Download) { updater.show = true }
    else Btn("Cek pembaruan", style = Style.SECONDARY, enabled = !updater.busy) { updater.check() }
}
