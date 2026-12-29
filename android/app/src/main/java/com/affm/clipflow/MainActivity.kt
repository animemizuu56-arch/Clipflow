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
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShortText
import androidx.compose.material.icons.rounded.Visibility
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

private val Ink = Color(0xFF090D18)
private val Panel = Color(0xFF151D30)
private val Muted = Color(0xFF9AA8C0)
private val Cyan = Color(0xFF7BE7F4)
private val Violet = Color(0xFF9B8CFF)
private val White = Color(0xFFF5F7FF)

private val supabaseClient by lazy {
    if (BuildConfig.SUPABASE_URL.isBlank() || BuildConfig.SUPABASE_PUBLISHABLE_KEY.isBlank()) {
        null
    } else {
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY
        ) {
            install(Auth)
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(9, 13, 24)
        window.navigationBarColor = android.graphics.Color.rgb(9, 13, 24)
        setContent {
            MaterialTheme {
                ClipFlowApp()
            }
        }
    }
}

@Composable
private fun ClipFlowApp() {
    var signedIn by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isSignUp by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(Ink, Color(0xFF111A2D), Color(0xFF17152D), Ink)
                )
            )
    ) {
        GlowOrb(Modifier.align(Alignment.TopEnd).padding(top = 30.dp, end = 8.dp), Violet.copy(alpha = .18f))
        GlowOrb(Modifier.align(Alignment.BottomStart).padding(bottom = 70.dp, start = 0.dp), Cyan.copy(alpha = .12f))

        if (!signedIn) {
            AuthScreen(
                email = email,
                password = password,
                isSignUp = isSignUp,
                busy = busy,
                message = message,
                onEmail = { email = it },
                onPassword = { password = it },
                onToggle = { isSignUp = !isSignUp; message = null },
                onSubmit = {
                    val client = supabaseClient
                    if (client == null) {
                        message = "Koneksi Supabase belum disetel. Tambahkan kredensial lokal untuk mengaktifkan login."
                    } else if (email.isBlank() || password.length < 6) {
                        message = "Masukkan email dan password minimal 6 karakter."
                    } else {
                        scope.launch {
                            busy = true
                            message = null
                            try {
                                if (isSignUp) {
                                    client.auth.signUpWith(Email) {
                                        this.email = email.trim()
                                        this.password = password
                                    }
                                    message = "Pendaftaran dikirim. Periksa email untuk konfirmasi jika diminta."
                                } else {
                                    client.auth.signInWith(Email) {
                                        this.email = email.trim()
                                        this.password = password
                                    }
                                    signedIn = true
                                }
                            } catch (error: Exception) {
                                message = error.message ?: "Tidak dapat terhubung. Coba lagi."
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            )
        } else {
            MainDashboard(onSignOut = {
                scope.launch {
                    runCatching { supabaseClient?.auth?.signOut() }
                    signedIn = false
                    password = ""
                }
            })
        }
    }
}

@Composable
private fun AuthScreen(
    email: String,
    password: String,
    isSignUp: Boolean,
    busy: Boolean,
    message: String?,
    onEmail: (String) -> Unit,
    onPassword: (String) -> Unit,
    onToggle: () -> Unit,
    onSubmit: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .padding(WindowInsets.navigationBars.asPaddingValues())
            .padding(top = 46.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.Center
    ) {
        BrandMark()
        Spacer(Modifier.height(30.dp))
        Text(if (isSignUp) "Buat akun ClipFlow" else "Selamat datang kembali", color = White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text("Ruang kerja kreator. Ide, naskah, dan video dalam satu alur.", color = Muted, fontSize = 14.sp)
        Spacer(Modifier.height(26.dp))
        GlassCard {
            Text("EMAIL", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = email,
                onValueChange = onEmail,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("nama@email.com", color = Muted) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                shape = RoundedCornerShape(16.dp)
            )
            Spacer(Modifier.height(16.dp))
            Text("PASSWORD", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = password,
                onValueChange = onPassword,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Minimal 6 karakter", color = Muted) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                shape = RoundedCornerShape(16.dp)
            )
            if (message != null) {
                Spacer(Modifier.height(12.dp))
                Text(message, color = Cyan, fontSize = 12.sp)
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onSubmit,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7770E8))
            ) {
                Text(if (busy) "Memproses..." else if (isSignUp) "Buat akun" else "Masuk ke ClipFlow", fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = onToggle, modifier = Modifier.fillMaxWidth()) {
                Text(if (isSignUp) "Sudah punya akun? Masuk" else "Belum punya akun? Daftar", color = Cyan)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Lock, null, tint = Muted, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(6.dp))
            Text("Akun dan data dilindungi oleh Supabase Auth + RLS", color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun MainDashboard(onSignOut: () -> Unit) {
    var selected by remember { mutableStateOf("Beranda") }
    val tabs = listOf(
        NavItem("Beranda", Icons.Rounded.Dashboard),
        NavItem("Ide", Icons.Rounded.Lightbulb),
        NavItem("Naskah", Icons.Rounded.ShortText),
        NavItem("Planner", Icons.Rounded.CalendarMonth),
        NavItem("Library", Icons.Rounded.FolderOpen)
    )

    Column(
        modifier = Modifier.fillMaxSize().padding(WindowInsets.navigationBars.asPaddingValues())
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("CLIPFLOW", color = White, fontWeight = FontWeight.Black, letterSpacing = 2.sp, fontSize = 19.sp)
                Text("CREATOR WORKSPACE", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
            }
            Box(
                modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = .08f))
                    .border(1.dp, Color.White.copy(alpha = .15f), CircleShape).clickable { onSignOut() }.padding(11.dp)
            ) {
                Icon(Icons.Rounded.Settings, "Keluar / pengaturan", tint = White, modifier = Modifier.size(19.dp))
            }
        }

        AnimatedContent(
            targetState = selected,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "clipflow-tabs",
            modifier = Modifier.weight(1f)
        ) { tab ->
            when (tab) {
                "Beranda" -> HomeContent(onSelect = { selected = it })
                "Ide" -> SimpleFeatureContent("Idea Studio", "Tangkap ide konten sebelum hilang.", Icons.Rounded.Lightbulb, listOf("Tulis ide baru", "Kelompokkan berdasarkan platform", "Pantau status ide"))
                "Naskah" -> SimpleFeatureContent("Script Studio", "Susun naskah dan rapikan alur cerita.", Icons.Rounded.ShortText, listOf("Draft naskah", "Struktur hook dan isi", "Status pengerjaan"))
                "Planner" -> SimpleFeatureContent("Content Planner", "Atur jadwal publikasi konten.", Icons.Rounded.CalendarMonth, listOf("Kalender konten", "Jadwal publikasi", "Daftar agenda"))
                "Library" -> SimpleFeatureContent("Content Library", "Simpan aset dan hasil kerja kreatif.", Icons.Rounded.FolderOpen, listOf("Kumpulan proyek", "File dan aset", "Riwayat pekerjaan"))
                else -> SimpleFeatureContent("Analytics", "Lihat perkembangan kontenmu.", Icons.Rounded.Analytics, listOf("Ringkasan performa", "Views dan likes", "Perbandingan platform"))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = .07f))
                .border(1.dp, Color.White.copy(alpha = .12f), RoundedCornerShape(22.dp))
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            tabs.forEach { item ->
                Column(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                        .clickable { selected = item.title }.padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(item.icon, null, tint = if (selected == item.title) Cyan else Muted, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.height(3.dp))
                    Text(item.title, color = if (selected == item.title) White else Muted, fontSize = 9.sp, fontWeight = if (selected == item.title) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun HomeContent(onSelect: (String) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            GlassCard {
                Text("WORKSPACE", color = Cyan, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Text("Semua ide hebat\\nberawal dari sini.", color = White, fontSize = 27.sp, fontWeight = FontWeight.Bold, lineHeight = 33.sp)
                Spacer(Modifier.height(9.dp))
                Text("Satu tempat untuk merencanakan, menulis, dan mengelola konten.", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = Cyan, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("AFFM CREATOR TOOLS", color = White, fontSize = 10.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            Text("RUANG KERJA", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FeatureRow("Idea Studio", "Catat dan kembangkan ide", Icons.Rounded.Lightbulb) { onSelect("Ide") }
                FeatureRow("Script Studio", "Tulis naskah konten", Icons.Rounded.ShortText) { onSelect("Naskah") }
                FeatureRow("Content Planner", "Atur jadwal konten", Icons.Rounded.CalendarMonth) { onSelect("Planner") }
                FeatureRow("Content Library", "Kelola proyek dan aset", Icons.Rounded.FolderOpen) { onSelect("Library") }
                FeatureRow("Analytics", "Pantau performa konten", Icons.Rounded.Analytics) { onSelect("Analytics") }
            }
        }
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Movie, null, tint = Violet, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Video Workspace", color = White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("Ruang proyek video ClipFlow", color = Muted, fontSize = 11.sp)
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = Muted)
                }
            }
        }
    }
}

@Composable
private fun SimpleFeatureContent(title: String, subtitle: String, icon: ImageVector, items: List<String>) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GlassCard {
            Icon(icon, null, tint = Cyan, modifier = Modifier.size(27.dp))
            Spacer(Modifier.height(12.dp))
            Text(title, color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Muted, fontSize = 13.sp)
        }
        items.forEach { label ->
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CheckCircle, null, tint = Cyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(label, color = White, fontSize = 13.sp)
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Rounded.ChevronRight, null, tint = Muted, modifier = Modifier.size(18.dp))
                }
            }
        }
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Add, null, tint = Cyan)
                Spacer(Modifier.width(8.dp))
                Text("Area ini disiapkan untuk fitur native berikutnya.", color = Muted, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun FeatureRow(title: String, detail: String, icon: ImageVector, onClick: () -> Unit) {
    GlassCard(modifier = Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(Cyan.copy(alpha = .18f), Violet.copy(alpha = .18f)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = Cyan, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(detail, color = Muted, fontSize = 11.sp)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = Muted)
        }
    }
}

@Composable
private fun BrandMark() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(16.dp))
                .background(Brush.linearGradient(listOf(Cyan, Violet))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.ContentCut, null, tint = Ink, modifier = Modifier.size(25.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text("CLIPFLOW", color = White, fontWeight = FontWeight.Black, fontSize = 22.sp, letterSpacing = 2.sp)
            Text("BY AFFM STUDIO", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
        }
    }
}

@Composable
private fun GlassCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Color.White.copy(alpha = .105f), Color.White.copy(alpha = .035f))))
            .border(1.dp, Color.White.copy(alpha = .13f), RoundedCornerShape(24.dp))
            .padding(18.dp)
    ) {
        content()
    }
}

@Composable
private fun GlowOrb(modifier: Modifier, color: Color) {
    Box(modifier = modifier.size(170.dp).clip(CircleShape).background(color))
}

private data class NavItem(val title: String, val icon: ImageVector)
