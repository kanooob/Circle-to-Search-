package com.example

import com.example.data.model.AppSettings
import com.example.data.model.RecentSearchItem
import com.example.data.model.SearchMode
import com.example.data.preferences.SettingsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Lot2AccessibilityAndHistoryTest {

    @Test
    fun `accessibility service config uses minimal required event types and flags`() {
        val xml = File("src/main/res/xml/accessibility_service_config.xml").readText()
        assertTrue(xml.contains("""android:accessibilityEventTypes="typeWindowStateChanged""""))
        assertFalse(xml.contains("typeWindowContentChanged"))
        assertTrue(xml.contains("""android:accessibilityFlags="flagDefault""""))
        assertFalse(xml.contains("flagReportViewIds"))
        assertFalse(xml.contains("flagRetrieveInteractiveWindows"))
        assertFalse(xml.contains("flagIncludeNotImportantViews"))
    }

    @Test
    fun `backup rules exclude datastore from cloud backup and device transfer`() {
        val legacyBackup = File("src/main/res/xml/backup_rules.xml").readText()
        val modernBackup = File("src/main/res/xml/data_extraction_rules.xml").readText()

        assertTrue(legacyBackup.contains("""<exclude domain="file" path="datastore/" />"""))
        assertTrue(modernBackup.contains("""<cloud-backup>"""))
        assertTrue(modernBackup.contains("""<device-transfer>"""))
        assertTrue(modernBackup.split("datastore/").size - 1 >= 2)
    }

    @Test
    fun `local history is disabled by default`() {
        assertFalse(AppSettings().saveLocalHistory)
    }

    @Test
    fun `sanitizeMissingImages removes deleted capture paths while keeping existing ones`() {
        val items = listOf(
            RecentSearchItem("1", "keep", SearchMode.IMAGE, "Google Lens", 1L, "/tmp/exists.jpg"),
            RecentSearchItem("2", "drop", SearchMode.IMAGE, "TinEye", 2L, "/tmp/deleted.jpg"),
            RecentSearchItem("3", "none", SearchMode.WEB, "DuckDuckGo", 3L, null)
        )

        val cleaned = SettingsRepository.sanitizeMissingImages(items) { path ->
            path == "/tmp/exists.jpg"
        }

        assertEquals("/tmp/exists.jpg", cleaned[0].imagePath)
        assertNull(cleaned[1].imagePath)
        assertNull(cleaned[2].imagePath)
    }
}
