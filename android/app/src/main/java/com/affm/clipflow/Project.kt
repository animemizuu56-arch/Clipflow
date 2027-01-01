package com.affm.clipflow

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

fun newId(): String = UUID.randomUUID().toString()

data class Clip(
    val id: String = newId(),
    val file: String,
    val length: Double,
    val start: Double = 0.0,
    val end: Double = length,
    val speed: Float = 1f,
    val volume: Float = 1f,
    val filter: String = "asli",
    val keyframes: List<Keyframe> = emptyList(),
    val width: Int = 0,
    val height: Int = 0,
    /** Putaran searah jarum jam: 0, 90, 180, 270. */
    val turn: Int = 0,
    val mirror: Boolean = false,
    /** -1..1 */
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    /** Transisi saat klip ini masuk. */
    val transition: String = "tidak",
    /** Klip ini berasal dari foto. */
    val photo: Boolean = false,
    /** Efek bertumpuk yang tersimpan per klip. */
    val effects: List<EffectLayer> = emptyList(),
) {
    /** Lama klip di hasil akhir. */
    val duration get() = (end - start) / speed
}

data class TextItem(
    val id: String = newId(),
    val text: String,
    val start: Double,
    val end: Double,
    val y: Float = 0.75f,
    val size: Float = 0.07f,
    val color: Long = 0xFFFFFFFF,
    val x: Float = 0.5f,
    val angle: Float = 0f,
    /** Gaya 3D. */
    val depth: Boolean = false,
    val motion: String = "diam",
    /** Berkas foto bila ini stiker gambar. */
    val image: String? = null,
    val track: List<TrackPoint> = emptyList(),
    /** Nama bentuk bila lapisan ini bentuk (lihat SHAPES). */
    val shape: String = "",
    val hidden: Boolean = false,
    val opacity: Float = 1f,
    /** Dibuat oleh subtitle otomatis. */
    val sub: Boolean = false,
)

data class Music(val file: String, val name: String, val volume: Float = 0.5f)

data class Project(
    val id: String = newId(),
    val name: String,
    val ratio: String = "9:16",
    val fit: String = "crop",
    val clips: List<Clip> = emptyList(),
    val texts: List<TextItem> = emptyList(),
    val music: Music? = null,
    val updatedAt: Long = System.currentTimeMillis(),
    /** Gaya efek jedag-jedug. */
    val jj: String = "mati",
    val jjPower: Float = 1f,
    /** Waktu ketukan di hasil akhir, urut naik. */
    val beats: List<Double> = emptyList(),
    val musicFade: Boolean = false,
    /** Penanda buatan pengguna (detik di hasil akhir), urut naik. */
    val markers: List<Double> = emptyList(),
    val musicOff: Boolean = false,
    /** Tampilan dua gambar atas-bawah. */
    val jjTwin: Boolean = false,
) {
    val duration get() = clips.sumOf { it.duration }
    val aspect get() = when (ratio) { "16:9" -> 16f / 9; "1:1" -> 1f; "4:5" -> 4f / 5; else -> 9f / 16 }

    fun startOf(index: Int) = clips.take(index).sumOf { it.duration }

    /** Indeks klip dan waktu di dalam klip (detik hasil) untuk posisi t di timeline. */
    fun locate(t: Double): Pair<Int, Double> {
        var left = t.coerceAtLeast(0.0)
        clips.forEachIndexed { i, c ->
            if (left < c.duration || i == clips.lastIndex) return i to left.coerceAtMost(c.duration)
            left -= c.duration
        }
        return 0 to 0.0
    }

    fun update(id: String, change: (Clip) -> Clip) = copy(clips = clips.map { if (it.id == id) change(it) else it })

    /** Pisahkan klip di posisi t. Mengembalikan null bila terlalu dekat dengan ujung. */
    fun split(t: Double): Project? {
        val (i, local) = locate(t)
        val c = clips.getOrNull(i) ?: return null
        val at = c.start + local * c.speed
        if (at - c.start < MIN_CLIP || c.end - at < MIN_CLIP) return null
        val parts = listOf(c.copy(end = at), c.copy(id = newId(), start = at))
        return copy(clips = clips.subList(0, i) + parts + clips.subList(i + 1, clips.size))
    }

    /** Belah satu lapisan di posisi t. Null bila t tidak berada di tengahnya. */
    fun splitLayer(id: String, t: Double): Project? {
        val i = texts.indexOfFirst { it.id == id }
        val item = texts.getOrNull(i) ?: return null
        if (t - item.start < MIN_CLIP || item.end - t < MIN_CLIP) return null
        return copy(texts = texts.subList(0, i) + item.copy(end = t) + item.copy(id = newId(), start = t) + texts.subList(i + 1, texts.size))
    }

    /** Belah klip video dan semua lapisan yang dilewati garis putih sekaligus. */
    fun splitAll(t: Double): Project? {
        var next = split(t)
        texts.forEach { item -> (next ?: this).splitLayer(item.id, t)?.let { next = it } }
        return next
    }

    /** Naikkan (+1) atau turunkan (-1) urutan tumpukan lapisan. */
    fun raise(id: String, by: Int): Project {
        val from = texts.indexOfFirst { it.id == id }
        val to = from + by
        if (from < 0 || to !in texts.indices) return this
        return copy(texts = texts.toMutableList().also { it.add(to, it.removeAt(from)) })
    }

    fun toggleMarker(t: Double): Project {
        val near = markers.filter { kotlin.math.abs(it - t) < 0.15 }
        return copy(markers = if (near.isEmpty()) (markers + t).sorted() else markers - near.toSet())
    }

    fun layer(id: String, change: (TextItem) -> TextItem) = copy(texts = texts.map { if (it.id == id) change(it) else it })

    /** Panjang tiap klip diatur supaya pergantiannya jatuh tepat di ketukan. */
    fun fitToBeats(every: Int): Project {
        var at = 0.0
        return copy(clips = clips.map { c ->
            val target = beats.filter { it > at + 0.25 }.getOrNull(every - 1) ?: (at + c.duration)
            val length = minOf(target - at, (c.length - c.start) / c.speed).coerceAtLeast(MIN_CLIP)
            at += length
            c.copy(end = minOf(c.length, c.start + length * c.speed))
        })
    }

    fun move(id: String, by: Int): Project {
        val from = clips.indexOfFirst { it.id == id }
        val to = from + by
        if (from < 0 || to !in clips.indices) return this
        return copy(clips = clips.toMutableList().also { it.add(to, it.removeAt(from)) })
    }

    companion object {
        const val MIN_CLIP = 0.2
    }
}

/** Filter warna sebagai matriks 3x3, dipakai sama persis di pratinjau dan ekspor. */
data class Filter(val label: String, val saturation: Float = 1f, val red: Float = 1f, val green: Float = 1f, val blue: Float = 1f) {
    fun matrix(): FloatArray {
        val r = 0.2126f * (1 - saturation)
        val g = 0.7152f * (1 - saturation)
        val b = 0.0722f * (1 - saturation)
        return floatArrayOf(
            (r + saturation) * red, g * red, b * red,
            r * green, (g + saturation) * green, b * green,
            r * blue, g * blue, (b + saturation) * blue,
        )
    }
}

val FILTERS: Map<String, Filter> = linkedMapOf(
    "asli" to Filter("Asli"),
    "hangat" to Filter("Hangat", 1.05f, 1.1f, 1.0f, 0.88f),
    "dingin" to Filter("Dingin", 1.0f, 0.9f, 1.0f, 1.12f),
    "cerah" to Filter("Cerah", 1.1f, 1.14f, 1.14f, 1.14f),
    "pekat" to Filter("Pekat", 1.35f),
    "pudar" to Filter("Pudar", 0.6f, 1.04f, 1.02f, 1.0f),
    "mono" to Filter("Hitam putih", 0f),
)

fun Project.toJson(): JSONObject = JSONObject()
    .put("id", id).put("name", name).put("ratio", ratio).put("fit", fit).put("updatedAt", updatedAt)
    .put("clips", JSONArray(clips.map { c ->
        JSONObject().put("id", c.id).put("file", c.file).put("length", c.length).put("start", c.start).put("end", c.end)
            .put("turn", c.turn).put("mirror", c.mirror).put("bright", c.brightness.toDouble()).put("contrast", c.contrast.toDouble()).put("sat", c.saturation.toDouble()).put("trans", c.transition)
            .put("photo", c.photo).put("speed", c.speed.toDouble()).put("volume", c.volume.toDouble()).put("filter", c.filter).put("width", c.width).put("height", c.height)
            .put("keys", JSONArray(c.keyframes.map { JSONObject().put("t", it.time).put("z", it.zoom.toDouble()).put("x", it.x.toDouble()).put("y", it.y.toDouble()).put("r", it.rotation.toDouble()).put("e", it.ease) }))
            .put("effects", JSONArray(c.effects.map { it.toJson() }))
    }))
    .put("texts", JSONArray(texts.map { JSONObject().put("id", it.id).put("text", it.text).put("start", it.start).put("end", it.end).put("y", it.y.toDouble()).put("size", it.size.toDouble()).put("color", it.color)
        .put("x", it.x.toDouble()).put("angle", it.angle.toDouble()).put("depth", it.depth).put("motion", it.motion).put("image", it.image ?: "").put("shape", it.shape).put("hidden", it.hidden).put("opacity", it.opacity.toDouble()).put("sub", it.sub)
        .put("track", JSONArray(it.track.map { p -> JSONObject().put("t", p.time).put("x", p.x.toDouble()).put("y", p.y.toDouble()).put("s", p.size.toDouble()) })) }))
    .put("jj", jj).put("jjPower", jjPower.toDouble()).put("beats", JSONArray(beats)).put("musicFade", musicFade).put("markers", JSONArray(markers)).put("musicOff", musicOff).put("jjTwin", jjTwin)
    .put("music", music?.let { JSONObject().put("file", it.file).put("name", it.name).put("volume", it.volume.toDouble()) } ?: JSONObject.NULL)

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }

fun projectFromJson(x: JSONObject) = Project(
    id = x.getString("id"), name = x.getString("name"), ratio = x.optString("ratio", "9:16"), fit = x.optString("fit", "crop"),
    updatedAt = x.optLong("updatedAt"),
    clips = x.getJSONArray("clips").objects().map { c ->
        Clip(
            c.getString("id"), c.getString("file"), c.getDouble("length"), c.getDouble("start"), c.getDouble("end"),
            c.getDouble("speed").toFloat(), c.getDouble("volume").toFloat(), c.getString("filter"),
            c.getJSONArray("keys").objects().map { Keyframe(it.getDouble("t"), it.getDouble("z").toFloat(), it.getDouble("x").toFloat(), it.getDouble("y").toFloat(), it.optDouble("r", 0.0).toFloat(), it.optString("e", "halus")) },
            c.optInt("width"), c.optInt("height"), c.optInt("turn"), c.optBoolean("mirror"),
            c.optDouble("bright", 0.0).toFloat(), c.optDouble("contrast", 0.0).toFloat(), c.optDouble("sat", 0.0).toFloat(), c.optString("trans", "tidak"),
            c.optBoolean("photo"),
            c.optJSONArray("effects")?.objects()?.map { EffectLayer.fromJson(it) }.orEmpty(),
        )
    },
    texts = x.getJSONArray("texts").objects().map {
        TextItem(it.getString("id"), it.getString("text"), it.getDouble("start"), it.getDouble("end"), it.getDouble("y").toFloat(), it.getDouble("size").toFloat(), it.getLong("color"),
            it.optDouble("x", 0.5).toFloat(), it.optDouble("angle", 0.0).toFloat(), it.optBoolean("depth"), it.optString("motion", "diam"),
            it.optString("image").ifEmpty { null },
            it.optJSONArray("track")?.objects().orEmpty().map { p -> TrackPoint(p.getDouble("t"), p.getDouble("x").toFloat(), p.getDouble("y").toFloat(), p.getDouble("s").toFloat()) },
            it.optString("shape"), it.optBoolean("hidden"), it.optDouble("opacity", 1.0).toFloat(), it.optBoolean("sub"),
        )
    },
    music = x.optJSONObject("music")?.let { Music(it.getString("file"), it.getString("name"), it.getDouble("volume").toFloat()) },
    jj = x.optString("jj", "mati"), jjPower = x.optDouble("jjPower", 1.0).toFloat(),
    beats = x.optJSONArray("beats")?.let { a -> (0 until a.length()).map { a.getDouble(it) } }.orEmpty(),
    musicFade = x.optBoolean("musicFade"),
    markers = x.optJSONArray("markers")?.let { a -> (0 until a.length()).map { a.getDouble(it) } }.orEmpty(),
    musicOff = x.optBoolean("musicOff"),
    jjTwin = x.optBoolean("jjTwin"),
)
