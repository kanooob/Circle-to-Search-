# Cercle

Application Android (Kotlin / Jetpack Compose) de recherche contextuelle à l'écran inspirée de Circle to Search : entourez, surlignez ou touchez un élément, puis ouvrez les résultats dans le moteur web, visuel ou de traduction de votre choix.

## Confidentialité et fonctionnement réel

Cercle n'intègre ni compte utilisateur ni télémétrie propre, mais **tout ne reste pas local** :

- **Local sur l'appareil** : reconnaissance de texte (OCR ML Kit avec modèle latin embarqué) et lecture vocale (TTS Android).
- **Envoyé vers des services tiers uniquement sur action de l'utilisateur** :
  - **Recherche visuelle** : l'image recadrée est envoyée vers le moteur sélectionné (Google Lens, Bing Visual Search, Yandex Images ou TinEye). Une **confirmation explicite** est demandée avant le premier envoi d'image.
  - **Traduction** : le texte extrait est envoyé au service choisi (**Google Traduction**, **DeepL**, **Bing Traducteur** ou **LibreTranslate**). Chaque choix appelle strictement son propre endpoint, **sans basculement silencieux** vers Google ou un autre moteur. En cas d'échec (quota, clé requise, réseau), une erreur explicite est affichée.
  - **Recherche web** : la requête est envoyée au moteur choisi (Google, Bing, DuckDuckGo, Brave Search ou Startpage).
- **Historique local** : **désactivé par défaut**, exclu des sauvegardes Android (`backup_rules.xml` et `data_extraction_rules.xml`), et les références vers des captures temporaires supprimées sont automatiquement nettoyées.

## Accessibilité et compatibilité Android

Le service d'accessibilité (`accessibility_service_config.xml`) demande le strict nécessaire :
- Événements : `typeWindowStateChanged` uniquement.
- Flags : `flagDefault` uniquement.
- Capacités : `canRetrieveWindowContent="true"` (lecture du texte visible) et `canTakeScreenshot="true"` (capture sur Android 11+).

Limitation système :
- **Android 11+ (API 30+)** : capture d'écran automatique via `AccessibilityService.takeScreenshot()`, OCR local, sélection libre, recherche visuelle et traduction à l'écran.
- **Android < 11 (API 24 à 29)** : la capture d'écran automatique **n'est pas disponible** (limitation d'Android). Seule la lecture du texte visible et l'import manuel d'image fonctionnent.

## Tests et compilation

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

## Versioning (SimVer)

- **1.8.0** (`versionCode = 9`) — Auto-évaluation *MINOR* : reformulation honnête de la confidentialité, confirmation avant le premier envoi d'image, routage strict par moteur de traduction sans fallback silencieux, réduction des flags d'accessibilité, historique désactivé par défaut et exclu des sauvegardes Android, nettoyage des références de captures supprimées, clarification Android < 11, correction/durcissement des `LayoutParams` d'overlay, ajout de README/LICENSE, `.gitignore` (`*.jks`, `*.keystore`) et suppression de Firebase/Secrets inutilisés.

## Licence

Distribué sous licence MIT — voir le fichier [LICENSE](LICENSE).
