package com.affm.clipflow

import android.app.Application
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab(val title: String) { HOME("Beranda"), PROJECTS("Proyek"), SETTINGS("Setelan") }

sealed interface Export {
    data class Running(val progress: Float) : Export
    data class Done(val file: File, val inGallery: Boolean) : Export
    data class Failed(val message: String) : Export
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("clipflow", Context.MODE_PRIVATE)
    val store = Store(app)
    val updater = Updater(this)

    var tab by mutableStateOf(Tab.HOME)
    var projects by mutableStateOf(store.load())
        private set
    var project by mutableStateOf<Project?>(null)
        private set
    var busy by mutableStateOf("")
        private set
    var export by mutableStateOf<Export?>(null)
        private set
    var quality by mutableStateOf(prefs.getInt("quality", 720))
        private set
    var glass by mutableStateOf(prefs.getBoolean("glass", true))
        private set

    private var past by mutableStateOf<List<Project>>(emptyList())
    private var future by mutableStateOf<List<Project>>(emptyList())
    private var exporting: Job? = null

    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    init {
        updater.check(quiet = true)
    }

    fun toast(message: String) = Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show()

    fun chooseQuality(value: Int) {
        quality = value
        prefs.edit().putInt("quality", value).apply()
    }

    fun chooseGlass(value: Boolean) {
        glass = value
        prefs.edit().putBoolean("glass", value).apply()
    }

    /** Buat proyek baru dari video terpilih; autoCut langsung membuang jeda hening. */
    fun create(uris: List<Uri>, autoCut: Boolean = false) {
        if (uris.isEmpty() || busy.isNotEmpty()) return
        busy = "Menyiapkan video..."
        viewModelScope.launch {
            val id = newId()
            val clips = import(id, uris)
            if (clips.isNotEmpty()) {
                val name = "Proyek " + SimpleDateFormat("d MMM HH.mm", Locale("id", "ID")).format(Date())
                var next = Project(id = id, name = name, clips = clips)
                val first = clips.first()
                if (first.width > first.height) next = next.copy(ratio = "16:9")
                open(next)
                save(next)
                if (autoCut) clips.forEach { cut(it.id) }
            } else {
                store.delete(id)
            }
            busy = ""
        }
    }

    private suspend fun import(projectId: String, uris: List<Uri>): List<Clip> = uris.mapNotNull { uri ->
        runCatching { withContext(Dispatchers.IO) { store.clip(projectId, uri) } }
            .onFailure { toast(if (it is IllegalArgumentException) it.message.orEmpty() else "Video tidak bisa dibuka.") }
            .getOrNull()
    }

    fun addClips(uris: List<Uri>) {
        val id = project?.id ?: return
        if (uris.isEmpty()) return
        busy = "Menambahkan video..."
        viewModelScope.launch {
            val clips = import(id, uris)
            project?.takeIf { it.id == id }?.let { edit(it.copy(clips = it.clips + clips)) }
            busy = ""
        }
    }

    fun addMusic(uri: Uri, onReady: (Music) -> Unit) {
        val id = project?.id ?: return
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { Music(store.copy(id, uri).path, store.name(uri)) } }
                .onSuccess(onReady)
                .onFailure { toast("Musik tidak bisa dibuka.") }
        }
    }

    fun open(next: Project) {
        past = emptyList()
        future = emptyList()
        export = null
        project = next
    }

    fun close() {
        project = null
        projects = store.load()
    }

    private fun save(next: Project) {
        store.save(next)
        projects = listOf(next) + projects.filterNot { it.id == next.id }
    }

    /** Simpan keadaan sekarang untuk tombol urungkan. */
    fun checkpoint() {
        val current = project ?: return
        past = (past + current).takeLast(40)
        future = emptyList()
    }

    /** Ubah tanpa membuat titik urungkan (geseran yang sedang berlangsung). */
    fun change(next: Project) {
        project = next.copy(updatedAt = System.currentTimeMillis())
    }

    fun commit() {
        project?.let { save(it) }
    }

    fun edit(next: Project) {
        checkpoint()
        change(next)
        commit()
    }

    fun undo() {
        val previous = past.lastOrNull() ?: return
        future = future + (project ?: return)
        past = past.dropLast(1)
        project = previous
        commit()
    }

    fun redo() {
        val next = future.lastOrNull() ?: return
        past = past + (project ?: return)
        future = future.dropLast(1)
        project = next
        commit()
    }

    /** Ganti satu klip dengan potongan-potongan bersuaranya. */
    suspend fun cut(clipId: String) {
        val clip = project?.clips?.firstOrNull { it.id == clipId } ?: return
        busy = "Mencari jeda hening..."
        val keep = runCatching { Exporter.voiced(clip) }.getOrNull()
        val current = project ?: return
        val index = current.clips.indexOfFirst { it.id == clipId }
        busy = ""
        if (index < 0) return
        when {
            keep == null -> toast("Klip ini tidak punya suara.")
            keep.isEmpty() -> toast("Seluruh klip hening, tidak ada yang dipotong.")
            keep.size == 1 && keep[0].first <= clip.start + 0.05 && keep[0].second >= clip.end - 0.05 -> toast("Tidak ada jeda yang perlu dipotong.")
            else -> {
                val parts = keep.map { (a, b) -> clip.copy(id = newId(), start = a, end = b) }
                edit(current.copy(clips = current.clips.subList(0, index) + parts + current.clips.subList(index + 1, current.clips.size)))
                toast("Jeda dipotong menjadi ${parts.size} klip.")
            }
        }
    }

    fun autoCut(clipId: String) {
        if (busy.isEmpty()) viewModelScope.launch { cut(clipId) }
    }

    fun rename(target: Project, name: String) {
        if (name.isNotBlank()) save(target.copy(name = name.trim().take(60)))
    }

    fun delete(target: Project) {
        store.delete(target.id)
        projects = projects.filterNot { it.id == target.id }
    }

    fun startExport(short: Int) {
        val current = project ?: return
        chooseQuality(short)
        export = Export.Running(0f)
        exporting = viewModelScope.launch {
            val folder = File(getApplication<Application>().cacheDir, "export").apply { mkdirs() }
            folder.listFiles()?.forEach { it.delete() }
            val file = File(folder, "ClipFlow-${System.currentTimeMillis()}.mp4")
            export = try {
                Exporter.export(getApplication(), current, short, file) { p -> if (export is Export.Running) export = Export.Running(p) }
                Export.Done(file, withContext(Dispatchers.IO) { store.saveToGallery(file, file.name) })
            } catch (e: CancellationException) {
                file.delete()
                throw e
            } catch (e: Throwable) {
                android.util.Log.e("ClipFlow", "Ekspor", e)
                file.delete()
                Export.Failed("Ekspor gagal. Coba resolusi 720p atau klip yang lebih pendek.")
            }
        }
    }

    fun closeExport() {
        exporting?.cancel()
        export = null
    }
}
