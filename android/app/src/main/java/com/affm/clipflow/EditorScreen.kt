package com.affm.clipflow

import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.viewModelScope
import org.json.JSONObject

fun LazyListScope.editorPage(model: AppViewModel) {
    val editor = model.editor
    item {
        LaunchedEffect(Unit) { if (editor.history == null) editor.loadHistory() }
        PageHeading("Auto Video Editor", "Potong jeda dan ubah format otomatis, langsung di perangkatmu.")
    }
    editor.selected?.let { job -> item(key = "job-" + job.id) { JobView(model, job) } }
    item {
        val waiting = editor.jobs.count { it.status == "antre" }
        if (waiting > 0) Txt("$waiting video menunggu antrean.", color = LocalPalette.current.muted)
    }
    item { PickVideo(editor) }
    item { PresetGrid(editor) }
    item { KeyframeBox(editor) }
    item { Options(editor) }
    item { Btn("Mulai auto edit", Modifier.fillMaxWidth(), icon = Ic.Film, enabled = editor.video != null) { editor.enqueue() } }
    item { H2("Riwayat editing", Modifier.padding(top = 12.dp)) }
    val history = editor.history
    when {
        history == null -> item { Txt("Memuat riwayat...", color = LocalPalette.current.muted) }
        editor.historyError.isNotEmpty() -> item { Txt(editor.historyError, color = LocalPalette.current.muted) }
        history.isEmpty() -> item { Empty(Ic.Film, "Belum ada proyek video", "Video yang kamu edit akan tercatat di sini.") }
        else -> items(history, key = { "history-" + it.optString("id") }) { HistoryCard(editor, it) }
    }
}

@Composable
private fun PickVideo(editor: EditorState) {
    val p = LocalPalette.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) editor.pickVideo(uri) }
    Glass {
        H2("1. Pilih video")
        val shape = RoundedCornerShape(p.radius)
        Column(
            Modifier.fillMaxWidth().clip(shape).background(p.accent.copy(alpha = 0.08f)).border(2.dp, p.accent, shape)
                .clickable { pick.launch(arrayOf("video/*")) }.padding(horizontal = 16.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Ic.Upload, null, Modifier.size(30.dp), p.ink)
            Txt(editor.video?.name ?: "Pilih dari galeri atau penyimpanan", weight = FontWeight.Bold, align = TextAlign.Center)
            Txt(editor.video?.let { mb(it.size) } ?: "MP4, MOV, WebM. Maksimal 300 MB dan 5 menit.", 12, color = p.muted, align = TextAlign.Center)
        }
        if (editor.error.isNotEmpty()) Txt(editor.error, 13, color = p.bad)
        if (editor.video != null) Link("Hapus video") { editor.video = null }
        Txt("Video tidak diunggah. Semua diproses di ponselmu.", 13, color = p.muted)
    }
}

@Composable
private fun PresetGrid(editor: EditorState) {
    val p = LocalPalette.current
    Glass {
        H2("2. Pilih preset")
        PRESETS.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (id, preset) ->
                    val on = editor.settings.preset == id
                    val shape = RoundedCornerShape(18.dp)
                    Column(
                        Modifier.weight(1f).height(96.dp).clip(shape).background(if (on) p.accent.copy(alpha = 0.18f) else p.fill)
                            .border(if (on) 2.dp else 1.dp, if (on) p.accent else p.line, shape)
                            .clickable { editor.settings = editor.settings.copy(preset = id) }.padding(12.dp),
                    ) {
                        Txt(preset.label, weight = FontWeight.Bold)
                        Txt(preset.desc, 12, color = p.muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyframeBox(editor: EditorState) {
    val p = LocalPalette.current
    var open by rememberSaveable { mutableStateOf(false) }
    val video = editor.video
    Glass {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, Arrangement.SpaceBetween) {
            Txt("Keyframe zoom dan posisi", weight = FontWeight.ExtraBold)
            Txt(if (open) "−" else "+", 22, color = p.ink)
        }
        if (!open) return@Glass
        if (video == null) Txt("Pilih video dulu.", 13, color = p.muted) else KeyframeEditor(editor, video.uri)
    }
}

@Composable
private fun Options(editor: EditorState) {
    val p = LocalPalette.current
    var open by rememberSaveable { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) editor.pickMusic(uri) }
    val s = editor.settings
    Glass {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, Arrangement.SpaceBetween) {
            Txt("Pengaturan lain", weight = FontWeight.ExtraBold)
            Txt(if (open) "−" else "+", 22, color = p.ink)
        }
        if (!open) return@Glass
        Txt("Rasio", 12, color = p.muted)
        Seg(listOf("9:16" to "9:16", "1:1" to "1:1", "16:9" to "16:9"), s.ratio) { editor.settings = s.copy(ratio = it) }
        Txt("Resolusi", 12, color = p.muted)
        Seg(listOf(480 to "480p", 720 to "720p", 1080 to "1080p"), s.resolution) { editor.settings = s.copy(resolution = it) }
        Txt("Bingkai", 12, color = p.muted)
        Seg(listOf("crop" to "Potong tengah", "pad" to "Muat utuh"), s.fit) { editor.settings = s.copy(fit = it) }
        Txt("Jeda hening", 12, color = p.muted)
        Seg(listOf(true to "Potong", false to "Biarkan"), s.cutSilence) { editor.settings = s.copy(cutSilence = it) }
        Txt("Durasi maksimal (diambil dari awal)", 12, color = p.muted)
        Seg(listOf(0 to "Penuh", 15 to "15 dtk", 30 to "30 dtk", 60 to "60 dtk"), s.target) { editor.settings = s.copy(target = it) }
        Txt("Musik latar (file milikmu atau berlisensi)", 12, color = p.muted)
        Btn(editor.music?.name ?: "Pilih musik", Modifier.fillMaxWidth(), Style.SECONDARY, Ic.Upload) { pick.launch(arrayOf("audio/*")) }
        editor.music?.let { music ->
            MusicPreview(music.uri, s.musicVolume)
            GlassSlider("Volume musik", s.musicVolume, 5..100, "%") { editor.settings = editor.settings.copy(musicVolume = it) }
            Link("Hapus musik") { editor.music = null }
        }
        Txt("Subtitle otomatis belum tersedia.", 12, color = p.muted)
    }
}

@Composable
private fun JobView(model: AppViewModel, job: VideoJob) {
    val p = LocalPalette.current
    val editor = model.editor
    val output = job.output
    when {
        job.status == "selesai" && output != null -> {
            val context = LocalContext.current
            val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
                if (uri != null) model.viewModelScope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.openOutputStream(uri)!!.use { out -> output.file.inputStream().use { it.copyTo(out) } } }.isSuccess
                    }
                    model.toast(if (ok) "Video tersimpan." else "Gagal menyimpan video.")
                }
            }
            Glass {
                H2("Hasil editing")
                Player(output.file)
                Txt("${clock(output.sourceDuration)} menjadi ${clock(output.duration)}, ${output.segments} klip, ${mb(output.file.length())}", 13, color = p.muted)
                Btn("Download MP4", Modifier.fillMaxWidth(), icon = Ic.Download) {
                    save.launch(job.video.name.substringBeforeLast('.') + "-clipflow.mp4")
                }
                // Pemilih file hanya tersedia untuk job yang dibuat pada sesi ini.
                if (job.video.uri != android.net.Uri.EMPTY) {
                    Btn("Edit ulang", Modifier.fillMaxWidth(), Style.SECONDARY) {
                        editor.video = job.video
                        editor.music = job.music
                        editor.settings = job.settings
                        editor.selected = null
                    }
                    Btn("Buat versi lain", Modifier.fillMaxWidth(), Style.SECONDARY) {
                        editor.video = job.video
                        editor.music = job.music
                        editor.selected = null
                    }
                }
            }
        }
        job.status == "gagal" -> Glass {
            H2("Proses gagal")
            Txt(job.error)
            Btn("Ubah pengaturan", style = Style.SECONDARY) {
                editor.video = job.video
                editor.music = job.music
                editor.settings = job.settings
                editor.selected = null
            }
        }
        job.status != "dibatalkan" -> Glass {
            val view = LocalView.current
            DisposableEffect(Unit) {
                view.keepScreenOn = true
                onDispose { view.keepScreenOn = false }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                H2(STATUS[job.status].orEmpty())
                Txt("${(job.progress * 100).roundToInt()}%")
            }
            LinearProgressIndicator({ job.progress }, Modifier.fillMaxWidth().height(10.dp), p.accent, p.fill)
            if (job.detail.isNotEmpty()) Txt(job.detail, 12, color = p.muted)
            Txt("Biarkan aplikasi tetap terbuka sampai selesai.", 13, color = p.muted)
            Btn("Batalkan", style = Style.SECONDARY) { editor.cancel(job) }
        }
    }
}

@Composable
private fun Player(file: File) {
    key(file.path) {
        AndroidView(
            factory = { context ->
                VideoView(context).apply {
                    val controls = MediaController(context)
                    controls.setAnchorView(this)
                    setMediaController(controls)
                    setVideoPath(file.path)
                    setOnPreparedListener { seekTo(1) }
                }
            },
            modifier = Modifier.fillMaxWidth().height(420.dp),
            onRelease = { it.stopPlayback() },
        )
    }
}

@Composable
private fun HistoryCard(editor: EditorState, row: JSONObject) {
    val p = LocalPalette.current
    var ask by remember { mutableStateOf(false) }
    val id = row.optString("id")
    val live = editor.jobs.firstOrNull { it.id == id }
    val status = live?.status ?: row.optString("status", "antre")
    val stale = live == null && status !in setOf("selesai", "gagal", "dibatalkan")
    Glass {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Pill(if (stale) "Terputus" else STATUS[status].orEmpty(), if (status == "selesai") "Selesai" else "")
            Txt(PRESETS[row.optString("preset")]?.label.orEmpty(), 12, color = p.muted)
        }
        Txt(row.optString("title"), weight = FontWeight.Bold)
        val detail = if (!row.isNull("output_duration")) {
            "${clock(row.optDouble("output_duration"))}, ${mb(row.optLong("output_size"))}, ${row.optJSONObject("settings")?.optString("ratio").orEmpty()}"
        } else if (row.isNull("error_message")) "" else row.optString("error_message")
        if (detail.isNotEmpty()) Txt(detail, 13, color = p.muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(dateLabel(row.optString("created_at")), 12, color = p.muted, modifier = Modifier.weight(1f))
            if (status == "selesai") IconBtn(Ic.Eye, "Lihat hasil") { editor.open(row) }
            if (live == null || status in setOf("selesai", "gagal", "dibatalkan")) IconBtn(Ic.Trash, "Hapus") { ask = true }
        }
    }
    if (ask) Confirm("Hapus proyek?", "Proyek ini dan file hasilnya akan dihapus.", "Hapus", { ask = false }) {
        ask = false
        editor.remove(id)
    }
}
