package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.ActivationGesture
import com.example.data.model.AppSettings
import com.example.data.model.ExternalBrowser
import com.example.data.model.FloatingSide
import com.example.data.model.ImageSearchEngine
import com.example.data.model.RecentSearchItem
import com.example.data.model.SearchMode
import com.example.data.model.ThemeMode
import com.example.data.model.TranslationLanguage
import com.example.data.model.TranslationService
import com.example.data.model.WebSearchEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private val Context.cercleDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "cercle_local_prefs"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val DEFAULT_WEB_ENGINE = stringPreferencesKey("default_web_engine")
        val DEFAULT_IMAGE_ENGINE = stringPreferencesKey("default_image_engine")
        val DEFAULT_TRANSLATION_SERVICE = stringPreferencesKey("default_translation_service")
        val DEFAULT_TARGET_LANG = stringPreferencesKey("default_target_lang")
        val EXTERNAL_BROWSER = stringPreferencesKey("external_browser")
        val ACTIVATION_GESTURE = stringPreferencesKey("activation_gesture")
        val FLOATING_ENABLED = booleanPreferencesKey("floating_enabled")
        val FLOATING_SIDE = stringPreferencesKey("floating_side")
        val FLOATING_OPACITY = floatPreferencesKey("floating_opacity")
        val HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val SAVE_LOCAL_HISTORY = booleanPreferencesKey("save_local_history")
        val HAS_CONFIRMED_IMAGE_UPLOAD = booleanPreferencesKey("has_confirmed_image_upload")
        val HISTORY_BLOB = stringPreferencesKey("local_history_blob")
    }

    val settingsFlow: Flow<AppSettings> = context.cercleDataStore.data.map { prefs ->
        AppSettings(
            defaultWebEngine = WebSearchEngine.fromName(prefs[Keys.DEFAULT_WEB_ENGINE]),
            defaultImageEngine = ImageSearchEngine.fromName(prefs[Keys.DEFAULT_IMAGE_ENGINE]),
            defaultTranslationService = TranslationService.fromName(prefs[Keys.DEFAULT_TRANSLATION_SERVICE]),
            defaultTargetLanguage = TranslationLanguage.fromCode(prefs[Keys.DEFAULT_TARGET_LANG]),
            externalBrowser = ExternalBrowser.fromName(prefs[Keys.EXTERNAL_BROWSER]),
            activationGesture = ActivationGesture.fromName(prefs[Keys.ACTIVATION_GESTURE]),
            floatingButtonEnabled = prefs[Keys.FLOATING_ENABLED] ?: true,
            floatingSide = FloatingSide.fromName(prefs[Keys.FLOATING_SIDE]),
            floatingOpacity = prefs[Keys.FLOATING_OPACITY] ?: 0.88f,
            hapticFeedbackEnabled = prefs[Keys.HAPTIC_ENABLED] ?: true,
            themeMode = ThemeMode.fromName(prefs[Keys.THEME_MODE]),
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            saveLocalHistory = prefs[Keys.SAVE_LOCAL_HISTORY] ?: false,
            hasConfirmedImageUpload = prefs[Keys.HAS_CONFIRMED_IMAGE_UPLOAD] ?: false
        )
    }

    val historyFlow: Flow<List<RecentSearchItem>> = context.cercleDataStore.data.map { prefs ->
        decodeHistory(prefs[Keys.HISTORY_BLOB].orEmpty())
    }

    suspend fun setDefaultWebEngine(engine: WebSearchEngine) {
        context.cercleDataStore.edit { it[Keys.DEFAULT_WEB_ENGINE] = engine.name }
    }

    suspend fun setDefaultImageEngine(engine: ImageSearchEngine) {
        context.cercleDataStore.edit { it[Keys.DEFAULT_IMAGE_ENGINE] = engine.name }
    }

    suspend fun setDefaultTranslationService(service: TranslationService) {
        context.cercleDataStore.edit { it[Keys.DEFAULT_TRANSLATION_SERVICE] = service.name }
    }

    suspend fun setDefaultTargetLanguage(language: TranslationLanguage) {
        context.cercleDataStore.edit { it[Keys.DEFAULT_TARGET_LANG] = language.code }
    }

    suspend fun setExternalBrowser(browser: ExternalBrowser) {
        context.cercleDataStore.edit { it[Keys.EXTERNAL_BROWSER] = browser.name }
    }

    suspend fun setActivationGesture(gesture: ActivationGesture) {
        context.cercleDataStore.edit {
            it[Keys.ACTIVATION_GESTURE] = gesture.name
            if (gesture == ActivationGesture.NAV_BAR_LONG_PRESS) {
                it[Keys.FLOATING_ENABLED] = false
            } else {
                it[Keys.FLOATING_ENABLED] = true
            }
        }
    }

    suspend fun setFloatingButtonEnabled(enabled: Boolean) {
        context.cercleDataStore.edit { it[Keys.FLOATING_ENABLED] = enabled }
    }

    suspend fun setFloatingSide(side: FloatingSide) {
        context.cercleDataStore.edit { it[Keys.FLOATING_SIDE] = side.name }
    }

    suspend fun setFloatingOpacity(opacity: Float) {
        context.cercleDataStore.edit { it[Keys.FLOATING_OPACITY] = opacity.coerceIn(0.35f, 1.0f) }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        context.cercleDataStore.edit { it[Keys.HAPTIC_ENABLED] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.cercleDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.cercleDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setSaveLocalHistory(enabled: Boolean) {
        context.cercleDataStore.edit {
            it[Keys.SAVE_LOCAL_HISTORY] = enabled
            if (!enabled) {
                it.remove(Keys.HISTORY_BLOB)
            }
        }
    }

    suspend fun setHasConfirmedImageUpload(confirmed: Boolean) {
        context.cercleDataStore.edit {
            it[Keys.HAS_CONFIRMED_IMAGE_UPLOAD] = confirmed
        }
    }

    suspend fun addHistoryItem(
        query: String,
        mode: SearchMode,
        engineName: String,
        imagePath: String? = null
    ) {
        val cleanQuery = query.trim().ifBlank {
            if (mode == SearchMode.IMAGE) "Recherche visuelle" else return
        }
        context.cercleDataStore.edit { prefs ->
            val saveEnabled = prefs[Keys.SAVE_LOCAL_HISTORY] ?: false
            if (!saveEnabled) return@edit
            val current = sanitizeMissingImages(
                decodeHistory(prefs[Keys.HISTORY_BLOB].orEmpty())
            ).toMutableList()
            val validImagePath = imagePath?.takeIf { it.isNotBlank() && File(it).exists() }
            current.removeAll { it.query.equals(cleanQuery, ignoreCase = true) && it.mode == mode }
            current.add(
                0,
                RecentSearchItem(
                    id = UUID.randomUUID().toString(),
                    query = cleanQuery.take(160),
                    mode = mode,
                    engineName = engineName,
                    timestampMs = System.currentTimeMillis(),
                    imagePath = validImagePath
                )
            )
            prefs[Keys.HISTORY_BLOB] = encodeHistory(current.take(MAX_HISTORY_ITEMS))
        }
    }

    suspend fun deleteHistoryItem(id: String) {
        context.cercleDataStore.edit { prefs ->
            val updated = decodeHistory(prefs[Keys.HISTORY_BLOB].orEmpty()).filterNot { it.id == id }
            prefs[Keys.HISTORY_BLOB] = encodeHistory(updated)
        }
    }

    suspend fun clearHistory() {
        context.cercleDataStore.edit { it.remove(Keys.HISTORY_BLOB) }
    }

    suspend fun clearTemporaryCache(): Long = withContext(Dispatchers.IO) {
        val capturesDir = File(context.cacheDir, CAPTURES_DIR_NAME)
        var freed = 0L
        if (capturesDir.exists()) {
            capturesDir.listFiles()?.forEach { file ->
                freed += file.length()
                file.delete()
            }
        }
        // Remove dangling imagePath references from saved history
        context.cercleDataStore.edit { prefs ->
            val raw = prefs[Keys.HISTORY_BLOB].orEmpty()
            if (raw.isNotBlank()) {
                val cleaned = sanitizeMissingImages(decodeHistory(raw))
                prefs[Keys.HISTORY_BLOB] = encodeHistory(cleaned)
            }
        }
        freed
    }

    private fun encodeHistory(items: List<RecentSearchItem>): String {
        return items.joinToString(RECORD_SEP) { item ->
            listOf(
                sanitize(item.id),
                sanitize(item.query),
                item.mode.name,
                sanitize(item.engineName),
                item.timestampMs.toString(),
                sanitize(item.imagePath.orEmpty())
            ).joinToString(FIELD_SEP)
        }
    }

    private fun decodeHistory(raw: String): List<RecentSearchItem> {
        if (raw.isBlank()) return emptyList()
        return raw.split(RECORD_SEP).mapNotNull { line ->
            val parts = line.split(FIELD_SEP)
            if (parts.size < 5) return@mapNotNull null
            val mode = SearchMode.entries.firstOrNull { it.name == parts[2] } ?: SearchMode.WEB
            val ts = parts[4].toLongOrNull() ?: return@mapNotNull null
            val candidatePath = parts.getOrNull(5)?.ifBlank { null }
            val existingPath = candidatePath?.takeIf { File(it).exists() }
            RecentSearchItem(
                id = parts[0],
                query = parts[1],
                mode = mode,
                engineName = parts[3],
                timestampMs = ts,
                imagePath = existingPath
            )
        }
    }

    private fun sanitizeMissingImages(items: List<RecentSearchItem>): List<RecentSearchItem> =
        sanitizeMissingImages(items) { path -> File(path).exists() }

    private fun sanitize(value: String): String =
        value.replace(FIELD_SEP, " ").replace(RECORD_SEP, " ").replace("\n", " ")

    companion object {
        const val CAPTURES_DIR_NAME = "captures"
        private const val MAX_HISTORY_ITEMS = 40
        private const val FIELD_SEP = "\u001F"
        private const val RECORD_SEP = "\u001E"

        internal fun sanitizeMissingImages(
            items: List<RecentSearchItem>,
            fileExists: (String) -> Boolean
        ): List<RecentSearchItem> = items.map { item ->
            val validPath = item.imagePath?.takeIf { it.isNotBlank() && fileExists(it) }
            if (validPath == item.imagePath) item else item.copy(imagePath = null)
        }
    }
}
