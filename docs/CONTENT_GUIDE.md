# Content guide (for non-developers)

This guide is for whoever looks after the words, pictures and sentences in Speech Practice, such as a speech and language therapist or a content editor. You don't need to write code. You need a spreadsheet program and, to check your changes, either Python on a computer or a developer who can run one command for you.

## Where the content lives

| File | What's in it |
|---|---|
| `content/wordbank.csv` | Every word and sentence, one per row. Open it in Excel, Numbers, LibreOffice or Google Sheets. |
| `content/config.json` | The list of sounds, the sound cards, carrier phrases ("I can see a ___"), describing words, avatars and stickers. Changes here are rarer; a developer can help. |
| `content/check_words.csv` | The new words check lists: words used only for the adult-scored check, never in any game. See "New words check lists" below. |
| `content/coaching_cards.csv` | The coaching cards for grown-ups: how each sound is made, cues to try, what to say when a word doesn't sound right yet, and when to press With help. See "Coaching cards" below. |
| `content/away_activities.json` | The rooms for word hunts and the routines (bath time, car journeys…) with sentences for grown-ups, for practice away from the screen. See "Away from the screen" below. |
| `content/next_step.json` | When to suggest moving a sound up a level, which level comes next, and the wording of the "Ready for the next step?" card. See "Ready for the next step?" below. |
| `content/no_therapist.json` | The "No therapist yet" path for families without targets from a therapist: the question asked when a child is added, the short guide, the notice, and the gentle settings a child starts with. Ships switched off. See "No therapist yet" below. |

When you save the spreadsheet, keep it as **CSV, UTF-8** (in Excel: *File → Save As → CSV UTF-8*). Other CSV formats break the IPA symbols and emoji.

## The columns

| Column | What to put | Example |
|---|---|---|
| `item_id` | A unique id. Words start with `W`, sentences with `S`. Never reuse or renumber an id: reports and history refer to it. | `W0001` |
| `type` | `word` or `sentence` (also `sound_card`, `describing_word`, `carrier_stem` for special rows). | `word` |
| `text` | The word or sentence exactly as the child should hear it, UK spelling. | `car` |
| `article` | `a`, `an`, `some` or `none`. Used to build phrases like "I can see **a** car". | `a` |
| `ipa` | UK English (southern standard) IPA transcription. Required for words. Mark stress with ˈ if you like; it's ignored. | `kɑː` |
| `targets` | Which sound, in which position, this word practises: `sound:position`, separated by `;`. Positions are `initial`, `medial`, `final`. Sound ids are listed below. | `k:initial;t:final` |
| `syllables` | Number of syllables. Children set to age 4–5 only get words of up to two syllables. | `1` |
| `age_band` | `4-5` (suitable from 4) or `6-8` (older children only). | `4-5` |
| `category` | A topic, for variety in games. | `animals` |
| `image_file` | The picture. Currently an emoji; later a file name such as `W0001.png`. | `🚗` |
| `audio_file` | The recording's file name, once recorded. | `W0001.m4a` |
| `sentence_ids` | For a word, the id of a sentence that uses it (for sentence level). | `S0001` |
| `accent_flag` | A note when the word may sound different in some UK accents. Adults can hide flagged words. | `final t may be a glottal stop` |
| `status` | `draft`, `approved` or `retired`. Only approved rows go into a release. Retire a row instead of deleting it. | `draft` |
| `reviewer` | For approved rows: the reviewer's initials and the date. | `AB 2026-12-01` |

Sound ids: `k`, `g`, `t`, `d`, `f`, `s`, `sh`, `ch`, `j`, `l`, `r`, `th`, `sclusters` (sp, st, sn, …) for launch, and `p`, `b`, `m`, `n`, `ng`, `h`, `w`, `y`, `v`, `z`, `dh` (as in "feather") for later.

The other clusters and the vowels are found automatically. The checker reads each word's IPA and adds the cluster
families `lclusters`, `rclusters`, `s3clusters` and `finalclusters`, and the word's first full vowel (plus its last sound
when the word ends in a vowel): `ee`, `i`, `e`, `a`, `u`, `ar`, `o`, `or`, `oo`, `oo_short`, `er`, `ay`, `igh`, `oy`,
`ow`, `oa`, `air`, `ear`. So `targets` lists consonant sounds and `sclusters` as before, and nothing else. Each cluster
family and vowel, with its label and the places in a word it can take, is set in `content/config.json`.

## Rules the checker enforces

The checker (`tools/validate_content.py`) refuses the file if:

- a required column is empty, an id is used twice, or the header row has changed;
- a `targets` entry uses an unknown sound, or a position that sound can't have in UK English (for example `r` at the end of a word);
- the `targets` don't match the IPA (for example the IPA has no /k/ but the target says `k:initial`);
- the article isn't one of `a`, `an`, `some`, `none`;
- a sentence named in `sentence_ids` doesn't exist or doesn't contain the word;
- a row is `approved` without a reviewer, or (in release mode) a row is still `draft`.

It warns, without refusing, when the syllable count looks wrong, a recording name is missing, a word has an accent flag, or a sound and position has fewer than 15 words (the launch minimum) or fewer than 5 (the app will tell adults the list is short).

## Checking your changes

On a computer with Python 3 (already installed on Macs and most Linux machines), from the project folder:

```sh
python3 tools/validate_content.py
```

It prints either `OK: … items` or a list of errors, and writes a full report to `content/build/validation-report.md`. Fix any errors and run it again. When it says OK, the new content pack has been copied into both apps.

For a release, run it with `--release`. That only succeeds when every row is approved or retired.

## Reviewing words (the therapist's sign-off)

1. Sort the spreadsheet by `targets` so each sound and position is together.
2. For each row, check the word is familiar to young children in the UK, the picture is unambiguous, the IPA and targets are right, and the sentence (if any) is natural.
3. If it's good, set `status` to `approved` and put your initials and the date in `reviewer`. If it should never be used, set `retired`. If it needs changes, edit it and leave it as `draft` until it's right.
4. Run the checker. Send the spreadsheet and the report to the developer.

## Good words for young children

- Picturable nouns the child is likely to know (animals, food, toys, things at home).
- The target sound clearly in the chosen position, and ideally no other difficult sounds. Adults can also leave out words that contain sounds a child can't say yet.
- One or two syllables for 4–5 year olds.
- Avoid words that differ a lot between UK accents, or flag them in `accent_flag`.
- Avoid anything frightening, rude when mispronounced, or brand names.

## Pictures, recordings and sound effects

Everything lives in `content/assets` and is copied into both apps at build time (nothing is duplicated in the app folders).

- `python3 tools/gen_images.py words` draws any word that has no picture yet. `--ids W0001,W0002 --force` redraws chosen ones. To steer a picture, add the word to `content/image_prompts.json`.
- `python3 tools/gen_images.py extra` draws avatars, stickers, game art and backgrounds listed in `content/extra_images.json`.
- `python3 tools/gen_audio.py` records any word, sentence or instruction that has no clip yet, checks each clip by transcribing it, and updates `content/assets/audio/manifest.json`. The speech models allow about 100 requests a day on the first paid tier, so a full run can take two days.
- `python3 tools/gen_sfx.py` rebuilds the sound effects.
- Set `GEMINI_API_KEY` in your shell first. Then run `python3 tools/validate_content.py` so the content pack points at the new files.

## New words check lists

`content/check_words.csv` holds the words for the new words check, a short check scored by an adult with words the child never practises in the app. Columns: `check_id` (C0001, C0002 and so on; never reuse one), `text`, `ipa`, `targets` (the lists the word belongs to, for example `k:initial`), `image_file` (an emoji for now, or a picture named after the id, such as `C0001.webp` in `content/assets/images`), `status` (`placeholder`, `approved` or `retired`), `reviewer` and `notes`.

- Aim for 10 words per sound and position. The check is only offered for a list with at least 5 words.
- A check word must never be a practice word, appear in a practice sentence, carrier phrase, describing word, action word, sound card example or Silly Sentences card. The content check refuses the file if it does.
- Every target in `targets` must match the transcription in the same way as the word bank.
- A release pack refuses `placeholder` rows, so each list needs the SLT lead's approval before release.

## Coaching cards

`content/coaching_cards.csv` holds the help cards grown-ups see in a game (the Help button on their scoring buttons) and under Settings, Help for adults. Columns: `sound_id` (a sound id from the list above, or `default`), `how_made`, `cue_1`, `cue_2`, `cue_3`, `respond` (what to do when a word doesn't sound right yet), `scoring` (when to press Correct, With help or Not yet), `status` (`placeholder`, `approved` or `retired`), `reviewer` and `notes`.

- The `default` row is used for any part a sound leaves blank, and is the whole card for a sound with no row of its own. Every sound row currently leaves `respond` and `scoring` blank, so those two come from the default row; fill them in for a sound that needs its own wording.
- Each sound row needs `how_made` and at least two cues. Keep each part under 400 characters and each cue under 140, so a card can be read mid-game.
- Use "practice" wording only: describe how to help, never whether a child has a difficulty.
- The side-view mouth picture for each sound goes in `content/assets/images/mouth_<sound_id>.webp` (for example `mouth_k.webp`), square, on a white or clear background. Until it is there the card shows an empty frame saying the picture is coming. The content report lists which pictures are still to be supplied.
- A release pack refuses `placeholder` rows, so each card needs the SLT lead's approval (status `approved`, reviewer's initials and date) before release. Until then the app marks the card "Draft wording".

## Away from the screen

`content/away_activities.json` holds the rooms used for word hunts and the daily routines used for routine cards. Words always come from each child's own word list; this file only says which words suit which room or routine.

- A word fits a room or routine when its word bank `category` is under `categories`, or the word itself is under `include`, and it is not under `exclude`. For example the garden takes the `nature` category plus "spade" and "swing", but leaves out "volcano".
- Each routine has 2 or 3 `sentences` for the grown-up to say. Put `{word}` where the word goes, `{a word}` to add "a", "an" or "some" in front (from the word bank's `article` column), and `{A word}` for the same at the start of a sentence. Every sentence needs one of these.
- Room `name` is used inside the hunt sentence ("Find 5 things in the **kitchen**…"), so keep it lower case.
- A release pack refuses `"status": "placeholder"`, so once the SLT lead has approved the wording set it to `approved` and fill in `reviewer`.

## No therapist yet

`content/no_therapist.json` holds the "No therapist yet" path. When it is switched on, adding a child asks "Has a speech and language therapist given you targets?". Yes leads to a setup code or choosing the sounds as before; Not yet leads to a short guide that explains the app, lets the grown-up pick one sound they've noticed the child finds hard, and starts gently.

- `enabled` is `false` until the path should be offered. With `false`, adding a child works exactly as before.
- `question`, `yes`, `notYet`, `yesHelp`, `title`, `about` (a list of short paragraphs), `pick`, `pickHelp`, `summary` and `start` are the wording. Use `{name}` for the child's first name; `summary` can also use `{target}` ("/k/ at the start of words") and `{trials}` (words in each game).
- `notice` is shown on every screen of the guide. It must keep pointing to the local speech and language therapy service.
- `history` is the line added to the child's history.
- `gentle` is how the child starts: `level`, `position`, `promptMode` (`listen_and_copy` or `say_it_yourself`), `syllables` (word lengths 1 to 4), `trialsPerGame` (10 to 50, in fives) and `dailyGoal` (20 to 200).
- No wording may test, screen or compare a child's speech; the content check refuses words like "assess", "delay" or "normal".
- Placeholder wording can't be switched on in a release pack: once the SLT lead has approved it, set `status` to `approved` and fill in `reviewer`.

## Ready for the next step?

`content/next_step.json` controls the card on the grown-ups' home screen that suggests a child may be ready to move a sound up a level. The grown-up always decides; the app never changes a level by itself.

- `rule` gives the starting values for every device: `threshold` (% Correct, With help does not count, 50 to 100), `sessions` (how many sessions in a row, 1 to 10) and `minTrials` (scored turns a session needs to count, 1 to 100). A grown-up can change these on a device in Settings.
- `nextLevel` says which level to suggest after each level, using `isolation`, `words`, `two_word`, `carrier` and `sentence`. Each must move to a later level. Leave a level out and it never gets a card.
- `levelNames` is how each level is written on the card ("single words", "carrier phrases"…).
- `card` is the message. Use `{name}` (the child's name), `{level}` (current level), `{next}` (next level), `{sound}` ("/k/ at the start of words"), `{threshold}` (the %) and `{lastSessions}` ("last 3 sessions" or "last session"). The first four must be used. Words such as "passed", "failed" or "assessment" are refused.
- `move`, `notYet` and `later` are the three buttons; `move` must use `{next}`.
- A release pack refuses `"status": "placeholder"`, so once the SLT lead has approved the wording set it to `approved` and fill in `reviewer`.
