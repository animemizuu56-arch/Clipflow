package com.affm.clipflow

import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

val STATUS = mapOf(
    "antre" to "Menunggu antrean", "menganalisis" to "Menganalisis video", "memotong" to "Memotong dan menyusun klip",
    "merender" to "Merender hasil akhir", "selesai" to "Selesai", "gagal" to "Gagal", "dibatalkan" to "Dibatalkan",
)
private val FINISHED = setOf("selesai", "gagal", "dibatalkan")

data class Picked(val uri: Uri, val name: String, val size: Long)

fun mb(bytes: Long) = String.format(Locale("id", "ID"), "%.1f MB", bytes / 1048576.0)
fun clock(seconds: Double) = seconds.roundToInt().let { "%d:%02d".format(it / 60, it % 60) }

class VideoJob(val id: String, val owner: String, val video: Picked, val music: Picked?, val settings: Settings) {
    var status by mutableStateOf("antre")
    var progress by mutableStateOf(0f)
    var detail by mutableStateOf("")
    var error by mutableStateOf("")
    var output by mutableStateOf<Output?>(null)
}

class EditorState(private val model: AppViewModel) {
    var video by mutableStateOf<Picked?>(null)
    var music by mutableStateOf<Picked?>(null)
    var settings by mutableStateOf(Settings())
    var error by mutableStateOf("")
    var selected by mutableStateOf<VideoJob?>(null)
    var history by mutableStateOf<List<JSONObject>?>(null)
        private set
    var historyError by mutableStateOf("")
        private set
    val jobs = mutableStateListOf<VideoJob>()
    private var running: Job? = null
    private var current: VideoJob? = null

    private val context get() = model.getApplication<android.app.Application>()
    private val store get() = context.getSharedPreferences("clipflow", 0)
    private fun folder() = File(context.filesDir, "video/" + model.workspaceId()).apply { mkdirs() }
    fun resultFile(id: String) = File(folder(), "$id.mp4")

    private fun describe(uri: Uri): Picked {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use {
            if (it.moveToFirst()) {
                it.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { i -> i >= 0 }?.let { i -> name = it.getString(i) ?: name }
                it.getColumnIndex(OpenableColumns.SIZE).takeIf { i -> i >= 0 }?.let { i -> size = it.getLong(i) }
            }
        }
        return Picked(uri, name, size)
    }

    fun pickVideo(uri: Uri) {
        error = ""
        val file = describe(uri)
        if (file.size > EditorEngine.MAX_BYTES) {
            error = "Ukuran ${mb(file.size)} melebihi batas 300 MB."
        } else {
            video = file
            settings = settings.copy(keyframes = emptyList())
        }
    }

    fun pickMusic(uri: Uri) {
        val file = describe(uri)
        if (file.size > 30L * 1048576) model.toast("Musik maksimal 30 MB.") else music = file
    }

    private fun localKey() = "video.history." + model.workspaceId()

    private fun readLocal(): List<JSONObject> = runCatching { JSONArray(store.getString(localKey(), "[]")).objects() }.getOrDefault(emptyList())

    private fun writeLocal(rows: List<JSONObject>) = store.edit().putString(localKey(), JSONArray(rows.take(30)).toString()).apply()

    fun loadHistory() {
        if (!model.signedIn) {
            history = readLocal()
            historyError = ""
            return
        }
        val owner = model.workspaceId()
        model.viewModelScope.launch {
            val rows = runCatching { withContext(Dispatchers.IO) { model.api.videoList() } }
            if (owner != model.workspaceId()) return@launch
            history = rows.getOrDefault(emptyList())
            historyError = if (rows.isSuccess) "" else "Riwayat belum bisa dimuat. Periksa koneksi."
        }
    }

    private fun settingsJson(job: VideoJob) = JSONObject()
        .put("preset", job.settings.preset).put("ratio", job.settings.ratio).put("resolution", job.settings.resolution)
        .put("fit", job.settings.fit).put("cutSilence", job.settings.cutSilence).put("target", job.settings.target)
        .put("musicVolume", job.settings.musicVolume).put("music", job.music != null)

    private fun newRow(job: VideoJob) = JSONObject()
        .put("id", job.id).put("title", job.video.name.take(120).ifBlank { "Video" }).put("preset", job.settings.preset)
        .put("settings", settingsJson(job)).put("source_name", job.video.name.take(200)).put("source_size", job.video.size)

    private suspend fun record(job: VideoJob, values: JSONObject) {
        if (job.owner != model.workspaceId()) return
        values.put("updated_at", nowIso())
        if (model.signedIn) {
            runCatching { withContext(Dispatchers.IO) { model.api.videoUpdate(job.id, values) } }
        } else {
            val rows = readLocal()
            val row = rows.firstOrNull { it.optString("id") == job.id } ?: newRow(job).put("created_at", nowIso())
            values.keys().forEach { row.put(it, values.get(it)) }
            writeLocal(listOf(row) + rows.filterNot { it.optString("id") == job.id })
            history = readLocal()
        }
    }

    fun enqueue() {
        val file = video ?: return
        val job = VideoJob(UUID.randomUUID().toString(), model.workspaceId(), file, music, settings)
        jobs.add(0, job)
        selected = job
        model.viewModelScope.launch {
            if (model.signedIn) {
                runCatching { withContext(Dispatchers.IO) { model.api.videoInsert(newRow(job)) } }
                    .onFailure { model.toast("Video tetap diproses, tetapi riwayat cloud tidak tersimpan.") }
            } else {
                record(job, JSONObject().put("status", "antre"))
            }
            pump()
        }
    }

    private fun pump() {
        if (running?.isActive == true) return
        val job = jobs.lastOrNull { it.status == "antre" } ?: return
        current = job
        running = model.viewModelScope.launch {
            try {
                val result = EditorEngine.process(
                    context, job.video.uri, job.music?.uri, job.settings, resultFile(job.id),
                ) { status, progress, detail ->
                    if (job.status != "dibatalkan") {
                        val changed = job.status != status
                        job.status = status
                        job.progress = progress
                        job.detail = detail
                        if (changed) model.viewModelScope.launch {
                            if (job.status !in FINISHED) record(job, JSONObject().put("status", status))
                        }
                    }
                }
                job.output = result
                job.status = "selesai"
                prune()
                record(
                    job,
                    JSONObject().put("status", "selesai").put("source_duration", result.sourceDuration)
                        .put("output_duration", result.duration).put("output_size", result.file.length())
                        .put("segment_count", result.segments),
                )
                model.toast("Video selesai diedit.")
            } catch (e: CancellationException) {
                resultFile(job.id).delete()
                throw e
            } catch (e: Throwable) {
                resultFile(job.id).delete()
                android.util.Log.e("ClipFlow", "Editor", e)
                job.error = if (e is IllegalArgumentException) e.message.orEmpty()
                else "Video gagal diproses. Coba video lebih pendek atau resolusi 480p."
                job.status = "gagal"
                record(job, JSONObject().put("status", "gagal").put("error_message", job.error.take(500)))
            }
            loadHistory()
        }.also { it.invokeOnCompletion { model.viewModelScope.launch { pump() } } }
    }

    fun cancel(job: VideoJob) {
        job.status = "dibatalkan"
        if (current === job) running?.cancel()
        if (selected === job) selected = null
        model.viewModelScope.launch { record(job, JSONObject().put("status", "dibatalkan")) }
    }

    /** Simpan maksimal 5 hasil di perangkat. */
    private fun prune() {
        folder().listFiles()?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
    }

    fun open(row: JSONObject) {
        val id = row.getString("id")
        val file = resultFile(id)
        if (!file.exists()) return model.toast("File hasil hanya ada di perangkat tempat video diproses.")
        selected = jobs.firstOrNull { it.id == id && it.output != null } ?: VideoJob(
            id, model.workspaceId(), Picked(Uri.EMPTY, row.optString("title", "video"), 0), null, Settings(),
        ).apply {
            status = "selesai"
            output = Output(file, row.optDouble("output_duration", 0.0), row.optDouble("source_duration", 0.0), row.optInt("segment_count"))
        }
    }

    fun remove(id: String) {
        model.viewModelScope.launch {
            if (model.signedIn) {
                val ok = runCatching { withContext(Dispatchers.IO) { model.api.delete("video_projects", id) } }.isSuccess
                if (!ok) return@launch model.toast("Belum bisa dihapus. Periksa koneksi.")
            } else {
                writeLocal(readLocal().filterNot { it.optString("id") == id })
            }
            resultFile(id).delete()
            jobs.removeAll { it.id == id }
            if (selected?.id == id) selected = null
            history = history?.filterNot { it.optString("id") == id }
            model.toast("Proyek dihapus.")
        }
    }

    fun reset() {
        running?.cancel()
        jobs.forEach { it.status = "dibatalkan" }
        jobs.clear()
        video = null
        music = null
        settings = Settings()
        error = ""
        selected = null
        history = null
    }
}
