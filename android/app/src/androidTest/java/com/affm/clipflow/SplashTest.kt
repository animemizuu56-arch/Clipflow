package com.affm.clipflow

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SplashTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun pembukaBerjalanLaluSelesai() {
        var done = false
        rule.mainClock.autoAdvance = false
        rule.setContent { Splash { done = true } }
        var at = 0L
        for ((name, time) in listOf("26-pembuka-a" to 800L, "27-pembuka-b" to 1350L, "28-pembuka-c" to 1950L)) {
            rule.mainClock.advanceTimeBy(time - at)
            at = time
            rule.waitForIdle()
            Thread.sleep(400)
            val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: continue
            val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: continue
            File(dir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        assertTrue(done)
    }
}
