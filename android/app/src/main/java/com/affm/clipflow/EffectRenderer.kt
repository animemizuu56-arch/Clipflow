package com.affm.clipflow

import android.graphics.Matrix
import androidx.media3.common.Effect
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.MatrixTransformation
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renderer bersama untuk preview ExoPlayer dan Media3 Transformer.
 * Saat ini Blur memakai parameter tetap; Shake membaca nilai keyframe per frame.
 */
object EffectRenderer {
    /** Effect types with a native preview/export implementation. */
    val supportedTypes = setOf("blur", "shake")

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
                        val values = layer.valuesAt(timeInClip(presentationTimeUs))
                        if (values.isEmpty()) {
                            Matrix()
                        } else {
                            val intensity = (values["intensity"] ?: 0f).coerceIn(0f, 1f)
                            val frequency = (values["frequency"] ?: 12f).coerceIn(1f, 30f)
                            val rotation = (values["rotation"] ?: 0f).coerceIn(0f, 20f)
                            val t = timeInClip(presentationTimeUs).toFloat()
                            val phase = t * frequency * 6.2831855f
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
            }
        }
        return rendered
    }
}
