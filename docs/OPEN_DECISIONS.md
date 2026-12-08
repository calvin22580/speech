# Open decisions and placeholders

What still has to be decided or supplied before the apps can go to the stores. Each item says where the placeholder lives, so it is easy to replace.

## Must be settled before release

| # | Decision or item | Current placeholder | Where |
|---|---|---|---|
| 1 | **Speech and language therapist review of the word bank.** Every row is still `draft`. A release pack refuses draft rows. | 846 draft rows (423 words, 423 sentences) | `content/wordbank.csv`, see [content guide](CONTENT_GUIDE.md) |
| 2 | **Check the added words.** Every sound and position now has at least 15 words. 128 of them (item ids W0296 to W0423) were added to fill short lists and include harder or less common words, especially for "th", "ch" and "j". The therapist may want to replace some. | Draft rows W0296–W0423 | `content/wordbank.csv` |
| 3 | **App name** for the stores and home screen. | "Speech Practice" | Android `res/values/strings.xml`; iOS `INFOPLIST_KEY_CFBundleDisplayName` in the Xcode project |
| 4 | **Application id and bundle identifier.** These can't change after the first store upload. | Decided: `uk.speechpractice.app` on iPhone and iPad, `com.speechpractice.myapp` on Android (the package name the Play app was created with). The Android Kotlin namespace stays `com.example.speechpractice`; it is not visible in the stores | `android/app/build.gradle.kts`; Xcode target build settings |
| 5 | **Developer accounts** (Apple Developer Program, Google Play Console) and who owns them. | None | — |
| 6 | **Support contact and privacy policy URL**, needed by both stores and shown on the About screen. | "Support contact: to be added before release." | About screen in both apps |
| 7 | **Purchases.** The free/full split is built (free: one child, Ladder Climb and Balloon Pop, sounds k and s) but switched off, and there is no store purchase or restore yet. Decide the price model, then add StoreKit and Google Play Billing and switch on `enforceTrial`. | Everything unlocked | `FeatureFlags.enforceTrial`, `Entitlements` in both cores; Settings → Purchases |

## Should be decided before release

| # | Decision or item | Current placeholder | Where |
|---|---|---|---|
| 8 | **Recorded voice.** Words, sentences and instructions are recorded with one British voice (Gemini speech, voice `en-gb-tutor-13`). Anything without a recording falls back to the device voice. Still to do: finish the recording run, and record the isolated speech sounds ("sss", "k, k, k") with a therapist, because a synthetic voice cannot be trusted for single sounds. | Recorded clips plus device-voice fallback | `content/assets/audio`, `content/voice_lines.json`, `tools/gen_audio.py` |
| 9 | **Artwork.** Every word, avatar, sticker, game and background has an illustration in one picture-book style, generated for this app. A therapist and a parent should look through them for anything confusing; single pictures can be redrawn with `tools/gen_images.py --ids`. | Generated illustrations | `content/assets/images`, `content/image_prompts.json`, `content/extra_images.json` |
| 10 | **App icon.** Pip the parrot on yellow. | Chosen for now | `android/app/src/main/res/mipmap-*`, `ios/SpeechPractice/Assets.xcassets/AppIcon.appiconset` |
| 11 | **Background music.** There is a Music volume setting, but no music is included. Either add music or remove the setting. | Setting only | Practice settings in both apps |
| 12 | **Accent.** Transcriptions follow southern standard British English, with accent flags on words that commonly differ (for example glottal stops for "t"). Confirm this is right for the intended users. | Southern standard British | `content/wordbank.csv` |
| 13 | **New words check lists.** 172 placeholder words in 36 lists, chosen to be easy to picture and never used in practice. 23 lists have at least 5 words; "sh", "ch", "th", "j" in the middle and at the end, "g" and "f" at the end have too few, so the check is not offered for them yet. Pictures are emoji until the image slots `C0001.webp` to `C0172.webp` are filled. | Placeholder lists | `content/check_words.csv`, see [content guide](CONTENT_GUIDE.md) |

## Choices made during the premium redesign (easy to revisit)

- **Mascot:** Pip, a green parrot who listens and copies.
- **Voice:** `en-gb-tutor-13`, a warm, clear southern British voice. Sentences such as "I can see a cat" are joined from a recorded opener and the recorded word.
- **Picture style:** soft gouache and cut-paper on white.
- **Fonts:** Nunito for the interface, Andika for words a child reads (both SIL Open Font License).
- **Sound effects:** made for the app with `tools/gen_sfx.py`. No background music yet.
- **Where pictures and recordings live:** in this repository under `content/assets`. The repository is public, so move them to private storage before launch if they should not be freely copied.
- **Plans and prices:** not built yet. Suggested: Free, Family about £39.99 a year, Therapist about £79.99 a year.

## Tester feedback, round one (30 November 2026)

The person the app is for tried the first build and sent a list of changes. What was done with each:

**Built in this round**

- **Word length:** each sound has tick boxes for 1, 2, 3 and 4+ syllables. The child's age sets the starting ticks (ages 4 to 5 start with one and two syllables). A live "14 words match" count sits underneath, and lengths with no words are greyed out.
- **Pictures that did not match:** the "t" sound card showed a tooth for "toes" because the example word had no picture of its own. Example words now get their own picture. 19 word pictures were redrawn after an automatic check. Still worth a second look by eye: seed, beach, thigh.
- **Grown-ups' gate:** once a PIN is set, the PIN pad is shown straight away. The sum stays for first use and for "Forgot PIN". Three wrong tries then a wait, shared across both. The app says "Ask a grown-up to help" when a child taps the Adults button.
- **Carrier phrases:** ten phrases now, including "This is my", "There's a" and "I have a". "Mixed" rotates them and never uses one twice in a row; one fixed phrase can still be chosen. Phrases containing the target sound, its partner sound (k/g, t/d, s/z, f/v, the two "th" sounds, p/b, ch/j, sh/zh) or a left-out sound are skipped. Phrases carry a small symbol and a category so "I'm holding a" is not used with things you cannot hold. Plural words are left out at phrase levels.
- **Two-word phrases:** a describing word before (15 of them, no numbers) or an action word after (10 "-ing" words). The picture acts the phrase out: it is recoloured, resized or animated. The same sound filter applies.
- **Voice:** already a female British voice (`en-gb-tutor-13`).
- **More for the child to do:** Ladder Climb: tap the dice to roll, tap to hop square by square, ladders and slides now visibly join two squares, surprise squares sparkle. Rocket: two big choices for each part, picked for the child after 5 seconds. Monster: two or three cards on the table (by age), the child chooses, the rest stay, and a card passed over twice comes next. If nobody taps for a few seconds the game moves on by itself.
- **Say each word:** once, 3 times or 5 times.
- **Practised words:** the strip of small pictures during play is gone (stars only). The end screen shows the words as large pictures with "Look at all the words you said!".
- **Word card:** a new word zooms in, then docks in a side panel so the game stays visible. Tap the docked card to make it big again.
- **Pause and Home:** pause sits above everything, including the word card. Home is in the pause menu inside games and in the same corner elsewhere. "Change player" stays a separate button on the hub.
- **Hide a word:** a small button on the word card, behind the grown-ups' gate.
- **Stickers:** tap a placed sticker to pick it up again; Undo steps back. Each sticker can be stuck once. Ten stickers fill a page; a full page comes alive and opens the next (four pages). At most three game stickers a day, plus one for reaching the daily goal.

**Decisions made on Calvin's behalf (easy to change)**

- The partner-sound filter is always on rather than a setting.
- Sticker limits: 3 a day, 10 a page, 4 pages.
- Monster hand: 2 cards for ages 4 to 5, 3 for ages 6 to 8.
- The describing and action words, their picture effects and the phrase categories are in `content/config.json`.

**Left for a later round**

- Interactive map with a walking character, and finished rockets parked on it.
- Adults joining in and group play (turns, "whose turn" banner, team mode).
- Portrait layout with an orientation lock. The child area is landscape only for now.
- Voice trigger (moving on when the child speaks).
- Therapist caseload and home programmes.
- Recording the child and playing it back on the device.
- The suggestions about Flutter and a hired illustrator were noted as ideas only.

## Round two, build 4: playing together and voice

- **Playing together:** the game setup has a "Who's playing?" row. Tap in up to three more players: other children, or a grown-up. Players take turns and a banner in the word panel shows whose turn it is. Each child gets words from their own sounds, and their own stars, stickers and progress.
- **Everyone works on one shared goal** (one ladder, one rocket, one monster), so nobody loses. There is no competitive mode.
- **A grown-up joining in** takes a turn like anyone else and says the word as a model. Their turns are not logged. (The plan offered a choice of "turn without a word"; that was dropped because two of the games are about choosing a word card.)
- **Shared boards (Pairs):** the cards are shared out between the children's word lists. A child who turns over another child's card still says it, but it is not counted as their practice.
- **Voice trigger** ("Move on when the child speaks"): a setting for each child, off to start with. It listens for loudness only, waits for the child to speak and then pause, and counts that as pressing the button. It is not used when grown-up scoring is on. The microphone is closed while the app is talking.
- **Record and listen back:** a setting for each child, off to start with. A microphone button records one go, plays it back, then plays the model again. The sound is dropped straight after.
- **Microphone permission** is asked for only when a grown-up switches one of those settings on. The store listings and privacy wording need a line about it.

## Later (built as switches, off for now)

- **School edition** (`FeatureFlags.edition`): group features are already available in the grown-ups' area.
- **Further sounds** (p, b, m, n, ng, h, w, y, v, z, voiced th) are defined in `content/config.json` as phase 2 and hidden from target selection.
- **More languages and accents**: interface strings are kept in one file per app for translation, and content packs carry a locale.

## Not yet done

- The iOS app has been compiled and its shared logic tested on GitHub's Macs, but it has not yet been run on a real iPhone or iPad. The Android app has been built but not yet tested across a range of devices. Both need hands-on testing (see the release checklist in [build and release](BUILD_AND_RELEASE.md)).

## Purchases (decided on Calvin's behalf, 30 November 2026)

- **Plans:** Free (one child, Ladder Climb and Balloon Pop, sounds k and s), Family at about £39.99 a year (everything, up to four children), Therapist at about £79.99 a year (no limit on children, add several at once). Each paid plan starts with a 7 day free trial. Prices shown in the app come from the store.
- **Product ids (same on both stores):** `uk.speechpractice.app.family.yearly` and `uk.speechpractice.app.therapist.yearly`, both yearly auto-renewing subscriptions in one subscription group, Therapist ranked above Family, each with a one week free introductory offer.
- **Still switched off:** `FeatureFlags.enforceTrial` stays false until the two products exist in App Store Connect and Play Console, so testers keep everything unlocked. Settings, Purchases shows the plans page either way.
- **Where buying lives:** only in the grown-ups' area (Settings, Purchases), never in the children's games. Restore purchases and a link to manage or cancel are on the same page.
- **Not done yet:** privacy policy and terms pages at the addresses in `Strings` (store readiness step), and the products themselves in the two stores.

## Guided first session and home practice (decided on Calvin's behalf, 30 November 2026)

- **Guided first session:** setup now ends with four short tips for the grown-up and a "Start the first game" button that goes straight into Ladder Climb with the new child. "Not now" goes to the usual first screen.
- **Daily reminder:** off by default. A grown-up can choose morning, after school or evening in Settings. It is a local notification, never names a child, and on Android is skipped on days when someone has already practised (iOS cannot check at that moment, so it always shows). (Changed in Update Brief 4, step 11: any time and days, with the child's first name, skipped on both platforms once practice is done.)
- **Practice days:** each child's page in the grown-ups' area shows "Practised on N of the last 7 days" and the run of days in a row. This is deliberately not shown to the child: streaks that a child can "lose" are the kind of nudge the UK children's code advises against, and the child already has the daily rainbow and stickers.
- **Weekly targets set by the therapist** arrive with the therapist package (build 6), where a home programme can be sent to the parent's device.

## Map and home programme (decided on Calvin's behalf, 1 December 2026)

- **Map:** the child's home screen is now a map. Each game is a place along a dotted path, the child's friend stands at the last place chosen and walks to the next one tapped, and the last three rockets the child finished in Rocket Builder are parked beside the rocket place. It uses the existing pictures, so no new artwork was bought. The same layout stacks into two columns when the screen is tall, ready for portrait.
- **Home programme:** a therapist can send a child's active sounds, words per game, repetitions, a weekly aim (3 to 7 days) and a short note to a family as a code that starts with `SP1-`. The family pastes it under the child's page, Home programme, Add a code. The code holds no name and no history. Applying it switches off sounds that are not in the programme (never deletes them). No accounts and no server are involved.
- **Not built yet from the therapist package:** sending progress back as a file that the therapist's app can read in (families can already share the PDF or spreadsheet report), and keeping recordings of a child's speech. Keeping recordings would change the privacy promise ("never saved"), so it needs Calvin's decision before any work.
- **Portrait:** still to do. Each game needs its own tall layout, checked on a real simulator.

## Upright (portrait) play

Testers asked to play with the device held upright. Decisions made on Calvin's behalf:

- Every screen now turns with the device, on phones and tablets. The earlier rule (child area sideways only) is dropped.
- Upright, the word card sits in a strip under the game instead of at the side, and the grown-up's scoring buttons run along the bottom.
- The home screen, sticker book, end screen and game set-up stack their panels when upright. The map runs down the screen in two columns.
- The sticker book keeps sticker positions as a share of the page, so a page looks slightly different upright and sideways.
- A family that wants one orientation can use the device's own rotation lock. There is no separate setting in the app.

## Round three tester feedback (December 2026)

Decisions made on Calvin's behalf while working through the sixteen points. Each can be changed.

- **Grown-up buttons when playing together.** The score buttons now work on every turn. On a turn that is nobody's practice (a grown-up joining in, or a card from another child's sounds) any button simply moves the game on and nothing is recorded.
- **Names under the pictures** on the "who is playing" row, in small letters. "A grown-up" is shortened to "Grown-up" so it fits.
- **Ladder.** Every player, the grown-up included, has their own counter on the same board. One player, picked at random each game, is quietly steered to the star; the others finish below it. The game still ends after the usual number of words, so everyone gets their turns. An arrow points at the dice when it is time to roll. The next square lights up and that square is tapped to hop (if nobody taps for nine seconds the game hops for them, so it cannot get stuck). Presents move the counter on two or three squares, or now and then back one or two. An extra roll was not used, because it would change how many words are practised.
- **Bigger ladder with adult scoring on.** On phones the scoring bar is slimmer (118 points instead of 150), the word panel is a little narrower and the dice strip shrinks, which makes each square about a third bigger.
- **Pairs.** Each player turns two cards, then the turn passes, match or not. The board has half as many pairs as the practice amount (ten pairs, twenty cards, at the default of twenty words; never more than ten pairs) and the game runs until every pair is found, however many words that takes. The row of stars counts pairs found. On small screens the star pile at the side makes way so the cards stay big enough to tap.
- **Results at the end.** Treasure dig shows the diamonds each player found; the ladder says who reached the star first; pairs shows who found the most. Treasure dig: about four in ten finds are diamonds, and three diamonds in a line (across, down or slanting) earn three bonus points.
- **Balloon pop.** Balloons now float up and sway, so they have to be caught. Every pop drops a prize into a tray, and every fifth balloon is golden and sets off a shower of stars.
- **Rocket.** The sky shows where the rocket is going. After blast-off the rocket lands on that planet and the game says so, then explains that a new rocket is built there to fly on to the next one. Each new rocket has a different shape (classic, slim, chunky) and the ground changes to the planet it stands on. Planets in order: the Moon, the red planet, the ringed planet, the ice planet, the green planet.
- **Lowering the keyboard.** A "Done" button sits just above the keyboard everywhere in the app; on iPhone a tap outside a text box lowers it too.
- **Hide and Seek (new game).** Each player's animal friend hides behind one of the picture cards. Tap a card, say the word, and the card lifts to show who, if anyone, is there. Playing together, finding someone else's friend earns a point. When everyone has been found the friends hide again behind new pictures, and the last word of a game always finds someone so it ends on a happy note.
- **Caterpillar (new game).** One new part for every word, and the child picks each part from two choices (if they wait, one is picked). Tester notes spoke of "legs": one part counts as one leg. The caterpillar is saved for each child and carries on growing in the next game. At 50, 70 and 100 parts a pop-up shows the number and asks whether to add the tail or keep going; at 150 the tail goes on by itself. A finished caterpillar can be saved to the device's photos, and the next game starts a new one.
- **Silly Sentences (new game).** Four boxes: who, doing, what and where. The child's own practice words are shared across the boxes and topped up with ready-made filler words. Each practice word is said as it goes in. The finished sentence is shown big with its pictures, the child is asked to say it, and a button saves it to photos. The app does not read the sentence aloud, because it would need the computer voice.
- **Saving pictures.** The first save asks the device's permission to add to photos. Nothing is uploaded.
- **Map.** The map is now a land bigger than the screen that can be dragged in any direction, with a road joining the nine games, trees and ponds. Tapping a game makes the child's character travel along the road to it, with the view following, and then the game opens.
- **Vehicles.** A new vehicle for every 200 words the child has ever said in the app: roller skates, skateboard, scooter, bicycle, little car, big car, jeep, racing car, helicopter, plane, rocket. A "new vehicle" card appears on the map and the child is put on it. The round button beside the worlds opens "My garage", which shows every vehicle (locked ones show the words needed), how many words until the next, and lets the child switch, or walk. Words already said before this update count.
- **After the last vehicle (2,200 words).** Every further 200 words unlocks, in turn, a new paint colour for the vehicles (six in all) and a new look for the map (Beach, Snow, Sunset, Night), chosen in the garage.
- **The "robotic" voice.** There is only one recorded voice (a woman's). The robotic one was the device's own computer voice, used for any line without a recording. Every line the app speaks is now on the recording list, and where the computer voice is still needed it now picks a woman's British voice at the best quality the device has.

## Round four tester feedback (December 2026)

Decisions made on Calvin's behalf while working through the round four list. Each can be changed.

- **Scoring.** The grown-up's score buttons only appear on the child's own go. A game started with scoring on now opens straight into scoring instead of needing a second tap.
- **Bars, stars and pairs.** The top and bottom bars are slimmer. One star is given for each word, whatever the game. Pairs has easy, medium and hard boards (a recorded line asks "How many cards?").
- **Caterpillar.** Each game starts a fresh caterpillar, which now winds across the screen in rows. It asks about the tail at the usual number of words for the game, and again at 50, 70 and 100.
- **Rocket and map.** The rocket circles the planet before landing. Travel on the map is slower so it can be watched. "The lines by the rocket" was read as the old road and the tiny parked rockets: the road is gone and parked rockets are bigger.
- **Fifty words.** After every fifty words the app says "You have practised fifty words today!" (and so on up to five hundred). The child's name is shown on screen but not spoken, because a name cannot be recorded in advance. This replaces the old "time for a break" line.
- **Treasure dig.** How rich each dig is now varies at random from game to game.
- **Silly Sentences.** Only words that make sense go in each box: people and animals in "who", things in "what", places in "where". Ready-made words have their own pictures. A fifth "What kind?" box can be added with "Add a describing word" and moved with arrows to sit before the who, the what or the where; it asks for the device to be turned sideways if there is no room. A pencil on each box lets a grown-up type their own word; the last six typed words for each box are kept and offered again (there is no way to delete one yet). Playing together, each player builds a whole sentence and then passes on with "Next player". "All variations of multiplayer" was read as grown-up and sibling play in this game.
- **Recording.** When recording is switched on, a big button under "Say it!" starts the recording and the same button stops it (half a minute at most). "Listen back" plays it as often as wanted. The recording is deleted as soon as the word is finished and is never kept or sent anywhere.
- **Who is talking.** While the app is listening or recording, a small picture of the child (or Pip) with a moving speech bubble sits at the corner of the word picture.
- **Maps.** Each world has its own map with no board behind it: hills and a winding path in the garden, islands and plank bridges on the water, planets and a dotted flight path in space. The map looks earned in the garage recolour the land of whichever world is showing.
- **Accessories and vehicles.** Glasses sit on the eyes, hats on the head and bows by the ear, with a position set for each character. The character sits in the seat of each vehicle rather than floating above it.
- **Monster.** The monster leans towards the chosen card, the food shrinks and spins into its mouth, it chews three times with crumbs, and it giggles when tapped.
- **Pure sounds.** A sound card is said once ("s", not "s, s, s") and uses a recorded clip of the sound alone. Until a clip has been recorded and checked the device's own voice says it. Each clip is checked by a listening tool and any it is unsure of are listed for a person to check by ear.
- **Listening games (new).** In a child's settings, next to the talking sounds, a grown-up picks two to five sounds to listen for, where in the word they come (alone, start, middle, end), how many choices to show (two to five) and whether to save results. Each game's set-up then offers Talking or Listening. In a listening game the app says a word and the child taps the sound they heard.
  - The choices always appear in the same order, so the child learns where each sound sits.
  - A word is never used if it contains one of the other chosen sounds, so there is only one right answer.
  - There is one go per word. Right first time counts as correct; otherwise it counts as "not yet", the app says "Let's have another listen" and plays the word again until the right sound is tapped.
  - Saved results are kept under separate listening targets, marked as listening, so they never mix with talking scores. A grown-up's turn is never saved.
  - Progress has its own "Listening games" section, one card for each sound and place, showing how many were heard and the share right first time. The printed report has the same table. Listening answers are left out of "Words to watch".
  - A scored session is always a talking session. Hide and Seek and Silly Sentences are talking only. Pairs in listening mode matches two pictures that share a sound. The caterpillar works like the other games.

## Update Brief 4 (December 2026)

Built one step at a time in the order the brief gives. Decisions made on Calvin's behalf at each step are listed here. Each can be changed.

### Step 1: data model and upgrade

- **Nothing visible changes.** The database moves to version 3 by adding columns and tables only. Every existing child, trial, target, reward, note and setting is kept, and the new columns start at "as before" values (game trial, no self-check, active target, listen first off, no theme, garden at the start).
- **Calm mode** already existed for each child, so it was kept where it was rather than stored twice.
- **"Child checks their own word"** is stored with the child's other switches (record and listen back, move on when the child speaks).
- **Last active date** is kept as the child's last practice day. On upgrade it is worked out from the trials already on the device, and it is updated whenever a word is practised.
- **Achieved date** is stored as the moment the adult marks a sound as achieved, and shown as a date.
- **Grown-up settings** (reminder time and days, weekly summary day, seasonal decorations, usage sharing, adult language, next-step rule) are stored as device settings with defaults: reminders off, summary on Sunday, decorations on, usage sharing off, English, 80% / 3 sessions / 20 trials. The existing "after school" style reminder keeps working unchanged until the reminders step; its hour is read as the new reminder time.
- **New words check results** go only in their own table. Trials also have a `new_words_check` source for completeness, and practice figures will always leave that source out.
- **Setup code** has a version number (`v`). Version 1 is the existing home programme code (`SP1-`), which the app will keep reading; version 2 is the new therapist setup code.
- **Deleting a child** (an adult action that already existed) also removes that child's new words checks, target history and handover notes, and takes the child out of any saved session.
- **Upgrade check:** `tools/check_migrations.py` builds databases the way the older app versions did, fills them with sample data, upgrades them and confirms nothing was lost. It runs on every push. A real phone with existing data is the final proof: the testers' devices (Josh's iPhone and Amy's Android phone) already have data and will upgrade on the next build.

### Step 2: new words check

- **Word lists** are a separate file (`content/check_words.csv`) with 172 placeholder words in 36 lists, picked by hand to be easy to picture. None comes from the practice word bank, and the content check refuses any word that also appears in practice words, sentences, phrases, sound cards or Silly Sentences cards. Lists with fewer than 5 words are not offered until the SLT lead fills them.
- **Own words** an adult has added that match a check word are left out of practice too, so the check stays a fair test.
- **When it is offered:** a card on the grown-ups' home screen ("Suggestions") once a target has had 5 practice sessions since its last check, or since the adult last tapped "Skip for now". Skipping starts the count again. Only active targets are offered, never listening targets or achieved ones.
- **Anytime:** each sound on the Progress page has a "New words check" part with the latest results, one per line, and a "Start a new words check" button.
- **The check screen** shows one picture at a time with no game and no timer. Pip asks "What's this?" (and again when the bubble is tapped) and never says the word. The adult scores with the same buttons as in games: three, or two when the child is set to two buttons. Up to 10 words, in a random order each time. Stopping part way keeps the words already scored.
- **Rewards:** one star per word whatever the answer. Nothing else: the words don't count towards the daily goal, vehicles, stickers or the caterpillar.
- **One check** means every word scored for that sound on one day. Two checks on the same day are shown as one.
- **Charts:** the check is a separate purple dotted line with triangles, placed between the practice sessions either side of it, and the legend says "New words check". Charts without checks look exactly as before.
- **Reports:** the PDF gets a separate "New words check" table and the dotted line on each chart, with a note that these results are kept separate from practice accuracy. Spreadsheets get a third file, `...-new-words-check.csv`, one row per word. The existing two files and every practice figure are unchanged, and a report with no checks is identical to before.
- **"What's this?"** has been added to the voice lines but not recorded yet; until it is, the device voice says it.
- **Demo child** (testing only) now includes two example checks so testers can see the line and the report table.

### Step 3: therapist setup code

- **Where it lives:** Settings has a "For therapists and teachers" part with "Make a setup code". Each child's settings have "Scan or type a setup code" and "Make a code from these sounds". Adding a child has a "Then scan or type a setup code" switch. All of it is behind the grown-ups' gate.
- **Making a code** reuses the existing sound and listening editors on a hidden practice child that never appears in the children list, so the screens look the same as setting up a real child. "Clear and start again" empties it; no real child is touched.
- **What travels in a code:** the active sounds with every choice made in the sound editor, the listening game (if set), words per game, say each word, daily goal, scoring buttons, a note (up to 300 characters), the therapist's first name and a review date. Never the child's name. Hidden words do not travel: they are specific to a child's device.
- **The code itself** is a QR code plus the same thing as letters and numbers in groups of four, starting `SP2-`. It has a check built in, so a mistyped code is refused rather than misread. Letters that look alike (I, L, O, U) are not used, and typed codes can have spaces, line breaks or small letters. Codes made by a newer app version still read on an older one (extra parts are ignored), and the older "home programme" codes (`SP1-`) still work.
- **Homework card:** "Make the code" shows the code, a list of what it sets, and Share and Print buttons for a one-page card with the QR code, the code in letters, the sounds with example pictures, the note and the review date.
- **Applying a code** shows "This will set [child]'s targets to:" with Apply and Cancel. Nothing changes until Apply. A sound already set up the same way (sound, place and level) carries on, keeps its history and hidden words and is updated. Other current sounds are switched off, not deleted, so their history stays. New sounds start fresh. The child's daily goal, words per game and buttons take the code's values. If the code has no listening game, the child's listening choices are left alone. The "save listening answers" choice stays with the child's device, so it is hidden when making a code.
- **Older `SP1-` codes** leave the daily goal and scoring buttons as they are, because those codes never held them.
- **The note** shows on the grown-ups' home screen as "A note for [child]" until dismissed, and stays on the child's settings page with who it is from and the review date.
- **History:** applying a code adds "Targets updated from setup code" with the date to a new History part on each child's Progress page. It is shown on screen only; the PDF report is unchanged.
- **Summary back to the therapist:** the Progress page has "Send a summary to the therapist", which shares a short text summary and an `SPR-` code. A therapist can scan or type that code in "Scan or type a summary" on their own device to see the figures. The PDF report can also include a "For the therapist" QR code, using a switch that is off by default, so existing reports look exactly as before unless it is switched on. The summary gives, for each sound, words practised, sessions, days and the correct, with help and not yet percentages worked out the same way as the report, each on its own line, plus the latest new words check. New words check answers never count in the practice figures.
- **Camera:** scanning uses the camera only on the scan screen, after the adult taps "Use the camera". If the camera is refused or missing, typing or pasting the code works the same. No picture is kept. Android uses ZXing core and CameraX (both Apache 2.0, both on-device only); iPhone uses Apple's own frameworks.
- **Data:** no database change. The note, its author, review date and "dismissed" flag are device settings for each child.

### Step 4: adult coaching cards

- **Content:** one card per sound in `content/coaching_cards.csv`, all 24 sounds in the content (12 practised now plus the later ones), plus a `default` card. Each has how the sound is made, three cues (for /k/ the first is the brief's "Make it at the back, like a little cough"), what to do when a word doesn't sound right yet, and when to press With help or Correct. The last two are shared from the default card so they read the same everywhere; any sound can have its own. All of it is placeholder wording marked "Draft wording" until the SLT lead approves it, and a release pack refuses unapproved cards. Where a child's sound card has a name (clicking camera, ticking clock), the cues use it.
- **Mouth pictures:** one image slot per sound (`mouth_<sound>.webp`). None exist yet, so each card shows an empty frame with the sound's picture and "Mouth picture coming soon". They were not drawn with the picture generator, because a side-view mouth diagram needs to be anatomically right; the SLT lead or an illustrator should supply them.
- **In a game:** Help sits on the grown-up's scoring buttons, as a "?" beside the "Grown-up" label when they run down the side, or as a fourth small button next to Skip and Undo when they run along the top or bottom. It opens the card for the word on screen (or the last word, or the child's first sound between words). The card covers the game, which waits underneath, and "Back to the game" closes it. It is hidden in listening games, where the cards don't apply.
- **By itself:** the card opens just before the grown-up scores a sound for the first time on this device, so they have it before the first score rather than after. It waits until the first-time "how to play" card is closed. It opens once per sound on the device, not once per child, so a teaching assistant with four children on /k/ sees it once. It only happens in games with grown-up scoring, and only on a child's own turn.
- **"Don't show again"** stops cards opening by themselves for every sound. It can be switched back on under Settings, Help for adults, which also lists every card.
- **Not added:** a Help button on the new words check screen, because the brief puts it on the scoring bar during games.
- **Data:** no database change. Two device settings: whether cards open by themselves, and which sounds' cards have been shown.

### Step 5: session planner

- **Where:** "Start a session" sits on the grown-ups' home screen under "Add a child", with each saved session beside it as a one-tap button. All of it is behind the adult gate.
- **Picking children:** group chips (when there are groups) filter the list. Tap up to four children; a number shows the order they play in, and the first one picked goes first. Each child's row shows their sounds and their last session, for example "Last session 3 Dec (4 days ago) · 18 words", so the grown-up can see who is due. Children with no sounds chosen are greyed out and can't be picked. Archived children are not listed.
- **Game:** a chip for each game plus "Surprise me" (the default), which picks any game when the session starts, so a saved "Surprise me" session gives a different game each time.
- **Scoring:** a "Grown-up scores each turn" switch, on by default, remembered on the device for every planned session. The brief's saved-session fields have no scoring choice, so it is one setting rather than per session.
- **Starting:** the game opens straight away with each child's own sounds, using the existing taking-turns system, with no walk along the map. A planned session is always a talking game: if the first child last played that game in Listening, its Talking/Listening choice is set back to Talking. A saved session skips any child who has since been archived or has no sounds, and says so if nobody is left.
- **Afterwards:** "Home" on the reward screen comes back to the planner, ready for the next group. If the grown-ups' area has locked itself during a long game, it goes to the start screen instead of showing the planner unlocked.
- **Saving:** "Save this session" asks for a name (for example "Tuesday Group A"). "Change" loads a saved session to edit, "Save changes" updates it, and "Delete" removes only the plan, never a child or their practice.
- **Data:** no database change (the saved sessions table came in step 1). One device setting for the scoring switch.

### Step 6: practice away from the screen

- **Where:** an "Away from the screen" section on the grown-ups' home screen, under Suggestions, with a button for each child who has a sound practised in words. It opens that child's ideas: three tabs (Word hunts, Routine cards, Fridge sheet). The child's Progress page links to it too. All behind the adult gate.
- **Which sounds:** each child's current talking targets with words. Single sounds, listening games and sounds marked achieved or paused are left out (there are no words to hunt for). Words come from the child's own word list for each sound, with the same filters as the games (excluded sounds, hidden words, word lengths, age), so check words never appear.
- **Rooms and routines:** kept in a new editable content file, `content/away_activities.json`, rather than a new word bank column. A word belongs in a room when its word bank category fits (kitchen = food, garden = nature, toy box = toys, vehicles, fantasy, shapes, music, bathroom = body) or it is named in the room's own list (cup, soap, spade…); odd fits such as "volcano" in the garden are listed as left out. Placeholder wording until the SLT lead approves it, like the coaching cards.
- **Word hunts:** "Find 5 things in the kitchen that start with “k”", one card per sound and room that has at least 2 of the child's words, with up to 5 picture ideas in case the grown-up gets stuck. It says "have “k” in the middle" or "end with “k”" for those positions.
- **Routine cards:** bath time, car journeys, mealtimes and bedtime stories, each with up to 4 of the child's words (those that suit the routine first) and 3 sentences for the grown-up to say, each using one of the words ("Can you find a sock in the bubbles?").
- **Fridge sheet:** an A4 PDF of up to 12 of this week's words, taken in turn from each sound, each with its picture, the word and a tick box for each day (M T W T F S S). Two versions: colour, and black and white with outline pictures to colour in. The outlines are traced from the word pictures on the device when the sheet is made (no new pictures to supply). Share or Print, like the reports.
- **Same ideas all week:** the hunts, cards and sheet stay the same for the whole week (so a printed sheet matches the screen), with a "Different ideas" button for a fresh set.
- **Log it:** on every card and the sheet. The grown-up picks the sound (when the activity covers more than one), sets how many words were practised (the activity's number to start with, up to 200), and can add how many were Correct, With help and Not yet (With help is hidden for children on two scoring buttons). Results are optional: words without one are saved as unscored practice.
- **What a log counts towards:** each word is saved as a practice trial tagged "away from screen", so it counts towards the daily goal (and its sticker), a star for every word, and the words total behind vehicles, paints and backgrounds. It doesn't win a game sticker or count as a finished game.
- **Not the caterpillar:** the brief asks for logs to count towards the caterpillar too, but the caterpillar resets to zero at the start of every game (a regression check), so there is nothing between games for a log to add to. Logs are left out of it. If you want them in, one option is a short burst of caterpillar parts the next time the child plays; say if you'd like that.
- **Reports:** away practice is kept apart from in-app accuracy. Progress gets an "Away from the screen" section listing each log (date, activity, sound, words, then Correct, With help and Not yet each on its own line). The PDF gets a "Practice away from the screen" table, shown only when something was logged, so a report with no logs is exactly as before. The trial CSV includes the logged words with the game "Away from the screen". The summary CSV, charts, % figures, word list and the therapist summary are in-app practice only. The 7-day practice chart, the practice days line on the child's page and the group overview's words and days this week include logged practice, since it counts towards the daily goal.
- **Session planner:** "last session" on the planner now counts game sessions only, so a log or a new words check doesn't make a child look up to date.
- **Not done:** no undo for a log (a wrong one can be removed with "clear history before a date"), and own words added by the grown-up are not used in these activities yet.
- **Data:** no database change. Logs use the step 1 `source` field and a session per log, so reports can show each activity once.

### Step 7: weekly summary for parents

- **When it shows:** a "This week" card for each child on the grown-ups' home screen on the chosen day (Sunday unless changed in Settings, Weekly summary). It stays until the grown-up taps "See the summary" or "Not now", or the next week's replaces it, so a parent who opens the app on Monday still sees Sunday's. It only appears for a child who had practised by then. "Weekly summary for parents" on each child's Progress page shows the 7 days up to today at any time.
- **The week:** the 7 days ending on the summary day, compared with the 7 days before.
- **Words and days:** every word practised, in the app and logged away from the screen.
- **Accuracy:** for each current talking sound with scored practice in either week, "/k/ at the start of words" then "Last week 45% → this week 62%" on the next line (% Correct, in-app scored practice only, as in the reports). If it went down, the line is followed by "Accuracy varies from week to week; keep practising." and nothing else is said about it. Listening games are left out of this section; their results stay on the Progress page.
- **New words check:** the latest check up to the end of the week, with its date, even if it was in an earlier week.
- **Rewards this week:** stars (one for every word and check word), stickers (game stickers worked out from finished games, at most three a day as the game rule gives, plus the daily goal sticker), new vehicles, and new dress-up items. The app doesn't keep a date for each sticker, so stickers are counted from the games finished that week rather than read back.
- **Idea to try:** one away-from-the-screen activity from step 6 (a word hunt where there is one, otherwise a routine card sentence), the same for the whole week.
- **Wording:** positive and factual. A week with no practice says "No practice this week. A few minutes together, whenever suits you, is a great start." The page ends with "This is a practice tool, not an assessment."
- **Sharing:** "Share as a picture" (a PNG, 1080 pixels wide, for messages) and "Share as a PDF" (one A4 page). Both use the first name only (the first word of the child's name on the device) and nothing else that identifies the child.
- **Data:** no database change. The day uses the step 1 "weekly summary day" setting; each child's last seen week is kept as a device setting.

### Step 8: Ready for the next step? hints

- **The rule:** % Correct (With help does not count) of scored game turns for one sound at its current level. The card shows when each of the last 3 sessions reached 80% or more, each with at least 20 scored turns. "Across the last 3 sessions" is read as each session, not the three added together, which is the stricter and more usual reading; it also matches the card's own wording.
- **Short sessions:** a session with fewer than 20 scored turns for that sound is left out (it counts neither for nor against). A game shared between two or more sounds gives each sound fewer turns, so with the default of 20 turns a game, a child with several sounds rarely reaches 20 for one sound in one game. The minimum can be lowered in Settings, or games made longer.
- **Only games count:** practice logged away from the screen and the new words check are left out, as are listening games.
- **Where the numbers live:** `content/next_step.json` holds the starting rule, which level comes next, how levels are named on the card, and the wording (for the SLT lead). Settings, "Ready for the next step?", lets a grown-up change the three numbers on the device; once changed, the device keeps them, and "Use the suggested values" goes back to the file's.
- **Which level comes next:** follows the brief's example, single words then carrier phrases, so two-word phrases is skipped by default (two-word phrases then carrier phrases). The sound on its own goes to single words, carrier phrases to sentences, and sentences have no card. The SLT lead can change this in the file.
- **"Move to …":** asks once to confirm, then the sound starts again as a new target at the next level, exactly as when an adult changes the level by hand, so the old level's scores stay as they were in Progress. A line is added to the child's target history ("/k/ at the start of words: moved from single words to carrier phrases").
- **"Not yet":** only sessions after that moment count, so the card comes back once 3 new sessions qualify.
- **"Remind me later":** hides the card for the rest of that day.
- **Never to the child:** the card sits in Suggestions on the grown-ups' home screen, behind the adult gate. The content check refuses card wording with "pass", "fail", "assess" or "diagnose".
- **Left as it was:** the older "Ready for review" note on the Progress page (each child's own review threshold, 10 turns a session) is unchanged, as the brief asks to keep existing behaviour. The two may disagree for a child with short sessions; a later tidy-up could make Progress use the new rule.
- **Data:** no database change. The rule uses the step 1 "next-step threshold" setting; "Not yet" and "Remind me later" are kept as device settings for each sound.

### Step 9: child checks their own word

- **Setting:** "Child checks their own word" in each child's settings, off by default. It works on the recording, so it appears once "Record and listen back" is on (and stays visible to switch off if recording is later turned off).
- **When it shows:** after the child records a word and the recording plays back, Pip says "Did that sound right?" and two big buttons appear under "Say it!": thumbs up ("Yes") and "Try again" (an ear). Talking games only; listening games have no recording. On a grown-up's own turn nothing is asked.
- **Try again:** the child can simply record another go; a new recording clears the earlier answer and asks again after it plays back. The answer saved is the one for the last recording before the word is scored.
- **The star:** pressing either button makes a star pop with a sparkle sound (no movement in calm mode). The word still earns its usual star when it is scored. The answer does not add a second star to the child's total, so dress-up prices, vehicles and the weekly summary keep counting one star per word.
- **Scoring:** the grown-up scores as usual and is never blocked; if they score before the child answers, no self-check is saved for that word. In play without scoring the child's answer is saved with their own "I said it!" tap, but there is nothing to compare it with.
- **Agreement:** thumbs up agrees with Correct, try again agrees with Not yet. Words scored With help are left out, as the word was said with the grown-up's help and neither answer is clearly right. The figure is "Child agreed with adult: X%" with "3 of 4 words checked by both" underneath.
- **Where it shows:** under each sound on the Progress page, a "Child's own check" table in the PDF report, and a separate self-check CSV with one row per checked word. All three appear only when the child has checked words, so reports for other children are exactly as before, and the existing trials and summary CSV files are unchanged.
- **Voice:** "Did that sound right?" is added to the voice lines; until it is recorded with the other lines, the device voice says it.
- **Data:** no database change; the step 1 self_check column on each trial and the child_self_check profile setting are used.

### Step 10: certificates and "Mark this sound as achieved"

- **Which certificates:** one for each vehicle unlocked (every 200 words, words logged away from the screen included, dated on the day of the word that unlocked it), one for each caterpillar the child finished with its tail ("caterpillar milestones"; a game that was stopped early has no certificate), and one for each sound marked as achieved. The 50, 70 and 100-part steps in a game are not given separate certificates. A caterpillar grown with other players says "helped grow a caterpillar, saying N words".
- **Built from what is saved:** certificates are worked out from the practice history each time, so children who unlocked vehicles or finished caterpillars before this update already have theirs. Nothing new is stored, and no database change was needed.
- **What a certificate shows:** "Certificate", "Well done, {first name}!", the child's character, the prize picture (the vehicle's own drawing, the caterpillar game's picture, or the trophy sticker), one sentence ("Alfie has achieved /k/ at the start of words."), the date and the app's name. First name only; nothing else about the child. One A4 page, sideways, to print or share as a PDF. The vehicle is shown in its own colours, not the paint the child chose.
- **Mark this sound as achieved:** a button on each sound's settings page. After a confirm, the sound moves to a new "Achieved" list on the child's page, stops coming up in games, keeps all its practice in Progress and the reports, gets a line in its history ("…: marked as achieved"), and its certificate opens straight away.
- **Practise again:** each achieved sound has "Practise again", which puts it back into games and notes it in the history. It is refused, with a message, if the child already has 6 active sounds or the same sound in the same position. Its certificate then leaves the list until it is marked as achieved again.
- **Where to find them:** "Certificates" under the Achieved list on the child's page, listing every certificate newest first. Progress marks achieved sounds "achieved" instead of "ended". The PDF and CSV reports are unchanged.
- **Packages:** none added. Printing and PDFs use the same system printing as the reports, turned sideways for certificates.

### Step 11: reminders for the grown-up

- **Replaces the earlier reminder:** the old Morning / After school / Evening choice is replaced by a switch, "Remind me to practise", with a time picker and day buttons (Mon to Sun, plus Every day and Weekdays). Off by default; notification permission is asked for only when the switch is turned on. Anyone who had the old reminder keeps it at the same hour, every day, until they change it.
- **Wording:** "Time for a quick 3-minute practice with Alfie?" (title "Speech practice"). It names the child the device is kept for, or the children when there are one or two ("with Alfie and Mia?"). With three or more children, as in a school, it names nobody: "Time for a quick 3-minute practice?". First names only. On Android's locked screen the name is hidden; iPhones hide notification text on a locked screen by default.
- **This replaces "never names a child":** the earlier reminder never named a child; the brief's example wording does, so the name is now included as above.
- **Skipped when done:** on a reminder day, it does not show if every child it names has already practised that day (any child, when it names nobody). Practice logged away from the screen counts. This now works on iPhone too: the next four weeks of reminders are lined up and lined up again whenever the app opens or goes to the background, leaving today out once the practice is done. If the app is not opened for four weeks, the reminders stop until it is opened again, which avoids nagging.
- **Timing:** Android may show it up to 10 minutes after the chosen time so the phone can save battery (no "exact alarm" permission is needed). iPhone shows it at the chosen time.
- **Packages:** none added. Data: the step 1 reminder time and days settings are used; the old hour-only setting is removed once a new time is saved.

### Step 12: calm mode and the "First, then" board

- **Calm mode already existed** (per child, under the child's settings): it already slowed and cut back movement, removed confetti, flashing and bouncing, and kept the bird's voice. This step adds the rest of 2.9: sound effects play at half their set volume (the bird's voice is not lowered), and the child's screens (home, games, reward, stickers) use softer, less bright colours. Grown-up screens keep normal colours.
- **How "softer colours" is done:** the whole child screen is shown at 60% colour strength on iPhone and on Android 12 and later. Android 10 and 11 cannot do that, so they get a light cream wash over the screen instead. No layout or button changes, so buttons stay where they always are.
- **Follows the child's setting only:** quieter effects and softer colours follow the child's Calm mode switch. The device's own "reduce motion" setting still cuts movement as before, but does not change colours or volume.
- **No surprise pop-ups:** in Calm mode the "new vehicle" pop-up on the map is not shown. The new vehicle is shown and named on the reward screen instead, so it is still celebrated without a surprise. Grown-up help cards (coaching) are not child pop-ups and are unchanged.
- **"First, then" board:** a separate per-child switch, "\"First, then\" board", under Calm mode, off by default. It can be used with or without Calm mode. When on, the board fills the screen before every game (including "Again" and games started from the session planner), before the how-to-play card. It shows "First" with the game's picture and name and "Then" with the reward, and the bird says it ("First, Rocket Builder. Then, a sticker."). "Let's go!" starts the game.
- **The reward is never a mystery:** the "Then" picture is the actual sticker the game will give (same rule as the sticker book), or stars once the day's 3 stickers have been given. After the game, the reward screen shows the same board in the corner with both parts ticked.
- **Playing together:** the board uses the starting child's setting.
- **Voice:** the 18 board lines (9 games, sticker or stars) are added to the list of lines to record; until recorded, the device voice says them.
- **Data and packages:** one new per-child setting (firstThen) stored with the other child settings; no database change. No packages added.

### Step 13: theme picker

- **Where:** a "Favourite theme" section on the child's profile page (behind the grown-up gate), just above Practice settings. Big picture tiles for Dinosaurs, Football, Unicorns, Vehicles, Animals and Space, plus "None", so a child can choose with the grown-up. It saves at once and starts as "None" for every child, old or new.
- **Dress-up items:** each theme adds two items to the dress-up row, shown first: dinosaurs (a little dinosaur clip, a leaf), football (a medal, a scarf), unicorns (a gem, a heart), vehicles (driving goggles, a toy car clip), animals (a feather, a daisy), space (a star, a moon). The first opens at 40 stars, the second at 150, like the everyday items (which stay on offer for everyone). Items of other themes are not offered. An item from an earlier theme that the child is still wearing stays on and stays in the row so it can be taken off; changing theme never takes anything away.
- **Map pictures:** four pictures per theme (for example a dinosaur, a volcano, a dragon and a leaf) dotted about the map, six in all, in clear spots away from the game places and the road. They do not move and cannot be tapped, so they suit Calm mode too.
- **Pictures:** made from pictures the app already has (word pictures, the unicorn friend), cut out by tools/theme_pictures.py so they match the rest of the art. No new AI drawing and no network. The prompts for redrawing the dress-up items later are in content/extra_images.json.
- **Themed words first:** each theme has a word list in content/themes.json (word bank categories plus single words, placeholder until the SLT lead approves it). When a game draws words, the theme's words that already fit the child's sounds come first, then the rest. The child's sounds, positions, word lengths, left-out sounds and hidden words decide which words are allowed exactly as before, so a theme never adds a word. Listening games and every child in a group game use their own theme.
- **Weekly summary:** it only lists dress-up items the child can actually wear (everyday ones and their own theme's).
- **Data and packages:** the theme is saved in the child profile's theme column added in step 1 (no database change). New content file content/themes.json, 24 map pictures and 12 dress-up pictures (about 780 KB in all). No packages added.

### Step 14: something that grows

- **Where:** "My garden" is one more place on the map, the last stop at the end of the road after the games, in every world. Its circle shows the garden friend, so the child can see it growing from the map. The friend rides there like any other place, then the garden opens. (The top of the map has no room for another button on a phone held upright, so it is on the road rather than beside the sticker book.)
- **Plants:** a new plant grows for every 50 words practised, counting every word ever practised in the app and away from the screen (the same count that earns vehicles). Twelve kinds of plant, then round again. Plants that grew since the garden was last opened pop up from the ground, and the bird says "Your garden has grown!"; otherwise "Look at your garden! It grows when you practise." A child with no plants yet sees a seed and "Practise some words to grow your first flower!".
- **The garden friend:** a hedgehog (a rabbit if the child's own friend is the hedgehog). It gets a size bigger every 3 plants, up to 8 sizes, and gains things to wear: a bow at 4 plants, glasses at 8, a cap at 14 and a crown at 24 (the crown takes the cap's place on its head). It never loses anything.
- **Never goes backwards:** the highest number of plants reached is saved on the child's profile (the growth level added in step 1), so the garden never shrinks, wilts, looks sad or goes back, whatever happens to the practice records or however long the gap.
- **Welcome back:** when a child opens their map 7 or more days after they were last there, the bird says "Welcome back! Your garden missed you. Let's grow it some more." and the map shows "Welcome back, Alfie! Your garden missed you, let's grow it some more." (first name only). The recorded voice cannot say names, so the name is on screen only, as with the 50-words message. Nothing mentions the days missed. It is a message on the map, not a pop-up, so it also suits Calm mode. "Last there" uses the last active day from step 1; for a child who has not opened the map since this update, their last practice day is used instead.
- **Calm mode:** the plants appear without popping up and the friend does not bob. Softer colours apply as on other child screens.
- **Voice:** 4 new bird lines added to the list to record; until recorded, the device voice says them.
- **Pictures:** 11 plant pictures, a seed, and the hedgehog and rabbit friends, cut out of pictures the app already has by tools/theme_pictures.py (no new AI drawing). About 13 files.
- **Data and packages:** the step 1 growth level and last active day on the child profile are used, plus one setting per child for the plants already seen. No database change. No packages added.

### Step 15: a world that changes

- **Seasons by the device's date, as in the UK:** winter December to February, spring March to May, summer June to August, autumn September to November. December is the Christmas version of winter.
- **What changes on the map:** winter puts snow on the garden hills and the trees, frozen icy edges round the water world's islands, and extra stars in space. Christmas adds baubles on the snowy trees and Christmas pictures (a wreath, a present, a reindeer, a snowman). Spring adds blossom on the trees and flowers on the islands; summer adds flowers on the hills and sunshine sparkling on the water; autumn turns the trees orange, red and gold and drops leaves on the islands. Each season also places up to 3 pictures on the map (for example a snowman, a sledge and a scarf in winter; a sun, a bucket, a shell and a kite in summer), with its own pictures for space (a star, a rainbow, the sun, the moon). Nothing falls, flashes or moves by itself, so it suits Calm mode.
- **Where pictures go:** the season's pictures and the theme's pictures share the free spots on the map, clear of the places and the road. When room is short (a phone held sideways has room for about 3), they take turns so both still show; the weekly visitor always gets a spot first.
- **Weekly visitor:** 14 visitors take turns, a new one each Monday, the same for every child that week: a hedgehog, whale, robot, owl, penguin, fox, octopus, koala, turtle, bear, dolphin, monkey, frog and lion. If the visitor is the child's own friend, the next one comes instead. Each visitor looks at home in every world: water animals sit in a little pond on the garden hills, land animals wear a rubber ring in the water world, and everyone but the robot gets a space bubble in space. Tapped, it hops and wiggles and the bird says, for example, "A hedgehog has come to visit. Hello, hedgehog!" In Calm mode it rises gently instead and does not bob.
- **Grown-up setting:** "Seasonal decorations" under Settings > The children's map, on by default. Switching it off removes the season's touches and pictures; the weekly visitor stays, as the brief's switch covers seasonal decorations only.
- **No alien:** the app has no alien picture and this step adds no new AI drawing, so the space visitor is a friendly robot; an alien can be added later as a new visitor in content/world.json with its picture.
- **Content:** seasonal pictures and visitors are listed in content/world.json (checked by tools/world.py) and ship inside the app; new ones arrive with app updates. 14 visitor lines are added to the list of lines to record; until recorded, the device voice says them.
- **Pictures:** 14 season pictures and 14 visitor pictures cut out of pictures the app already has (word pictures and animal friends) by tools/theme_pictures.py; a few season pictures reuse theme and garden pictures. About 28 files.
- **Data and packages:** the step 1 grown-up setting for seasonal decorations is used (adult_seasonal). No database change. No packages added.
- **Also fixed:** step 14's smoke screen "welcome" is renamed "welcomeback", so it no longer replaces the first-run "welcome" screenshot.

### Step 16: listen first

- **The switch:** "Listen first" on each sound's settings (Add a sound / Edit sound), off by default, under "Practise this sound more often". It also appears when a therapist builds a setup code, which already carried it.
- **What happens:** before a talking game, after the "First, then" board (if on) and before the first-time "how to play" card, a full screen titled "Listen first" shows the bird listening. It says "Let's listen first.", then says each word while its picture and written word float slowly across the screen from right to left (one word every 2.5 seconds, each reaching the middle as it is said), then "Now it's your turn!" and the game starts. 12 words take about 30 seconds. Nothing is scored, recorded or rewarded, and there is nothing for the child to tap.
- **Skip:** a "Skip (grown-ups)" button in the top corner goes straight to the game. It is not behind the grown-up gate, so a grown-up can skip quickly mid-session.
- **Calm mode:** the pictures do not move; each word's picture simply appears in the middle while it is said.
- **Which words:** each sound and position has a list of 12 words in content/listen_first.csv (placeholder lists drawn from the word bank, so every word has a picture and a recording, until the SLT lead supplies the real ones; checked by tools/listen_first.py; a list must have 10 to 15 words). Lists are said in the order written. A sound with no list uses 12 of its own practice words, shuffled. With more than one sound switched on, their words take turns, up to 15 in all.
- **How often:** once a sitting, not before every "Again": after a child has heard it (or a grown-up skipped it), it does not come again for that child for 20 minutes.
- **Playing together:** it covers every child in the game whose sounds have it on, and is skipped for children who heard it in the last 20 minutes.
- **Listening games:** not shown before a listening-mode game, which is already all listening.
- **Voice:** 2 new bird lines added to the list to record; the words use their existing recordings.
- **Data and packages:** the step 1 listen-first flag on each target is used, plus one setting per child for when it was last heard. No database change. No packages added.

### Step 17a: talking games, Busy picture

- **Where:** "Busy Picture" is a new game on the map (before the garden, which stays the last stop), in the game picker, the session planner, the "First, then" board and the progress filters. It has no Listening / Talking choice: talking games are never offered in Listening mode. It is a full-version game, like every game except Ladder Climb and Balloon Pop.
- **The scenes:** three big scenes, the park, the kitchen and the beach, taken in turn. Each is about two and a half screens wide when the phone is upright (about one screen sideways) and scrolls with a finger, plus left and right arrow buttons for children who find swiping hard. The scenes are drawn by the app from simple shapes (content/busy_scenes.json, made by tools/busy_scenes.py), so they need no new artwork, stay sharp on tablets and work offline. The game's picture (game_busy: a bush with a picture peeking out and a magnifying glass) is drawn by tools/game_art.py from simple shapes and an existing word picture; it is a slot a designer can replace.
- **Hiding:** each scene has 12 hiding places (behind a bush, under the bench, in the oven, buried in the sand…). 8 pictures hide for 4–5 year olds and 10 for older children (the brief says 8 to 12); the other places stay empty, so not every bush has something behind it. About half of each picture shows. The pictures are the child's own practice words, as round stickers.
- **Finding:** tapping a picture (or the thing in front of it) lifts it out with a yellow ring and opens the usual word card. A found picture stays lifted with a green tick, and a strip along the bottom shows what has been found and a question mark for each picture still hiding. When everything in a scene is found, the bird says "You found them all!" and the next scene opens.
- **The sentence:** for single words the card shows and models "I found a cat" (or "an", "some" from the word bank; "the" for a grown-up's own words). Words the word bank gives no article ("tennis") are said on their own. At the phrase and sentence levels the child says the phrase as usual, as it is already in a sentence. Scoring is unchanged: the grown-up scores the sound in the word.
- **Reports:** the trial records the word itself (not the sentence), so the per-word breakdown, graphs, PDF and CSV are unchanged; the game column shows "Busy Picture", so a therapist can see these words were said in a sentence.
- **Hints:** if nothing has been found for 12 seconds, one hidden picture wiggles (Calm mode: a soft yellow glow instead), and if it is off the screen the arrow pointing to it turns yellow. There is no timer or countdown.
- **Playing together:** players take turns finding, as in Hide and Seek. Finds are counted together ("Together you found 9 pictures!"), with each player's finds listed at the end. Nobody loses.
- **Voice:** 11 new bird lines added to the list to record (the how-to-play line, the "First, then" lines, "I found a / an / some / the", "You found them all!" and the three "Let's explore…" lines). Until they are recorded the device voice says them.
- **Data and packages:** no database change and no packages added. The content pack gains a "busyScenes" field; older packs without it simply don't offer the game's scenes.

### Step 17b: talking games, What's in the box?

- **Where:** "What's in the Box?" is a new game on the map (after Busy Picture, before the garden), in the game picker, the session planner, the "First, then" board and the progress filters. Not offered in Listening mode. A full-version game.
- **A turn:** a present box (a different colour each time) shakes three times with a rattle. Under it (beside it when sideways) are 2 pictures from the child's words, or 3 for older children. One of them is in the box. The child taps the one they think it is and the word card asks them to say "Is it a cat?" (single words; at the phrase and sentence levels they say their phrase as usual). The grown-up scores as usual, then the lid flies off and what's inside rises out while the bird says "It's a kite!". Tapping the box shakes it again.
- **No wrong answers:** a right guess gets confetti and "You guessed it!"; any other guess gets "Surprise!" and the same happy opening. Either way the guess was practice, and the trial is for the word the child said.
- **The noise:** a new "rattle" sound effect, made by tools/gen_sfx.py like the others (no samples). Calm mode: smaller shakes, the quieter effects of Calm mode, no confetti, and the lid lifts without spinning.
- **Playing together:** a box each in turn, from that player's own words, like Feed the Monster. Boxes opened are counted together at the end, with each player's count.
- **The "First, then" board** no longer puts a full stop after a game name ending in a question mark ("First, What's in the Box? Then, stars.").
- **Voice:** 9 new bird lines to record (how to play, the two "First, then" lines, "Is it a / an / some / the", "You guessed it!", "Surprise!"). "It's a …" uses the existing recorded "It's a" plus the word: the voice now joins a recorded word even when it is followed by "!" or "?".
- **Pictures:** game_box (a present with a question mark) drawn by tools/game_art.py; a slot a designer can replace.
- **Data and packages:** no database change, no packages, no new content file.

### Step 17c: talking games, Describe and find

- **Where:** "Describe and Find" is a new game on the map (after What's in the Box?, before the garden), in the game picker, the session planner, the "First, then" board and the progress filters. Not offered in Listening mode. A full-version game.
- **Two players:** it always has at least two. When a child starts it on their own, a grown-up joins in automatically (shown as "Grown-up" on the turn banner), exactly as if "a grown-up" had been picked on the "Who's playing?" row. With other children or a grown-up already picked, nothing is added.
- **A go:** the describer's name shows and the other player is asked to close their eyes. The describer taps Peek, the card turns over to show their secret picture with three helper questions (What colour is it? Where do you find it? What does it do?; tapping one makes the bird ask it), and they tell the other player about it without saying its name. They tap Ready, the card turns face down and the finder sees 4 pictures (the secret one and 3 more of the describer's words) and taps the one they think it is. If the describer forgets, tapping the face-down card goes back to "close your eyes" for another peek.
- **No fail:** a different picture just fades and the bird says "Not that one. Tell them a bit more!" until it is found. Then confetti and "You found it!", and the describer says the word as "It's a cat!" (single words; at the phrase and sentence levels they say their phrase as usual). The trial is the secret word.
- **Scoring is for the target child's turns:** a go belongs to the describer, so the 4 pictures come from the describer's own words and the scored word is said by the describer. A child's goes are scored and logged as usual (the scoring buttons only show on their turn); a grown-up's goes use the child's words but are not logged, as in every game, so the child still hears and finds their own target words. With several children each describes their own words.
- **Swapping:** the next player along finds, so two players swap every go, and with three or four everyone both describes and finds.
- **End:** "Together you found 6 pictures!", with how many each player found.
- **Calm mode:** quicker, gentler card turns, the quieter effects of Calm mode and no confetti.
- **Voice:** 11 new bird lines to record (how to play, the two "First, then" lines, "Close your eyes, no peeking!", "Tell them about it, but don't say its name!", the three helper questions, "Which one is it?", "Not that one. Tell them a bit more!", "You found it!") plus "It's the" for a grown-up's own words. "It's a / an / some" are already recorded.
- **Pictures:** game_describe (a speech bubble with a secret card and four pictures) drawn by tools/game_art.py; a slot a designer can replace.
- **Data and packages:** no database change, no packages, no new content file.

### Step 18: handover notes

- **Where:** a "Notes for the next adult" box near the top of each child's profile page (adult area, behind the adult gate), under the Progress and Scored session buttons. The older "Notes for adults" field in Edit profile stays as it was; handover notes are separate.
- **Writing a note:** up to 300 characters, plus "Who's writing?" (optional, up to 40 characters, with quick picks: Mum, Dad, Teacher, Teaching assistant, Therapist, Grandparent). The name is remembered on this device for the next note. Each note is dated automatically.
- **The adult icon:** the first letter of the writer's name in a coloured circle (a person symbol when unsigned), so no extra pictures or emoji are needed.
- **At the start of a session:** in a scored game, after the "First, then" board, listen first and the first-time "how to play" card, a card over the game (beside the scoring buttons) shows each playing child's pinned notes, newest first, with their names when several children play. "Got it" puts it away for that session only; it shows again next session until the note is taken down. The automatic coaching card waits until it is put away. Games played without scoring have no adult scoring screen, so the card doesn't show there; the new words check isn't a practice session, so it doesn't show there either.
- **Kept in the history:** "Take down" (with a confirmation) stops a note showing but never deletes it. Every note, pinned or taken down, is listed in the History section of the Progress page: "Note for the next adult from Miss Khan: “…”, 7 Dec 2026. Taken down 9 Dec 2026". Notes are not added to the PDF or CSV reports (they stay as they were).
- **Data and packages:** uses the handover notes table added in step 1; no database change, no packages. Smoke screens "handover" (profile page) and "handovergame" (start of a scored game).

### Step 19: group impact report

- **Where:** a "Group impact report" button on the grown-ups' home, beside "Group overview" (adult area, behind the adult gate). Pick a group (or "All children") and the dates: "This term" (the default), "Last term", "This school year" or "Choose dates". Names on the report can be nicknames, initials or codes, as on the child's report.
- **Terms:** kept simple because half-terms and Easter move: autumn 1 Sep to 31 Dec, spring 1 Jan to 31 Mar, summer 1 Apr to 31 Aug. "This term" runs from the start of the term to today; "This school year" from 1 September to today. "Choose dates" covers anything else.
- **Who is counted:** every child in the group. A child who has been archived is counted only if they practised in the dates chosen, so a term's report still includes a child who has since left. A child with no practice in the dates shows as a row of zeros.
- **Practice minutes:** worked out from the times recorded for each word: for each game, from the first word shown to the last word finished, at most an hour for any one game (so a game left open doesn't count). Practice logged away from the screen has no times, so it is counted in words only and shown separately ("plus 40 away from the screen"). Trials in the report are called "words practised", as elsewhere in the app.
- **Change in accuracy:** % Correct (With help and Not yet are not counted as correct, as in the next-step hints) in the child's first 3 scored sessions in the dates against their last 3. With fewer than 6 scored sessions, half of them at each end, so the two never overlap; with fewer than 2 there is no figure and the row says "not enough scored sessions yet". The group figure is the average of the children's changes, in percentage points, with how many children had enough sessions.
- **New words check at start and end:** for each sound checked at least twice in the dates, the first check against the latest, pooled across sounds. A child checked only once has a start figure and no end figure. The group figure averages the children who were checked more than once. Kept separate from practice accuracy, as everywhere else.
- **Sounds achieved:** sounds marked as achieved (step 10) on a day within the dates.
- **The PDF:** page 1 is the summary (children, practice time, words, sessions, change in accuracy, new words check, sounds achieved) with a short "how the figures are worked out" paragraph that says it describes practice with the app and is not an assessment. Then one row per child. The usual footer ("Results are adult judgements recorded during practice. This is not an assessment.") is on every page. No diagnostic words are used.
- **The spreadsheet:** one file, one row per child, then an "All N children" row with the totals and averages. Percentages to one decimal place.
- **Small fix on iPhone and iPad:** spreadsheets shared from the iPhone app could start with two invisible "byte order" marks (the shared code and the share step both added one); now only one is added. The visible contents of the existing spreadsheets are unchanged.
- **Data and packages:** reads existing records only; no database change, no packages. Smoke screen "impact".

### Step 20: moving profiles between devices

- **Where:** Settings (behind the adult gate), a new section "Move children to another device" with "Export profile" and "Import profile". Export picks one child or a whole group (archived children can be picked too).
- **The file:** one file (for example "Alfie-8-Dec-2026.speechprofile") holding the child's profile, targets and target history, sessions and trials (including practice away from the screen), new words checks, handover notes, custom words and rewards. It works both ways between Android and iPhone/iPad. It is shared through the normal share sheet (AirDrop, Nearby Share, Mail, Files) and opened on the other device from Import profile, which uses the system file picker.
- **The password:** at least 6 characters, typed twice. The file is locked with it (AES-256-GCM, the key made from the password with PBKDF2-HMAC-SHA256, 310,000 rounds, random salt), so it can't be read or changed without it. A forgotten password can't be recovered; the screen says so. Uses the encryption already built into Android (javax.crypto) and iOS (CryptoKit and CommonCrypto): no packages added.
- **Recordings:** this app never keeps children's recordings (each one is dropped as soon as it has played, from the earlier privacy decision), so there is nothing to include and no "Include recordings" tick box is shown. Both screens say so. The file format has room to add them later if recordings are ever kept.
- **A child already on the device:** found by being the same child moved before (same record) or by the same name. The adult picks, for each such child, "Merge progress" (the default) or "Keep as a copy".
  - **Merge progress:** every session, trial, check, note and history line from the file is added; anything already here is kept as it is. "Keep the newest targets": whichever device set its targets most recently (started, ended or achieved) wins. If that's the file, the targets here are ended (kept with all their data, as when a target is ended by hand) and the file's become the current ones; if not, the file's targets are added as ended, so their progress still shows in reports. Rewards never go down: the fuller sticker book is kept whole, with the higher star and game counts and every goal day from both. The garden only grows (the higher growth level is kept). The child's settings on this device stay as they are.
  - **Keep as a copy:** the child is added as a separate child named "Alfie (copy)", with all records given new ids so nothing clashes.
- **Nothing is ever deleted or overwritten** on the receiving device, and nothing changes on the sending device. Each child is added in one database transaction, so a child is either added fully or not at all. A line is added to the child's history: "Moved from another device", "Progress merged from another device" or "Copied from another device".
- **Plans:** importing respects the plan's number of children (the free version has one child; Family up to the Family limit). Merging doesn't add a child.
- **Not moved:** device-wide things stay on each device: the adult PIN, reminders, saved sessions, the "how to play" cards already seen and other device settings. A child's "how to play" cards may show once more on the new device.
- **Data and packages:** no database change, no packages. Smoke screens "moveout" (export) and "movein" (import).

### Step 21: grown-ups' screens in other languages

- **Where:** Settings (behind the adult gate), a new first section "Language for grown-ups' screens" with a chip for each language offered, and a switch "Show languages that still need checking". English is the default and is always offered.
- **Starting languages:** Polish (Polski), Urdu (اردو), Punjabi (ਪੰਜਾਬੀ, Gurmukhi script), Romanian (Română), Arabic (العربية) and Bengali (বাংলা), listed in content/adult_languages.json. Adding a language later is one line there and one column in the sheet; no app change.
- **Every language is a draft:** all six are first drafts made by machine translation, marked "needs native speaker review" in the file and in the picker, and hidden unless the switch is on. A language picked while the switch was on goes back to English when the switch is turned off. When a native speaker has checked one, set its status to "reviewed" with their name and date; it then shows without the switch.
- **The translation system:** all text on the grown-ups' screens goes through one function (tr/trf in the apps, AdultText in the shared code), keyed by the English wording, so English is always the fallback and a blank cell shows English. The translators' sheet is content/adult_text.csv (one row per wording, a "where" column naming the screens, one column per language). `python3 tools/adult_text.py sync` adds new wording from the apps and keeps every translation already made; the content check warns when the sheet is behind the apps and refuses a translation that drops or changes a {placeholder} (a name, number or date the app fills in).
- **What is translated:** Settings, the grown-ups' home and child pages, coaching cards, the weekly summary (screen, picture and PDF), Progress on screen, away-from-the-screen ideas (word hunt sentences, room and routine names), the first-time setup, set-up codes, handover notes, moving children, the group impact report screen and the adults' practice reminder.
- **What stays in English, as the brief says:** children's content: target words, phrases and sentences said to the child (including routine card sentences), the bird's voice, every child-facing screen and game, and certificates (they are the child's). Also kept in English: **reports that are shared** (the progress PDF and CSV, the group impact report PDF and CSV), because the brief says existing reports stay unchanged and they usually go to therapists and schools; the **scoring words** Correct, With help and Not yet, so the coaching cards, scoring buttons and reports all use the same three words; sound names; dates (month names) and times.
- **Right-to-left:** with Arabic or Urdu picked, the grown-ups' screens are mirrored, and the weekly summary PDF is right to left. With English picked, the layout follows the device exactly as before.
- **How much is drafted now:** the sheet has 799 wordings. First drafts are filled in for 141 of them in all six languages (17%): the Settings language section and section titles, common buttons, the whole weekly summary, the away-from-the-screen screen, coaching card headings and the reminder. Everything else shows in English until translated. The long coaching card texts are left for a translator, because they are clinical advice.
- **Plurals:** the app picks the English singular or plural ("1 word", "2 words"). Translations use wording that suits any number ("Ćwiczone słowa: {n}"), as the notes in tools/adult_text.py ask, since Polish and Arabic plurals need more than two forms.
- **Limits:** a few sentences built from pieces in code (some lists and dates) and the reminder's day and time label stay in English for now.
- **Data and packages:** no database change, no packages. Two device settings: adult_language and adult_language_drafts. Content pack field "adultLanguages". Smoke screens "language" (Settings in the Polish draft) and "language-rtl" (the weekly summary in the Arabic draft, mirrored).

### Step 22: measuring how the app is used

- **No server, no internet:** the app still has no network code (the Android app doesn't even ask for internet access), and the brief rules out any outside service. So "send" means the adult sends: the counts and feedback open in the adult's own email app (addressed to the developer) or, while no developer address is set, the share sheet. Nothing ever leaves the device by itself.
- **What is counted, on the device, per week (Monday to Sunday):** practice sessions, days with practice, minutes (each session capped at 60 minutes so a game left open doesn't count for hours), sessions logged from "Away from the screen", sessions per game, how often each of 17 grown-up features is opened (Progress, weekly summary, new words check, coaching cards, session planner, away from the screen, certificates, own words, making and scanning setup codes, group overview, impact report, moving profiles out and in, sticker book, garden, feedback), and which switches are on: how many children have each per-child setting on (calm mode, "First, then" board, record and listen back, child's own check, voice trigger, written word, a favourite theme, listen first) and which device settings are on (practice reminder, seasonal map pictures switched off, adult PIN, coaching cards shown automatically, the language for grown-ups' screens).
- **Never included:** names, words practised, scores or accuracy, recordings, notes, dates of birth, device identifiers or model. The app version and "iPhone", "iPad" or "Android" are included so the developer knows which app the counts came from. The text that is sent is shown word for word first, and is always in English because the developer reads it.
- **Counts come from what's already saved:** sessions, minutes, days, games and switches are worked out from existing records when the counts are looked at. Only the feature openings are new: one small device setting per week (`usage_features:<Monday>`). Opening a feature counts whether or not sharing is on, because the counts are only stored on the device until the adult chooses to send them.
- **Sharing:** Settings, "Anonymous usage counts", with the switch "Share anonymous usage with the developer" (off by default, device setting `adult_usage_sharing` from step 1). When on, the grown-ups' home screen shows a card each week offering last week's counts: "See and send" or "Not this week". Once sent or skipped, the card doesn't come back for that week (`usage_offered:<Monday>`). The counts screen can also show "This week so far" at any time.
- **Send feedback:** a button on the grown-ups' home screen beside Settings. A short form: an optional 1 to 5 star rating and a message up to 1,000 characters, with a reminder not to include a child's name. Send opens it in the adult's email or messaging app.
- **Developer address:** counts and feedback go to support@steadylamp.com (Calvin, 8 Dec, "for now"), set in `developerEmail` in each app's Strings file. Send opens the adult's email app with it filled in; with no email app, the share sheet opens instead so the adult can choose another way.
- **Privacy:** docs/privacy.html has a new section "Usage counts and feedback". The store privacy answers can stay "no data collected", because sending is optional, started by the adult, and goes through their own email app; check this again if a server is ever added.
- **Data and packages:** no database change, no packages, no new permissions. Smoke screens "usage" (the counts screen with sharing on) and "feedback".

### Step 23: "No therapist yet" path, built switched off

- **Switched off:** the whole path is controlled by one line in content/no_therapist.json, `"enabled": false`. While it is off, adding a child and the first-time setup work exactly as before (the "Then scan or type a setup code" switch included). To switch it on, set it to `true` and rebuild the content pack; no app change. The smoke test switches it on for its own screenshot only.
- **When on, adding a child:** after Add, a "Getting started" screen asks "Has a speech and language therapist given you targets?" with Yes and Not yet (it replaces the setup code switch). Yes offers "Scan or type a setup code" or "Choose the sounds myself" (the child's page, as now). Not yet opens the guide on the same screen.
- **When on, first-time setup:** the same question comes after "Add a child". Yes: "Choose the sounds myself" goes to the usual first sound screen; "Scan or type a setup code" carries on through the PIN step, then "Scan or type the setup code" adds the child and opens the scanner for them (the grown-up is still past the adult gate). Not yet: the guide, then the PIN step and the first game as usual.
- **The guide:** three short paragraphs on what the app is for (a practice tool; it doesn't test a child's speech and can't tell you whether they need help), "Which sound have you noticed {name} finds hard?" with the usual sound picker (one sound, plan limits respected), and a line saying how the child will start ("Alfie will start with short single words with /k/ at the start of words, copying each word after Pip. Each game has 10 words."). "Start practising" adds the sound.
- **Gentle settings (from the file, for the SLT lead to change):** single words, the start of words (a sound that is never at the start, like "ng", uses the end, then the middle), Pip says each word first (listen and copy), one- and two-syllable words (all lengths if fewer than 5 words fit), 10 words a game and a daily goal of 30. Nothing else about the child changes, and a grown-up can change any of it afterwards as usual.
- **The notice** "This app is for practice. If you're worried about your child's speech, speak to your GP, health visitor or school, or contact your local speech and language therapy service." is shown at the top of the question screen and every screen of the guide (so it is seen without scrolling), and on the first game screen of the setup when the guide was used. The content check refuses a notice that stops pointing to the speech and language therapy service.
- **No screening:** no questions about the child's speech, no age comparisons and no suggestion either way. The content check refuses wording with test-like words (diagnose, assess, screening, disorder, delay, normal, behind, on track, passed, failed).
- **History:** a line "First sound picked in the getting-started guide, before any therapist targets" is added to the child's history, so a therapist can see later how the first sound was chosen.
- **Wording:** placeholder until the SLT lead approves it. Placeholder wording can't be switched on in a release pack. All the guide's wording is in the translation sheet (where: "Getting started").
- **Data and packages:** no database change, no packages. Content pack field "noTherapist". Smoke screen "notherapist" (the guide for the demo child).

### Joining with round five (other feedback)

Round five was finished first and joined into this work afterwards. Where the two touch, both are kept:

- **Map road:** the games, then the talking games (Busy picture, What's in the box?, Describe and find), then Sound Tower, then the child's garden as the last stop.
- **Calm mode:** the new map look pop-up is held back like the new vehicle pop-up. The new look still appears on the map.
- **Sounds with one place only** (clusters, "ng", some vowels): the first-time setup and the getting-started guide both use that one place, as round five set out. A sound that can't be said on its own starts at word level in the guide too.
- **Progress:** "Sound Tower: other levels" sits after the listening section and before "Away from the screen". Its wording is in the translation sheet.
- **Listening games and scoring:** round five keeps a listening game a listening game when scoring is on. Favourite themes still order the words in it first.
- **New words check:** round five's new practice words used 12 of the placeholder check words (coin, cowboy, tractor, cricket, tie, pretzel, plate, trumpet, beard, dress, umbrella, trolley). Check words must never be practised, so they were swapped for cobweb, custard, rucksack, conker, tortoise, hotel, omelette, wallet, toad, hippopotamus, lolly and violin, in the same lists.
- **Coaching cards for the new sounds:** placeholder cards for the four new cluster groups and the 18 vowels (how the sound is made and three cues each). How to respond and how to score come from the general card. All wait for the SLT lead.
- **Listen first for the new sounds:** placeholder lists of 12 for l-clusters, r-clusters and end clusters. Vowels and three-sound clusters have too few words for a list of 10 yet, so listen first uses some of the child's own practice words for them, as it already does for any sound with no list.

## Round five: other feedback (December 2026)

Decisions made on Calvin's behalf while working through the ten "other feedback" points. Each can be changed.

- **Finished caterpillar.** When the tail goes on, the whole caterpillar is shown, shrunk to fit the screen, with "Save a picture", "Home" and "Finish". "Home" goes straight back to the map; the game still counts as finished and the stars and sticker are still given, just without the reward screen.
- **Caterpillar spacing.** The pieces no longer overlap: there is a gap of about a tenth of a piece between them and more room between rows. Each piece sits a little higher or lower than the last and leans slightly, so the body looks like it is wriggling rather than lined up in a grid. It still starts at zero every game and snakes left to right, then back.
- **Tail question every 20 parts.** The "add the tail or keep going?" question now comes at 20, 40, 60 and so on, whatever the length of the game. At 150 the tail still goes on by itself.
- **Random listening order.** In listening games the sounds come in a random order, with never more than three of the same sound in a row, and the answer buttons are shuffled each time. This replaces the round four choice of keeping the buttons in the same order.
- **Scored listening.** With scoring switched on, a listening game stays a listening game. The child still taps the sound they heard; the right button glows and waits for the grown-up to press one of the usual score buttons (Correct, With help, Not yet, Skip, Undo). These scores are always saved, whatever the "save answers" switch says, because the grown-up chose to score. A grown-up's own turn is never scored and moves on by itself. Progress shows "% With help" on a listening card only when a grown-up has scored that sound.
- **Dress up.** The child's own character stands beside the dress-up choices and wears whatever is picked, with a small bounce (no bounce in calm mode).
- **New map looks.** Three new looks, Autumn (falling leaves), Candy (sprinkles) and Lavender (flowers), are earned at 500, 900 and 1,300 words. Each washes the sky with a soft colour and scatters its own little shapes over the land. A "A new map!" card appears on the map the first time, and the map switches to the new look (it can be changed back in the garage). The garage now always lists every map look, with the locked ones greyed and showing the words still needed, and "words until" counts towards the next look as well as the next vehicle.
- **Consonant clusters.** Five cluster families can now be chosen for talking and listening: s-clusters (sp, st, sk, sm, sn, sl, sw), l-clusters (bl, cl, fl, gl, pl), r-clusters (br, cr, dr, fr, gr, pr, tr, thr), three-sound clusters (str, spl, spr, scr, squ) and end clusters (-st, -nd, -nt, -mp, -nk, -ks). The existing "s-clusters" target keeps its id, so children who already practise it lose nothing. The listening buttons show two examples, one above the other ("sp" over "st"). Clusters have no "on its own" level, and each uses the one place in the word where it occurs.
- **Vowels.** Eighteen vowel sounds can be chosen for talking and listening, written for grown-ups as "“ee” as in key". Most long vowels and diphthongs have a sound card to practise on their own. Short vowels, "air" and "ear" do not (they are hard to say clearly alone), so they start at word level. Each vowel is only offered in the places in a word where English uses it (for example "ee" in the middle or at the end). In the sound lists, sounds are now grouped under "Single sounds", "Clusters" and "Vowels".
- **How cluster and vowel words are found.** Words are matched to clusters and vowels from their pronunciation automatically, so existing words count for them too. A word counts for its main (first full) vowel, and for its last sound when it ends in a vowel, so that "ee" practice is not filled with words where the vowel is barely heard. The word list itself still only names consonant targets and s-clusters.
- **Draft words.** 84 new words (W0424 to W0507) were added so every cluster and vowel has enough to practise. They are drafts for a speech and language therapist to check. Until they are drawn and recorded they use emoji pictures and the device's voice.
- **Listening with sounds that can't be said alone.** Clusters and short vowels can be chosen for listening. If "alone" is one of the places, a note explains that these are only heard in words.
- **Sound Tower (new game).** Opens at 500 words; until then its place on the map is locked and says "500 words". Each tower is one of the child's words, built floor by floor: first a listening floor (which sound is in this word?), then the sound on its own, the word, two words, a phrase and a sentence, as far as the word allows. Each floor is said once. When the top is reached a roof and flag go on. Playing together, each player builds a whole tower on their go. The game ends after a tower once the usual amount of practice is done, never half-way up, and the towers stay on screen with "Home" and "Finish".
  - The floor at the child's own level is saved under their target as normal. The other levels are saved separately and shown in Progress and the printed report under "Sound Tower: other levels", so they never change the target's own scores.
  - A target set at the "on its own" level climbs from the sound card to a word first.
  - The listening floor follows the grown-up's "save answers" listening switch.
  - The game picture is a hand-drawn placeholder until proper art is made.
