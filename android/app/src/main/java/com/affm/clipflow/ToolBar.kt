package com.affm.clipflow

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

class Action(val icon: ImageVector, val label: String, val enabled: Boolean = true, val run: () -> Unit)

/** Tombol besar dalam kisi: semua alat kelihatan sekaligus, tanpa digeser ke samping. */
@Composable
fun ToolGrid(actions: List<Action>, columns: Int, name: String) {
    Column(
        Modifier.fillMaxWidth().background(Ink.card).padding(horizontal = 8.dp, vertical = 8.dp).semantics { contentDescription = name },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        actions.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
                row.forEach { action ->
                    val touch = remember { MutableInteractionSource() }
                    val color = if (action.enabled) Ink.text else Ink.muted.copy(alpha = 0.5f)
                    Column(
                        Modifier.weight(1f).height(66.dp).bounce(touch).clip(RoundedCornerShape(14.dp)).background(Ink.raised)
                            .clickable(touch, LocalIndication.current, enabled = action.enabled, onClick = action.run),
                        Arrangement.Center, Alignment.CenterHorizontally,
                    ) {
                        Icon(action.icon, null, Modifier.size(22.dp), color)
                        Spacer(Modifier.height(5.dp))
                        Txt(action.label, 11, FontWeight.SemiBold, color, lines = 1, align = TextAlign.Center)
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Bilah bawah punya dua keadaan saja. Belum memilih klip: hal yang ditambahkan ke video.
 * Satu klip dipilih: semua alat untuk klip itu, sekali ketuk, tanpa kelompok tersembunyi.
 */
@Composable
internal fun ToolBar(
    model: AppViewModel, project: Project, preview: Preview, target: Clip?, editing: Boolean,
    more: Boolean, onMore: () -> Unit, onSelect: (String?) -> Unit, open: (Panel) -> Unit,
) {
    fun apply(next: Project) {
        preview.pause()
        model.edit(next)
    }
    fun show(panel: Panel) {
        preview.pause()
        open(panel)
    }
    val has = target != null
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(Ink.card)) {
        if (!editing || target == null) {
            Txt("Mau potong, beri efek, atau ubah warna? Ketuk Edit klip.", 12, color = Ink.muted, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), align = TextAlign.Center)
            ToolGrid(
                listOf(
                    Action(Ic.Plus, "Tambah") { show(Panel.ADD) },
                    Action(Ic.Scissors, "Edit klip", has) { preview.pause(); target?.let { onSelect(it.id) } },
                    Action(Ic.Music, "Musik") { show(Panel.MUSIC) },
                    Action(Ic.Text, "Tulisan") { show(Panel.TEXT) },
                    Action(Ic.Caption, "Subtitle", has) { show(Panel.SUBTITLE) },
                    Action(Ic.Bolt, "JJ", has) { show(Panel.JJ) },
                ),
                6, "Alat",
            )
        } else {
            val number = project.clips.indexOfFirst { it.id == target.id } + 1
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("Mengedit klip $number dari ${project.clips.size}", 13, FontWeight.Bold, modifier = Modifier.weight(1f))
                Btn("Tutup klip", style = Style.SECONDARY, icon = Ic.Check) { onSelect(null) }
            }
            val common = listOf(
                Action(Ic.Scissors, "Pisah") {
                    val next = project.split(preview.time)
                    if (next == null) model.toast("Geser garis putih ke tengah klip dulu.") else apply(next)
                },
                Action(Ic.Trash, "Hapus", project.clips.size > 1) {
                    apply(project.copy(clips = project.clips.filterNot { it.id == target.id })); onSelect(null)
                },
                Action(Ic.Speed, "Kecepatan") { show(Panel.SPEED) },
                Action(Ic.Volume, "Suara") { show(Panel.VOLUME) },
                Action(Ic.Wand, "Efek") { show(Panel.EFFECTS) },
                Action(Ic.Filter, "Warna") { show(Panel.FILTER) },
                Action(Ic.Diamond, "Gerakan") { show(Panel.ZOOM) },
                Action(Ic.Blend, "Transisi", project.clips.size > 1) { show(Panel.TRANSITION) },
                Action(Ic.Copy, "Gandakan") {
                    apply(project.copy(clips = project.clips.toMutableList().also { list -> list.add(number, target.copy(id = newId())) }))
                },
                Action(Ic.Layers, if (more) "Tutup lagi" else "Lainnya") { onMore() },
            )
            val rest = listOf(
                Action(Ic.Rotate, "Putar") { show(Panel.TURN) },
                Action(Ic.Wand, "Auto potong") { preview.pause(); model.autoCut(target.id) },
                Action(Ic.Scissors, "Pisah semua") {
                    val next = project.splitAll(preview.time)
                    if (next == null) model.toast("Geser garis putih ke tengah klip atau lapisan dulu.") else apply(next)
                },
                Action(Ic.ArrowLeft, "Ke depan", number > 1) { apply(project.move(target.id, -1)) },
                Action(Ic.ArrowRight, "Ke belakang", number < project.clips.size) { apply(project.move(target.id, 1)) },
            )
            ToolGrid(if (more) common + rest else common, 5, "Alat")
        }
    }
}
