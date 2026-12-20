# Translation guide

English is the source language and the only language Ruta ships. The app
follows the system language; on Android 13 and newer the system per-app
language picker is enabled by `res/xml/locales_config.xml`.

## Files

| Language | File | Role |
|---|---|---|
| English (`en`) | `app/src/main/res/values/strings.xml` | Source, always complete |

The default folder has no language suffix. That is what makes English the
fallback on a device set to a language we do not ship yet.

## Adding a language

1. Copy the keys from `values/strings.xml` into
   `app/src/main/res/values-<code>/strings.xml`.
2. Translate values only. Never change a key or a placeholder.
3. Add the language code to `res/xml/locales_config.xml`.
4. Run `python3 scripts/check-strings.py`.
5. Build on CI. The string gate runs before Gradle.

Use the ISO 639-1 code for the folder (`de`, `fr`, `es`). For a regional
variant use `values-pt-rBR` and list `pt-BR` in `locales_config.xml`.

## Weblate and other platforms

The project uses plain Android string resources, which Weblate reads with its
"Android String Resource" format. A typical component setup:

- File mask: `app/src/main/res/values-*/strings.xml`
- Monolingual base file: `app/src/main/res/values/strings.xml`
- Source language: English
- Translation flags: none. The XML stays standard.

The same files work with Crowdin, Transifex, Lokalise and similar tools. Do
not wrap strings in custom formats or generated Kotlin constants; that breaks
the file mask and the placeholders.

## Key rules

- `snake_case`, prefixed by area: `home_`, `live_`, `finish_`, `history_`,
  `stats_`, `settings_`, `widget_`, `common_`.
- One key per meaning, not per word. `common_cancel` can be reused, but a
  label that happens to share a word gets its own key.
- Positional placeholders only: `%1$s`, `%2$d`. Never `%s` twice in a
  translatable string.
- Plurals use `<plurals>` with `one` and `other`, the categories English
  needs.
- Units, dates and numbers are localized at the call site. Do not hardcode a
  non-English locale tag in a formatter.
- `translatable="false"` is only for the brand and technical identifiers.
  Weblate will hide those keys.

## CI gate

`scripts/check-strings.py` fails on:

- a missing or extra key in any translation that exists
- an empty value
- a placeholder set that differs between English and a translation
- a missing `tools:locale="en"` marker
- a language folder that is not listed in `locales_config.xml`
- a manifest that does not reference the locale config

The gate runs as the first CI step, before Gradle, so a broken string cannot
reach the APK.

## English only policy

`values/strings.xml` is the only string resource file. New resource strings
go there directly; there is no second language file to update. Kotlin strings
on non-resource surfaces (TTS, notifications, AI prompts and catalog copy)
are written in English. The CI gate keeps the resource file complete.
