package com.affm.clipflow

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Warna dua ujung tiap ubin kategori. */
private val TILES = mapOf(
    "Warna & Cahaya" to (0xFF7A3B8F to 0xFF2E3A6E), "Blur" to (0xFF3E6E73 to 0xFF6B4E57), "Distorsi" to (0xFF1F5673 to 0xFF232A44),
    "Gerak" to (0xFF2F5D4E to 0xFF232A44), "Ulangi" to (0xFF5A2E6B to 0xFF1F3A5F), "Matte" to (0xFF6B3A3A to 0xFF2A3350),
    "3D" to (0xFF454B5C to 0xFF1C2030), "Lainnya" to (0xFF6E5A2E to 0xFF2A2E3F),
)

/** Gambar contoh buatan sendiri: langit, matahari, bola hijau, dan lantai petak. */
private val sample: Bitmap by lazy {
    val size = 240
    Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, size.toFloat(), 0xFF3B6FD8.toInt(), 0xFFF2A65A.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        paint.shader = null
        paint.color = 0xFFFFF1B8.toInt()
        canvas.drawCircle(168f, 68f, 34f, paint)
        for (x in 0 until 8) for (y in 0 until 3) {
            paint.color = if ((x + y) % 2 == 0) 0xFF2B2E3B.toInt() else 0xFFE8E4DA.toInt()
            canvas.drawRect(x * 30f, 165f + y * 25f, x * 30f + 30f, 190f + y * 25f, paint)
        }
        paint.color = 0xFF2FB95A.toInt()
        canvas.drawCircle(86f, 128f, 52f, paint)
        paint.color = 0xFFE0475B.toInt()
        canvas.drawRoundRect(132f, 112f, 196f, 176f, 12f, 12f, paint)
    }
}

/** Contoh kecil sebuah efek, dihitung dengan shader yang sama dengan hasilnya. */
@Composable
private fun Thumbnail(definition: EffectDefinition) {
    val shader = remember(definition.id) { if (Build.VERSION.SDK_INT >= 33) RuntimeShader(definition.agsl()) else null }
    val picture = remember { sample.asImageBitmap() }
    Image(
        picture, null,
        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).graphicsLayer {
            clip = true
            if (Build.VERSION.SDK_INT >= 33 && shader != null) {
                renderEffect = definition.preview(shader, definition.defaults, 0.35, size.width, size.height).asComposeRenderEffect()
            }
        },
        contentScale = ContentScale.FillBounds,
    )
}

/**
 * Penjelajah efek: daftar efek yang dipakai, ubin kategori, isi kategori, lalu pengatur satu efek.
 * Semua tersusun ke bawah, jadi cukup digeser satu arah.
 */
@Composable
internal fun EffectBrowser(model: AppViewModel, project: Project, preview: Preview, clip: Clip) {
    var category by rememberSaveable(clip.id) { mutableStateOf<String?>(null) }
    var selected by rememberSaveable(clip.id) { mutableStateOf<String?>(null) }
    val index = project.clips.indexOfFirst { it.id == clip.id }.coerceAtLeast(0)
    val layer = clip.effects.firstOrNull { it.id == selected }
    val definition = layer?.let { EffectCatalog.definition(it.type) }
    val open = category

    when {
        layer != null && definition != null -> EffectEditor(model, project, preview, clip, index, layer, definition) { selected = null }
        open != null -> {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RoundBtn(Ic.ArrowLeft, "Kembali ke kategori") { category = null }
                Txt(open, 16, FontWeight.Bold)
            }
            EffectCatalog.inCategory(open).chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { effect ->
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).semantics { contentDescription = "Efek ${effect.name}" }.clickable {
                                preview.pause()
                                model.addEffect(clip.id, effect.id)
                                selected = model.project?.clips?.firstOrNull { it.id == clip.id }?.effects?.lastOrNull()?.id
                                category = null
                            },
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Thumbnail(effect)
                            Txt(effect.name, 12, modifier = Modifier.fillMaxWidth(), lines = 2, align = TextAlign.Center)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        else -> {
            clip.effects.forEachIndexed { i, item ->
                val name = EffectCatalog.definition(item.type)?.name ?: item.type
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Ink.raised).clickable { selected = item.id }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt(name, 14, FontWeight.SemiBold, lines = 1)
                        Txt(if (!item.enabled) "Dimatikan" else "Ketuk untuk mengatur", 11, color = Ink.muted)
                    }
                    RoundBtn(Ic.ArrowLeft, "Naikkan $name", Modifier.graphicsLayer { rotationZ = 90f }, enabled = i > 0) { model.moveEffect(clip.id, item.id, -1) }
                    RoundBtn(Ic.Trash, "Hapus $name") { model.removeEffect(clip.id, item.id) }
                }
            }
            EffectCatalog.categories.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { name ->
                        val (from, to) = TILES.getValue(name)
                        Box(
                            Modifier.weight(1f).height(72.dp).clip(RoundedCornerShape(14.dp))
                                .background(Brush.linearGradient(listOf(Color(from), Color(to)))).clickable { category = name },
                            Alignment.Center,
                        ) { Txt(name, 15, FontWeight.Bold, align = TextAlign.Center) }
                    }
                }
            }
            if (Build.VERSION.SDK_INT < 33) Txt("Contoh bergambar efek tampil di Android 13 ke atas.", 11, color = Ink.muted)
        }
    }
}

@Composable
private fun EffectEditor(
    model: AppViewModel, project: Project, preview: Preview, clip: Clip, index: Int,
    layer: EffectLayer, definition: EffectDefinition, back: () -> Unit,
) {
    val local = (preview.time - project.startOf(index)).coerceIn(0.0, clip.duration)
    val values = layer.copy(enabled = true, start = 0.0, end = Double.MAX_VALUE).valuesAt(local)
    val here = layer.keyframes.firstOrNull { abs(it.time - local) < 0.08 }
    var sliding by remember(layer.id) { mutableStateOf(false) }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RoundBtn(Ic.ArrowLeft, "Kembali ke daftar efek", onClick = back)
        Txt(definition.name, 16, FontWeight.Bold, modifier = Modifier.weight(1f), lines = 1)
        Btn(if (layer.enabled) "Nyala" else "Mati", style = if (layer.enabled) Style.PRIMARY else Style.SECONDARY) { model.toggleEffect(clip.id, layer.id) }
        RoundBtn(Ic.Trash, "Hapus efek ini") { model.removeEffect(clip.id, layer.id); back() }
    }

    definition.parameters.forEach { parameter ->
        val value = values[parameter.id] ?: parameter.default
        Txt("${parameter.label}  ${if (parameter.maximum - parameter.minimum > 20) "%.0f".format(value) else "%.2f".format(value)}", 13)
        ThinSlider(value, parameter.minimum..parameter.maximum, { if (sliding) { sliding = false; model.commit() } }) { next ->
            val current = model.project ?: return@ThinSlider
            if (!sliding) { model.checkpoint(); sliding = true }
            preview.pause()
            model.change(current.update(clip.id) { c ->
                c.copy(effects = c.effects.map { old ->
                    if (old.id != layer.id) old
                    // Tanpa titik: nilai tetap. Sudah ada titik: perubahan masuk ke titik pada detik ini.
                    else if (old.keyframes.isEmpty()) old.copy(parameters = old.parameters + (parameter.id to next))
                    else {
                        val at = old.keyframes.firstOrNull { abs(it.time - local) < 0.08 }?.time ?: local
                        val frame = EffectKeyframe(at, values + (parameter.id to next))
                        old.copy(keyframes = (old.keyframes.filterNot { it.time == at } + frame).sortedBy { it.time })
                    }
                })
            })
        }
    }

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Btn(if (here != null) "Titik ada di sini" else "Tambah titik", Modifier.weight(1f), icon = Ic.Diamond, enabled = here == null) {
            model.setEffectKeyframe(clip.id, layer.id, local)
        }
        Btn("Hapus titik", Modifier.weight(1f), Style.SECONDARY, enabled = here != null) {
            model.updateEffect(clip.id, layer.id) { it.copy(keyframes = it.keyframes - here!!) }
        }
    }
    Txt("${layer.keyframes.size} titik. Tambah titik, geser ke detik lain, lalu ubah nilainya supaya efek bergerak.", 12, color = Ink.muted)
}
