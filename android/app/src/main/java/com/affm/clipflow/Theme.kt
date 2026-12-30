package com.affm.clipflow

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat

/** Warna identitas ClipFlow, sama dengan versi web. */
object Ink {
    val bg = Color(0xFF080D19)
    val card = Color(0xFF111A2E)
    val raised = Color(0xFF1C2842)
    val line = Color(0x2E94A3B8)
    val text = Color(0xFFF8FAFC)
    val muted = Color(0xFF94A3B8)
    val accent = Color(0xFF8B5CF6)
    val cyan = Color(0xFF38BDF8)
    val bad = Color(0xFFFF8FA3)
}

@OptIn(ExperimentalTextApi::class)
val Jakarta = FontFamily(
    listOf(400, 500, 600, 700, 800).map {
        Font(R.font.jakarta, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    }
)

@Composable
fun ClipFlowTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let {
            val bars = WindowCompat.getInsetsController(it, view)
            bars.isAppearanceLightStatusBars = false
            bars.isAppearanceLightNavigationBars = false
        }
    }
    val scheme = darkColorScheme(
        primary = Ink.accent, onPrimary = Color.White, background = Ink.bg, onBackground = Ink.text,
        surface = Ink.card, onSurface = Ink.text, onSurfaceVariant = Ink.muted, outline = Ink.line,
        surfaceContainer = Ink.card, surfaceContainerHigh = Ink.card, surfaceContainerHighest = Ink.raised,
    )
    val base = Typography()
    MaterialTheme(
        colorScheme = scheme,
        typography = base.copy(bodyLarge = base.bodyLarge.copy(fontFamily = Jakarta), bodyMedium = base.bodyMedium.copy(fontFamily = Jakarta), labelLarge = base.labelLarge.copy(fontFamily = Jakarta)),
        content = content,
    )
}
