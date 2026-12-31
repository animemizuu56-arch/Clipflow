package com.affm.clipflow

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Pemilih video; autoCut diteruskan ke proyek baru. */
@Composable
private fun rememberNewVideo(model: AppViewModel, autoCut: Boolean): () -> Unit {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { model.create(it, autoCut) }
    return { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
}

@Composable
fun ClipFlowApp(model: AppViewModel) {
    ClipFlowTheme {
        Surface(Modifier.fillMaxSize(), color = Ink.bg, contentColor = Ink.text) {
            Box(Modifier.fillMaxSize()) {
                if (model.project != null) EditorScreen(model) else Home(model)
                if (model.busy.isNotEmpty()) {
                    Box(Modifier.fillMaxSize().background(Color(0xCC000000)).clickable(enabled = true) {}, Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            CircularProgressIndicator(color = Ink.accent)
                            Txt(model.busy, weight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Home(model: AppViewModel) {
    val backdrop = rememberGraphicsLayer()
    var updatePopupDismissed by rememberSaveable { mutableStateOf(false) }
    BackHandler(model.tab != Tab.HOME) { model.tab = Tab.HOME }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().backdropSource(backdrop).background(Ink.bg).glow()) {
            key(model.tab) {
                LazyColumn(
                    Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 16.dp), rememberLazyListState(),
                    contentPadding = PaddingValues(top = 16.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (model.tab) {
                        Tab.HOME -> home(model)
                        Tab.PROJECTS -> projects(model)
                        Tab.SETTINGS -> settings(model)
                    }
                }
            }
        }
        val tabs = listOf(Ic.Home to "Beranda", Ic.Library to "Proyek", Ic.Settings to "Setelan")
        Column(
            Modifier.align(Alignment.BottomCenter).systemBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
        ) {
            TabPill(
                tabs, model.tab.ordinal, backdrop, model.glass,
                Modifier.fillMaxWidth(),
            ) { model.tab = Tab.entries[it] }
        }
        // Kalau bisa terpasang tanpa dialog, tidak perlu ada yang ditanyakan.
        val updater = model.updater
        if (updater.available && updater.ready != null && !updater.silent && !updatePopupDismissed) {
            UpdatePopup(model, backdrop) { updatePopupDismissed = true }
        }
    }
}

/** Cahaya lembut di balik kaca, digambar langsung tanpa blur. */

/** Satu kali saja: minta izin supaya versi berikutnya terpasang sendiri. */
@Composable
private fun UpdatePopup(model: AppViewModel, backdrop: GraphicsLayer, onDismiss: () -> Unit) {
    val updater = model.updater
    val permit = rememberInstallPermission(model)
    BackHandler(onBack = onDismiss)
    Box(
        Modifier.fillMaxSize().background(Color(0xB3000000)).pointerInput(Unit) { detectTapGestures { onDismiss() } },
        Alignment.Center,
    ) {
        Column(
            Modifier.padding(horizontal = 24.dp).widthIn(max = 380.dp).fillMaxWidth()
                .frosted(backdrop, model.glass, 28.dp)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Txt("ClipFlow ${updater.versionName} sudah siap", 20, FontWeight.ExtraBold)
                    Txt(
                        if (updater.allowed) "Tekan Pasang. Aplikasi tertutup sebentar, lalu buka lagi."
                        else if (android.os.Build.VERSION.SDK_INT >= 31) "Aktifkan izin sekali saja. Setelah itu versi baru terpasang sendiri."
                        else "Aktifkan izin sekali saja supaya ClipFlow bisa memasang versi baru.",
                        13, color = Ink.muted,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Icon(Ic.Download, null, Modifier.size(28.dp), Ink.text)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
            Txt(updater.releaseNotes, 13, color = Ink.muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn("Nanti", Modifier.weight(1f), Style.SECONDARY) { onDismiss() }
                Btn(if (updater.allowed) "Pasang" else "Izinkan", Modifier.weight(1.25f)) {
                    onDismiss()
                    if (updater.allowed) updater.install() else permit()
                }
            }
        }
    }
}

private fun Modifier.glow() = drawBehind {
    fun light(color: Color, x: Float, y: Float) {
        val center = Offset(size.width * x, size.height * y)
        drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, size.width), size.width, center)
    }
    light(Color.White.copy(alpha = 0.07f), 0f, 0f)
    light(Ink.cyan.copy(alpha = 0.10f), 1f, 0.95f)
}

private fun LazyListScope.home(model: AppViewModel) {
    item {
        Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.clipflow_logo), null, Modifier.size(34.dp))
            Spacer(Modifier.width(10.dp))
            Txt("ClipFlow", 21, FontWeight.ExtraBold)
        }
    }
    if (model.updater.available && model.updater.ready != null && model.updater.silent) item {
        Card(padding = 14.dp, gap = 8.dp) {
            Txt("Versi baru siap", 15, FontWeight.Bold)
            Txt("Terpasang sendiri saat kamu keluar dari ClipFlow.", 13, color = Ink.muted)
            Btn(if (model.updater.installing) "Memasang..." else "Pasang sekarang", Modifier.fillMaxWidth(), Style.SECONDARY, enabled = !model.updater.installing) {
                model.updater.install()
            }
        }
    }
    item { Desk(model, model.projects.firstOrNull()) }
    item {
        val newVideo = rememberNewVideo(model, false)
        val autoCut = rememberNewVideo(model, true)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Action(Ic.Plus, "Video baru", "Edit dari galeri", Modifier.weight(1f), newVideo)
            Action(Ic.Wand, "Buang jeda", "Potong bagian hening", Modifier.weight(1f), autoCut)
        }
    }
    val older = model.projects.drop(1).take(4)
    if (older.isNotEmpty()) {
        item { Section("Proyek lain") }
        grid(model, older)
    }
}

/** Meja edit: proyek terakhir tampil besar dengan strip filmnya. */
@Composable
private fun Desk(model: AppViewModel, project: Project?) {
    val newVideo = rememberNewVideo(model, false)
    val clip = project?.clips?.firstOrNull()
    Card(padding = 12.dp, onClick = { if (project != null) model.open(project) else newVideo() }) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(12.dp)).background(Color.Black), Alignment.Center) {
            if (clip != null) Picture(clip, clip.start, Modifier.fillMaxSize())
            else Icon(Ic.Film, null, Modifier.size(44.dp), Ink.muted)
        }
        // Strip film: enam cuplikan dari awal sampai akhir proyek.
        Row(Modifier.fillMaxWidth().height(38.dp).clip(RoundedCornerShape(8.dp)), Arrangement.spacedBy(2.dp)) {
            repeat(6) { i ->
                val cell = Modifier.weight(1f).fillMaxHeight().background(Ink.raised)
                if (project == null || project.clips.isEmpty()) Box(cell)
                else {
                    val (index, local) = project.locate(project.duration * (i + 0.5) / 6)
                    val part = project.clips[index]
                    Picture(part, part.start + local * part.speed, cell)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(project?.name ?: "Belum ada video", 16, FontWeight.Bold, lines = 1)
                Txt(project?.let { "${clock(it.duration)}, ${it.clips.size} klip" } ?: "Mulai dari sini", 13, color = Ink.muted, lines = 1)
            }
            Spacer(Modifier.width(10.dp))
            Btn(if (project == null) "Pilih video" else "Lanjutkan", icon = if (project == null) Ic.Plus else Ic.Play) {
                if (project != null) model.open(project) else newVideo()
            }
        }
    }
}

@Composable
private fun Action(icon: ImageVector, title: String, note: String, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier, padding = 14.dp, gap = 6.dp, onClick = onClick) {
        Icon(icon, null, Modifier.size(24.dp), Ink.cyan)
        Txt(title, 15, FontWeight.Bold, lines = 1)
        Txt(note, 12, color = Ink.muted, lines = 1)
    }
}

@Composable
private fun Picture(clip: Clip, second: Double, modifier: Modifier) {
    val at = second.toInt()
    val picture by produceState(Thumbs.peek(clip.file, at), clip.file, at) { value = Thumbs.get(clip.file, at) }
    Box(modifier) { picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
}

private fun LazyListScope.projects(model: AppViewModel) {
    item { Title("Proyek") }
    if (model.projects.isEmpty()) item { Card { Txt("Belum ada proyek. Buat video baru dari Beranda.", color = Ink.muted) } }
    grid(model, model.projects)
}

private fun LazyListScope.grid(model: AppViewModel, list: List<Project>) {
    items(list.chunked(2), key = { it.first().id }) { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { ProjectTile(model, it, Modifier.weight(1f)) }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun ProjectTile(model: AppViewModel, project: Project, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    Column(modifier.clip(RoundedCornerShape(14.dp)).clickable { model.open(project) }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(RoundedCornerShape(14.dp)).background(Ink.card)) {
            project.clips.firstOrNull()?.let { Picture(it, it.start, Modifier.fillMaxSize()) }
            Txt(clock(project.duration), 12, FontWeight.Bold, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color(0xAA000000), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(project.name, 13, FontWeight.Bold, modifier = Modifier.weight(1f), lines = 1)
            Box {
                RoundBtn(Ic.More, "Menu proyek") { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Txt("Ganti nama") }, { menu = false; rename = true })
                    DropdownMenuItem({ Txt("Hapus", color = Ink.bad) }, { menu = false; delete = true })
                }
            }
        }
    }
    if (rename) {
        var name by rememberSaveable { mutableStateOf(project.name) }
        Dialog("Ganti nama", "Simpan", { rename = false }, { model.rename(project, name); rename = false }) {
            OutlinedTextField(name, { name = it.take(60) }, singleLine = true)
        }
    }
    if (delete) Dialog("Hapus proyek?", "Hapus", { delete = false }, { delete = false; model.delete(project) }) {
        Txt("Proyek dan salinan videonya dihapus. Video asli di galeri tetap ada.", 14)
    }
}

private fun LazyListScope.settings(model: AppViewModel) {
    item { Title("Setelan") }
    item {
        Card {
            Txt("Kualitas ekspor", weight = FontWeight.Bold)
            Chips(listOf(480 to "480p", 720 to "720p", 1080 to "1080p"), model.quality) { model.chooseQuality(it) }
        }
    }
    item {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Txt("Efek kaca", weight = FontWeight.Bold)
                    Txt("Matikan kalau ponsel terasa berat.", 13, color = Ink.muted)
                }
                Switch(model.glass, { model.chooseGlass(it) })
            }
        }
    }
    item {
        val size by produceState(0L, model.projects) { value = withContext(Dispatchers.IO) { model.store.size() } }
        Card {
            Txt("Penyimpanan", weight = FontWeight.Bold)
            Txt("${model.projects.size} proyek memakai ${size / 1048576} MB.", 13, color = Ink.muted)
        }
    }
    item {
        Card {
            Txt("Pembaruan", weight = FontWeight.Bold)
            Txt(model.updater.status.ifBlank { "Versi ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})" }, 13, color = Ink.muted)
            UpdateButton(model)
        }
    }
}
