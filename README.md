# Speech Practice

Short, fun games that help children aged 4–8 practise the speech sounds an adult has chosen, usually following advice from a speech and language therapist. Built natively for iPhone and iPad (Swift and SwiftUI) and for Android (Kotlin and Jetpack Compose). UK English.

**Everything stays on the device.** The apps have no accounts, no adverts, no analytics and no network access. Reports leave the device only when an adult shares or prints them.

The app is a practice tool. It does not assess, diagnose or treat speech difficulties, and it never judges pronunciation automatically: an adult listens and taps Correct, With help or Not yet.

## What's in the app

- **Children's area** (landscape): pick your picture, then choose from six games: Ladder Climb, Balloon Pop, Feed the Monster, Treasure Dig, Rocket Builder and Pairs. Each game shows a picture, plays the word (or lets the child name it), and moves on when the child or adult taps. Stars, stickers, a sticker book, unlockable worlds and a daily rainbow goal. Nothing a child sees says "wrong".
- **Grown-ups' area** (behind a sum question and an optional PIN): child profiles, up to six sounds per child (sound, word position, level from single sound up to sentences, "listen and copy" or "say it yourself"), word previews with hide and restore, own words, practice settings, scored sessions, progress charts, group overview, and PDF, CSV and print exports.
- **Content**: a word bank of UK English words with pictures (emoji for now), checked by a validation tool and shipped as a versioned content pack.

## Repository layout

| Path | What it is |
|---|---|
| `content/` | The word bank (`wordbank.csv`) and app content settings (`config.json`): sounds, carrier phrases, avatars, stickers. |
| `tools/validate_content.py` | Checks the word bank and builds the content pack that both apps ship. |
| `android/core/` | Shared logic in plain Kotlin, with unit tests (no Android dependencies). |
| `android/app/` | The Android app (Jetpack Compose). |
| `ios/SpeechCore/` | The same shared logic in Swift, as a Swift package with tests. |
| `ios/SpeechPractice/` | The iPhone and iPad app (SwiftUI). |
| `ios/SpeechPractice.xcodeproj` | The Xcode project. |
| `docs/` | Architecture, build and release, content guide, third-party list and open decisions. |

## Quick start

```sh
python3 tools/validate_content.py          # check the word bank and rebuild the content pack
```

- **Android**: open `android/` in Android Studio and press Run, or `cd android && ./gradlew :app:assembleDebug`. Unit tests: `./gradlew :core:test`.
- **iPhone and iPad**: open `ios/SpeechPractice.xcodeproj` in Xcode 16 or later on a Mac and press Run. Shared logic tests: `cd ios/SpeechCore && swift test`.

Every push builds both apps on GitHub Actions, runs the tests, and opens every screen on an iPhone and iPad simulator and an Android emulator (phone and tablet sizes) to catch crashes. The Android debug APK, the iOS simulator app and screenshots of every screen are attached to each run as downloads. See [docs/BUILD_AND_RELEASE.md](docs/BUILD_AND_RELEASE.md) for details, including building without your own Mac.

## Documentation

- [Architecture](docs/ARCHITECTURE.md): why native, how the code is organised, how to add a game.
- [Build and release](docs/BUILD_AND_RELEASE.md): building, testing, signing and store release for both platforms.
- [Content guide](docs/CONTENT_GUIDE.md): how to edit the word bank, for non-developers.
- [Tester guide](docs/TESTER_GUIDE.md): what to try and how to report problems in internal testing.
- [Third-party software](docs/THIRD_PARTY.md).
- [Open decisions and placeholders](docs/OPEN_DECISIONS.md): what has to be settled before release.

## Status

Development build. The word bank is a draft that has not yet been checked by a speech and language therapist, pictures are emoji, and spoken words use the device's text-to-speech voice. See [open decisions](docs/OPEN_DECISIONS.md).
