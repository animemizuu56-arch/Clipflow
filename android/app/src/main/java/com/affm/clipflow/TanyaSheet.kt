package com.affm.clipflow

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

private val SUGGESTIONS = listOf(
    "Bikin jedag-jedug yang enak",
    "Warnanya biar lebih hangat",
    "Buang bagian yang hening",
    "Kasih teks pembuka yang menarik",
)

@Composable
fun TanyaSheet(model: AppViewModel, modifier: Modifier, onClose: () -> Unit) {
    val tanya = model.tanya
    var draft by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    BackHandler(onBack = onClose)
    LaunchedEffect(tanya.messages.size, tanya.asking) {
        val last = tanya.messages.size - 1 + if (tanya.asking) 1 else 0
        if (last > 0) list.animateScrollToItem(last)
    }
    fun send(text: String) {
        tanya.ask(text)
        draft = ""
    }
    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    Column(
        modifier.fillMaxWidth().clip(shape).background(Ink.card).border(1.dp, Ink.line, shape)
            .pointerInput(Unit) { detectTapGestures { } }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Ink.accent), Alignment.Center) { Icon(Ic.Spark, null, Modifier.size(22.dp), Ink.bg) }
            Column(Modifier.weight(1f)) {
                Txt("Tanya ClipFlow", 17, FontWeight.ExtraBold)
                Txt("Teman ngedit. Videomu tetap di ponsel.", 12, color = Ink.muted, lines = 1)
            }
            RoundBtn(Ic.X, "Tutup tanya") { onClose() }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (tanya.messages.isEmpty()) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt("Mau diapakan videonya? Tanya apa saja soal editan. Yang dikirim ke AI cuma tulisanmu dan ringkasan proyek.", 14, color = Ink.muted, modifier = Modifier.padding(vertical = 6.dp))
                    SUGGESTIONS.forEach { idea ->
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.raised).clickable { send(idea) }.padding(horizontal = 14.dp, vertical = 12.dp)) {
                            Txt(idea, 14, FontWeight.SemiBold)
                        }
                    }
                }
            }
            itemsIndexed(tanya.messages) { index, message ->
                Box(Modifier.fillMaxWidth(), if (message.mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Column(
                        Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp)).background(if (message.mine) Ink.accent else Ink.raised)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Txt(message.text, 14, color = if (message.mine) Ink.bg else if (message.failed) Ink.bad else Ink.text)
                        if (message.actions.isNotEmpty()) {
                            message.actions.forEach {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Ic.Check, null, Modifier.padding(top = 2.dp).size(14.dp), Ink.cyan)
                                    Txt(it.label, 12, color = Ink.cyan)
                                }
                            }
                            Btn(if (message.applied) "Sudah diterapkan" else "Terapkan", enabled = !message.applied) { tanya.apply(index) }
                        }
                    }
                }
            }
            if (tanya.asking) item { Txt("Sedang berpikir...", 13, color = Ink.muted) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                draft, { draft = it.take(600) }, Modifier.weight(1f).semantics { contentDescription = "Pertanyaan" },
                placeholder = { Txt("Tanya soal editan", 14, color = Ink.muted) }, shape = RoundedCornerShape(24.dp), maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send(draft) }),
            )
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (draft.isBlank() || tanya.asking) Color.White.copy(alpha = 0.1f) else Ink.accent)
                    .clickable(enabled = draft.isNotBlank() && !tanya.asking) { send(draft) }.semantics { contentDescription = "Kirim" },
                Alignment.Center,
            ) { Icon(Ic.Send, null, Modifier.size(20.dp), if (draft.isBlank() || tanya.asking) Ink.muted else Ink.bg) }
        }
    }
}
