package com.affm.clipflow

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Penyimpanan proyek: tiap proyek satu folder berisi project.json dan salinan medianya. */
class Store(private val context: Context) {
    private val PHOTO_SECONDS = 12.0

    private val root get() = File(context.filesDir, "projects").apply { mkdirs() }
    fun folder(id: String) = File(root, id).apply { mkdirs() }

    fun load(): List<Project> = root.listFiles().orEmpty().mapNotNull { dir ->
        runCatching { projectFromJson(org.json.JSONObject(File(dir, "project.json").readText())) }.getOrNull()
    }.sortedByDescending { it.updatedAt }

    fun save(project: Project) {
        val target = File(folder(project.id), "project.json")
        val temp = File(target.path + ".tmp")
        try {
            FileOutputStream(temp).use { output ->
                output.write(project.toJson().toString().toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } catch (error: Exception) {
            temp.delete()
            throw error
        }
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
        val directory = folder(projectId)
        val file = File(directory, newId() + if (extension.isEmpty()) "" else ".$extension")
        val temp = File(directory, file.name + ".part")
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Media tidak bisa dibuka.")
            input.use { source ->
                FileOutputStream(temp).use { output ->
                    source.copyTo(output)
                    output.fd.sync()
                }
            }
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), file.toPath())
            }
            return file
        } catch (error: Exception) {
            temp.delete()
            file.delete()
            throw error
        }
    }

    fun isPicture(uri: Uri): Boolean =
        context.contentResolver.getType(uri)?.startsWith("image/") == true || name(uri).substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "png", "webp", "heic")

    /** Foto diluruskan sesuai EXIF, diperkecil secukupnya, lalu dijadikan klip video diam. */
    suspend fun picture(projectId: String, uri: Uri): Clip {
        val directory = folder(projectId)
        val image = File(directory, newId() + ".jpg")
        val output = File(directory, newId() + ".mp4")
        try {
            val (width, height) = withContext(Dispatchers.IO) {
                val bitmap = decode(uri)
                FileOutputStream(image).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 94, it) }
                val scale = minOf(1f, 1920f / maxOf(bitmap.width, bitmap.height))
                // Ukuran kelipatan 16 diterima semua pengode video.
                fun fit(v: Int) = ((v * scale).toInt() / 16 * 16).coerceAtLeast(64)
                fit(bitmap.width) to fit(bitmap.height)
            }
            Exporter.stillVideo(context, image, width, height, PHOTO_SECONDS, output)
            return Clip(file = output.path, length = PHOTO_SECONDS, end = 3.0, width = width, height = height, photo = true)
        } catch (e: Exception) {
            output.delete()
            throw e
        } finally {
            image.delete()
        }
    }

    private fun decode(uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) {
            return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) / 2400).coerceAtLeast(1))
            }
        }
        val options = android.graphics.BitmapFactory.Options()
        options.inJustDecodeBounds = true
        context.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it, null, options) }
        options.inSampleSize = (maxOf(options.outWidth, options.outHeight) / 2400).coerceAtLeast(1)
        options.inJustDecodeBounds = false
        return requireNotNull(context.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it, null, options) }) { "Foto tidak bisa dibuka." }
    }

    fun savePicture(bitmap: Bitmap): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "ClipFlow-${System.currentTimeMillis()}.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ClipFlow")
        }
        val resolver = context.contentResolver
        return runCatching {
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
            resolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        }.isSuccess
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

