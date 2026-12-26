package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AppSettings
import com.example.data.model.TranslationService
import com.example.util.ScreenTranslator
import com.example.util.TranslationEngineExecutor
import com.example.util.TranslationEngineOutcome
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Lot1PrivacyAndTranslatorTest {

    private val defaultExecutor = ScreenTranslator.engineExecutor

    @After
    fun tearDown() {
        ScreenTranslator.engineExecutor = defaultExecutor
        ScreenTranslator.clearCacheForTests()
    }

    @Test
    fun `disclosure and privacy strings are honest about external uploads`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val disclosure = context.getString(R.string.disclosure_body)
        val serviceDesc = context.getString(R.string.accessibility_service_description)
        val badge = context.getString(R.string.privacy_badge)

        val forbidden = listOf("100 % local", "strictement local", "0 collecte", "zéro collecte", "aucune collecte")
        for (phrase in forbidden) {
            assertFalse("disclosure_body should not contain '$phrase'", disclosure.contains(phrase, ignoreCase = true))
            assertFalse("accessibility_service_description should not contain '$phrase'", serviceDesc.contains(phrase, ignoreCase = true))
            assertFalse("privacy_badge should not contain '$phrase'", badge.contains(phrase, ignoreCase = true))
        }

        assertTrue(disclosure.contains("OCR", ignoreCase = true))
        assertTrue(disclosure.contains("Lens", ignoreCase = true))
        assertTrue(disclosure.contains("Bing", ignoreCase = true))
        assertTrue(disclosure.contains("Yandex", ignoreCase = true))
        assertTrue(disclosure.contains("TinEye", ignoreCase = true))
        assertTrue(disclosure.contains("traduction", ignoreCase = true))
    }

    @Test
    fun `first image upload consent defaults to false`() {
        assertFalse(AppSettings().hasConfirmedImageUpload)
    }

    @Test
    fun `translator strictly respects selected engine with no silent fallback`() = runTest {
        val calledServices = mutableListOf<TranslationService>()
        ScreenTranslator.engineExecutor = TranslationEngineExecutor { _, _, _, service ->
            calledServices.add(service)
            TranslationEngineOutcome.Failure("HTTP 429 quota dépassé")
        }

        for (service in TranslationService.entries) {
            calledServices.clear()
            ScreenTranslator.clearCacheForTests()

            val result = ScreenTranslator.translateBlocks(
                blocks = listOf("Hello world"),
                sourceLangCode = "en",
                targetLangCode = "fr",
                preferredService = service
            )

            assertEquals("Only chosen engine should be called for $service", listOf(service), calledServices)
            assertEquals("Original text kept on failure", listOf("Hello world"), result.translations)
            assertEquals(1, result.failedCount)
            assertNotNull("Expected explicit error message for $service", result.errorMessage)
            assertTrue(
                "Error message should mention ${service.displayName}",
                result.errorMessage!!.contains(service.displayName)
            )
            assertEquals(service, result.usedService)
        }
    }

    @Test
    fun `translator returns success from selected engine without errors`() = runTest {
        val calledServices = mutableListOf<TranslationService>()
        ScreenTranslator.engineExecutor = TranslationEngineExecutor { text, _, _, service ->
            calledServices.add(service)
            TranslationEngineOutcome.Success("[${service.shortCode}] $text", detectedSourceCode = "en")
        }

        val result = ScreenTranslator.translateBlocks(
            blocks = listOf("Good morning"),
            sourceLangCode = "auto",
            targetLangCode = "fr",
            preferredService = TranslationService.BING_TRANSLATOR
        )

        assertEquals(listOf(TranslationService.BING_TRANSLATOR), calledServices)
        assertEquals(listOf("[BT] Good morning"), result.translations)
        assertEquals("en", result.detectedSourceCode)
        assertEquals(0, result.failedCount)
        assertNull(result.errorMessage)
    }
}
