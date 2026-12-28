# Mimir AI Control

Multi-AI workspace, built-in fast browser, voice command router, and encrypted SSH / Tailscale Life OS hub for Android, built with Kotlin and Jetpack Compose.

## Features

- **Unified AI Launcher & Ask All**: Quick access to official AI tools (Muse, Gemini, ChatGPT, Claude, Perplexity, Telegram bots, plus a toggleable 10-item catalogue and custom OpenAI-compatible API endpoints) with multi-account isolated WebView profiles, prompt templates, and Ask All batch prompting.
- **Direct Voice Command & Spoken Replies**: Speak or type a command targeting any configured AI (`VoiceCommandRouter`, deterministic prefix matching with zero extra AI rewriting) and hear responses automatically via Android Text-to-Speech with live waveform playback controls.
- **Mimir Task Runner**: Assign a task to any connected AI and capture the returned output cleanly into your task history or voice output.
- **Built-in Fast Browser & Live Video Fetcher**: Hardware-accelerated in-app browser with Google/DuckDuckGo search, popunder ad blocking, download manager with live MB/s speed and progress bar, 4x parallel unencrypted HLS segment downloading, and automatic video + AAC audio MP4 muxing where supported.
- **Life OS Hub & SSH Server Control**: Connect over Tailscale or built-in SSH2 (`jsch` + `bouncycastle` ED25519) with local loopback port forwarding (`127.0.0.1`), host-key pinning / TOFU confirmation, and allow-listed gateway checks (`Memos`, `Vikunja`, `Radicale`, `DeepTutor`, `Dashboard`, `ntfy`, `Gatus`, `Vaultwarden`).
- **Local-First Security**: No analytics, no trackers, and no hardcoded keys, tokens, passwords, or SSH secrets. All user-entered API keys, SSH private keys, optional passphrases, pinned host fingerprints, and App Lock PIN hashes stay encrypted on-device in Android Keystore (`EncryptedSharedPreferences`) alongside `FLAG_SECURE` protection on sensitive screens.

## Screenshots

| Home Dashboard | AI Chat & Ask All | Voice Command | Built-in Browser | Server Control |
|---|---|---|---|---|
| ![Home Dashboard](docs/screenshots/home-placeholder.png) | ![AI Chat](docs/screenshots/ai-chat-placeholder.png) | ![Voice Command](docs/screenshots/voice-placeholder.png) | ![Built-in Browser](docs/screenshots/browser-placeholder.png) | ![Server Control](docs/screenshots/server-placeholder.png) |

> Replace the placeholder paths in `docs/screenshots/` with device captures when publishing releases.

## Tech Stack

- **Language & UI**: Kotlin, Jetpack Compose (Material 3, Alabaster Light / Obsidian Dark / System themes, Android 12+ SplashScreen API)
- **Local Storage**: Room (`MimirDatabase`), DataStore Preferences (`SettingsDataStore`), Android Keystore `EncryptedSharedPreferences` (`SecureVault`)
- **Networking & Browser**: OkHttp 4, WebView / `androidx.webkit` (`ServiceWorkerController`, origin-scoped navigation), Chrome Custom Tabs
- **SSH & Cryptography**: `com.github.mwiede:jsch`, `org.bouncycastle:bcprov-jdk18on` (`ssh-ed25519`), `androidx.biometric`
- **Media**: Android `MediaExtractor` + `MediaMuxer` for client-side MP4 video/audio track muxing, Android `TextToSpeech` + `RecognizerIntent`
- **Testing**: JUnit 4, Robolectric, Kotlinx Coroutines Test

## Dependencies & Licences

| Library | Version | Licence | Scope |
|---|---|---|---|
| Android Gradle Plugin (`com.android.application`) | `9.4.1` | Apache-2.0 | Build plugin |
| Kotlin Compose & Serialization Plugins | `2.2.10` | Apache-2.0 | Build plugin |
| KSP (`com.google.devtools.ksp`) | `2.3.6` | Apache-2.0 | Build plugin |
| `androidx.core:core-ktx` | `1.16.0` | Apache-2.0 | App |
| `androidx.core:core-splashscreen` | `1.2.0` | Apache-2.0 | App |
| `androidx.lifecycle:lifecycle-runtime-ktx` / `runtime-compose` / `viewmodel-compose` | `2.9.0` | Apache-2.0 | App |
| `androidx.activity:activity-compose` | `1.10.1` | Apache-2.0 | App |
| `androidx.compose:compose-bom` (ui, ui-graphics, ui-tooling-preview, material3) | `2026.02.01` | Apache-2.0 | App |
| `androidx.compose.material:material-icons-extended` | `1.7.8` | Apache-2.0 | App |
| `androidx.room:room-runtime`, `room-ktx`, `room-compiler` | `2.8.5` | Apache-2.0 | App |
| `androidx.datastore:datastore-preferences` | `1.3.0` | Apache-2.0 | App |
| `androidx.security:security-crypto` | `1.1.0` | Apache-2.0 | App |
| `androidx.biometric:biometric` | `1.4.0` | Apache-2.0 | App |
| `androidx.browser:browser` | `1.10.0` | Apache-2.0 | App |
| `androidx.webkit:webkit` | `1.13.0` | Apache-2.0 | App |
| `com.squareup.okhttp3:okhttp` | `4.12.0` | Apache-2.0 | App |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | `1.8.1` | Apache-2.0 | App |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | `1.10.2` | Apache-2.0 | App |
| `com.github.mwiede:jsch` | `2.28.10` | Revised BSD / ISC | App |
| `org.bouncycastle:bcprov-jdk18on` | `1.87` | MIT | App |
| `junit:junit` | `4.13.2` | EPL-1.0 | Test |
| `org.robolectric:robolectric` | `4.18.1` | MIT | Test |
| `androidx.test:core-ktx` | `1.6.1` | Apache-2.0 | Test / AndroidTest |
| `org.jetbrains.kotlinx:kotlinx-coroutines-test` | `1.10.2` | Apache-2.0 | Test |
| `androidx.test.ext:junit` | `1.2.1` | Apache-2.0 | AndroidTest |
| `androidx.test:runner` | `1.6.2` | Apache-2.0 | AndroidTest |
| `androidx.test.espresso:espresso-core` | `3.6.1` | Apache-2.0 | AndroidTest |

## Clean-Machine Build Instructions

1. Install **JDK 17+** (or OpenJDK 25; bytecode targets Java 17) and **Android SDK Platform 37** (`compileSdk = 37`, `minSdk = 26`).
2. Set `ANDROID_HOME` or create an untracked `local.properties` file containing `sdk.dir=/path/to/Android/Sdk`.
3. Run unit tests, instrumented test compilation, and Android release lint:
   ```bash
   ./gradlew testDebugUnitTest compileDebugAndroidTestKotlin lintRelease
   ```
4. Build a signed release APK (provide your own keystore outside version control; unsigned release builds abort explicitly):
   ```bash
   ./gradlew assembleRelease \
     -PMIMIR_KEYSTORE_PATH=/path/to/release-keystore.jks \
     -PMIMIR_KEYSTORE_PASS=<store-password> \
     -PMIMIR_KEY_ALIAS=<key-alias> \
     -PMIMIR_KEY_PASS=<key-password>
   ```
   Output APK: `app/build/outputs/apk/release/app-release.apk`.

## Configuration After First Launch

- **Servers & SSH**: Open **Server Control** -> tap **Edit** on a server profile to set your server IP/hostname, SSH username, port, and optional Tailscale hostname, then import your SSH private key in **Server Control** or **Settings**.
- **API Models & Bots**: Add OpenAI-compatible API keys in **Settings -> Manage AIs** or **Add AI**, and set your custom Telegram bot URL (`https://t.me/<your_bot>`) on the **Hermes** entry if desired.

## License

Released under the [MIT License](LICENSE).
