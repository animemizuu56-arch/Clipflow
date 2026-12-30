package com.affm.clipflow

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClipFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>(StandardTestDispatcher())

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val model get() = ViewModelProvider(rule.activity)[AppViewModel::class.java]

    private fun asset(name: String): File {
        val file = File(context.cacheDir, name)
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { input -> file.outputStream().use { input.copyTo(it) } }
        return file
    }

    @Before
    fun bersih() {
        rule.runOnUiThread {
            model.close()
            model.projects.forEach { model.delete(it) }
            model.tab = Tab.HOME
        }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        // Majukan jam Compose supaya gambar kecil dan pratinjau sempat tampil.
        val until = System.currentTimeMillis() + 1800
        rule.waitUntil(8000) { System.currentTimeMillis() >= until }
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        File(dir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tap(text: String) {
        val label = rule.onAllNodesWithContentDescription(text)
        if (label.fetchSemanticsNodes().isNotEmpty()) label.onLast().performClick()
        else rule.onAllNodesWithText(text).onLast().performClick()
        rule.waitForIdle()
    }

    private fun tool(text: String) {
        rule.onAllNodesWithText(text).onLast().performScrollTo().performClick()
        rule.waitForIdle()
    }

    private fun buka() {
        val video = Uri.fromFile(asset("jeda.mp4"))
        rule.runOnUiThread { model.create(listOf(video)) }
        rule.waitUntil(20_000) { model.project != null && model.busy.isEmpty() }
    }

    private fun meta(file: File, key: Int): String? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.path)
            r.extractMetadata(key)
        } finally {
            r.release()
        }
    }

    private fun seconds(file: File) = meta(file, MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() / 1000.0

    private fun clip(): Clip {
        val file = asset("jeda.mp4")
        return Clip(file = file.path, length = seconds(file), width = 640, height = 360)
    }

    private fun export(project: Project): File {
        val output = File(context.cacheDir, "uji-${newId()}.mp4")
        try {
            runBlocking { Exporter.export(context, project, 360, output) {} }
        } catch (e: Exception) {
            val causes = generateSequence<Throwable>(e) { it.cause }.joinToString(" <- ") { "${it.javaClass.simpleName}: ${it.message} @ ${it.stackTrace.take(3).joinToString()}" }
            throw AssertionError(causes, e)
        }
        assertTrue("Hasil ekspor kosong", output.length() > 1000)
        return output
    }

    private fun single(change: (Clip) -> Clip) = export(Project(name = "uji", clips = listOf(change(clip().copy(end = 2.0)))))

    @Test
    fun eksporKecepatan() {
        assertEquals(1.0, seconds(single { it.copy(speed = 2f) }), 0.4)
    }

    /** Musik jauh lebih panjang dari video tidak boleh memperpanjang hasil. */
    @Test
    fun eksporMusikDipotong() {
        val output = export(Project(name = "uji", clips = listOf(clip().copy(end = 1.0)), music = Music(asset("musik.m4a").path, "musik")))
        assertEquals(1.0, seconds(output), 0.3)
    }

    @Test
    fun eksporZoom() {
        single { it.copy(keyframes = listOf(Keyframe(0.0, 1f, 0f, 0f), Keyframe(2.0, 2f, 0.3f, 0f))) }
    }

    @Test
    fun eksporFilter() {
        single { it.copy(filter = "hangat") }
    }

    @Test
    fun eksporTeks() {
        export(Project(name = "uji", clips = listOf(clip().copy(end = 2.0)), texts = listOf(TextItem(text = "ClipFlow", start = 0.2, end = 1.5))))
    }

    @Test
    fun pisahPangkasDanUrutan() {
        val base = Project(name = "uji", clips = listOf(clip()))
        val split = base.split(3.0)!!
        assertEquals(2, split.clips.size)
        assertEquals(base.duration, split.duration, 0.01)
        assertEquals(3.0, split.clips[0].duration, 0.01)
        assertTrue(base.split(0.05) == null)
        assertEquals(split.clips[1].id, split.move(split.clips[1].id, -1).clips[0].id)
        val fast = split.update(split.clips[0].id) { it.copy(speed = 2f) }
        assertEquals(base.duration - 1.5, fast.duration, 0.01)
    }

    @Test
    fun proyekTersimpanUtuh() {
        val project = Project(
            name = "uji", ratio = "1:1", clips = listOf(clip().copy(speed = 1.5f, filter = "mono", keyframes = listOf(Keyframe(1.0, 2f, 0.5f, -0.5f)))),
            texts = listOf(TextItem(text = "Halo", start = 0.0, end = 2.0)), music = Music("a.m4a", "a", 0.3f),
        )
        val store = Store(context)
        store.save(project)
        assertEquals(project, store.load().first { it.id == project.id })
        store.delete(project.id)
    }

    @Test
    fun eksporSemuaEfek() {
        val first = clip().copy(end = 2.0, speed = 2f, filter = "hangat", keyframes = listOf(Keyframe(0.0, 1f, 0f, 0f), Keyframe(2.0, 2f, 0.3f, 0f)))
        val second = clip().copy(start = 5.0, volume = 0f, filter = "mono")
        val project = Project(
            name = "uji", ratio = "9:16", clips = listOf(first, second),
            texts = listOf(TextItem(text = "ClipFlow", start = 0.2, end = 2.5)),
            music = Music(asset("musik.m4a").path, "musik", 0.4f),
        )
        val output = export(project)
        assertEquals(project.duration, seconds(output), 0.5)
        assertEquals("yes", meta(output, MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
    }

    @Test
    fun eksporLandscape() {
        val output = export(Project(name = "uji", ratio = "16:9", fit = "pad", clips = listOf(clip().copy(end = 1.5))))
        assertEquals("640", meta(output, MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
        assertEquals("360", meta(output, MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
    }

    @Test
    fun jedaHeningTerdeteksi() {
        val ranges = runBlocking { Exporter.voiced(clip()) }!!
        assertEquals("Harus dua bagian bersuara: $ranges", 2, ranges.size)
        assertEquals(2.0, ranges[0].second, 0.4)
        assertEquals(5.0, ranges[1].first, 0.4)
    }

    /** Unduhan nyata dari server pembaruan, termasuk pemeriksaan keutuhan berkas. */
    @Test
    fun pembaruanBisaDiunduh() {
        val updater = model.updater
        rule.waitUntil(40_000) { !updater.busy }
        rule.runOnUiThread { updater.check() }
        rule.waitUntil(40_000) { !updater.busy }
        assumeTrue("Belum ada rilis", updater.status != "Belum ada rilis yang diterbitkan.")
        rule.runOnUiThread { updater.download() }
        rule.waitUntil(120_000) { !updater.busy }
        assertTrue("Unduhan gagal: ${updater.status}", updater.ready != null)
    }

    @Test
    fun layarUtama() {
        shot("01-beranda-kosong")
        buka()
        rule.runOnUiThread { model.close() }
        shot("02-beranda")
        tap("Proyek")
        shot("03-proyek")
        tap("Setelan")
        shot("04-setelan")
    }

    @Test
    fun editorPisahUrungkanDanTeks() {
        buka()
        shot("05-editor")
        val start = model.project!!.duration
        rule.onNodeWithContentDescription("Garis waktu").performTouchInput { swipeLeft(startX = right * 0.8f, endX = right * 0.3f, durationMillis = 400) }
        rule.waitForIdle()
        tool("Pisah")
        assertEquals(2, model.project!!.clips.size)
        assertEquals(start, model.project!!.duration, 0.05)
        tap("Urungkan")
        assertEquals(1, model.project!!.clips.size)
        tap("Ulangi")
        assertEquals(2, model.project!!.clips.size)

        tool("Teks")
        rule.onNode(hasSetTextAction()).performTextInput("Halo ClipFlow")
        tap("Tambah")
        assertEquals("Halo ClipFlow", model.project!!.texts.single().text)
        shot("06-editor-teks")
    }

    @Test
    fun editorAutoPotongFilterDanEkspor() {
        buka()
        tool("Auto potong")
        rule.waitUntil(30_000) { model.busy.isEmpty() && model.project!!.clips.size == 2 }
        tool("Filter")
        tool("Hitam putih")
        assertEquals("mono", model.project!!.clips[0].filter)
        shot("07-editor-filter")
        tap("Selesai")
        tool("Musik")
        shot("08-editor-musik")
        tap("Selesai")
        // Selama memutar ada bingkai terus-menerus, jadi jam Compose dijalankan manual.
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Putar").performClick()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithContentDescription("Jeda").assertExists()
        shot("09-editor-putar")
        rule.onNodeWithContentDescription("Jeda").performClick()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        tap("Ekspor")
        tap("Mulai")
        rule.waitUntil(90_000) { model.export is Export.Done || model.export is Export.Failed }
        assertTrue("Ekspor gagal", model.export is Export.Done)
        shot("10-ekspor-selesai")
    }
}
