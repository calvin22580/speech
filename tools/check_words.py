"""
New words check lists (Update Brief 4, 1.2): words with each target sound that the child never practises in the app.

Read from content/check_words.csv by tools/validate_content.py, which calls `check(...)`. The rules:

- Each row is one word. `targets` says which lists it belongs to (sound:position, separated by ";"). Every list it is
  in must match the transcription, using the same rules as the word bank.
- A check word must never appear anywhere in practice: not as a word bank word, not inside a practice sentence,
  carrier phrase, describing or action word, sound example or Silly Sentences ready-made card.
- Rows are "placeholder" until the speech and language therapy lead supplies the real lists, then "approved" (with the
  reviewer's initials and date) or "retired". A release pack refuses placeholder rows.
- Each list should have 10 words. The app offers the check only for lists with at least MIN_WORDS words.
"""
import csv
import os
import re

COLUMNS = ['check_id', 'text', 'ipa', 'targets', 'image_file', 'status', 'reviewer', 'notes']
WORDS_PER_LIST = 10
MIN_WORDS = 5  # the app's NewWordsCheck.MIN_WORDS: fewer than this and the check is not offered

# Silly Sentences' ready-made cards live in the game code (both apps, kept the same).
SILLY_SOURCES = [
    ('android', 'app', 'src', 'main', 'kotlin', 'com', 'example', 'speechpractice', 'games', 'MoreGames.kt'),
    ('ios', 'SpeechPractice', 'Games', 'MoreGames.swift'),
]
STOP = {'a', 'an', 'the', 'my', 'is', 'on', 'in', 'at', 'under', 'i', 'it', 's', 've', 'got', 'can', 'see', 'this', 'there',
        'here', 'have', 'want', 'look'}


def words_in(text):
    return [w for w in re.split(r"[^a-z\-]+", text.lower().replace('’', "'").replace("'", ' ')) if w]


def reserved_phrases(root, config, wordbank_rows):
    """Every piece of practice text, lower case, for checking that no check word appears in practice."""
    phrases = set()
    for r in wordbank_rows:
        phrases.add(r['text'].strip().lower())
    for key in ('describingWords', 'actionWords'):
        for d in config.get(key, []):
            phrases.add(d['text'].lower())
    for w in config.get('pluralWords', []):
        phrases.add(w.lower())
    for s in config.get('sounds', []):
        if ' as in ' in s['label']:
            phrases.add(s['label'].split(' as in ')[-1].strip().strip('”"').lower())
    for parts in SILLY_SOURCES:
        path = os.path.join(root, *parts)
        if os.path.exists(path):
            for t in re.findall(r'"([^"]+)"\s*(?:to|,)\s*"ss_', open(path, encoding='utf-8').read()):
                phrases.add(t.lower())
    return phrases


def reserved_texts(root, config, wordbank_rows):
    """Practice text that can contain a check word inside it: sentences, carrier phrases and multi-word cards."""
    texts = [r['text'].lower() for r in wordbank_rows]
    texts += [s['text'].replace('___', ' ').lower() for s in config.get('carrierStems', [])]
    texts += list(reserved_phrases(root, config, wordbank_rows))
    return texts


def contains_phrase(text, phrase):
    return re.search(r'(?<![a-z])' + re.escape(phrase) + r'(?![a-z])', text) is not None


def check(root, config, wordbank_rows, derive_targets, parse_targets, picture, release, errors, warnings):
    """Validates content/check_words.csv. Returns (pack entries, report lines)."""
    path = os.path.join(root, 'content', 'check_words.csv')
    if not os.path.exists(path):
        warnings.append('content/check_words.csv is missing: the new words check will not be offered')
        return [], []
    with open(path, encoding='utf-8', newline='') as f:
        reader = csv.DictReader(f)
        if reader.fieldnames != COLUMNS:
            errors.append(f'check_words.csv: header row must be exactly: {",".join(COLUMNS)}')
            return [], []
        rows = list(reader)

    valid_positions = {s['id']: set(s['positions']) for s in config['sounds']}
    texts = reserved_texts(root, config, wordbank_rows)
    seen_ids, seen_text = set(), set()
    entries = []
    for line_no, r in enumerate(rows, start=2):
        cid = r['check_id'].strip()
        where = f'check_words.csv line {line_no} ({cid or "no id"})'
        text = r['text'].strip()
        for col in ('check_id', 'text', 'ipa', 'targets', 'image_file', 'status'):
            if not r[col].strip():
                errors.append(f'{where}: {col} is required')
        if not re.fullmatch(r'C\d{4}', cid):
            errors.append(f'{where}: check_id must be C followed by four digits')
        if cid in seen_ids:
            errors.append(f'{where}: duplicate check_id')
        seen_ids.add(cid)
        if text.lower() in seen_text:
            errors.append(f'{where}: "{text}" is listed twice; put both lists in its targets instead')
        seen_text.add(text.lower())
        if r['status'] not in ('placeholder', 'approved', 'retired'):
            errors.append(f'{where}: status must be placeholder, approved or retired')
        if r['status'] == 'approved' and not r['reviewer'].strip():
            errors.append(f'{where}: approved check words need the reviewer\'s initials and date')
        if release and r['status'] == 'placeholder':
            errors.append(f'{where}: placeholder check word cannot ship in a release pack')
        try:
            derived = set(derive_targets(r['ipa']))
        except ValueError as e:
            errors.append(f'{where}: {e} in "{r["ipa"]}"')
            continue
        listed = parse_targets(r['targets'])
        for snd, pos in listed:
            if snd not in valid_positions:
                errors.append(f'{where}: unknown sound "{snd}"')
            elif pos not in valid_positions[snd]:
                errors.append(f'{where}: {snd} does not occur in the {pos} position in UK English')
            elif (snd, pos) not in derived:
                errors.append(f'{where}: "{text}" does not have {snd} in the {pos} position (transcription gives {sorted(derived)})')
        low = text.lower()
        clash = next((t for t in texts if contains_phrase(t, low)), None)
        if clash is not None:
            errors.append(f'{where}: "{text}" is used in practice ("{clash}"); check words must never be practised')
        if r['status'] == 'retired':
            continue
        if release and r['status'] != 'approved':
            continue
        entries.append({
            'id': cid, 'text': text, 'targets': [f'{a}:{b}' for a, b in listed],
            'image': picture(cid, r['image_file'].strip()), 'status': r['status'],
        })

    counts = {}
    for e in entries:
        for t in e['targets']:
            counts[t] = counts.get(t, 0) + 1
    lines = ['## New words check lists', '', '| Sound | Position | Check words |', '|---|---|---|']
    for s in config['sounds']:
        if s['phase'] != 'P1':
            continue
        for pos in s['positions']:
            n = counts.get(f'{s["id"]}:{pos}', 0)
            lines.append(f'| {s["label"]} | {pos} | {n} |')
            if n < MIN_WORDS:
                warnings.append(f'check words {s["id"]} {pos}: {n} (the check is offered from {MIN_WORDS}; the brief asks for {WORDS_PER_LIST})')
            elif n < WORDS_PER_LIST:
                warnings.append(f'check words {s["id"]} {pos}: {n} of {WORDS_PER_LIST}')
    lines.append('')
    return entries, lines
