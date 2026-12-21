# Dhadak

A **private-by-default, offline-first GPS fitness tracker for Android** built with Kotlin, Jetpack Compose, and Material 3.

**No account · No cloud sync · No ads · No analytics · HTTPS only**

Every workout, GPS track, split, route, local segment, personal record, gear item, and preference is stored strictly on your device. Map tiles load from OpenFreeMap over HTTPS when viewing uncached areas and can be downloaded for offline use without an API key.

- **Package ID:** `com.thereache.dhadak`
- **Min / Target SDK:** Android 7.0 (`minSdk 24`) / Android 17 (`targetSdk 37`)
- **Language:** English UI, Metric (`km`) & Imperial (`mi`) toggle
- **Theme:** System / Light / Dark

---

## Features

### Live GPS Tracking
- **High-accuracy positioning** using native Android `LocationManager` (`GPS_PROVIDER` at `0 m` threshold) plus Android 12+ OS `FUSED_PROVIDER` (`QUALITY_HIGH_ACCURACY`) — no Google Play Services required.
- **Freshness + accuracy scoring** (`isBetterLocation`) so coarse cell/Wi-Fi fixes never pull the live dot off your spot once satellite GPS locks (`≤ 20 m`).
- **Auto-centering live dot & accuracy ring** at street-level zoom (`16.5`) that updates immediately on map load and snaps when a sharper fix arrives; panning manually pauses auto-follow until you tap **Locate**.
- **Adaptive accuracy bar** (user-configurable default `25 m`, relaxing to `65 m` after `15 s` without a fix indoors or in urban canyons) with sport-aware teleport rejection.
- **Smart auto-pause & auto-resume** (`StationaryTracker` + `AutoResumeDetector`): drops amber break markers after `20 s` stopped, and automatically resumes even after a manual pause once sustained movement `≥ 12 m` away from the pause anchor holds for `3 s`.
- **Voice cues (offline TTS)** and **smart-band mirrored alerts** for splits, auto-pause, and turn cues while following a saved route.
- **Pocket lock** to prevent accidental taps while recording.

### Maps & Offline Regions
- **MapLibre Native Android SDK (`13.8.0`)** with OpenFreeMap vector tiles — no API keys and no tile-usage-policy blocks.
- **Style switcher:** `Auto` (OpenFreeMap Positron in light mode, bundled `map_style_dark.json` in dark mode), `Liberty`, `Bright`, and `Dark`.
- **Offline area downloader** storing vector map regions privately in app storage (`mbgl-offline.db`) with zero storage permissions.
- **Jitter-simplified route rendering** (`GeoMath.simplified`) keeping stored GPS tracks untouched.

### Analytics, Segments, Gear & Sharing
- **Activity details:** interactive MapLibre route map, scrubbable elevation/speed profile chart, per-km splits, matched local segments, edit/delete, and save-as-route.
- **Strava-style Share Card:** renders a `1080×1350` PNG summary card with your GPS route and key metrics in **Dark**, **Flame**, or **Light** themes, plus one-tap **Share GPX** via Android `FileProvider` (zero storage permissions).
- **Local segments & personal records:** automatic offline matching for `400 m`, `1 km`, `5 km`, `10 km`, `Half Marathon`, longest run/ride, and biggest climb.
- **Gear tracker:** track mileage for running shoes and bikes with wear progress bars and replacement warnings.
- **Weekly goals, streaks & charts:** distance/time goal rings, 12-week volume bar chart, and activity heatmap.
- **GPX 1.1 & JSON backup:** import/export GPX tracks and full local JSON backups/restores using Android's Storage Access Framework (SAF).

---

## Project Structure

Dhadak follows a clean, single-module layered architecture:

```text
app/src/main/
├── assets/
│   └── map_style_dark.json       # Bundled offline dark vector style (OpenFreeMap)
├── java/com/example/
│   ├── AppContainer.kt           # Manual constructor DI container
│   ├── DhadakApplication.kt      # MapLibre init (guarded for JVM tests)
│   ├── MainActivity.kt           # Edge-to-edge host activity
│   ├── data/
│   │   ├── db/                   # Room entities, DAOs, DhadakDatabase
│   │   ├── gpx/                  # XXE-safe GPX 1.1 parser/exporter & JSON backup
│   │   ├── map/                  # MapStyle definitions & MapLibre OfflineMapManager
│   │   ├── prefs/                # DataStore preferences repository
│   │   └── repository/           # Transactional repository (PRs, segments, gear)
│   ├── domain/
│   │   ├── model/                # SportType, GearCategory, LiveTrackingState, etc.
│   │   └── util/                 # BreakDetection, GeoMath, WorkoutAnalyzer, Formatters
│   ├── service/
│   │   ├── TrackingService.kt    # Foreground GPS service & accuracy pipeline
│   │   ├── TrackingNotificationHelper.kt
│   │   └── VoiceCueEngine.kt     # Offline Android TextToSpeech cues
│   └── ui/
│       ├── components/           # OsmMapView, Charts, ActivityShareCard, CommonUi
│       ├── navigation/           # Adaptive NavigationBar / NavigationRail
│       ├── screens/              # Home, Record, ActivityDetail, Progress, Maps, Profile
│       ├── theme/                # Material 3 colors, bundled typography, shapes
│       └── viewmodel/            # MainViewModel (StateFlow / MVVM)
└── res/
    ├── font/                     # Bundled Outfit, Plus Jakarta Sans, JetBrains Mono
    └── xml/                      # backup_rules, data_extraction_rules,
                                  # network_security_config, file_paths
```

---

## Privacy & Permissions

| Rule | Implementation |
| --- | --- |
| **No cloud backup** | `android:allowBackup="false"`, empty `backup_rules.xml` and `<cloud-backup>` in `data_extraction_rules.xml` |
| **HTTPS only** | `network_security_config.xml` sets `cleartextTrafficPermitted="false"` |
| **Least-privilege permissions** | `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` (foreground only — no `ACCESS_BACKGROUND_LOCATION`), `FOREGROUND_SERVICE_LOCATION`, `POST_NOTIFICATIONS`, `WAKE_LOCK`, `INTERNET`, `ACCESS_NETWORK_STATE` |
| **Zero storage permissions** | GPX import/export and JSON backup use Android SAF file pickers; share cards/GPX use `cacheDir/shares/` + `FileProvider` |

---

## Build & CI

### Local Build
```bash
# Build debug APK
./gradlew :app:assembleDebug

# Run local JVM unit & Robolectric tests
./gradlew :app:testDebugUnitTest

# Run Android lint
./gradlew :app:lintDebug
```

### GitHub Actions Workflow
`.github/workflows/build-apk.yml` provides a hardened CI pipeline:
- Runs on `ubuntu-24.04` with Temurin **JDK 21** and pinned action commit SHAs.
- Installs Android SDK `platforms;android-37.0` and `build-tools;37.0.0` via manual command-line tools download with SHA-1 verification.
- Builds the debug APK, runs unit tests, runs lint (printing SARIF errors on failure), and uploads artifacts.
- Supports signed release APK builds on `push` to `main`/`master`, version tags (`v*`), and manual `workflow_dispatch` when these GitHub repository secrets are set:
  - `RELEASE_KEYSTORE_B64` (base64-encoded `.jks` keystore)
  - `RELEASE_STORE_PASSWORD`
  - `RELEASE_KEY_PASSWORD`
  - `RELEASE_KEY_ALIAS` (optional if alias is already `upload`; automatically mapped in CI)

---

## Credits & Acknowledgements

- **[OpenStreetMap](https://www.openstreetmap.org/copyright)** — Map data © OpenStreetMap contributors.
- **[OpenFreeMap](https://openfreemap.org/)** — Free, keyless vector map tile hosting (Positron, Liberty, Bright, Dark).
- **[MapLibre Native](https://maplibre.org/)** — Open-source Android vector map renderer and offline region manager.
- **Android Jetpack & Kotlin** — Jetpack Compose, Material 3, Room, DataStore, Navigation Compose, Coroutines, and Robolectric.
- **Typography** — [Outfit](https://fonts.google.com/specimen/Outfit), [Plus Jakarta Sans](https://fonts.google.com/specimen/Plus+Jakarta+Sans), and [JetBrains Mono](https://fonts.google.com/specimen/JetBrains+Mono) bundled locally.

---

## License & Disclaimer

Please respect the licenses and attribution requirements of OpenStreetMap (`ODbL`), MapLibre, and OpenFreeMap when distributing builds or modifying this project.
