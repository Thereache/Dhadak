# Ruta

A private-by-default running tracker with a daily step counter for Android:
no account, no ads, no paywall, no cloud sync, no analytics. Daily steps
come from the hardware step-counter sensor and never need GPS. While a
workout is recording, GPS routes are stored on the device only. The home
and live maps use your foreground location while they are on screen to
center the map and show your dot. Map tiles come from OpenFreeMap and
weather from Open-Meteo with coordinates rounded to about 1 km; both are
third-party requests made only by those features. Backup and export are
user-initiated through the system share sheet (JSON backup, CSV, GPX,
KML). Health Connect sync writes daily step totals only, is opt-in in
Settings, and Ruta never reads other apps' health data. Optional BYOK AI
insights (your own Groq, OpenRouter, or Gemini key) send step and workout
aggregates only, never GPS routes, notes, or photos, and only when you
tap generate after consenting per provider.

English UI, km/mi choice.

## Status

In active rescue (audit 2026-12-14): Compose app with Room data layer,
one foreground step service, MapLibre home and live maps, history,
stats with on-device insights, cumulative explored-cells map, Glance
widget, export/import, Health Connect write-only sync, and opt-in BYOK
AI insights. See `AGENTS.md` in this repo for agent rules and known debt.

## Build

CI-first (the dev machine has no JDK/Android SDK): every push builds a
debug APK and runs unit tests via GitHub Actions
(`.github/workflows/build.yml`); pushes to main with signing secrets
configured also build a signed, signature-verified release APK. The
Gradle wrapper (9.9.4) is committed to the repo with its
distributionSha256, so a machine with a JDK can build directly with
`./gradlew :app:assembleDebug`.

## Design

Direction D ("Map Today") is locked — see `DESIGN.md`.
