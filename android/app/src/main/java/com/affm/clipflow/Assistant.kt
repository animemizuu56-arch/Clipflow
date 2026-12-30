package com.affm.clipflow

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

data class Message(val mine: Boolean, val text: String)

/** Pengganti sementara sampai AI dipasang. Sambungan AI cukup mengimplementasikan ini. */
fun interface Assistant {
    fun answer(question: String): String
}

object Guide : Assistant {
    private val topics = listOf(
        listOf("keyframe", "zoom", "gerak") to "Di Auto Editor, pilih video, buka Keyframe. Pilih waktu, atur zoom atau cubit pratinjaunya, pindah ke waktu lain, lalu atur lagi.",
        listOf("musik", "lagu", "suara") to "Di Auto Editor, buka Pengaturan lain, pilih musik, lalu tekan Dengar. Volume pratinjau sama dengan volume di hasil.",
        listOf("potong", "jeda", "hening") to "Opsi Jeda hening membuang bagian tanpa suara. Preset Storytelling membiarkan jeda napas, Dynamic memotong paling rapat.",
        listOf("hook", "naskah", "skrip") to "Buka Naskah. Susun tiga bagian: hook di detik pertama, satu pesan utama di isi, lalu ajakan di penutup.",
        listOf("ide", "bingung", "konten") to "Coba tiga arah: kesalahan yang sering dilakukan pemula, proses di balik layar, atau jawaban atas satu pertanyaan penontonmu.",
        listOf("jadwal", "tayang", "upload") to "Buka Jadwal lalu tekan Jadwalkan. Tanggal terdekat muncul di Beranda.",
        listOf("update", "perbarui", "versi") to "Buka Profil, bagian Pembaruan, lalu tekan Cek pembaruan.",
        listOf("tema", "kaca", "warna") to "Buka Profil, lalu Atur gaya aplikasi. Lensanya bisa digeser dan dilempar.",
    )

    override fun answer(question: String): String {
        val q = question.lowercase()
        return topics.firstOrNull { (words, _) -> words.any { it in q } }?.second
            ?: "Aku belum bisa menjawab itu. AI belum dipasang; untuk sekarang aku hanya tahu cara memakai ClipFlow."
    }
}

class AssistantState {
    val messages = mutableStateListOf<Message>()
    var draft by mutableStateOf("")

    fun send(text: String = draft) {
        if (text.isBlank()) return
        messages.add(Message(true, text.trim()))
        messages.add(Message(false, Guide.answer(text)))
        draft = ""
    }
}

fun LazyListScope.askPage(model: AppViewModel) {
    val state = model.assistant
    item { PageHeading("Tanya ClipFlow", "AI belum dipasang. Jawaban sekarang berasal dari panduan bawaan.") }
    if (state.messages.isEmpty()) item {
        androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Bagaimana pakai keyframe?", "Aku bingung mau bikin konten apa", "Cara potong jeda hening").forEach { q ->
                Btn(q, Modifier.fillMaxWidth(), Style.SECONDARY) { state.send(q) }
            }
        }
    }
    items(state.messages.toList()) { m ->
        Box(Modifier.fillMaxWidth(), if (m.mine) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.widthIn(max = 300.dp)) {
                Glass(padding = 14.dp, gap = 2.dp) {
                    if (!m.mine) Txt("ClipFlow", 12, FontWeight.Bold, LocalPalette.current.ink)
                    Txt(m.text, 14)
                }
            }
        }
    }
    item {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(state.draft, { state.draft = it }, "", Modifier.weight(1f), placeholder = "Tulis pertanyaan")
            Btn("", icon = Ic.Send) { state.send() }
        }
    }
}
