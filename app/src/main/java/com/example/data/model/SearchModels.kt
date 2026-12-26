package com.example.data.model

import android.graphics.RectF
import android.net.Uri
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.EngineBingColor
import com.example.ui.theme.EngineBraveColor
import com.example.ui.theme.EngineDeepLColor
import com.example.ui.theme.EngineDuckDuckGoColor
import com.example.ui.theme.EngineGoogleColor
import com.example.ui.theme.EngineLibreColor
import com.example.ui.theme.EngineStartpageColor
import com.example.ui.theme.EngineTinEyeColor
import com.example.ui.theme.EngineYandexColor

enum class SearchMode(val label: String) {
    WEB("Web"),
    IMAGE("Image"),
    TRANSLATE("Traduire")
}

enum class GestureTool(val label: String) {
    CIRCLE("Entourer"),
    HIGHLIGHT("Surligner"),
    TAP("Toucher")
}

enum class WebSearchEngine(
    val displayName: String,
    val shortCode: String,
    val description: String,
    val accentColor: Color,
    private val queryUrlTemplate: String
) {
    GOOGLE(
        displayName = "Google",
        shortCode = "G",
        description = "Résultats web rapides et riches",
        accentColor = EngineGoogleColor,
        queryUrlTemplate = "https://www.google.com/search?q=%s"
    ),
    BING(
        displayName = "Bing",
        shortCode = "B",
        description = "Moteur Microsoft avec cartes visuelles",
        accentColor = EngineBingColor,
        queryUrlTemplate = "https://www.bing.com/search?q=%s"
    ),
    DUCKDUCKGO(
        displayName = "DuckDuckGo",
        shortCode = "D",
        description = "Sans pistage ni profilage publicitaire",
        accentColor = EngineDuckDuckGoColor,
        queryUrlTemplate = "https://duckduckgo.com/?q=%s"
    ),
    BRAVE(
        displayName = "Brave Search",
        shortCode = "Br",
        description = "Index indépendant respectueux de la vie privée",
        accentColor = EngineBraveColor,
        queryUrlTemplate = "https://search.brave.com/search?q=%s"
    ),
    STARTPAGE(
        displayName = "Startpage",
        shortCode = "S",
        description = "Résultats Google proxifiés sans suivi",
        accentColor = EngineStartpageColor,
        queryUrlTemplate = "https://www.startpage.com/sp/search?query=%s"
    );

    fun buildUrl(query: String): String {
        val encoded = Uri.encode(query.trim())
        return queryUrlTemplate.format(encoded)
    }

    companion object {
        fun fromName(name: String?): WebSearchEngine =
            entries.firstOrNull { it.name == name } ?: DUCKDUCKGO
    }
}

enum class ImageSearchEngine(
    val displayName: String,
    val shortCode: String,
    val description: String,
    val accentColor: Color,
    val uploadUrl: String,
    val targetPackage: String? = null
) {
    GOOGLE_LENS(
        displayName = "Google Lens",
        shortCode = "GL",
        description = "Identification d’objets, lieux et textes",
        accentColor = EngineGoogleColor,
        uploadUrl = "https://lens.google.com/",
        targetPackage = "com.google.ar.lens"
    ),
    BING_VISUAL(
        displayName = "Bing Visual Search",
        shortCode = "BV",
        description = "Recherche visuelle et produits similaires",
        accentColor = EngineBingColor,
        uploadUrl = "https://www.bing.com/visualsearch"
    ),
    YANDEX_IMAGES(
        displayName = "Yandex Images",
        shortCode = "YI",
        description = "Très précis sur les sources et photos",
        accentColor = EngineYandexColor,
        uploadUrl = "https://yandex.com/images/search?rpt=imageview"
    ),
    TINEYE(
        displayName = "TinEye",
        shortCode = "TE",
        description = "Recherche inversée axée sur l’origine",
        accentColor = EngineTinEyeColor,
        uploadUrl = "https://tineye.com/"
    );

    companion object {
        fun fromName(name: String?): ImageSearchEngine =
            entries.firstOrNull { it.name == name } ?: GOOGLE_LENS
    }
}

enum class TranslationService(
    val displayName: String,
    val shortCode: String,
    val description: String,
    val accentColor: Color
) {
    GOOGLE_TRANSLATE(
        displayName = "Google Traduction",
        shortCode = "GT",
        description = "Large couverture linguistique mondiale",
        accentColor = EngineGoogleColor
    ),
    DEEPL(
        displayName = "DeepL",
        shortCode = "DL",
        description = "Traduction naturelle et nuancée",
        accentColor = EngineDeepLColor
    ),
    BING_TRANSLATOR(
        displayName = "Bing Traducteur",
        shortCode = "BT",
        description = "Traduction directe Microsoft",
        accentColor = EngineBingColor
    ),
    LIBRE_TRANSLATE(
        displayName = "LibreTranslate",
        shortCode = "LT",
        description = "Alternative open-source respectueuse",
        accentColor = EngineLibreColor
    );

    fun buildUrl(text: String, sourceLang: String, targetLang: String): String {
        val encoded = Uri.encode(text.trim())
        val sl = sourceLang.ifBlank { "auto" }
        val tl = targetLang.ifBlank { "fr" }
        return when (this) {
            GOOGLE_TRANSLATE -> "https://translate.google.com/?sl=$sl&tl=$tl&text=$encoded&op=translate"
            DEEPL -> {
                val safeText = encoded.replace("%2F", " ")
                "https://www.deepl.com/translator#$sl/$tl/$safeText"
            }
            BING_TRANSLATOR -> {
                val from = if (sl == "auto") "auto-detect" else sl
                "https://www.bing.com/translator/?from=$from&to=$tl&text=$encoded"
            }
            LIBRE_TRANSLATE -> "https://libretranslate.com/?source=$sl&target=$tl&q=$encoded"
        }
    }

    companion object {
        fun fromName(name: String?): TranslationService =
            entries.firstOrNull { it.name == name } ?: DEEPL
    }
}

enum class TranslationLanguage(val code: String, val displayName: String) {
    AUTO("auto", "Détection auto"),
    FR("fr", "Français"),
    EN("en", "Anglais"),
    ES("es", "Espagnol"),
    DE("de", "Allemand"),
    IT("it", "Italien"),
    PT("pt", "Portugais"),
    JA("ja", "Japonais"),
    ZH("zh", "Chinois"),
    AR("ar", "Arabe");

    companion object {
        fun targets(): List<TranslationLanguage> = entries.filter { it != AUTO }
        fun fromCode(code: String?): TranslationLanguage =
            entries.firstOrNull { it.code == code } ?: FR
    }
}

enum class ExternalBrowser(
    val displayName: String,
    val packageName: String?
) {
    SYSTEM("Système par défaut", null),
    CHROME("Google Chrome", "com.android.chrome"),
    FIREFOX("Firefox", "org.mozilla.firefox"),
    BRAVE("Brave", "com.brave.browser"),
    EDGE("Microsoft Edge", "com.microsoft.emmx"),
    DUCKDUCKGO("DuckDuckGo", "com.duckduckgo.mobile.android"),
    SAMSUNG("Samsung Internet", "com.sec.android.app.sbrowser");

    companion object {
        fun fromName(name: String?): ExternalBrowser =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

enum class ActivationGesture(val displayName: String, val description: String) {
    NAV_BAR_LONG_PRESS(
        "Appui long barre de nav",
        "Maintenez la barre inférieure pour déclencher la surcouche"
    ),
    FLOATING_BUTTON(
        "Bouton flottant",
        "Une bulle discrète reste accessible sur le bord de l’écran"
    ),
    BOTH(
        "Les deux",
        "Barre de navigation et bouton flottant actifs simultanément"
    );

    companion object {
        fun fromName(name: String?): ActivationGesture =
            entries.firstOrNull { it.name == name } ?: BOTH
    }
}

enum class FloatingSide(val displayName: String) {
    LEFT("Gauche"),
    RIGHT("Droite");

    companion object {
        fun fromName(name: String?): FloatingSide =
            entries.firstOrNull { it.name == name } ?: RIGHT
    }
}

enum class ThemeMode(val displayName: String) {
    SYSTEM("Système"),
    LIGHT("Clair"),
    DARK("Sombre");

    companion object {
        fun fromName(name: String?): ThemeMode =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

data class AppSettings(
    val defaultWebEngine: WebSearchEngine = WebSearchEngine.DUCKDUCKGO,
    val defaultImageEngine: ImageSearchEngine = ImageSearchEngine.GOOGLE_LENS,
    val defaultTranslationService: TranslationService = TranslationService.DEEPL,
    val defaultTargetLanguage: TranslationLanguage = TranslationLanguage.FR,
    val externalBrowser: ExternalBrowser = ExternalBrowser.SYSTEM,
    val activationGesture: ActivationGesture = ActivationGesture.BOTH,
    val floatingButtonEnabled: Boolean = true,
    val floatingSide: FloatingSide = FloatingSide.RIGHT,
    val floatingOpacity: Float = 0.88f,
    val hapticFeedbackEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val saveLocalHistory: Boolean = false,
    val hasConfirmedImageUpload: Boolean = false
)

data class RecentSearchItem(
    val id: String,
    val query: String,
    val mode: SearchMode,
    val engineName: String,
    val timestampMs: Long,
    val imagePath: String? = null
)

data class ScreenTextElement(
    val id: String,
    val text: String,
    val bounds: RectF,
    val isNormalized: Boolean = false
)

data class OverlaySessionData(
    val queryText: String,
    val mode: SearchMode,
    val croppedImagePath: String? = null,
    val spotlightRect: RectF? = null,
    val ocrText: String = "",
    val sourceLabel: String = "Écran actif"
)
