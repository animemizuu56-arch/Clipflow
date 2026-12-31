package com.affm.clipflow

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** Satu titik animasi untuk parameter efek, waktunya dalam detik lokal klip. */
data class EffectKeyframe(
    val time: Double,
    val values: Map<String, Float>,
)

/** Satu efek pada stack klip. Parameter disimpan sebagai nilai ternormalisasi. */
data class EffectLayer(
    val id: String = newId(),
    val type: String,
    val enabled: Boolean = true,
    val start: Double = 0.0,
    val end: Double = Double.MAX_VALUE,
    val parameters: Map<String, Float> = EffectCatalog.definition(type)?.defaults.orEmpty(),
    val keyframes: List<EffectKeyframe> = emptyList(),
) {
    fun toJson() = JSONObject()
        .put("id", id)
        .put("type", type)
        .put("enabled", enabled)
        .put("start", start)
        .put("end", if (end == Double.MAX_VALUE) JSONObject.NULL else end)
        .put("parameters", JSONObject().also { out -> parameters.forEach { (key, value) -> out.put(key, value.toDouble()) } })
        .put("keyframes", JSONArray(keyframes.map { frame ->
            JSONObject().put("time", frame.time).put("values", JSONObject().also { out ->
                frame.values.forEach { (key, value) -> out.put(key, value.toDouble()) }
            })
        }))

    fun valuesAt(time: Double): Map<String, Float> {
        if (!enabled || time < start || time > end) return emptyMap()
        if (keyframes.isEmpty()) return parameters
        val frames = keyframes.sortedBy { it.time }
        val before = frames.lastOrNull { it.time <= time }
        val after = frames.firstOrNull { it.time >= time }
        if (before == null) return parameters + frames.first().values
        if (after == null || before.time == after.time) return parameters + before.values
        val fraction = ((time - before.time) / (after.time - before.time)).toFloat().coerceIn(0f, 1f)
        val keys = parameters.keys + before.values.keys + after.values.keys
        return keys.associateWith { key ->
            val a = before.values[key] ?: parameters[key] ?: 0f
            val b = after.values[key] ?: a
            a + (b - a) * fraction
        }
    }

    companion object {
        fun fromJson(json: JSONObject): EffectLayer {
            val params = json.optJSONObject("parameters")?.let { obj ->
                obj.keys().asSequence().associateWith { obj.optDouble(it, 0.0).toFloat() }
            }.orEmpty()
            val frames = json.optJSONArray("keyframes")?.let { array ->
                (0 until array.length()).map { index ->
                    val frame = array.getJSONObject(index)
                    val values = frame.optJSONObject("values")?.let { obj ->
                        obj.keys().asSequence().associateWith { obj.optDouble(it, 0.0).toFloat() }
                    }.orEmpty()
                    EffectKeyframe(frame.optDouble("time"), values)
                }
            }.orEmpty()
            return EffectLayer(
                id = json.optString("id").ifEmpty { newId() },
                type = json.optString("type", "blur"),
                enabled = json.optBoolean("enabled", true),
                start = json.optDouble("start", 0.0),
                end = if (json.isNull("end")) Double.MAX_VALUE else json.optDouble("end", Double.MAX_VALUE),
                parameters = params.ifEmpty { EffectCatalog.definition(json.optString("type"))?.defaults.orEmpty() },
                keyframes = frames,
            )
        }
    }
}

data class EffectParameter(
    val id: String,
    val label: String,
    val minimum: Float,
    val maximum: Float,
    val default: Float,
)

data class EffectDefinition(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val parameters: List<EffectParameter>,
) {
    val defaults get() = parameters.associate { it.id to it.default }
}

/**
 * Registry tunggal untuk panel editor, validasi parameter, preview, dan renderer ekspor.
 * Efek yang terdaftar belum otomatis dianggap ter-render sampai implementasi renderer tersedia.
 */
object EffectCatalog {
    private fun p(id: String, label: String, min: Float, max: Float, default: Float) =
        EffectParameter(id, label, min, max, default)

    val all = listOf(
        EffectDefinition("blur", "Blur", "Blur & Focus", "Melembutkan detail gambar.", listOf(p("radius", "Radius", 0f, 40f, 12f), p("quality", "Kualitas", 1f, 3f, 2f))),
        EffectDefinition("glow", "Glow", "Light", "Menambahkan cahaya pada area terang.", listOf(p("intensity", "Intensitas", 0f, 1f, 0.5f), p("radius", "Radius", 0f, 40f, 18f), p("threshold", "Ambang", 0f, 1f, 0.65f))),
        EffectDefinition("shake", "Shake", "Motion", "Getaran kamera yang dapat dianimasikan.", listOf(p("intensity", "Intensitas", 0f, 1f, 0.35f), p("frequency", "Frekuensi", 1f, 30f, 12f), p("rotation", "Rotasi", 0f, 20f, 4f))),
        EffectDefinition("glitch", "Glitch", "Stylize", "Distorsi digital dengan pemisahan kanal warna.", listOf(p("strength", "Kekuatan", 0f, 1f, 0.4f), p("speed", "Kecepatan", 0f, 20f, 8f), p("rgbOffset", "RGB Offset", 0f, 30f, 8f))),
        EffectDefinition("motion_blur", "Motion Blur", "Blur & Focus", "Jejak gerak untuk gerakan yang cepat.", listOf(p("intensity", "Intensitas", 0f, 1f, 0.4f), p("samples", "Sampel", 2f, 16f, 8f))),
        EffectDefinition("rgb_split", "RGB Split", "Stylize", "Memisahkan kanal merah, hijau, dan biru.", listOf(p("distance", "Jarak", 0f, 30f, 8f), p("angle", "Sudut", 0f, 360f, 0f))),
        EffectDefinition("vignette", "Vignette", "Light", "Menggelapkan tepi bingkai.", listOf(p("strength", "Kekuatan", 0f, 1f, 0.45f), p("size", "Ukuran", 0f, 1f, 0.65f), p("feather", "Feather", 0f, 1f, 0.7f))),
        EffectDefinition("pixelate", "Pixelate", "Stylize", "Membuat tampilan piksel kotak.", listOf(p("blockSize", "Ukuran piksel", 2f, 64f, 12f))),
    )

    private val byId = all.associateBy { it.id }
    fun definition(id: String) = byId[id]

    fun normalize(definition: EffectDefinition, values: Map<String, Float>): Map<String, Float> =
        definition.parameters.associate { parameter ->
            parameter.id to (values[parameter.id] ?: parameter.default).coerceIn(parameter.minimum, parameter.maximum)
        }

    fun create(id: String): EffectLayer? {
        val definition = definition(id) ?: return null
        return EffectLayer(type = id, parameters = definition.defaults)
    }
}
