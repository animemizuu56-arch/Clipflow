package com.affm.clipflow

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.media3.common.Effect
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renderer bersama untuk preview ExoPlayer dan Media3 Transformer.
 * Semua efek di sini dipakai oleh preview dan ekspor agar hasilnya konsisten.
 */
object EffectRenderer {
    /** Effect types with a native preview/export implementation. */
    val supportedTypes = setOf("blur", "shake", "vignette")

    fun build(clip: Clip, timeInClip: (Long) -> Double): List<Effect> {
        val rendered = mutableListOf<Effect>()

        clip.effects.filter { it.enabled }.forEach { layer ->
            when (layer.type) {
                "blur" -> {
                    // GaussianBlur adalah efek GPU Media3 yang sama pada preview dan ekspor.
                    val values = layer.valuesAt(0.0)
                    val radius = values["radius"] ?: 0f
                    val quality = values["quality"] ?: 2f
                    if (radius > 0.1f && values.isNotEmpty()) {
                        rendered.add(GaussianBlur(radius, quality.coerceIn(1f, 3f)))
                    }
                }
                "shake" -> {
                    rendered.add(MatrixTransformation { presentationTimeUs ->
                        val time = timeInClip(presentationTimeUs)
                        val values = layer.valuesAt(time)
                        if (values.isEmpty()) {
                            Matrix()
                        } else {
                            val intensity = (values["intensity"] ?: 0f).coerceIn(0f, 1f)
                            val frequency = (values["frequency"] ?: 12f).coerceIn(1f, 30f)
                            val rotation = (values["rotation"] ?: 0f).coerceIn(0f, 20f)
                            val phase = time.toFloat() * frequency * 6.2831855f
                            Matrix().apply {
                                postTranslate(
                                    sin(phase) * intensity * 0.035f,
                                    cos(phase * 0.83f) * intensity * 0.025f,
                                )
                                postRotate(sin(phase * 0.71f) * rotation * intensity)
                            }
                        }
                    })
                }
                "vignette" -> {
                    val overlay = object : BitmapOverlay() {
                        private val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
                        private val canvas = Canvas(bitmap)
                        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                        private var lastKey: List<Int>? = null

                        override fun getBitmap(presentationTimeUs: Long): Bitmap {
                            val values = layer.valuesAt(timeInClip(presentationTimeUs))
                            val strength = (values["strength"] ?: 0f).coerceIn(0f, 1f)
                            val size = (values["size"] ?: 0.65f).coerceIn(0f, 1f)
                            val feather = (values["feather"] ?: 0.7f).coerceIn(0f, 1f)
                            val key = listOf(
                                (strength * 255).toInt(),
                                (size * 1000).toInt(),
                                (feather * 1000).toInt(),
                            )
                            if (key != lastKey) {
                                lastKey = key
                                bitmap.eraseColor(Color.TRANSPARENT)
                                if (strength > 0.001f && values.isNotEmpty()) {
                                    val radius = 362f
                                    val inner = (size - feather * 0.55f).coerceIn(0f, 0.99f)
                                    paint.shader = RadialGradient(
                                        256f,
                                        256f,
                                        radius,
                                        intArrayOf(Color.TRANSPARENT, Color.argb(key[0], 0, 0, 0)),
                                        floatArrayOf(inner, 1f),
                                        Shader.TileMode.CLAMP,
                                    )
                                    canvas.drawRect(0f, 0f, 512f, 512f, paint)
                                    paint.shader = null
                                }
                            }
                            return bitmap
                        }
                    }
                    rendered.add(OverlayEffect(mutableListOf<TextureOverlay>(overlay)))
                }
            }
        }
        return rendered
    }
}
