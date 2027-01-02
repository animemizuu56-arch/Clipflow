@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.affm.clipflow

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.media3.common.Effect

/**
 * Efek klip dihitung di GPU. Badan shader yang sama dipakai sebagai AGSL (pratinjau, Android 13+)
 * dan GLSL (ekspor, serta pratinjau Android lama), supaya hasilnya sama.
 */
private const val HEADER = """
uniform float2 uRes;
uniform float4 uP;
uniform float uTime;

float2 mirrored(float2 p) { return float2(1.0) - abs(mod(p, float2(2.0)) - float2(1.0)); }
float unit() { return max(uRes.x, uRes.y) / 1920.0 / uRes.x; }
float luma(float3 c) { return dot(c, float3(0.2126, 0.7152, 0.0722)); }
float chroma(float3 c) { return max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b)); }
float hueOf(float3 c) {
    float high = max(c.r, max(c.g, c.b));
    float span = chroma(c);
    if (span < 0.001) return 0.0;
    float h = high == c.r ? (c.g - c.b) / span : (high == c.g ? (c.b - c.r) / span + 2.0 : (c.r - c.g) / span + 4.0);
    return fract(h / 6.0);
}
float3 turnHue(float3 c, float turn) {
    float a = turn * 6.28318;
    float3 k = float3(0.57735);
    return c * cos(a) + cross(k, c) * sin(a) + k * dot(k, c) * (1.0 - cos(a));
}
float hash(float2 p) { return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453); }
float2 disc(float i, float n) {
    float r = sqrt((i + 0.5) / n);
    float a = i * 2.39996;
    return float2(cos(a), sin(a) * uRes.x / uRes.y) * r;
}
float2 spin(float2 p, float a) { return float2(cos(a) * p.x - sin(a) * p.y, sin(a) * p.x + cos(a) * p.y); }
float2 square(float2 uv) { float2 d = uv - 0.5; d.x *= uRes.x / uRes.y; return d; }
float2 unsquare(float2 d) { d.x *= uRes.y / uRes.x; return d + 0.5; }
"""

/** AGSL untuk pratinjau Android 13+. */
fun EffectDefinition.agsl(): String = "uniform shader image;\n" + HEADER.replace(
    "float unit()", "float4 tap(float2 q) { return float4(image.eval(mirrored(q) * uRes)); }\nfloat unit()",
) + shader + "\nhalf4 main(float2 coord) { return half4(clamp(fx(coord / uRes), 0.0, 1.0)); }\n"

/** GLSL untuk ekspor. */
fun EffectDefinition.glsl(): String =
    "precision highp float;\n#define float2 vec2\n#define float3 vec3\n#define float4 vec4\nuniform sampler2D uTex;\nvarying vec2 vUv;\n" +
        HEADER.replace("float unit()", "float4 tap(float2 q) { vec2 m = mirrored(q); return texture2D(uTex, vec2(m.x, 1.0 - m.y)); }\nfloat unit()") +
        // Semua uniform harus terpakai, kalau tidak GlProgram menolak mengisinya.
        shader + "\nvoid main() { vec4 c = fx(vec2(vUv.x, 1.0 - vUv.y)); if (uTime < -1.0e6) c = vec4(uP.x, uRes.x, uTime, 1.0); gl_FragColor = clamp(c, 0.0, 1.0); }\n"

/** Satu efek klip pratinjau sebagai RenderEffect. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
fun EffectDefinition.preview(shader: RuntimeShader, values: Map<String, Float>, time: Double, width: Float, height: Float): RenderEffect {
    shader.setFloatUniform("uRes", width, height)
    shader.setFloatUniform("uP", pack(values))
    shader.setFloatUniform("uTime", time.toFloat())
    return RenderEffect.createRuntimeShaderEffect(shader, "image")
}

object EffectRenderer {
    /** Efek Media3 untuk tumpukan efek klip, berurutan dari atas daftar. */
    fun build(clip: Clip, timeInClip: (Long) -> Double): List<Effect> = clip.effects.filter { it.enabled }.mapNotNull { layer ->
        val definition = EffectCatalog.definition(layer.type) ?: return@mapNotNull null
        ShaderEffect(definition.glsl()) { program, us, size ->
            val time = timeInClip(us)
            val values = layer.valuesAt(time)
            program.setFloatsUniform("uRes", size)
            // Di luar rentang waktunya efek dibuat netral dengan melewati shader.
            program.setFloatsUniform("uP", definition.pack(values))
            program.setFloatUniform("uTime", time.toFloat())
            values.isNotEmpty()
        }
    }
}
