package com.affm.clipflow

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.Color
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

private val GROUPS = listOf("Tambah" to Ic.Plus, "Potong" to Ic.Scissors, "Efek" to Ic.Bolt, "Warna" to Ic.Filter, "Teks" to Ic.Text, "Audio" to Ic.Music)

/** Bilah bawah: enam kelompok besar; isinya terbuka tepat di atasnya. */
@Composable
internal fun ToolBar(
    model: AppViewModel, project: Project, preview: Preview, target: Clip?, group: String?,
    onGroup: (String?) -> Unit, onSelect: (String?) -> Unit, open: (Panel) -> Unit,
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
    val actions = when (group) {
        "Potong" -> listOf(
            Action(Ic.Scissors, "Pisah", has) {
                val next = project.split(preview.time)
                if (next == null) model.toast("Geser garis putih ke tengah klip dulu.") else apply(next)
            },
            Action(Ic.Layers, "Pisah semua", has) {
                val next = project.splitAll(preview.time)
                if (next == null) model.toast("Geser garis putih ke tengah klip atau lapisan dulu.") else apply(next)
            },
            Action(Ic.Wand, "Auto potong", has) { preview.pause(); target?.let { model.autoCut(it.id) } },
            Action(Ic.Trash, "Hapus", has && project.clips.size > 1) {
                target?.let { apply(project.copy(clips = project.clips.filterNot { c -> c.id == it.id })); onSelect(null) }
            },
            Action(Ic.Copy, "Gandakan", has) {
                target?.let {
                    val i = project.clips.indexOfFirst { c -> c.id == it.id }
                    apply(project.copy(clips = project.clips.toMutableList().also { list -> list.add(i + 1, it.copy(id = newId())) }))
                }
            },
            Action(Ic.ArrowLeft, "Ke depan", has && project.clips.firstOrNull()?.id != target?.id) { target?.let { apply(project.move(it.id, -1)); onSelect(it.id) } },
            Action(Ic.ArrowRight, "Ke belakang", has && project.clips.lastOrNull()?.id != target?.id) { target?.let { apply(project.move(it.id, 1)); onSelect(it.id) } },
            Action(Ic.Speed, "Kecepatan", has) { show(Panel.SPEED) },
        )
        "Efek" -> listOf(
            Action(Ic.Bolt, "JJ", has) { show(Panel.JJ) },
            Action(Ic.Diamond, "Keyframe", has) { show(Panel.ZOOM) },
            Action(Ic.Wand, "Efek klip", has) { show(Panel.EFFECTS) },
            Action(Ic.Blend, "Transisi", has && project.clips.size > 1) { show(Panel.TRANSITION) },
        )
        "Warna" -> listOf(
            Action(Ic.Filter, "Filter", has) { show(Panel.FILTER) },
            Action(Ic.Sliders, "Atur warna", has) { show(Panel.ADJUST) },
            Action(Ic.Rotate, "Putar", has) { show(Panel.TURN) },
        )
        "Teks" -> listOf(
            Action(Ic.Text, "Tulisan") { show(Panel.TEXT) },
            Action(Ic.Caption, "Subtitle", has) { show(Panel.SUBTITLE) },
        )
        "Audio" -> listOf(
            Action(Ic.Music, "Musik") { show(Panel.MUSIC) },
            Action(Ic.Volume, "Suara klip", has) { show(Panel.VOLUME) },
        )
        else -> emptyList()
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(Ink.card)) {
        if (actions.isNotEmpty()) ToolGrid(actions, 4, "Alat")
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)) {
            GROUPS.forEach { (name, icon) ->
                val on = group == name
                Column(
                    Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(14.dp)).background(if (on) Ink.accent else Color.Transparent)
                        .clickable { if (name == "Tambah") { onGroup(null); show(Panel.ADD) } else onGroup(if (on) null else name) }
                        .semantics { contentDescription = "Grup $name" },
                    Arrangement.Center, Alignment.CenterHorizontally,
                ) {
                    val color = if (on) Ink.bg else Ink.text
                    Icon(icon, null, Modifier.size(24.dp), color)
                    Spacer(Modifier.height(4.dp))
                    Box { Txt(name, 11, FontWeight.Bold, color, lines = 1) }
                }
            }
        }
    }
}
