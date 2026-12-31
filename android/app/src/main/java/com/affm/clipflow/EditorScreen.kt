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
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.hypot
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
import androidx.compose.runtime.derivedStateOf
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
import kotlin.math.floor
import kotlin.math.roundToInt

private enum class Panel(val title: String) {
    NONE(""), SPEED("Kecepatan"), VOLUME("Suara klip"), FILTER("Filter"), EFFECTS("Effect Studio"), ZOOM("Keyframe"), TEXT("Teks dan stiker"), MUSIC("Musik"),
    RATIO("Ukuran layar"), JJ("Jedag-jedug"), ADJUST("Atur warna"), TURN("Putar"), TRANSITION("Transisi"),
}

/** Pemutar pratinjau: daftar klip terpotong di ExoPlayer, musik di pemutar kedua. */
private class Preview(context: android.content.Context) {
    val video = ExoPlayer.Builder(context).build()
    val music = ExoPlayer.Builder(context).build().apply { repeatMode = Player.REPEAT_MODE_ALL }
    var project: Project? = null
    var musicFile: String? = null
    var time by mutableDoubleStateOf(0.0)
    var playing by mutableStateOf(false)
    private var appliedEffectKey: Pair<String, Int>? = null

    private fun applyEffects(clip: Clip?) {
        val key = clip?.let { it.id to it.effects.hashCode() }
        if (key == appliedEffectKey) return
        appliedEffectKey = key
        if (clip == null) {
            video.setVideoEffects(emptyList())
            return
        }
        var origin = Long.MIN_VALUE
        video.setVideoEffects(EffectRenderer.build(clip) { presentationTimeUs ->
            if (origin == Long.MIN_VALUE) origin = presentationTimeUs
            (presentationTimeUs - origin) / 1_000_000.0 / clip.speed
        })
    }

    /** Posisi terbaru yang belum dikirim karena dekoder masih mencari posisi sebelumnya. */
    private var stale = false

    init {
        video.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && stale) jump()
            }
        })
    }

    fun load(next: Project) {
        val previous = project
        project = next
        val shape = next.clips.map { Triple(it.file, it.start, it.end) }
        if (previous == null || previous.clips.map { Triple(it.file, it.start, it.end) } != shape) {
            applyEffects(next.clips.firstOrNull())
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
        applyEffects(clip)
        if (video.playbackParameters.speed != clip.speed) video.setPlaybackSpeed(clip.speed)
        video.volume = clip.volume.coerceAtMost(1f)
    }

    fun seek(t: Double) {
        val p = project ?: return
        time = t.coerceIn(0.0, p.duration)
        if (!playing && video.playbackState == Player.STATE_BUFFERING) stale = true else jump()
    }

    private fun jump() {
        stale = false
        val p = project ?: return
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
        if (stale) jump()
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
        p.music?.let { m ->
            val fade = if (p.musicFade) minOf(1.0, time / 1.0, (p.duration - time) / 1.5).coerceAtLeast(0.0) else 1.0
            music.volume = m.volume * fade.toFloat()
        }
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
    var asking by remember(project.id) { mutableStateOf(false) }
    // Teks/stiker yang dipilih, dan yang sedang menunggu titik lacak.
    var picked by remember(project.id) { mutableStateOf<String?>(null) }
    var aiming by remember(project.id) { mutableStateOf<String?>(null) }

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

    // Hanya berubah saat garis putih pindah klip.
    val index by remember(preview, project) { derivedStateOf { project.locate(preview.time.coerceAtMost(project.duration)).first } }
    val current = project.clips.getOrNull(index)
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
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Txt(project.name, 15, FontWeight.Bold, lines = 1)
                    Txt("${project.ratio}, ${project.clips.size} klip", 11, color = Ink.muted, lines = 1)
                }
                RoundBtn(Ic.Undo, "Urungkan", enabled = model.canUndo) { preview.pause(); model.undo() }
                Spacer(Modifier.width(6.dp))
                RoundBtn(Ic.Redo, "Ulangi", enabled = model.canRedo) { preview.pause(); model.redo() }
                Spacer(Modifier.width(8.dp))
                Btn("Ekspor", enabled = project.clips.isNotEmpty()) { preview.pause(); exportAsk = true }
            }
            Screen(
                model, project, preview, current, aiming, Modifier.weight(1f).offset(y = if (panel == Panel.EFFECTS) (-10).dp else 0.dp),
                onPick = { picked = it; panel = Panel.TEXT },
                onAim = { x, y ->
                    aiming?.let { model.track(it, x, y, preview.time) }
                    aiming = null
                },
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TimeLabel(preview, project.duration, Modifier.weight(1f))
                Box(
                    Modifier.size(48.dp).clip(CircleShape).background(Ink.accent).clickable { if (preview.playing) preview.pause() else preview.play() }
                        .semantics { contentDescription = if (preview.playing) "Jeda" else "Putar" },
                    Alignment.Center,
                ) { Icon(if (preview.playing) Ic.Pause else Ic.Play, null, Modifier.size(20.dp), Ink.bg) }
                Box(Modifier.weight(1f), Alignment.CenterEnd) {
                    Row(
                        Modifier.clip(CircleShape).background(Ink.raised).border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.12f))), CircleShape)
                            .clickable { preview.pause(); asking = true }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Ic.Spark, null, Modifier.size(16.dp), Ink.text)
                        Txt("Tanya ClipFlow", 12, FontWeight.Bold, lines = 1)
                    }
                }
            }
            Timeline(
                model, project, preview, selected,
                onSelect = { selected = if (selected == it) null else it },
                onTrim = { trimming = it },
                onText = { picked = it; panel = Panel.TEXT },
            )
            if (panel == Panel.NONE) Tools(model, project, preview, target, { selected = it }) { panel = it }
            else Column(
                Modifier.fillMaxWidth().heightIn(max = if (panel == Panel.EFFECTS) 380.dp else 300.dp).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Ink.card)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)))
                // Judul dan tombol selesai tetap di atas walau isi panel digulir.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(panel.title, 16, FontWeight.Bold, modifier = Modifier.weight(1f))
                    RoundBtn(Ic.Check, "Selesai") { panel = Panel.NONE }
                }
                key(panel) {
                    Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                        PanelBody(model, project, preview, panel, target, picked, { picked = it }) { id -> preview.pause(); aiming = id }
                    }
                }
            }
        }
        if (asking) TanyaSheet(model, Modifier.align(Alignment.BottomCenter).systemBarsPadding().imePadding().fillMaxHeight(0.66f)) { asking = false }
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
private fun TimeLabel(preview: Preview, duration: Double, modifier: Modifier) {
    val label by remember(preview, duration) { derivedStateOf { "${clock(preview.time.coerceAtMost(duration))} / ${clock(duration)}" } }
    Txt(label, 13, color = Ink.muted, modifier = modifier)
}

@Composable
private fun Screen(
    model: AppViewModel, project: Project, preview: Preview, clip: Clip?, aiming: String?, modifier: Modifier,
    onPick: (String) -> Unit, onAim: (Float, Float) -> Unit,
) {
    val latest by rememberUpdatedState(project)
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), Alignment.Center) {
        val aspect = project.aspect
        val width = if (maxWidth / maxHeight > aspect) maxHeight * aspect else maxWidth
        val height = width / aspect
        Box(
            Modifier.size(width, height).clip(RoundedCornerShape(14.dp)).background(Color.Black).clipToBounds()
                .semantics { contentDescription = "Layar" }
                .pointerInput(aiming) {
                    if (aiming != null) {
                        detectTapGestures { onAim(it.x / size.width, it.y / size.height) }
                    } else {
                        // Geser, cubit, dan putar teks langsung di layar.
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val t = preview.time
                            val item = latest.texts.filter { t >= it.start && t < it.end }.map { it to placeOf(it, t) }
                                .minByOrNull { (_, p) -> hypot(down.position.x - p.first * size.width, down.position.y - p.second * size.height) }
                                ?.takeIf { (_, p) -> hypot(down.position.x - p.first * size.width, down.position.y - p.second * size.height) < size.width * 0.22f }
                                ?.first ?: return@awaitEachGesture
                            preview.pause()
                            var moved = false
                            do {
                                val event = awaitPointerEvent()
                                val pan = event.calculatePan()
                                val zoom = event.calculateZoom()
                                val turn = event.calculateRotation()
                                if (moved || pan.getDistance() > 2f || zoom != 1f) {
                                    if (!moved) {
                                        model.checkpoint()
                                        moved = true
                                    }
                                    // Selalu dari keadaan terbaru, bukan dari gambar layar terakhir yang bisa tertinggal.
                                    val now = model.project ?: break
                                    model.change(
                                        now.copy(texts = now.texts.map {
                                            if (it.id != item.id) it else it.copy(
                                                x = it.x + pan.x / size.width, y = it.y + pan.y / size.height,
                                                size = (it.size * zoom).coerceIn(0.03f, 0.25f), angle = it.angle + turn,
                                            )
                                        }),
                                    )
                                    event.changes.forEach { it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                            if (moved) model.commit() else onPick(item.id)
                        }
                    }
                },
            Alignment.Center,
        ) {
            val index = clip?.let { c -> project.clips.indexOfFirst { it.id == c.id } } ?: -1
            // Dibaca di dalam lapisan dan kanvas, sehingga tiap bingkai hanya menggambar ulang.
            fun look(): Look {
                if (clip == null || index < 0) return Look()
                val time = preview.time
                return lookAt(project, index, time, clip.start + (time - project.startOf(index)) * clip.speed)
            }
            if (clip != null) {
                val mapping = Mapping(project, clip)
                val turned = clip.turn % 180 != 0
                val videoWidth = width * mapping.width
                val videoHeight = height * mapping.height
                Box(
                    Modifier.size(width, height).graphicsLayer {
                        val look = look()
                        scaleX = look.zoom
                        scaleY = look.zoom
                        rotationZ = look.rotation
                        translationX = -look.x * (look.zoom - 1) * size.width / 2
                        translationY = -look.y * (look.zoom - 1) * size.height / 2
                    },
                    Alignment.Center,
                ) {
                    // Ukuran sebelum diputar, lalu cermin dan putar seperti saat ekspor.
                    Box(
                        Modifier.requiredSize(if (turned) videoHeight else videoWidth, if (turned) videoWidth else videoHeight)
                            .graphicsLayer { rotationZ = clip.turn.toFloat() },
                    ) {
                        AndroidView(
                            factory = { TextureView(it).also { view -> preview.video.setVideoTextureView(view) } },
                            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = if (clip.mirror) -1f else 1f },
                            update = { view ->
                                // Kilat dan gelap digambar sebagai lapisan, jadi filter hanya berubah bila klip berubah.
                                val (m, o) = colorOf(clip, Look())
                                val key = m.contentHashCode() * 31 + o.hashCode()
                                if (view.tag != key) {
                                    view.tag = key
                                    val shift = o * 255
                                    val paint = Paint().apply {
                                        colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
                                            m[0], m[1], m[2], 0f, shift, m[3], m[4], m[5], 0f, shift, m[6], m[7], m[8], 0f, shift, 0f, 0f, 0f, 1f, 0f,
                                        )))
                                    }
                                    view.setLayerType(View.LAYER_TYPE_HARDWARE, paint)
                                    view.setLayerPaint(paint)
                                }
                            },
                        )
                    }
                }
            }
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = project.texts.joinToString { it.text } }) {
                val look = look()
                if (look.dim > 0f) drawRect(Color.Black, alpha = look.dim)
                if (look.flash > 0f) drawRect(Color.White, alpha = look.flash)
                drawIntoCanvas { paintTexts(it.nativeCanvas, project, size.width.toInt(), size.height.toInt(), preview.time) }
            }
            if (aiming != null) Txt(
                "Ketuk benda yang mau diikuti", 13, FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopCenter).padding(10.dp).background(Color(0xCC000000), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun Timeline(
    model: AppViewModel, project: Project, preview: Preview, selected: String?,
    onSelect: (String) -> Unit, onTrim: (Boolean) -> Unit, onText: (String) -> Unit,
) {
    val density = LocalDensity.current
    var scale by remember { mutableStateOf(56f) }
    val second = scale.dp
    val secondPx = with(density) { second.toPx() }
    val add = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { model.addClips(it) }
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(112.dp).clipToBounds()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    preview.pause()
                    if (zoom != 1f) scale = (scale * zoom).coerceIn(14f, 200f)
                    else preview.seek(preview.time - pan.x / (scale * density.density))
                }
            }
            .semantics { contentDescription = "Garis waktu" },
    ) {
        val center = maxWidth / 2
        val half = (constraints.maxWidth / 2) / secondPx
        // Jendela waktu yang digambar; hanya bergeser tiap setengah layar, bukan tiap bingkai.
        val step = half.coerceAtLeast(0.5f).toDouble()
        val page by remember(preview, step) { derivedStateOf { floor(preview.time / step).toInt() } }
        val shownFrom = page * step - half - 1
        val shownTo = (page + 1) * step + half + 1
        fun xOf(t: Double): Dp = center + second * (t - preview.time).toFloat()
        var start = 0.0
        project.clips.forEach { clip ->
            val from = start
            start += clip.duration
            val visible = from < shownTo && start > shownFrom
            if (visible) key(clip.id) {
                val width = second * clip.duration.toFloat()
                val on = clip.id == selected
                Box(
                    Modifier.offset { IntOffset(xOf(from).roundToPx(), 24.dp.roundToPx()) }.requiredSizeAt(width, 56.dp)
                        .padding(horizontal = 1.dp).clip(RoundedCornerShape(10.dp)).background(Ink.raised)
                        .border(if (on) 2.dp else 0.dp, if (on) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable { onSelect(clip.id) }.semantics { contentDescription = "Klip" },
                ) {
                    val tile = 56.dp
                    val count = (width / tile).toInt() + 1
                    repeat(count) { i ->
                        val offset = tile * i
                        val tileFrom = from + offset / second
                        if (tileFrom < shownTo && tileFrom + tile / second > shownFrom) {
                            val at = (clip.start + (offset / second) * clip.speed).toInt().coerceIn(0, clip.length.toInt())
                            Thumb(clip.file, at, Modifier.offset(x = offset).size(tile))
                        }
                    }
                    // Titik keyframe: ketuk untuk melompat ke sana.
                    clip.keyframes.forEach { k ->
                        val at = from + (k.time - clip.start) / clip.speed
                        Box(
                            Modifier.align(Alignment.CenterStart).offset(x = second * ((k.time - clip.start) / clip.speed).toFloat() - 9.dp)
                                .size(18.dp).clickable { preview.pause(); preview.seek(at) }.semantics { contentDescription = "Titik keyframe" },
                            Alignment.Center,
                        ) { Box(Modifier.size(9.dp).rotate(45f).background(Ink.cyan).border(1.dp, Color.White)) }
                    }
                    if (clip.transition != "tidak") Box(Modifier.width(8.dp).fillMaxHeight().background(Ink.accent))
                    if (clip.speed != 1f) Txt("${clip.speed}x", 11, FontWeight.Bold, modifier = Modifier.padding(6.dp).background(Color(0x99000000)).padding(horizontal = 4.dp))
                }
                if (on) listOf(true, false).forEach { isStart ->
                    Box(
                        Modifier.offset { IntOffset((if (isStart) xOf(from) - 14.dp else xOf(from) + width - 4.dp).roundToPx(), 24.dp.roundToPx()) }.size(18.dp, 56.dp).clip(RoundedCornerShape(7.dp)).background(Color.White)
                            .draggable(
                                rememberDraggableState { delta ->
                                    val now = model.project ?: return@rememberDraggableState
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
        val ruler = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8A8A90.toInt() } }
        Canvas(Modifier.fillMaxSize()) {
            // Angka detik; jaraknya melebar saat garis waktu diperkecil.
            val every = if (scale < 24f) 10 else if (scale < 50f) 5 else if (scale < 110f) 2 else 1
            val now = preview.time
            val first = floor(now - half - 1).toInt().coerceAtLeast(0)
            val last = minOf(floor(now + half + 1).toInt(), project.duration.toInt())
            ruler.textSize = 9.dp.toPx()
            for (s in first..last) {
                val x = center.toPx() + secondPx * (s - now).toFloat()
                if (s % every == 0) drawIntoCanvas { it.nativeCanvas.drawText(clock(s.toDouble()), x + 3.dp.toPx(), 11.dp.toPx(), ruler) }
                drawRect(Color.White.copy(alpha = if (s % every == 0) 0.35f else 0.16f), Offset(x, 2.dp.toPx()), Size(1.dp.toPx(), if (s % every == 0) 10.dp.toPx() else 5.dp.toPx()))
            }
        }
        if (project.jj != "mati") Canvas(Modifier.fillMaxSize()) {
            project.beats.forEach { b ->
                val x = center.toPx() + secondPx * (b - preview.time).toFloat()
                if (b < project.duration && x > 0 && x < size.width) drawCircle(Ink.accent, 2.5.dp.toPx(), Offset(x, 19.dp.toPx()))
            }
        }
        RoundBtn(Ic.Plus, "Tambah klip", Modifier.offset { IntOffset((xOf(project.duration) + 16.dp).roundToPx(), 29.dp.roundToPx()) }) {
            preview.pause()
            add.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        }
        project.texts.forEach { item ->
            Box(
                Modifier.offset { IntOffset(xOf(item.start).roundToPx(), 86.dp.roundToPx()) }.requiredSizeAt(second * (item.end - item.start).toFloat(), 20.dp)
                    .clip(RoundedCornerShape(6.dp)).background(Ink.accent.copy(alpha = 0.22f)).clickable { onText(item.id) },
            ) { Txt(item.text, 11, modifier = Modifier.padding(horizontal = 6.dp), lines = 1) }
        }
        Box(Modifier.offset { IntOffset(center.roundToPx() - 1.dp.roundToPx(), 14.dp.roundToPx()) }.width(2.dp).fillMaxHeight().background(Color.White))
        Box(Modifier.offset { IntOffset(center.roundToPx() - 5.dp.roundToPx(), 12.dp.roundToPx()) }.size(10.dp).clip(CircleShape).background(Color.White))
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
    val touch = remember { MutableInteractionSource() }
    Column(
        Modifier.width(72.dp).bounce(touch).clip(RoundedCornerShape(16.dp)).clickable(touch, LocalIndication.current, enabled = enabled, onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(Ink.raised.copy(alpha = if (enabled) 1f else 0.45f)), Alignment.Center) {
            Icon(icon, null, Modifier.size(21.dp), if (enabled) Ink.text else Ink.muted)
        }
        Txt(label, 11, FontWeight.SemiBold, Ink.muted, lines = 1, align = TextAlign.Center)
    }
}

@Composable
private fun Tools(model: AppViewModel, project: Project, preview: Preview, target: Clip?, onSelect: (String?) -> Unit, open: (Panel) -> Unit) {
    fun apply(next: Project) {
        preview.pause()
        model.edit(next)
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Ink.card).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 10.dp).semantics { contentDescription = "Alat" }) {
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
        Tool(Ic.Bolt, "JJ", has) { open(Panel.JJ) }
        Tool(Ic.Diamond, "Keyframe", has) { preview.pause(); open(Panel.ZOOM) }
        Tool(Ic.Speed, "Kecepatan", has) { open(Panel.SPEED) }
        Tool(Ic.Filter, "Filter", has) { open(Panel.FILTER) }
        Tool(Ic.Wand, "Efek", has) { preview.pause(); open(Panel.EFFECTS) }
        Tool(Ic.Volume, "Suara", has) { open(Panel.VOLUME) }
        Tool(Ic.Sliders, "Atur warna", has) { open(Panel.ADJUST) }
        Tool(Ic.Blend, "Transisi", has && project.clips.size > 1) { open(Panel.TRANSITION) }
        Tool(Ic.Rotate, "Putar", has) { open(Panel.TURN) }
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
private fun PanelBody(
    model: AppViewModel, project: Project, preview: Preview, panel: Panel, clip: Clip?,
    picked: String?, onPick: (String?) -> Unit, onAim: (String) -> Unit,
) {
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
            EffectDemoStrip("filter", c.filter) { id -> model.edit(project.update(c.id) { it.copy(filter = id) }) }
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                FILTERS.forEach { (id, filter) ->
                    Btn(filter.label, style = if (c.filter == id) Style.PRIMARY else Style.SECONDARY) { model.edit(project.update(c.id) { it.copy(filter = id) }) }
                }
            }
            Btn("Terapkan ke semua klip", Modifier.fillMaxWidth(), Style.SECONDARY) { model.edit(project.copy(clips = project.clips.map { it.copy(filter = c.filter) })) }
        }
        Panel.EFFECTS -> clip?.let { c -> key(c.id) { val index = project.clips.indexOfFirst { it.id == c.id }; /* Dibulatkan 0,1 detik supaya WebView tidak diperbarui tiap bingkai. */ val at by remember(preview, project, c.id) { derivedStateOf { if (index >= 0) floor((preview.time - project.startOf(index)).coerceIn(0.0, c.duration) * 10) / 10 else 0.0 } }; ReactEffectStudioPanel(model, project, c, at) { localTime -> preview.pause(); preview.seek(project.startOf(index) + localTime) } } }
        Panel.ZOOM -> clip?.let { ZoomPanel(project, preview, it, ::slide, ::done) { next -> model.edit(next) } }
        Panel.RATIO -> {
            Chips(listOf("9:16" to "9:16", "4:5" to "4:5", "1:1" to "1:1", "16:9" to "16:9"), project.ratio) { model.edit(project.copy(ratio = it)) }
            Chips(listOf("crop" to "Penuhi layar", "pad" to "Muat utuh"), project.fit) { model.edit(project.copy(fit = it)) }
        }
        Panel.TEXT -> TextPanel(model, project, preview, picked, onPick, onAim, ::slide, ::done)
        Panel.JJ -> {
            EffectDemoStrip("jj", project.jj) { id -> model.edit(project.copy(jj = id)) }
            Chips(JJ_STYLES, project.jj) { model.edit(project.copy(jj = it)) }
            if (project.jj != "mati") {
                Txt("Kekuatan ${(project.jjPower * 100).roundToInt()}%", 13)
                ThinSlider(project.jjPower, 0.3f..2f, ::done) { slide(project.copy(jjPower = it)) }
            }
            Txt("${project.beats.count { it < project.duration }} ketukan. Titik putih di garis waktu.", 12, color = Ink.muted)
            Btn(if (project.music != null) "Cari ketukan dari musik" else "Cari ketukan dari suara video", Modifier.fillMaxWidth(), icon = Ic.Bolt) { preview.pause(); model.detectBeats() }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Tandai di sini", Modifier.weight(1f), Style.SECONDARY) {
                    model.edit(project.copy(beats = (project.beats + preview.time).sorted(), jj = if (project.jj == "mati") "campur" else project.jj))
                }
                Btn("Hapus ketukan", Modifier.weight(1f), Style.SECONDARY, enabled = project.beats.isNotEmpty()) { model.edit(project.copy(beats = emptyList())) }
            }
        }
        Panel.ADJUST -> clip?.let { c ->
            Txt("Terang", 13)
            ThinSlider(c.brightness, -1f..1f, ::done) { v -> slide(project.update(c.id) { it.copy(brightness = v) }) }
            Txt("Kontras", 13)
            ThinSlider(c.contrast, -1f..1f, ::done) { v -> slide(project.update(c.id) { it.copy(contrast = v) }) }
            Txt("Warna", 13)
            ThinSlider(c.saturation, -1f..1f, ::done) { v -> slide(project.update(c.id) { it.copy(saturation = v) }) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Ke semua klip", Modifier.weight(1f), Style.SECONDARY) {
                    model.edit(project.copy(clips = project.clips.map { it.copy(brightness = c.brightness, contrast = c.contrast, saturation = c.saturation) }))
                }
                Btn("Kembalikan", Modifier.weight(1f), Style.SECONDARY) { model.edit(project.update(c.id) { it.copy(brightness = 0f, contrast = 0f, saturation = 0f) }) }
            }
        }
        Panel.TURN -> clip?.let { c ->
            Btn("Putar 90 derajat", Modifier.fillMaxWidth(), icon = Ic.Rotate) { model.edit(project.update(c.id) { it.copy(turn = (it.turn + 90) % 360) }) }
            Btn(if (c.mirror) "Batalkan cermin" else "Cerminkan", Modifier.fillMaxWidth(), Style.SECONDARY) { model.edit(project.update(c.id) { it.copy(mirror = !it.mirror) }) }
        }
        Panel.TRANSITION -> clip?.let { c ->
            EffectDemoStrip("transition", c.transition) { id -> model.edit(project.update(c.id) { it.copy(transition = id) }) }
            val index = project.clips.indexOfFirst { it.id == c.id }
            if (index == 0) Txt("Pilih klip kedua atau setelahnya. Transisi dipasang saat klip itu masuk.", 13, color = Ink.muted)
            else {
                Chips(TRANSITIONS, c.transition) { v ->
                    model.edit(project.update(c.id) { it.copy(transition = v) })
                    preview.seek(project.startOf(index) - 0.5)
                }
                Btn("Pakai di semua sambungan", Modifier.fillMaxWidth(), Style.SECONDARY) { model.edit(project.copy(clips = project.clips.map { it.copy(transition = c.transition) })) }
            }
        }
        Panel.MUSIC -> MusicPanel(model, project, ::slide, ::done)
        Panel.NONE -> Unit
    }
}

@Composable
private fun EffectStudioPanel(model: AppViewModel, project: Project, preview: Preview, clip: Clip) {
    var selectedId by remember(clip.id) { mutableStateOf(clip.effects.lastOrNull()?.id) }
    val selected = clip.effects.firstOrNull { it.id == selectedId }
    val definition = selected?.let { EffectCatalog.definition(it.type) }
    val index = project.clips.indexOfFirst { it.id == clip.id }
    val localTime = (preview.time - project.startOf(index)).coerceIn(0.0, clip.duration)
    Txt("Efek pada klip", 13, color = Ink.muted)
    if (clip.effects.isEmpty()) Txt("Belum ada efek. Tambahkan efek untuk membangun stack.", 13, color = Ink.muted)
    clip.effects.forEachIndexed { effectIndex, layer ->
        val info = EffectCatalog.definition(layer.type)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (layer.id == selectedId) Ink.raised else Ink.bg).clickable { selectedId = layer.id }.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f)) { Txt(info?.name ?: layer.type, 14, FontWeight.SemiBold); Txt(if (layer.enabled) "${layer.keyframes.size} keyframe" else "Dinonaktifkan", 11, color = Ink.muted) }
            Btn("↑", style = Style.SECONDARY, enabled = effectIndex > 0) { model.moveEffect(clip.id, layer.id, -1) }
            Btn("↓", style = Style.SECONDARY, enabled = effectIndex < clip.effects.lastIndex) { model.moveEffect(clip.id, layer.id, 1) }
            Btn(if (layer.enabled) "On" else "Off", style = if (layer.enabled) Style.PRIMARY else Style.SECONDARY) { model.toggleEffect(clip.id, layer.id) }
            Btn("×", style = Style.SECONDARY) { model.removeEffect(clip.id, layer.id); selectedId = clip.effects.firstOrNull { it.id != layer.id }?.id }
        }
    }
    Txt("Tambahkan efek", 13, FontWeight.Bold)
    EffectCatalog.all.groupBy { it.category }.forEach { (category, effects) ->
        Txt(category, 11, color = Ink.muted)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            effects.forEach { effect -> Btn(effect.name, style = Style.SECONDARY) { model.addEffect(clip.id, effect.id); selectedId = model.project?.clips?.firstOrNull { it.id == clip.id }?.effects?.lastOrNull()?.id } }
        }
    }
    if (selected != null && definition != null) {
        Spacer(Modifier.height(4.dp)); Txt(definition.name, 15, FontWeight.Bold); Txt(definition.description, 12, color = Ink.muted)
        var sliding by remember(selected.id) { mutableStateOf(false) }
        definition.parameters.forEach { parameter ->
            val value = selected.parameters[parameter.id] ?: parameter.default
            Txt("${parameter.label}: ${"%.2f".format(value)}", 12)
            ThinSlider(value, parameter.minimum..parameter.maximum, { if (sliding) { sliding = false; model.commit() } }) { next ->
                val current = model.project ?: return@ThinSlider
                if (!sliding) { model.checkpoint(); sliding = true }
                model.change(current.update(clip.id) { c -> c.copy(effects = c.effects.map { layer -> if (layer.id == selected.id) layer.copy(parameters = layer.parameters + (parameter.id to next.coerceIn(parameter.minimum, parameter.maximum))) else layer }) })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Tambah keyframe", Modifier.weight(1f), Style.PRIMARY, icon = Ic.Diamond, enabled = selected.type == "shake") { model.setEffectKeyframe(clip.id, selected.id, localTime) }
            Btn("Hapus keyframe", Modifier.weight(1f), Style.SECONDARY, enabled = selected.keyframes.any { kotlin.math.abs(it.time - localTime) < 0.08 }) { model.updateEffect(clip.id, selected.id) { layer -> layer.copy(keyframes = layer.keyframes.filterNot { kotlin.math.abs(it.time - localTime) < 0.08 }) } }
        }
        Txt("Playhead: ${clock(localTime)}", 12, color = Ink.muted)
        selected.keyframes.sortedBy { it.time }.forEach { frame ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Txt("◆  ${clock(frame.time)}", 12, modifier = Modifier.weight(1f))
                Btn("Ke sini", style = Style.SECONDARY) { preview.seek(project.startOf(index) + frame.time) }
                Btn("Hapus", style = Style.SECONDARY) { model.updateEffect(clip.id, selected.id) { layer -> layer.copy(keyframes = layer.keyframes.filterNot { it.time == frame.time }) } }
            }
        }
    }
    Txt("Renderer aktif: Blur (nilai tetap) dan Shake (keyframe). Efek lain belum dirender.", 11, color = Ink.muted)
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
    Txt("Putar ${now.rotation.roundToInt()} derajat", 13)
    ThinSlider(now.rotation, -45f..45f, done) { slide(put(now.copy(rotation = it))) }
    Txt("Gerakan menuju titik ini", 13)
    Chips(listOf("halus" to "Halus", "lurus" to "Lurus", "pantul" to "Pantul"), if (here >= 0) clip.keyframes[here].ease else "halus") { edit(put(now.copy(ease = it))) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Btn(if (here >= 0) "Titik ada di sini" else "Tambah titik", Modifier.weight(1f), enabled = here < 0) { edit(put(now)) }
        Btn("Hapus titik ini", Modifier.weight(1f), Style.SECONDARY, enabled = here >= 0) {
            edit(project.update(clip.id) { it.copy(keyframes = it.keyframes.filterIndexed { i, _ -> i != here }) })
        }
    }
    Txt("${clip.keyframes.size} titik. Atur di satu detik, geser garis waktu, lalu atur lagi supaya bergerak.", 12, color = Ink.muted)
    if (clip.keyframes.isNotEmpty()) Btn("Hapus semua titik", Modifier.fillMaxWidth(), Style.SECONDARY) { edit(project.update(clip.id) { it.copy(keyframes = emptyList()) }) }
}

@Composable
private fun TextPanel(
    model: AppViewModel, project: Project, preview: Preview, picked: String?, onPick: (String?) -> Unit, onAim: (String) -> Unit,
    slide: (Project) -> Unit, done: () -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val visible by remember(preview, project) { derivedStateOf { project.texts.filter { preview.time >= it.start && preview.time < it.end } } }
    val active = visible.firstOrNull { it.id == picked } ?: visible.lastOrNull()
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) model.addPhoto(uri, preview.time) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(draft, { draft = it.take(120) }, Modifier.weight(1f), placeholder = { Txt("Tulis teks atau emoji", 14, color = Ink.muted) })
        Btn("Tambah", enabled = draft.isNotBlank() && project.duration > 0) {
            val from = preview.time.coerceAtMost((project.duration - 0.5).coerceAtLeast(0.0))
            val item = TextItem(text = draft.trim(), start = from, end = (from + 3).coerceAtMost(project.duration))
            model.edit(project.copy(texts = project.texts + item))
            onPick(item.id)
            draft = ""
            keyboard?.hide()
        }
    }
    Btn("Stiker dari foto", Modifier.fillMaxWidth(), Style.SECONDARY, Ic.Picture) { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    active?.let { item ->
        fun set(value: TextItem) = project.copy(texts = project.texts.map { if (it.id == value.id) value else it })
        Txt("\"${item.text}\". Geser dan cubit langsung di layar.", 13, FontWeight.Bold, lines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn(if (item.track.isEmpty()) "Ikuti benda" else "Lacak ulang", Modifier.weight(1f), icon = Ic.Zoom) { onAim(item.id) }
            Btn("Lepas lacak", Modifier.weight(1f), Style.SECONDARY, enabled = item.track.isNotEmpty()) { model.edit(set(item.copy(track = emptyList(), x = 0.5f, y = 0.75f))) }
        }
        Btn(if (item.depth) "Matikan gaya 3D" else "Gaya 3D", Modifier.fillMaxWidth(), Style.SECONDARY) { model.edit(set(item.copy(depth = !item.depth))) }
        Chips(TEXT_MOTIONS, item.motion) { model.edit(set(item.copy(motion = it))) }
        Txt("Ukuran", 13)
        ThinSlider(item.size, 0.035f..0.2f, done) { slide(set(item.copy(size = it))) }
        Txt("Tampil selama ${"%.1f".format(item.end - item.start)} detik", 13)
        ThinSlider((item.end - item.start).toFloat(), 0.5f..(project.duration - item.start).toFloat().coerceAtLeast(0.6f), done) { slide(set(item.copy(end = item.start + it))) }
        if (item.image == null) Chips(listOf(0xFFFFFFFF to "Putih", 0xFFFFE14D to "Kuning", 0xFF9B7BFF to "Ungu", 0xFF111111 to "Hitam"), item.color) { model.edit(set(item.copy(color = it))) }
        Btn("Hapus", Modifier.fillMaxWidth(), Style.DANGER, Ic.Trash) { model.edit(project.copy(texts = project.texts.filterNot { it.id == item.id })) }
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
        Btn(if (project.musicFade) "Masuk-keluar lembut: aktif" else "Masuk-keluar lembut", Modifier.fillMaxWidth(), Style.SECONDARY) {
            model.edit(project.copy(musicFade = !project.musicFade))
        }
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
    val owner = LocalContext.current as ComponentActivity
    DisposableEffect(player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && playing) {
                player?.pause()
                playing = false
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            player?.release()
        }
    }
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
