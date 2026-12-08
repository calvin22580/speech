# Build and release

## Before anything else: the content pack

Both apps ship the same content pack, built from the word bank:

```sh
python3 tools/validate_content.py            # development: draft words included and flagged
python3 tools/validate_content.py --release  # release: refuses anything not approved by a speech and language therapist
```

It writes `content/build/content-pack.en-GB.json`, copies it into both apps, and writes a report to `content/build/validation-report.md`. If there are errors it writes nothing and exits with code 1. The apps also check the pack when they start and refuse to run with a broken one (TEC-19). A development pack shows a "draft" note in the grown-ups' area.

## Continuous integration (GitHub Actions)

Every push to `main` or `native-app`, and every pull request, runs the workflows below. A change that only touches documents (`docs/` and Markdown files) skips them.

| Workflow | Jobs | Download |
|---|---|---|
| `Android` | content check, core unit tests, debug APK build, then a smoke test of every screen on two emulators side by side (phone size and tablet size), with an accessibility report | `speech-practice-debug-apk` (the APK), `android-screenshots-phone`, `android-screenshots-tablet` (each with `a11y-report.md`) |
| `iOS` | content check, SpeechCore tests on macOS, simulator build of the app without signing, then a smoke test of every screen on an iPhone and an iPad simulator side by side, and Apple's accessibility audit of every iPhone screen | `SpeechPractice-simulator-app`, `ios-screenshots-iPhone`, `ios-screenshots-iPad`, `ios-accessibility-report` |

The smoke scripts can also be run by hand for one size: `tools/smoke_android.sh app-debug.apk out phone` (or `tablet`) and `tools/smoke_ios.sh SpeechPractice.app out iPhone` (or `iPad`). Without the last argument they run both.

**Accessibility reports.** Each run also lists accessibility problems in its build summary (the run's page on GitHub, below the jobs). On Android the smoke test saves what TalkBack reads on each screen and `tools/a11y_check.py` lists buttons with no name, buttons under 48 x 48 dp, and children's buttons under 64 x 64 dp (UX-02). On iPhone, `tools/a11y_ios.sh` runs Apple's own accessibility audit (contrast, buttons too small to tap, missing names, text cut off) through the UI test in `ios/SpeechPracticeUITests`. Neither report fails the build: some small controls are deliberate.

**Play-throughs.** Besides opening every screen, CI plays every game to the end the way a child would, tapping the word card's button and whatever the game offers, to catch games that never finish and crashes mid-game. On Android, `tools/playthrough_android.py` runs on every pull request. On iPhone, the `iPhone play-through` workflow (`tools/playthrough_ios.sh` with the UI test in `ios/SpeechPracticeUITests/PlaythroughTests.swift`) takes a lot of Mac time, so it runs only on pull requests that change the iPhone games, the shared game logic or the test, or when started by hand. Each lists every game with how many taps it took in the build summary, with a screenshot of where it ended. A game that doesn't reach the reward screen is a warning; only a crash fails the build.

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
