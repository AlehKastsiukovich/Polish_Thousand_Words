# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Read first

- `AGENTS.md` — git workflow (below is the short form) and the router for agent guides in `docs/agents/`.
- `docs/payments.md` — monetization decisions and store setup status.
- `docs/audio-generation.md` — how the word audio is produced.
- `docs/progress-sync.md` — how progress survives reinstall, Firebase setup, and quota.
- `PolishThousand-summary.md` — product promise, milestones, and content rules.

Git: branch `feature/PT-<n>-<short-name>` from `main`; one commit per task branch, updated with `git commit --amend`; message `[PT-<n>] <short-name>`; PR to `main`; after an amend on a pushed branch use `git push --force-with-lease`.

## Commands

Run everything from the repo root with the Gradle wrapper.

- Android debug build: `./gradlew :androidApp:assembleDebug` (verified). `androidApp/google-services.json` is gitignored and must exist locally for this build.
- iOS: open `iosApp/iosApp.xcodeproj` in Xcode. Its build phase runs `./gradlew :shared:embedAndSignAppleFrameworkForXcode`; do not run the framework task by hand unless debugging the Xcode integration. Signing needs `TEAM_ID` in `iosApp/Configuration/Config.xcconfig`.
- Web (wasmJs): **currently broken.** `./gradlew :shared:compileKotlinWasmJs` fails because `shared` has no `wasmJsMain` actuals for its `expect` declarations. The `:webApp:wasmJsBrowserDevelopmentRun` command in README.md will not work until those exist.

Tests:

- All Android host tests: `./gradlew :shared:testAndroidHostTest`
- One test class: `./gradlew :shared:testAndroidHostTest --tests "com.polish.thousand.sync.ProgressMergePolicyTest"` (verified, 6 tests pass)
- One test method: `--tests "com.polish.thousand.sync.ProgressMergePolicyTest.<methodName>"`
- iOS simulator tests: `./gradlew :shared:iosSimulatorArm64Test`
- `LearningJourneyTest` drives both ViewModels through the whole path the way `App.kt` does. Extend it when the lesson or review flow changes.

There is no lint or static analysis (no ktlint, detekt, or spotless) and no CI config in the repo.

Tool versions depend on each other, so upgrade them together and check the official tables first:

- AGP is limited by the installed Android Studio. Panda 4 (2025.3.4) opens projects up to AGP 9.2.
- Kotlin 2.4.20-2.4.21 supports AGP up to 9.3.1 and Gradle up to 9.7.0. Kotlin 2.5.0 supports AGP up to 9.4.1 and expects Xcode 27.
- Compose Multiplatform 1.12.2 needs compileSdk 37.0. Version 1.13 needs 37.1.
- `material3` is versioned separately. Take the version listed in the Compose Multiplatform release notes, because a newer one pulls in a newer Compose.

Generated content:

- `shared/src/commonMain/kotlin/com/polish/thousand/content/GeneratedB1RuLessons.kt` (100 lessons × 10 words) is produced by `python3 tools/generate_b1_lessons_from_csv.py` from the root `*_uk.csv`. Change the CSV or the script, then regenerate.
- Word audio: `node tools/generate_gemini_tts_audio.mjs --start 1 --end 10` (needs `GEMINI_API_KEY`), then `node tools/convert_wav_words_to_m4a.mjs` for the `.m4a` files the app reads. Output is under `shared/src/commonMain/composeResources/files/audio/`.

## Architecture

### Modules

- `shared/` holds almost all app code. `commonMain` has UI, state, content, sync, payments, and audio. Platform source sets (`androidMain`, `iosMain`) provide the `actual`s. Consumers are `androidApp`, `webApp`, and the iOS framework.
- `androidApp/` is the Android entry. `PolishThousandApplication` calls `initKoin`, and `MainActivity` hosts the root `App()` composable.
- `webApp/` is a wasmJs entry (`main.kt`), currently not building (see Commands).
- `iosApp/` is a SwiftUI host. `MainViewController()` in `shared/src/iosMain` is the Compose entry, and Koin is started from `KoinInit_iosKt.doInitKoinIos()`.
- `core/mvi` holds the store base classes. `core/design-system` holds theme and tokens.
- `multiplatform-convention-plugin/` is an included build that provides the `multiplatformLibrary` and `multiplatformComposeLibrary` plugins. New KMP modules should apply these instead of repeating target setup.

### Startup and DI

- `initKoin()` (`di/KoinInit.kt`) starts Koin with `appModule` (`di/AppModule.kt`). Singletons are `AppDispatchers`, `PaymentClient`, the platform audio player, `AppPersistence`, `ProgressSyncDependencies`, and `ProgressSyncCoordinator`.
- `ProgressSyncCoordinator` must stay a singleton: it has to outlive Activity recreation together with the ViewModels that hold it. Creating it selects the storage scope, which must happen before a ViewModel reads persistence.
- `App()` (`App.kt`) is the root composable shared by every platform. It gets everything from Koin and bridges effects between the two ViewModels.

### State and navigation (MVI)

- `StoreViewModel` (`core/mvi`): `dispatchIntent` → middlewares → `handleIntentAndReduce` → `reduceState` into a `StateFlow`. One-shot effects go through `sendEffect`. Async work uses `reduceAsync`.
- `AppViewModel` owns app-wide state, `AppUiState`. Navigation is a `backStack` of `AppRoute` values held in state, not a navigation library. Derived values such as `nextLesson` and `dueReviewCount` are computed properties on the state.
- `LessonViewModel` owns one lesson session through the phases Review → Learn → Practice and emits `LessonEffect`s.
- The glue between them is `LessonEffect.toAppIntents()` in `App.kt`, called from a `LaunchedEffect`. A flow that spans both ViewModels changes this block.

### Persistence

- `AppPersistence` (`content/AppPersistence.kt`) is an interface with an `expect Scope.provideAppPersistence()`. Android uses SharedPreferences and iOS uses `NSUserDefaults`.
- Storage is scoped. `switchScope()` selects the namespace for guest or signed-in user data. Resume and session state live in separate preferences.
- Android Auto Backup copies only the files listed in `androidApp/src/main/res/xml/`. Premium and paywall flags live in `polish_thousand_access`, which must never be listed there.

### Content and learning

- `MvpSeedContent` is the content entry point. Its path is `generatedB1RuLessons`, and each item has Polish text, a Russian and a Ukrainian translation, and examples. The support language chosen at onboarding (`SupportLanguage`) selects the translation shown.
- `LearningPath` defines the milestones (100, 250, 500, 750, 1000) and celebration triggers. `ReviewSchedule` handles spaced repetition.

### Cloud sync

- Local-first and optional. `ProgressSyncCoordinator` (`commonMain/sync`) signs in, moves guest progress into the account after the first successful sync, retries with backoff, and deletes the account.
- It contacts the cloud only at the end of a lesson or review, on reset, on language change, and on background/foreground. Per-tap changes only set `isDirty`. Keep it that way: every write uses the free Firestore quota.
- Platform seams are `AuthGateway` and `CloudProgressGateway`, provided by the `expect Scope.provideProgressSyncDependencies()`. Android implements them with Firebase Auth, Firestore, and Credential Manager. iOS, and Android without an OAuth client in `google-services.json`, use `noOpProgressSyncDependencies()`, which hides sign-in.
- Merge is `ProgressMergePolicy`, a pure function with no clock reads. Ordering comes from `VersionStamp` (wall time, logical counter, device id), and `generationId` plus `resetStamp` handle progress resets. Its tests check commutativity and idempotency, so keep it pure.
- Firestore layout is one document, `users/{uid}/state/progress`, enforced by `firestore.rules`. The progress itself is one compact text field written by `ProgressSnapshotCodec`, because every sync downloads all of it. The rules whitelist field names, cap the size, and pin `schemaVersion == 1`. A change to the fields or the text format must update the codec, the rules, and `ProgressSyncSchemaVersion` together.

### Payments

- `PaymentClient` (`commonMain/payments`) is the contract. Product id is `polish_1000_full_unlock`, entitlement `full_unlock`.
- Both platform adapters currently return `Unavailable` on purpose, because the store products do not exist yet. Premium must never be granted locally from platform code.

### Audio

- `AppAudioPlayer` loads `files/audio/words/<id>.m4a` from Compose resources and hands the bytes to the `expect class PlatformAudioPlayer` (Android uses `MediaPlayer`). `playExample` is a no-op.

### Platform seams

Each `expect` in `commonMain` needs an `actual` in `androidMain` and `iosMain`. These include `provideAppDispatchers`, `provideAppPersistence`, `providePlatformAudioPlayer`, `providePaymentClient`, `provideProgressSyncDependencies`, `currentEpochMillis`, `currentEpochDay`, `rememberAppVersion`, `currentDeviceLanguageCode`, `supportsProgressRestoreOnReinstall`, `AppForegroundEffect`, and `SystemBackHandler`. Compose resource accessors (`Res.all*Resources`) are also `expect`. The wasmJs target has none of these, which is why it does not compile.
