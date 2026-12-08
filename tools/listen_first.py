"""
Listen first word lists (Update Brief 4, 2.8): before a game, the bird says 10 to 15 words with the target sound while
their pictures float past, and the child just listens.

Read from content/listen_first.csv by tools/validate_content.py, which calls `check(...)`. The rules:

- One row per sound and position. `words` lists 10 to 15 word bank words, separated by ";". Each must be a word bank
  word (so it has a picture and a recording) whose transcription has the sound in that position.
- Rows are "placeholder" until the speech and language therapy lead supplies the real lists, then "approved" (with the
  reviewer's initials and date) or "retired". A release pack refuses placeholder rows.
- A target with no list here uses its own practice words instead (the app's ListenFirst rule).
"""
import csv
import os

COLUMNS = ['sound', 'position', 'words', 'status', 'reviewer', 'notes']
MIN_WORDS = 10
MAX_WORDS = 15


def check(root, config, wordbank_rows, derive_targets, release, errors, warnings):
    """Validates content/listen_first.csv. Returns (pack entries, report lines)."""
    path = os.path.join(root, 'content', 'listen_first.csv')
    if not os.path.exists(path):
        warnings.append('content/listen_first.csv is missing: listen first uses each target\'s practice words')
        return [], []
    with open(path, encoding='utf-8', newline='') as f:
        reader = csv.DictReader(f)
        if reader.fieldnames != COLUMNS:
            errors.append(f'listen_first.csv: header row must be exactly: {",".join(COLUMNS)}')
            return [], []
        rows = list(reader)
    sounds = {s['id']: s for s in config['sounds']}
    by_text = {}
    for r in wordbank_rows:
        if r['type'] == 'word' and r['status'] != 'retired':
            by_text.setdefault(r['text'].strip().lower(), r)
    entries = []
    lines = ['## Listen first word lists', '', '| Sound | Position | Words | Status |', '|---|---|---|---|']
    seen = set()
    for n, row in enumerate(rows, start=2):
        where = f'listen_first.csv line {n}'
        sound, position, status = row['sound'].strip(), row['position'].strip(), row['status'].strip()
        if status not in ('placeholder', 'approved', 'retired'):
            errors.append(f'{where}: status must be placeholder, approved or retired')
            continue
        if status == 'retired':
            continue
        if status == 'approved' and not row['reviewer'].strip():
            errors.append(f'{where}: approved lists need the reviewer\'s initials and date')
        if release and status == 'placeholder':
            errors.append(f'{where}: placeholder lists cannot ship in a release pack')
        if sound not in sounds:
            errors.append(f'{where}: unknown sound {sound}')
            continue
        if position not in sounds[sound].get('positions', []):
            errors.append(f'{where}: /{sound}/ is not practised in position {position}')
            continue
        if (sound, position) in seen:
            errors.append(f'{where}: a second list for {sound} {position}')
        seen.add((sound, position))
        words = [w.strip() for w in row['words'].split(';') if w.strip()]
        if not MIN_WORDS <= len(words) <= MAX_WORDS:
            errors.append(f'{where}: needs {MIN_WORDS} to {MAX_WORDS} words (has {len(words)})')
        ids = []
        for w in words:
            r = by_text.get(w.lower())
            if r is None:
                errors.append(f'{where}: "{w}" is not a word in the word bank')
                continue
            if (sound, position) not in set(derive_targets(r['ipa'])):
                errors.append(f'{where}: "{w}" does not have /{sound}/ in position {position}')
                continue
            if release and r['status'] != 'approved':
                errors.append(f'{where}: "{w}" is not approved in the word bank')
                continue
            if r['item_id'] in ids:
                errors.append(f'{where}: "{w}" is listed twice')
                continue
            ids.append(r['item_id'])
        entries.append({'sound': sound, 'position': position, 'items': ids, 'status': status})
        lines.append(f'| {sound} | {position} | {", ".join(words)} | {status} |')
    lines.append('')
    return entries, lines
