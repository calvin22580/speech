# Build and release

## Before anything else: the content pack

Both apps ship the same content pack, built from the word bank:

```sh
python3 tools/validate_content.py            # development: draft words included and flagged
python3 tools/validate_content.py --release  # release: refuses anything not approved by a speech and language therapist
```

It writes `content/build/content-pack.en-GB.json`, copies it into both apps, and writes a report to `content/build/validation-report.md`. If there are errors it writes nothing and exits with code 1. The apps also check the pack when they start and refuse to run with a broken one (TEC-19). A development pack shows a "draft" note in the grown-ups' area.

## Continuous integration (GitHub Actions)

Every push to `main` or `native-app`, and every pull request, runs:

| Workflow | Jobs | Download |
|---|---|---|
| `Android` | content check, core unit tests, debug APK build | `app-debug` (the APK) |
| `iOS` | content check, SpeechCore tests on macOS, simulator build of the app without signing | `SpeechPractice-simulator-app` |

The repository is public, so these runs are free, including macOS. If the repository is ever made private, macOS minutes are charged at a high rate: change both workflows to `workflow_dispatch` only (run by hand) before doing so.

To get the Android APK: open the repository on GitHub, then **Actions**, the latest green **Android** run, and **Artifacts**. Unzip it, copy `app-debug.apk` to an Android phone, and open it (the phone will ask to allow installing apps from that source).

The iOS simulator app runs only in the iOS Simulator on a Mac. Installing on a real iPhone or iPad needs signing, below.

## Android

**Requirements**: a recent Android Studio (2025 releases or later), or JDK 17 and the Android SDK with platform 36. Android 10 (API 29) or later. Built with AGP 8.13, Kotlin 2.2 and the Compose BOM 2025.09.

```sh
cd android
./gradlew :core:test           # shared logic tests (plain JVM, fast)
./gradlew :app:assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:installDebug    # install on a connected phone or emulator
```

**Without Android Studio**, Docker works on any computer. Use any image that has JDK 17 and Android SDK platform 36, for example one of the community `cirruslabs/android-sdk` images (check the tag includes platform 36). The content pack is already committed, so the build doesn't need Python:

```sh
docker run --rm -v "$PWD":/src -w /src/android ghcr.io/cirruslabs/android-sdk:36 \
  ./gradlew :core:test :app:assembleDebug
```

### Releasing on Google Play

1. The application id is `uk.speechpractice.app` (in `android/app/build.gradle.kts`). It can't change after the first upload.
2. Create an upload key once and keep it safe (`keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000`). Add a `release` signing config that reads the passwords from environment variables or `~/.gradle/gradle.properties`, never from the repository.
3. Set `versionCode` (a whole number that goes up with every upload) and `versionName`.
4. Build the bundle: `./gradlew :app:bundleRelease` gives `app/build/outputs/bundle/release/app-release.aab`.
5. In Play Console: create the app, enrol in Play App Signing, complete the Data safety form (no data collected or shared), the Families policy and target age (the app is for children under 13, so it must meet the Families requirements), content rating, and a privacy policy URL. Upload to internal testing first.

## iPhone and iPad

**Requirements**: a Mac with Xcode 16 or later. iOS and iPadOS 16 or later. The project uses an Xcode 16 synchronised folder, so new files in `ios/SpeechPractice/` are picked up automatically.

```sh
cd ios/SpeechCore && swift test    # shared logic tests
open ios/SpeechPractice.xcodeproj  # then choose a simulator and press Run
```

From the command line:

```sh
xcodebuild -project ios/SpeechPractice.xcodeproj -scheme SpeechPractice \
  -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' CODE_SIGNING_ALLOWED=NO build
```

**Without your own Mac**: the GitHub Actions run above compiles and tests the iOS app on a GitHub-hosted Mac. To put the app on a real device or in the App Store you still need an Apple Developer account and, in practice, access to a Mac (your own, a borrowed one, or a rented cloud Mac) for the first signing setup. After that, uploads can be automated from GitHub Actions with an App Store Connect API key stored as a repository secret.

### Running on your own iPhone or iPad

1. Open the project in Xcode, select the **SpeechPractice** target, then **Signing & Capabilities**.
2. Choose your team (a free Apple ID works for your own devices, with apps that expire after 7 days) and change the bundle identifier to something unique to you.
3. Connect the device, select it, and press Run.

### Releasing on the App Store

1. The bundle identifier is `uk.speechpractice.app`, registered in the Apple Developer account (team THD4LKVAHU) on 30 Nov 2026.
2. Set **Version** (`MARKETING_VERSION`) and **Build** (`CURRENT_PROJECT_VERSION`) in the target's build settings.
3. **Product → Archive**, then **Distribute App → App Store Connect**.
4. In App Store Connect: put the app in the Kids category with the 6–8 or 5-and-under age band, complete App Privacy ("Data not collected"), add a privacy policy URL, screenshots for iPhone and iPad, and submit to TestFlight first. The privacy manifest (`PrivacyInfo.xcprivacy`) already declares no tracking and no data collected, and the app declares that it uses no non-exempt encryption.

## Releasing from GitHub (no Mac or Android Studio needed)

The `Release` workflow builds store-ready apps when you start it by hand: on GitHub open **Actions**, then **Release**, then **Run workflow**. Choose Android, iPhone and iPad, or both, and whether to ship the development word bank (draft words allowed, for testers) or the release one (therapist-approved words only). Nothing runs on a push.

GitHub only lists hand-started workflows that are on the repository's default branch (`main`), so the **Release** button appears once this work has been merged into `main`.

Build numbers go up by themselves: each run uses 100 plus the run number as the Android version code and the iOS build number, so they never clash with builds uploaded by hand. The version name (1.0.0) comes from `versionName` in `android/app/build.gradle.kts` and `MARKETING_VERSION` in the Xcode project; change both together.

A platform whose secrets are missing is skipped with a note, so the workflow is safe to run before everything is set up. Add the secrets under the repository's **Settings, Secrets and variables, Actions**:

| Secret | What it is | How to get it |
|---|---|---|
| `SP_KEYSTORE_BASE64` | The Android upload key file, as text | `base64 -i upload.jks` on a Mac (or `base64 -w0 upload.jks` on Linux), then paste the output |
| `SP_KEYSTORE_PASSWORD`, `SP_KEY_ALIAS`, `SP_KEY_PASSWORD` | The passwords and alias chosen when the upload key was made | From when you ran `keytool` (see "Releasing on Google Play" above) |
| `ASC_KEY_ID`, `ASC_ISSUER_ID` | An App Store Connect API key with the App Manager role | App Store Connect, **Users and Access, Integrations, App Store Connect API**, then generate a key |
| `ASC_KEY_P8_BASE64` | That key's `.p8` file, as text (it can only be downloaded once) | `base64 -i AuthKey_XXXX.p8`, then paste the output |

The Apple team id defaults to `THD4LKVAHU`; set a repository variable `APPLE_TEAM_ID` to use another.

- **Android:** the run produces `speech-practice-release-aab`. Download it and upload it in Play Console under **Testing, Internal testing, Create new release**.
- **iPhone and iPad:** the run signs the app with Apple's cloud-managed certificates (the API key lets Xcode create them) and sends it straight to App Store Connect. It appears in TestFlight once Apple has processed it, usually 10 to 30 minutes. The app record for `uk.speechpractice.app` must already exist in App Store Connect.

## Versioning

Use the same version name on both platforms (for example 1.0.0), and record the content pack version that shipped with it. Each trial in the database stores the app and content versions, so reports can always be traced back.

## Release checklist

- [ ] Word bank reviewed and approved by a speech and language therapist, and `validate_content.py --release` passes.
- [ ] Final app name, application id and bundle identifier.
- [ ] Recorded audio and final artwork in place of text-to-speech and emoji, if those are part of the release (see [open decisions](OPEN_DECISIONS.md)).
- [ ] Support contact and privacy policy URL filled in (About screen and store listings).
- [ ] In-app purchase decided, and `enforceTrial` switched on if the free/full split should apply.
- [ ] Both CI workflows green on the release commit.
- [ ] Tested on a small phone, a large phone and a tablet on each platform, with VoiceOver or TalkBack, larger text, and Reduce Motion.
