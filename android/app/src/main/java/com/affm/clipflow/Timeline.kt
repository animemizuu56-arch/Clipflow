package com.affm.clipflow

import android.graphics.Paint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.floor

private val MARK = Color(0xFFFF4D5E)

/** Titik lompatan: awal, akhir, penanda, dan sambungan klip. */
fun stops(project: Project): List<Double> =
    (listOf(0.0, project.duration) + project.markers + project.clips.indices.map { project.startOf(it) }).filter { it <= project.duration }.sorted()

/** Warna batang menurut jenis lapisan, supaya cepat dikenali. */
private fun tint(item: TextItem) = when {
    item.sub -> Color(0xFF3D6B8C)
    item.shape.isNotEmpty() -> Color(0xFF7A4B82)
    item.image != null -> Color(0xFF3F7A5B)
    else -> Color(0xFF8A6A1F)
}

@Composable
internal fun Timeline(
    model: AppViewModel, project: Project, preview: Preview, selected: String?, layer: String?,
    onSelect: (String) -> Unit, onLayer: (String) -> Unit, onTrim: (Boolean) -> Unit,
) {
    val density = LocalDensity.current
    var scale by remember { mutableStateOf(56f) }
    val second = scale.dp
    val secondPx = with(density) { second.toPx() }
    val add = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { model.addClips(it) }
    // Satu baris per lapisan (yang teratas di atas); semua subtitle berbagi satu baris.
    val rows: List<List<TextItem>> = remember(project.texts) {
        val single = project.texts.filterNot { it.sub }.asReversed().map { listOf(it) }
        val subs = project.texts.filter { it.sub }
        if (subs.isEmpty()) single else single + listOf(subs)
    }
    val layersHeight = 30.dp * rows.size.coerceAtMost(3)
    val videoTop = 22.dp + layersHeight
    val height = videoTop + 52.dp + (if (project.music != null) 24.dp else 4.dp)
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(height).clipToBounds()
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

        Box(Modifier.offset(y = 22.dp).fillMaxWidth().height(layersHeight).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(30.dp * rows.size)) {
                rows.forEachIndexed { row, items ->
                    val y = 30.dp * row
                    items.filter { it.start < shownTo && it.end > shownFrom }.forEach { item ->
                        key(item.id) {
                            val on = item.id == layer
                            Box(
                                Modifier.offset { IntOffset(xOf(item.start).roundToPx(), (y + 2.dp).roundToPx()) }
                                    .requiredSizeAt(second * (item.end - item.start).toFloat(), 26.dp)
                                    .padding(horizontal = 0.5.dp).clip(RoundedCornerShape(7.dp)).background(tint(item).copy(alpha = if (item.hidden) 0.35f else 1f))
                                    .border(if (on) 2.dp else 0.dp, if (on) Color.White else Color.Transparent, RoundedCornerShape(7.dp))
                                    .clickable { onLayer(item.id) }
                                    // Lapisan terpilih bisa digeser waktunya.
                                    .then(
                                        if (!on) Modifier else Modifier.draggable(
                                            rememberDraggableState { delta ->
                                                val now = model.project ?: return@rememberDraggableState
                                                model.change(now.layer(item.id) {
                                                    val length = it.end - it.start
                                                    val start = (it.start + delta / secondPx).coerceIn(0.0, (now.duration - length).coerceAtLeast(0.0))
                                                    val moved = start - it.start
                                                    it.copy(start = start, end = start + length, track = it.track.map { p -> p.copy(time = p.time + moved) })
                                                })
                                            },
                                            Orientation.Horizontal,
                                            onDragStarted = { preview.pause(); model.checkpoint() },
                                            onDragStopped = { model.commit() },
                                        ),
                                    )
                                    .semantics { contentDescription = "Lapisan" },
                                Alignment.CenterStart,
                            ) { Txt(item.text, 11, FontWeight.SemiBold, Color.White, Modifier.padding(horizontal = 16.dp), lines = 1) }
                            if (on) listOf(true, false).forEach { isStart ->
                                Handle(
                                    Modifier.offset { IntOffset((if (isStart) xOf(item.start) - 12.dp else xOf(item.end) - 4.dp).roundToPx(), (y + 2.dp).roundToPx()) }.size(16.dp, 26.dp),
                                    if (isStart) "Pangkas awal lapisan" else "Pangkas akhir lapisan",
                                    onStart = { preview.pause(); model.checkpoint() }, onStop = { model.commit() },
                                ) { delta ->
                                    val now = model.project ?: return@Handle
                                    model.change(now.layer(item.id) {
                                        val change = delta / secondPx
                                        if (isStart) it.copy(start = (it.start + change).coerceIn(0.0, it.end - Project.MIN_CLIP))
                                        else it.copy(end = (it.end + change).coerceIn(it.start + Project.MIN_CLIP, now.duration))
                                    })
                                }
                            }
                        }
                    }
                    // Tombol mata: sembunyikan tanpa menghapus. Untuk subtitle berlaku ke semua baris.
                    val hidden = items.all { it.hidden }
                    Eye(hidden, Modifier.offset(x = 6.dp, y = y + 2.dp)) {
                        val ids = items.map { it.id }.toSet()
                        model.edit(project.copy(texts = project.texts.map { if (it.id in ids) it.copy(hidden = !hidden) else it }))
                    }
                }
            }
        }

        var start = 0.0
        project.clips.forEach { clip ->
            val from = start
            start += clip.duration
            val visible = from < shownTo && start > shownFrom
            if (visible) key(clip.id) {
                val width = second * clip.duration.toFloat()
                val on = clip.id == selected
                Box(
                    Modifier.offset { IntOffset(xOf(from).roundToPx(), videoTop.roundToPx()) }.requiredSizeAt(width, 48.dp)
                        .padding(horizontal = 1.dp).clip(RoundedCornerShape(10.dp)).background(Ink.raised)
                        .border(if (on) 2.dp else 0.dp, if (on) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable { onSelect(clip.id) }.semantics { contentDescription = "Klip" },
                ) {
                    val tile = 48.dp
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
                    Handle(
                        Modifier.offset { IntOffset((if (isStart) xOf(from) - 14.dp else xOf(from) + width - 4.dp).roundToPx(), videoTop.roundToPx()) }.size(18.dp, 48.dp),
                        if (isStart) "Pangkas awal" else "Pangkas akhir",
                        onStart = { preview.pause(); model.checkpoint(); onTrim(true) }, onStop = { model.commit(); onTrim(false) },
                    ) { delta ->
                        val now = model.project ?: return@Handle
                        val c = now.clips.firstOrNull { it.id == clip.id } ?: return@Handle
                        val change = delta / secondPx * c.speed
                        model.change(
                            now.update(c.id) {
                                if (isStart) it.copy(start = (it.start + change).coerceIn(0.0, it.end - Project.MIN_CLIP))
                                else it.copy(end = (it.end + change).coerceIn(it.start + Project.MIN_CLIP, it.length))
                            },
                        )
                    }
                }
            }
        }
        RoundBtn(Ic.Plus, "Tambah klip", Modifier.offset { IntOffset((xOf(project.duration) + 16.dp).roundToPx(), (videoTop + 3.dp).roundToPx()) }) {
            preview.pause()
            add.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
        }
        project.music?.let { music ->
            Box(
                Modifier.offset { IntOffset(xOf(0.0).roundToPx(), (videoTop + 51.dp).roundToPx()) }.requiredSizeAt(second * project.duration.toFloat(), 20.dp)
                    .clip(RoundedCornerShape(6.dp)).background(Color(0xFF9A3F3A).copy(alpha = if (project.musicOff) 0.35f else 1f)),
                Alignment.CenterStart,
            ) { Txt(music.name, 10, color = Color.White, modifier = Modifier.padding(horizontal = 8.dp), lines = 1) }
            Eye(project.musicOff, Modifier.offset(x = 6.dp, y = videoTop + 50.dp).size(28.dp, 22.dp), "musik") { model.edit(project.copy(musicOff = !project.musicOff)) }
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
            // Penanda: garis merah tipis setinggi garis waktu.
            project.markers.forEach { m ->
                val x = center.toPx() + secondPx * (m - now).toFloat()
                if (x > 0 && x < size.width) {
                    drawRect(MARK.copy(alpha = 0.75f), Offset(x - 0.75.dp.toPx(), 0f), Size(1.5.dp.toPx(), size.height))
                    drawCircle(MARK, 4.dp.toPx(), Offset(x, 16.dp.toPx()))
                }
            }
            if (project.jj != "mati") project.beats.forEach { b ->
                val x = center.toPx() + secondPx * (b - now).toFloat()
                if (b < project.duration && x > 0 && x < size.width) drawCircle(Ink.accent, 2.5.dp.toPx(), Offset(x, 19.dp.toPx()))
            }
        }
        Box(Modifier.offset { IntOffset(center.roundToPx() - 1.dp.roundToPx(), 14.dp.roundToPx()) }.width(2.dp).fillMaxHeight().background(Color.White))
        Box(Modifier.offset { IntOffset(center.roundToPx() - 5.dp.roundToPx(), 12.dp.roundToPx()) }.size(10.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
private fun Eye(hidden: Boolean, modifier: Modifier, name: String = "lapisan", onClick: () -> Unit) {
    Box(
        Modifier.then(modifier).size(28.dp, 26.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xE61C1C1F)).clickable(onClick = onClick)
            .semantics { contentDescription = if (hidden) "Tampilkan $name" else "Sembunyikan $name" },
        Alignment.Center,
    ) { Icon(if (hidden) Ic.EyeOff else Ic.Eye, null, Modifier.size(16.dp), if (hidden) Ink.muted else Ink.text) }
}

@Composable
private fun Handle(modifier: Modifier, label: String, onStart: () -> Unit, onStop: () -> Unit, onDrag: (Float) -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(7.dp)).background(Color.White)
            .draggable(rememberDraggableState(onDrag), Orientation.Horizontal, onDragStarted = { onStart() }, onDragStopped = { onStop() })
            .semantics { contentDescription = label },
        Alignment.Center,
    ) { Box(Modifier.size(3.dp, 14.dp).background(Ink.bg)) }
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
