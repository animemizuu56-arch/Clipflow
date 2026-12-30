package com.affm.clipflow

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

/** Token warna yang sama dengan styles.css. */
data class Palette(
    val dark: Boolean,
    val accent: Color,
    val accent2: Color,
    val onAccent: Color,
    val ink: Color,
    val bg: Color,
    val surface: Color,
    val text: Color,
    val muted: Color,
    val line: Color,
    val fill: Color,
    val field: Color,
    val glass: Color,
    val cyan: Color,
    val ok: Color,
    val warn: Color,
    val bad: Color,
    val radius: Dp,
    val backdrop: String,
    val blur: Int,
    val alpha: Int,
    val shine: Int,
    val motion: Boolean,
)

val LocalPalette = staticCompositionLocalOf<Palette> { error("Tema belum dipasang") }

fun parseHex(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFF8B5CF6))

private fun partner(accent: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((accent.red * 255).toInt(), (accent.green * 255).toInt(), (accent.blue * 255).toInt(), hsv)
    hsv[0] = (hsv[0] + 48f) % 360f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

@OptIn(ExperimentalTextApi::class)
private fun family(res: Int) = FontFamily(
    listOf(400, 500, 600, 700, 800).map {
        Font(res, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    }
)

val Jakarta = family(R.font.jakarta)
val Grotesk = family(R.font.grotesk)

@Composable
fun ClipFlowTheme(prefs: Prefs, content: @Composable () -> Unit) {
    val dark = when (prefs.theme) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val accent = parseHex(prefs.accent)
    val surface = if (dark) Color(0xFF111A2E) else Color.White
    val palette = Palette(
        dark = dark,
        accent = accent,
        accent2 = partner(accent),
        onAccent = if (accent.luminance() > 0.3f) Color(0xFF05070F) else Color.White,
        ink = lerp(accent, if (dark) Color.White else Color.Black, 0.38f),
        bg = if (dark) Color(0xFF080D19) else if (prefs.bg == "grid") Color.White else Color(0xFFEEF1FA),
        surface = surface,
        text = if (dark) Color(0xFFF8FAFC) else Color(0xFF10152B),
        muted = if (dark) Color(0xFF94A3B8) else Color(0xFF4C567A),
        line = if (dark) Color(0x2E94A3B8) else Color(0x21141E50),
        fill = if (dark) Color(0x1794A3B8) else Color(0x0D141E50),
        field = if (dark) Color(0x99080D19) else Color.White,
        glass = if (dark) Color.White.copy(alpha = prefs.alpha / 100f) else Color.White.copy(alpha = (0.95f - prefs.alpha / 50f).coerceIn(0.3f, 1f)),
        cyan = if (dark) Color(0xFF38BDF8) else Color(0xFF0284C7),
        ok = if (dark) Color(0xFF38BDF8) else Color(0xFF0369A1),
        warn = if (dark) Color(0xFFFBBF24) else Color(0xFF92580A),
        bad = if (dark) Color(0xFFFF8FA3) else Color(0xFFC22A4B),
        radius = prefs.radius.dp,
        backdrop = prefs.bg,
        blur = prefs.blur,
        alpha = prefs.alpha,
        shine = prefs.shine,
        motion = prefs.motion == "full",
    )
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let {
            val bars = WindowCompat.getInsetsController(it, view)
            bars.isAppearanceLightStatusBars = !dark
            bars.isAppearanceLightNavigationBars = !dark
        }
    }
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = accent, onPrimary = palette.onAccent, background = palette.bg, onBackground = palette.text,
        surface = surface, onSurface = palette.text, onSurfaceVariant = palette.muted, outline = palette.line,
        surfaceContainer = surface, surfaceContainerHigh = surface, surfaceContainerHighest = surface,
    )
    val base = Typography()
    val type = base.copy(
        bodyLarge = base.bodyLarge.copy(fontFamily = Jakarta),
        bodyMedium = base.bodyMedium.copy(fontFamily = Jakarta),
        bodySmall = base.bodySmall.copy(fontFamily = Jakarta),
        labelLarge = base.labelLarge.copy(fontFamily = Jakarta),
        titleLarge = base.titleLarge.copy(fontFamily = Grotesk),
        headlineSmall = base.headlineSmall.copy(fontFamily = Grotesk),
    )
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
