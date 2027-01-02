@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.affm.clipflow

import android.content.Context
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.opengl.GLES20
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram

/**
 * Efek JJ dihitung di GPU. Satu badan shader dipakai dua kali: sebagai AGSL untuk pratinjau
 * (Android 13+) dan sebagai GLSL untuk ekspor, supaya hasilnya sama.
 */
private const val BODY = """
uniform float2 uRes;
uniform float4 uMove;
uniform float4 uBlur;
uniform float4 uWarp;

float2 mirrored(float2 p) { return float2(1.0) - abs(mod(p, float2(2.0)) - float2(1.0)); }
"""

private const val MAIN = """
float2 place(float2 uv) {
    float aspect = uRes.x / uRes.y;
    float2 p = uv - float2(0.5);
    p.x *= aspect;
    float c = cos(uMove.w);
    float s = sin(uMove.w);
    p = float2(c * p.x + s * p.y, c * p.y - s * p.x);
    float r = length(p);
    p *= 1.0 - uWarp.x * (1.0 - smoothstep(0.0, 0.55, r));
    p.x /= aspect;
    return p / uMove.z - uMove.xy + float2(0.5);
}

float4 effect(float2 screen) {
    float2 uv = screen;
    float half_ = 0.0;
    if (uWarp.w > 0.5) {
        half_ = uv.y < 0.5 ? 1.0 : 2.0;
        uv.y = uv.y < 0.5 ? uv.y + 0.25 : uv.y - 0.25;
    }
    if (uWarp.y > 0.0) {
        float band = floor(uv.y * 14.0);
        float noise = fract(sin(band * 91.7 + uWarp.z * 13.1) * 437.5);
        if (noise > 0.55) uv.x += (noise - 0.78) * 0.4 * uWarp.y;
    }
    float2 base = place(uv);
    float2 centre = float2(0.5);
    float4 sum = float4(0.0);
    for (int i = 0; i < 9; i++) {
        float k = float(i) / 8.0 - 0.5;
        float2 q = centre + (base - centre) * (1.0 - uBlur.z * 0.22 * k) + uBlur.xy * k;
        float4 mid = tap(q);
        mid.r = tap(q + float2(uBlur.w, 0.0)).r;
        mid.b = tap(q - float2(uBlur.w, 0.0)).b;
        sum += mid;
    }
    sum /= 9.0;
    if (half_ > 1.5) sum.rgb = (sum.rgb - float3(0.5)) * 1.18 + float3(0.46);
    else if (half_ > 0.5) sum.rgb = sum.rgb * 0.9 + float3(0.11);
    return float4(clamp(sum.rgb, 0.0, 1.0), 1.0);
}
"""

private const val AGSL = "uniform shader image;\n" + BODY +
    "float4 tap(float2 q) { return float4(image.eval(mirrored(q) * uRes)); }\n" + MAIN +
    "half4 main(float2 coord) { return half4(effect(coord / uRes)); }\n"

private const val GLSL = "precision highp float;\n#define float2 vec2\n#define float3 vec3\n#define float4 vec4\nuniform sampler2D uTex;\nvarying vec2 vUv;\n" + BODY +
    "float4 tap(float2 q) { float2 m = mirrored(q); return texture2D(uTex, vec2(m.x, 1.0 - m.y)); }\n" + MAIN +
    "void main() { gl_FragColor = effect(vec2(vUv.x, 1.0 - vUv.y)); }\n"

private const val VERTEX = "attribute vec4 aFramePosition;\nvarying vec2 vUv;\nvoid main() { gl_Position = aFramePosition; vUv = aFramePosition.xy * 0.5 + 0.5; }\n"

private fun Fx.move() = floatArrayOf(x, y, zoom, Math.toRadians(rotation.toDouble()).toFloat())
private fun Fx.blur() = floatArrayOf(blurX, blurY, radial, split)
private fun Fx.warp() = floatArrayOf(bulge, slice, seed, if (twin) 1f else 0f)

/** Pratinjau: satu shader dipakai ulang, nilainya diganti tiap bingkai. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class PreviewFx {
    private val shader = RuntimeShader(AGSL)
    fun effect(fx: Fx, width: Float, height: Float): RenderEffect {
        shader.setFloatUniform("uRes", width, height)
        shader.setFloatUniform("uMove", fx.move())
        shader.setFloatUniform("uBlur", fx.blur())
        shader.setFloatUniform("uWarp", fx.warp())
        return RenderEffect.createRuntimeShaderEffect(shader, "image")
    }
}

/** Ekspor: efek Media3 dengan shader yang sama. */
class FxEffect(private val at: (Long) -> Fx) : ShaderEffect(GLSL, { program, us, size ->
    val fx = at(us)
    program.setFloatsUniform("uRes", size)
    program.setFloatsUniform("uMove", fx.move())
    program.setFloatsUniform("uBlur", fx.blur())
    program.setFloatsUniform("uWarp", fx.warp())
    true
})

private const val PASS = "precision highp float;\nuniform sampler2D uTex;\nvarying vec2 vUv;\nvoid main() { gl_FragColor = texture2D(uTex, vUv); }\n"

/** Satu lintasan shader GLSL. [fill] mengisi uniform; false berarti bingkai diteruskan apa adanya. */
open class ShaderEffect(private val fragment: String, private val fill: (GlProgram, Long, FloatArray) -> Boolean) : GlEffect {
    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram = object : BaseGlShaderProgram(useHdr, 1) {
        private fun compile(source: String) = try {
            GlProgram(VERTEX, source).apply {
                setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
            }
        } catch (e: GlUtil.GlException) {
            throw VideoFrameProcessingException(e)
        }
        private val program = compile(fragment)
        private val pass = compile(PASS)
        private var size = floatArrayOf(1f, 1f)

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            size = floatArrayOf(inputWidth.toFloat(), inputHeight.toFloat())
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                program.use()
                val on = fill(program, presentationTimeUs, size)
                val used = if (on) program else pass.also { it.use() }
                used.setSamplerTexIdUniform("uTex", inputTexId, 0)
                used.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                GlUtil.checkGlError()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try {
                program.delete()
                pass.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
    }
}
