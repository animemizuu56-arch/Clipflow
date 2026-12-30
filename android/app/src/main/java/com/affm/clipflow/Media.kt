package com.affm.clipflow

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Penyimpanan proyek: tiap proyek satu folder berisi project.json dan salinan medianya. */
class Store(private val context: Context) {
    private val root get() = File(context.filesDir, "projects").apply { mkdirs() }
    fun folder(id: String) = File(root, id).apply { mkdirs() }

    fun load(): List<Project> = root.listFiles().orEmpty().mapNotNull { dir ->
        runCatching { projectFromJson(org.json.JSONObject(File(dir, "project.json").readText())) }.getOrNull()
    }.sortedByDescending { it.updatedAt }

    fun save(project: Project) {
        val target = File(folder(project.id), "project.json")
        val temp = File(target.path + ".tmp")
        temp.writeText(project.toJson().toString())
        temp.renameTo(target)
    }

    fun delete(id: String) {
        folder(id).deleteRecursively()
    }

    fun size(): Long = root.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun name(uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use {
            val i = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && it.moveToFirst()) return it.getString(i) ?: "media"
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "media"
    }

    /** Salin ke folder proyek supaya draf tetap bisa dibuka setelah aplikasi ditutup. */
    fun copy(projectId: String, uri: Uri): File {
        val extension = name(uri).substringAfterLast('.', "").take(5).filter { it.isLetterOrDigit() }
        val file = File(folder(projectId), newId() + if (extension.isEmpty()) "" else ".$extension")
        context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
        return file
    }

    fun clip(projectId: String, uri: Uri): Clip {
        val file = copy(projectId, uri)
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            fun number(key: Int) = r.extractMetadata(key)?.toIntOrNull() ?: 0
            val ms = number(MediaMetadataRetriever.METADATA_KEY_DURATION)
            require(ms > 0 && r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes") { "File ini bukan video yang bisa dibaca." }
            var w = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            var h = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val rotation = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            if (rotation == 90 || rotation == 270) w = h.also { h = w }
            return Clip(file = file.path, length = ms / 1000.0, width = w, height = h)
        } catch (e: Exception) {
            file.delete()
            throw e
        } finally {
            r.release()
        }
    }

    /** Simpan hasil ke galeri (Android 10+). Mengembalikan false bila harus dipilih manual. */
    fun saveToGallery(video: File, title: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, title)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/ClipFlow")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        return runCatching {
            resolver.openOutputStream(uri)!!.use { out -> video.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        }.onFailure { resolver.delete(uri, null, null) }.isSuccess
    }
}

object Thumbs {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    // Dekode video berat; batasi agar gulir tetap mulus.
    private val gate = Semaphore(2)

    private fun key(file: String, second: Int) = "$file@$second"
    fun peek(file: String, second: Int): Bitmap? = cache.get(key(file, second))

    suspend fun get(file: String, second: Int): Bitmap? = peek(file, second) ?: gate.withPermit {
        withContext(Dispatchers.IO) {
            peek(file, second) ?: run {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(file)
                    val us = second * 1_000_000L
                    val frame = runCatching { r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 160, 160) }.getOrNull()
                        ?: runCatching { r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }.getOrNull()
                    frame?.also { cache.put(key(file, second), it) }
                } catch (_: Exception) {
                    null
                } finally {
                    r.release()
                }
            }
        }
    }
}

/** Gambar teks pada bingkai transparan; hasil yang sama dipakai pratinjau dan ekspor. */
fun drawTexts(texts: List<TextItem>, width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    texts.forEach { item ->
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = item.size * width
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = item.color.toInt()
            setShadowLayer(textSize * 0.14f, 0f, textSize * 0.05f, 0xCC000000.toInt())
        }
        val box = (width * 0.9f).toInt()
        val layout = StaticLayout.Builder.obtain(item.text, 0, item.text.length, paint, box).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        canvas.save()
        canvas.translate((width - box) / 2f, item.y * height - layout.height / 2f)
        layout.draw(canvas)
        canvas.restore()
    }
    return bitmap
}
