package com.affm.clipflow

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Data yang sedang diedit di dialog; item null berarti baru. */
data class Editing(val kind: Kind, val item: Item?)

@Composable
fun ClipFlowApp(model: AppViewModel) {
    ClipFlowTheme(model.prefs) {
        val p = LocalPalette.current
        Surface(Modifier.fillMaxSize(), color = p.bg, contentColor = p.text) {
            Box(Modifier.fillMaxSize()) {
                Backdrop()
                Box(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                    if (model.active) Shell(model) else AuthScreen(model)
                }
            }
        }
        if (model.guestImport != null) {
            Confirm(
                "Impor data tamu?",
                "Workspace tamu berisi data di perangkat ini. Impor ide, naskah, jadwal, dan catatan performa ke akun ${model.email}?",
                "Impor", { model.guestImport = null },
            ) { model.importGuest() }
        }
    }
}

@Composable
fun Confirm(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { H2(title) },
        text = { Txt(text, 14) },
        confirmButton = { TextButton(onConfirm) { Txt(action, 14, FontWeight.Bold, LocalPalette.current.ink) } },
        dismissButton = { TextButton(onDismiss) { Txt("Batal", 14) } },
    )
}

@Composable
private fun Backdrop() {
    val p = LocalPalette.current
    Canvas(Modifier.fillMaxSize()) {
        fun glow(color: Color, center: Offset, radius: Float) =
            drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
        val max = size.maxDimension
        val grid = p.backdrop == "grid"
        if (p.backdrop != "solid" && !(grid && !p.dark)) {
            glow(p.accent.copy(alpha = if (grid) 0.12f else 0.4f), Offset(max * 0.1f, max * 0.05f), max * 0.45f)
            glow(p.cyan.copy(alpha = if (grid) 0.07f else 0.22f), Offset(size.width, size.height), max * 0.45f)
        }
        if (grid) {
            val step = 32.dp.toPx()
            val line = p.line.copy(alpha = p.line.alpha * 0.6f)
            var x = 0f
            while (x < size.width) { drawLine(line, Offset(x, 0f), Offset(x, size.height)); x += step }
            var y = 0f
            while (y < size.height) { drawLine(line, Offset(0f, y), Offset(size.width, y)); y += step }
        }
    }
}

@Composable
fun Brand() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.clipflow_logo), null, Modifier.size(34.dp))
        Spacer(Modifier.width(11.dp))
        Txt("ClipFlow", 20, FontWeight.ExtraBold, family = Grotesk)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Shell(model: AppViewModel) {
    val p = LocalPalette.current
    var editing by remember { mutableStateOf<Editing?>(null) }
    var more by remember { mutableStateOf(false) }
    BackHandler(model.canGoBack) { model.back() }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Glass(Modifier.padding(top = 8.dp), radius = 40.dp, padding = 7.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(model.page.title, weight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp))
                Spacer(Modifier.weight(1f))
                Txt(model.saveStatus, 12, color = p.cyan, lines = 1)
                Spacer(Modifier.width(10.dp))
                Btn("", icon = Ic.Plus) { editing = Editing(Kind.IDEAS, null) }
            }
        }
        key(model.page) {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(), rememberLazyListState(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { Spacer(Modifier.height(6.dp)) }
                page(model) { editing = it }
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.SpaceBetween) {
                        Txt("ClipFlow", 12, color = p.muted)
                        Txt(if (model.online) "Online" else "Offline", 12, color = p.muted)
                    }
                }
            }
        }
        TabBar(model) { more = true }
    }

    editing?.let { ItemDialog(model, it) { editing = null } }

    if (more) {
        ModalBottomSheet({ more = false }, containerColor = p.surface) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(
                    Triple(Page.LIBRARY, Ic.Library, "Koleksi"), Triple(Page.EDITOR, Ic.Film, "Auto Editor"),
                    Triple(Page.ANALYTICS, Ic.Chart, "Performa"), Triple(Page.SETTINGS, Ic.Settings, "Profil"),
                ).forEach { (page, icon, label) ->
                    val on = model.page == page
                    Row(
                        Modifier.fillMaxWidth().clip(CircleShape).background(if (on) p.accent.copy(alpha = 0.25f) else Color.Transparent)
                            .clickable { more = false; model.go(page) }.heightIn(min = 50.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(icon, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Txt(label, 14, FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Txt(if (model.guest) "Mode tamu" else model.email, 12, FontWeight.Bold, p.muted, Modifier.padding(horizontal = 14.dp))
                Btn(if (model.guest) "Keluar dari mode tamu" else "Keluar", Modifier.fillMaxWidth(), Style.SECONDARY, Ic.Logout) {
                    more = false
                    model.logout()
                }
            }
        }
    }
}

@Composable
private fun TabBar(model: AppViewModel, onMore: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(34.dp)
    val tabs: List<Triple<Page?, ImageVector, String>> = listOf(
        Triple(Page.DASHBOARD, Ic.Home, "Beranda"), Triple(Page.IDEAS, Ic.Idea, "Ide"),
        Triple(Page.SCRIPTS, Ic.Script, "Naskah"), Triple(Page.PLANNER, Ic.Plan, "Jadwal"), Triple(null, Ic.More, "Lainnya"),
    )
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(shape).background(p.surface.copy(alpha = 0.92f))
            .border(1.dp, p.line, shape).padding(6.dp),
    ) {
        tabs.forEach { (page, icon, label) ->
            val on = if (page == null) model.page.ordinal >= Page.LIBRARY.ordinal else model.page == page
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(28.dp))
                    .background(if (on) p.accent.copy(alpha = 0.2f) else Color.Transparent)
                    .border(1.dp, if (on) p.accent.copy(alpha = 0.4f) else Color.Transparent, RoundedCornerShape(28.dp))
                    .clickable { if (page == null) onMore() else model.go(page) }.heightIn(min = 56.dp),
                Arrangement.Center, Alignment.CenterHorizontally,
            ) {
                Icon(icon, label, Modifier.size(20.dp), if (on) p.ink else p.muted)
                if (model.prefs.labels == "show") Txt(label, 11, FontWeight.SemiBold, if (on) p.text else p.muted, lines = 1)
            }
        }
    }
}
