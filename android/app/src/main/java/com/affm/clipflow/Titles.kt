package com.affm.clipflow

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

val TEXT_MOTIONS = listOf("diam" to "Diam", "pop" to "Muncul", "denyut" to "Denyut", "ketukan" to "Ikut beat", "pudar" to "Pudar")

val SHAPES = listOf(
    "kotak" to "Kotak", "bulat" to "Bulat", "segitiga" to "Segitiga", "bintang" to "Bintang", "hati" to "Hati", "ketupat" to "Ketupat",
    "segienam" to "Segi enam", "cincin" to "Cincin", "panah" to "Panah", "garis" to "Garis", "plus" to "Plus", "balon" to "Balon kata",
)

/** Bentuk dalam kotak -1..1; dipakai di pratinjau, ekspor, dan tombol pilihannya. */
fun shapePath(name: String): Path = Path().apply {
    fun polygon(vararg p: Float) {
        moveTo(p[0], p[1])
        for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
        close()
    }
    fun regular(points: Int, inner: Float) {
        val n = if (inner < 1f) points * 2 else points
        for (i in 0 until n) {
            val r = if (inner < 1f && i % 2 == 1) inner else 1f
            val a = -PI / 2 + 2 * PI * i / n
            val x = (cos(a) * r).toFloat()
            val y = (sin(a) * r).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    when (name) {
        "bulat" -> addCircle(0f, 0f, 1f, Path.Direction.CW)
        "segitiga" -> polygon(0f, -0.95f, 1f, 0.8f, -1f, 0.8f)
        "bintang" -> regular(5, 0.45f)
        "hati" -> {
            moveTo(0f, 0.9f)
            cubicTo(-1.5f, -0.1f, -0.8f, -1.3f, 0f, -0.45f)
            cubicTo(0.8f, -1.3f, 1.5f, -0.1f, 0f, 0.9f)
            close()
        }
        "ketupat" -> polygon(0f, -1f, 0.75f, 0f, 0f, 1f, -0.75f, 0f)
        "segienam" -> regular(6, 1f)
        "cincin" -> {
            addCircle(0f, 0f, 1f, Path.Direction.CW)
            addCircle(0f, 0f, 0.7f, Path.Direction.CCW)
        }
        "panah" -> polygon(-1f, -0.25f, 0.2f, -0.25f, 0.2f, -0.65f, 1f, 0f, 0.2f, 0.65f, 0.2f, 0.25f, -1f, 0.25f)
        "garis" -> addRoundRect(RectF(-1f, -0.07f, 1f, 0.07f), 0.07f, 0.07f, Path.Direction.CW)
        "plus" -> polygon(-0.28f, -1f, 0.28f, -1f, 0.28f, -0.28f, 1f, -0.28f, 1f, 0.28f, 0.28f, 0.28f, 0.28f, 1f, -0.28f, 1f, -0.28f, 0.28f, -1f, 0.28f, -1f, -0.28f, -0.28f, -0.28f)
        "balon" -> {
            addRoundRect(RectF(-1f, -0.8f, 1f, 0.45f), 0.3f, 0.3f, Path.Direction.CW)
            polygon(-0.5f, 0.4f, -0.1f, 0.4f, -0.6f, 0.9f)
        }
        else -> addRoundRect(RectF(-1f, -1f, 1f, 1f), 0.16f, 0.16f, Path.Direction.CW)
    }
}

private val pictures = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

private fun picture(file: String): Bitmap? = pictures.get(file) ?: run {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
    BitmapFactory.decodeFile(file, BitmapFactory.Options().apply { inSampleSize = sample })?.also { pictures.put(file, it) }
}

/** Posisi (0..1) dan ukuran stiker/teks pada waktu t, termasuk hasil lacak. */
fun placeOf(item: TextItem, t: Double): Triple<Float, Float, Float> {
    val path = item.track
    if (path.isEmpty()) return Triple(item.x, item.y, 1f)
    val next = path.indexOfFirst { it.time > t }
    val (x, y, size) = when (next) {
        0 -> Triple(path.first().x, path.first().y, path.first().size)
        -1 -> Triple(path.last().x, path.last().y, path.last().size)
        else -> {
            val a = path[next - 1]
            val b = path[next]
            val s = ((t - a.time) / (b.time - a.time)).toFloat()
            Triple(a.x + (b.x - a.x) * s, a.y + (b.y - a.y) * s, a.size + (b.size - a.size) * s)
        }
    }
    // Geseran manual tetap berlaku sebagai jarak dari titik yang dilacak.
    return Triple(x + item.x - 0.5f, y + item.y - 0.5f, size)
}

/** Gambar semua teks dan stiker yang tampil pada waktu t. */
fun paintTexts(canvas: Canvas, project: Project, width: Int, height: Int, t: Double) {
    project.texts.forEach { item ->
        if (item.hidden || t < item.start || t >= item.end) return@forEach
        val age = (t - item.start).toFloat()
        val (x, y, size) = placeOf(item, t)
        val motion = when (item.motion) {
            "pop" -> ease("pantul", (age / 0.35f).coerceAtMost(1f))
            "denyut" -> 1 + 0.07f * sin(age * 7)
            "ketukan" -> 1 + 0.35f * beatAt(project.beats, t).first
            else -> 1f
        }
        var alpha = item.opacity
        if (item.motion == "pudar") alpha *= minOf(1f, age / 0.4f, (item.end - t).toFloat() / 0.4f).coerceIn(0f, 1f)
        val layer = if (alpha < 0.999f) canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (alpha * 255).toInt()) else -1
        canvas.save()
        canvas.translate(x * width, y * height)
        canvas.scale(motion * size, motion * size)
        canvas.rotate(item.angle)
        if (item.depth) {
            // Ayun perlahan pada sumbu tegak supaya terasa punya ruang.
            val camera = Camera()
            camera.rotateY(sin(age * 1.8f) * 24f)
            camera.rotateX(8f)
            val tilt = Matrix()
            camera.getMatrix(tilt)
            canvas.concat(tilt)
        }
        when {
            item.shape.isNotEmpty() -> drawShape(canvas, item, width)
            item.image != null -> drawPicture(canvas, item, width)
            else -> drawWords(canvas, item, width)
        }
        canvas.restore()
        if (layer >= 0) canvas.restoreToCount(layer)
    }
}

private fun drawShape(canvas: Canvas, item: TextItem, width: Int) {
    val r = item.size * width * 2
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = item.color.toInt() }
    canvas.scale(r, r)
    val path = shapePath(item.shape)
    if (item.depth) {
        val face = paint.color
        paint.color = android.graphics.Color.rgb(android.graphics.Color.red(face) * 2 / 5, android.graphics.Color.green(face) * 2 / 5, android.graphics.Color.blue(face) * 2 / 5)
        for (i in 8 downTo 1) {
            canvas.save()
            canvas.translate(i * 0.018f, i * 0.018f)
            canvas.drawPath(path, paint)
            canvas.restore()
        }
        paint.color = face
    }
    canvas.drawPath(path, paint)
}

private fun drawPicture(canvas: Canvas, item: TextItem, width: Int) {
    val bitmap = picture(item.image!!) ?: return
    val w = item.size * width * 5
    val h = w * bitmap.height / bitmap.width
    canvas.drawBitmap(bitmap, null, RectF(-w / 2, -h / 2, w / 2, h / 2), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
}

private fun drawWords(canvas: Canvas, item: TextItem, width: Int) {
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = item.size * width
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        color = item.color.toInt()
    }
    val box = (width * 0.9f).toInt()
    fun layout() = StaticLayout.Builder.obtain(item.text, 0, item.text.length, paint, box).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
    val words = layout()
    canvas.translate(-box / 2f, -words.height / 2f)
    if (item.depth) {
        // Sisi tebal: tumpukan salinan yang makin gelap di belakang.
        val face = paint.color
        val side = android.graphics.Color.rgb(
            android.graphics.Color.red(face) * 2 / 5, android.graphics.Color.green(face) * 2 / 5, android.graphics.Color.blue(face) * 2 / 5,
        )
        paint.color = if (face == 0xFF111111.toInt()) 0xFF666666.toInt() else side
        val unit = paint.textSize * 0.018f
        for (i in 8 downTo 1) {
            canvas.save()
            canvas.translate(i * unit, i * unit)
            words.draw(canvas)
            canvas.restore()
        }
        paint.color = face
    } else {
        paint.setShadowLayer(paint.textSize * 0.14f, 0f, paint.textSize * 0.05f, 0xCC000000.toInt())
    }
    words.draw(canvas)
}
