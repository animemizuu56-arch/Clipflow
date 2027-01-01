package com.affm.clipflow

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Word(val text: String, val start: Double, val end: Double)

/** Subtitle otomatis: suara diambil di HP, dipotong per menit, lalu ditulis oleh AI di server. */
object Subtitles {
    const val MAX_SECONDS = 600.0
    private const val PIECE_US = 30_000_000L

    /** Kumpulkan kata menjadi baris pendek yang enak dibaca. */
    fun lines(words: List<Word>, duration: Double): List<TextItem> {
        val groups = mutableListOf<MutableList<Word>>()
        words.filter { it.text.isNotBlank() && it.start < duration }.sortedBy { it.start }.forEach { word ->
            val group = groups.lastOrNull()
            val fits = group != null && group.size < 6 && word.start - group.last().end < 0.6 && word.end - group.first().start < 3.2 &&
                group.sumOf { it.text.length + 1 } + word.text.length <= 30 && group.last().text.last() !in ".?!"
            if (fits) group!!.add(word) else groups.add(mutableListOf(word))
        }
        return groups.mapIndexed { i, group ->
            val start = group.first().start.coerceAtLeast(0.0)
            val next = groups.getOrNull(i + 1)?.first()?.start ?: duration
            // Tahan sebentar setelah kata terakhir, tanpa menabrak baris berikutnya.
            val end = minOf(maxOf(group.last().end + 0.25, start + 0.5), maxOf(next, start + 0.2), duration)
            TextItem(text = group.joinToString(" ") { it.text }, start = start, end = end, y = 0.8f, size = 0.055f, sub = true)
        }.filter { it.end > it.start }
    }

    /**
     * Baris lirik ketikan sendiri diberi waktu: mengikuti penanda bila cukup, kalau tidak dibagi
     * sesuai panjang baris di rentang ucapan yang sudah terdeteksi (atau seluruh video).
     */
    fun fromText(text: String, markers: List<Double>, duration: Double, found: List<TextItem>): List<TextItem> {
        val rows = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (rows.isEmpty() || duration <= 0) return emptyList()
        val from = found.minOfOrNull { it.start } ?: 0.0
        val until = found.maxOfOrNull { it.end } ?: duration
        val starts = if (markers.size >= rows.size) markers.take(rows.size) else {
            val total = rows.sumOf { it.length }.toDouble()
            var passed = 0
            rows.map { row -> (from + (until - from) * passed / total).also { passed += row.length } }
        }
        val last = if (markers.size > rows.size) markers[rows.size] else maxOf(until, starts.last() + 2.0)
        val style = found.firstOrNull()
        return rows.mapIndexed { i, row ->
            val end = minOf(starts.getOrNull(i + 1) ?: last, duration)
            TextItem(text = row.take(120), start = starts[i], end = end, y = style?.y ?: 0.8f, size = style?.size ?: 0.055f, color = style?.color ?: 0xFFFFFFFF, sub = true)
        }.filter { it.end > it.start }
    }

    suspend fun make(context: Context, project: Project, fromMusic: Boolean, language: String, status: (String) -> Unit): List<TextItem> {
        val folder = File(context.cacheDir, "subtitle").apply { mkdirs() }
        try {
            folder.listFiles()?.forEach { it.delete() }
            val audio = File(folder, "suara.m4a")
            Exporter.audio(context, project, fromMusic, audio)
            val pieces = withContext(Dispatchers.IO) { split(audio, folder) }
            val words = mutableListOf<Word>()
            pieces.forEachIndexed { i, (file, offset) ->
                status("Menulis subtitle ${i + 1}/${pieces.size}...")
                val answer = withContext(Dispatchers.IO) {
                    try {
                        var reply = Cloud.post("/subtitle?bahasa=$language", file.readBytes(), "audio/mp4")
                        // Server membatasi permintaan per menit; audio panjang menunggu sebentar.
                        var tries = 0
                        while (reply.optString("error").startsWith("Terlalu cepat") && tries++ < 5) {
                            kotlinx.coroutines.delay(15_000)
                            reply = Cloud.post("/subtitle?bahasa=$language", file.readBytes(), "audio/mp4")
                        }
                        reply
                    } catch (e: IOException) {
                        throw IOException(Cloud.explain(e), e)
                    }
                }
                val list = answer.optJSONArray("words") ?: throw IOException(answer.optString("error", "Subtitle gagal dibuat."))
                for (n in 0 until list.length()) {
                    val w = list.getJSONObject(n)
                    words.add(Word(w.getString("w"), offset + w.getDouble("s"), offset + w.getDouble("e")))
                }
            }
            return lines(words, project.duration)
        } finally {
            folder.listFiles()?.forEach { it.delete() }
        }
    }

    /** Potong berkas AAC per 30 detik tanpa mengodekan ulang. Hasil: berkas dan detik mulainya. */
    private fun split(source: File, folder: File): List<Pair<File, Double>> {
        val extractor = MediaExtractor()
        val pieces = mutableListOf<Pair<File, Double>>()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(source.path)
            val track = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!!.startsWith("audio/") }
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val buffer = ByteBuffer.allocate(1 shl 18)
            val info = MediaCodec.BufferInfo()
            var out = 0
            var origin = 0L
            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val time = extractor.sampleTime
                if (muxer == null || time - origin >= PIECE_US) {
                    muxer?.let { it.stop(); it.release() }
                    val file = File(folder, "bagian-${pieces.size}.m4a")
                    origin = time
                    muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    out = muxer.addTrack(format)
                    muxer.start()
                    pieces.add(file to time / 1_000_000.0)
                }
                info.set(0, size, (time - origin).coerceAtLeast(0), MediaCodec.BUFFER_FLAG_KEY_FRAME)
                muxer.writeSampleData(out, buffer, info)
                extractor.advance()
            }
            muxer?.let { it.stop() }
        } finally {
            muxer?.release()
            extractor.release()
        }
        return pieces
    }
}
