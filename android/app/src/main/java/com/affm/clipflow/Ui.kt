package com.affm.clipflow

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Txt(
    text: String,
    size: Int = 15,
    weight: FontWeight = FontWeight.Normal,
    color: Color = Ink.text,
    modifier: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
) = Text(
    text = text, modifier = modifier, color = color, fontSize = size.sp, fontWeight = weight, fontFamily = Jakarta,
    maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align, lineHeight = (size * 1.35f).sp,
)

/** Tombol sedikit mengempis saat ditekan lalu memantul kembali. */
fun Modifier.bounce(touch: MutableInteractionSource): Modifier = composed {
    val pressed by touch.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.93f else 1f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "tekan")
    graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

@Composable
fun Title(text: String) = Txt(text, 26, FontWeight.ExtraBold)

@Composable
fun Section(text: String) = Txt(text, 17, FontWeight.Bold, modifier = Modifier.padding(top = 14.dp))

/** Kartu pengelompokan: datar, sudut besar, tanpa garis. */
@Composable
fun Card(modifier: Modifier = Modifier, padding: Dp = 18.dp, gap: Dp = 12.dp, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Ink.card.copy(alpha = 0.92f)).border(1.dp, Ink.line, RoundedCornerShape(18.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(padding),
        verticalArrangement = Arrangement.spacedBy(gap), content = content,
    )
}

enum class Style { PRIMARY, SECONDARY, DANGER }

@Composable
fun Btn(
    label: String,
    modifier: Modifier = Modifier,
    style: Style = Style.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val back = if (style == Style.PRIMARY) Ink.accent else Ink.raised
    val color = when (style) { Style.PRIMARY -> Color.White; Style.DANGER -> Ink.bad; else -> Ink.text }
    val touch = remember { MutableInteractionSource() }
    Row(
        modifier.bounce(touch).clip(RoundedCornerShape(13.dp)).background(back.copy(alpha = if (enabled) 1f else 0.4f)).clickable(touch, LocalIndication.current, enabled = enabled, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 20.dp),
        Arrangement.Center, Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(19.dp), color)
            Spacer(Modifier.width(9.dp))
        }
        Txt(label, 14, FontWeight.Bold, color, lines = 1)
    }
}

@Composable
fun RoundBtn(icon: ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    Box(
        modifier.size(42.dp).bounce(touch).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.08f)).clickable(touch, LocalIndication.current, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        Alignment.Center,
    ) { Icon(icon, null, Modifier.size(21.dp), if (enabled) Ink.text else Ink.muted.copy(alpha = 0.4f)) }
}

@Composable
fun <T> Chips(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = 0.05f)).padding(4.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.weight(1f).clip(CircleShape).background(if (on) Ink.accent else Color.Transparent).clickable { onSelect(value) }.heightIn(min = 40.dp),
                Alignment.Center,
            ) { Txt(label, 13, FontWeight.Bold, if (on) Color.White else Ink.text, lines = 1, align = TextAlign.Center) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThinSlider(value: Float, range: ClosedFloatingPointRange<Float>, onDone: () -> Unit = {}, onChange: (Float) -> Unit) {
    Slider(
        value, onChange, valueRange = range, onValueChangeFinished = onDone,
        thumb = { Box(Modifier.size(22.dp).clip(CircleShape).background(Color.White)) },
        track = { state ->
            val span = (state.valueRange.endInclusive - state.valueRange.start).coerceAtLeast(0.001f)
            Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Ink.raised)) {
                Box(Modifier.fillMaxWidth(((state.value - state.valueRange.start) / span).coerceIn(0f, 1f)).height(5.dp).background(Ink.accent))
            }
        },
    )
}

@Composable
fun Dialog(title: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Txt(title, 19, FontWeight.Bold) },
        text = content,
        confirmButton = { TextButton(onConfirm) { Txt(confirm, 14, FontWeight.Bold, Ink.accent) } },
        dismissButton = { TextButton(onDismiss) { Txt("Batal", 14, color = Ink.muted) } },
    )
}

fun clock(seconds: Double): String {
    val s = seconds.coerceAtLeast(0.0).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}
