package com.affm.clipflow

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

val LAYER_COLORS = listOf(0xFFFFFFFF to "Putih", 0xFFFFE14D to "Kuning", 0xFFFF4D5E to "Merah", 0xFF34D6B0 to "Toska", 0xFF111111 to "Hitam")

/** Tombol kapsul bergaris halus di bawah pratinjau. */
@Composable
fun Pill(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(Ink.raised).border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.12f))), CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, Modifier.size(16.dp), Ink.text)
        Txt(label, 12, FontWeight.Bold, lines = 1)
    }
}

@Composable
private fun Big(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(Ink.raised).clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, Modifier.size(24.dp), Ink.text)
        Txt(label, 12, FontWeight.SemiBold, lines = 1, align = TextAlign.Center)
    }
}

/** Menu tambah: media, audio, teks, subtitle, dan bentuk. */
@Composable
internal fun AddPanel(model: AppViewModel, project: Project, preview: Preview, open: (Panel) -> Unit, onPick: (String?) -> Unit) {
    val video = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) {
        model.addClips(it)
        if (it.isNotEmpty()) open(Panel.NONE)
    }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            model.addPhoto(uri, preview.time)
            open(Panel.NONE)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Big(Ic.Film, "Video/foto", Modifier.weight(1f)) { video.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
        Big(Ic.Picture, "Stiker", Modifier.weight(1f)) { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        Big(Ic.Music, "Audio", Modifier.weight(1f)) { open(Panel.MUSIC) }
        Big(Ic.Text, "Tulisan", Modifier.weight(1f)) { onPick(null); open(Panel.TEXT) }
        Big(Ic.Caption, "Subtitle", Modifier.weight(1f)) { open(Panel.SUBTITLE) }
    }
    Txt("Bentuk", 13, FontWeight.Bold)
    SHAPES.chunked(6).forEach { row ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            row.forEach { (id, label) ->
                val path = remember(id) { shapePath(id).asComposePath() }
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Ink.raised).clickable {
                        if (project.duration > 0) model.addShape(id, preview.time)
                        open(Panel.NONE)
                    }.padding(10.dp).semantics { contentDescription = "Bentuk $label" },
                    Alignment.Center,
                ) {
                    Canvas(Modifier.size(26.dp)) {
                        translate(size.width / 2, size.height / 2) {
                            scale(size.width / 2, size.height / 2, androidx.compose.ui.geometry.Offset.Zero) { drawPath(path, Ink.text) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SubtitlePanel(model: AppViewModel, project: Project, slide: (Project) -> Unit, done: () -> Unit) {
    var fromMusic by remember { mutableStateOf(project.music != null) }
    var language by remember { mutableStateOf("id") }
    val subs = project.texts.filter { it.sub }
    fun all(change: (TextItem) -> TextItem) = project.copy(texts = project.texts.map { if (it.sub) change(it) else it })
    if (project.music != null) {
        Txt("Ambil ucapan dari", 13)
        Chips(listOf(true to "Audio yang diunggah", false to "Suara video"), fromMusic) { fromMusic = it }
    }
    Txt("Bahasa ucapan", 13)
    Chips(listOf("id" to "Indonesia", "en" to "Inggris", "auto" to "Otomatis"), language) { language = it }
    Btn(if (subs.isEmpty()) "Buat subtitle" else "Buat ulang subtitle", Modifier.fillMaxWidth(), icon = Ic.Caption) {
        model.makeSubtitles(fromMusic && project.music != null, language)
    }
    Txt("Butuh internet. Audionya dikirim ke server AI untuk ditulis, tidak disimpan oleh ClipFlow. Periksa lagi hasilnya, terutama untuk lagu.", 12, color = Ink.muted)
    var lyrics by remember { mutableStateOf("") }
    OutlinedTextField(lyrics, { lyrics = it.take(3000) }, Modifier.fillMaxWidth(), placeholder = { Txt("Punya liriknya? Tempel di sini, satu baris per kalimat", 13, color = Ink.muted) }, maxLines = 5)
    if (lyrics.isNotBlank()) Btn("Pasang lirik ini", Modifier.fillMaxWidth(), Style.SECONDARY) {
        model.useLyrics(lyrics)
        lyrics = ""
    }
    Txt("Waktunya mengikuti penanda (Tandai) bila cukup, kalau tidak dibagi rata.", 12, color = Ink.muted)
    val first = subs.firstOrNull() ?: return
    Txt("${subs.size} baris. Ketuk baris di garis waktu dua kali untuk memperbaiki tulisannya.", 13, FontWeight.Bold)
    Txt("Ukuran", 13)
    ThinSlider(first.size, 0.035f..0.11f, done) { v -> slide(all { it.copy(size = v) }) }
    Chips(listOf(0.15f to "Atas", 0.5f to "Tengah", 0.8f to "Bawah"), first.y) { v -> model.edit(all { it.copy(y = v, x = 0.5f) }) }
    Chips(LAYER_COLORS, first.color) { v -> model.edit(all { it.copy(color = v) }) }
    Chips(TEXT_MOTIONS, first.motion) { v -> model.edit(all { it.copy(motion = v) }) }
    Btn("Hapus semua subtitle", Modifier.fillMaxWidth(), Style.DANGER, Ic.Trash) { model.edit(project.copy(texts = project.texts.filterNot { it.sub })) }
}

/** Alat untuk lapisan yang sedang dipilih di garis waktu. */
@Composable
internal fun LayerTools(model: AppViewModel, project: Project, preview: Preview, item: TextItem, onSelect: (String?) -> Unit, edit: () -> Unit) {
    fun apply(next: Project) {
        preview.pause()
        model.edit(next)
    }
    val index = project.texts.indexOfFirst { it.id == item.id }
    val tools = mutableListOf<Action>()
    fun add(icon: ImageVector, label: String, enabled: Boolean = true, run: () -> Unit) = tools.add(Action(icon, label, enabled, run))
        add(Ic.X, "Tutup") { onSelect(null) }
        add(Ic.Edit, "Ubah") { edit() }
        add(Ic.Scissors, "Pisah") {
            val next = project.splitLayer(item.id, preview.time)
            if (next == null) model.toast("Geser garis putih ke tengah lapisan dulu.") else apply(next)
        }
        add(Ic.Layers, "Pisah semua") {
            val next = project.splitAll(preview.time)
            if (next == null) model.toast("Geser garis putih ke tengah lapisan dulu.") else apply(next)
        }
        add(Ic.Copy, "Gandakan") {
            val copy = item.copy(id = newId(), y = (item.y - 0.08f).coerceAtLeast(0.05f), sub = false)
            apply(project.copy(texts = project.texts + copy))
            onSelect(copy.id)
        }
        add(Ic.Up, "Naik", index < project.texts.lastIndex) { apply(project.raise(item.id, 1)) }
        add(Ic.Down, "Turun", index > 0) { apply(project.raise(item.id, -1)) }
        add(if (item.hidden) Ic.Eye else Ic.EyeOff, if (item.hidden) "Tampilkan" else "Sembunyikan") { apply(project.layer(item.id) { it.copy(hidden = !it.hidden) }) }
        add(Ic.Trash, "Hapus") {
            apply(project.copy(texts = project.texts.filterNot { it.id == item.id }))
            onSelect(null)
        }
    ToolGrid(tools, 5, "Alat lapisan")
}
