package com.affm.clipflow

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream

private val SWATCHES = listOf("#8b5cf6", "#7c5cff", "#3b82ff", "#06b6d4", "#10b981", "#f59e0b", "#f43f5e", "#ec4899")

fun LazyListScope.settings(model: AppViewModel) {
    item { ProfileCard(model) }
    item { StyleBox(model) }
    item { AccountCard(model) }
}

@Composable
private fun ProfileCard(model: AppViewModel) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val photo = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
            val options = BitmapFactory.Options().apply { inSampleSize = (minOf(bounds.outWidth, bounds.outHeight) / 192).coerceAtLeast(1) }
            val source = context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options)!! }
            val side = minOf(source.width, source.height)
            val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
            val out = ByteArrayOutputStream()
            Bitmap.createScaledBitmap(square, 192, 192, true).compress(Bitmap.CompressFormat.JPEG, 82, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }.getOrNull()
        if (photo == null) model.toast("Foto tidak bisa dibaca. Pilih file JPG atau PNG.") else model.saveProfile(photo = photo)
    }
    val image = remember(model.avatar) {
        runCatching { Base64.decode(model.avatar, Base64.DEFAULT).let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap() }.getOrNull()
    }
    Glass(padding = 20.dp, gap = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                Modifier.size(84.dp).clip(CircleShape).background(Brush.linearGradient(listOf(p.accent, p.accent2)))
                    .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                Alignment.Center,
            ) {
                if (image != null) Image(image, "Ganti foto profil", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Txt(model.displayName.take(1).uppercase(), 34, FontWeight.Bold, p.onAccent, family = Grotesk)
            }
            Column(Modifier.weight(1f)) {
                H1(model.displayName, 22)
                Txt("Ketuk foto untuk menggantinya", 12, color = p.muted)
                if (image != null) Link("Hapus foto") { model.saveProfile(photo = "") }
            }
        }
        Field(model.profileName, { model.saveProfile(name = it) }, "Nama profil", placeholder = "Tulis namamu")
        Row(Modifier.fillMaxWidth()) {
            listOf(Triple(Page.IDEAS, model.space.ideas.size, "Ide"), Triple(Page.SCRIPTS, model.space.scripts.size, "Naskah"), Triple(Page.PLANNER, model.space.events.size, "Jadwal")).forEach { (page, count, label) ->
                Column(Modifier.weight(1f).clickable { model.go(page) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Txt("$count", 26, FontWeight.Bold, family = Grotesk)
                    Txt(label, 12, FontWeight.Bold, p.muted)
                }
            }
        }
    }
}

@Composable
private fun StyleBox(model: AppViewModel) {
    val p = LocalPalette.current
    val prefs = model.prefs
    var open by rememberSaveable { mutableStateOf(false) }
    Glass(gap = 12.dp) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, Arrangement.SpaceBetween) {
            Txt("Atur gaya aplikasi", weight = FontWeight.ExtraBold)
            Txt(if (open) "−" else "+", 22, color = p.ink)
        }
        if (!open) return@Glass
        LensPlayground()
        H2("Kaca")
        val presets = listOf("Halus" to Triple(10, 4, 25), "Seimbang" to Triple(22, 7, 55), "Kuat" to Triple(36, 14, 90))
        Seg(presets.map { it.second to it.first }, Triple(prefs.blur, prefs.alpha, prefs.shine)) {
            model.setStyle(prefs.copy(blur = it.first, alpha = it.second, shine = it.third))
        }
        GlassSlider("Blur", prefs.blur, 0..40) { model.setStyle(prefs.copy(blur = it)) }
        GlassSlider("Ketebalan kaca", prefs.alpha, 2..22) { model.setStyle(prefs.copy(alpha = it)) }
        GlassSlider("Kilau", prefs.shine, 0..100) { model.setStyle(prefs.copy(shine = it)) }
        GlassSlider("Kelengkungan", prefs.radius, 8..36) { model.setStyle(prefs.copy(radius = it)) }
        H2("Warna")
        SWATCHES.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                row.forEach { hex ->
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).border(3.dp, if (hex == prefs.accent) p.text else p.surface, CircleShape)
                            .background(parseHex(hex)).clickable { model.setStyle(prefs.copy(accent = hex)) },
                    )
                }
            }
        }
        var hex by remember(prefs.accent) { mutableStateOf(prefs.accent) }
        Field(hex, {
            hex = it.take(7)
            if (Regex("^#[0-9a-fA-F]{6}$").matches(hex)) model.setStyle(prefs.copy(accent = hex.lowercase()))
        }, "Kode HEX")
        H2("Tema dan latar")
        Txt("Tema", 12, color = p.muted)
        Seg(listOf("dark" to "Gelap", "light" to "Terang", "system" to "Sistem"), prefs.theme) { model.setStyle(prefs.copy(theme = it)) }
        Txt("Latar", 12, color = p.muted)
        Seg(listOf("aurora" to "Aurora", "grid" to "Grid", "solid" to "Polos"), prefs.bg) { model.setStyle(prefs.copy(bg = it)) }
        Txt("Animasi", 12, color = p.muted)
        Seg(listOf("full" to "Penuh", "reduced" to "Minimal"), prefs.motion) { model.setStyle(prefs.copy(motion = it)) }
        Txt("Label menu bawah", 12, color = p.muted)
        Seg(listOf("show" to "Tampil", "hide" to "Sembunyi"), prefs.labels) { model.setStyle(prefs.copy(labels = it)) }
        Btn("Kembalikan ke bawaan", Modifier.fillMaxWidth(), Style.SECONDARY) { model.setStyle(Prefs()) }
    }
}

@Composable
private fun AccountCard(model: AppViewModel) {
    val p = LocalPalette.current
    val context = LocalContext.current
    var ask by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val ok = runCatching { context.contentResolver.openOutputStream(uri)!!.use { it.write(model.space.toJson().toString(2).toByteArray()) } }.isSuccess
            model.toast(if (ok) "Data diekspor." else "Ekspor gagal.")
        }
    }
    @Composable
    fun row(title: String, desc: String, action: @Composable () -> Unit) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Txt(title, weight = FontWeight.Bold)
            Txt(desc, 13, color = p.muted)
            action()
        }
    }
    Glass(gap = 18.dp) {
        row("Akun", if (model.guest) "Mode tamu · data hanya di perangkat" else model.email) {
            Btn(if (model.guest) "Keluar dari mode tamu" else "Keluar", style = Style.SECONDARY) { model.logout() }
        }
        row("Ekspor data", "Unduh salinan semua datamu.") { Btn("Ekspor", style = Style.SECONDARY) { export.launch("clipflow-backup.json") } }
        row("Bersihkan perangkat", "Hapus salinan di perangkat ini. Data yang sudah tersinkron tetap ada di akun.") {
            Btn("Bersihkan", style = Style.DANGER) { ask = true }
        }
        row("Pembaruan", model.updater.status.ifBlank { "Versi ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})" }) {
            UpdateButton(model)
        }
    }
    if (ask) Confirm("Bersihkan perangkat?", "Hapus salinan data ClipFlow di perangkat ini?", "Bersihkan", { ask = false }) {
        ask = false
        model.clearDevice()
    }
}
