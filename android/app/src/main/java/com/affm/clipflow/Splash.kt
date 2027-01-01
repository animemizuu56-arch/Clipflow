package com.affm.clipflow

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Dimatikan oleh pengujian supaya layar langsung siap. */
object SplashGate {
    var enabled = true
}

private const val LENGTH = 2300

private fun part(p: Float, from: Float, to: Float) = ((p - from) / (to - from)).coerceIn(0f, 1f)
private fun smooth(t: Float) = t * t * (3 - 2 * t)
private fun overshoot(t: Float): Float {
    val u = t - 1
    return 1 + u * u * (2.9f * u + 1.9f)
}

/**
 * Pembuka: bingkai film tergambar, lubang film muncul satu-satu, dua bilah gunting mengayun lalu
 * "memotong" dengan kilatan, nama naik huruf demi huruf. Ketuk untuk melewati.
 */
@Composable
fun Splash(onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(LENGTH, easing = LinearEasing))
        done()
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = 1f - smooth(part(progress.value, 0.9f, 1f)) }.background(Color(0xFF050505))
            .pointerInput(Unit) { detectTapGestures { done() } }.semantics { contentDescription = "Pembuka ClipFlow" },
        Alignment.Center,
    ) {
        val left = remember { PathParser().parsePathString("M38.2,37.6c-0.9,-1.3 0.7,-2.7 1.9,-1.7L58.6,58.4l5.2,7.4l-5.1,3.9l-5.4,-7.2z").toPath() }
        val right = remember { PathParser().parsePathString("M69.8,37.6c0.9,-1.3 -0.7,-2.7 -1.9,-1.7L49.4,58.4l-5.2,7.4l5.1,3.9l5.4,-7.2z").toPath() }
        val frame = remember { PathParser().parsePathString("M33,29H75A6,6 0 0 1 81,35V59A6,6 0 0 1 75,65H33A6,6 0 0 1 27,59V35A6,6 0 0 1 33,29Z").toPath() }
        Canvas(Modifier.size(260.dp).offset(y = (-36).dp)) {
            val p = progress.value
            val unit = size.width / 72f
            // Cahaya lembut di belakang logo, menguat saat gunting memotong.
            val snap = part(p, 0.55f, 0.66f)
            val glow = 0.07f * smooth(part(p, 0f, 0.4f)) + 0.16f * sin(snap * PI.toFloat())
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = glow), Color.Transparent), center, size.width * 0.5f), size.width * 0.5f)
            val pulse = 1f + 0.06f * sin(snap * PI.toFloat())
            scale(pulse) {
                scale(unit, unit, Offset.Zero) {
                    translate(-18f, -20f) { emblem(p, frame, left, right) }
                }
            }
            // Garis potong menyapu dari kiri ke kanan, lalu percikan.
            if (snap > 0f && snap < 1f) {
                val y = center.y
                val x = size.width * smooth(snap)
                drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color.White), x - size.width * 0.5f, x), Offset(x - size.width * 0.5f, y), Offset(x, y), 2.dp.toPx(), StrokeCap.Round)
            }
            val spark = part(p, 0.58f, 0.74f)
            if (spark > 0f && spark < 1f) for (i in 0 until 12) {
                val a = i * PI.toFloat() / 6 + 0.26f
                val from = size.width * (0.08f + 0.3f * smooth(spark))
                val to = from + size.width * 0.05f * (1 - spark)
                drawLine(
                    Color.White.copy(alpha = 1 - spark), center + Offset(cos(a) * from, sin(a) * from), center + Offset(cos(a) * to, sin(a) * to),
                    1.5.dp.toPx(), StrokeCap.Round,
                )
            }
        }
        Row(Modifier.offset(y = 108.dp)) {
            "ClipFlow".forEachIndexed { i, letter ->
                Txt(
                    letter.toString(), 34, FontWeight.ExtraBold,
                    modifier = Modifier.graphicsLayer {
                        val t = part(progress.value, 0.6f + i * 0.022f, 0.74f + i * 0.022f)
                        alpha = t
                        translationY = (1 - overshoot(t)) * 22.dp.toPx()
                    },
                )
            }
        }
        Txt(
            "Potong, rangkai, bagikan", 13, color = Ink.muted,
            modifier = Modifier.offset(y = 142.dp).graphicsLayer { alpha = smooth(part(progress.value, 0.76f, 0.88f)) },
        )
    }
}

/** Logo pada koordinat ikon aplikasi (108 satuan). */
private fun DrawScope.emblem(p: Float, frame: Path, left: Path, right: Path) {
    val trace = smooth(part(p, 0.02f, 0.34f))
    val fill = smooth(part(p, 0.22f, 0.42f))
    drawPath(frame, Color(0xFF1B1B1E).copy(alpha = fill))
    val measure = PathMeasure().apply { setPath(frame, false) }
    val drawn = Path()
    measure.getSegment(0f, measure.length * trace, drawn, true)
    drawPath(drawn, Color(0xFFE9E9EC), style = Stroke(1.4f, cap = StrokeCap.Round))
    // Lubang film muncul berurutan, atas dan bawah.
    for (i in 0 until 6) {
        val t = overshoot(part(p, 0.2f + i * 0.03f, 0.34f + i * 0.03f))
        if (t <= 0f) continue
        val x = 31.5f + i * 8.1f + 2.25f
        for (y in listOf(34.5f, 59.5f)) {
            drawRoundRect(Color(0xFFB4B4BA), Offset(x - 2.25f * t, y - 2f * t), Size(4.5f * t, 4f * t), CornerRadius(1f, 1f))
        }
    }
    drawRoundRect(Color(0xFF34343A).copy(alpha = fill), Offset(31.5f, 39.8f), Size(45f, 14.4f), CornerRadius(2f, 2f))
    // Gunting: terbuka lebar, lalu menutup cepat.
    val enter = smooth(part(p, 0.28f, 0.46f))
    if (enter <= 0f) return
    val open = 26f * (1 - overshoot(part(p, 0.46f, 0.6f)))
    val pivot = Offset(54f, 58.2f)
    translate(0f, (1 - enter) * 18f) {
        listOf(left to -open, right to open).forEachIndexed { side, (blade, angle) ->
            rotate(angle, pivot) {
                val ring = Offset(if (side == 0) 65.5f else 42.5f, 73.5f)
                drawPath(blade, Color.White.copy(alpha = enter))
                drawCircle(Color.White.copy(alpha = enter), 6.8f, ring, style = Stroke(4.4f))
            }
        }
        drawCircle(Color(0xFF111111).copy(alpha = enter), 2.6f, pivot)
    }
}
