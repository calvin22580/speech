# Third-party software

Speech Practice deliberately uses as little third-party code as possible (TEC-13). There are no analytics, advertising, crash-reporting or tracking libraries in either app, and neither app uses the network.

## Android app

| Component | Use | Licence |
|---|---|---|
| Kotlin standard library | Language runtime | Apache License 2.0 |
| AndroidX Core KTX | Platform helpers | Apache License 2.0 |
| AndroidX Activity Compose | Hosting the Compose UI | Apache License 2.0 |
| Jetpack Compose UI, Foundation, Material 3 (BOM 2025.09.00) | User interface | Apache License 2.0 |
| Compose UI Tooling (debug builds only) | Layout previews | Apache License 2.0 |
| ZXing core 3.5.4 (`com.google.zxing:core`) | Drawing and reading setup code QR codes, on the device | Apache License 2.0 |
| AndroidX CameraX 1.6.2 (camera-camera2, camera-lifecycle, camera-view) | Camera preview for scanning a setup code | Apache License 2.0 |

Platform features used, not bundled: SQLite (Android framework), TextToSpeech, WebView and the print framework (for PDF and printing), FileProvider sharing.

## iPhone and iPad app

No third-party packages. It uses only Apple frameworks: SwiftUI, UIKit, AVFoundation (speech and sound effects, and the camera for scanning a setup code), Core Image (drawing setup code QR codes), WebKit (rendering reports for PDF and printing), CryptoKit (hashing the optional adult PIN) and the system SQLite library.

## Build and test tools (not shipped in the apps)

| Tool | Licence |
|---|---|
| Gradle and the Android Gradle Plugin | Apache License 2.0 |
| kotlin("test") / JUnit | Apache License 2.0 / Eclipse Public License 1.0 |
| Swift Package Manager and XCTest | Apache License 2.0 (with Runtime Library Exception) |
| Python 3 (content checker, standard library only) | Python Software Foundation License |
| GitHub Actions: actions/checkout, actions/setup-python, actions/setup-java, actions/upload-artifact, gradle/actions | MIT |

## Content

- Pictures are shown with the device's own emoji font (Apple Color Emoji on iOS, Noto Color Emoji on Android); no emoji images are bundled.
- Spoken words use the device's text-to-speech voice (en-GB).
- The word bank, sentences and sound cards were written for this project.

If recorded audio or commissioned artwork is added later, record its source and licence here.

## Fonts, pictures and voice

- **Nunito** and **Andika** fonts, SIL Open Font License 1.1 (`docs/LICENSE-Nunito-OFL.txt`, `docs/LICENSE-Andika-OFL.txt`).
- **Material Icons** (Android only), Apache License 2.0, via `androidx.compose.material:material-icons-extended`.
- **Pictures and recorded voice** were generated for this app with Google Gemini models through the scripts in `tools/`. The API key is read from the `GEMINI_API_KEY` environment variable (or a file named by `GEMINI_API_KEY_FILE`) and must never be committed.
