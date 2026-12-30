package com.affm.clipflow

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Rekam isi ke layer supaya lapisan kaca di atasnya bisa memburamkannya. */
fun Modifier.backdropSource(layer: GraphicsLayer): Modifier = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

/** Kaca melayang: isi di belakangnya diburamkan (Android 12+), di bawahnya warna tipis. */
fun Modifier.frosted(source: GraphicsLayer, radius: Dp): Modifier = composed {
    val p = LocalPalette.current
    val blurred = rememberGraphicsLayer()
    var position by remember { mutableStateOf(Offset.Zero) }
    val shape = RoundedCornerShape(radius)
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && p.blur > 0
    onGloballyPositioned { position = it.positionInRoot() }
        .clip(shape)
        .drawBehind {
            if (canBlur) {
                val px = p.blur.dp.toPx() / 2
                blurred.renderEffect = BlurEffect(px, px, TileMode.Clamp)
                blurred.record(IntSize(size.width.toInt(), size.height.toInt())) {
                    drawRect(p.bg)
                    translate(-position.x, -position.y) { drawLayer(source) }
                }
                drawLayer(blurred)
            }
            drawRect(p.surface.copy(alpha = if (canBlur) 0.55f + p.alpha / 100f else 0.96f))
        }
        .border(1.dp, if (p.dark) Color.White.copy(alpha = 0.1f + p.shine / 400f) else p.line, shape)
}

/** Kilau kaca yang mengikuti jari, tanpa mengambil sentuhan dari tombol. */
fun Modifier.glow(): Modifier = composed {
    val p = LocalPalette.current
    var at by remember { mutableStateOf(Offset.Unspecified) }
    val strength = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            at = down.position
            scope.launch { strength.animateTo(1f) }
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.firstOrNull()?.let { at = it.position }
            } while (event.changes.any { it.pressed })
            scope.launch { strength.animateTo(0f) }
        }
    }.drawBehind {
        if (strength.value > 0.01f && at != Offset.Unspecified) {
            val color = p.accent.copy(alpha = p.shine / 100f * 0.35f * strength.value)
            drawRect(Brush.radialGradient(listOf(color, Color.Transparent), at, 240.dp.toPx()))
        }
    }
}

/** Menu bawah dengan penanda cair: bisa diketuk atau digeser. */
@Composable
fun LiquidTabBar(
    tabs: List<Pair<ImageVector, String>>,
    selected: Int,
    labels: Boolean,
    backdrop: GraphicsLayer,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    val p = LocalPalette.current
    val position = remember { Animatable(selected.toFloat()) }
    val press = remember { Animatable(0f) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val calm = !p.motion
    LaunchedEffect(selected, drag, calm) {
        val goal = drag ?: selected.toFloat()
        if (calm) position.snapTo(goal) else position.animateTo(goal, spring(dampingRatio = 0.7f, stiffness = 320f))
    }
    LaunchedEffect(drag != null) { press.animateTo(if (drag != null) 1f else 0f) }

    BoxWithConstraints(modifier.fillMaxWidth().height(68.dp).frosted(backdrop, 34.dp).padding(6.dp)) {
        val cell = maxWidth / tabs.size
        val cellPx = with(LocalDensity.current) { cell.toPx() }
        Box(
            Modifier.offset { IntOffset((position.value * cellPx).roundToInt(), 0) }.width(cell).fillMaxHeight()
                .graphicsLayer {
                    // Meregang saat bergerak cepat, seperti tetesan.
                    val stretch = min(0.35f, abs(position.velocity) * 0.05f)
                    scaleX = 1f + stretch + press.value * 0.08f
                    scaleY = 1f - stretch * 0.45f + press.value * 0.12f
                }
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (p.dark) 0.2f else 0.7f), p.accent.copy(alpha = 0.24f))))
                .border(1.dp, p.accent.copy(alpha = 0.4f), RoundedCornerShape(28.dp)),
        )
        Row(
            Modifier.fillMaxSize().pointerInput(tabs.size) {
                fun at(x: Float) = (x / (size.width / tabs.size.toFloat()) - 0.5f).coerceIn(0f, tabs.size - 1f)
                detectDragGestures(
                    onDragStart = { drag = at(it.x) },
                    onDrag = { change, _ -> change.consume(); drag = at(change.position.x) },
                    onDragEnd = { drag?.let { onSelect(it.roundToInt()) }; drag = null },
                    onDragCancel = { drag = null },
                )
            },
        ) {
            tabs.forEachIndexed { index, (icon, label) ->
                val on = index == selected
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(28.dp)).clickable { onSelect(index) }
                        .semantics { contentDescription = label },
                    Arrangement.Center, Alignment.CenterHorizontally,
                ) {
                    Icon(
                        icon, null,
                        Modifier.size(20.dp).graphicsLayer {
                            if (on) { scaleX = 1.12f; scaleY = 1.12f }
                        },
                        if (on) p.ink else p.muted,
                    )
                    if (labels) Txt(label, 11, FontWeight.SemiBold, if (on) p.text else p.muted, lines = 1)
                }
            }
        }
    }
}

@RequiresApi(33)
private const val LENS_SHADER = """
uniform shader content;
uniform float2 size;
half4 main(float2 p) {
    float2 c = size * 0.5;
    float2 d = (p - c) / c;
    float edge = clamp(dot(d * d * d * d, float2(1.0)), 0.0, 1.0);
    float2 q = c + (p - c) * (0.86 - 0.22 * edge);
    return content.eval(q);
}
"""

@RequiresApi(31)
private fun lensEffect(size: IntSize, blur: Float): RenderEffect {
    val soft = if (blur > 0.5f) RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP) else null
    if (Build.VERSION.SDK_INT >= 33) {
        val shader = RuntimeShader(LENS_SHADER)
        shader.setFloatUniform("size", size.width.toFloat(), size.height.toFloat())
        val bend = RenderEffect.createRuntimeShaderEffect(shader, "content")
        return if (soft == null) bend else RenderEffect.createChainEffect(bend, soft)
    }
    return soft ?: RenderEffect.createOffsetEffect(0f, 0f)
}

/** Lensa mainan seperti di web: geser, lempar, memantul, dan membiaskan latar. */
@Composable
fun LensPlayground() {
    val p = LocalPalette.current
    val source = rememberGraphicsLayer()
    val lensLayer = rememberGraphicsLayer()
    val x = remember { Animatable(0f) }
    val y = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var held by remember { mutableStateOf(false) }
    var speedX by remember { mutableFloatStateOf(0f) }
    var speedY by remember { mutableFloatStateOf(0f) }
    val shape = RoundedCornerShape(p.radius)

    BoxWithConstraints(Modifier.fillMaxWidth().height(210.dp).clip(shape).background(p.bg).border(1.dp, p.line, shape)) {
        val width = with(density) { maxWidth.toPx() }
        val lensSize = with(density) { IntSize(144.dp.roundToPx(), 108.dp.roundToPx()) }
        val height = with(density) { 210.dp.toPx() }
        val limitX = (width - lensSize.width) / 2
        val limitY = (height - lensSize.height) / 2
        Box(Modifier.fillMaxSize().backdropSource(source), Alignment.Center) {
            Box(Modifier.fillMaxSize().drawBehind {
                fun ball(colors: List<Color>, center: Offset, r: Float) =
                    drawCircle(Brush.linearGradient(colors, center - Offset(r, r), center + Offset(r, r)), r, center)
                ball(listOf(p.accent, p.accent2), Offset(size.width * 0.06f + 65.dp.toPx(), 45.dp.toPx()), 65.dp.toPx())
                ball(listOf(Color(0xFFFF7AB6), p.accent), Offset(size.width * 0.92f - 65.dp.toPx(), 155.dp.toPx()), 65.dp.toPx())
                ball(listOf(Color(0xFF22D3EE), Color(0xFF22D3EE)), Offset(size.width * 0.26f + 35.dp.toPx(), 175.dp.toPx()), 35.dp.toPx())
            })
            Txt("ClipFlow", 46, FontWeight.Bold, family = Grotesk)
        }
        Box(
            Modifier.align(Alignment.Center)
                .offset { IntOffset(x.value.roundToInt(), y.value.roundToInt()) }
                .size(144.dp, 108.dp)
                .graphicsLayer {
                    val sx = min(0.22f, abs(if (held) speedX else x.velocity) / 9000f)
                    val sy = min(0.22f, abs(if (held) speedY else y.velocity) / 9000f)
                    scaleX = 1f + sx - sy * 0.6f
                    scaleY = 1f + sy - sx * 0.6f
                }
                .clip(shape)
                .drawBehind {
                    if (Build.VERSION.SDK_INT >= 31) {
                        lensLayer.renderEffect = lensEffect(lensSize, p.blur * 0.18f * density.density).asComposeRenderEffect()
                        lensLayer.record(lensSize) {
                            drawRect(p.bg)
                            translate(-(limitX + x.value), -(limitY + y.value)) { drawLayer(source) }
                        }
                        drawLayer(lensLayer)
                    }
                    drawRect(Color.White.copy(alpha = 0.04f + p.alpha / 100f * 0.6f))
                    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = p.shine / 160f), Color.Transparent), 0f, size.height * 0.35f))
                }
                .border(1.5.dp, Color.White.copy(alpha = 0.7f), shape)
                .semantics { contentDescription = "Lensa kaca, geser" }
                .pointerInput(limitX, limitY) {
                    val tracker = VelocityTracker()
                    var px = 0f
                    var py = 0f
                    var total = Offset.Zero
                    detectDragGestures(
                        onDragStart = {
                            held = true
                            px = x.value
                            py = y.value
                            total = Offset.Zero
                            tracker.resetTracking()
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            px = (px + amount.x).coerceIn(-limitX, limitX)
                            py = (py + amount.y).coerceIn(-limitY, limitY)
                            total += amount
                            tracker.addPosition(change.uptimeMillis, total)
                            val v = tracker.calculateVelocity()
                            speedX = v.x
                            speedY = v.y
                            scope.launch { x.snapTo(px); y.snapTo(py) }
                        },
                        onDragEnd = {
                            held = false
                            val v = tracker.calculateVelocity()
                            val bouncy = spring<Float>(dampingRatio = 0.45f, stiffness = 180f)
                            scope.launch { x.animateTo((px + v.x * 0.12f).coerceIn(-limitX, limitX), bouncy, v.x) }
                            scope.launch { y.animateTo((py + v.y * 0.12f).coerceIn(-limitY, limitY), bouncy, v.y) }
                        },
                        onDragCancel = { held = false },
                    )
                },
            Alignment.BottomCenter,
        ) { Txt("Geser aku", 12, FontWeight.ExtraBold, modifier = Modifier.padding(bottom = 12.dp)) }
    }
}
