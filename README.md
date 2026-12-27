# Dhadak

A **private-by-default, offline-first GPS fitness tracker for Android** built with Kotlin, Jetpack Compose, and Material 3.

**Version:** `3.0` · **Package ID:** `com.thereache.dhadak` · **SDK:** Android 7.0 (`minSdk 24`) – Android 17 (`targetSdk 37`)

**No account · No cloud sync · No ads · No analytics · HTTPS only**

Every workout, GPS track, split, route, local segment, personal record, gear item, and preference stays strictly on your device. Vector map tiles load from OpenFreeMap over HTTPS when viewing uncached areas and can be saved locally for offline use.

---

## Features

### Live GPS Tracking & Recording
- **Quick-start recording screen:** Choose Run, Ride, or additional sports (Walk, Hike) with a full-bleed live map, expandable telemetry card, pocket lock, and Pause/Resume/Finish controls.
- **Accurate GPS with stationary drift lock:** Uses a single primary provider (`GPS_PROVIDER` when enabled, with Android 12+ `FUSED_PROVIDER` or `NETWORK_PROVIDER` fallback) to avoid ping-pong jumps. Doppler speed confidence filtering and an accuracy-scaled deadband hold your position steady and keep speed at zero while standing still.
- **Adaptive accuracy gate:** Filters coarse fixes above your chosen threshold (default `25 m`, relaxing to `65 m` after `15 s` without a fix indoors or in urban canyons) with sport-aware teleport rejection.
- **Smart auto-pause & auto-resume:** Automatically drops amber break markers after `20 s` stopped and resumes on sustained movement away from the pause anchor.
- **Crash recovery & lock-screen view:** Persists active sessions and track points in Room (`active_sessions` / `active_track_points`) for recovery after unexpected stops, with an optional read-only lock-screen workout display.
- **Offline audio, off-route & wearable alerts:** Spoken split cues via Android Text-to-Speech, accuracy-scaled off-route vibration/voice/band alerts while following a route, and mirrored notifications for connected watches and smart bands.

### Interactive Maps & Offline Regions
- **MapLibre Native Android (`13.8.0`):** Hardware-accelerated OpenGL vector map rendering powered by OpenFreeMap tiles.
- **Style switcher:** **Positron** (switches automatically to bundled dark vector map in dark theme), **Liberty**, **Bright**, and **Dark**.
- **Floating map controls:** Layer picker sheet, `2D`/`3D` camera tilt toggle, rotating North compass, recenter button, and compact OpenStreetMap attribution button.
- **Routes & offline areas:** Search and filter saved routes, preview polylines in a draggable sheet, import/follow GPX routes, and download offline vector regions privately into app storage (`mbgl-offline.db`).

### Activity Details & Share Studio
- **Streamlined Save dialog:** Shows workout summary stats, title, and Save/Discard upfront, with notes, perceived effort, and gear tucked under an expandable **Add details** toggle.
- **Full-bleed Activity Detail:** Interactive route map with floating Back, Bookmark (Save Route), and overflow menu (`Save Route`, `New Segment`, `Export GPX`, `Edit`, `Delete`), paired with a spring-animated draggable bottom sheet showing core metrics (**Distance**, **Avg Pace/Speed**, **Moving Time**, **Elevation Gain**, **Max Elevation**) and expandable **Overview**, **Splits**, and **Charts** tabs with scrubbable elevation/speed profiles.
- **Swipeable Share Studio:** Full-screen carousel featuring 7 templates — poster cards (**Dark**, **Flame**, **Light**, **Minimal**) and transparent PNG stickers (**Splits**, **Route**, **Stats**) with a checkerboard preview — exported at full `1080×1350` resolution plus one-tap **Share GPX** via Android `FileProvider`.

### Progress, Segments, Gear & Backup
- **Progress dashboard:** **This week** 3-column summary, interactive 12-week area/line chart (Distance, Time, Climb), **Streak** counter with flame and 28-day consistency dots, 7-day proportional **Training Log** bubbles, **Best Efforts** preview, weekly goal progress ring, and sport breakdown.
- **Personal records & local segments:** Automatic offline tracking for `400 m`, `1 km`, `5 km`, `10 km`, `Half Marathon`, longest run/ride, and biggest climb, plus sliceable local route segments.
- **Gear tracker, scheduled backups & error log:** Track shoe and bike mileage with wear warnings; adjust theme, units (`km`/`mi`), default map style, auto-pause, voice cues, off-route alerts, lock-screen view, smart-band alerts, GPS accuracy filter, offline map cache, manual or scheduled (`WorkManager`) local JSON backup/restore via Android's Storage Access Framework (keeping the last 5 backups), and a size-capped, coordinate-redacted local error log shared only on request.

---

## Project Structure

```text
app/src/main/
├── assets/
│   └── map_style_dark.json        # Bundled offline dark vector map style
├── java/com/example/
│   ├── AppContainer.kt            # Manual constructor DI container
│   ├── DhadakApplication.kt       # App init and MapLibre setup
│   ├── MainActivity.kt            # Edge-to-edge host activity & lock-screen dialog
│   ├── data/
│   │   ├── backup/                # SAF backup writer & WorkManager scheduler
│   │   ├── db/                    # Room entities, DAOs, DhadakDatabase (v2)
│   │   ├── gpx/                   # XXE-safe GPX 1.1 parser/exporter & JSON backup
│   │   ├── logging/               # Size-capped, coordinate-redacted LocalErrorLogger
│   │   ├── map/                   # MapStyle definitions & offline region manager
│   │   ├── prefs/                 # DataStore preferences repository
│   │   └── repository/            # Transactional repository (PRs, segments, gear)
│   ├── domain/
│   │   ├── model/                 # SportType, GearCategory, LiveTrackingState
│   │   └── util/                  # BreakDetection, OffRouteDetector, GeoMath,
│   │                              # WorkoutAnalyzer, Formatters
│   ├── service/
│   │   ├── TrackingService.kt     # Foreground GPS service, recovery & drift filtering
│   │   ├── TrackingNotificationHelper.kt
│   │   └── VoiceCueEngine.kt      # Offline Android TextToSpeech cues
│   └── ui/
│       ├── components/            # OsmMapView, CompassOverlay, MapOverlayControls,
│       │                          # ShareStudioDialog, ActivityShareCard, Charts, CommonUi
│       ├── navigation/            # Adaptive NavigationBar / NavigationRail
│       ├── screens/               # Home, Maps, Record, LockScreenWorkoutView,
│       │                          # ActivityDetail, Progress, Profile
│       ├── theme/                 # Material 3 colors, bundled typography, shapes
│       └── viewmodel/             # MainViewModel (StateFlow / MVVM)
└── res/
    ├── font/                      # Bundled Outfit, Plus Jakarta Sans, JetBrains Mono
    └── xml/                       # backup_rules, data_extraction_rules,
                                   # network_security_config, file_paths
```

---

## Privacy & Permissions

| Area | Implementation |
| --- | --- |
| **No cloud backup** | `android:allowBackup="false"` with empty `backup_rules.xml` and `data_extraction_rules.xml` |
| **HTTPS only** | `network_security_config.xml` sets `cleartextTrafficPermitted="false"` |
| **Least-privilege permissions** | Foreground location (`ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`), `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION`, `POST_NOTIFICATIONS`, `WAKE_LOCK`, `VIBRATE`, `INTERNET`, `ACCESS_NETWORK_STATE` |
| **Zero storage permissions** | GPX import/export and JSON backups (manual or scheduled) use Android SAF pickers; shared cards, GPX files, and redacted error logs use `cacheDir/shares/` with `FileProvider` |

---

## Build & CI

```bash
# Build debug APK
./gradlew :app:assembleDebug

# Run local JVM unit & Robolectric tests
./gradlew :app:testDebugUnitTest

# Run Android Lint
./gradlew :app:lintDebug
```

GitHub Actions (`.github/workflows/build-apk.yml`) runs on `ubuntu-24.04` with Temurin JDK 21 to build APKs, run tests, run lint, and optionally sign release builds using repository secrets (`RELEASE_KEYSTORE_B64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_PASSWORD`, and optional `RELEASE_KEY_ALIAS`).

---

## Credits & Open-Source Libraries

- **[OpenStreetMap](https://www.openstreetmap.org/copyright)** — Map data © OpenStreetMap contributors (`ODbL`).
- **[OpenFreeMap](https://openfreemap.org/)** — Vector map tile hosting (Positron, Liberty, Bright, Dark).
- **[MapLibre Native](https://maplibre.org/)** — Open-source Android vector map renderer and offline region manager.
- **Android Jetpack & Kotlin** — Jetpack Compose, Material 3, Room, DataStore, Navigation Compose, Coroutines, and Robolectric.
- **Typography** — [Outfit](https://fonts.google.com/specimen/Outfit), [Plus Jakarta Sans](https://fonts.google.com/specimen/Plus+Jakarta+Sans), and [JetBrains Mono](https://fonts.google.com/specimen/JetBrains+Mono) bundled locally.

---

## License

Licensed under the [Apache License, Version 2.0](LICENSE) — Copyright © 2026 Thereache.

Third-party map data, tiles, libraries, and bundled fonts remain subject to their respective licenses and attribution requirements (OpenStreetMap `ODbL`, MapLibre, OpenFreeMap, and Google Fonts).
