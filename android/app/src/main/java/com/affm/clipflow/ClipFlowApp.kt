package com.affm.clipflow

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Night = Color(0xFF080D19)
private val Panel = Color(0xE6111A2E)
private val Violet = Color(0xFF8B5CF6)
private val Cyan = Color(0xFF38BDF8)
private val MainText = Color(0xFFF8FAFC)
private val Muted = Color(0xFF94A3B8)
private val Stroke = Color(0x3394A3B8)

private data class ClipTab(val label: String, val icon: ImageVector)

private val tabs = listOf(
    ClipTab("Beranda", Icons.Outlined.Home),
    ClipTab("Ide", Icons.Outlined.Lightbulb),
    ClipTab("Naskah", Icons.Outlined.EditNote),
    ClipTab("Jadwal", Icons.Outlined.CalendarMonth),
    ClipTab("Koleksi", Icons.Outlined.Collections),
    ClipTab("Auto Editor", Icons.Outlined.Movie),
    ClipTab("Performa", Icons.Outlined.Insights),
    ClipTab("Profil", Icons.Outlined.Person)
)

@Composable
fun ClipFlowApp() {
    var selected by remember { mutableStateOf("Beranda") }
    MaterialTheme {
        Scaffold(
            containerColor = Night,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = { ClipTopBar(selected) },
            bottomBar = {
                NavigationBar(
                    containerColor = Color(0xF2111728),
                    contentColor = MainText,
                    tonalElevation = 0.dp
                ) {
                    val visibleTabs = listOf("Beranda", "Ide", "Naskah", "Jadwal", "Koleksi", "Auto Editor", "Performa", "Profil")
                    visibleTabs.forEach { label ->
                        val tab = tabs.first { it.label == label }
                        NavigationBarItem(
                            selected = selected == label,
                            onClick = { selected = label },
                            icon = { Icon(tab.icon, contentDescription = label) },
                            label = { Text(label, fontSize = 9.sp, maxLines = 1) }
                        )
                    }
                }
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0x332D1D65), Night),
                            radius = 900f
                        )
                    )
                    .padding(padding)
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item { PageContent(selected, onNavigate = { selected = it }) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClipTopBar(page: String) {
    TopAppBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(11.dp),
                    color = Violet,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("C", color = Color.White, fontWeight = FontWeight.Black, fontSize = 19.sp)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("ClipFlow", color = MainText, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(page, color = Muted, fontSize = 10.sp)
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xCC111A2E))
    )
}

@Composable
private fun PageContent(page: String, onNavigate: (String) -> Unit) {
    when (page) {
        "Beranda" -> Dashboard(onNavigate)
        "Ide" -> EmptyWorkspace("Idea Studio", "Simpan ide sebelum terlupa.", Icons.Outlined.Lightbulb)
        "Naskah" -> EmptyWorkspace("Script Studio", "Susun hook, isi, dan penutup naskah.", Icons.Outlined.EditNote)
        "Jadwal" -> EmptyWorkspace("Content Planner", "Atur kalender publikasi konten.", Icons.Outlined.CalendarMonth)
        "Koleksi" -> EmptyWorkspace("Content Library", "Ide dan naskah tersimpan akan tampil di sini.", Icons.Outlined.Collections)
        "Auto Editor" -> EmptyWorkspace("Auto Video Editor", "Mesin pemrosesan video native sedang disiapkan.", Icons.Outlined.Movie)
        "Performa" -> EmptyWorkspace("Analytics", "Catat dan pantau performa konten.", Icons.Outlined.Insights)
        else -> EmptyWorkspace("Profil", "Pengaturan akun dan workspace ClipFlow.", Icons.Outlined.Person)
    }
}

@Composable
private fun Dashboard(onNavigate: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = Panel),
            border = BorderStroke(1.dp, Stroke),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .background(Brush.linearGradient(listOf(Color(0x443B2A85), Color(0x221D6B88))))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("CLIPFLOW WORKSPACE", color = Cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                Text("Mau bikin video apa hari ini?", color = MainText, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
                Text("Dari ide sampai tayang, satu alur.", color = Muted, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Button(
                        onClick = { onNavigate("Ide") },
                        colors = ButtonDefaults.buttonColors(containerColor = Violet),
                        shape = RoundedCornerShape(13.dp)
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Catat ide")
                    }
                    OutlinedButton(
                        onClick = { onNavigate("Naskah") },
                        border = BorderStroke(1.dp, Stroke),
                        shape = RoundedCornerShape(13.dp)
                    ) { Text("Tulis naskah", color = MainText) }
                }
            }
        }
        Text("Ringkasan workspace", color = MainText, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Ide", "—", Icons.Outlined.Lightbulb, Modifier.weight(1f))
            StatCard("Naskah", "—", Icons.Outlined.EditNote, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Terjadwal", "—", Icons.Outlined.CalendarMonth, Modifier.weight(1f))
            StatCard("Selesai", "—", Icons.Outlined.CheckCircle, Modifier.weight(1f))
        }
        GlassPanel {
            Text("Mulai dari sini", color = MainText, fontWeight = FontWeight.Bold)
            QuickLink("Idea Studio", "Catat ide konten baru", Icons.Outlined.Lightbulb) { onNavigate("Ide") }
            QuickLink("Script Studio", "Kembangkan ide jadi naskah", Icons.Outlined.EditNote) { onNavigate("Naskah") }
            QuickLink("Content Planner", "Susun jadwal publikasi", Icons.Outlined.CalendarMonth) { onNavigate("Jadwal") }
        }
    }
}

@Composable
private fun EmptyWorkspace(title: String, description: String, icon: ImageVector) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(title, color = MainText, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text(description, color = Muted, fontSize = 13.sp)
        GlassPanel {
            Surface(color = Color(0x332D235E), shape = CircleShape, modifier = Modifier.size(52.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = Violet, modifier = Modifier.size(26.dp))
                }
            }
            Text("Fondasi tampilan native", color = MainText, fontWeight = FontWeight.SemiBold)
            Text("Halaman ini sudah memakai komponen Android native. Fitur data dan alur lengkap akan dipindahkan setelah lapisan penyimpanan dan sinkronisasi siap.", color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, icon: ImageVector, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = BorderStroke(1.dp, Stroke),
        shape = RoundedCornerShape(19.dp)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(icon, contentDescription = null, tint = Violet, modifier = Modifier.size(19.dp))
            Text(value, color = MainText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(label, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun GlassPanel(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = BorderStroke(1.dp, Stroke),
        shape = RoundedCornerShape(21.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
            content = content
        )
    }
}

@Composable
private fun QuickLink(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(color = Color(0x332D235E), shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = Violet)
            }
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = MainText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        Icon(Icons.Outlined.ArrowForward, contentDescription = null, tint = Muted, modifier = Modifier.size(17.dp))
    }
}
