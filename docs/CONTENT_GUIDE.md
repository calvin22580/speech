# Content guide (for non-developers)

This guide is for whoever looks after the words, pictures and sentences in Speech Practice, such as a speech and language therapist or a content editor. You don't need to write code. You need a spreadsheet program and, to check your changes, either Python on a computer or a developer who can run one command for you.

## Where the content lives

| File | What's in it |
|---|---|
| `content/wordbank.csv` | Every word and sentence, one per row. Open it in Excel, Numbers, LibreOffice or Google Sheets. |
| `content/config.json` | The list of sounds, the sound cards, carrier phrases ("I can see a ___"), describing words, avatars and stickers. Changes here are rarer; a developer can help. |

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
