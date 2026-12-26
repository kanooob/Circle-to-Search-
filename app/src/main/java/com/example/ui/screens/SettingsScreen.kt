package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.model.ActivationGesture
import com.example.data.model.AppSettings
import com.example.data.model.ExternalBrowser
import com.example.data.model.FloatingSide
import com.example.data.model.ImageSearchEngine
import com.example.data.model.ThemeMode
import com.example.data.model.TranslationLanguage
import com.example.data.model.TranslationService
import com.example.data.model.WebSearchEngine
import com.example.ui.theme.PrivacyGreen
import com.example.ui.theme.WarningAmber
import com.example.util.BrowserLauncher
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: AppSettings,
    isAccessibilityEnabled: Boolean,
    onSetWebEngine: (WebSearchEngine) -> Unit,
    onSetImageEngine: (ImageSearchEngine) -> Unit,
    onSetTranslationService: (TranslationService) -> Unit,
    onSetTargetLanguage: (TranslationLanguage) -> Unit,
    onSetExternalBrowser: (ExternalBrowser) -> Unit,
    onSetActivationGesture: (ActivationGesture) -> Unit,
    onSetFloatingEnabled: (Boolean) -> Unit,
    onSetFloatingSide: (FloatingSide) -> Unit,
    onSetFloatingOpacity: (Float) -> Unit,
    onSetHapticEnabled: (Boolean) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetSaveLocalHistory: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onClearTempCache: () -> Unit,
    onOpenAccessibilityDisclosure: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val installedBrowsers = remember(context) {
        ExternalBrowser.entries.associateWith { browser ->
            BrowserLauncher.isPackageInstalled(context, browser.packageName)
        }
    }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Réglages",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Personnalisez gestes, moteurs, traduction et confidentialité",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 1. Geste d'activation
            item {
                SettingsSectionCard(
                    title = "Geste d’activation",
                    icon = Icons.Outlined.TouchApp
                ) {
                    ActivationGesture.entries.forEachIndexed { index, gesture ->
                        SelectableOptionRow(
                            title = gesture.displayName,
                            subtitle = gesture.description,
                            selected = settings.activationGesture == gesture,
                            onClick = { onSetActivationGesture(gesture) },
                            tag = "gesture_${gesture.name.lowercase()}"
                        )
                        if (index < ActivationGesture.entries.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SwitchSettingRow(
                        title = "Afficher le bouton flottant",
                        subtitle = "Bulle déplaçable sur le bord de l’écran",
                        checked = settings.floatingButtonEnabled,
                        onCheckedChange = onSetFloatingEnabled,
                        tag = "toggle_floating_button"
                    )

                    if (settings.floatingButtonEnabled) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Position du bouton",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FloatingSide.entries.forEach { side ->
                                    SegmentedChoicePill(
                                        label = side.displayName,
                                        selected = settings.floatingSide == side,
                                        onClick = { onSetFloatingSide(side) }
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Opacité du bouton",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${(settings.floatingOpacity * 100).roundToInt()} %",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = settings.floatingOpacity,
                                onValueChange = onSetFloatingOpacity,
                                valueRange = 0.35f..1f
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SwitchSettingRow(
                        title = "Retour haptique",
                        subtitle = "Légère vibration lors de l’activation",
                        checked = settings.hapticFeedbackEnabled,
                        onCheckedChange = onSetHapticEnabled,
                        tag = "toggle_haptic"
                    )
                }
            }

            // 2. Moteur web par défaut
            item {
                SettingsSectionCard(
                    title = "Moteur de recherche web par défaut",
                    icon = Icons.Outlined.Public
                ) {
                    WebSearchEngine.entries.forEachIndexed { index, engine ->
                        SelectableOptionRow(
                            title = engine.displayName,
                            subtitle = engine.description,
                            selected = settings.defaultWebEngine == engine,
                            badgeText = engine.shortCode,
                            badgeColor = engine.accentColor,
                            onClick = { onSetWebEngine(engine) },
                            tag = "setting_web_${engine.name.lowercase()}"
                        )
                        if (index < WebSearchEngine.entries.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }

            // 3. Moteur image par défaut
            item {
                SettingsSectionCard(
                    title = "Moteur de recherche image par défaut",
                    icon = Icons.Outlined.ImageSearch
                ) {
                    ImageSearchEngine.entries.forEachIndexed { index, engine ->
                        SelectableOptionRow(
                            title = engine.displayName,
                            subtitle = engine.description,
                            selected = settings.defaultImageEngine == engine,
                            badgeText = engine.shortCode,
                            badgeColor = engine.accentColor,
                            onClick = { onSetImageEngine(engine) },
                            tag = "setting_image_${engine.name.lowercase()}"
                        )
                        if (index < ImageSearchEngine.entries.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }

            // 4. Traduction intégrée
            item {
                SettingsSectionCard(
                    title = "Traduction intégrée",
                    icon = Icons.Outlined.Translate
                ) {
                    TranslationService.entries.forEachIndexed { index, service ->
                        SelectableOptionRow(
                            title = service.displayName,
                            subtitle = service.description,
                            selected = settings.defaultTranslationService == service,
                            badgeText = service.shortCode,
                            badgeColor = service.accentColor,
                            onClick = { onSetTranslationService(service) },
                            tag = "setting_translate_${service.name.lowercase()}"
                        )
                        if (index < TranslationService.entries.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "Langue cible par défaut",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowLanguageGrid(
                            selected = settings.defaultTargetLanguage,
                            onSelect = onSetTargetLanguage
                        )
                    }
                }
            }

            // 5. Navigateur externe
            item {
                SettingsSectionCard(
                    title = "Navigateur externe préféré",
                    icon = Icons.Outlined.OpenInBrowser
                ) {
                    ExternalBrowser.entries.forEachIndexed { index, browser ->
                        val installed = installedBrowsers[browser] ?: false
                        val subtitle = when {
                            browser == ExternalBrowser.SYSTEM -> "Utilise le navigateur défini dans Android"
                            installed -> "Installé sur cet appareil"
                            else -> "Non détecté (bascule auto sur défaut)"
                        }
                        SelectableOptionRow(
                            title = browser.displayName,
                            subtitle = subtitle,
                            selected = settings.externalBrowser == browser,
                            onClick = { onSetExternalBrowser(browser) },
                            tag = "setting_browser_${browser.name.lowercase()}"
                        )
                        if (index < ExternalBrowser.entries.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }

            // 6. Thème & Apparence
            item {
                SettingsSectionCard(
                    title = "Apparence & Thème",
                    icon = Icons.Outlined.Palette
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DarkMode,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        ThemeMode.entries.forEach { mode ->
                            SegmentedChoicePill(
                                label = mode.displayName,
                                selected = settings.themeMode == mode,
                                modifier = Modifier.weight(1f),
                                onClick = { onSetThemeMode(mode) }
                            )
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SwitchSettingRow(
                            title = "Couleurs dynamiques Material You",
                            subtitle = "Adapte la palette au fond d’écran (Android 12+)",
                            checked = settings.dynamicColor,
                            onCheckedChange = onSetDynamicColor,
                            tag = "toggle_dynamic_color"
                        )
                    }
                }
            }

            // 7. Confidentialité & Accessibilité
            item {
                SettingsSectionCard(
                    title = "Confidentialité & Accessibilité",
                    icon = Icons.Outlined.Shield
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenAccessibilityDisclosure)
                            .padding(16.dp)
                            .testTag("setting_open_accessibility")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AccessibilityNew,
                            contentDescription = null,
                            tint = if (isAccessibilityEnabled) PrivacyGreen else WarningAmber,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Service d’accessibilité Android",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (isAccessibilityEnabled) {
                                    "Actif — permet la surcouche au-dessus des autres apps"
                                } else {
                                    "Inactif — appuyez pour lire la notice et activer"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SwitchSettingRow(
                        title = "Mémoriser l’historique local",
                        subtitle = "Désactivé par défaut • Exclu des sauvegardes Android",
                        checked = settings.saveLocalHistory,
                        onCheckedChange = onSetSaveLocalHistory,
                        tag = "toggle_local_history"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ActionSettingRow(
                        title = "Vider le cache d’images temporaires",
                        subtitle = "Supprime les zones recadrées locales",
                        icon = Icons.Outlined.CleaningServices,
                        onClick = onClearTempCache,
                        tag = "setting_clear_cache"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ActionSettingRow(
                        title = "Effacer l’historique local",
                        subtitle = "Supprime toutes les recherches enregistrées",
                        icon = Icons.Outlined.DeleteOutline,
                        onClick = onClearHistory,
                        tag = "setting_clear_history"
                    )
                }
            }

            // 8. Version SemVer footer
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "Cercle • v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Capture d’écran automatique : Android 11+ requis (indisponible sur Android < 11).\nOCR local sur l’appareil. Les images recadrées et textes sont envoyés uniquement aux services tiers choisis (Lens, Bing, Yandex, TinEye, traducteur ou moteur web).\nVersioning SimVer",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SelectableOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    badgeText: String? = null,
    badgeColor: Color = MaterialTheme.colorScheme.primary,
    tag: String = ""
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .let { if (tag.isNotEmpty()) it.testTag(tag) else it }
    ) {
        if (badgeText != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = if (selected) "Sélectionné" else null,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(tag)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun ActionSettingRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    tag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(tag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SegmentedChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FlowLanguageGrid(
    selected: TranslationLanguage,
    onSelect: (TranslationLanguage) -> Unit
) {
    val rows = TranslationLanguage.targets().chunked(3)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { rowItems ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                rowItems.forEach { lang ->
                    val isSelected = lang == selected
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(lang) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp)
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = lang.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
                repeat(3 - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
