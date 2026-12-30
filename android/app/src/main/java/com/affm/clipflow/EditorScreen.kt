@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.affm.clipflow

import android.content.Intent
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.media.MediaPlayer
import android.net.Uri
import android.view.TextureView
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class Panel(val title: String) { NONE(""), SPEED("Kecepatan"), VOLUME("Suara klip"), FILTER("Filter"), ZOOM("Zoom dan posisi"), TEXT("Teks"), MUSIC("Musik"), RATIO("Ukuran layar") }

/** Pemutar pratinjau: daftar klip terpotong di ExoPlayer, musik di pemutar kedua. */
private class Preview(context: android.content.Context) {
    val video = ExoPlayer.Builder(context).build()
    val music = ExoPlayer.Builder(context).build().apply { repeatMode = Player.REPEAT_MODE_ALL }
    var project: Project? = null
    var musicFile: String? = null
    var time by mutableDoubleStateOf(0.0)
    var playing by mutableStateOf(false)

    fun load(next: Project) {
        val previous = project
        project = next
        val shape = next.clips.map { Triple(it.file, it.start, it.end) }
        if (previous == null || previous.clips.map { Triple(it.file, it.start, it.end) } != shape) {
            video.setMediaItems(next.clips.map { c ->
                MediaItem.Builder().setUri(Uri.fromFile(File(c.file))).setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder().setStartPositionMs((c.start * 1000).toLong()).setEndPositionMs((c.end * 1000).toLong()).build(),
                ).build()
            })
            video.prepare()
            seek(time)
        }
        if (musicFile != next.music?.file) {
            musicFile = next.music?.file
            music.clearMediaItems()
            next.music?.let { music.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(it.file)))); music.prepare() }
        }
        music.volume = next.music?.volume ?: 0f
        applyClip()
    }

    fun applyClip() {
        val clip = project?.clips?.getOrNull(video.currentMediaItemIndex) ?: return
        if (video.playbackParameters.speed != clip.speed) video.setPlaybackSpeed(clip.speed)
        video.volume = clip.volume.coerceAtMost(1f)
    }

    fun seek(t: Double) {
        val p = project ?: return
        time = t.coerceIn(0.0, p.duration)
        if (p.clips.isEmpty()) return
        val (i, local) = p.locate(time)
        val clip = p.clips[i]
        video.seekTo(i, (local * clip.speed * 1000).toLong().coerceAtMost(((clip.end - clip.start) * 1000).toLong() - 1))
        applyClip()
    }

    fun play() {
        val p = project ?: return
        if (p.clips.isEmpty()) return
        if (time >= p.duration - 0.05) seek(0.0)
        playing = true
        video.play()
        if (p.music != null) {
            val length = music.duration
            music.seekTo(if (length > 0) (time * 1000).toLong() % length else 0)
            music.play()
        }
    }

    fun pause() {
        playing = false
        video.pause()
        music.pause()
    }

    /** Dipanggil tiap bingkai selama memutar. */
    fun tick() {
        val p = project ?: return
        applyClip()
        val i = video.currentMediaItemIndex
        val clip = p.clips.getOrNull(i) ?: return
        time = (p.startOf(i) + video.currentPosition / 1000.0 / clip.speed).coerceAtMost(p.duration)
        if (video.playbackState == Player.STATE_ENDED) {
            time = p.duration
            pause()
        }
    }

    fun release() {
        video.release()
        music.release()
    }
}

@Composable
fun EditorScreen(model: AppViewModel) {
    val project = model.project ?: return
    val context = LocalContext.current
    val preview = remember(project.id) { Preview(context) }
    var selected by remember(project.id) { mutableStateOf<String?>(null) }
    var panel by remember(project.id) { mutableStateOf(Panel.NONE) }
    var trimming by remember { mutableStateOf(false) }
    var exportAsk by remember { mutableStateOf(false) }

    DisposableEffect(preview) {
        val owner = context as ComponentActivity
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) preview.pause() }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            preview.release()
        }
    }
    LaunchedEffect(preview, project, trimming) { if (!trimming) preview.load(project) }
    LaunchedEffect(preview, preview.playing) { while (preview.playing) withFrameMillis { preview.tick() } }

    val time = preview.time.coerceAtMost(project.duration)
    val current = project.clips.getOrNull(project.locate(time).first)
    val target = project.clips.firstOrNull { it.id == selected } ?: current

    BackHandler {
        when {
            model.export != null -> model.closeExport()
            panel != Panel.NONE -> panel = Panel.NONE
            else -> model.close()
        }
    }

    Box(Modifier.fillMaxSize().background(Ink.bg)) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundBtn(Ic.Back, "Kembali") { model.close() }
                Txt(project.name, 15, FontWeight.Bold, modifier = Modifier.weight(1f).padding(horizontal = 10.dp), lines = 1)
                RoundBtn(Ic.Undo, "Urungkan", enabled = model.canUndo) { preview.pause(); model.undo() }
                Spacer(Modifier.width(6.dp))
                RoundBtn(Ic.Redo, "Ulangi", enabled = model.canRedo) { preview.pause(); model.redo() }
                Spacer(Modifier.width(8.dp))
                Btn("Ekspor", enabled = project.clips.isNotEmpty()) { preview.pause(); exportAsk = true }
            }
            Screen(project, preview, current, Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("${clock(time)} / ${clock(project.duration)}", 13, color = Ink.muted, modifier = Modifier.weight(1f))
                RoundBtn(if (preview.playing) Ic.Pause else Ic.Play, if (preview.playing) "Jeda" else "Putar") {
                    if (preview.playing) preview.pause() else preview.play()
                }
                Spacer(Modifier.weight(1f))
            }
            Timeline(
                model, project, preview, selected,
                onSelect = { selected = if (selected == it) null else it },
                onTrim = { trimming = it },
                onText = { panel = Panel.TEXT },
            )
            if (panel == Panel.NONE) Tools(model, project, preview, target, { selected = it }) { panel = it }
            else Column(
                Modifier.fillMaxWidth().heightIn(max = 300.dp).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Ink.card)
                    .verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(panel.title, 16, FontWeight.Bold, modifier = Modifier.weight(1f))
                    RoundBtn(Ic.Check, "Selesai") { panel = Panel.NONE }
                }
                PanelBody(model, project, preview, panel, target)
            }
        }
        if (exportAsk) Dialog("Ekspor video", "Mulai", { exportAsk = false }, { exportAsk = false; model.startExport(model.quality) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Chips(listOf(480 to "480p", 720 to "720p", 1080 to "1080p"), model.quality) { model.chooseQuality(it) }
                Txt("MP4, ${project.ratio}, durasi ${clock(project.duration)}.", 14, color = Ink.muted)
            }
        }
        model.export?.let { ExportOverlay(model, it) }
    }
}

@Composable
private fun Screen(project: Project, preview: Preview, clip: Clip?, modifier: Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), Alignment.Center) {
        val aspect = project.aspect
        val width = if (maxWidth / maxHeight > aspect) maxHeight * aspect else maxWidth
        val height = width / aspect
        Box(Modifier.size(width, height).clip(RoundedCornerShape(14.dp)).background(Color.Black).clipToBounds(), Alignment.Center) {
            val source = if (clip != null && clip.width > 0 && clip.height > 0) clip.width.toFloat() / clip.height else aspect
            // "crop" memenuhi bingkai, "pad" memuat utuh.
            val fill = (source > aspect) == (project.fit == "crop")
            val videoWidth = if (fill) height * source else width
            val videoHeight = if (fill) height else width / source
            val zoom = clip?.let { c ->
                val local = preview.time - project.startOf(project.clips.indexOf(c))
                frameAt(c.keyframes, c.start + local * c.speed)
            }
            Box(
                Modifier.size(width, height).graphicsLayer {
                    if (zoom != null && clip.keyframes.isNotEmpty()) {
                        scaleX = zoom.zoom
                        scaleY = zoom.zoom
                        translationX = -zoom.x * (zoom.zoom - 1) * size.width / 2
                        translationY = -zoom.y * (zoom.zoom - 1) * size.height / 2
                    }
                },
                Alignment.Center,
            ) {
                AndroidView(
                    factory = { TextureView(it).also { view -> preview.video.setVideoTextureView(view) } },
                    modifier = Modifier.requiredSize(videoWidth, videoHeight),
                    update = { view ->
                        val m = FILTERS.getValue(clip?.filter ?: "asli").matrix()
                        val paint = Paint().apply {
                            colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
                                m[0], m[1], m[2], 0f, 0f, m[3], m[4], m[5], 0f, 0f, m[6], m[7], m[8], 0f, 0f, 0f, 0f, 0f, 1f, 0f,
                            )))
                        }
                        view.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
                        view.setLayerPaint(paint)
                    },
                )
            }
            val visible = project.texts.filter { preview.time >= it.start && preview.time < it.end }
            if (visible.isNotEmpty()) {
                val w = with(density) { width.roundToPx() }
                val h = with(density) { height.roundToPx() }
                val bitmap = remember(visible, w, h) { drawTexts(visible, w, h).asImageBitmap() }
                Image(bitmap, visible.joinToString { it.text }, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun Timeline(
    model: AppViewModel, project: Project, preview: Preview, selected: String?,
    onSelect: (String) -> Unit, onTrim: (Boolean) -> Unit, onText: () -> Unit,
) {
    val density = LocalDensity.current
    val second = 56.dp
    val secondPx = with(density) { second.toPx() }
    val latest by rememberUpdatedState(project)
    val add = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { model.addClips(it) }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(96.dp).clipToBounds()
            .draggable(rememberDraggableState { delta -> preview.seek(preview.time - delta / secondPx) }, Orientation.Horizontal, onDragStarted = { preview.pause() })
            .semantics { contentDescription = "Garis waktu" },
    ) {
        val screen = maxWidth
        val center = screen / 2
        val half = (constraints.maxWidth / 2) / secondPx
        var start = 0.0
        project.clips.forEach { clip ->
            val from = start
            start += clip.duration
            val visible = from < preview.time + half + 1 && start > preview.time - half - 1
            if (visible) key(clip.id) {
                val x = center + second * (from - preview.time).toFloat()
                val width = second * clip.duration.toFloat()
                val on = clip.id == selected
                Box(
                    Modifier.offset { IntOffset(x.roundToPx(), 8.dp.roundToPx()) }.requiredSizeAt(width, 56.dp)
                        .padding(horizontal = 1.dp).clip(RoundedCornerShape(10.dp)).background(Ink.raised)
                        .border(if (on) 2.dp else 0.dp, if (on) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable { onSelect(clip.id) }.semantics { contentDescription = "Klip" },
                ) {
                    val tile = 56.dp
                    val count = (width / tile).toInt() + 1
                    repeat(count) { i ->
                        val offset = tile * i
                        val absolute = x + offset
                        if (absolute < screen && absolute + tile > 0.dp) {
                            val at = (clip.start + (offset / second) * clip.speed).toInt().coerceIn(0, clip.length.toInt())
                            Thumb(clip.file, at, Modifier.offset(x = offset).size(tile))
                        }
                    }
                    if (clip.speed != 1f) Txt("${clip.speed}x", 11, FontWeight.Bold, modifier = Modifier.padding(6.dp).background(Color(0x99000000)).padding(horizontal = 4.dp))
                }
                if (on) listOf(true, false).forEach { isStart ->
                    val edge = if (isStart) x - 14.dp else x + width - 4.dp
                    Box(
                        Modifier.offset { IntOffset(edge.roundToPx(), 8.dp.roundToPx()) }.size(18.dp, 56.dp).clip(RoundedCornerShape(7.dp)).background(Color.White)
                            .draggable(
                                rememberDraggableState { delta ->
                                    val now = latest
                                    val c = now.clips.firstOrNull { it.id == clip.id } ?: return@rememberDraggableState
                                    val change = delta / secondPx * c.speed
                                    model.change(
                                        now.update(c.id) {
                                            if (isStart) it.copy(start = (it.start + change).coerceIn(0.0, it.end - Project.MIN_CLIP))
                                            else it.copy(end = (it.end + change).coerceIn(it.start + Project.MIN_CLIP, it.length))
                                        },
                                    )
                                },
                                Orientation.Horizontal,
                                onDragStarted = { preview.pause(); model.checkpoint(); onTrim(true) },
                                onDragStopped = { model.commit(); onTrim(false) },
                            )
                            .semantics { contentDescription = if (isStart) "Pangkas awal" else "Pangkas akhir" },
                        Alignment.Center,
                    ) { Box(Modifier.size(3.dp, 18.dp).background(Ink.bg)) }
                }
            }
        }
        val endX = center + second * (project.duration - preview.time).toFloat() + 16.dp
        RoundBtn(Ic.Plus, "Tambah klip", Modifier.offset { IntOffset(endX.roundToPx(), 13.dp.roundToPx()) }) {
            preview.pause()
            add.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        }
        project.texts.forEach { item ->
            val x = center + second * (item.start - preview.time).toFloat()
            Box(
                Modifier.offset { IntOffset(x.roundToPx(), 70.dp.roundToPx()) }.requiredSizeAt(second * (item.end - item.start).toFloat(), 20.dp)
                    .clip(RoundedCornerShape(6.dp)).background(Ink.accent.copy(alpha = 0.4f)).clickable(onClick = onText),
            ) { Txt(item.text, 11, modifier = Modifier.padding(horizontal = 6.dp), lines = 1) }
        }
        Box(Modifier.offset { IntOffset(center.roundToPx() - 1.dp.roundToPx(), 0) }.width(2.dp).fillMaxHeight().background(Ink.cyan))
    }
}

/** Ukuran tepat walau lebih lebar dari layar, dengan posisi tetap di kiri. */
private fun Modifier.requiredSizeAt(width: Dp, height: Dp) = layout { measurable, _ ->
    val w = width.roundToPx().coerceAtLeast(1)
    val h = height.roundToPx()
    val placeable = measurable.measure(Constraints.fixed(w, h))
    // Laporkan lebar 0 supaya induk tidak menggeser ke tengah.
    layout(0, h) { placeable.place(0, 0) }
}

@Composable
private fun Thumb(file: String, second: Int, modifier: Modifier) {
    val picture by produceState(Thumbs.peek(file, second), file, second) { value = Thumbs.get(file, second) }
    Box(modifier) { picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
}

@Composable
private fun Tool(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        Modifier.width(72.dp).clip(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), if (enabled) Ink.text else Ink.muted)
        Txt(label, 11, FontWeight.SemiBold, Ink.muted, lines = 1, align = TextAlign.Center)
    }
}

@Composable
private fun Tools(model: AppViewModel, project: Project, preview: Preview, target: Clip?, onSelect: (String?) -> Unit, open: (Panel) -> Unit) {
    fun apply(next: Project) {
        preview.pause()
        model.edit(next)
    }
    Row(Modifier.fillMaxWidth().background(Ink.card).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 6.dp).semantics { contentDescription = "Alat" }) {
        val has = target != null
        Tool(Ic.Scissors, "Pisah", has) {
            val next = project.split(preview.time)
            if (next == null) model.toast("Geser garis putih ke tengah klip dulu.") else apply(next)
        }
        Tool(Ic.Wand, "Auto potong", has) { preview.pause(); target?.let { model.autoCut(it.id) } }
        Tool(Ic.Trash, "Hapus", has && project.clips.size > 1) {
            target?.let { apply(project.copy(clips = project.clips.filterNot { c -> c.id == it.id })); onSelect(null) }
        }
        Tool(Ic.Text, "Teks") { preview.pause(); open(Panel.TEXT) }
        Tool(Ic.Music, "Musik") { preview.pause(); open(Panel.MUSIC) }
        Tool(Ic.Speed, "Kecepatan", has) { open(Panel.SPEED) }
        Tool(Ic.Filter, "Filter", has) { open(Panel.FILTER) }
        Tool(Ic.Volume, "Suara", has) { open(Panel.VOLUME) }
        Tool(Ic.Zoom, "Zoom", has) { preview.pause(); open(Panel.ZOOM) }
        Tool(Ic.Ratio, "Ukuran") { open(Panel.RATIO) }
        Tool(Ic.Copy, "Gandakan", has) {
            target?.let {
                val i = project.clips.indexOfFirst { c -> c.id == it.id }
                apply(project.copy(clips = project.clips.toMutableList().also { list -> list.add(i + 1, it.copy(id = newId())) }))
            }
        }
        Tool(Ic.ArrowLeft, "Ke depan", has && project.clips.firstOrNull()?.id != target?.id) { target?.let { apply(project.move(it.id, -1)); onSelect(it.id) } }
        Tool(Ic.ArrowRight, "Ke belakang", has && project.clips.lastOrNull()?.id != target?.id) { target?.let { apply(project.move(it.id, 1)); onSelect(it.id) } }
    }
}

@Composable
private fun PanelBody(model: AppViewModel, project: Project, preview: Preview, panel: Panel, clip: Clip?) {
    // Slider: satu titik urungkan per geseran.
    var sliding by remember { mutableStateOf(false) }
    fun slide(next: Project) {
        if (!sliding) {
            model.checkpoint()
            sliding = true
        }
        model.change(next)
    }
    fun done() {
        sliding = false
        model.commit()
    }

    when (panel) {
        Panel.SPEED -> clip?.let { c ->
            Chips(listOf(0.5f to "0,5x", 1f to "1x", 1.5f to "1,5x", 2f to "2x", 3f to "3x"), c.speed) { v -> model.edit(project.update(c.id) { it.copy(speed = v) }) }
        }
        Panel.VOLUME -> clip?.let { c ->
            Txt("${(c.volume * 100).roundToInt()}%", 14, color = Ink.muted)
            ThinSlider(c.volume, 0f..2f, ::done) { v -> slide(project.update(c.id) { it.copy(volume = v) }) }
            Btn("Terapkan ke semua klip", Modifier.fillMaxWidth(), Style.SECONDARY) { model.edit(project.copy(clips = project.clips.map { it.copy(volume = c.volume) })) }
        }
        Panel.FILTER -> clip?.let { c ->
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                FILTERS.forEach { (id, filter) ->
                    Btn(filter.label, style = if (c.filter == id) Style.PRIMARY else Style.SECONDARY) { model.edit(project.update(c.id) { it.copy(filter = id) }) }
                }
            }
            Btn("Terapkan ke semua klip", Modifier.fillMaxWidth(), Style.SECONDARY) { model.edit(project.copy(clips = project.clips.map { it.copy(filter = c.filter) })) }
        }
        Panel.ZOOM -> clip?.let { ZoomPanel(project, preview, it, ::slide, ::done) { next -> model.edit(next) } }
        Panel.RATIO -> {
            Chips(listOf("9:16" to "9:16", "4:5" to "4:5", "1:1" to "1:1", "16:9" to "16:9"), project.ratio) { model.edit(project.copy(ratio = it)) }
            Chips(listOf("crop" to "Penuhi layar", "pad" to "Muat utuh"), project.fit) { model.edit(project.copy(fit = it)) }
        }
        Panel.TEXT -> TextPanel(model, project, preview, ::slide, ::done)
        Panel.MUSIC -> MusicPanel(model, project, ::slide, ::done)
        Panel.NONE -> Unit
    }
}

@Composable
private fun ZoomPanel(project: Project, preview: Preview, clip: Clip, slide: (Project) -> Unit, done: () -> Unit, edit: (Project) -> Unit) {
    val local = preview.time - project.startOf(project.clips.indexOfFirst { it.id == clip.id })
    val at = (clip.start + local * clip.speed).coerceIn(clip.start, clip.end)
    val now = frameAt(clip.keyframes, at)
    val here = clip.keyframes.indexOfFirst { abs(it.time - at) < 0.15 }
    fun put(value: Keyframe): Project {
        val keys = clip.keyframes.toMutableList()
        if (here >= 0) keys[here] = value.copy(time = keys[here].time) else keys.add(value.copy(time = at))
        return project.update(clip.id) { it.copy(keyframes = keys.sortedBy { k -> k.time }) }
    }
    Txt("Zoom ${(now.zoom * 100).roundToInt()}%", 13)
    ThinSlider(now.zoom, 1f..3f, done) { slide(put(now.copy(zoom = it))) }
    Txt("Geser samping", 13)
    ThinSlider(now.x, -1f..1f, done) { slide(put(now.copy(x = it))) }
    Txt("Geser atas bawah", 13)
    ThinSlider(now.y, -1f..1f, done) { slide(put(now.copy(y = it))) }
    Txt("${clip.keyframes.size} titik. Untuk zoom bergerak, geser garis waktu ke detik lain lalu atur lagi.", 12, color = Ink.muted)
    if (clip.keyframes.isNotEmpty()) Btn("Hapus semua zoom", Modifier.fillMaxWidth(), Style.SECONDARY) { edit(project.update(clip.id) { it.copy(keyframes = emptyList()) }) }
}

@Composable
private fun TextPanel(model: AppViewModel, project: Project, preview: Preview, slide: (Project) -> Unit, done: () -> Unit) {
    var draft by remember { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val active = project.texts.firstOrNull { preview.time >= it.start && preview.time < it.end }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(draft, { draft = it.take(120) }, Modifier.weight(1f), placeholder = { Txt("Tulis teks", 14, color = Ink.muted) })
        Btn("Tambah", enabled = draft.isNotBlank() && project.duration > 0) {
            val from = preview.time.coerceAtMost((project.duration - 0.5).coerceAtLeast(0.0))
            model.edit(project.copy(texts = project.texts + TextItem(text = draft.trim(), start = from, end = (from + 3).coerceAtMost(project.duration))))
            draft = ""
            keyboard?.hide()
        }
    }
    active?.let { item ->
        fun set(value: TextItem) = project.copy(texts = project.texts.map { if (it.id == value.id) value else it })
        Txt("\"${item.text}\"", 14, FontWeight.Bold, lines = 1)
        Txt("Posisi", 13)
        ThinSlider(item.y, 0.08f..0.92f, done) { slide(set(item.copy(y = it))) }
        Txt("Ukuran", 13)
        ThinSlider(item.size, 0.035f..0.14f, done) { slide(set(item.copy(size = it))) }
        Txt("Tampil selama ${"%.1f".format(item.end - item.start)} detik", 13)
        ThinSlider((item.end - item.start).toFloat(), 0.5f..(project.duration - item.start).toFloat().coerceAtLeast(0.6f), done) { slide(set(item.copy(end = item.start + it))) }
        Chips(listOf(0xFFFFFFFF to "Putih", 0xFFFFE14D to "Kuning", 0xFF9B7BFF to "Ungu", 0xFF111111 to "Hitam"), item.color) { model.edit(set(item.copy(color = it))) }
        Btn("Hapus teks", Modifier.fillMaxWidth(), Style.DANGER, Ic.Trash) { model.edit(project.copy(texts = project.texts.filterNot { it.id == item.id })) }
    }
}

/** Musik didengar dulu, baru dipakai. */
@Composable
private fun MusicPanel(model: AppViewModel, project: Project, slide: (Project) -> Unit, done: () -> Unit) {
    var candidate by remember { mutableStateOf<Music?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) model.addMusic(uri) { candidate = it } }
    val shown = candidate ?: project.music
    if (shown == null) {
        Txt("Pakai file musik milikmu atau yang berlisensi.", 13, color = Ink.muted)
        Btn("Pilih musik", Modifier.fillMaxWidth(), icon = Ic.Music) { pick.launch(arrayOf("audio/*")) }
        return
    }
    Txt(shown.name, 14, FontWeight.Bold, lines = 1)
    Audition(shown)
    if (candidate != null) {
        Btn("Pakai musik ini", Modifier.fillMaxWidth(), icon = Ic.Check) {
            model.edit(project.copy(music = candidate))
            candidate = null
        }
        Btn("Batal", Modifier.fillMaxWidth(), Style.SECONDARY) { candidate = null }
    } else {
        Txt("Volume ${(shown.volume * 100).roundToInt()}%", 13)
        ThinSlider(shown.volume, 0.05f..1f, done) { slide(project.copy(music = shown.copy(volume = it))) }
        Btn("Ganti musik", Modifier.fillMaxWidth(), Style.SECONDARY) { pick.launch(arrayOf("audio/*")) }
        Btn("Hapus musik", Modifier.fillMaxWidth(), Style.DANGER, Ic.Trash) { model.edit(project.copy(music = null)) }
    }
}

@Composable
private fun Audition(music: Music) {
    var playing by remember(music.file) { mutableStateOf(false) }
    val player = remember(music.file) {
        runCatching { MediaPlayer().apply { setDataSource(music.file); prepare() } }.getOrNull()
    }
    DisposableEffect(player) { onDispose { player?.release() } }
    if (player == null) {
        Txt("Musik ini tidak bisa diputar.", 13, color = Ink.bad)
        return
    }
    LaunchedEffect(player, music.volume) { player.setVolume(music.volume, music.volume) }
    LaunchedEffect(player) { player.setOnCompletionListener { playing = false } }
    Btn(if (playing) "Berhenti" else "Dengar", Modifier.fillMaxWidth(), Style.SECONDARY, if (playing) Ic.Pause else Ic.Play) {
        if (playing) player.pause() else player.start()
        playing = !playing
    }
}

@Composable
private fun ExportOverlay(model: AppViewModel, state: Export) {
    val context = LocalContext.current
    val view = LocalView.current
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        if (uri != null && state is Export.Done) {
            val ok = runCatching { context.contentResolver.openOutputStream(uri)!!.use { out -> state.file.inputStream().use { it.copyTo(out) } } }.isSuccess
            model.toast(if (ok) "Video tersimpan." else "Gagal menyimpan video.")
        }
    }
    DisposableEffect(state is Export.Running) {
        view.keepScreenOn = state is Export.Running
        onDispose { view.keepScreenOn = false }
    }
    Box(Modifier.fillMaxSize().background(Color(0xE6000000)).clickable(enabled = true) {}.padding(24.dp), Alignment.Center) {
        Card {
            when (state) {
                is Export.Running -> {
                    Txt("Mengekspor ${(state.progress * 100).roundToInt()}%", 20, FontWeight.Bold)
                    LinearProgressIndicator({ state.progress }, Modifier.fillMaxWidth().height(8.dp), Ink.accent, Ink.raised)
                    Txt("Biarkan aplikasi tetap terbuka.", 13, color = Ink.muted)
                    Btn("Batalkan", Modifier.fillMaxWidth(), Style.SECONDARY) { model.closeExport() }
                }
                is Export.Done -> {
                    Txt("Video selesai", 20, FontWeight.Bold)
                    Txt(if (state.inGallery) "Tersimpan di galeri, folder Movies/ClipFlow." else "Simpan atau bagikan videonya.", 14, color = Ink.muted)
                    Btn("Bagikan", Modifier.fillMaxWidth(), icon = Ic.Share) {
                        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", state.file)
                        val send = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        context.startActivity(Intent.createChooser(send, "Bagikan video"))
                    }
                    if (!state.inGallery) Btn("Simpan ke...", Modifier.fillMaxWidth(), Style.SECONDARY, Ic.Download) { save.launch(state.file.name) }
                    Btn("Selesai", Modifier.fillMaxWidth(), Style.SECONDARY) { model.closeExport() }
                }
                is Export.Failed -> {
                    Txt("Ekspor gagal", 20, FontWeight.Bold)
                    Txt(state.message, 14, color = Ink.muted)
                    Btn("Tutup", Modifier.fillMaxWidth(), Style.SECONDARY) { model.closeExport() }
                }
            }
        }
    }
}
