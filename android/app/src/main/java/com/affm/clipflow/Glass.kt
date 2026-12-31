package com.affm.clipflow

import android.os.Build
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

fun Modifier.backdropSource(layer: GraphicsLayer): Modifier = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

/** Kaca buram yang ringan: latar diperkecil 4x sebelum diburamkan, jadi GPU tidak berat. */
fun Modifier.frosted(source: GraphicsLayer, enabled: Boolean, radius: Dp = 22.dp): Modifier = composed {
    val small = rememberGraphicsLayer()
    var position by remember { mutableStateOf(Offset.Zero) }
    val blur = enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    onGloballyPositioned { position = it.positionInRoot() }
        .clip(RoundedCornerShape(radius))
        .drawBehind {
            if (blur) {
                val w = (size.width / 4).roundToInt().coerceAtLeast(1)
                val h = (size.height / 4).roundToInt().coerceAtLeast(1)
                small.renderEffect = BlurEffect(3.dp.toPx(), 3.dp.toPx(), TileMode.Clamp)
                small.record(IntSize(w, h)) {
                    drawRect(Ink.bg)
                    scale(0.25f, 0.25f, Offset.Zero) { translate(-position.x, -position.y) { drawLayer(source) } }
                }
                scale(4f, 4f, Offset.Zero) { drawLayer(small) }
            }
            drawRect(Ink.card.copy(alpha = if (blur) 0.66f else 0.97f))
        }
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.06f))), RoundedCornerShape(radius))
}

/**
 * Menu pil dengan lensa kaca. Saat digeser atau berpindah, lensanya terangkat, mengambang
 * keluar dari panel, lalu memperbesar dan membelokkan ikon di bawahnya seperti kaca cembung.
 */
@Composable
fun TabPill(tabs: List<Pair<ImageVector, String>>, selected: Int, source: GraphicsLayer, glass: Boolean, modifier: Modifier, onSelect: (Int) -> Unit) {
    val position = remember { Animatable(selected.toFloat()) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val scope = rememberCoroutineScope()
    // Selama jari bergerak lensa mengikuti koordinat sentuh; pegas berjalan setelah dilepas.
    LaunchedEffect(selected, drag == null) {
        if (drag == null) position.animateTo(selected.toFloat(), spring(dampingRatio = 0.72f, stiffness = 380f))
    }
    // Dibaca hanya saat nilainya berubah, jadi geseran tidak menyusun ulang menu tiap bingkai.
    val lifted by remember(selected) { derivedStateOf { drag != null || abs(position.value - selected) > 0.08f } }
    val hovered by remember(selected) { derivedStateOf { drag?.roundToInt()?.coerceIn(0, tabs.lastIndex) ?: selected } }
    val lift = animateFloatAsState(if (lifted) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = 420f), label = "angkat")
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(hovered) { if (drag != null) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    val icons = rememberGraphicsLayer()
    var finger by remember { mutableStateOf<Offset?>(null) }
    BoxWithConstraints(
        modifier.height(66.dp).pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    finger = event.changes.firstOrNull { it.pressed }?.position
                }
            }
        },
    ) {
        val cell = (maxWidth - 10.dp) / tabs.size
        val cellPx = with(LocalDensity.current) { cell.toPx() }
        fun at() = drag ?: position.value
        Box(Modifier.fillMaxSize().frosted(source, glass))
        // Cahaya di bawah jari punya lapisan sendiri supaya latar buram tidak dihitung ulang.
        Box(
            Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp)).graphicsLayer().drawBehind {
                finger?.let { drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent), it, size.height), size.height, it) }
            },
        )
        Row(
            Modifier.fillMaxSize().padding(5.dp)
                .drawWithContent {
                    icons.record { this@drawWithContent.drawContent() }
                    drawLayer(icons)
                }
                .pointerInput(tabs.size) {
                    fun cellAt(x: Float) = (x / (size.width / tabs.size.toFloat()) - 0.5f).coerceIn(0f, tabs.size - 1f)
                    detectHorizontalDragGestures(
                        onDragStart = { drag = cellAt(it.x) },
                        onHorizontalDrag = { change, _ -> change.consume(); drag = cellAt(change.position.x) },
                        onDragEnd = {
                            val last = drag ?: return@detectHorizontalDragGestures
                            val destination = last.roundToInt().coerceIn(0, tabs.lastIndex)
                            // Pegas dimulai dari posisi jari, bukan dari tempat lama.
                            scope.launch {
                                position.snapTo(last)
                                drag = null
                                onSelect(destination)
                            }
                        },
                        onDragCancel = { drag = null },
                    )
                },
        ) {
            tabs.forEachIndexed { index, (icon, label) ->
                val color = if (index == hovered) Ink.text else Ink.muted
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(17.dp)).clickable { onSelect(index) }.semantics { contentDescription = label },
                    Arrangement.Center, Alignment.CenterHorizontally,
                ) {
                    Icon(icon, null, Modifier.size(21.dp), color)
                    Txt(label, 11, FontWeight.Bold, color, lines = 1)
                }
            }
        }
        Lens(icons, cellPx, ::at, { lift.value }, Modifier.padding(5.dp).width(cell).fillMaxHeight())
    }
}

/** Lensa tidak menerima sentuhan; ketukan tetap sampai ke menu di bawahnya. */
@Composable
private fun Lens(icons: GraphicsLayer, cellPx: Float, at: () -> Float, lift: () -> Float, modifier: Modifier) {
    val capsule = RoundedCornerShape(percent = 50)
    val bend = remember { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) LensBend() else null }
    Box(
        Modifier.offset { IntOffset((at() * cellPx).roundToInt(), 0) }.then(modifier)
            .graphicsLayer {
                val up = lift()
                scaleX = 1f + up * 0.10f
                scaleY = 1f + up * 0.34f
                translationY = -up * 9.dp.toPx()
                shadowElevation = up.coerceAtLeast(0f) * 18.dp.toPx()
                shape = capsule
                clip = false
            }
            .drawWithContent {
                drawContent()
                val up = lift().coerceIn(0f, 1f)
                val radius = CornerRadius(size.height / 2)
                val line = 1.dp.toPx()
                // Tepi kaca: terang di atas, redup di tengah, memantul lagi di bawah.
                drawRoundRect(
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.22f + up * 0.55f),
                        0.5f to Color.White.copy(alpha = 0.07f),
                        1f to Color.White.copy(alpha = 0.12f + up * 0.30f),
                    ),
                    cornerRadius = radius, style = Stroke(line * (1f + up * 0.5f)),
                )
                // Kilau melengkung di bagian atas lensa.
                if (up > 0.01f) drawArc(
                    Color.White.copy(alpha = up * 0.45f), 200f, 70f, false,
                    Offset(line * 5, line * 3), Size(size.height - line * 6, size.height - line * 6), style = Stroke(line * 2, cap = StrokeCap.Round),
                )
            },
    ) {
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    val up = lift().coerceIn(0f, 1f)
                    shape = capsule
                    clip = true
                    renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && up > 0.01f) {
                        bend?.effect(size.width, size.height, up * 5.dp.toPx())
                    } else {
                        null
                    }
                }
                .drawBehind {
                    val up = lift().coerceIn(0f, 1f)
                    drawRect(Color.White.copy(alpha = 0.11f * (1f - up)))
                    if (up > 0.01f) {
                        val solid = (up * 3f).coerceAtMost(1f)
                        drawRect(Ink.raised.copy(alpha = solid))
                        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f * solid), Color.White.copy(alpha = 0.03f * solid))))
                        val zoom = 1f + up * 0.16f
                        // Lensa sudah diregangkan dari luar; dibagi di sini supaya ikon tetap proporsional.
                        scale(zoom / (1f + up * 0.10f), zoom / (1f + up * 0.34f), center) {
                            translate(-at() * cellPx, 0f) { drawLayer(icons) }
                        }
                    }
                },
        )
    }
}

/** Pembiasan cembung di sekeliling tepi lensa (Android 13 ke atas). */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class LensBend {
    private val shader = RuntimeShader(
        """
        uniform shader content;
        uniform float2 area;
        uniform float bend;
        half4 main(float2 p) {
            float2 mid = area * 0.5;
            float r = mid.y;
            float2 q = p - mid;
            float2 a = float2(max(abs(q.x) - (mid.x - r), 0.0) * sign(q.x), q.y);
            float len = length(a);
            float edge = clamp(len / r, 0.0, 1.0);
            float2 n = len > 0.001 ? a / len : float2(0.0, 0.0);
            float2 shift = n * (edge * edge * edge * bend);
            half4 c = content.eval(p - shift);
            c.r = content.eval(p - shift * 1.05).r;
            c.b = content.eval(p - shift * 0.95).b;
            return c;
        }
        """,
    )

    fun effect(width: Float, height: Float, bend: Float): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("area", width, height)
        shader.setFloatUniform("bend", bend)
        return RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}
