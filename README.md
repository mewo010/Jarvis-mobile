# Jarvis Mobile

**Jarvis Mobile** (`com.aistudio.jarvismobile.jrv4xk`) is a native Android personal AI assistant built with **Kotlin** and **Jetpack Compose**, designed around a **$0.00 budget** and a **phone-only workflow** (buildable via GitHub Actions and installable directly from GitHub Releases on Android).

---

## Core Design Principles

- **Strictly $0 Free Tier:** Uses only Firebase AI Logic Gemini free-tier models (`gemini-3.8-flash` and `gemini-3.5-flash-lite`), on-device Android speech APIs, local Room SQLite storage, public zero-auth research APIs, and GitHub Actions/Releases. Paid models, paid servers, and paid databases are excluded.
- **No Hardcoded API Keys:** Uses Firebase AI Logic + Firebase App Check instead of embedding API keys in APK source code. Sensitive user prompts are scanned locally before sending.
- **On-Device Ownership:** Conversations, projects, source files, tasks, and memories are stored locally in Room SQLite + DataStore Preferences and can be exported as ZIP archives or JSON workspace backups.
- **Phone-Only CI/CD & Self-Updates:** Every push to `main` builds a debug APK in GitHub Actions, publishes it to GitHub Releases, and lets the installed Android app detect newer builds automatically.

---

## Features

### 1. AI Command & Chat (`Home`)
- **Animated HUD Orb (`JarvisOrb`):** Visualizes real-time state across `IDLE`, `LISTENING`, `THINKING`, `WORKING`, `SPEAKING`, and `ERROR` using microphone RMS levels.
- **Streaming Gemini Chat:** Streams responses in real time with normalized multi-turn conversation history persisted in Room SQLite.
- **Free-Tier Model Support:** Switch between `gemini-3.8-flash` and `gemini-3.5-flash-lite` in **Core → System**.
- **Per-Message Actions:** Read any response aloud with TTS or save key snippets directly into persistent **Memory**.
- **Sensitive Data Guard (`SensitiveDataGuard`):** Automatically scans outgoing prompts for leaked API keys (`AIza...`, `sk-...`), GitHub tokens (`ghp_`, `github_pat_`), private keys, or password assignments, offering one-tap **Redact & Send**, **Send Anyway**, or **Cancel**.
- **Resilient Error Handling:** Displays actionable retry banners for network timeouts, quota limits, and App Check debug token verification.
- **Quick Module Launcher:** Horizontal HUD strip to jump straight to Voice, Developer, Projects, Files, Tasks, Memory, Research, or System.

### 2. True Real-Time Gemini Live Voice (`Voice`)
- **Bidirectional Gemini Live API (`GeminiLiveVoiceClient`):** Persistent WebSocket session via Firebase AI Logic (`GenerativeBackend.googleAI()`) streaming **16 kHz mono PCM** microphone audio in and receiving **24 kHz mono PCM** native generated voice audio out (`gemini-2.5-flash-native-audio-preview-12-2025` default, or `gemini-3.1-flash-live-preview` preview, both **$0 Free Tier**).
- **Real Barge-In Interruption (`LiveAudioEngine` + `EpochPlaybackQueue`):** Server-side voice activity detection (`ActivityHandling.INTERRUPT`) and the manual **Interrupt** button immediately pause and `flush()` `AudioTrack`, advance the playback epoch, purge queued frames so zero stale audio plays, and transition cleanly to your latest request.
- **Hardware Echo Cancellation & AudioFocus:** Captures via `VOICE_COMMUNICATION` with `AcousticEchoCanceler` + `NoiseSuppressor` (when supported by device hardware) and automatically mutes/pauses on audio focus loss or when backgrounded.
- **British-Inspired Assistant Personas:** Defaults to `Charon` (calm, informative male register) with curated selector (`Charon`, `Orus`, `Iapetus`, `Rasalgethi`, `Alnilam`, `Gacrux`, `Kore`, `Puck`), shaped for concise natural spoken English while preserving full user/assistant transcriptions in Room SQLite.
- **Session Controls & Resumption:** Full **Start**, **Mute/Pause Mic**, **Resume Mic**, **Interrupt**, **End Session**, live session duration timer (`MM:SS`), context-window compression, and `SessionResumptionConfig` auto-reconnect support.
- **Voice Workspace Tools (Confirmation-Gated):** Safely query saved Projects, Files, Tasks, Memories, System Status, or Web Research by voice; mutating actions (`create_task`, `save_memory`, `create_project`, `delete_*`) always require explicit on-screen **Approve** confirmation before touching local storage.
- **Standard Voice Fallback Mode:** Automatic/one-tap fallback to Android `SpeechRecognizer` + streaming Gemini Flash + `ReasoningFilter` + `StreamingSentenceSplitter` + sentence-level `TextToSpeech` + keyboard dictation whenever Live API is offline, rate-limited, or disabled.
- **Offline J.A.R.V.I.S. Voice (`PiperTtsEngine` + `PiperVoiceModelManager`):** Optional on-device synthesis from the Piper VITS `jarvis-medium` ONNX voice, downloaded on demand (~63.5 MB, never bundled in the APK) into `filesDir/voices/jarvis/`. ONNX Runtime Android runs inference and the resulting 16-bit mono 22,050 Hz PCM is streamed through `AudioTrack` with immediate `pause()` + `flush()` barge-in. Every speech path (fallback voice mode, Home **Read Aloud**, **Test Voice**) uses it when available and silently falls back to Android `TextToSpeech` while the model is missing or the session fails to load. See [Offline J.A.R.V.I.S. Voice Model](#6-offline-jarvis-voice-model-optional-on-demand-download).
- **Voice Engine Switch on the Voice Screen:** Choose **Gemini Live (Cloud)** for real-time bidirectional audio, or **J.A.R.V.I.S. Voice (Offline Piper)** for fully local, free, offline replies — with the offline chip showing whether the voice model is installed.

### 3. AI Software Developer (`Dev`)
- **Multi-Language Project Generation:** Supports `Python`, `HTML`, `JavaScript`, `TypeScript`, `React`, `CSS`, `Kotlin`, and `Java`.
- **Structured Full-Project Output:** Generates multi-file repositories including summary, architecture plan, dependency list, run instructions, `README.md`, and source files via Gemini structured output.
- **Task-Tracked Pipeline:** Tracks generation steps in the Task Manager with live stage labels and cancel support.
- **Instant Preview & Export:** Jump straight to project files, preview HTML apps inside a sandboxed `WebView`, or export `.zip` archives.

### 4. Projects, Code Editor & Exporter (`Projects`)
- **Project Library & File Explorer:** Browse all AI-generated and custom projects, search across filenames and file contents, create blank projects, or add/delete individual files.
- **On-Device Code Editor:** Inspect and edit code in monospace font, copy file contents, and save changes directly to SQLite.
- **Sandboxed HTML Preview (`HtmlPreviewSanitizer`):** Runs generated web projects safely inside the app.
- **One-Tap ZIP & Backup Export (`ZipExporter`):** Packages any project into a `.zip` file or exports a full workspace backup (`.json`) via Android `FileProvider` share sheet.
- **PWA + Cloudflare Starter Kit:** Built-in generator in **Core → System** that creates a full mobile-deployable Progressive Web App + Cloudflare Pages/Workers starter repo ready to export and push to GitHub.

### 5. Core Hub (`Core`)
- **Tasks (`TASKS`):** Create AI-generated step-by-step action plans from any goal, toggle step completion checklists, cancel running plans, or retry failed ones.
- **Memory (`MEMORY`):** Store persistent facts, coding rules, preferences, or project details locally; toggle individual memories on/off to control what gets injected into Gemini's system context.
- **Web Research (`RESEARCH`):** Queries free, no-key public APIs (**Wikipedia API**, **Hacker News Algolia API**, and **GitHub Search API**), synthesizes a cited Markdown report with Gemini, opens verified source links, and saves full reports (`RESEARCH_REPORT.md`) directly to Projects.
- **System Dashboard (`SYSTEM`):**
  - **App Version & Updates (`AppUpdateChecker` & `ApkPackageInstaller`):** Shows installed version/build number, lets you configure your GitHub `owner/repo` (auto-populated on CI builds), toggle auto-check on launch, validate downloaded APKs (ZIP/manifest structure, `versionCode` check, signing cert match), install via Android `PackageInstaller.Session` with automatic temp APK cleanup, and inspect live **Install Diagnostics**.
  - **Billing Policy & Model Picker:** Enforces $0 free-tier models (`gemini-3.8-flash`, `gemini-3.5-flash-lite`, plus Live audio models).
  - **Firebase & App Check Phone Debug Token Manager:** Shows Firebase init status, displays the device's App Check debug UUID with **Copy Token** and **Firebase Console** deep-link, and lets you paste/apply a custom registered debug token at runtime.
  - **J.A.R.V.I.S. Offline Voice Card:** Shows whether the on-device Piper voice is installed and how much space it uses, exposes the Piper/Android/Auto engine preference, and offers **Download**/**Update Voice Model**, live progress, **Test Voice**, and **Delete Voice** (see [section 6](#6-offline-jarvis-voice-model-optional-on-demand-download)).
  - **Service Health & Storage Telemetry:** Live checks for Gemini/App Check, Gemini Live Native Audio, SpeechRecognizer, TTS, Piper offline voice readiness, Room SQLite, and Research endpoints, plus stored project/file/memory/task/message counts and backup export.

---

## Project Structure

```text
.
├── .github/workflows/
│   └── build-apk.yml                # GitHub Actions CI: tests, debug APK build & GitHub Release upload
├── app/
│   ├── build.gradle.kts             # Android config, dynamic CI versionCode/BuildConfig, dependencies
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml  # Permissions (INTERNET, RECORD_AUDIO, REQUEST_INSTALL_PACKAGES), FileProvider
│       │   ├── res/                 # Adaptive icon, XML FileProvider paths, strings & themes
│       │   └── java/com/example/
│       │       ├── MainActivity.kt                # Edge-to-edge Scaffold, adaptive NavBar/Rail, Lifecycle pause, Update dialog
│       │       ├── ai/
│       │       │   ├── AiRepository.kt            # Gemini streaming chat, project/task/research generation
│       │       │   ├── AppCheckInit.kt            # Safe one-time Firebase + App Check debug/reCAPTCHA setup
│       │       │   ├── GeminiLiveVoiceClient.kt   # Real-time Gemini Live bidirectional audio & VAD interruption client
│       │       │   ├── JarvisModels.kt            # Free Gemini model catalog & OrbState enum
│       │       │   ├── LiveJarvisModels.kt        # Live API models, voice persona catalog, status & UI state
│       │       │   ├── LiveToolsBridge.kt         # Safe Live function calling + user-confirmation mutating tool guard
│       │       │   └── SensitiveDataGuard.kt      # Credential detection & redaction
│       │       ├── data/local/
│       │       │   ├── AppDatabase.kt             # Room database, Entities & DAOs (Projects, Files, Tasks, Memory, Chat)
│       │       │   ├── JarvisRepository.kt        # Unified data access layer
│       │       │   └── SettingsDataStore.kt       # DataStore preferences (models, Live voice, TTS, locale, update repo)
│       │       ├── export/
│       │       │   ├── HtmlPreviewSanitizer.kt    # Sandboxed HTML preview builder
│       │       │   └── ZipExporter.kt             # Project ZIP & workspace JSON backup + PWA starter kit
│       │       ├── research/
│       │       │   └── WebResearchRepository.kt   # Wikipedia, Hacker News & GitHub public search APIs
│       │       ├── ui/
│       │       │   ├── JarvisViewModel.kt         # StateFlows, Live + Fallback voice orchestration, update checker
│       │       │   ├── components/                # GlassHudCard, JarvisOrb, WaveformVisualizer, Dialogs
│       │       │   ├── screens/                   # Home, Voice (Live HUD + Fallback), Developer, Projects, CoreHub
│       │       │   └── theme/                     # Material 3 dark cyan/navy HUD theme & typography
│       │       ├── update/
│       │       │   ├── ApkPackageInstaller.kt     # Android PackageInstaller session + status/error diagnostics
│       │       │   └── AppUpdateChecker.kt        # GitHub Releases API check, APK/cert validation & temp cleanup
│       │       └── voice/
│       │           ├── LiveAudioEngine.kt         # 16kHz AudioRecord + AEC, 24kHz AudioTrack, EpochPlaybackQueue, AudioFocus
│       │           ├── JarvisVoiceManager.kt      # Fallback SpeechRecognizer + multi-utterance TextToSpeech engine, Piper routing
│       │           ├── PiperModelAssets.kt        # HF tree parsing, inference-file filtering, install state & engine fallback policy
│       │           ├── PiperModelConfig.kt        # .onnx.json parser, phoneme-id sequence builder & rule-based G2P (PiperPhonemizer)
│       │           ├── PiperTtsEngine.kt          # ONNX Runtime session + AudioTrack playback of the offline J.A.R.V.I.S. voice
│       │           ├── PiperVoiceModelManager.kt  # On-demand voice download with progress, SHA-256/size checks & atomic rename
│       │           └── VoicePipelineUtils.kt      # ReasoningFilter, StreamingSentenceSplitter, SpeakableTextSanitizer
│       └── test/java/com/example/
│           ├── AppUpdateCheckerTest.kt            # Slug normalization, semver/build comparison & JSON asset tests
│           ├── ExampleRobolectricTest.kt          # Firebase/App Check safe init & configuration error tests
│           ├── ExampleUnitTest.kt                 # Basic JVM unit test
│           ├── GeminiLiveVoiceTest.kt             # Live model policy, PCM RMS, epoch interruption queue, Live tools & prefs
│           ├── PiperVoiceTest.kt                  # Real phoneme-map coverage, G2P/stress, HF asset filtering & fallback tests
│           └── VoicePipelineUtilsTest.kt          # Reasoning filter, sentence splitter & script detection tests
├── build.gradle.kts
├── gradle/libs.versions.toml                      # Version catalog
└── settings.gradle.kts
```

---

## Tech Stack

- **UI:** Jetpack Compose, Material Design 3, Navigation / Adaptive `NavigationBar` + `NavigationRail`, Edge-to-Edge insets
- **AI & Security:** Firebase AI Logic (`firebase-ai`), Firebase App Check (`firebase-appcheck-debug` in debug builds, `firebase-appcheck-playintegrity`/reCAPTCHA support)
- **Persistence:** Room SQLite + KSP, Jetpack DataStore Preferences
- **Networking:** OkHttp, Retrofit, Moshi
- **On-Device Speech:** Android `SpeechRecognizer` + `TextToSpeech`, plus ONNX Runtime Android (`com.microsoft.onnxruntime:onnxruntime-android`) running the optional Piper VITS voice
- **Concurrency:** Kotlin Coroutines & StateFlow (`collectAsStateWithLifecycle`)
- **Permissions:** `INTERNET` (normal), `RECORD_AUDIO` (runtime-requested on microphone use), and `REQUEST_INSTALL_PACKAGES` (allows in-app update APK installation via Android Package Installer & `FileProvider`; no broad storage permissions)

---

## Phone-Only Setup & GitHub Actions Builds

You can build, install, and update Jarvis Mobile entirely from an Android phone using GitHub and Firebase Console:

### 1. Firebase Configuration (`GOOGLE_SERVICES_JSON`)
`app/google-services.json` is listed in `.gitignore` so personal Firebase config stays out of public repositories.
1. Open [Firebase Console](https://console.firebase.google.com/) in Chrome on your phone and create/select a free Spark-plan project with **Firebase AI Logic (Gemini Developer API free tier)** enabled.
2. Register an Android app with package name **`com.aistudio.jarvismobile.jrv4xk`** and download `google-services.json`.
3. In your GitHub repository: **Settings → Secrets and variables → Actions → New repository secret**:
   - Name: `GOOGLE_SERVICES_JSON`
   - Value: paste the contents of `google-services.json` (raw JSON or base64).

### 2. Build & Download APK via GitHub Actions
The workflow at `.github/workflows/build-apk.yml` runs automatically on pushes to `main` or manual `workflow_dispatch`:
- Restores the **pinned** `debug.keystore` from the `DEBUG_KEYSTORE_BASE64` secret (or, as a fallback, a committed `debug.keystore.base64`; **neither exists in this repository**, so you must provide one). The build **fails immediately** if no keystore is available: a freshly generated key can never install over your existing app. See [Signing Keystore & "App not installed"](#5-signing-keystore--app-not-installed).
- Restores `app/google-services.json` from `secrets.GOOGLE_SERVICES_JSON`.
- Sets `versionCode` / `BUILD_NUMBER` from `github.run_number` and embeds `GITHUB_REPO` (`owner/repo`) into `BuildConfig`.
- Runs `:app:testDebugUnitTest` and `:app:assembleDebug`.
- Uploads `jarvis-mobile-debug.apk` as a workflow artifact and publishes a new release tagged `v1.0-build-<run_number>` in the repository **Releases** tab.

### 3. Register Your Phone's App Check Debug Token
When running a sideloaded debug APK on your phone:
1. Open **Jarvis Mobile → Core → System** (or tap **Copy Token** on the App Check error banner) to copy your device's **Debug Token UUID**.
2. Open **Firebase Console → App Check → Apps → `com.aistudio.jarvismobile.jrv4xk` → Manage debug tokens**, paste the UUID, and save.
3. (Optional) Add the same token as a GitHub Actions secret named `APPCHECK_DEBUG_TOKEN` so future CI builds include it automatically.

### 4. In-App Updates & Diagnostics
- Builds produced by `.github/workflows/build-apk.yml` automatically know their `GITHUB_REPO` and `BUILD_NUMBER` (`versionCode`), sign only with the pinned keystore (never silently generating a new key), and verify the APK package ID, `versionCode` and signing SHA-256 against that keystore before publishing.
- On launch (or manually via **Core → System → Check for Updates**), Jarvis checks `https://api.github.com/repos/<owner>/<repo>/releases/latest` (with a fallback to `/releases?per_page=5`) and blocks version downgrades.
- When you tap **Download & Install**, Jarvis streams the APK into `cacheDir/updates/jarvis-update-<tag>.apk.tmp`, verifies complete download byte count, ZIP central directory, `AndroidManifest.xml`, `com.aistudio.jarvismobile.jrv4xk` package ID, `versionCode >= installed`, and **signing certificate match** against the installed app before launching Android's installer.
- Jarvis prompts **Allow from this source** if needed on Android 8+, commits the update through `android.content.pm.PackageInstaller` (`FileProvider` `ACTION_VIEW` fallback supported), surfaces exact OS failure codes/messages (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`, `STATUS_FAILURE_CONFLICT`, etc.) in **Core → System → Install Diagnostics**, and cleans up the temporary APK once installation succeeds or is cancelled.
- If your GitHub repository is private, tap **Open GitHub Releases in Browser** to download while signed in to GitHub in Chrome.

### 5. Signing Keystore & "App not installed"
Android installs an APK over an existing app only when **both are signed by the same key**. Jarvis therefore signs every build with one pinned keystore, and the workflow refuses to build without it:
- **Required key:** a JKS containing the alias `androiddebugkey` with store and key password `android` (matching `signingConfigs.debugConfig` in `app/build.gradle.kts`).
- **How to supply it:** base64-encode the JKS and save it as the repository secret **`DEBUG_KEYSTORE_BASE64`** (**Settings → Secrets and variables → Actions → New repository secret**). Committing it as `debug.keystore.base64` also works, but the secret keeps the key out of public history and is preferred.
- **What the workflow does:** *Restore Pinned Signing Keystore* fails the run with an error if no keystore is found, if the alias/password are wrong, or if the SHA-256 fingerprint cannot be read. *Verify APK Identity & Signing Certificate* fails if the built APK's package ID or `versionCode` is wrong, if it is not v2-signed, or if its certificate differs from the pinned keystore. No release is published on a failed run.
- **Continuity check:** *Check Signing Identity Continuity With Previous Release* downloads the latest earlier release, blocks a non-increasing `versionCode`, and records whether the signing identity is unchanged or changed in the release notes.
- **Important:** if the key that signed the app already on your phone is gone, no new APK can update it in place — including one signed by a newly provided keystore. Builds 9–11 minted a fresh key on every run, so phones running those builds are in exactly this situation.

**When the certificate doesn't match:**
1. In the app, open **Core → System → Install Diagnostics**. It shows the installed app's certificate SHA-256 next to the downloaded APK's. If they differ, re-downloading or retrying will not help — Android will keep returning `INSTALL_FAILED_UPDATE_INCOMPATIBLE` / `STATUS_FAILURE_CONFLICT` ("App not installed").
2. If the mismatch is **CI-side** (the verification step says the APK certificate differs from the pinned keystore), fix the `DEBUG_KEYSTORE_BASE64` secret — do not publish that build.
3. If the mismatch means the **installed app was signed with a different key**, the only fix is a **one-time reinstall**: export a workspace backup first (**Core → System → Export Full Workspace Backup**) so nothing is lost, uninstall the app once, then install the new signed APK. Jarvis never uninstalls the app or clears Room, DataStore, projects, memories or conversations automatically.
4. Once every install comes from the pinned keystore, later builds install in place again and keep all local data.

### 6. Offline J.A.R.V.I.S. Voice Model (Optional, On-Demand Download)

The offline voice is **not bundled in the APK** — the app stays the same size until you ask for it.

- **Where it comes from:** the `jgkawell/jarvis` Piper voice on Hugging Face, `en/en_GB/jarvis/medium/jarvis-medium.onnx` (63,511,038 bytes) plus `jarvis-medium.onnx.json` (~7 KB). Only those two inference files are ever fetched: the ~845 MB / ~1 GB `.ckpt` training checkpoints, audio samples and model cards are filtered out.
- **Where it lives:** `context.filesDir/voices/jarvis/` (private app storage). Each download streams into a `.tmp` file, is checked against the size and SHA-256 reported by the Hugging Face API, then renamed into place atomically. A cancelled/failed download leaves no partial model, and **Delete Voice** removes it so it can be fetched again.
- **How to install:** **Core → System → J.A.R.V.I.S. OFFLINE VOICE** card → **Download** (or **Update Voice Model** to re-download). Live progress and on-disk size are reported there, and **Test Voice** speaks a sample sentence through the new engine.
- **Engine preference:** the same card offers `AUTO` (Piper once the model is installed), `ANDROID_TTS`, and `PIPER_JARVIS_ONNX`. An explicit Piper selection still degrades to Android `TextToSpeech` while the model is absent or the ONNX session fails to load, so the assistant is never silent. The Voice screen's **J.A.R.V.I.S. VOICE** chip shows the same readiness status.
- **What it runs:** [ONNX Runtime Android](https://onnxruntime.ai/) executes the voice's VITS graph with its published signature — `input` `int64 [1, phonemes]`, `input_lengths` `int64 [1]`, `scales` `float32 [3]` (noise/length/noise-`w`) and `output` `float32 [1, time, 1, 1]` — decoded to 16-bit mono PCM at 22,050 Hz and played through `AudioTrack`. The session is created lazily on first use.
- **Pronunciation (known limitation):** text-to-phonemes uses `PiperPhonemizer`, a pure-Kotlin rule table (digraphs, soft `c`/`g`, voiced `th`, silent `e`, primary stress `ˈ`) that emits IPA restricted to the voice's own `phoneme_id_map` (157 symbols, including `ˈ`, `ˌ` and `ː`). It is deliberately **not** eSpeak-NG, so no native phonemizer binary, NDK or extra CI setup is needed and every ABI works — but irregular English words can sound approximate. Switch to `ANDROID_TTS` when naturalness matters more than being fully offline.
- **Networking:** the ~63 MB download is the only network use of this feature, and it is entirely optional; nothing else about the assistant changes.

---

## Building & Testing Locally

> Use `gradle` directly in environments without the Gradle wrapper (`gradlew`).

```bash
# Run all JVM & Robolectric unit tests
gradle :app:testDebugUnitTest

# Build the debug APK (output: app/build/outputs/apk/debug/app-debug.apk)
gradle :app:assembleDebug
```
