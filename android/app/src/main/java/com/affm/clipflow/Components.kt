package com.affm.clipflow

import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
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
    color: Color = LocalPalette.current.text,
    modifier: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
    family: FontFamily = Jakarta,
) = Text(
    text = text, modifier = modifier, color = color, fontSize = size.sp, fontWeight = weight, fontFamily = family,
    maxLines = lines, overflow = TextOverflow.Ellipsis, textAlign = align, lineHeight = (size * 1.45f).sp,
)

@Composable
fun H1(text: String, size: Int = 26) = Txt(text, size, FontWeight.Bold, family = Grotesk)

@Composable
fun H2(text: String, modifier: Modifier = Modifier) = Txt(text, 17, FontWeight.Bold, family = Grotesk, modifier = modifier)

@Composable
fun Glass(
    modifier: Modifier = Modifier,
    radius: Dp = LocalPalette.current.radius,
    padding: Dp = 16.dp,
    gap: Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(radius)
    Column(
        modifier.fillMaxWidth().clip(shape).background(p.glass)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = if (p.dark) p.shine / 1200f else 0f), Color.Transparent)))
            .border(1.dp, p.line, shape).glow().padding(padding),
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
    val p = LocalPalette.current
    val color = when (style) { Style.PRIMARY -> p.onAccent; Style.DANGER -> p.bad; else -> p.text }
    val back = when (style) {
        Style.PRIMARY -> Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(p.accent, Color.White, 0.18f), p.accent))
        Style.DANGER -> Brush.verticalGradient(listOf(Color(0x24FF6482), Color(0x24FF6482)))
        else -> Brush.verticalGradient(listOf(p.fill, p.fill))
    }
    Row(
        modifier.clip(CircleShape).background(back, alpha = if (enabled) 1f else 0.5f)
            .then(if (style == Style.SECONDARY) Modifier.border(1.dp, p.line, CircleShape) else Modifier)
            .clickable(enabled = enabled, onClick = onClick).heightIn(min = 46.dp).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(19.dp), color)
            if (label.isNotEmpty()) Spacer(Modifier.width(8.dp))
        }
        if (label.isNotEmpty()) Txt(label, 14, FontWeight.Bold, color, lines = 1)
    }
}

@Composable
fun Link(label: String, onClick: () -> Unit) =
    Txt(label, 13, FontWeight.Bold, LocalPalette.current.ink, Modifier.clip(CircleShape).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp))

@Composable
fun IconBtn(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(19.dp), LocalPalette.current.muted)
    }
}

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    lines: Int = 1,
    keyboard: KeyboardType = KeyboardType.Text,
    visual: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val p = LocalPalette.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotEmpty()) Txt(label, 13, FontWeight.SemiBold)
        OutlinedTextField(
            value, onChange, Modifier.fillMaxWidth(),
            placeholder = { Txt(placeholder, 14, color = p.muted) },
            singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else lines + 8,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard), visualTransformation = visual,
            trailingIcon = trailing, shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = p.field, unfocusedContainerColor = p.field,
                focusedBorderColor = p.accent, unfocusedBorderColor = p.line,
            ),
        )
    }
}

/** Kontrol segmen seperti .seg di web. */
@Composable
fun <T> Seg(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(p.fill).border(1.dp, p.line, CircleShape).padding(4.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.weight(1f).clip(CircleShape).background(if (on) p.accent else Color.Transparent)
                    .clickable { onSelect(value) }.heightIn(min = 40.dp).padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) { Txt(label, 13, FontWeight.Bold, if (on) p.onAccent else p.text, align = TextAlign.Center) }
        }
    }
}

@Composable
fun Picker(value: String, options: List<String>, modifier: Modifier = Modifier, onSelect: (String) -> Unit) {
    val p = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        val shape = RoundedCornerShape(16.dp)
        Row(
            Modifier.fillMaxWidth().clip(shape).background(p.field).border(1.dp, p.line, shape)
                .clickable { open = true }.heightIn(min = 52.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(value, 14, modifier = Modifier.weight(1f))
            Icon(Ic.Left, null, Modifier.size(18.dp).rotate(90f), p.muted)
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { option -> DropdownMenuItem({ Txt(option) }, { open = false; onSelect(option) }) }
        }
    }
}

/** Slider tipis, seperti di web. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThinSlider(value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    val p = LocalPalette.current
    Slider(
        value, onChange, valueRange = range,
        thumb = { Box(Modifier.size(22.dp).shadow(4.dp, CircleShape).background(Color.White, CircleShape).border(2.dp, p.accent, CircleShape)) },
        track = { state ->
            val span = (state.valueRange.endInclusive - state.valueRange.start).coerceAtLeast(0.001f)
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(p.fill)) {
                Box(Modifier.fillMaxWidth((state.value - state.valueRange.start) / span).height(6.dp).background(p.accent))
            }
        },
    )
}

@Composable
fun GlassSlider(label: String, value: Int, range: IntRange, suffix: String = "", onChange: (Int) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Txt(label, 13, FontWeight.SemiBold)
            Txt("$value$suffix", 13, color = LocalPalette.current.muted)
        }
        ThinSlider(value.toFloat(), range.first.toFloat()..range.last.toFloat()) { onChange(it.roundToInt()) }
    }
}

@Composable
fun Pill(text: String, status: String = "") {
    val p = LocalPalette.current
    val color = when (status) { "Selesai" -> p.ok; "Dikerjakan" -> p.warn; else -> p.ink }
    Txt(text, 11, FontWeight.Bold, color, Modifier.clip(CircleShape).background(color.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 3.dp), lines = 1)
}

@Composable
fun Empty(icon: ImageVector, title: String, desc: String, action: (@Composable () -> Unit)? = null) {
    val p = LocalPalette.current
    Glass(padding = 28.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, Modifier.size(32.dp), p.ink)
            Spacer(Modifier.height(8.dp))
            Txt(title, weight = FontWeight.Bold, align = TextAlign.Center)
            Txt(desc, 13, color = p.muted, align = TextAlign.Center)
            if (action != null) {
                Spacer(Modifier.height(12.dp))
                action()
            }
        }
    }
}

@Composable
fun PageHeading(title: String, desc: String, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        H1(title)
        Txt(desc, color = LocalPalette.current.muted)
        if (action != null) {
            Spacer(Modifier.height(8.dp))
            action()
        }
    }
}
