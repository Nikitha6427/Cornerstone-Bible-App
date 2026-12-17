# Cornerstone — Premium Offline Android Bible

Cornerstone is a multilingual, offline-first native Android Bible application built with Kotlin, Jetpack Compose, Material 3, Room, SQLite FTS4, DataStore, Hilt, WorkManager, Jetpack Glance, Android TextToSpeech, and `MediaSessionCompat`.

All six bundled Bible translations (186,442 authentic verses across 66 books each) and seven OFL-licensed Noto fonts ship inside the APK so every core feature works immediately in airplane mode with zero `INTERNET` permission, no accounts, no analytics, and no remote backend.

## Architecture (13 Gradle Modules)

- `app` — Application entry point, Hilt DI graph, `MainActivity`, responsive `NavigationBar` / `NavigationRail`, deep-link routing (`cornerstone://`), and R8 release build configuration.
- `core/common` — Coroutine dispatchers, `DateUtils` (deterministic daily verse index), and `UnicodeTextSegmenter` (ICU `BreakIterator` grapheme/word/sentence snapping for Latin and Indic combining scripts).
- `core/designsystem` — Cornerstone brand palette (`#171F1A` Forest Black, `#32493C` Evergreen, `#D1BC8A` Antique Gold, `#F3EDDF` Parchment, `#000000` AMOLED Black), four complete themes (Light Parchment, Warm Sepia, Dark Forest, AMOLED Black), high-contrast & reduced-motion support, script-aware Noto typography, and adaptive launcher icon.
- `core/database` — Mutable personal Room database (`cornerstone_user.db`) completely separated from immutable scripture storage, DataStore `UserPreferencesRepository`, and versioned Storage Access Framework JSON `BackupManager` with pre-import validation and transactional restore.
- `core/scripture` — Immutable read-only `ScriptureDatabaseProvider` (atomic first-launch unpack from `assets/databases/scripture.db.gz`), `ScriptureRepository`, multilingual `BibleReferenceParser`, FTS4 + Indic Unicode-aware search, deterministic Verse of the Day, and validated local USFM import into a separate `scripture_imported.db`.
- `core/narration` — Offline-only `OfflineNarrationEngine` (strictly filters `!voice.isNetworkConnectionRequired` and installed voices, never falls back to online TTS), reliable pause/resume via tracked Unicode-safe word offset, `UtteranceProgressListener.onRangeStart` synchronized Word/Sentence/Verse highlighting with explicit `VERSE_FALLBACK` reporting when unsupported, sleep timer, and `NarrationPlaybackService` (`MediaSessionCompat`, AudioFocus, headphone disconnect pause).
- `feature/home` — Editorial Home screen backed exclusively by real local database state.
- `feature/reader` — Distraction-free Bible reader with immersive mode, horizontal chapter swipe, parallel translation view, multi-verse selection, contextual action panel, offline editorial PNG verse image renderer (`VerseImageRenderer`), synchronized gold narration highlighting + auto-scroll + Return to Narration pill, compact mini-player, and full-screen audio player sheet.
- `feature/search` — Fast debounced offline search with reference lookup, translation/testament filters, highlighted snippets, and search history.
- `feature/library` — Bookmarks, custom collections, favorites, color-filtered highlights, notes (create/edit/delete with Undo), and reading history.
- `feature/plans` — 30-day NT, 90-day Bible, 365-day Bible, 30-day Psalms, and 31-day Proverbs plans, genuine chapter completion tracking, streaks, weekly activity, missed-day catch-up, and pause/resume.
- `feature/settings` — Local activity profile, independent UI language (`en`, `ta`, `hi`, `te`, `ml`, `kn`) vs Bible language, themes, accessibility, offline voice management, WorkManager local reminders with quiet hours and `BootTimezoneReceiver`, SAF backup/restore, local USFM import, and licences viewer.
- `feature/widgets` — Three Jetpack Glance widgets (Verse of the Day, Continue Reading, Reading Plan Progress) with light/dark themes and deep links.
- `tools/scripture-import` — Reproducible Python dataset preparation pipeline (`prepare_scripture.py`).

## Bundled Authentic Scripture Datasets

Sourced from [eBible.org](https://ebible.org/find/) and verified as `Redistributable=True`:

| ID | Code | Translation | Books / Chapters / Verses | Licence |
|---|---|---|---|---|
| `engwebp` | `WEB` | World English Bible | 66 / 1,189 / 31,098 | Public Domain |
| `tam2017` | `IRV-TA` | Tamil Indian Revised Version | 66 / 1,189 / 31,103 | CC-BY-SA 4.0 (Bridge Connectivity Solutions) |
| `hin2017` | `IRV-HI` | Hindi Indian Revised Version | 66 / 1,189 / 31,104 | CC-BY-SA 4.0 (Bridge Connectivity Solutions) |
| `tel2017` | `IRV-TE` | Telugu Indian Revised Version | 66 / 1,189 / 31,004 | CC-BY-SA 4.0 (Bridge Connectivity Solutions) |
| `mal` | `IRV-ML` | Malayalam Indian Revised Version | 66 / 1,189 / 31,102 | CC-BY-SA 4.0 (Bridge Communication Systems) |
| `kanirv` | `IRV-KN` | Kannada Indian Revised Version | 66 / 1,189 / 31,031 | CC-BY-SA 4.0 (Bridge Connectivity Solutions) |

Full SHA-256 checksums, copyright notices, source URLs, and validation reports are located in `docs/scripture/`.

## Rebuilding Scripture Datasets

```bash
cd tools/scripture-import
python3 prepare_scripture.py
```

## Building & Testing

Requirements: JDK 17, Android SDK 35 (`platforms;android-35`, `build-tools;35.0.0`).

```bash
./gradlew :app:assembleDebug testDebugUnitTest :app:lintDebug
```

Release build (R8 + resource shrinking):

```bash
./gradlew :app:assembleRelease
```

## Verified Build, Test & Benchmark Results

- **Gradle Debug APK**: Built cleanly (`app/build/outputs/apk/debug/app-debug.apk`, 57 MB, `minSdk 26`, `targetSdk 35`, zero `INTERNET` permission).
- **Android Lint (`:app:lintDebug`)**: 0 errors across all 13 modules.
- **Unit Tests (`testDebugUnitTest`)**: Passed across `:core:common` (`UnicodeTextSegmenterTest`), `:core:scripture` (`BibleReferenceParserTest`), `:core:database` (`BackupPayloadValidationTest`), and `:feature:plans` (`ReadingStreakTest`).
- **Measured Offline SQLite Benchmarks** (on bundled 186,442-verse database):
  - First-launch gzip unpack (26.26 MB → 93.75 MB): `370.5 ms`
  - Single chapter load (John 3, 36 verses): `0.57 ms`
  - English FTS4 prefix search (`shepherd*`, 80 hits): `0.69 ms`
  - Indic Unicode-aware search: Tamil `13.39 ms`, Hindi `3.98 ms`, Telugu `3.72 ms`, Malayalam `22.90 ms`, Kannada `3.45 ms`.

## Remaining Environment Limitations

- **On-device / Emulator Verification & Screenshots**: No Android emulator or physical ADB device is attached in this build container, so instrumented UI tests, ADB screenshots, real-device TalkBack traversal, lock-screen TTS playback, and on-device cold/warm startup profiling have not been executed here and should be run on a physical Android device or emulator via `adb install app-debug.apk`.
- **Release Signing Key**: `assembleRelease` is configured with R8 and resource shrinking; supply a local release keystore in `signingConfigs` before Play Store or sideload distribution.
- **Offline TTS Voices**: Audio narration in Tamil, Hindi, Telugu, Malayalam, and Kannada requires the corresponding offline voice data to be installed on the user's Android device via Android Text-to-Speech settings (Cornerstone detects missing voices and directs the user there without falling back to online synthesis).
