@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.affm.clipflow

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

object Exporter {
    fun size(ratio: String, short: Int): Pair<Int, Int> {
        fun even(v: Double) = (v / 2).roundToInt() * 2
        return when (ratio) {
            "16:9" -> even(short * 16.0 / 9) to short
            "1:1" -> short to short
            "4:5" -> short to even(short * 5.0 / 4)
            else -> short to even(short * 16.0 / 9)
        }
    }

    private fun hasAudio(file: String): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file)
            (0 until extractor.trackCount).any { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        } finally {
            extractor.release()
        }
    }

    private fun millis(file: String): Long {
        val r = android.media.MediaMetadataRetriever()
        return try {
            r.setDataSource(file)
            r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
        } finally {
            r.release()
        }
    }

    private fun video(project: Project, index: Int, offset: Double, w: Int, h: Int): List<Effect> {
        val clip = project.clips[index]
        val layout = if (project.fit == "pad") Presentation.LAYOUT_SCALE_TO_FIT else Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
        // Batasi 30 fps di hasil. Penjatuh bingkai bawaan kehabisan tekstur bila digabung efek kecepatan,
        // jadi klip yang diubah kecepatannya memakai versi sederhana.
        val drop = when {
            clip.speed == 1f -> FrameDropEffect.createDefaultFrameDropEffect(30f)
            clip.speed > 1f -> FrameDropEffect.createSimpleFrameDropEffect(30f, 30f / clip.speed)
            else -> null
        }
        val effects = mutableListOf<Effect>()
        drop?.let { effects.add(it) }
        if (clip.turn != 0 || clip.mirror) {
            // Media3 memutar berlawanan jarum jam.
            effects.add(ScaleAndRotateTransformation.Builder().setScale(if (clip.mirror) -1f else 1f, 1f).setRotationDegrees(((360 - clip.turn) % 360).toFloat()).build())
        }
        effects.add(Presentation.createForWidthAndHeight(w, h, layout))

        /** Waktu di hasil akhir dari cap waktu bingkai (dihitung sebelum efek kecepatan). */
        fun clock(): (Long) -> Double {
            var origin = Long.MIN_VALUE
            return { us ->
                if (origin == Long.MIN_VALUE) origin = us
                offset + (us - origin) / 1_000_000.0 / clip.speed
            }
        }
        fun look(t: Double) = lookAt(project, index, t, clip.start + (t - offset) * clip.speed)
        val effectTime = clock()
        effects.addAll(EffectRenderer.build(clip) { us -> effectTime(us) - offset })

        val joined = clip.transition != "tidak" || project.clips.getOrNull(index + 1)?.transition.let { it != null && it != "tidak" }
        if (project.jj != "mati" || project.jjTwin) {
            val time = clock()
            effects.add(FxEffect { us -> look(time(us)).fx })
        }
        val moving = clip.keyframes.isNotEmpty() || joined
        if (moving) {
            val time = clock()
            val aspect = w.toFloat() / h
            effects.add(MatrixTransformation { us ->
                val f = look(time(us))
                // Koordinat NDC: y positif ke atas. Putar dalam perbandingan bingkai supaya tidak gepeng.
                android.graphics.Matrix().apply {
                    postScale(aspect, 1f)
                    postRotate(-f.rotation)
                    postScale(1 / aspect, 1f)
                    postScale(f.zoom, f.zoom)
                    postTranslate(-f.x * (f.zoom - 1), f.y * (f.zoom - 1))
                }
            })
        }
        val colored = clip.filter != "asli" || clip.brightness != 0f || clip.contrast != 0f || clip.saturation != 0f
        if (colored || project.jj != "mati" || joined) {
            val time = clock()
            effects.add(RgbMatrix { us, _ ->
                val (m, o) = colorOf(clip, look(time(us)))
                // Urutan kolom; kolom keempat adalah geseran terang.
                floatArrayOf(m[0], m[3], m[6], 0f, m[1], m[4], m[7], 0f, m[2], m[5], m[8], 0f, o, o, o, 1f)
            })
        }
        if (project.texts.any { it.start < offset + clip.duration && it.end > offset }) {
            val time = clock()
            val overlay: TextureOverlay = object : BitmapOverlay() {
                private val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                private val canvas = android.graphics.Canvas(bitmap)
                private var shown: Any? = null
                override fun getBitmap(presentationTimeUs: Long): Bitmap {
                    val t = time(presentationTimeUs)
                    val visible = project.texts.filter { t >= it.start && t < it.end }
                    // Gambar ulang hanya bila ada yang berubah.
                    val still = visible.all { it.motion == "diam" && it.track.isEmpty() && !it.depth }
                    val state: Any = if (still) visible.map { it.id } else t
                    if (state != shown) {
                        shown = state
                        bitmap.eraseColor(0)
                        paintTexts(canvas, project, w, h, t)
                    }
                    return bitmap
                }
            }
            effects.add(OverlayEffect(ImmutableList.of(overlay)))
        }
        return effects
    }

    /**
     * Pasangan efek kecepatan: lama gambar dan suara dihitung sama, sehingga klip berikutnya
     * mulai tepat waktu. Efek gambarnya ditaruh terakhir supaya efek lain membaca waktu asli.
     */
    private fun effects(project: Project, index: Int, offset: Double, w: Int, h: Int): Effects {
        val clip = project.clips[index]
        val picture = video(project, index, offset, w, h).toMutableList()
        val sound = mutableListOf<AudioProcessor>()
        if (clip.speed != 1f) {
            val pair = Effects.createExperimentalSpeedChangingEffect(object : SpeedProvider {
                override fun getSpeed(timeUs: Long) = clip.speed
                override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
            })
            sound.add(pair.first)
            picture.add(pair.second)
        }
        if (clip.volume != 1f) sound.add(Gain(clip.volume))
        return Effects(sound, picture)
    }

    suspend fun export(context: Context, project: Project, short: Int, output: File, progress: (Float) -> Unit) {
        require(project.clips.isNotEmpty()) { "Tambahkan video dulu." }
        val (w, h) = size(project.ratio, short)
        val sound = withContext(Dispatchers.IO) { project.clips.map { it.file }.distinct().associateWith { hasAudio(it) } }
        var offset = 0.0
        val items = project.clips.mapIndexed { index, clip ->
            val media = MediaItem.Builder().setUri(Uri.fromFile(File(clip.file))).setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder().setStartPositionMs((clip.start * 1000).toLong()).setEndPositionMs((clip.end * 1000).toLong()).build(),
            ).build()
            val item = EditedMediaItem.Builder(media).setEffects(effects(project, index, offset, w, h)).build()
            offset += clip.duration
            item
        }
        val sequences = mutableListOf(EditedMediaItemSequence.Builder(items).build())
        val music = project.music?.takeUnless { project.musicOff }
        if (music != null) musicSequence(project, music, music = true)?.let { sequences.add(it) }
        val composition = Composition.Builder(sequences)
        // Campuran klip bersuara dan bisu butuh trek suara penuh.
        if (project.clips.any { sound[it.file] == false }) composition.experimentalSetForceAudioTrack(true)
        run(context, composition.build(), output, progress)
    }

    /** Musik diulang lalu dipotong sendiri, supaya hasil tidak lebih panjang dari videonya. */
    private suspend fun musicSequence(project: Project, track: Music, music: Boolean): EditedMediaItemSequence? {
        val length = withContext(Dispatchers.IO) { millis(track.file) }
        val total = (project.duration * 1000).toLong()
        if (length <= 0 || total <= 0) return null
        val items = (0 until total step length).map { at ->
            val media = MediaItem.Builder().setUri(Uri.fromFile(File(track.file))).setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder().setEndPositionMs(min(length, total - at)).build(),
            ).build()
            val seconds = min(length, total - at) / 1000.0
            val fadeIn = if (music && project.musicFade && at == 0L) 1.0 else 0.0
            val fadeOut = if (music && project.musicFade && at + (seconds * 1000).toLong() >= total) 1.5 else 0.0
            val sound = if (music) listOf<AudioProcessor>(Gain(track.volume, fadeIn, fadeOut, seconds)) else emptyList()
            EditedMediaItem.Builder(media).setRemoveVideo(true).setEffects(Effects(sound, emptyList())).build()
        }
        return EditedMediaItemSequence.Builder(items).build()
    }

    /** Hanya suara, sejajar dengan garis waktu, untuk ditulis menjadi subtitle. */
    suspend fun audio(context: Context, project: Project, fromMusic: Boolean, output: File) {
        val composition = if (fromMusic) {
            val sequence = project.music?.let { musicSequence(project, it, music = false) }
            Composition.Builder(listOf(requireNotNull(sequence) { "Belum ada musik." })).build()
        } else {
            val sound = withContext(Dispatchers.IO) { project.clips.map { it.file }.distinct().associateWith { hasAudio(it) } }
            require(sound.values.any { it }) { "Video ini tidak punya suara." }
            val items = project.clips.map { clip ->
                val media = MediaItem.Builder().setUri(Uri.fromFile(File(clip.file))).setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder().setStartPositionMs((clip.start * 1000).toLong()).setEndPositionMs((clip.end * 1000).toLong()).build(),
                ).build()
                val processors = mutableListOf<AudioProcessor>()
                if (clip.speed != 1f) processors.add(
                    Effects.createExperimentalSpeedChangingEffect(object : SpeedProvider {
                        override fun getSpeed(timeUs: Long) = clip.speed
                        override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
                    }).first,
                )
                EditedMediaItem.Builder(media).setRemoveVideo(true).setEffects(Effects(processors, emptyList())).build()
            }
            val builder = Composition.Builder(listOf(EditedMediaItemSequence.Builder(items).build()))
            if (sound.values.any { !it }) builder.experimentalSetForceAudioTrack(true)
            builder.build()
        }
        run(context, composition, output) {}
    }

    /** Foto diam menjadi video pendek, sehingga bisa dipotong, diberi JJ, dan diekspor seperti klip lain. */
    suspend fun stillVideo(context: Context, picture: File, width: Int, height: Int, seconds: Double, output: File) {
        val media = MediaItem.Builder().setUri(Uri.fromFile(picture)).setImageDurationMs((seconds * 1000).toLong()).build()
        val item = EditedMediaItem.Builder(media).setFrameRate(30)
            .setEffects(Effects(emptyList(), listOf(Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP)))).build()
        run(context, Composition.Builder(listOf(EditedMediaItemSequence.Builder(listOf(item)).build())).build(), output) {}
    }

    /** Satu bingkai hasil edit (filter, teks, bentuk) sebagai gambar. */
    suspend fun frame(context: Context, project: Project, at: Double): Bitmap {
        val (i, local) = project.locate(at)
        val clip = project.clips[i]
        val from = (clip.start + local * clip.speed).coerceAtMost(clip.end - 0.2).coerceAtLeast(clip.start)
        val one = project.copy(
            clips = listOf(clip.copy(start = from, end = minOf(clip.length, from + 0.2 * clip.speed), transition = "tidak")),
            texts = project.texts.filter { at >= it.start && at < it.end }.map {
                it.copy(start = 0.0, end = 1.0, motion = "diam", track = emptyList(), x = placeOf(it, at).first, y = placeOf(it, at).second)
            },
            music = null, jj = "mati",
        )
        val output = File(context.cacheDir, "bingkai.mp4")
        try {
            export(context, one, 1080, output) {}
            return withContext(Dispatchers.IO) {
                val r = android.media.MediaMetadataRetriever()
                try {
                    r.setDataSource(output.path)
                    requireNotNull(r.getFrameAtTime(0)) { "Bingkai tidak terbaca." }
                } finally {
                    r.release()
                }
            }
        } finally {
            output.delete()
        }
    }

    private suspend fun run(context: Context, composition: Composition, output: File, progress: (Float) -> Unit) =
        withContext(Dispatchers.Main) {
            coroutineScope {
                var transformer: Transformer? = null
                val poll = launch {
                    val holder = ProgressHolder()
                    while (true) {
                        delay(400)
                        val t = transformer ?: continue
                        if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress(holder.progress / 100f)
                    }
                }
                try {
                    suspendCancellableCoroutine<Unit> { done ->
                        val t = Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                            .addListener(object : Transformer.Listener {
                                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                    done.resume(Unit)
                                }

                                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                    done.resumeWithException(exportException)
                                }
                            }).build()
                        transformer = t
                        done.invokeOnCancellation { Handler(Looper.getMainLooper()).post { t.cancel() } }
                        t.start(composition, output.absolutePath)
                    }
                } finally {
                    poll.cancel()
                }
            }
        }

    private const val WINDOW = 0.01

    /** Waktu ketukan di dalam berkas suara atau video. Null bila tidak ada suara. */
    suspend fun beats(file: String, seconds: Double): List<Double>? = withContext(Dispatchers.Default) {
        peaks(file, seconds)?.let { findBeats(it, WINDOW) }
    }

    fun lengthOf(file: String): Double = millis(file) / 1000.0

    /** Bagian bersuara dari klip (detik di video asli). Null bila klip tidak punya suara. */
    suspend fun voiced(clip: Clip, noiseDb: Double = -35.0, minSilence: Double = 0.6, pad: Double = 0.15): List<Pair<Double, Double>>? =
        withContext(Dispatchers.Default) {
            val peaks = peaks(clip.file, clip.length) ?: return@withContext null
            val threshold = Math.pow(10.0, noiseDb / 20).toFloat()
            val first = (clip.start / WINDOW).toInt()
            val last = min(peaks.size, (clip.end / WINDOW).toInt())
            val keep = mutableListOf<Pair<Double, Double>>()
            var position = clip.start
            var quiet = -1
            for (w in first..last) {
                val silent = w < last && peaks[w] < threshold
                if (silent && quiet < 0) quiet = w
                if (!silent && quiet >= 0) {
                    if ((w - quiet) * WINDOW >= minSilence) {
                        val stop = min(clip.end, quiet * WINDOW + pad)
                        if (stop - position > 0.3) keep.add(position to stop)
                        position = maxOf(stop, w * WINDOW - pad)
                    }
                    quiet = -1
                }
            }
            if (clip.end - position > 0.3) keep.add(position to clip.end)
            keep
        }

    private suspend fun peaks(file: String, duration: Double): FloatArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file)
            val track = (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val peaks = FloatArray((duration / WINDOW).toInt() + 200)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var idle = 0
            while (true) {
                coroutineContext.ensureActive()
                if (!inputDone) {
                    val i = decoder.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val n = extractor.readSampleData(decoder.getInputBuffer(i)!!, 0)
                        if (n < 0) {
                            decoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val o = decoder.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = decoder.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = decoder.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (o >= 0) {
                    idle = 0
                    val buffer = decoder.getOutputBuffer(o)!!
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    val samples = buffer.order(ByteOrder.nativeOrder()).asShortBuffer()
                    val start = info.presentationTimeUs / 1_000_000.0
                    var index = 0
                    while (samples.hasRemaining()) {
                        val value = abs(samples.get() / 32768f)
                        val w = ((start + (index / channels) / rate.toDouble()) / WINDOW).toInt()
                        if (w in peaks.indices && value > peaks[w]) peaks[w] = value
                        index++
                    }
                    decoder.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else if (inputDone && ++idle > 200) {
                    break
                }
            }
            return peaks
        } finally {
            runCatching { codec?.stop() }
            codec?.release()
            extractor.release()
        }
    }
}

/** Volume, dengan naik dan turun perlahan bila diminta. */
private class Gain(private val gain: Float, private val fadeIn: Double = 0.0, private val fadeOut: Double = 0.0, private val length: Double = 0.0) : BaseAudioProcessor() {
    private var frames = 0L
    private var rate = 44100
    private var channels = 2

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        rate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val output = replaceOutputBuffer(inputBuffer.remaining())
        var sample = 0
        var level = gain
        while (inputBuffer.remaining() >= 2) {
            if (sample % channels == 0) {
                val t = frames.toDouble() / rate
                level = gain
                if (fadeIn > 0 && t < fadeIn) level *= (t / fadeIn).toFloat()
                if (fadeOut > 0 && t > length - fadeOut) level *= ((length - t) / fadeOut).toFloat().coerceIn(0f, 1f)
                frames++
            }
            sample++
            output.putShort((inputBuffer.short * level).toInt().coerceIn(-32768, 32767).toShort())
        }
        output.flip()
    }

    override fun onFlush() {
        frames = 0
    }
}
