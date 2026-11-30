# Open decisions and placeholders

What still has to be decided or supplied before the apps can go to the stores. Each item says where the placeholder lives, so it is easy to replace.

## Must be settled before release

| # | Decision or item | Current placeholder | Where |
|---|---|---|---|
| 1 | **Speech and language therapist review of the word bank.** Every row is still `draft`. A release pack refuses draft rows. | 846 draft rows (423 words, 423 sentences) | `content/wordbank.csv`, see [content guide](CONTENT_GUIDE.md) |
| 2 | **Check the added words.** Every sound and position now has at least 15 words. 128 of them (item ids W0296 to W0423) were added to fill short lists and include harder or less common words, especially for "th", "ch" and "j". The therapist may want to replace some. | Draft rows W0296–W0423 | `content/wordbank.csv` |
| 3 | **App name** for the stores and home screen. | "Speech Practice" | Android `res/values/strings.xml`; iOS `INFOPLIST_KEY_CFBundleDisplayName` in the Xcode project |
| 4 | **Application id and bundle identifier.** These can't change after the first store upload. | Decided: `uk.speechpractice.app` (both). The Android Kotlin namespace stays `com.example.speechpractice`; it is not visible in the stores | `android/app/build.gradle.kts`; Xcode target build settings |
| 5 | **Developer accounts** (Apple Developer Program, Google Play Console) and who owns them. | None | — |
| 6 | **Support contact and privacy policy URL**, needed by both stores and shown on the About screen. | "Support contact: to be added before release." | About screen in both apps |
| 7 | **Purchases.** The free/full split is built (free: one child, Ladder Climb and Balloon Pop, sounds k and s) but switched off, and there is no store purchase or restore yet. Decide the price model, then add StoreKit and Google Play Billing and switch on `enforceTrial`. | Everything unlocked | `FeatureFlags.enforceTrial`, `Entitlements` in both cores; Settings → Purchases |

## Should be decided before release

| # | Decision or item | Current placeholder | Where |
|---|---|---|---|
| 8 | **Recorded voice.** The spec calls for a voice actor. The apps currently use the device's en-GB text-to-speech for words and instructions. Lines meant for recording are grouped at the top of the strings file. | Text-to-speech | `S` in `Strings.kt` and `Strings.swift`; `audio_file` column in the word bank |
| 9 | **Artwork.** Word pictures, avatars, stickers and the game boards use emoji and simple drawn shapes. Commissioned artwork would replace the `image_file` column values and the game drawings. | Emoji | `content/wordbank.csv`, `content/config.json`, `Games.kt`, `Games.swift` |
| 10 | **App icon.** A simple speech-bubble icon made for development. | Placeholder icon | `android/app/src/main/res/mipmap-anydpi-v26`, `ios/SpeechPractice/Assets.xcassets/AppIcon.appiconset` |
| 11 | **Background music.** There is a Music volume setting, but no music is included. Either add music or remove the setting. | Setting only | Practice settings in both apps |
| 12 | **Accent.** Transcriptions follow southern standard British English, with accent flags on words that commonly differ (for example glottal stops for "t"). Confirm this is right for the intended users. | Southern standard British | `content/wordbank.csv` |

## Later (built as switches, off for now)

- **Two players on one device** (`FeatureFlags.multiplayer`). The data model already records seats per session.
- **Voice trigger** (`FeatureFlags.voiceTrigger`): moving on when the child speaks, without judging the speech.
- **School edition** (`FeatureFlags.edition`): group features are already available in the grown-ups' area.
- **Further sounds** (p, b, m, n, ng, h, w, y, v, z, voiced th) are defined in `content/config.json` as phase 2 and hidden from target selection.
- **More languages and accents**: interface strings are kept in one file per app for translation, and content packs carry a locale.

## Not yet done

- The iOS app has been compiled and its shared logic tested on GitHub's Macs, but it has not yet been run on a real iPhone or iPad. The Android app has been built but not yet tested across a range of devices. Both need hands-on testing (see the release checklist in [build and release](BUILD_AND_RELEASE.md)).
