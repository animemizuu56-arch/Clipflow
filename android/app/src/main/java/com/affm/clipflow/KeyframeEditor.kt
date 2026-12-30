package com.affm.clipflow

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private fun durationOf(context: android.content.Context, uri: Uri): Double = runCatching {
    val r = MediaMetadataRetriever()
    try {
        r.setDataSource(context, uri)
        (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L) / 1000.0
    } finally {
        r.release()
    }
}.getOrDefault(0.0)

/** Gambar pada detik tertentu. Sebagian decoder gagal pada satu cara, jadi ada cadangan. */
fun previewFrame(context: android.content.Context, uri: Uri, seconds: Double): Bitmap? {
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(context, uri)
        val us = (seconds * 1_000_000).toLong()
        runCatching { r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST, 640, 640) }.getOrNull()
            ?: runCatching { r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST) }.getOrNull()
            ?: runCatching { r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }.getOrNull()
    } catch (e: Exception) {
        android.util.Log.w("ClipFlow", "Pratinjau", e)
        null
    } finally {
        r.release()
    }
}

/** Atur zoom dan posisi per waktu. Cubit untuk zoom, geser gambar untuk memindahkan. */
@Composable
fun KeyframeEditor(editor: EditorState, uri: Uri) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val settings = editor.settings
    val keys = settings.keyframes
    val duration by produceState(0.0, uri) { value = withContext(Dispatchers.IO) { durationOf(context, uri) } }
    var time by remember(uri) { mutableFloatStateOf(0f) }
    var picture by remember(uri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri, time) {
        delay(60)
        picture = withContext(Dispatchers.IO) { previewFrame(context, uri, time.toDouble()) }
    }
    if (duration <= 0) return
    val now = frameAt(keys, time.toDouble())
    val here = keys.indexOfFirst { abs(it.time - time) < 0.15 }
    val latest by rememberUpdatedState(now)

    fun put(next: Keyframe) {
        val current = editor.settings.keyframes
        val at = time.toDouble()
        val index = current.indexOfFirst { abs(it.time - at) < 0.15 }
        val key = next.copy(
            time = if (index >= 0) current[index].time else at,
            zoom = next.zoom.coerceIn(1f, 3f), x = next.x.coerceIn(-1f, 1f), y = next.y.coerceIn(-1f, 1f),
        )
        val list = if (index >= 0) current.toMutableList().also { it[index] = key } else (current + key).sortedBy { it.time }
        editor.settings = editor.settings.copy(keyframes = list)
    }

    val ratio = when (settings.ratio) { "9:16" -> 9f / 16; "16:9" -> 16f / 9; else -> 1f }
    Box(Modifier.fillMaxWidth(), Alignment.Center) {
        Box(
            Modifier.widthIn(max = if (ratio < 1f) 220.dp else 420.dp).fillMaxWidth().aspectRatio(ratio)
                .clip(RoundedCornerShape(14.dp)).background(Color.Black)
                .semantics { contentDescription = "Pratinjau keyframe" }
                .pointerInput(uri, time) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val z = (latest.zoom * zoom).coerceIn(1f, 3f)
                        val room = (z - 1f).coerceAtLeast(0.05f)
                        put(latest.copy(zoom = z, x = latest.x - pan.x * 2 / (size.width * room), y = latest.y - pan.y * 2 / (size.height * room)))
                    }
                },
        ) {
            if (picture == null) Txt("Memuat pratinjau...", 12, color = Color.White, modifier = Modifier.align(Alignment.Center))
            picture?.let {
                Image(
                    it.asImageBitmap(), null,
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = now.zoom
                        scaleY = now.zoom
                        translationX = -now.x * (now.zoom - 1) * size.width / 2
                        translationY = -now.y * (now.zoom - 1) * size.height / 2
                    },
                    contentScale = if (settings.fit == "pad") ContentScale.Fit else ContentScale.Crop,
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Txt(clock(time.toDouble()), 12, color = p.muted)
        Txt(clock(duration), 12, color = p.muted)
    }
    ThinSlider(time, 0f..duration.toFloat()) { time = it }
    // Garis waktu: belah ketupat = keyframe, ketuk untuk melompat.
    Canvas(
        Modifier.fillMaxWidth().height(22.dp).pointerInput(keys, duration) {
            detectTapGestures { tap ->
                val at = tap.x / size.width * duration
                keys.minByOrNull { abs(it.time - at) }?.let { time = it.time.toFloat() }
            }
        },
    ) {
        val mid = size.height / 2
        val r = 7.dp.toPx()
        drawLine(p.line, Offset(0f, mid), Offset(size.width, mid), 2.dp.toPx())
        keys.forEachIndexed { index, key ->
            val x = (key.time / duration * size.width).toFloat().coerceIn(r, size.width - r)
            val diamond = Path().apply { moveTo(x, mid - r); lineTo(x + r, mid); lineTo(x, mid + r); lineTo(x - r, mid); close() }
            drawPath(diamond, if (index == here) p.accent else p.muted)
        }
    }
    GlassSlider("Zoom", (now.zoom * 100).toInt(), 100..300, "%") { put(now.copy(zoom = it / 100f)) }
    GlassSlider("Geser samping", (now.x * 100).toInt(), -100..100) { put(now.copy(x = it / 100f)) }
    GlassSlider("Geser atas bawah", (now.y * 100).toInt(), -100..100) { put(now.copy(y = it / 100f)) }
    Btn("Tambah keyframe", Modifier.fillMaxWidth(), icon = Ic.Diamond, enabled = here < 0) { put(now) }
    if (here >= 0) Btn("Hapus keyframe ini", Modifier.fillMaxWidth(), Style.SECONDARY, Ic.Trash) {
        editor.settings = editor.settings.copy(keyframes = editor.settings.keyframes.filterIndexed { i, _ -> i != here })
    }
    Txt(
        if (keys.isEmpty()) "Pilih waktu, atur zoom atau cubit gambarnya, lalu lanjut ke waktu lain. Gerakan di antaranya dibuat halus."
        else "${keys.size} keyframe. Zoom memotong tepi gambar, posisi hanya berpengaruh saat zoom lebih dari 100%.",
        12, color = p.muted,
    )
}

/** Dengarkan musik sebelum dipakai, dengan volume yang sama seperti di hasil. */
@Composable
fun MusicPreview(uri: Uri, volume: Int) {
    val p = LocalPalette.current
    val context = LocalContext.current
    var playing by remember(uri) { mutableStateOf(false) }
    var position by remember(uri) { mutableIntStateOf(0) }
    val player = remember(uri) {
        runCatching { MediaPlayer().apply { setDataSource(context, uri); prepare() } }.getOrNull()
    }
    DisposableEffect(player) { onDispose { player?.release() } }
    if (player == null) {
        Txt("Musik ini tidak bisa diputar. Pilih file lain.", 13, color = p.bad)
        return
    }
    LaunchedEffect(player, volume) { player.setVolume(volume / 100f, volume / 100f) }
    LaunchedEffect(player, playing) {
        while (playing) {
            position = player.currentPosition
            if (!player.isPlaying) playing = false
            delay(200)
        }
    }
    val total = player.duration.coerceAtLeast(1)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Btn(if (playing) "Jeda" else "Dengar", style = Style.SECONDARY, icon = if (playing) Ic.Pause else Ic.Play) {
                if (playing) player.pause() else player.start()
                playing = !playing
            }
            Txt("${clock(position / 1000.0)} / ${clock(total / 1000.0)}", 13, color = p.muted)
        }
        ThinSlider(position.toFloat(), 0f..total.toFloat()) { position = it.toInt(); player.seekTo(position) }
    }
}
