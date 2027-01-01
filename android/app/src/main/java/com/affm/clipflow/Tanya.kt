package com.affm.clipflow

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Perubahan yang disarankan AI. Hanya jenis yang dikenal, dengan nilai yang sudah dibatasi. */
sealed class AiAction(val label: String) {
    class Change(label: String, val apply: (Project) -> Project) : AiAction(label)
    object CutSilence : AiAction("Buang jeda hening")
    object FindBeats : AiAction("Cari ketukan")
}

fun aiActions(array: JSONArray): List<AiAction> = (0 until minOf(array.length(), 8)).mapNotNull { i ->
    val a = array.optJSONObject(i) ?: return@mapNotNull null
    fun number(key: String, low: Float, high: Float, default: Float): Float {
        val value = a.optDouble(key, default.toDouble()).toFloat()
        return if (value.isFinite()) value.coerceIn(low, high) else default
    }
    fun clips(label: String, change: (Clip) -> Clip) = AiAction.Change(label) { p -> p.copy(clips = p.clips.map(change)) }
    when (a.optString("type")) {
        "cut_silence" -> AiAction.CutSilence
        "find_beats" -> AiAction.FindBeats
        "jj" -> JJ_STYLES.firstOrNull { it.first == a.optString("style") }?.let { (id, name) ->
            val power = number("power", 0.3f, 2f, 1f)
            AiAction.Change("Jedag-jedug: $name") { it.copy(jj = id, jjPower = power) }
        }
        "filter" -> a.optString("name").let { id -> FILTERS[id]?.let { f -> clips("Filter: ${f.label}") { it.copy(filter = id) } } }
        "adjust" -> {
            val b = number("brightness", -1f, 1f, 0f)
            val c = number("contrast", -1f, 1f, 0f)
            val s = number("saturation", -1f, 1f, 0f)
            clips("Atur warna: terang ${(b * 100).roundToInt()}, kontras ${(c * 100).roundToInt()}, warna ${(s * 100).roundToInt()}") {
                it.copy(brightness = b, contrast = c, saturation = s)
            }
        }
        "speed" -> number("value", 0.5f, 3f, 1f).let { v -> clips("Kecepatan ${v}x") { it.copy(speed = v) } }
        "volume" -> number("value", 0f, 2f, 1f).let { v -> clips("Suara klip ${(v * 100).roundToInt()}%") { it.copy(volume = v) } }
        "transition" -> TRANSITIONS.firstOrNull { it.first == a.optString("name") }?.let { (id, name) -> clips("Transisi: $name") { it.copy(transition = id) } }
        "ratio" -> a.optString("value").takeIf { it in listOf("9:16", "4:5", "1:1", "16:9") }?.let { r -> AiAction.Change("Ukuran $r") { it.copy(ratio = r) } }
        "text" -> a.optString("text").trim().take(60).takeIf { it.isNotEmpty() }?.let { words ->
            val start = number("start", 0f, 3600f, 0f).toDouble()
            val length = number("duration", 0.5f, 60f, 3f).toDouble()
            AiAction.Change("Teks: $words") { p ->
                val from = start.coerceAtMost((p.duration - 0.5).coerceAtLeast(0.0))
                p.copy(texts = p.texts + TextItem(text = words, start = from, end = (from + length).coerceAtMost(p.duration)))
            }
        }
        else -> null
    }
}

data class ChatMessage(
    val mine: Boolean,
    val text: String,
    val actions: List<AiAction> = emptyList(),
    val failed: Boolean = false,
    val applied: Boolean = false,
)

class Tanya(private val model: AppViewModel) {
    val messages = mutableStateListOf<ChatMessage>()
    var asking by mutableStateOf(false)
        private set
    private var job: Job? = null

    fun clear() {
        job?.cancel()
        messages.clear()
        asking = false
    }

    private fun summary(p: Project): String = "rasio ${p.ratio}, durasi ${p.duration.roundToInt()} detik, ${p.clips.size} klip, " +
        "jedag-jedug ${p.jj}, ketukan ${p.beats.size}, musik ${if (p.music != null) "ada" else "belum ada"}, " +
        "lapisan ${p.texts.size}, penanda ${p.markers.size}, subtitle ${if (p.texts.any { it.sub }) "ada" else "belum"}, filter ${p.clips.map { it.filter }.distinct().joinToString("/")}"

    fun ask(question: String) {
        val text = question.trim().take(600)
        val project = model.project ?: return
        if (text.isEmpty() || asking) return
        messages.add(ChatMessage(true, text))
        asking = true
        val history = JSONArray()
        messages.filter { !it.failed }.takeLast(8).forEach {
            history.put(JSONObject().put("role", if (it.mine) "user" else "assistant").put("content", it.text))
        }
        val body = JSONObject().put("messages", history).put("project", summary(project)).toString()
        job = model.viewModelScope.launch {
            val answer = runCatching { withContext(Dispatchers.IO) { Cloud.post("", body.toByteArray(Charsets.UTF_8), "application/json") } }
            val reply = answer.getOrNull()
            messages.add(
                when {
                    reply == null -> ChatMessage(false, Cloud.explain(answer.exceptionOrNull()), failed = true)
                    reply.optString("reply").isEmpty() -> ChatMessage(false, reply.optString("error", "AI belum bisa menjawab."), failed = true)
                    else -> ChatMessage(false, reply.getString("reply"), aiActions(reply.optJSONArray("actions") ?: JSONArray()))
                },
            )
            asking = false
        }
    }

    /** Terapkan saran; semuanya bisa dibatalkan dengan tombol urungkan. */
    fun apply(index: Int) {
        val message = messages.getOrNull(index) ?: return
        if (message.applied || model.busy.isNotEmpty() || model.project == null) return
        messages[index] = message.copy(applied = true)
        model.viewModelScope.launch {
            if (AiAction.CutSilence in message.actions) model.project?.clips?.map { it.id }?.forEach { model.cut(it) }
            val changes = message.actions.filterIsInstance<AiAction.Change>()
            model.project?.let { now -> if (changes.isNotEmpty()) model.edit(changes.fold(now) { p, change -> change.apply(p) }) }
            if (AiAction.FindBeats in message.actions) model.detectBeats()
        }
    }
}
