package com.affm.clipflow

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Pemberitahuan versi baru: ukuran dulu, lalu satu ketukan untuk memperbarui. */
@Composable
fun UpdateSheet(model: AppViewModel) {
    val updater = model.updater
    val working = updater.installing || (updater.busy && updater.available)
    val open = updater.show && updater.available
    val permit = rememberInstallPermission(model)
    // Selama memperbarui lembar tidak bisa ditutup, supaya aplikasi tidak tertutup di tengah editan.
    BackHandler(open) { if (!working) updater.show = false }
    AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color(0xB3000000)).pointerInput(working) { detectTapGestures { if (!working) updater.show = false } })
    }
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        AnimatedVisibility(
            open,
            enter = slideInVertically(spring(dampingRatio = 0.82f, stiffness = 380f)) { it },
            exit = slideOutVertically { it },
        ) {
            val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
            Column(
                Modifier.fillMaxWidth().clip(shape).background(Ink.card).border(1.dp, Ink.line, shape)
                    .pointerInput(Unit) { detectTapGestures { } }.navigationBarsPadding().padding(horizontal = 22.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(38.dp, 4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)))
                Image(painterResource(R.drawable.clipflow_logo), null, Modifier.size(68.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Txt("ClipFlow ${updater.versionName}", 22, FontWeight.ExtraBold, align = TextAlign.Center)
                    Txt("Versi baru tersedia. Kamu di versi ${BuildConfig.VERSION_NAME}.", 13, color = Ink.muted, align = TextAlign.Center)
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ink.raised).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt("Ukuran unduhan", 14, color = Ink.muted, modifier = Modifier.weight(1f))
                    Txt(if (updater.total > 0) Updater.megabytes(updater.total) else "tidak diketahui", 17, FontWeight.ExtraBold)
                }
                if (!working) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    updater.releaseNotes.split(". ").map { it.trim().trimEnd('.') }.filter { it.isNotEmpty() }.take(5).forEach {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Ic.Check, null, Modifier.padding(top = 2.dp).size(15.dp), Ink.cyan)
                            Txt(it, 13, modifier = Modifier.weight(1f))
                        }
                    }
                }
                if (working) {
                    val part = if (updater.installing) 1f else if (updater.total > 0) (updater.done.toFloat() / updater.total).coerceIn(0f, 1f) else 0f
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Ink.raised)) {
                            Box(Modifier.fillMaxWidth(part).height(8.dp).background(Ink.accent))
                        }
                        Txt(
                            if (updater.installing) "Memperbarui. ClipFlow tertutup sebentar, lalu buka lagi dari ikonnya."
                            else "Mengunduh ${Updater.megabytes(updater.done)} dari ${Updater.megabytes(updater.total)}",
                            13, color = Ink.muted,
                        )
                    }
                } else {
                    if (updater.status.startsWith("Pembaruan gagal") || updater.status.startsWith("Unduhan gagal")) Txt(updater.status, 13, color = Ink.bad)
                    if (!updater.allowed) Txt("Pertama kali saja: aktifkan izin dari Android, lalu pembaruan lanjut sendiri.", 12, color = Ink.muted, align = TextAlign.Center)
                    else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) Txt("Android di ponselmu akan meminta satu konfirmasi.", 12, color = Ink.muted, align = TextAlign.Center)
                    Btn("Perbarui", Modifier.fillMaxWidth()) { if (updater.allowed) updater.update() else permit() }
                    Btn("Nanti saja", Modifier.fillMaxWidth(), Style.SECONDARY) { updater.show = false }
                }
            }
        }
    }
}
