# Architecture

## Why two native apps

The apps are written natively: Swift and SwiftUI for iPhone and iPad, Kotlin and Jetpack Compose for Android. The reasons:

- **Offline and private by construction.** Each app talks only to the device: SQLite for data, the system text-to-speech voice, the system share sheet and printer. Neither app requests network access (the Android manifest has no `INTERNET` permission), so there is no third-party SDK that could send data anywhere.
- **Few dependencies.** The Android app uses only Jetpack libraries. The iOS app uses only Apple frameworks. Nothing to audit or keep patched beyond the platform itself, which matters for an app used by young children and in schools.
- **Platform behaviour for free.** Accessibility (VoiceOver and TalkBack, Dynamic Type, Reduce Motion), printing, PDF generation and backups follow each platform's own rules.

The cost of two codebases is kept down by putting every rule that decides *what happens* into a small, UI-free **core** that exists once per platform, mirrors the other line for line, and is covered by the same tests.

## Layers

```
content/wordbank.csv + config.json
        │  tools/validate_content.py  (checks, then writes the content pack)
        ▼
content-pack.en-GB.json  ──► copied into android/app/src/main/assets and ios/SpeechPractice/Resources
        │
        ▼
core  (android/core in Kotlin, ios/SpeechCore in Swift: no UI, no I/O)
  Models     profiles, targets, sessions, trials, settings, dates (local-day maths without time-zone libraries)
  ContentPack  loading and validating the pack, deriving sound targets from IPA
  Engine     which words a target allows, carrier phrases, the weighted no-repeat item sequencer
  SessionRunner  one game session: steps, repetitions, retries, undo, scoring, the summary
  Rules      adult gate, rewards (stars, stickers, worlds, daily goal), entitlements (free vs full)
  Stats      counts and percentages, filters, chart series, volume, words to watch, "ready for review"
  Exports    CSV files and the HTML report used for PDF and printing
        │
        ▼
app  (android/app, ios/SpeechPractice)
  Data       SQLite schema and migrations (Db), and Repo: every read and write
  Audio      Voice: text-to-speech in en-GB and short sound effects
  App state  navigation stack, adult lock, device settings
  Screens    child area, games, grown-ups' area, progress, exports
```

The two cores have the same types and function names, adjusted only for language conventions (for example `Result` in Kotlin is `TrialResult` in Swift, because Swift already has a `Result` type). Percentages round half up from the shortest decimal form on both platforms, so a report made on an iPad and one made on an Android phone from the same data show the same numbers.

### Data

One SQLite database per device. Tables: `profiles`, `targets`, `custom_items`, `sessions`, `session_players`, `trials`, `reward_state`, `device_settings`, `content_packs`, `entitlements`, and (from schema version 3) `new_words_checks`, `target_history`, `handover_notes` and `saved_sessions`. Schema versions are tracked with `PRAGMA user_version`, and both apps run the same migrations. `tools/check_migrations.py` (run on every push) checks that the two apps' migrations are identical, that upgrading a database full of data keeps every row, and that every column the code writes exists.

- A trial is written the moment it completes (ENG-10), so nothing is lost if the app is closed mid-game.
- Every trial stores the device's time-zone offset at that moment (TEC-15). "Local day" is worked out from that, so travelling or a clock change never moves past practice to another day.
- Changing a target's sound, position or level ends the old target and starts a new one (TGT-12), so progress charts never mix two different targets.
- Own words (`custom_items`) are never exported.
- A trial's `source` says where it came from: `game`, `away_from_screen` (practice logged by an adult) or `new_words_check`. New words check results themselves live only in `new_words_checks` and are never counted in practice accuracy. The check words come from `content/check_words.csv` (the pack's `checkWords`); `NewWordsCheck` in each core picks a target's list and decides when to offer it, and the practice engine leaves every check word out, own words included.
- Grown-up settings for the whole device (reminder time and days, weekly summary day, seasonal decorations, usage sharing, adult language, next-step rule) are keys in `device_settings`, read through `AdultSettings` in the core. A missing key means the default.
- Backups: on by default, using the platform's own backup (iCloud or a computer for iOS, Google backup for Android). An adult can turn this off in Settings, which excludes the database from backups.

### Navigation

Both apps keep an explicit stack of screens (`Screen` in `AppState`) instead of a navigation library. The child area is locked to landscape. The grown-ups' area rotates freely. The grown-ups' area locks again after five minutes without input or when the app goes to the background (ADL-04).

### Games

A game is a screen that receives a **game host** (`GameController` on Android, `GameHost` on iOS). The host owns the session and does the shared work, so a game only has to draw its board and decide when to ask for the next word:

| Host call | What it does |
|---|---|
| `showPrompt(item, label, emoji, onStep)` | Shows the practice card for the next word: picture, optional written word, the model word (in "listen and copy"), repetitions and retries. Calls `onStep` when the step is complete. |
| `drawBoard(n)` | Takes the next `n` items for boards that are dealt up front (Treasure Dig, Pairs). |
| `pause(ms)` | Waits, shortened in calm mode. |
| `effect(.pop)` / `say(text)` | Sound effects and spoken lines. |
| `gameEnded()` | Ends the game and goes to the reward screen. |

The host also provides the scoring bar for scored sessions, the pause menu, "how to play" help, and calm mode.

### Adding a game

1. Pick an id (lower case, no spaces) and add it to `Games.names` in the Kotlin core (`android/core/.../Exports.kt`) and to `Games.ids` and `Games.names` in the Swift core (`ios/SpeechCore/.../Exports.swift`). Run both test suites.
2. Write the game screen in both apps, next to the others: `android/app/.../games/Games.kt` and `ios/SpeechPractice/Games/Games.swift`. Use only the host calls above, call `showPrompt` for every word, and call `gameEnded()` when the board is done or when the host says the steps have run out.
3. Register it: the `games` map in `Games.kt` on Android, and the `switch` in `GamePlayView` (`GameScreen.swift`) on iOS.
4. Add its picture to `gameEmoji` (both `ChildScreens` files) and its one-sentence rules to `S.rules` (both `Strings` files). The rules are read aloud, so keep them short and concrete.
5. Check it in calm mode, with "Show the written word" on, and with Reduce Motion turned on in the device settings.
6. If the free version should include it, add the id to `trialGames` in `Rules` (both cores).

### Accessibility

- Every child-facing control is at least 64 × 64 points, with a picture so no reading is needed (UX-02).
- Instructions are spoken (UX-01). Text contrast is at least 4.5:1, and the main text colour is over 12:1 on the background (UX-20).
- Charts use line style and markers as well as colour.
- Calm mode, and the device's Reduce Motion setting, remove idle animations and shorten pauses (UX-08).

### Exports

The core builds the report as HTML (`ReportHtml.build`) and the CSV text (`Csv`). Each app turns the HTML into an A4 PDF with its own web view, adds the disclaimer and page numbers to every page, and passes the file to the system share sheet or printer. Files are written to a temporary folder that is cleared before each export.
