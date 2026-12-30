package com.affm.clipflow

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

private val PLATFORMS = listOf("TikTok", "YouTube Shorts", "Instagram Reels", "Semua platform")

private fun num(value: Long) = NumberFormat.getIntegerInstance(Locale("id", "ID")).format(value)

fun LazyListScope.page(model: AppViewModel, edit: (Editing) -> Unit) {
    when (model.page) {
        Page.DASHBOARD -> dashboard(model, edit)
        Page.IDEAS -> ideas(model, edit)
        Page.SCRIPTS -> scripts(model, edit)
        Page.PLANNER -> planner(model, edit)
        Page.LIBRARY -> library(model, edit)
        Page.ANALYTICS -> analytics(model, edit)
        Page.EDITOR -> editorPage(model)
        Page.SETTINGS -> settings(model)
        Page.ASK -> askPage(model)
    }
}

@Composable
private fun Stats(vararg stats: Triple<String, String, ImageVector>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        stats.toList().chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { (label, value, icon) ->
                    Box(Modifier.weight(1f)) {
                        Glass(padding = 14.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(icon, null, Modifier.size(24.dp), LocalPalette.current.ink)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Txt(value, 23, FontWeight.Bold, family = Grotesk, lines = 1)
                                    Txt(label, 12, color = LocalPalette.current.muted, lines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.dashboard(model: AppViewModel, edit: (Editing) -> Unit) {
    val space = model.space
    if (model.updater.available) item {
        Glass {
            H2("Ada pembaruan")
            Txt(model.updater.status, 13, color = LocalPalette.current.muted)
            UpdateButton(model)
        }
    }
    val all = space.ideas.map { it to "Ide" } + space.scripts.map { it to "Naskah" }
    item {
        val today = todayKey()
        val next = space.events.filter { it.date >= today }.minByOrNull { it.date }
        Glass(padding = 22.dp) {
            H1("Mau bikin video apa hari ini?")
            Txt(
                if (next != null) "Jadwal terdekat: ${next.title}, ${dateLabel(next.date)}." else "Belum ada video yang dijadwalkan.",
                color = LocalPalette.current.muted,
            )
            Spacer(Modifier.height(6.dp))
            Btn("Catat ide", Modifier.fillMaxWidth(), icon = Ic.Plus) { edit(Editing(Kind.IDEAS, null)) }
            Btn("Tulis naskah", Modifier.fillMaxWidth(), Style.SECONDARY, Ic.Script) { model.go(Page.SCRIPTS) }
        }
    }
    item {
        Stats(
            Triple("Ide", "${space.ideas.size}", Ic.Idea), Triple("Naskah", "${space.scripts.size}", Ic.Script),
            Triple("Terjadwal", "${space.events.size}", Ic.Plan), Triple("Selesai", "${all.count { it.first.status == "Selesai" }}", Ic.Check),
        )
    }
    item {
        val p = LocalPalette.current
        Glass {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                H2("Terakhir dikerjakan")
                Link("Lihat semua") { model.go(Page.LIBRARY) }
            }
            val recent = all.sortedByDescending { it.first.updatedAt }.take(5)
            if (recent.isEmpty()) Txt("Ide dan naskah yang kamu simpan akan muncul di sini.", color = p.muted)
            recent.forEach { (x, label) ->
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (label == "Naskah") Ic.Script else Ic.Idea, null, Modifier.size(19.dp))
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Txt(x.title, weight = FontWeight.Bold)
                        Txt("$label, ${dateLabel(x.updatedAt)}", 12, color = p.muted)
                    }
                    Pill(x.status, x.status)
                }
            }
        }
    }
}

@Composable
private fun DeleteButton(model: AppViewModel, kind: Kind, id: String) {
    var ask by remember { mutableStateOf(false) }
    IconBtn(Ic.Trash, "Hapus") { ask = true }
    if (ask) Confirm("Hapus item ini?", "Item yang dihapus tidak bisa dikembalikan.", "Hapus", { ask = false }) {
        ask = false
        model.remove(kind, id)
    }
}

@Composable
private fun ContentCard(model: AppViewModel, kind: Kind, item: Item, edit: (Editing) -> Unit) {
    val p = LocalPalette.current
    Glass {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Pill(item.status, item.status)
            Txt(item.platform, 12, color = p.muted)
        }
        Txt(item.title, weight = FontWeight.Bold)
        Txt(item.notes.ifBlank { "Belum ada catatan." }, 13, color = p.muted, lines = 4)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt("${item.category.ifBlank { "Tanpa kategori" }}, ${dateLabel(item.updatedAt)}", 12, color = p.muted, modifier = Modifier.weight(1f))
            IconBtn(Ic.Cycle, "Ubah status") { model.cycleStatus(kind, item) }
            IconBtn(Ic.Edit, "Edit") { edit(Editing(kind, item)) }
            DeleteButton(model, kind, item.id)
        }
    }
}

/** Daftar dengan pencarian dan filter, dipakai halaman Ide dan Koleksi. */
private fun LazyListScope.searchable(
    model: AppViewModel,
    rows: List<Pair<Kind, Item>>,
    placeholder: String,
    all: String,
    options: List<String>,
    match: (Pair<Kind, Item>) -> String,
    edit: (Editing) -> Unit,
    empty: @Composable () -> Unit,
) {
    item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val search = model.search
            val filter = model.filter.takeIf { it in options } ?: all
            Field(search, { model.search = it }, "", placeholder = placeholder)
            Picker(filter, listOf(all) + options, Modifier.fillMaxWidth()) { model.filter = it }
        }
    }
    val q = model.search.lowercase()
    val shown = rows.filter {
        (model.filter !in options || match(it) == model.filter) &&
            "${it.second.title} ${it.second.notes} ${it.second.category}".lowercase().contains(q)
    }
    if (rows.isEmpty()) item { empty() }
    else if (shown.isEmpty()) item { Empty(Ic.Search, "Tidak ditemukan", "Coba kata kunci atau filter lain.") }
    items(shown, key = { it.second.id }) { (kind, x) -> ContentCard(model, kind, x, edit) }
}

private fun LazyListScope.ideas(model: AppViewModel, edit: (Editing) -> Unit) {
    item { PageHeading("Ide", "Catat dulu, kembangkan nanti.") { Btn("Tambah ide", icon = Ic.Plus) { edit(Editing(Kind.IDEAS, null)) } } }
    searchable(model, model.space.ideas.map { Kind.IDEAS to it }, "Cari judul atau catatan", "Semua status", listOf("Ide", "Dikerjakan", "Selesai"), { it.second.status }, edit) {
        Empty(Ic.Idea, "Belum ada ide", "Catat ide sekecil apa pun.") { Btn("Buat ide pertama", icon = Ic.Plus) { edit(Editing(Kind.IDEAS, null)) } }
    }
}

private fun LazyListScope.library(model: AppViewModel, edit: (Editing) -> Unit) {
    item { PageHeading("Koleksi", "Semua ide dan naskahmu.") }
    val rows = model.space.ideas.map { Kind.IDEAS to it } + model.space.scripts.map { Kind.SCRIPTS to it }
    searchable(model, rows, "Cari konten", "Semua jenis", listOf("Ide", "Naskah"), { it.first.label }, edit) {
        Empty(Ic.Library, "Koleksi masih kosong", "Ide dan naskah yang disimpan muncul di sini.")
    }
}

private fun LazyListScope.scripts(model: AppViewModel, edit: (Editing) -> Unit) {
    item { PageHeading("Naskah", "Susun hook, isi, dan penutup.") }
    item {
        var title by rememberSaveable { mutableStateOf("") }
        var body by rememberSaveable { mutableStateOf("") }
        val words = body.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
        Glass {
            Field(title, { title = it.take(100) }, "Judul", placeholder = "Judul naskah")
            Field(body, { body = it }, "Isi naskah", placeholder = "HOOK\nKalimat yang membuat orang berhenti scroll\n\nISI\nSatu pesan utama\n\nPENUTUP\nAjak penonton melakukan sesuatu", lines = 12)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Txt("$words kata", color = LocalPalette.current.muted)
                Btn("Simpan naskah") {
                    if (title.isBlank()) model.toast("Isi judul naskah dulu.") else {
                        model.put(Kind.SCRIPTS, Item(UUID.randomUUID().toString(), title.trim(), "Semua platform", "Naskah", body, "Dikerjakan"))
                        title = ""
                        body = ""
                        model.toast("Naskah disimpan.")
                    }
                }
            }
        }
    }
    item {
        Glass {
            H2("Susunan naskah")
            listOf("Hook" to "Buat penonton penasaran di detik pertama.", "Isi" to "Sampaikan satu pesan secara runtut.", "Penutup" to "Beri kesimpulan atau ajakan.").forEach {
                Column {
                    Txt(it.first, 13, FontWeight.Bold)
                    Txt(it.second, 13, color = LocalPalette.current.muted)
                }
            }
        }
    }
    item { H2("Naskah tersimpan", Modifier.padding(top = 12.dp)) }
    if (model.space.scripts.isEmpty()) item { Empty(Ic.Script, "Belum ada naskah", "Naskah yang disimpan muncul di sini.") }
    items(model.space.scripts, key = { it.id }) { ContentCard(model, Kind.SCRIPTS, it, edit) }
}

@Composable
private fun MonthGrid(events: List<Item>) {
    val p = LocalPalette.current
    val cal = Calendar.getInstance()
    val today = cal.get(Calendar.DAY_OF_MONTH)
    cal.set(Calendar.DAY_OF_MONTH, 1)
    val month = SimpleDateFormat("yyyy-MM-", Locale.US).format(cal.time)
    val cells = List(cal.get(Calendar.DAY_OF_WEEK) - 1) { 0 } + (1..cal.getActualMaximum(Calendar.DAY_OF_MONTH))
    Glass(padding = 12.dp, gap = 5.dp) {
        H2(SimpleDateFormat("MMMM yyyy", Locale("id", "ID")).format(cal.time))
        Row { listOf("Min", "Sen", "Sel", "Rab", "Kam", "Jum", "Sab").forEach { Txt(it, 12, color = p.muted, align = TextAlign.Center, modifier = Modifier.weight(1f)) } }
        cells.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                (week + List(7 - week.size) { 0 }).forEach { day ->
                    val date = month + day.toString().padStart(2, '0')
                    val shape = RoundedCornerShape(12.dp)
                    Column(
                        Modifier.weight(1f).heightIn(min = 46.dp).clip(shape)
                            .background(if (day == 0) Color.Transparent else if (day == today) p.accent.copy(alpha = 0.3f) else p.fill)
                            .border(1.dp, if (day == today) p.accent else Color.Transparent, shape).padding(top = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (day > 0) {
                            Txt("$day", 12, FontWeight.Bold)
                            if (events.any { it.date == date }) Box(Modifier.size(6.dp).clip(CircleShape).background(p.cyan))
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.planner(model: AppViewModel, edit: (Editing) -> Unit) {
    item { PageHeading("Jadwal", "Atur kapan videomu tayang.") { Btn("Jadwalkan", icon = Ic.Plus) { edit(Editing(Kind.EVENTS, null)) } } }
    item { MonthGrid(model.space.events) }
    item { H2("Daftar jadwal", Modifier.padding(top = 12.dp)) }
    if (model.space.events.isEmpty()) item { Empty(Ic.Plan, "Belum ada jadwal", "Tambahkan rencana tayang pertamamu.") }
    items(model.space.events.sortedBy { it.date }, key = { it.id }) { e ->
        Glass {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Pill(dateLabel(e.date))
                Txt(e.platform, 12, color = LocalPalette.current.muted)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(e.title, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                DeleteButton(model, Kind.EVENTS, e.id)
            }
        }
    }
}

private fun LazyListScope.analytics(model: AppViewModel, edit: (Editing) -> Unit) {
    val metrics = model.space.metrics
    item { PageHeading("Performa", "Catat hasil videomu untuk melihat mana yang berhasil.") { Btn("Catat hasil", icon = Ic.Plus) { edit(Editing(Kind.METRICS, null)) } } }
    item {
        Stats(
            Triple("Tayangan", num(metrics.sumOf { it.views }), Ic.Eye), Triple("Video dicatat", "${metrics.size}", Ic.Library),
            Triple("Suka", num(metrics.sumOf { it.likes }), Ic.Check), Triple("Komentar", num(metrics.sumOf { it.comments }), Ic.Script),
        )
    }
    item {
        val p = LocalPalette.current
        val recent = metrics.take(8).reversed()
        val max = recent.maxOfOrNull { it.views }?.coerceAtLeast(1) ?: 1
        Glass {
            H2("Tayangan per video")
            if (recent.isEmpty()) Txt("Grafik muncul setelah ada hasil yang dicatat.", color = p.muted)
            else Row(Modifier.fillMaxWidth().height(200.dp), Arrangement.spacedBy(8.dp)) {
                recent.forEach { m ->
                    Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.Bottom, Alignment.CenterHorizontally) {
                        Txt(compact(m.views), 11, lines = 1)
                        Box(
                            Modifier.width(28.dp).height((140f * m.views / max).coerceAtLeast(5f).dp)
                                .clip(RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp, bottomStart = 3.dp, bottomEnd = 3.dp)).background(p.accent),
                        )
                        Txt(m.title, 11, color = p.muted, lines = 1)
                    }
                }
            }
        }
    }
    item { H2("Riwayat", Modifier.padding(top = 12.dp)) }
    items(metrics, key = { it.id }) { m ->
        val p = LocalPalette.current
        Glass {
            Txt(m.title, weight = FontWeight.Bold)
            Txt("${num(m.views)} tayangan, ${num(m.likes)} suka, ${num(m.comments)} komentar", 13, color = p.muted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt("${m.platform}, ${dateLabel(m.createdAt)}", 12, color = p.muted, modifier = Modifier.weight(1f))
                DeleteButton(model, Kind.METRICS, m.id)
            }
        }
    }
}

private fun compact(value: Long): String = when {
    value >= 1_000_000 -> "${value / 100_000 / 10.0} jt".replace('.', ',')
    value >= 1_000 -> "${value / 100 / 10.0} rb".replace('.', ',')
    else -> "$value"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemDialog(model: AppViewModel, editing: Editing, close: () -> Unit) {
    val (kind, item) = editing
    var title by rememberSaveable { mutableStateOf(item?.title ?: "") }
    var platform by rememberSaveable { mutableStateOf(item?.platform ?: "TikTok") }
    var category by rememberSaveable { mutableStateOf(item?.category ?: "") }
    var notes by rememberSaveable { mutableStateOf(item?.notes ?: "") }
    var date by rememberSaveable { mutableStateOf(todayKey()) }
    var views by rememberSaveable { mutableStateOf("0") }
    var likes by rememberSaveable { mutableStateOf("0") }
    var comments by rememberSaveable { mutableStateOf("0") }
    var picking by remember { mutableStateOf(false) }
    val heading = if (item != null) "Edit ${kind.label.lowercase()}" else when (kind) {
        Kind.IDEAS -> "Ide baru"; Kind.SCRIPTS -> "Naskah baru"; Kind.EVENTS -> "Jadwal baru"; Kind.METRICS -> "Catat hasil video"
    }

    fun save() {
        if (title.isBlank()) return model.toast("Judul wajib diisi.")
        val numbers = listOf(views, likes, comments).map { it.toLongOrNull() }
        if (kind == Kind.METRICS && numbers.any { it == null || it < 0 }) return model.toast("Angka harus bulat, nol atau lebih.")
        val base = item ?: Item(UUID.randomUUID().toString(), "", platform, status = if (kind == Kind.IDEAS) "Ide" else "Dikerjakan")
        model.put(
            kind,
            base.copy(
                title = title.trim(), platform = platform, category = category.trim(), notes = notes.trim(),
                date = if (kind == Kind.EVENTS) date else "", views = numbers[0] ?: 0, likes = numbers[1] ?: 0,
                comments = numbers[2] ?: 0, updatedAt = nowIso(),
            ),
        )
        model.toast("Disimpan.")
        close()
    }

    AlertDialog(
        onDismissRequest = close,
        title = { H2(heading) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Field(title, { title = it.take(100) }, "Judul", placeholder = "Contoh: 3 kesalahan kreator pemula")
                Picker(platform, PLATFORMS, Modifier.fillMaxWidth()) { platform = it }
                if (kind == Kind.IDEAS || kind == Kind.SCRIPTS) {
                    Field(category, { category = it.take(40) }, "Kategori", placeholder = "Edukasi, hiburan, gaming...")
                    Field(notes, { notes = it }, "Catatan", placeholder = "Hook, poin penting, atau catatan singkat...", lines = 4)
                }
                if (kind == Kind.EVENTS) Btn("Tanggal tayang: ${dateLabel(date)}", Modifier.fillMaxWidth(), Style.SECONDARY, Ic.Plan) { picking = true }
                if (kind == Kind.METRICS) {
                    Field(views, { views = it }, "Tayangan", keyboard = KeyboardType.Number)
                    Field(likes, { likes = it }, "Suka", keyboard = KeyboardType.Number)
                    Field(comments, { comments = it }, "Komentar", keyboard = KeyboardType.Number)
                }
            }
        },
        confirmButton = { Btn("Simpan") { save() } },
        dismissButton = { Btn("Batal", style = Style.SECONDARY, onClick = close) },
    )

    if (picking) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            { picking = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let {
                        date = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(it)
                    }
                    picking = false
                }) { Txt("Pilih") }
            },
        ) { DatePicker(state) }
    }
}
