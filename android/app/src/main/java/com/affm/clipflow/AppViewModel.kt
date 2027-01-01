package com.affm.clipflow

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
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
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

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
    val tanya = Tanya(this)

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
    private var chatFor = ""

    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    /** Proyek ditulis di satu utas tersendiri, berurutan, supaya layar tidak tersendat. */
    private val disk = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    init {
        InstallReceiver.onFailure = { updater.installFailed() }
        updater.refreshPermission()
        val last = prefs.getInt("version", 0)
        if (last != 0 && last < BuildConfig.VERSION_CODE) toast("ClipFlow sudah diperbarui ke versi ${BuildConfig.VERSION_NAME}.")
        prefs.edit().putInt("version", BuildConfig.VERSION_CODE).apply()
        updater.check(quiet = true)
    }

    override fun onCleared() {
        InstallReceiver.onFailure = null
        disk.shutdown()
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
    fun create(uris: List<Uri>, autoCut: Boolean = false, jj: Boolean = false) {
        if (uris.isEmpty() || busy.isNotEmpty()) return
        busy = "Menyiapkan media..."
        viewModelScope.launch {
            val id = newId()
            val clips = import(id, uris)
            if (clips.isNotEmpty()) {
                val name = "Proyek " + SimpleDateFormat("d MMM HH.mm", Locale("id", "ID")).format(Date())
                var next = Project(id = id, name = name, clips = clips)
                val first = clips.first()
                if (first.width > first.height) next = next.copy(ratio = "16:9")
                // JJ instan: preset pro, ketukan tetap, tiap gambar dua detik.
                if (jj) next = next.copy(ratio = "9:16", jj = "pro", beats = steadyBeats()).fitToBeats(4)
                open(next)
                save(next)
                startOnJj = jj
                if (autoCut) clips.forEach { cut(it.id) }
            } else {
                store.delete(id)
            }
            busy = ""
        }
    }

    private suspend fun import(projectId: String, uris: List<Uri>): List<Clip> = uris.mapNotNull { uri ->
        runCatching { if (store.isPicture(uri)) store.picture(projectId, uri) else withContext(Dispatchers.IO) { store.clip(projectId, uri) } }
            .onFailure { toast(if (it is IllegalArgumentException) it.message.orEmpty() else "File tidak bisa dibuka.") }
            .getOrNull()
    }

    /** Proyek baru langsung membuka panel JJ. */
    var startOnJj = false

    private fun steadyBeats() = (0 until 600).map { it * 0.5 }

    /** Pilih gaya JJ; bila belum ada ketukan, cari dari musik atau pakai ketukan tetap. */
    fun chooseJj(style: String) {
        val now = project ?: return
        val none = now.beats.isEmpty() && style != "mati"
        edit(now.copy(jj = style, beats = if (none && now.music == null) steadyBeats() else now.beats))
        if (none && now.music != null) detectBeats()
    }

    fun savePhoto(at: Double) {
        val current = project ?: return
        if (busy.isNotEmpty() || current.clips.isEmpty()) return
        busy = "Menyimpan foto..."
        viewModelScope.launch {
            val ok = runCatching { store.savePicture(Exporter.frame(getApplication(), current, at)) }.getOrDefault(false)
            busy = ""
            toast(if (ok) "Foto tersimpan di galeri, folder Pictures/ClipFlow." else "Foto gagal disimpan.")
        }
    }

    fun addClips(uris: List<Uri>) {
        val id = project?.id ?: return
        if (uris.isEmpty()) return
        busy = "Menambahkan media..."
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
        if (next.id != chatFor) {
            tanya.clear()
            chatFor = next.id
        }
        past = emptyList()
        future = emptyList()
        export = null
        project = next
    }

    fun close() {
        project = null
    }

    private fun save(next: Project) {
        disk.execute {
            runCatching { store.save(next) }.onFailure {
                android.util.Log.e("ClipFlow", "Simpan", it)
                main.post { toast("Proyek gagal disimpan. Periksa ruang penyimpanan.") }
            }
        }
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


    /**
     * Apply a complete stack received from the trusted local React WebView.
     * Values are checked against the native catalog before entering the project model.
     */
    fun replaceEffectStackFromBridge(clipId: String, message: String) {
        val current = project ?: return
        val clip = current.clips.firstOrNull { it.id == clipId } ?: return
        val next = runCatching {
            val root = JSONObject(message)
            require(root.optInt("version") == 1 && root.optString("type") == "effectStackChanged")
            val array = root.getJSONObject("payload").getJSONArray("effects")
            require(array.length() <= 30) { "Terlalu banyak efek dalam satu klip." }
            (0 until array.length()).mapNotNull { index ->
                val raw = array.getJSONObject(index)
                val type = raw.optString("type")
                val definition = EffectCatalog.definition(type) ?: return@mapNotNull null
                val parsed = EffectLayer.fromJson(raw)
                val start = parsed.start.coerceIn(0.0, clip.duration)
                val end = if (parsed.end == Double.MAX_VALUE) clip.duration else parsed.end.coerceIn(start, clip.duration)
                val frames = parsed.keyframes.filter { it.time in 0.0..clip.duration }.map { frame ->
                    frame.copy(values = EffectCatalog.normalize(definition, frame.values))
                }.sortedBy { it.time }
                parsed.copy(
                    start = start,
                    end = end,
                    parameters = EffectCatalog.normalize(definition, parsed.parameters),
                    keyframes = frames,
                )
            }
        }.getOrElse {
            android.util.Log.w("ClipFlow", "React effect bridge rejected payload", it)
            return
        }
        if (clip.effects == next) return
        // Live slider updates are persisted without creating dozens of undo checkpoints.
        change(current.update(clipId) { it.copy(effects = next) })
        commit()
    }

    /** Tambahkan satu efek baru ke stack klip yang dipilih. */
    fun addEffect(clipId: String, type: String) {
        val current = project ?: return
        val clip = current.clips.firstOrNull { it.id == clipId } ?: return
        val layer = EffectCatalog.create(type) ?: return
        edit(current.update(clipId) { it.copy(effects = it.effects + layer.copy(end = clip.duration)) })
    }

    fun updateEffect(clipId: String, effectId: String, change: (EffectLayer) -> EffectLayer) {
        val current = project ?: return
        if (current.clips.none { it.id == clipId && it.effects.any { effect -> effect.id == effectId } }) return
        edit(current.update(clipId) { clip ->
            clip.copy(effects = clip.effects.map { if (it.id == effectId) change(it) else it })
        })
    }

    fun setEffectParameter(clipId: String, effectId: String, parameterId: String, value: Float) {
        updateEffect(clipId, effectId) { layer ->
            val definition = EffectCatalog.definition(layer.type) ?: return@updateEffect layer
            val parameter = definition.parameters.firstOrNull { it.id == parameterId } ?: return@updateEffect layer
            layer.copy(parameters = layer.parameters + (parameterId to value.coerceIn(parameter.minimum, parameter.maximum)))
        }
    }

    fun toggleEffect(clipId: String, effectId: String) {
        updateEffect(clipId, effectId) { it.copy(enabled = !it.enabled) }
    }

    fun removeEffect(clipId: String, effectId: String) {
        val current = project ?: return
        val clip = current.clips.firstOrNull { it.id == clipId } ?: return
        if (clip.effects.none { it.id == effectId }) return
        edit(current.update(clipId) { it.copy(effects = it.effects.filterNot { effect -> effect.id == effectId }) })
    }

    fun moveEffect(clipId: String, effectId: String, by: Int) {
        val current = project ?: return
        val clip = current.clips.firstOrNull { it.id == clipId } ?: return
        val from = clip.effects.indexOfFirst { it.id == effectId }
        val to = from + by
        if (from < 0 || to !in clip.effects.indices) return
        val reordered = clip.effects.toMutableList().also { it.add(to, it.removeAt(from)) }
        edit(current.update(clipId) { it.copy(effects = reordered) })
    }

    /** Tambahkan atau ganti keyframe parameter pada waktu lokal klip. */
    fun setEffectKeyframe(clipId: String, effectId: String, time: Double) {
        updateEffect(clipId, effectId) { layer ->
            val clip = project?.clips?.firstOrNull { it.id == clipId } ?: return@updateEffect layer
            val at = time.coerceIn(0.0, clip.duration)
            val frame = EffectKeyframe(at, layer.valuesAt(at))
            layer.copy(keyframes = (layer.keyframes.filterNot { kotlin.math.abs(it.time - at) < 0.001 } + frame).sortedBy { it.time })
        }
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

    /** Cari ketukan dari musik; tanpa musik, dari suara video. */
    fun detectBeats() {
        val current = project ?: return
        if (busy.isNotEmpty()) return
        busy = "Mencari ketukan..."
        viewModelScope.launch {
            val beats = runCatching {
                val music = current.music
                if (music != null) {
                    val length = withContext(Dispatchers.IO) { Exporter.lengthOf(music.file) }
                    // Disiapkan sampai 5 menit supaya video yang ditambah panjang tetap dapat ketukan.
                    Exporter.beats(music.file, length)?.let { loopBeats(it, length, maxOf(current.duration, 300.0)) }
                } else {
                    current.clips.flatMapIndexed { i, c ->
                        Exporter.beats(c.file, c.length).orEmpty().filter { it >= c.start && it < c.end }
                            .map { current.startOf(i) + (it - c.start) / c.speed }
                    }
                }
            }.getOrNull().orEmpty()
            busy = ""
            val now = project?.takeIf { it.id == current.id } ?: return@launch
            if (beats.isEmpty()) toast("Ketukan tidak terbaca. Tambahkan sendiri dengan tombol Tandai.")
            else edit(now.copy(beats = beats, jj = if (now.jj == "mati") "campur" else now.jj))
        }
    }

    /** Tulis ucapan pada audio menjadi lapisan subtitle; subtitle lama diganti. */
    fun makeSubtitles(fromMusic: Boolean, language: String) {
        val current = project ?: return
        if (busy.isNotEmpty()) return
        if (current.duration > Subtitles.MAX_SECONDS) {
            toast("Subtitle otomatis maksimal 10 menit.")
            return
        }
        busy = "Menyiapkan audio..."
        viewModelScope.launch {
            try {
                val lines = Subtitles.make(getApplication(), current, fromMusic, language) { busy = it }
                val now = project?.takeIf { it.id == current.id } ?: return@launch
                if (lines.isEmpty()) toast("Tidak ada ucapan yang terdengar.")
                else {
                    edit(now.copy(texts = now.texts.filterNot { it.sub } + lines))
                    toast("${lines.size} baris subtitle dibuat.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("ClipFlow", "Subtitle", e)
                subtitleError = e.message ?: "Subtitle gagal dibuat."
                toast(subtitleError)
            } finally {
                busy = ""
            }
        }
    }

    var subtitleError by mutableStateOf("")

    /** Lirik yang diketik sendiri, satu baris per subtitle. */
    fun useLyrics(text: String) {
        val now = project ?: return
        val lines = Subtitles.fromText(text, now.markers, now.duration, now.texts.filter { it.sub })
        if (lines.isEmpty()) return
        edit(now.copy(texts = now.texts.filterNot { it.sub } + lines))
        toast("${lines.size} baris dipasang.")
    }

    fun addShape(shape: String, at: Double): String? {
        val now = project ?: return null
        val from = at.coerceAtMost((now.duration - 0.5).coerceAtLeast(0.0))
        val item = TextItem(text = SHAPES.first { it.first == shape }.second, shape = shape, start = from, end = (from + 3).coerceAtMost(now.duration), y = 0.5f, size = 0.08f)
        edit(now.copy(texts = now.texts + item))
        return item.id
    }

    fun addPhoto(uri: Uri, at: Double) {
        val id = project?.id ?: return
        viewModelScope.launch {
            val file = runCatching { withContext(Dispatchers.IO) { store.copy(id, uri) } }.getOrNull()
            val now = project?.takeIf { it.id == id } ?: return@launch
            if (file == null || withContext(Dispatchers.IO) { android.graphics.BitmapFactory.decodeFile(file.path) } == null) {
                toast("Foto tidak bisa dibuka.")
                return@launch
            }
            val from = at.coerceAtMost((now.duration - 0.5).coerceAtLeast(0.0))
            edit(now.copy(texts = now.texts + TextItem(text = "Stiker", image = file.path, start = from, end = (from + 3).coerceAtMost(now.duration), y = 0.5f)))
        }
    }

    /** Tempelkan teks/stiker pada benda yang diketuk (fx, fy pada bingkai), lalu ikuti gerakannya. */
    fun track(itemId: String, fx: Float, fy: Float, at: Double) {
        val current = project ?: return
        val item = current.texts.firstOrNull { it.id == itemId } ?: return
        if (busy.isNotEmpty()) return
        busy = "Melacak gerakan..."
        viewModelScope.launch {
            val index = current.locate(at).first
            val path = runCatching { follow(current, index, fx, fy, at, minOf(item.end, at + 15)) }.getOrNull().orEmpty()
            busy = ""
            val now = project?.takeIf { it.id == current.id } ?: return@launch
            if (path.size < 2) {
                toast("Tidak bisa melacak di titik itu. Coba benda yang lebih jelas.")
                return@launch
            }
            edit(now.copy(texts = now.texts.map { if (it.id == itemId) it.copy(track = path, x = 0.5f, y = 0.42f, start = at) else it }))
            toast("Teks mengikuti benda selama ${"%.1f".format(path.last().time - at)} detik.")
        }
    }

    private suspend fun follow(project: Project, index: Int, fx: Float, fy: Float, from: Double, until: Double): List<TrackPoint> =
        withContext(Dispatchers.Default) {
            val clip = project.clips[index]
            val begin = project.startOf(index)
            val last = minOf(until, begin + clip.duration)
            val mapping = Mapping(project, clip)
            val reader = android.media.MediaMetadataRetriever()
            try {
                reader.setDataSource(clip.file)
                fun source(t: Double) = clip.start + (t - begin) * clip.speed
                fun frame(t: Double): Gray? {
                    val us = (source(t) * 1_000_000).toLong()
                    val option = android.media.MediaMetadataRetriever.OPTION_CLOSEST
                    val bitmap = if (android.os.Build.VERSION.SDK_INT >= 27) reader.getScaledFrameAtTime(us, option, 240, 240) else reader.getFrameAtTime(us, option)
                    return bitmap?.let { grayOf(it) }
                }
                val first = frame(from) ?: return@withContext emptyList()
                val (u, v) = mapping.toVideo(fx, fy, source(from))
                val tracker = Tracker(first, u.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
                val points = mutableListOf(mapping.toFrame(u, v, source(from)).let { TrackPoint(from, it.first, it.second) })
                var t = from + 0.1
                while (t < last) {
                    coroutineContext.ensureActive()
                    val next = frame(t) ?: break
                    tracker.next(next)
                    val (x, y) = mapping.toFrame(tracker.x / next.width, tracker.y / next.height, source(t))
                    points.add(TrackPoint(t, x, y, tracker.size))
                    t += 0.1
                }
                points
            } finally {
                reader.release()
            }
        }

    private fun grayOf(source: android.graphics.Bitmap): Gray {
        val scale = 200f / maxOf(source.width, source.height)
        val small = android.graphics.Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(16), (source.height * scale).toInt().coerceAtLeast(16), true)
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        for (i in pixels.indices) {
            val p = pixels[i]
            pixels[i] = ((p shr 16 and 255) * 54 + (p shr 8 and 255) * 183 + (p and 255) * 19) shr 8
        }
        return Gray(small.width, small.height, pixels)
    }

    fun rename(target: Project, name: String) {
        if (name.isNotBlank()) save(target.copy(name = name.trim().take(60)))
    }

    fun delete(target: Project) {
        disk.execute { store.delete(target.id) }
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
