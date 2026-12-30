@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.affm.clipflow

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.effect.Contrast
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbMatrix
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class Preset(
    val label: String, val desc: String, val noise: Double, val silence: Double, val pad: Double, val fade: Double,
    val saturation: Float = 0f, val contrast: Float = 0f, val red: Float = 1f, val blue: Float = 1f, val voice: Boolean = false,
)

val PRESETS: Map<String, Preset> = linkedMapOf(
    "dynamic" to Preset("Dynamic", "Potongan cepat dan energik", -32.0, 0.35, 0.08, 0.0, saturation = 18f, contrast = 0.06f),
    "cinematic" to Preset("Cinematic", "Warna film, transisi gelap", -35.0, 0.8, 0.25, 0.3, saturation = -10f, contrast = 0.08f, blue = 1.04f),
    "podcast" to Preset("Podcast", "Suara bicara lebih jelas", -35.0, 0.9, 0.2, 0.0, voice = true),
    "vlog" to Preset("Vlog", "Natural dan hangat", -35.0, 0.6, 0.15, 0.0, saturation = 5f, red = 1.03f, blue = 0.97f),
    "storytelling" to Preset("Storytelling", "Jeda napas tetap terasa", -38.0, 1.0, 0.3, 0.25, contrast = 0.04f),
    "educational" to Preset("Educational", "Rapi dan tajam", -35.0, 0.7, 0.2, 0.0, contrast = 0.05f),
)

data class Settings(
    val preset: String = "vlog", val ratio: String = "9:16", val resolution: Int = 720, val fit: String = "crop",
    val cutSilence: Boolean = true, val target: Int = 0, val musicVolume: Int = 20,
    val keyframes: List<Keyframe> = emptyList(),
)

data class Output(val file: File, val duration: Double, val sourceDuration: Double, val segments: Int)

private data class Probe(val duration: Double, val hasAudio: Boolean)

/** Puncak dan energi audio per jendela 10 ms. */
private class Levels(val peaks: FloatArray, val energy: FloatArray, val count: Int)

object EditorEngine {
    const val MAX_BYTES = 300L * 1024 * 1024
    const val MAX_SECONDS = 300
    private const val MAX_SEGMENTS = 60
    private const val WINDOW = 0.01

    private fun probe(context: Context, uri: Uri): Probe {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val video = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            require(ms != null && video == "yes") { "File ini bukan video yang bisa dibaca." }
            val audio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            return Probe(ms / 1000.0, audio)
        } finally {
            retriever.release()
        }
    }

    private suspend fun levels(context: Context, uri: Uri, duration: Double, report: (Double) -> Unit): Levels? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val capacity = (duration / WINDOW).toInt() + 200
            val peaks = FloatArray(capacity)
            val sums = FloatArray(capacity)
            val sizes = IntArray(capacity)
            var used = 0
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
                        if (w in 0 until capacity) {
                            if (value > peaks[w]) peaks[w] = value
                            sums[w] += value * value
                            sizes[w]++
                            if (w >= used) used = w + 1
                        }
                        index++
                    }
                    decoder.releaseOutputBuffer(o, false)
                    report(min(1.0, start / duration))
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                } else if (inputDone && ++idle > 200) {
                    break
                }
            }
            for (w in 0 until used) if (sizes[w] > 0) sums[w] /= sizes[w]
            return Levels(peaks, sums, used)
        } finally {
            runCatching { codec?.stop() }
            codec?.release()
            extractor.release()
        }
    }

    /** Bagian bersuara = seluruh durasi dikurangi jeda, dengan sedikit bantalan. Sama dengan versi web. */
    private fun segments(levels: Levels?, total: Double, preset: Preset, cut: Boolean, target: Int): List<Pair<Double, Double>> {
        var keep = mutableListOf(0.0 to total)
        if (cut && levels != null) {
            val threshold = 10.0.pow(preset.noise / 20).toFloat()
            val silences = mutableListOf<Pair<Double, Double>>()
            var from = -1
            for (w in 0..levels.count) {
                val quiet = w < levels.count && levels.peaks[w] < threshold
                if (quiet && from < 0) from = w
                if (!quiet && from >= 0) {
                    if ((w - from) * WINDOW >= preset.silence) silences.add(from * WINDOW to w * WINDOW)
                    from = -1
                }
            }
            keep = mutableListOf()
            var pos = 0.0
            for ((start, end) in silences) {
                val stop = min(total, start + preset.pad)
                if (stop - pos > 0.3) keep.add(pos to stop)
                pos = maxOf(stop, end - preset.pad)
            }
            if (total - pos > 0.3) keep.add(pos to total)
        }
        while (keep.size > MAX_SEGMENTS) {
            var best = 0
            for (i in 1 until keep.size - 1) if (keep[i + 1].first - keep[i].second < keep[best + 1].first - keep[best].second) best = i
            keep[best] = keep[best].first to keep[best + 1].second
            keep.removeAt(best + 1)
        }
        if (target > 0) {
            var used = 0.0
            val out = mutableListOf<Pair<Double, Double>>()
            for ((a, b) in keep) {
                val length = min(b - a, target - used)
                if (length < 0.3) break
                out.add(a to a + length)
                used += length
            }
            keep = out
        }
        return keep
    }

    /** Penguatan agar suara mendekati -16 dBFS RMS tanpa pecah. */
    private fun gain(levels: Levels?, keep: List<Pair<Double, Double>>): Float {
        if (levels == null) return 1f
        var sum = 0.0
        var n = 0
        var peak = 0f
        for ((a, b) in keep) for (w in (a / WINDOW).toInt() until min(levels.count, (b / WINDOW).toInt())) {
            if (levels.peaks[w] > 0.01f) {
                sum += levels.energy[w]
                n++
            }
            if (levels.peaks[w] > peak) peak = levels.peaks[w]
        }
        if (n == 0 || peak <= 0f) return 1f
        val rms = 20 * log10(sqrt(sum / n))
        val wanted = 10.0.pow((-16 - rms) / 20).toFloat()
        return wanted.coerceIn(0.25f, 4f).coerceAtMost(maxOf(1f, 0.95f / peak))
    }

    private fun size(ratio: String, res: Int): Pair<Int, Int> {
        val long = (res * 16.0 / 9 / 2).roundToInt() * 2
        return when (ratio) { "9:16" -> res to long; "16:9" -> long to res; else -> res to res }
    }

    private fun videoEffects(preset: Preset, settings: Settings, start: Double, seconds: Double): List<Effect> {
        val (w, h) = size(settings.ratio, settings.resolution)
        val layout = if (settings.fit == "pad") Presentation.LAYOUT_SCALE_TO_FIT else Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
        val effects = mutableListOf<Effect>(FrameDropEffect.createDefaultFrameDropEffect(30f), Presentation.createForWidthAndHeight(w, h, layout))
        if (preset.saturation != 0f) effects.add(HslAdjustment.Builder().adjustSaturation(preset.saturation).build())
        if (preset.contrast != 0f) effects.add(Contrast(preset.contrast))
        if (preset.red != 1f || preset.blue != 1f) effects.add(RgbAdjustment.Builder().setRedScale(preset.red).setBlueScale(preset.blue).build())
        if (settings.keyframes.isNotEmpty()) {
            val keys = settings.keyframes
            var origin = Long.MIN_VALUE
            effects.add(MatrixTransformation { timeUs ->
                if (origin == Long.MIN_VALUE) origin = timeUs
                val f = frameAt(keys, start + (timeUs - origin) / 1_000_000.0)
                // Koordinat NDC: y positif ke atas, jadi tanda y dibalik.
                android.graphics.Matrix().apply {
                    postScale(f.zoom, f.zoom)
                    postTranslate(-f.x * (f.zoom - 1), f.y * (f.zoom - 1))
                }
            })
        }
        val fade = min(preset.fade, seconds / 3)
        if (fade > 0) {
            var first = Long.MIN_VALUE
            effects.add(RgbMatrix { timeUs, _ ->
                if (first == Long.MIN_VALUE) first = timeUs
                val t = (timeUs - first) / 1_000_000.0
                val level = min(t / fade, (seconds - t) / fade).coerceIn(0.0, 1.0).toFloat()
                floatArrayOf(level, 0f, 0f, 0f, 0f, level, 0f, 0f, 0f, 0f, level, 0f, 0f, 0f, 0f, 1f)
            })
        }
        return effects
    }

    private fun item(uri: Uri, a: Double, b: Double, audio: List<AudioProcessor>, video: List<Effect>): EditedMediaItem {
        val clip = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs((a * 1000).toLong()).setEndPositionMs((b * 1000).toLong()).build()
        val media = MediaItem.Builder().setUri(uri).setClippingConfiguration(clip).build()
        return EditedMediaItem.Builder(media).setEffects(Effects(audio, video)).build()
    }

    suspend fun process(
        context: Context, video: Uri, music: Uri?, settings: Settings, output: File,
        report: (status: String, progress: Float, detail: String) -> Unit,
    ): Output {
        val preset = PRESETS.getValue(settings.preset)
        report("menganalisis", 0f, "")
        val info = withContext(Dispatchers.IO) { probe(context, video) }
        require(info.duration <= MAX_SECONDS + 1) { "Durasi maksimal 5 menit untuk diproses di perangkat." }
        val levels = if (!info.hasAudio) null else withContext(Dispatchers.Default) {
            var shown = -1
            levels(context, video, info.duration) { p ->
                val percent = (p * 10).toInt()
                if (percent != shown) {
                    shown = percent
                    launch(Dispatchers.Main) { report("menganalisis", percent / 100f, "") }
                }
            }
        }
        val keep = segments(levels, info.duration, preset, settings.cutSilence && info.hasAudio, settings.target)
        require(keep.isNotEmpty()) { "Seluruh video terdeteksi hening. Matikan opsi potong jeda." }
        val length = keep.sumOf { it.second - it.first }
        val boost = gain(levels, keep)

        val clips = keep.map { (a, b) ->
            val edge = min(if (preset.fade > 0) preset.fade else 0.03, (b - a) / 3)
            val audio = if (info.hasAudio) listOf(SoundProcessor(boost, edge, b - a, preset.voice)) else emptyList()
            item(video, a, b, audio, videoEffects(preset, settings, a, b - a))
        }
        val sequences = mutableListOf(EditedMediaItemSequence.Builder(clips).build())
        if (music != null) {
            val track = EditedMediaItem.Builder(MediaItem.fromUri(music)).setRemoveVideo(true)
                .setEffects(Effects(listOf(SoundProcessor(settings.musicVolume / 100f)), emptyList())).build()
            sequences.add(EditedMediaItemSequence.Builder(listOf(track)).setIsLooping(true).build())
        }
        val composition = Composition.Builder(sequences)
        if (!info.hasAudio && music != null) composition.experimentalSetForceAudioTrack(true)

        export(context, composition.build(), output) { p ->
            if (p < 0.95f) report("memotong", 0.1f + 0.9f * p, "${keep.size} klip")
            else report("merender", 0.1f + 0.9f * p, "Menggabungkan klip dan suara")
        }
        return Output(output, length, info.duration, keep.size)
    }

    private suspend fun export(context: Context, composition: Composition, output: File, progress: (Float) -> Unit) =
        withContext(Dispatchers.Main) {
            coroutineScope {
                var transformer: Transformer? = null
                val poll = launch {
                    val holder = ProgressHolder()
                    while (true) {
                        delay(500)
                        val t = transformer ?: continue
                        if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress(holder.progress / 100f)
                    }
                }
                try {
                    suspendCancellableCoroutine<Unit> { done ->
                        val t = Transformer.Builder(context)
                            .setVideoMimeType(MimeTypes.VIDEO_H264)
                            .setAudioMimeType(MimeTypes.AUDIO_AAC)
                            .addListener(object : Transformer.Listener {
                                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                    done.resume(Unit)
                                }

                                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                    done.resumeWithException(exportException)
                                }
                            })
                            .build()
                        transformer = t
                        done.invokeOnCancellation { android.os.Handler(android.os.Looper.getMainLooper()).post { t.cancel() } }
                        t.start(composition, output.absolutePath)
                    }
                } finally {
                    poll.cancel()
                }
            }
        }
}

/** Volume, fade di tepi klip, dan (preset Podcast) filter suara rendah serta kompresor. PCM 16-bit. */
private class SoundProcessor(
    private val gain: Float,
    private val fade: Double = 0.0,
    private val seconds: Double = 0.0,
    private val voice: Boolean = false,
) : BaseAudioProcessor() {
    private var frames = 0L
    private var previousIn = FloatArray(0)
    private var previousOut = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        previousIn = FloatArray(inputAudioFormat.channelCount)
        previousOut = FloatArray(inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val channels = inputAudioFormat.channelCount
        val rate = inputAudioFormat.sampleRate
        val output = replaceOutputBuffer(inputBuffer.remaining())
        // Koefisien high-pass sekitar 80 Hz.
        val alpha = (1.0 / (1.0 + 2 * Math.PI * 80 / rate)).toFloat()
        while (inputBuffer.remaining() >= 2 * channels) {
            var level = gain
            if (fade > 0) {
                val t = frames / rate.toDouble()
                level *= min(t / fade, (seconds - t) / fade).coerceIn(0.0, 1.0).toFloat()
            }
            for (c in 0 until channels) {
                var x = inputBuffer.short / 32768f
                if (voice) {
                    val y = alpha * (previousOut[c] + x - previousIn[c])
                    previousIn[c] = x
                    previousOut[c] = y
                    x = y
                    if (abs(x) > 0.125f) x = (0.125f + (abs(x) - 0.125f) / 2f) * if (x < 0) -1f else 1f
                }
                output.putShort((x * level * 32767f).toInt().coerceIn(-32768, 32767).toShort())
            }
            frames++
        }
        output.flip()
    }
}
