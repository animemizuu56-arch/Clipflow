package com.affm.clipflow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.imeNestedScroll
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import kotlinx.coroutines.launch

private val Violet = Color(0xFF8B5CF6)
private val Cyan = Color(0xFF38BDF8)

private data class ClipPalette(
    val bg: Color, val surface: Color, val text: Color, val muted: Color,
    val line: Color, val fill: Color, val accent: Color, val cyan: Color
)

private fun palette(dark: Boolean) = if (dark) ClipPalette(
    Color(0xFF080D19), Color(0xFF111A2E), Color(0xFFF8FAFC), Color(0xFF94A3B8),
    Color.White.copy(alpha = .14f), Color.White.copy(alpha = .07f), Violet, Cyan
) else ClipPalette(
    Color(0xFFEEF1FA), Color(0xFFFFFFFF), Color(0xFF10152B), Color(0xFF64708F),
    Color(0xFF18234A).copy(alpha = .12f), Color(0xFF18234A).copy(alpha = .045f),
    Violet, Color(0xFF0284C7)
)

private fun normalizeSupabaseUrl(value: String): String {
    val url = value.trim().trimEnd('/')
    val host = url.removePrefix("https://").removePrefix("http://").substringBefore('/')
    return if (host.isNotBlank() && !host.contains('.')) "https://$host.supabase.co" else url
}

private val supabaseClient by lazy {
    if (BuildConfig.SUPABASE_URL.isBlank() || BuildConfig.SUPABASE_PUBLISHABLE_KEY.isBlank()) null
    else createSupabaseClient(
        supabaseUrl = normalizeSupabaseUrl(BuildConfig.SUPABASE_URL),
        supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    ) { install(Auth) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { ClipFlowApp() } }
    }
}

@Composable
private fun ClipFlowApp() {
    var signedIn by remember { mutableStateOf(true) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isSignUp by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var dark by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val p = palette(dark)

    Box(Modifier.fillMaxSize().background(p.bg)) {
        Box(Modifier.align(Alignment.TopStart).size(270.dp).background(
            Brush.radialGradient(listOf(p.accent.copy(alpha = if (dark) .20f else .13f), Color.Transparent))
        ))
        Box(Modifier.align(Alignment.BottomEnd).size(260.dp).background(
            Brush.radialGradient(listOf(p.cyan.copy(alpha = if (dark) .15f else .10f), Color.Transparent))
        ))
        if (!signedIn) {
            AuthScreen(
                p, email, password, isSignUp, busy, message,
                onEmail = { email = it }, onPassword = { password = it },
                onToggle = { isSignUp = !isSignUp; message = null },
                onSubmit = {
                    val client = supabaseClient
                    if (client == null) message = "Koneksi Supabase belum disetel."
                    else if (email.isBlank() || password.length < 8) message = "Masukkan email dan kata sandi minimal 8 karakter."
                    else scope.launch {
                        busy = true; message = null
                        try {
                            if (isSignUp) {
                                client.auth.signUpWith(Email) {
                                    this.email = email.trim()
                                    this.password = password
                                }
                                message = "Akun dibuat. Periksa email untuk konfirmasi, lalu masuk."
                            } else {
                                client.auth.signInWith(Email) {
                                    this.email = email.trim()
                                    this.password = password
                                }
                                signedIn = true
                            }
                        } catch (error: Exception) {
                            message = when (error.message) {
                                "Invalid login credentials" -> "Email atau kata sandi salah."
                                "Email not confirmed" -> "Email belum dikonfirmasi. Periksa kotak masuk."
                                else -> error.message ?: "Tidak dapat terhubung. Coba lagi."
                            }
                        } finally { busy = false }
                    }
                }
            )
        } else {
            MainDashboard(
                p = p,
                email = email,
                dark = dark,
                onTheme = { dark = !dark },
                onSignOut = {
                    scope.launch {
                        runCatching { supabaseClient?.auth?.signOut() }
                        signedIn = false
                        password = ""
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthScreen(
    p: ClipPalette, email: String, password: String, isSignUp: Boolean, busy: Boolean,
    message: String?, onEmail: (String) -> Unit, onPassword: (String) -> Unit,
    onToggle: () -> Unit, onSubmit: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().imeNestedScroll().imePadding()
            .padding(horizontal = 20.dp)
            .padding(WindowInsets.navigationBars.asPaddingValues()),
        contentPadding = PaddingValues(top = 42.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.Top
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandMark(p)
                Spacer(Modifier.weight(1f))
                Text("CREATOR WORKSPACE", color = p.muted, fontSize = 9.sp, letterSpacing = 1.4.sp)
            }
            Spacer(Modifier.height(34.dp))
            Text("Dari ide sampai tayang,\nsatu alur.", color = p.text, fontSize = 32.sp,
                lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(10.dp))
            Text("Simpan ide, tulis naskah, atur jadwal, dan catat hasil video pendekmu.",
                color = p.muted, fontSize = 14.sp, lineHeight = 21.sp)
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AuthMiniCard(p, Icons.Rounded.Lightbulb, "Ide", "Tangkap sebelum lupa", Modifier.weight(1f), -5f)
                AuthMiniCard(p, Icons.Rounded.Description, "Naskah", "Hook, isi, penutup", Modifier.weight(1f), 0f)
                AuthMiniCard(p, Icons.Rounded.CalendarMonth, "Jadwal", "Tahu kapan tayang", Modifier.weight(1f), 5f)
            }
            Spacer(Modifier.height(24.dp))
            GlassCard(p, padding = 22.dp) {
                Text(if (isSignUp) "Buat akun gratis" else "Selamat datang kembali",
                    color = p.text, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text(if (isSignUp) "Ide dan naskahmu tersimpan di akun." else "Masuk untuk melanjutkan kontenmu.",
                    color = p.muted, fontSize = 13.sp)
                Spacer(Modifier.height(18.dp))
                FieldLabel(p, "EMAIL")
                OutlinedTextField(
                    value = email, onValueChange = onEmail, modifier = Modifier.fillMaxWidth(),
                    singleLine = true, placeholder = { Text("nama@email.com") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    shape = RoundedCornerShape(16.dp)
                )
                Spacer(Modifier.height(12.dp))
                FieldLabel(p, "KATA SANDI")
                OutlinedTextField(
                    value = password, onValueChange = onPassword, modifier = Modifier.fillMaxWidth(),
                    singleLine = true, placeholder = { Text("Minimal 8 karakter") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    shape = RoundedCornerShape(16.dp)
                )
                if (message != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(message, color = p.accent, fontSize = 12.sp, lineHeight = 18.sp)
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onSubmit, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent)
                ) {
                    Text(if (busy) "Memproses..." else if (isSignUp) "Buat akun" else "Masuk", fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onToggle, modifier = Modifier.fillMaxWidth()) {
                    Text(if (isSignUp) "Sudah punya akun? Masuk" else "Belum punya akun? Daftar", color = p.accent)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("ClipFlow  •  by AFFM Studio", color = p.muted, fontSize = 11.sp,
                modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable
private fun AuthMiniCard(p: ClipPalette, icon: ImageVector, title: String, subtitle: String, modifier: Modifier, tilt: Float) {
    Column(
        modifier = modifier.height(118.dp).clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(p.accent.copy(alpha = .16f), p.surface.copy(alpha = .94f))))
            .border(1.dp, p.line, RoundedCornerShape(20.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Icon(icon, null, tint = p.accent, modifier = Modifier.size(21.dp))
        Column {
            Text(title, color = p.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = p.muted, fontSize = 9.sp, lineHeight = 12.sp)
        }
    }
}

@Composable
private fun MainDashboard(
    p: ClipPalette, email: String, dark: Boolean, onTheme: () -> Unit, onSignOut: () -> Unit
) {
    var selected by remember { mutableStateOf("Beranda") }
    var showMore by remember { mutableStateOf(false) }
    val tabs = listOf(
        NavItem("Beranda", Icons.Rounded.Home),
        NavItem("Ide", Icons.Rounded.Lightbulb),
        NavItem("Naskah", Icons.Rounded.Description),
        NavItem("Jadwal", Icons.Rounded.CalendarMonth)
    )
    Column(Modifier.fillMaxSize().padding(WindowInsets.navigationBars.asPaddingValues())) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 13.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(p.surface.copy(alpha = if (dark) .78f else .90f))
                .border(1.dp, p.line, RoundedCornerShape(999.dp))
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = R.drawable.clipflow_logo),
                contentDescription = "Logo ClipFlow",
                modifier = Modifier.size(38.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("ClipFlow", color = p.text, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text("CREATOR WORKSPACE", color = p.muted, fontSize = 8.sp, letterSpacing = 1.8.sp)
            }
            Text("WORKSPACE", color = p.cyan, fontSize = 9.sp, letterSpacing = 1.1.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.size(36.dp).clip(CircleShape)
                    .background(Brush.linearGradient(listOf(p.accent, p.cyan)))
                    .clickable { selected = "Profil"; showMore = false },
                contentAlignment = Alignment.Center
            ) { Text(email.take(1).uppercase().ifBlank { "C" }, color = Color.White, fontWeight = FontWeight.Bold) }
        }
        AnimatedContent(
            targetState = selected,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "clipflow-page",
            modifier = Modifier.weight(1f)
        ) { page ->
            when (page) {
                "Beranda" -> DashboardContent(p, onSelect = { selected = it; showMore = false })
                "Ide" -> FeaturePage(p, "Idea Studio", "Catat dulu, kembangkan nanti.", Icons.Rounded.Lightbulb,
                    listOf("Catat ide konten", "Kelompokkan berdasarkan platform", "Pantau status ide"))
                "Naskah" -> FeaturePage(p, "Script Studio", "Susun hook, isi, dan penutup.", Icons.Rounded.Description,
                    listOf("Tulis naskah baru", "Susun hook dan isi", "Simpan draft naskah"))
                "Jadwal" -> FeaturePage(p, "Content Planner", "Atur kapan videomu tayang.", Icons.Rounded.CalendarMonth,
                    listOf("Kalender konten", "Jadwal publikasi", "Daftar agenda"))
                "Koleksi" -> FeaturePage(p, "Content Library", "Semua ide dan naskahmu.", Icons.Rounded.FolderOpen,
                    listOf("Ide tersimpan", "Naskah tersimpan", "Cari konten"))
                "Auto Editor" -> FeaturePage(p, "Auto Video Editor", "Ruang kerja untuk mengolah video.", Icons.Rounded.Movie,
                    listOf("Potong jeda", "Preset video", "Ekspor MP4"))
                "Performa" -> FeaturePage(p, "Analytics", "Catat hasil dan pantau perkembangan.", Icons.Rounded.Analytics,
                    listOf("Tayangan", "Suka dan komentar", "Riwayat performa"))
                else -> ProfilePage(p, email, dark, onTheme, onSignOut)
            }
        }
        if (showMore) {
            GlassCard(p, Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), 14.dp) {
                Text("RUANG KERJA LAINNYA", color = p.muted, fontSize = 10.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                listOf(
                    Triple("Koleksi", Icons.Rounded.FolderOpen, "Semua konten tersimpan"),
                    Triple("Auto Editor", Icons.Rounded.Movie, "Olah video pendek"),
                    Triple("Performa", Icons.Rounded.Analytics, "Ringkasan hasil konten"),
                    Triple("Profil", Icons.Rounded.Settings, "Akun dan tampilan")
                ).forEach { item ->
                    MenuRow(p, item.second, item.first, item.third) { selected = item.first; showMore = false }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(32.dp))
                .background(p.surface.copy(alpha = if (dark) .88f else .92f))
                .border(1.dp, p.line, RoundedCornerShape(32.dp))
                .padding(5.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            tabs.forEach { item ->
                DockItem(p, item, selected == item.title, Modifier.weight(1f)) {
                    selected = item.title; showMore = false
                }
            }
            DockItem(p, NavItem("Lainnya", Icons.Rounded.MoreHoriz), showMore, Modifier.weight(1f)) {
                showMore = !showMore
            }
        }
    }
}

@Composable
private fun DashboardContent(p: ClipPalette, onSelect: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 13.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            GlassCard(p, padding = 22.dp) {
                Text("WORKSPACE", color = p.accent, fontSize = 10.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Text("Mau bikin video apa hari ini?", color = p.text, fontSize = 25.sp,
                    lineHeight = 31.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(8.dp))
                Text("Satu tempat untuk merencanakan, menulis, dan mengelola konten.",
                    color = p.muted, fontSize = 13.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(17.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Button(onClick = { onSelect("Ide") }, shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = p.accent)) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp)); Text("Catat ide")
                    }
                    Button(onClick = { onSelect("Naskah") }, shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = p.fill, contentColor = p.text)) {
                        Text("Tulis naskah")
                    }
                }
            }
        }
        item {
            Text("RINGKASAN", color = p.muted, fontSize = 10.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                StatCard(p, "0", "Ide", Icons.Rounded.Lightbulb, Modifier.weight(1f))
                StatCard(p, "0", "Naskah", Icons.Rounded.Description, Modifier.weight(1f))
            }
            Spacer(Modifier.height(9.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                StatCard(p, "0", "Terjadwal", Icons.Rounded.CalendarMonth, Modifier.weight(1f))
                StatCard(p, "0", "Selesai", Icons.Rounded.CheckCircle, Modifier.weight(1f))
            }
        }
        item {
            GlassCard(p, padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Terakhir dikerjakan", color = p.text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Ide dan naskah terbaru akan muncul di sini.", color = p.muted, fontSize = 12.sp)
                    }
                    Text("Lihat semua", color = p.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = p.accent, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Workspace kamu masih kosong.", color = p.muted, fontSize = 12.sp)
                }
            }
        }
        item {
            Text("RUANG KERJA", color = p.muted, fontSize = 10.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
            FeatureRow(p, "Idea Studio", "Catat dan kembangkan ide", Icons.Rounded.Lightbulb) { onSelect("Ide") }
            Spacer(Modifier.height(9.dp))
            FeatureRow(p, "Script Studio", "Tulis naskah konten", Icons.Rounded.Description) { onSelect("Naskah") }
            Spacer(Modifier.height(9.dp))
            FeatureRow(p, "Content Planner", "Atur jadwal konten", Icons.Rounded.CalendarMonth) { onSelect("Jadwal") }
            Spacer(Modifier.height(9.dp))
            FeatureRow(p, "Content Library", "Kelola proyek dan aset", Icons.Rounded.FolderOpen) { onSelect("Koleksi") }
            Spacer(Modifier.height(9.dp))
            FeatureRow(p, "Analytics", "Pantau performa konten", Icons.Rounded.Analytics) { onSelect("Performa") }
        }
    }
}

@Composable
private fun FeaturePage(p: ClipPalette, title: String, subtitle: String, icon: ImageVector, rows: List<String>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard(p, padding = 22.dp) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp))
                    .background(p.accent.copy(alpha = .13f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = p.accent, modifier = Modifier.size(25.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(title, color = p.text, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(5.dp))
                Text(subtitle, color = p.muted, fontSize = 13.sp)
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = p.muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("RUANG KERJA", color = p.muted, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
            }
        }
        items(rows.size) { index ->
            GlassCard(p, padding = 17.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = p.cyan, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(11.dp))
                    Text(rows[index], color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Rounded.ChevronRight, null, tint = p.muted, modifier = Modifier.size(18.dp))
                }
            }
        }
        item {
            GlassCard(p, padding = 16.dp) {
                Text("Tampilan native mengikuti workspace ClipFlow web. Fitur halaman ini akan disambungkan bertahap.",
                    color = p.muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
    }
}

@Composable
private fun ProfilePage(p: ClipPalette, email: String, dark: Boolean, onTheme: () -> Unit, onSignOut: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard(p, padding = 20.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(62.dp).clip(CircleShape)
                        .background(Brush.linearGradient(listOf(p.accent, p.cyan))),
                        contentAlignment = Alignment.Center) {
                        Text(email.take(1).uppercase().ifBlank { "C" }, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("Profil kreator", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(email, color = p.muted, fontSize = 12.sp)
                    }
                }
            }
        }
        item {
            GlassCard(p, padding = 18.dp) {
                Text("TAMPILAN", color = p.muted, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                Text(if (dark) "Mode gelap" else "Mode terang", color = p.text, fontWeight = FontWeight.SemiBold)
                Text("Ubah suasana workspace ClipFlow.", color = p.muted, fontSize = 12.sp)
                Spacer(Modifier.height(12.dp))
                Button(onClick = onTheme, shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent)) {
                    Text(if (dark) "Gunakan mode terang" else "Gunakan mode gelap")
                }
            }
        }
        item {
            GlassCard(p, padding = 18.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.TrendingUp, null, tint = p.cyan)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("ClipFlow by AFFM Studio", color = p.text, fontWeight = FontWeight.Bold)
                        Text("Creator workspace", color = p.muted, fontSize = 12.sp)
                    }
                }
            }
        }
        item {
            GlassCard(p, padding = 18.dp) {
                Text("MODE TAMU", color = p.accent, fontSize = 10.sp,
                    letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(7.dp))
                Text("Kamu bisa memakai ClipFlow tanpa membuat akun atau memasukkan data pribadi.",
                    color = p.text, fontSize = 13.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(8.dp))
                Text("Login dengan Google akan tersedia sebagai pilihan, bukan kewajiban.",
                    color = p.muted, fontSize = 12.sp, lineHeight = 18.sp)
            }
        }
    }
}

@Composable
private fun FeatureRow(p: ClipPalette, title: String, detail: String, icon: ImageVector, onClick: () -> Unit) {
    GlassCard(p, modifier = Modifier.clickable(onClick = onClick), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(43.dp).clip(RoundedCornerShape(15.dp))
                .background(Brush.linearGradient(listOf(p.accent.copy(alpha = .18f), p.cyan.copy(alpha = .12f)))),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = p.accent, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(detail, color = p.muted, fontSize = 11.sp)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = p.muted)
        }
    }
}

@Composable
private fun StatCard(p: ClipPalette, value: String, label: String, icon: ImageVector, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(21.dp))
        .background(p.surface.copy(alpha = .82f)).border(1.dp, p.line, RoundedCornerShape(21.dp))
        .padding(15.dp)) {
        Icon(icon, null, tint = p.accent, modifier = Modifier.size(21.dp))
        Spacer(Modifier.height(11.dp))
        Text(value, color = p.text, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = p.muted, fontSize = 12.sp)
    }
}

@Composable
private fun MenuRow(p: ClipPalette, icon: ImageVector, title: String, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = p.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(detail, color = p.muted, fontSize = 11.sp)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = p.muted, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun DockItem(p: ClipPalette, item: NavItem, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier.clip(RoundedCornerShape(26.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(item.icon, null, tint = if (active) p.accent else p.muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(item.title, color = if (active) p.text else p.muted, fontSize = 9.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
    }
}

@Composable
private fun GlassCard(p: ClipPalette, modifier: Modifier = Modifier, padding: androidx.compose.ui.unit.Dp = 18.dp,
                      content: @Composable () -> Unit) {
    Column(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(25.dp))
            .background(Brush.linearGradient(listOf(
                p.surface.copy(alpha = .94f), p.surface.copy(alpha = .74f)
            )))
            .border(1.dp, p.line, RoundedCornerShape(25.dp))
            .padding(padding)
    ) { content() }
}

@Composable
private fun BrandMark(p: ClipPalette) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(id = R.drawable.clipflow_logo),
            contentDescription = "Logo ClipFlow",
            modifier = Modifier.size(42.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text("ClipFlow", color = p.text, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
            Text("BY AFFM STUDIO", color = p.muted, fontSize = 8.sp, letterSpacing = 1.7.sp)
        }
    }
}

@Composable
private fun FieldLabel(p: ClipPalette, text: String) {
    Text(text, color = p.muted, fontSize = 10.sp, letterSpacing = 1.3.sp, fontWeight = FontWeight.Bold)
}

private data class NavItem(val title: String, val icon: ImageVector)
