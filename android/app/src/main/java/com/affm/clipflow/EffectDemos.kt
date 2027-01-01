package com.affm.clipflow

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

private data class EffectDemo(
    val id: String,
    val title: String,
    val detail: String,
    val tint: Color,
)

@Composable
fun EffectDemoStrip(category: String, selected: String? = null, onSelect: ((String) -> Unit)? = null) {
    val demos = when (category) {
        "filter" -> listOf(
            EffectDemo("asli", "Asli", "Tanpa perubahan", Color(0xFF8FA6B8)),
            EffectDemo("hangat", "Hangat", "Nuansa keemasan", Color(0xFFFFA45B)),
            EffectDemo("dingin", "Dingin", "Nuansa kebiruan", Color(0xFF65C5F4)),
            EffectDemo("cerah", "Cerah", "Warna lebih terang", Color(0xFFFFE28A)),
            EffectDemo("pekat", "Pekat", "Warna lebih kuat", Color(0xFFB18CFF)),
            EffectDemo("pudar", "Pudar", "Warna lembut", Color(0xFFC5B6A4)),
            EffectDemo("mono", "Hitam putih", "Tanpa warna", Color(0xFFB7BEC8)),
        )
        "jj" -> JJ_STYLES.map { (id, label) ->
            EffectDemo(
                id, label,
                mapOf("mati" to "Tanpa efek", "pro" to "Gonta-ganti tiap beat", "geser" to "Meluncur", "putar" to "Berayun", "lensa" to "Cembung", "rgb" to "Glitch warna",
                    "zoom" to "Mendekat", "goyang" to "Bergetar", "kilat" to "Flash", "campur" to "Tiga gerakan").getValue(id),
                Color(0xFF75C7FF),
            )
        }
        else -> listOf(
            EffectDemo("gelap", "Gelap", "Memudar ke hitam", Color(0xFF8E9AAC)),
            EffectDemo("kilat", "Kilat", "Kilatan cahaya", Color(0xFFFFE28A)),
            EffectDemo("zoom", "Zoom", "Membesar saat masuk", Color(0xFF75C7FF)),
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        demos.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                row.forEach { demo ->
                    val active = selected == demo.id
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                            .background(Ink.raised).border(if (active) 2.dp else 0.dp, if (active) Color.White else Color.Transparent, RoundedCornerShape(14.dp))
                            .then(if (onSelect != null) Modifier.clickable { onSelect(demo.id) } else Modifier)
                            .padding(7.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF101014)), Alignment.Center) {
                            EffectDemoMotion(demo)
                        }
                        Txt(demo.title, 12, FontWeight.Bold, lines = 1)
                        Txt(demo.detail, 9, color = Ink.muted, lines = 1)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun EffectDemoMotion(demo: EffectDemo) {
    val transition = rememberInfiniteTransition(label = "effect-demo-${demo.id}")
    val phase = transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    ).value
    val pulse = (kotlin.math.sin(phase * Math.PI * 2).toFloat() + 1f) / 2f
    Canvas(Modifier.size(width = 108.dp, height = 72.dp)) {
        val cx = size.width / 2
        val cy = size.height / 2
        val base = minOf(size.width, size.height) * 0.42f
        val scale = when (demo.id) {
            "zoom" -> 0.72f + pulse * 0.42f
            "goyang" -> 0.92f
            "lensa" -> 0.85f + pulse * 0.25f
            else -> 0.92f
        }
        val angle = if (demo.id == "goyang") (pulse - 0.5f) * 22f else if (demo.id == "putar" || demo.id == "pro") (pulse - 0.5f) * 55f else 0f
        val alpha = if (demo.id == "kilat") 0.45f + pulse * 0.55f else 1f
        val tint = demo.tint.copy(alpha = alpha)
        if (demo.id == "gelap") {
            drawRoundRect(Color(0xFF718096), Offset(cx - base * 0.72f, cy - base * 0.55f), Size(base * 1.44f, base * 1.1f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(9f))
            drawRect(Color.Black.copy(alpha = pulse * 0.88f))
        } else {
            rotate(angle, Offset(cx, cy)) {
                val w = base * scale
                drawRoundRect(tint.copy(alpha = 0.22f), Offset(cx - w * 0.9f, cy - w * 0.62f), Size(w * 1.8f, w * 1.24f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f))
                drawCircle(tint, w * 0.34f, Offset(cx - w * 0.28f, cy - w * 0.08f))
                drawRoundRect(Color(0xFFE8EDF5), Offset(cx + w * 0.02f, cy - w * 0.48f), Size(w * 0.48f, w * 0.88f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(5f))
                if (demo.id == "mono") {
                    drawRect(Color.Black.copy(alpha = 0.28f), Offset(cx - w, cy - w), Size(w * 2f, w * 2f))
                }
                if (demo.id == "hangat") drawRect(Color(0x44FF9B43), Offset(cx - w, cy - w), Size(w * 2f, w * 2f))
                if (demo.id == "dingin") drawRect(Color(0x443A9DFF), Offset(cx - w, cy - w), Size(w * 2f, w * 2f))
                if (demo.id == "pudar") drawRect(Color(0x667B8794), Offset(cx - w, cy - w), Size(w * 2f, w * 2f))
                if (demo.id == "cerah") drawCircle(Color.White.copy(alpha = pulse * 0.24f), w * 0.9f, Offset(cx, cy))
                if (demo.id == "pekat") drawCircle(demo.tint.copy(alpha = 0.24f), w * 0.9f, Offset(cx, cy), style = Stroke(3f))
                if (demo.id == "zoom" || demo.id == "campur") {
                    drawCircle(tint.copy(alpha = 0.7f), w * (0.62f + pulse * 0.18f), Offset(cx, cy), style = Stroke(2.5f))
                }
                if (demo.id == "kilat") drawRect(Color.White.copy(alpha = pulse * 0.62f), Offset.Zero, size)
            }
        }
        if (demo.id == "geser" || demo.id == "pro") {
            val x = phase * size.width
            for (i in 0..3) drawLine(Color.White.copy(alpha = 0.5f - i * 0.1f), Offset(x - 40f - i * 14f, cy - base + i * 18f), Offset(x - i * 14f, cy - base + i * 18f), 4f, cap = StrokeCap.Round)
        }
        if (demo.id == "rgb") {
            val d = pulse * 10f
            drawCircle(Color(0x99FF3355), base * 0.5f, Offset(cx - d, cy))
            drawCircle(Color(0x993377FF), base * 0.5f, Offset(cx + d, cy))
        }
        if (demo.id == "lensa") drawCircle(Color.White.copy(alpha = 0.8f), base * (0.5f + pulse * 0.4f), Offset(cx, cy), style = Stroke(3f))
        if (demo.id == "goyang") {
            val dx = (pulse - 0.5f) * 12f
            drawLine(Color.White.copy(alpha = 0.75f), Offset(cx - base + dx, cy + base * 0.78f), Offset(cx + base + dx, cy + base * 0.78f), 2f, cap = StrokeCap.Round)
        }
        if (demo.id == "gelap") {
            val path = Path().apply {
                moveTo(cx - base * 0.4f, cy)
                lineTo(cx, cy + base * 0.35f)
                lineTo(cx + base * 0.4f, cy - base * 0.35f)
            }
            drawPath(path, Color.White.copy(alpha = 0.7f), style = Stroke(2f, cap = StrokeCap.Round))
        }
    }
}
