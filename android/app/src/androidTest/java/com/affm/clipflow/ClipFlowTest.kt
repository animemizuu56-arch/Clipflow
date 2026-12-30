package com.affm.clipflow

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClipFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        rule.waitForIdle()
        Thread.sleep(700)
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

    private fun scrollTo(text: String) {
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
        rule.waitForIdle()
    }

    @Test
    fun pratinjauKeyframeBergambar() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val video = Uri.fromFile(asset("jeda.mp4"))
        for (second in listOf(0.0, 3.0)) {
            val picture = previewFrame(context, video, second)
            assertTrue("Tidak ada gambar pada detik $second", picture != null)
            val colors = (1..9).map { picture!!.getPixel(picture.width * it / 10, picture.height / 2) }.toSet()
            assertTrue("Gambar polos pada detik $second: $colors", colors.size > 2)
        }
    }

    @Test
    fun keyframeDanMusikDiLayar() {
        val model = ViewModelProvider(rule.activity)[AppViewModel::class.java]
        val video = asset("jeda.mp4")
        val music = asset("musik.m4a")
        rule.runOnUiThread {
            if (!model.active) model.startGuest()
            model.go(Page.EDITOR)
            model.editor.pickVideo(Uri.fromFile(video))
            model.editor.pickMusic(Uri.fromFile(music))
        }
        rule.waitForIdle()
        scrollTo("Keyframe zoom dan posisi")
        tap("Keyframe zoom dan posisi")
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Memuat pratinjau...").fetchSemanticsNodes().isEmpty() }
        shot("10a-keyframe-pratinjau")
        scrollTo("Pengaturan lain")
        shot("10-keyframe")
        rule.onNode(hasScrollToNodeAction()).performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.3f) }
        shot("10b-keyframe-bawah")
        scrollTo("Pengaturan lain")
        tap("Pengaturan lain")
        rule.onNode(hasScrollToNodeAction()).performTouchInput { swipeUp() }
        rule.onNode(hasScrollToNodeAction()).performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.45f) }
        shot("11-musik")
        tap("Dengar")
        shows("Jeda")
    }

    private fun shows(text: String) = assertTrue("Tidak tampil: $text", rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty())

    @Test
    fun semuaHalamanTerbuka() {
        // Mulai dari layar masuk, apa pun yang ditinggalkan test lain.
        rule.runOnUiThread { ViewModelProvider(rule.activity)[AppViewModel::class.java].logout() }
        rule.waitForIdle()
        shot("01-masuk")
        tap("Lanjut sebagai tamu")
        shot("02-beranda")
        shows("Mau bikin video apa hari ini?")
        tap("Ide")
        shows("Catat dulu, kembangkan nanti.")
        shot("03-ide")
        tap("Naskah")
        shows("Susun hook, isi, dan penutup.")
        shot("04-naskah")
        tap("Jadwal")
        shows("Atur kapan videomu tayang.")
        shot("05-jadwal")
        listOf(
            "Koleksi" to "Semua ide dan naskahmu.",
            "Auto Editor" to "Potong jeda dan ubah format otomatis, langsung di perangkatmu.",
            "Performa" to "Catat hasil videomu untuk melihat mana yang berhasil.",
            "Tanya ClipFlow" to "Bagaimana pakai keyframe?",
            "Profil" to "Ketuk foto untuk menggantinya",
        ).forEach { (menu, text) ->
            tap("Lainnya")
            tap(menu)
            shows(text)
            shot("06-" + menu.replace(" ", "-"))
        }
        rule.onNodeWithText("Atur gaya aplikasi").performClick()
        shot("07-gaya")
        val lens = rule.onNodeWithContentDescription("Lensa kaca, geser")
        lens.performTouchInput { swipe(center, center + Offset(-260f, -40f), 250) }
        rule.waitForIdle()
        shot("07b-lensa-digeser")
        scrollTo("Label menu bawah")
        rule.onNodeWithText("Gelap").performClick()
        shot("07c-gelap")
        tap("Beranda")
        shot("07d-beranda-gelap")
        tap("Lainnya")
        tap("Tanya ClipFlow")
        tap("Bagaimana pakai keyframe?")
        shot("07e-tanya")
        tap("Lainnya")
        tap("Profil")
        rule.onNodeWithText("Atur gaya aplikasi").performClick()
        rule.waitForIdle()
        scrollTo("Label menu bawah")
        rule.onNodeWithText("Terang").performClick()
        tap("Lainnya")
        shot("08-lainnya")
        tap("Profil")
        tap("Beranda")
        tap("Catat ide")
        shows("Ide baru")
        shot("09-dialog")
        tap("Batal")
    }

    private fun asset(name: String): File {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val out = File(instrumentation.targetContext.cacheDir, name)
        instrumentation.context.assets.open(name).use { input -> out.outputStream().use { input.copyTo(it) } }
        return out
    }

    private fun edit(settings: Settings, music: File?): Pair<Output, List<String>> = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val out = File(context.cacheDir, "hasil-${settings.preset}.mp4")
        val result = EditorEngine.process(context, Uri.fromFile(asset("jeda.mp4")), music?.let { Uri.fromFile(it) }, settings, out) { _, _, _ -> }
        val r = MediaMetadataRetriever()
        r.setDataSource(out.absolutePath)
        val info = listOf(
            MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH, MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT,
            MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION, MediaMetadataRetriever.METADATA_KEY_DURATION,
            MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO,
        ).map { r.extractMetadata(it).orEmpty() }
        r.release()
        result to info
    }

    private fun check(result: Output, info: List<String>) {
        val (w, h, rotation) = info
        val shape = if (rotation == "90" || rotation == "270") "${h}x$w" else "${w}x$h"
        assertEquals("480x854", shape)
        assertEquals("Jumlah klip", 2, result.segments)
        val seconds = info[3].toLong() / 1000.0
        assertTrue("Durasi hasil $seconds", seconds in 3.8..5.2)
        assertEquals("yes", info[4])
    }

    @Test
    fun editorPotongJedaDanUbahRasio() {
        val (result, info) = edit(Settings(preset = "vlog", resolution = 480), null)
        check(result, info)
    }

    @Test
    fun editorKeyframe() {
        val keys = listOf(Keyframe(0.0), Keyframe(1.5, zoom = 2f, x = 0.5f, y = -0.5f), Keyframe(6.5))
        val (result, info) = edit(Settings(preset = "vlog", resolution = 480, keyframes = keys), null)
        check(result, info)
    }

    @Test
    fun keyframeBergerakHalus() {
        val keys = listOf(Keyframe(2.0, zoom = 2f, x = 1f), Keyframe(0.0))
        assertEquals(1f, frameAt(keys, -1.0).zoom, 0.001f)
        assertEquals(1.5f, frameAt(keys, 1.0).zoom, 0.001f)
        assertEquals(1f, frameAt(keys, 5.0).x, 0.001f)
    }

    @Test
    fun editorFadeDanMusik() {
        val (result, info) = edit(Settings(preset = "cinematic", resolution = 480), asset("musik.m4a"))
        check(result, info)
    }
}
