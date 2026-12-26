package com.example

import android.content.Context
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.FloatingSide
import com.example.service.CercleAccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Lot3BugsAndHygieneTest {

    @Test
    fun `floating button LayoutParams sets TYPE_ACCESSIBILITY_OVERLAY only in type not flags`() {
        val params = CercleAccessibilityService.buildFloatingButtonLayoutParams(
            sizePx = 104,
            side = FloatingSide.RIGHT,
            screenHeightPx = 2400,
            horizontalMarginPx = 20
        )

        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, params.type)
        assertNotEquals(
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            params.flags and WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        )
        assertTrue((params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0)
        assertTrue((params.flags and WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN) != 0)
    }

    @Test
    fun `nav handle LayoutParams sets TYPE_ACCESSIBILITY_OVERLAY only in type and drops unused flags`() {
        val params = CercleAccessibilityService.buildNavHandleLayoutParams(
            widthPx = 272,
            heightPx = 44,
            bottomMarginPx = 8
        )

        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, params.type)
        assertEquals(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, params.flags)
    }

    @Test
    fun `strings clearly state Android below 11 lacks screenshot capture`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val banner = context.getString(R.string.android_legacy_no_screenshot_banner)
        val overlayNotice = context.getString(R.string.overlay_no_screenshot_notice)
        val disclosure = context.getString(R.string.disclosure_body)

        assertTrue(banner.contains("Android < 11"))
        assertTrue(banner.contains("capture", ignoreCase = true))
        assertTrue(overlayNotice.contains("Android < 11"))
        assertTrue(disclosure.contains("Android < 11"))
    }

    @Test
    fun `repository hygiene files exist and unused firebase or secrets are removed`() {
        val rootDir = File("..")
        assertTrue("README.md should exist", File(rootDir, "README.md").exists())
        assertTrue("LICENSE should exist", File(rootDir, "LICENSE").exists())

        val gitignore = File(rootDir, ".gitignore").readText()
        assertTrue(gitignore.contains("*.jks"))
        assertTrue(gitignore.contains("*.keystore"))

        val rootGradle = File(rootDir, "build.gradle.kts").readText()
        val appGradle = File("build.gradle.kts").readText()
        val catalog = File(rootDir, "gradle/libs.versions.toml").readText()

        assertFalse(rootGradle.contains("google.services"))
        assertFalse(rootGradle.contains("secrets"))
        assertFalse(appGradle.contains("firebase"))
        assertFalse(appGradle.contains("google.services"))
        assertFalse(appGradle.contains("secrets {"))
        assertFalse(catalog.contains("firebase"))
        assertFalse(catalog.contains("secrets-gradle-plugin"))
        assertFalse(catalog.contains("google-services"))
        assertEquals("1.8.0", BuildConfig.VERSION_NAME)
        assertEquals(9, BuildConfig.VERSION_CODE)
    }
}
