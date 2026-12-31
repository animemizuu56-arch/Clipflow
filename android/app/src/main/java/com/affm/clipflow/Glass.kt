package com.affm.clipflow

import android.os.Build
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
import kotlin.math.min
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

/** Menu pil: ketuk atau geser; penandanya meregang saat bergerak. */
@Composable
fun TabPill(tabs: List<Pair<ImageVector, String>>, selected: Int, source: GraphicsLayer, glass: Boolean, modifier: Modifier, onSelect: (Int) -> Unit) {
    val position = remember { Animatable(selected.toFloat()) }
    var drag by remember { mutableStateOf<Float?>(null) }
    // Selama jari bergerak, indikator mengikuti koordinat sentuh secara langsung.
    // Spring hanya berjalan setelah gesture selesai atau pilihan berubah.
    LaunchedEffect(selected) {
        if (drag == null) position.animateTo(selected.toFloat(), spring(dampingRatio = 0.86f, stiffness = 520f))
    }

    // Kaca bisa dimainkan: cahaya mengikuti jari dan seluruh panel sedikit mengembang saat disentuh.
    var finger by remember { mutableStateOf<Offset?>(null) }
    val press = animateFloatAsState(if (finger != null) 1f else 0f, spring(dampingRatio = 0.82f, stiffness = 520f), label = "sentuh")
    BoxWithConstraints(
        modifier.height(66.dp)
            .graphicsLayer {
                scaleX = 1f + press.value * 0.012f
                scaleY = 1f + press.value * 0.018f
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        finger = event.changes.firstOrNull { it.pressed }?.position
                    }
                }
            }
            .frosted(source, glass)
            .drawBehind {
                finger?.let { drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent), it, size.height), size.height, it) }
            }
            .padding(5.dp),
    ) {
        val cell = maxWidth / tabs.size
        val cellPx = with(LocalDensity.current) { cell.toPx() }
        Box(
            Modifier.offset { IntOffset(((drag ?: position.value) * cellPx).roundToInt(), 0) }.width(cell).fillMaxHeight()
                .graphicsLayer {
                    val stretch = if (drag == null) min(0.12f, abs(position.velocity) * 0.025f) else 0f
                    scaleX = 1f + stretch
                    scaleY = 1f - stretch * 0.4f
                }
                .clip(RoundedCornerShape(17.dp)).background(Brush.linearGradient(listOf(Ink.accent.copy(alpha = 0.34f), Ink.cyan.copy(alpha = 0.18f))))
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(17.dp)),
        )
        Row(
            Modifier.fillMaxSize().pointerInput(tabs.size) {
                fun at(x: Float) = (x / (size.width / tabs.size.toFloat()) - 0.5f).coerceIn(0f, tabs.size - 1f)
                detectHorizontalDragGestures(
                    onDragStart = { drag = at(it.x) },
                    onHorizontalDrag = { change, _ -> change.consume(); drag = at(change.position.x) },
                    onDragEnd = {
                        val destination = drag?.roundToInt()?.coerceIn(0, tabs.lastIndex)
                        drag = null
                        if (destination != null) onSelect(destination)
                    },
                    onDragCancel = { drag = null },
                )
            },
        ) {
            tabs.forEachIndexed { index, (icon, label) ->
                val color = if (index == selected) Ink.text else Ink.muted
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(17.dp)).clickable { onSelect(index) }.semantics { contentDescription = label },
                    Arrangement.Center, Alignment.CenterHorizontally,
                ) {
                    Icon(icon, null, Modifier.size(21.dp), color)
                    Txt(label, 11, FontWeight.Bold, color, lines = 1)
                }
            }
        }
    }
}
