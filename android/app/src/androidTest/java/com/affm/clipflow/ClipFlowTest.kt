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
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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
    companion object {
        init {
            // Harus diatur sebelum aktivitas dibuka oleh rule.
            SplashGate.enabled = false
        }
    }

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

    /** Pratinjau tidak boleh hitam saat efek aktif dan video dijeda. */
    private fun assertScreenShowsPicture() {
        val box = rule.onNodeWithContentDescription("Layar", useUnmergedTree = true).fetchSemanticsNode().boundsInWindow
        var lit = 0
        // Bingkai video datang di jam asli, jadi beri waktu sambil jam Compose terus dimajukan.
        runCatching {
            rule.waitUntil(15_000) {
                val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()!!
                lit = 0
                for (i in 1..9) for (j in 1..9) {
                    val pixel = screen.getPixel((box.left + box.width * i / 10).toInt(), (box.top + box.height * j / 10).toInt())
                    if (android.graphics.Color.red(pixel) + android.graphics.Color.green(pixel) + android.graphics.Color.blue(pixel) > 90) lit++
                }
                lit > 40
            }
        }
        assertTrue("Pratinjau hitam: $lit/81 titik terang", lit > 40)
    }

    private fun tap(text: String) {
        val label = rule.onAllNodesWithContentDescription(text)
        if (label.fetchSemanticsNodes().isNotEmpty()) label.onLast().performClick()
        else rule.onAllNodesWithText(text).onLast().performClick()
        rule.waitForIdle()
    }

    private val mainTools = listOf("Tambah", "Musik", "Tulisan", "Subtitle", "JJ")
    private val clipTools = listOf("Pisah", "Hapus", "Kecepatan", "Suara", "Efek", "Warna", "Gerakan", "Transisi", "Gandakan")
    private val moreTools = listOf("Putar", "Auto potong", "Pisah semua", "Ke depan", "Ke belakang")

    private fun shows(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    /** Jalan yang sama dengan pengguna: pilih klip dulu untuk alat klip, tutup klip untuk menambah sesuatu. */
    private fun tool(text: String) {
        if (!shows(text)) {
            if (text in mainTools && shows("Tutup klip")) tap("Tutup klip")
            if ((text in clipTools || text in moreTools) && shows("Edit klip")) tap("Edit klip")
            if (text in moreTools && !shows(text)) tap("Lainnya")
        }
        val node = rule.onAllNodesWithText(text).onLast()
        // Kisi alat tidak bisa digulir; isi panel bisa.
        runCatching { node.performScrollTo() }
        node.performClick()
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
    fun salinanMediaUtuhDanTidakMeninggalkanFileSementara() {
        val source = asset("musik.m4a")
        val projectId = newId()
        val store = Store(context)
        val copied = store.copy(projectId, Uri.fromFile(source))
        assertTrue("Salinan media tidak ditemukan", copied.isFile)
        assertTrue("Isi salinan berbeda", source.readBytes().contentEquals(copied.readBytes()))
        assertTrue("File sementara tertinggal", store.folder(projectId).listFiles().orEmpty().none { it.name.endsWith(".part") })
        store.delete(projectId)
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

    /** Setiap shader efek harus bisa dikompilasi sebagai AGSL (pratinjau) dan GLSL (ekspor). */
    @Test
    fun semuaShaderEfekBisaDipakai() {
        val broken = EffectCatalog.all.mapNotNull { d -> runCatching { android.graphics.RuntimeShader(d.agsl()) }.exceptionOrNull()?.let { "${d.id}: ${it.message}" } }
        assertTrue("AGSL gagal: $broken", broken.isEmpty())
        val layers = EffectCatalog.all.map { EffectLayer(type = it.id) }
        val failed = layers.chunked(8).mapNotNull { group ->
            runCatching { export(Project(name = "uji", ratio = "1:1", clips = listOf(clip().copy(end = 0.6, effects = group)))) }
                .exceptionOrNull()?.let { "${group.map { it.type }}: ${it.message} ${it.cause?.message}" }
        }
        assertTrue("GLSL gagal: $failed", failed.isEmpty())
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
    fun ketukanDanPelacak() {
        val peaks = FloatArray(400) { if (it % 50 == 20) 0.8f else 0.05f }
        val beats = findBeats(peaks)
        assertEquals("$beats", 8, beats.size)
        assertEquals(0.2, beats[0], 0.02)
        assertEquals(16, loopBeats(beats, 4.0, 8.0).size)

        fun frame(px: Int, py: Int) = Gray(160, 120, IntArray(160 * 120) { i ->
            val x = i % 160 - px
            val y = i / 160 - py
            if (x in -9..9 && y in -9..9) 120 + ((x + 9) * 7 + (y + 9) * 13) % 130 else 30
        })
        val tracker = Tracker(frame(40, 50), 40f / 160, 50f / 120)
        for (step in 1..20) tracker.next(frame(40 + step * 4, 50 + step))
        assertEquals(120f, tracker.x, 4f)
        assertEquals(70f, tracker.y, 4f)
    }

    @Test
    fun pemetaanBolakBalik() {
        for (turn in listOf(0, 90, 180, 270)) for (mirror in listOf(false, true)) {
            val c = clip().copy(turn = turn, mirror = mirror, keyframes = listOf(Keyframe(0.0, 1.5f, 0.2f, -0.3f)))
            val mapping = Mapping(Project(name = "uji", clips = listOf(c)), c)
            val (x, y) = mapping.toFrame(0.3f, 0.7f, 1.0)
            val (u, v) = mapping.toVideo(x, y, 1.0)
            assertEquals("$turn $mirror", 0.3f, u, 0.001f)
            assertEquals("$turn $mirror", 0.7f, v, 0.001f)
        }
    }

    private fun brightness(file: File, second: Double): Int {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.path)
            val frame = r.getFrameAtTime((second * 1_000_000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST)!!
            var total = 0L
            var count = 0
            for (x in 0 until frame.width step 8) for (y in 0 until frame.height step 8) {
                val p = frame.getPixel(x, y)
                total += android.graphics.Color.red(p) + android.graphics.Color.green(p) + android.graphics.Color.blue(p)
                count += 3
            }
            return (total / count).toInt()
        } finally {
            r.release()
        }
    }

    /** Kilat harus muncul tepat di ketukan pada hasil ekspor. */
    @Test
    fun eksporKilatDiKetukan() {
        val output = export(Project(name = "uji", ratio = "16:9", clips = listOf(clip().copy(end = 2.0)), jj = "kilat", beats = listOf(1.0)))
        val before = brightness(output, 0.5)
        val on = brightness(output, 1.03)
        assertTrue("Kilat tidak terlihat: $before -> $on", on > before + 50)
    }

    @Test
    fun eksporFiturBaru() {
        val photo = File(context.cacheDir, "stiker.png")
        android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888).also { it.eraseColor(-65536) }
            .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, photo.outputStream())
        val first = clip().copy(end = 2.0, turn = 90, mirror = true, brightness = 0.2f, contrast = 0.3f, saturation = -0.5f,
            keyframes = listOf(Keyframe(0.0), Keyframe(1.5, 1.8f, 0.3f, 0f, 20f, "pantul")))
        val second = clip().copy(start = 5.0, speed = 2f, transition = "zoom")
        val project = Project(
            name = "uji", clips = listOf(first, second), jj = "campur", beats = listOf(0.3, 0.8, 1.3, 2.3),
            texts = listOf(
                TextItem(text = "3D", start = 0.0, end = 2.0, depth = true, motion = "ketukan"),
                TextItem(text = "Stiker", image = photo.path, start = 0.5, end = 2.5, track = listOf(TrackPoint(0.5, 0.2f, 0.2f), TrackPoint(2.5, 0.8f, 0.8f, 1.5f))),
            ),
            music = Music(asset("musik.m4a").path, "musik"), musicFade = true,
        )
        assertEquals(project.duration, seconds(export(project)), 0.5)
        val store = Store(context)
        store.save(project)
        assertEquals(project, store.load().first { it.id == project.id })
        store.delete(project.id)
    }

    @Test
    fun editorKeyframeJjTeksDanLacak() {
        buka()
        tool("Gerakan")
        tool("Tambah titik")
        assertEquals(1, model.project!!.clips[0].keyframes.size)
        shot("11-keyframe")
        tap("Selesai")

        tool("Tulisan")
        rule.onNode(hasSetTextAction()).performTextInput("Ikuti")
        tap("Tambah")
        tool("Gaya 3D")
        tap("Selesai")
        val before = model.project!!.texts.single()
        rule.onNodeWithContentDescription("Layar").performTouchInput {
            swipe(Offset(width * 0.5f, height * 0.75f), Offset(width * 0.3f, height * 0.4f), 300)
        }
        rule.waitForIdle()
        assertTrue("Teks tidak ikut digeser", model.project!!.texts.single().x < before.x - 0.05f)
        shot("12-teks-3d")

        rule.runOnUiThread { model.track(before.id, 0.5f, 0.5f, 0.0) }
        rule.waitUntil(60_000) { model.busy.isEmpty() }
        assertTrue("Tidak ada jalur lacak", model.project!!.texts.single().track.size > 5)

        val music = Uri.fromFile(asset("musik.m4a"))
        var picked: Music? = null
        rule.runOnUiThread { model.addMusic(music) { picked = it } }
        rule.waitUntil(20_000) { picked != null }
        rule.runOnUiThread { model.edit(model.project!!.copy(music = picked)) }
        tool("JJ")
        tool("Tandai di sini")
        assertEquals(1, model.project!!.beats.size)
        tool("Cari ketukan dari musik")
        rule.waitUntil(30_000) { model.busy.isEmpty() }
        assertScreenShowsPicture()
        shot("13-jj")

        // Penjelajah efek: kategori, isi, lalu pengatur satu efek.
        tap("Selesai")
        tool("Efek")
        shot("32-kategori-efek")
        rule.onNodeWithText("Warna & Cahaya").performScrollTo().performClick()
        shot("33-efek-warna")
        rule.onNodeWithContentDescription("Efek Geser Hue").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("hue", model.project!!.clips.first().effects.single().type)
        assertScreenShowsPicture()
        shot("34-atur-efek")
        tap("Selesai")
        tool("Warna")
        tap("Atur sendiri")
        shot("14-atur-warna")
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

    /** Lensa kaca terangkat saat digeser dan pindah ke tab tempat jari dilepas. */
    @Test
    fun kacaNavigasiDigeser() {
        val home = rule.onNodeWithContentDescription("Beranda")
        home.performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(width * 0.115f, 0f), 30) }
        }
        rule.waitForIdle()
        shot("15-kaca-digeser")
        home.performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(Tab.PROJECTS, model.tab)
        shot("16-kaca-dilepas")
    }

    /** Saran AI hanya menerima jenis yang dikenal dan nilainya dibatasi. */
    @Test
    fun saranAiDibatasi() {
        val json = org.json.JSONArray(
            """[{"type":"filter","name":"hangat"},{"type":"speed","value":99},{"type":"jj","style":"goyang","power":9},
            {"type":"hapus_semua"},{"type":"filter","name":"tidak-ada"},{"type":"text","text":"Halo","start":100}]""",
        )
        val actions = aiActions(json)
        assertEquals(4, actions.size)
        val result = actions.filterIsInstance<AiAction.Change>().fold(Project(name = "uji", clips = listOf(clip()))) { p, a -> a.apply(p) }
        assertEquals("hangat", result.clips[0].filter)
        assertEquals(3f, result.clips[0].speed, 0f)
        assertEquals(2f, result.jjPower, 0f)
        assertTrue(result.texts.single().end <= result.duration)
    }

    /** Pertanyaan nyata ke server "Tanya ClipFlow". */
    @Test
    fun tanyaClipFlowMenjawab() {
        buka()
        shot("17-editor-baru")
        rule.onNodeWithContentDescription("Tanya ClipFlow").performClick()
        rule.waitForIdle()
        shot("18-tanya")
        tap("Warnanya biar lebih hangat")
        rule.waitUntil(90_000) { !model.tanya.asking && model.tanya.messages.size == 2 }
        val answer = model.tanya.messages.last()
        assertTrue("AI gagal: ${answer.text}", !answer.failed)
        shot("19-tanya-jawab")
        if (answer.actions.isNotEmpty()) {
            tap("Terapkan")
            rule.waitUntil(30_000) { model.busy.isEmpty() }
            shot("20-tanya-diterapkan")
        }
    }

    @Test
    fun editorPisahUrungkanDanTeks() {
        buka()
        shot("05-editor")
        tap("Edit klip")
        shot("35-alat-klip")
        tap("Tutup klip")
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

        tool("Tulisan")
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
        tool("Warna")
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

    @Test
    fun lapisanBertumpukPenandaDanPisahSemua() {
        buka()
        rule.runOnUiThread { model.edit(model.project!!.copy(ratio = "9:16")) }
        tool("Tambah")
        shot("21-menu-tambah")
        tap("Bentuk Bintang")
        tool("Tambah")
        tap("Bentuk Hati")
        assertEquals(listOf("bintang", "hati"), model.project!!.texts.map { it.shape })
        rule.onNodeWithContentDescription("Garis waktu").performTouchInput { swipeLeft(startX = right * 0.8f, endX = right * 0.5f, durationMillis = 400) }
        rule.waitForIdle()
        tap("Tandai")
        assertEquals(1, model.project!!.markers.size)
        shot("22-lapisan")
        tool("Pisah semua")
        assertEquals(2, model.project!!.clips.size)
        assertEquals(4, model.project!!.texts.size)
        rule.onAllNodesWithContentDescription("Sembunyikan lapisan")[0].performClick()
        rule.waitForIdle()
        assertEquals(1, model.project!!.texts.count { it.hidden })
        rule.onAllNodesWithContentDescription("Lapisan")[0].performClick()
        rule.waitForIdle()
        shot("23-alat-lapisan")
        tool("Gandakan")
        assertEquals(5, model.project!!.texts.size)
        tap("Lompat mundur")
        tap("Layar penuh")
        shot("24-layar-penuh")
        tap("Keluar layar penuh")

        val project = model.project!!
        val store = Store(context)
        store.save(project)
        assertEquals(project, store.load().first { it.id == project.id })
    }

    @Test
    fun eksporBentukDanTransparan() {
        export(
            Project(
                name = "uji", clips = listOf(clip().copy(end = 1.5)),
                texts = SHAPES.mapIndexed { i, (id, label) -> TextItem(text = label, shape = id, start = 0.0, end = 1.5, y = 0.1f + i * 0.07f, opacity = 0.6f, motion = "pudar") },
                music = Music(asset("musik.m4a").path, "musik"), musicOff = true,
            ),
        )
    }

    @Test
    fun barisSubtitleDariKata() {
        val words = "halo semua selamat datang di video saya. hari ini kita belajar".split(" ").mapIndexed { i, w -> Word(w, i * 0.4, i * 0.4 + 0.3) }
        val lines = Subtitles.lines(words, 10.0)
        assertTrue("$lines", lines.size >= 2 && lines.all { it.sub && it.text.length <= 30 && it.end > it.start })
        lines.zipWithNext().forEach { (a, b) -> assertTrue("Tumpang tindih: $a $b", a.end <= b.start + 0.001) }
        assertEquals(words.joinToString(" ") { it.text }, lines.joinToString(" ") { it.text })
    }

    /** Ucapan nyata (suara sintetis bahasa Indonesia) ditulis oleh server menjadi subtitle. */
    @Test
    fun subtitleDariAudio() {
        buka()
        val music = Music(asset("ucapan.m4a").path, "ucapan")
        // Perpanjang video supaya seluruh ucapan muat.
        rule.runOnUiThread { model.edit(model.project!!.copy(music = music)) }
        tool("Subtitle")
        rule.runOnUiThread { model.subtitleError = "" }
        tool("Buat subtitle")
        rule.waitUntil(150_000) { model.busy.isEmpty() && (model.project!!.texts.any { it.sub } || model.subtitleError.isNotEmpty()) }
        val text = model.project!!.texts.filter { it.sub }.joinToString(" ") { it.text }.lowercase()
        assertTrue("Subtitle gagal: ${model.subtitleError} / $text", "video" in text)
        tap("Selesai")
        shot("25-subtitle")
    }

    private fun photo(name: String, color: Int): Uri {
        val file = File(context.cacheDir, name)
        val bitmap = android.graphics.Bitmap.createBitmap(720, 1280, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(color)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = -1
        canvas.drawCircle(360f, 520f, 210f, paint)
        paint.color = -16777216
        canvas.drawCircle(290f, 480f, 30f, paint)
        canvas.drawCircle(430f, 480f, 30f, paint)
        canvas.drawRect(180f, 900f, 540f, 1000f, paint)
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
        return Uri.fromFile(file)
    }

    /** Foto langsung jadi proyek JJ, bisa diekspor, dan bingkainya bisa disimpan sebagai gambar. */
    @Test
    fun fotoMenjadiJj() {
        val photos = listOf(photo("a.jpg", -12303190), photo("b.jpg", -7650029))
        rule.runOnUiThread { model.create(photos, jj = true) }
        rule.waitUntil(90_000) { model.project != null && model.busy.isEmpty() }
        val project = model.project!!
        assertEquals(2, project.clips.size)
        assertTrue(project.clips.all { it.photo })
        assertEquals("pro", project.jj)
        assertEquals(4.0, project.duration, 0.1)
        shot("29-jj-panel")
        assertScreenShowsPicture()
        shot("29b-jj-pratinjau")
        tap("Kembar atas-bawah")
        // Tepat di ketukan pertama (geser) dan kedua (putar), dilihat di pratinjau.
        tap("Selesai")
        tap("Lompat maju")
        shot("30-pratinjau-efek")
        val output = export(model.project!!)
        assertEquals(4.0, seconds(output), 0.4)
        val frames = MediaMetadataRetriever().run {
            setDataSource(output.path)
            listOf(0.52, 1.02, 1.52, 1.9).map { getFrameAtTime((it * 1_000_000).toLong(), MediaMetadataRetriever.OPTION_CLOSEST)!! }.also { release() }
        }
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        if (dir != null) {
            val sheet = android.graphics.Bitmap.createBitmap(frames[0].width * frames.size, frames[0].height, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(sheet)
            frames.forEachIndexed { i, f -> canvas.drawBitmap(f, (i * f.width).toFloat(), 0f, null) }
            File(dir, "31-hasil-ekspor-jj.png").outputStream().use { sheet.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        val still = runBlocking { Exporter.frame(context, model.project!!, 1.0) }
        assertTrue(Store(context).savePicture(still))
    }

    /** Lirik ketikan sendiri mengikuti penanda. */
    @Test
    fun lirikMengikutiPenanda() {
        val lines = Subtitles.fromText("satu dua\ntiga empat\n\nlima", listOf(1.0, 2.0, 4.0), 10.0, emptyList())
        assertEquals(listOf(1.0, 2.0, 4.0), lines.map { it.start })
        assertEquals(2.0, lines[0].end, 0.001)
        assertTrue(lines.all { it.sub && it.end > it.start })
    }

    /** Semua gaya JJ diekspor tanpa gagal. */
    @Test
    fun eksporSemuaGayaJj() {
        val styles = JJ_STYLES.map { it.first }.filter { it != "mati" }
        styles.chunked(3).forEach { group ->
            group.forEach { style ->
                export(Project(name = "uji", clips = listOf(clip().copy(end = 1.0)), jj = style, beats = listOf(0.2, 0.5), jjTwin = style == "pro"))
            }
        }
    }
}
