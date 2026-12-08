#!/usr/bin/env python3
"""Content validation tool (spec 9.6 / TEC-19).

Reads the word-bank spreadsheet (content/wordbank.csv, Appendix C columns) and
content/config.json, checks every row, writes a report, and — only when there are no
errors — exports a versioned content pack that both apps ship:

    content/build/content-pack.en-GB.json
    android/app/src/main/assets/content-pack.en-GB.json
    ios/SpeechPractice/Resources/content-pack.en-GB.json

Usage:  python3 tools/validate_content.py [--release]

--release refuses any item that is not SLT-approved (only "approved" items may ship).
Without it, draft items are included and flagged, for development builds.

Exit code 0 = pack written, 1 = validation errors (no pack written).
"""
import csv
import hashlib
import json
import os
import shutil
import sys
from collections import Counter, defaultdict

import check_words
import away_activities
import coaching_cards
import next_step
import themes
import world
import listen_first
import busy_scenes
import adult_text
import no_therapist

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CSV_PATH = os.path.join(ROOT, 'content', 'wordbank.csv')
CONFIG_PATH = os.path.join(ROOT, 'content', 'config.json')
BUILD_DIR = os.path.join(ROOT, 'content', 'build')
COPY_TO = [
    os.path.join(ROOT, 'android', 'app', 'src', 'main', 'assets'),
    os.path.join(ROOT, 'ios', 'SpeechPractice', 'Resources'),
]

COLUMNS = ['item_id', 'type', 'text', 'article', 'ipa', 'targets', 'syllables', 'age_band', 'category',
           'image_file', 'audio_file', 'sentence_ids', 'accent_flag', 'status', 'reviewer']
IPA_TO_SOUND = {'tʃ': 'ch', 'dʒ': 'j', 'k': 'k', 'ɡ': 'g', 'g': 'g', 't': 't', 'd': 'd', 'f': 'f', 's': 's',
                'ʃ': 'sh', 'l': 'l', 'r': 'r', 'ɹ': 'r', 'θ': 'th', 'p': 'p', 'b': 'b', 'm': 'm', 'n': 'n',
                'ŋ': 'ng', 'h': 'h', 'w': 'w', 'j': 'y', 'v': 'v', 'z': 'z', 'ð': 'dh', 'ʒ': 'zh'}
VOWELS = set('aeiouæɑɒɔəɜɪʊʌɛɐː')
IGNORED = set('ˈˌ. ')
S_CLUSTER_SECONDS = set('ptkmnlw')
L_CLUSTER_FIRSTS = {'p', 'b', 'k', 'ɡ', 'g', 'f'}
R_CLUSTER_FIRSTS = {'p', 'b', 't', 'd', 'k', 'ɡ', 'g', 'f', 'θ', 'ʃ'}
# Vowels are read as whole sounds, longest first: "aɪə" (fire), then two-symbol vowels, then single symbols.
VOWEL_TOKENS = ['aɪə', 'aʊə', 'iː', 'ɑː', 'ɔː', 'uː', 'ɜː', 'eɪ', 'aɪ', 'ɔɪ', 'aʊ', 'əʊ', 'eə', 'ɪə', 'ʊə', 'uə']
# The vowel sound each spelling stands for. Schwa (ə) and the rare "ʊə" are never practice targets.
VOWEL_ID = {'iː': 'ee', 'i': 'ee', 'ɪ': 'i', 'e': 'e', 'ɛ': 'e', 'æ': 'a', 'a': 'a', 'ʌ': 'u', 'ɐ': 'u', 'ɑː': 'ar', 'ɑ': 'ar',
            'ɒ': 'o', 'ɔː': 'or', 'ɔ': 'or', 'uː': 'oo', 'u': 'oo', 'ʊ': 'oo_short', 'ɜː': 'er', 'ɜ': 'er', 'eɪ': 'ay',
            'aɪ': 'igh', 'aɪə': 'igh', 'ɔɪ': 'oy', 'aʊ': 'ow', 'aʊə': 'ow', 'əʊ': 'oa', 'eə': 'air', 'ɪə': 'ear'}
MIN_WORDS_PER_LIST = 15  # spec 9.2: 15 minimum at launch


def segment(ipa):
    """The word as a list of (is_consonant, symbol). A vowel sound is one entry, however many symbols it takes."""
    out, i = [], 0
    while i < len(ipa):
        two = ipa[i:i + 2]
        if two in ('tʃ', 'dʒ'):
            out.append((True, two)); i += 2; continue
        c = ipa[i]
        if c in IGNORED:
            i += 1
        elif c in IPA_TO_SOUND:
            out.append((True, c)); i += 1
        elif c in VOWELS:
            tok = next((t for t in VOWEL_TOKENS if ipa.startswith(t, i)), c)
            out.append((False, tok)); i += len(tok)
        else:
            raise ValueError(f'unknown IPA symbol "{c}"')
    return out


def derive_targets(ipa, extras=True):
    """Singleton consonant positions plus initial s-clusters; with extras, also the other cluster groups and vowels.
    Mirrors ContentPack code in both apps."""
    s = segment(ipa)
    n = len(s)
    ic = 0
    while ic < n and s[ic][0]:
        ic += 1
    fc = 0
    while fc < n and s[n - 1 - fc][0]:
        fc += 1
    out = []
    onset = [sym for _, sym in s[:ic]]

    def add(t):
        if t not in out:
            out.append(t)
    if ic == 1:
        add((IPA_TO_SOUND[s[0][1]], 'initial'))
    if ic == 2 and onset[0] == 's' and onset[1] in S_CLUSTER_SECONDS:
        add(('sclusters', 'initial'))
    if fc == 1 and n > 1:
        add((IPA_TO_SOUND[s[-1][1]], 'final'))
    for i in range(ic, n - fc):
        if s[i][0]:
            add((IPA_TO_SOUND[s[i][1]], 'medial'))
    if not extras:
        return out
    if ic == 2 and onset[1] == 'l' and onset[0] in L_CLUSTER_FIRSTS:
        add(('lclusters', 'initial'))
    if ic == 2 and onset[1] in ('r', 'ɹ') and onset[0] in R_CLUSTER_FIRSTS:
        add(('rclusters', 'initial'))
    if ic == 3 and onset[0] == 's' and onset[1] in ('p', 't', 'k') and onset[2] in ('l', 'r', 'ɹ', 'w', 'j'):
        add(('s3clusters', 'initial'))
    if fc >= 2 and n > fc:
        add(('finalclusters', 'final'))
    # Vowels: the first full vowel in the word, and the last sound too when the word ends in a full vowel.
    first = next((i for i in range(n) if not s[i][0] and VOWEL_ID.get(s[i][1])), None)
    if first is not None:
        add((VOWEL_ID[s[first][1]], 'initial' if first == 0 else 'final' if first == n - 1 else 'medial'))
    if n > 0 and not s[-1][0] and VOWEL_ID.get(s[-1][1]) and first != n - 1:
        add((VOWEL_ID[s[-1][1]], 'final'))
    return out


def sounds_present(ipa):
    """Every sound in the word (consonants, cluster groups and vowels), so a word list can leave out words with a sound."""
    out = {IPA_TO_SOUND[sym] for cons, sym in segment(ipa) if cons}
    out |= {VOWEL_ID[sym] for cons, sym in segment(ipa) if not cons and VOWEL_ID.get(sym)}
    for sound, _ in derive_targets(ipa):
        if sound.endswith('clusters'):
            out.add(sound)
    return sorted(out)


def syllables(ipa):
    n, prev = 0, False
    for c in ipa:
        v = c in VOWELS
        if v and not prev:
            n += 1
        prev = v
    return max(n, 1)


def parse_targets(s):
    out = []
    for part in filter(None, (p.strip() for p in s.split(';'))):
        sound, _, pos = part.partition(':')
        out.append((sound, pos))
    return out


ASSETS = os.path.join(ROOT, 'content', 'assets')


def picture(name, fallback):
    """'img:<name>' when content/assets/images/<name>.webp exists, otherwise the placeholder (an emoji)."""
    return 'img:' + name if os.path.exists(os.path.join(ASSETS, 'images', name + '.webp')) else fallback


def write_art_map():
    """content/assets/art.json: emoji -> picture file, for avatars, stickers and wearable items (the apps keep the emoji as the id)."""
    path = os.path.join(ROOT, 'content', 'extra_images.json')
    art = {}
    if os.path.exists(path):
        for name, spec in json.load(open(path, encoding='utf-8')).items():
            if spec.get('emoji') and os.path.exists(os.path.join(ASSETS, 'images', name + '.webp')):
                art.setdefault(spec['emoji'], name)
    os.makedirs(ASSETS, exist_ok=True)
    with open(os.path.join(ASSETS, 'art.json'), 'w', encoding='utf-8') as f:
        json.dump(art, f, ensure_ascii=False, indent=0, sort_keys=True)


def main(argv):
    release = '--release' in argv
    errors, warnings = [], []
    config = json.load(open(CONFIG_PATH, encoding='utf-8'))
    sound_ids = {s['id'] for s in config['sounds']}
    valid_positions = {s['id']: set(s['positions']) for s in config['sounds']}

    with open(CSV_PATH, encoding='utf-8', newline='') as f:
        reader = csv.DictReader(f)
        if reader.fieldnames != COLUMNS:
            errors.append(f'Header row must be exactly: {",".join(COLUMNS)}')
            rows = []
        else:
            rows = list(reader)

    seen_ids = set()
    by_id = {}
    for line_no, r in enumerate(rows, start=2):
        rid = r['item_id'].strip()
        where = f'line {line_no} ({rid or "no id"})'
        for col in ('item_id', 'type', 'text', 'status'):
            if not r[col].strip():
                errors.append(f'{where}: {col} is required')
        if rid in seen_ids:
            errors.append(f'{where}: duplicate item_id')
        seen_ids.add(rid)
        by_id[rid] = r
        if r['type'] not in ('word', 'sentence', 'sound_card', 'describing_word', 'carrier_stem'):
            errors.append(f'{where}: unknown type "{r["type"]}"')
        if r['status'] not in ('draft', 'approved', 'retired'):
            errors.append(f'{where}: status must be draft, approved or retired')
        if r['status'] == 'approved' and not r['reviewer'].strip():
            errors.append(f'{where}: approved items need the reviewer\'s initials and date')
        if release and r['status'] == 'draft':
            errors.append(f'{where}: draft item cannot ship in a release pack')
        if r['age_band'] and r['age_band'] not in ('4-5', '6-8'):
            errors.append(f'{where}: age_band must be 4-5 or 6-8')
        if not r['image_file'].strip():
            errors.append(f'{where}: missing picture (image_file)')
        if not r['audio_file'].strip():
            warnings.append(f'{where}: missing audio file name')
        for snd, pos in parse_targets(r['targets']):
            if snd not in sound_ids:
                errors.append(f'{where}: unknown sound "{snd}" in targets')
            elif pos not in valid_positions[snd]:
                errors.append(f'{where}: {snd} does not occur in the {pos} position in UK English')
        if r['type'] == 'word':
            if r['article'] not in ('a', 'an', 'some', 'none'):
                errors.append(f'{where}: article must be a, an, some or none')
            try:
                derived = derive_targets(r['ipa'])
            except ValueError as e:
                errors.append(f'{where}: {e} in "{r["ipa"]}"')
                continue
            if not r['ipa'].strip():
                errors.append(f'{where}: ipa is required for words')
            for snd, _ in derived:
                if snd not in sound_ids:
                    errors.append(f'{where}: the transcription gives sound "{snd}", which is not in config.json')
            # The spreadsheet lists the single consonants and s-clusters. Vowels and the other cluster groups are worked
            # out from the transcription; they may be listed too, as long as they are right.
            listed = set(parse_targets(r['targets']))
            core = set(derive_targets(r['ipa'], extras=False))
            if not core <= listed or not listed <= set(derived):
                missing = core - listed
                extra = listed - set(derived)
                errors.append(f'{where}: targets do not match the transcription'
                              + (f'; missing {sorted(missing)}' if missing else '')
                              + (f'; not in transcription {sorted(extra)}' if extra else ''))
            if r['syllables'] and int(r['syllables']) != syllables(r['ipa']):
                warnings.append(f'{where}: syllables says {r["syllables"]}, transcription suggests {syllables(r["ipa"])}')
            if r['article'] in ('a', 'an'):
                starts_vowel = segment(r['ipa'])[0][0] is False
                if (r['article'] == 'an') != starts_vowel:
                    warnings.append(f'{where}: check article "{r["article"]}" for "{r["text"]}"')
            if r['accent_flag']:
                warnings.append(f'{where}: accent flag — {r["accent_flag"]} (adults can hide it)')

    # Sentence links
    for rid, r in by_id.items():
        for sid in filter(None, r['sentence_ids'].split(';')):
            s = by_id.get(sid.strip())
            if not s:
                errors.append(f'{rid}: sentence {sid} does not exist')
            elif r['text'].lower() not in s['text'].lower():
                errors.append(f'{rid}: sentence {sid} does not contain "{r["text"]}"')

    # Coverage
    shipping = [r for r in rows if r['type'] == 'word' and r['status'] != 'retired'
                and (r['status'] == 'approved' or not release)]
    coverage = Counter()
    for r in shipping:
        for t in derive_targets(r['ipa']):
            coverage[t] += 1
    coverage_lines = []
    for s in config['sounds']:
        if s['phase'] != 'P1':
            continue
        for pos in s['positions']:
            n = coverage[(s['id'], pos)]
            coverage_lines.append(f'| {s["label"]} | {pos} | {n} |')
            if n < MIN_WORDS_PER_LIST:
                warnings.append(f'{s["id"]} {pos}: {n} words (launch minimum is {MIN_WORDS_PER_LIST})')
            if n < 5:
                warnings.append(f'{s["id"]} {pos}: fewer than 5 words — the app will warn adults (ENG-09)')

    # New words check lists (content/check_words.csv): never practised, kept apart from the word bank.
    check_entries, check_lines = check_words.check(ROOT, config, rows, derive_targets, parse_targets, picture, release, errors, warnings)
    # Coaching cards for grown-ups (content/coaching_cards.csv).
    coaching_entries, coaching_lines = coaching_cards.check(ROOT, config, picture, release, errors, warnings)
    # Away from the screen activities (content/away_activities.json).
    away_entry, away_lines = away_activities.check(ROOT, rows, release, errors, warnings)
    # Ready for the next step? hints (content/next_step.json).
    next_entry, next_lines = next_step.check(ROOT, release, errors, warnings)
    # Favourite themes (content/themes.json).
    themes_entry, themes_lines = themes.check(ROOT, rows, config, release, errors, warnings)
    # A world that changes: seasonal pictures and weekly visitors (content/world.json).
    world_entry, world_lines = world.check(ROOT, errors, warnings)
    # Listen first word lists (content/listen_first.csv).
    listen_entries, listen_lines = listen_first.check(ROOT, config, rows, derive_targets, release, errors, warnings)
    # Busy picture scenes (content/busy_scenes.json, drawn by tools/busy_scenes.py).
    busy_entries, busy_lines = busy_scenes.check(ROOT, errors, warnings)
    # Grown-ups' screens in other languages (content/adult_languages.json and content/adult_text.csv).
    language_entries, language_lines = adult_text.check(ROOT, release, errors, warnings)
    # The "No therapist yet" path, built switched off (content/no_therapist.json).
    no_therapist_entry, no_therapist_lines = no_therapist.check(ROOT, release, errors, warnings)

    status = Counter(r['status'] for r in rows)
    os.makedirs(BUILD_DIR, exist_ok=True)
    report = [
        '# Content validation report', '',
        f'Mode: {"release" if release else "development (draft items included)"}', '',
        f'Rows: {len(rows)} · words: {sum(1 for r in rows if r["type"] == "word")} · '
        f'statuses: {dict(status)}', '',
        f'## Errors ({len(errors)})', *[f'- {e}' for e in errors], '',
        f'## Warnings ({len(warnings)})', *[f'- {w}' for w in warnings], '',
        '## Words per sound and position', '', '| Sound | Position | Words |', '|---|---|---|', *coverage_lines, '',
        *check_lines,
        *coaching_lines,
        *away_lines,
        *next_lines,
        *themes_lines,
        *world_lines,
        *listen_lines,
        *busy_lines,
        *language_lines,
        *no_therapist_lines,
    ]
    with open(os.path.join(BUILD_DIR, 'validation-report.md'), 'w', encoding='utf-8') as f:
        f.write('\n'.join(report))

    if errors:
        print(f'{len(errors)} error(s); no content pack written. See content/build/validation-report.md')
        for e in errors[:30]:
            print('  -', e)
        return 1

    plural_words = set(config.get('pluralWords', []))
    items = []
    for r in rows:
        if r['type'] != 'word' or (release and r['status'] != 'approved'):
            continue
        sentence = None
        for sid in filter(None, r['sentence_ids'].split(';')):
            s = by_id[sid.strip()]
            if s['status'] != 'retired' and (s['status'] == 'approved' or not release):
                sentence = s['text']
                break
        items.append({
            'id': r['item_id'], 'text': r['text'], 'article': r['article'], 'ipa': r['ipa'],
            'targets': [f'{a}:{b}' for a, b in derive_targets(r['ipa'])],
            'sounds': sounds_present(r['ipa']), 'syllables': syllables(r['ipa']),
            'ageBand': r['age_band'] or ('4-5' if syllables(r['ipa']) <= 2 else '6-8'),
            'category': r['category'], 'image': picture(r['item_id'], r['image_file']), 'sentence': sentence,
            'accentFlag': r['accent_flag'] or None, 'status': r['status'],
            'plural': r['text'] in plural_words,
        })
    # Sound cue cards and the example word for each sound use their drawn pictures when they exist.
    by_text = {i['text']: i['image'] for i in items}
    sounds = json.loads(json.dumps(config['sounds']))
    for snd in sounds:
        example = snd['label'].split(' as in ')[-1].strip() if ' as in ' in snd['label'] else None
        if example and by_text.get(example, '').startswith('img:'):
            snd['emoji'] = by_text[example]
        elif example:
            # Example words that are not practice words have their own picture (content/extra_images.json, "ex_<word>").
            snd['emoji'] = picture('ex_' + example.replace('-', '').replace(' ', '_'), snd['emoji'])
        if snd.get('card'):
            snd['card']['emoji'] = picture('cue_' + snd['id'], snd['card']['emoji'])
    write_art_map()
    body = json.dumps(items, ensure_ascii=False, sort_keys=True)
    pack = {
        'schema': 1,
        'id': f'core-{config["locale"]}',
        'locale': config['locale'],
        'version': config['version'],
        'checksum': hashlib.sha256(body.encode('utf-8')).hexdigest(),
        'release': release,
        'sounds': sounds,
        'carrierStems': config['carrierStems'],
        'describingWords': config['describingWords'],
        'actionWords': config.get('actionWords', []),
        'soundPairs': config.get('soundPairs', []),
        'avatars': config['avatars'],
        'stickerPacks': config['stickerPacks'],
        'goalStickers': config['goalStickers'],
        'avatarItems': config['avatarItems'],
        'items': items,
        'checkWords': check_entries,
        'coachingCards': coaching_entries,
        'away': away_entry,
        'nextStep': next_entry,
        'themes': themes_entry,
        'world': world_entry,
        'listenFirst': listen_entries,
        'busyScenes': busy_entries or [],
        'adultLanguages': language_entries,
        'noTherapist': no_therapist_entry,
    }
    name = f'content-pack.{config["locale"]}.json'
    out = os.path.join(BUILD_DIR, name)
    with open(out, 'w', encoding='utf-8') as f:
        json.dump(pack, f, ensure_ascii=False, indent=1)
    for d in COPY_TO:
        os.makedirs(d, exist_ok=True)
        shutil.copyfile(out, os.path.join(d, name))
    print(f'OK: {len(items)} items, {len(warnings)} warning(s). Wrote {os.path.relpath(out, ROOT)} and app copies.')
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
