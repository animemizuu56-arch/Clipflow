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
    val parameters: List<EffectParameter>,
    /** Badan shader: fungsi `float4 fx(float2 uv)`. Nilai parameter ada di uP sesuai urutannya. */
    val shader: String,
) {
    val defaults get() = parameters.associate { it.id to it.default }

    /** Isi uP: paling banyak empat parameter, dalam urutan daftar. */
    fun pack(values: Map<String, Float>): FloatArray =
        FloatArray(4) { i -> parameters.getOrNull(i)?.let { (values[it.id] ?: it.default).coerceIn(it.minimum, it.maximum) } ?: 0f }
}

private fun p(id: String, label: String, min: Float, max: Float, default: Float) = EffectParameter(id, label, min, max, default)

private fun e(category: String, id: String, name: String, vararg parameters: EffectParameter, shader: () -> String) =
    EffectDefinition(id, name, category, parameters.toList(), shader().trimIndent())

object EffectCatalog {
    val categories = listOf("Warna & Cahaya", "Blur", "Distorsi", "Gerak", "Ulangi", "Matte", "3D", "Lainnya")

    val all: List<EffectDefinition> = colorEffects() + blurEffects() + distortEffects() + moveEffects() + repeatEffects() + otherEffects()

    private val byId = all.associateBy { it.id }
    fun definition(id: String) = byId[id]
    fun inCategory(category: String) = all.filter { it.category == category }

    fun normalize(definition: EffectDefinition, values: Map<String, Float>): Map<String, Float> =
        definition.parameters.associate { parameter ->
            parameter.id to (values[parameter.id] ?: parameter.default).coerceIn(parameter.minimum, parameter.maximum)
        }

    fun create(id: String): EffectLayer? {
        val definition = definition(id) ?: return null
        return EffectLayer(type = id, parameters = definition.defaults)
    }

    private fun colorEffects() = listOf(
        e("Warna & Cahaya", "bright_contrast", "Terang & Kontras", p("bright", "Terang", -1f, 1f, 0.15f), p("contrast", "Kontras", -1f, 1f, 0.2f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                return float4((c.rgb - 0.5) * (1.0 + uP.y) + 0.5 + uP.x * 0.5, c.a);
            }""" },
        e("Warna & Cahaya", "exposure", "Paparan & Gamma", p("exposure", "Paparan", -2f, 2f, 0.4f), p("gamma", "Gamma", 0.3f, 3f, 1f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                return float4(pow(clamp(c.rgb * exp2(uP.x), 0.0, 1.0), float3(1.0 / uP.y)), c.a);
            }""" },
        e("Warna & Cahaya", "saturation", "Saturasi", p("amount", "Saturasi", 0f, 3f, 1.6f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                return float4(mix(float3(luma(c.rgb)), c.rgb, uP.x), c.a);
            }""" },
        e("Warna & Cahaya", "hue", "Geser Hue", p("degrees", "Derajat", 0f, 360f, 120f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                return float4(turnHue(c.rgb, uP.x / 360.0), c.a);
            }""" },
        e("Warna & Cahaya", "temperature", "Suhu Warna", p("warm", "Hangat", -1f, 1f, 0.4f), p("tint", "Rona", -1f, 1f, 0f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                return float4(c.rgb + float3(uP.x * 0.18, -uP.y * 0.12, -uP.x * 0.18), c.a);
            }""" },
        e("Warna & Cahaya", "colorize", "Warnai", p("degrees", "Warna", 0f, 360f, 210f), p("amount", "Kekuatan", 0f, 1f, 0.8f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                float3 tone = turnHue(float3(1.0, 0.25, 0.25), uP.x / 360.0) * luma(c.rgb) * 1.6;
                return float4(mix(c.rgb, tone, uP.y), c.a);
            }""" },
        e("Warna & Cahaya", "invert", "Balik Warna", p("amount", "Kekuatan", 0f, 1f, 1f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                return float4(mix(c.rgb, 1.0 - c.rgb, uP.x), c.a);
            }""" },
        e("Warna & Cahaya", "threshold", "Ambang", p("level", "Batas", 0f, 1f, 0.5f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                return float4(float3(step(uP.x, luma(c.rgb))), c.a);
            }""" },
        e("Warna & Cahaya", "posterize", "Cetak", p("levels", "Tingkat", 2f, 12f, 4f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                float n = floor(uP.x);
                return float4(floor(c.rgb * n) / (n - 0.999), c.a);
            }""" },
        e("Warna & Cahaya", "gradient", "Hamparan Gradien", p("top", "Warna atas", 0f, 360f, 280f), p("bottom", "Warna bawah", 0f, 360f, 200f), p("amount", "Kekuatan", 0f, 1f, 0.55f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                float3 a = turnHue(float3(1.0, 0.3, 0.3), uP.x / 360.0);
                float3 b = turnHue(float3(1.0, 0.3, 0.3), uP.y / 360.0);
                float3 wash = mix(a, b, uv.y);
                return float4(mix(c.rgb, 1.0 - (1.0 - c.rgb) * (1.0 - wash * 0.7), uP.z), c.a);
            }""" },
        e("Warna & Cahaya", "spot_color", "Warna Pilihan", p("degrees", "Warna", 0f, 360f, 0f), p("range", "Rentang", 0.02f, 0.5f, 0.12f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                float gap = abs(hueOf(c.rgb) - uP.x / 360.0);
                gap = min(gap, 1.0 - gap);
                float keep = (1.0 - smoothstep(uP.y, uP.y + 0.06, gap)) * step(0.12, chroma(c.rgb));
                return float4(mix(float3(luma(c.rgb)), c.rgb, keep), c.a);
            }""" },
        e("Warna & Cahaya", "glow", "Cahaya Lembut", p("intensity", "Intensitas", 0f, 1f, 0.6f), p("radius", "Radius", 0f, 40f, 18f), p("threshold", "Ambang", 0f, 1f, 0.55f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                float3 sum = float3(0.0);
                for (int i = 0; i < 24; i++) {
                    float3 s = tap(uv + disc(float(i), 24.0) * uP.y * 2.0 * unit()).rgb;
                    sum += s * smoothstep(uP.z, uP.z + 0.25, luma(s));
                }
                return float4(1.0 - (1.0 - c.rgb) * (1.0 - clamp(sum / 24.0 * uP.x * 1.8, 0.0, 1.0)), c.a);
            }""" },
        e("Warna & Cahaya", "rgb_split", "Pemisahan RGB", p("distance", "Jarak", 0f, 30f, 10f), p("angle", "Sudut", 0f, 360f, 0f)) { """
            float4 fx(float2 uv) {
                float a = radians(uP.y);
                float2 d = float2(cos(a), sin(a)) * uP.x * unit();
                float4 c = tap(uv);
                return float4(tap(uv + d).r, c.g, tap(uv - d).b, c.a);
            }""" },
    )

    private fun blurEffects() = listOf(
        e("Blur", "blur", "Gaussian Blur", p("radius", "Radius", 0f, 40f, 12f)) { """
            float4 fx(float2 uv) {
                float4 sum = tap(uv);
                float total = 1.0;
                for (int i = 0; i < 32; i++) {
                    float2 o = disc(float(i), 32.0);
                    float w = 1.0 - 0.6 * dot(o, o);
                    sum += tap(uv + o * uP.x * 1.6 * unit()) * w;
                    total += w;
                }
                return sum / total;
            }""" },
        e("Blur", "motion_blur", "Buram Direksional", p("intensity", "Kekuatan", 0f, 1f, 0.4f), p("angle", "Sudut", 0f, 360f, 0f)) { """
            float4 fx(float2 uv) {
                float a = radians(uP.y);
                float2 d = float2(cos(a) * uRes.y / uRes.x, sin(a)) * uP.x * 0.18;
                float4 sum = float4(0.0);
                for (int i = 0; i < 24; i++) sum += tap(uv + d * (float(i) / 23.0 - 0.5));
                return sum / 24.0;
            }""" },
        e("Blur", "zoom_blur", "Buram Zoom", p("amount", "Kekuatan", 0f, 1f, 0.4f)) { """
            float4 fx(float2 uv) {
                float4 sum = float4(0.0);
                for (int i = 0; i < 20; i++) sum += tap(float2(0.5) + (uv - 0.5) * (1.0 - uP.x * 0.3 * float(i) / 19.0));
                return sum / 20.0;
            }""" },
        e("Blur", "spin_blur", "Buram Putar", p("amount", "Kekuatan", 0f, 1f, 0.35f)) { """
            float4 fx(float2 uv) {
                float2 d = square(uv);
                float4 sum = float4(0.0);
                for (int i = 0; i < 20; i++) sum += tap(unsquare(spin(d, uP.x * 0.35 * (float(i) / 19.0 - 0.5))));
                return sum / 20.0;
            }""" },
    )

    private fun distortEffects() = listOf(
        e("Distorsi", "wave", "Gelombang", p("size", "Tinggi", 0f, 1f, 0.35f), p("count", "Jumlah", 1f, 20f, 6f), p("speed", "Kecepatan", 0f, 10f, 3f)) { """
            float4 fx(float2 uv) {
                float phase = uv.y * uP.y * 6.28318 + uTime * uP.z;
                return tap(uv + float2(sin(phase) * uP.x * 0.08, 0.0));
            }""" },
        e("Distorsi", "ripple", "Riak Air", p("size", "Kekuatan", 0f, 1f, 0.4f), p("count", "Jumlah", 2f, 30f, 12f), p("speed", "Kecepatan", 0f, 20f, 6f)) { """
            float4 fx(float2 uv) {
                float2 d = square(uv);
                float r = length(d);
                d += d / max(r, 0.001) * sin(r * uP.y * 6.28318 - uTime * uP.z) * uP.x * 0.03;
                return tap(unsquare(d));
            }""" },
        e("Distorsi", "swirl", "Pusaran", p("angle", "Putaran", -6f, 6f, 2.5f), p("size", "Ukuran", 0.1f, 1f, 0.6f)) { """
            float4 fx(float2 uv) {
                float2 d = square(uv);
                float k = max(0.0, 1.0 - length(d) / uP.y);
                return tap(unsquare(spin(d, uP.x * k * k)));
            }""" },
        e("Distorsi", "glitch", "Glitch", p("strength", "Kekuatan", 0f, 1f, 0.5f), p("speed", "Kecepatan", 0f, 20f, 8f), p("rgbOffset", "Geser warna", 0f, 30f, 10f)) { """
            float4 fx(float2 uv) {
                float frame = floor(uTime * uP.y);
                float band = floor(uv.y * 18.0);
                float n = hash(float2(band, frame));
                if (n > 0.72) uv.x += (n - 0.86) * 0.6 * uP.x;
                float d = uP.z * unit() * step(0.4, hash(float2(frame, 7.0)));
                float4 c = tap(uv);
                return float4(tap(uv + float2(d, 0.0)).r, c.g, tap(uv - float2(d, 0.0)).b, c.a);
            }""" },
        e("Distorsi", "pixelate", "Piksel", p("blockSize", "Ukuran piksel", 2f, 64f, 16f)) { """
            float4 fx(float2 uv) {
                float2 block = float2(uP.x * 2.0 * unit());
                block.y = uP.x * 2.0 * max(uRes.x, uRes.y) / 1920.0 / uRes.y;
                return tap((floor(uv / block) + 0.5) * block);
            }""" },
    )

    private fun moveEffects() = listOf(
        e("Gerak", "transform", "Geser & Putar", p("zoom", "Zoom", 0.3f, 3f, 1.2f), p("x", "Geser samping", -1f, 1f, 0f), p("y", "Geser atas bawah", -1f, 1f, 0f), p("rotation", "Putaran", -180f, 180f, 0f)) { """
            float4 fx(float2 uv) {
                float2 d = square(uv - float2(uP.y, uP.z));
                return tap(unsquare(spin(d, -radians(uP.w)) / uP.x));
            }""" },
        e("Gerak", "shake", "Goyang", p("intensity", "Intensitas", 0f, 1f, 0.5f), p("frequency", "Frekuensi", 1f, 30f, 12f), p("rotation", "Rotasi", 0f, 20f, 4f)) { """
            float4 fx(float2 uv) {
                float phase = uTime * uP.y * 6.28318;
                float2 move = float2(sin(phase) * 0.035, cos(phase * 0.83) * 0.025) * uP.x;
                float2 d = spin(square(uv - move), radians(sin(phase * 0.71) * uP.z * uP.x));
                return tap(unsquare(d / (1.0 + 0.08 * uP.x)));
            }""" },
        e("Gerak", "swing", "Ombang-ambing", p("angle", "Sudut", 0f, 45f, 12f), p("speed", "Kecepatan", 0.1f, 8f, 2f)) { """
            float4 fx(float2 uv) {
                float a = radians(sin(uTime * uP.y * 3.14159) * uP.x);
                return tap(unsquare(spin(square(uv), a) / 1.12));
            }""" },
        e("Gerak", "pulse", "Denyut Zoom", p("amount", "Kekuatan", 0f, 1f, 0.35f), p("speed", "Denyut per detik", 0.5f, 8f, 2f)) { """
            float4 fx(float2 uv) {
                float beat = exp(-5.0 * fract(uTime * uP.y));
                return tap(float2(0.5) + (uv - 0.5) / (1.0 + beat * uP.x * 0.5));
            }""" },
        e("Gerak", "scroll", "Gulir", p("x", "Kecepatan samping", -2f, 2f, 0.4f), p("y", "Kecepatan turun", -2f, 2f, 0f)) { """
            float4 fx(float2 uv) {
                return tap(fract(uv - float2(uP.x, uP.y) * uTime));
            }""" },
    )

    private fun repeatEffects() = listOf(
        e("Ulangi", "tile", "Petak", p("count", "Jumlah", 1f, 6f, 3f)) { """
            float4 fx(float2 uv) { return tap(fract(uv * floor(uP.x))); }""" },
        e("Ulangi", "mirror", "Cermin", p("position", "Posisi", 0.1f, 0.9f, 0.5f), p("upright", "Atas-bawah", 0f, 1f, 0f)) { """
            float4 fx(float2 uv) {
                if (uP.y > 0.5) uv.y = uv.y > uP.x ? 2.0 * uP.x - uv.y : uv.y;
                else uv.x = uv.x > uP.x ? 2.0 * uP.x - uv.x : uv.x;
                return tap(uv);
            }""" },
        e("Ulangi", "kaleido", "Kaleidoskop", p("parts", "Bagian", 2f, 16f, 6f), p("turn", "Putaran", 0f, 360f, 0f)) { """
            float4 fx(float2 uv) {
                float2 d = square(uv);
                float slice = 6.28318 / floor(uP.x);
                float a = mod(atan(d.y, d.x) + radians(uP.y), slice);
                a = abs(a - slice * 0.5);
                return tap(unsquare(float2(cos(a), sin(a)) * length(d)));
            }""" },
    )

    private fun otherEffects() = listOf(
        e("Matte", "chroma_key", "Chroma Key", p("degrees", "Warna dibuang", 0f, 360f, 120f), p("range", "Toleransi", 0.02f, 0.4f, 0.12f), p("soft", "Kelembutan", 0.01f, 0.2f, 0.05f), p("back", "Latar hitam ke putih", 0f, 1f, 0f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                float gap = abs(hueOf(c.rgb) - uP.x / 360.0);
                gap = min(gap, 1.0 - gap);
                float cut = (1.0 - smoothstep(uP.y, uP.y + uP.z, gap)) * smoothstep(0.1, 0.25, chroma(c.rgb));
                return float4(mix(c.rgb, float3(uP.w), cut), c.a);
            }""" },
        e("Matte", "circle_mask", "Masker Bulat", p("size", "Ukuran", 0f, 1.2f, 0.4f), p("soft", "Kelembutan", 0.001f, 0.4f, 0.03f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                float keep = 1.0 - smoothstep(uP.x - uP.y, uP.x + uP.y, length(square(uv)));
                return float4(c.rgb * keep, c.a);
            }""" },
        e("3D", "flip3d", "Balik Layer", p("side", "Putar samping", -80f, 80f, 35f), p("up", "Putar atas", -80f, 80f, 0f)) { """
            float4 fx(float2 uv) {
                float2 d = square(uv);
                float a = radians(uP.x);
                float b = radians(uP.y);
                float z = 1.6;
                float x = d.x * z / (z * cos(a) - d.x * sin(a));
                float y = d.y * (z + x * sin(a)) / z;
                float y2 = y * z / (z * cos(b) - y * sin(b));
                x *= (z + y2 * sin(b)) / z;
                float2 q = unsquare(float2(x, y2));
                float inside = step(0.0, q.x) * step(q.x, 1.0) * step(0.0, q.y) * step(q.y, 1.0);
                return float4(tap(q).rgb * inside, 1.0);
            }""" },
        e("3D", "spherize", "Bulatkan", p("amount", "Kekuatan", -1f, 1f, 0.6f), p("size", "Ukuran", 0.2f, 1f, 0.6f)) { """
            float4 fx(float2 uv) {
                float2 d = square(uv);
                float r = length(d) / uP.y;
                if (r < 1.0) d *= mix(1.0, asin(r) / 1.5708 / max(r, 0.001), uP.x);
                return tap(unsquare(d));
            }""" },
        e("3D", "cylinder", "Silinder", p("amount", "Lengkung", 0f, 1f, 0.7f), p("spin", "Kecepatan putar", -2f, 2f, 0.3f)) { """
            float4 fx(float2 uv) {
                float x = uv.x * 2.0 - 1.0;
                float wrap = asin(clamp(x, -1.0, 1.0)) / 3.14159 + 0.5;
                float u = mix(uv.x, wrap, uP.x) + uTime * uP.y * 0.25;
                float shade = mix(1.0, sqrt(max(0.0, 1.0 - x * x)) * 0.75 + 0.25, uP.x);
                return float4(tap(float2(u, uv.y)).rgb * shade, 1.0);
            }""" },
        e("3D", "tunnel", "Terowongan", p("speed", "Kecepatan", -2f, 2f, 0.5f), p("depth", "Kedalaman", 0.1f, 1f, 0.35f)) { """
            float4 fx(float2 uv) {
                float2 d = square(uv);
                float r = max(length(d), 0.001);
                float2 q = float2(atan(d.y, d.x) / 3.14159 + 1.0, uP.y / r + uTime * uP.x);
                return float4(tap(mirrored(q)).rgb * smoothstep(0.0, uP.y * 0.8, r), 1.0);
            }""" },
        e("Lainnya", "vignette", "Vignette", p("strength", "Kekuatan", 0f, 1f, 0.6f), p("size", "Ukuran", 0f, 1f, 0.65f), p("feather", "Kelembutan", 0f, 1f, 0.7f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                float r = length(uv - 0.5) * 1.41421;
                float dim = smoothstep(uP.y - uP.z * 0.55, 1.0, r) * uP.x;
                return float4(c.rgb * (1.0 - dim), c.a);
            }""" },
        e("Lainnya", "rays", "Sinar Radial", p("count", "Jumlah", 3f, 40f, 14f), p("amount", "Kekuatan", 0f, 1f, 0.4f), p("speed", "Putaran", -3f, 3f, 0.4f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                float2 d = square(uv);
                float ray = smoothstep(0.2, 0.9, sin((atan(d.y, d.x) + uTime * uP.z) * floor(uP.x))) * smoothstep(0.05, 0.6, length(d));
                return float4(c.rgb + ray * uP.y, c.a);
            }""" },
        e("Lainnya", "grain", "Bintik Film", p("amount", "Kekuatan", 0f, 1f, 0.35f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                float n = hash(floor(uv * uRes / max(1.0, 2.0 * max(uRes.x, uRes.y) / 1920.0)) + floor(uTime * 24.0) * 17.0);
                return float4(c.rgb + (n - 0.5) * uP.x * 0.5, c.a);
            }""" },
        e("Lainnya", "scanline", "Garis Layar", p("amount", "Kekuatan", 0f, 1f, 0.5f), p("count", "Jumlah garis", 40f, 400f, 160f)) { """
            float4 fx(float2 uv) {
                float4 c = tap(uv);
                float line = 0.5 + 0.5 * sin((uv.y * uP.y - uTime * 4.0) * 6.28318);
                return float4(c.rgb * (1.0 - uP.x * 0.55 * line), c.a);
            }""" },
    )
}
