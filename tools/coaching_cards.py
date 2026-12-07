"""
Coaching cards for grown-ups (Update Brief 4, 1.3): how each sound is made, cues to try, how to respond when a word
doesn't sound right yet, and when to press "With help" rather than "Correct".

Read from content/coaching_cards.csv by tools/validate_content.py, which calls `check(...)`. The rules:

- One row per sound (`sound_id` from content/config.json), plus one row called `default`.
- The `default` row fills any part a sound's row leaves blank, and is the whole card for a sound with no row of its own
  (for example a sound added later). So the default row must have every part filled in.
- A sound's row needs `how_made` and at least two cues. `respond` and `scoring` may be left blank to use the default.
- The side-view mouth picture for a sound is `content/assets/images/mouth_<sound_id>.webp`. Until it is supplied the
  app shows an empty frame saying the picture is coming.
- Rows are "placeholder" until the speech and language therapy lead approves the wording, then "approved" (with the
  reviewer's initials and date) or "retired". A release pack refuses placeholder rows.
"""
import csv
import os

COLUMNS = ['sound_id', 'how_made', 'cue_1', 'cue_2', 'cue_3', 'respond', 'scoring', 'status', 'reviewer', 'notes']
DEFAULT = 'default'
MAX_PART = 400  # characters in one part, so a card stays short enough to read mid-game
MAX_CUE = 140


def check(root, config, picture, release, errors, warnings):
    """Validates content/coaching_cards.csv. Returns (pack entries, report lines)."""
    path = os.path.join(root, 'content', 'coaching_cards.csv')
    if not os.path.exists(path):
        warnings.append('content/coaching_cards.csv is missing: no coaching cards will be shown')
        return [], []
    with open(path, encoding='utf-8', newline='') as f:
        reader = csv.DictReader(f)
        if reader.fieldnames != COLUMNS:
            errors.append(f'coaching_cards.csv: header row must be exactly: {",".join(COLUMNS)}')
            return [], []
        rows = list(reader)

    sounds = {s['id'] for s in config['sounds']}
    seen = set()
    entries = []
    for line_no, r in enumerate(rows, start=2):
        sid = r['sound_id'].strip()
        where = f'coaching_cards.csv line {line_no} ({sid or "no sound"})'
        if not sid:
            errors.append(f'{where}: sound_id is required')
            continue
        if sid != DEFAULT and sid not in sounds:
            errors.append(f'{where}: unknown sound "{sid}" (use a sound id from content/config.json, or "default")')
        if sid in seen:
            errors.append(f'{where}: this sound already has a card')
        seen.add(sid)
        status = r['status'].strip()
        if status not in ('placeholder', 'approved', 'retired'):
            errors.append(f'{where}: status must be placeholder, approved or retired')
        if status == 'approved' and not r['reviewer'].strip():
            errors.append(f'{where}: approved cards need the reviewer\'s initials and date')
        if release and status == 'placeholder':
            errors.append(f'{where}: placeholder card cannot ship in a release pack')
        cues = [r[c].strip() for c in ('cue_1', 'cue_2', 'cue_3') if r[c].strip()]
        needed = ['how_made', 'respond', 'scoring'] if sid == DEFAULT else ['how_made']
        for col in needed:
            if not r[col].strip():
                errors.append(f'{where}: {col} is required' + (' on the default card' if sid == DEFAULT else ''))
        if len(cues) < 2:
            errors.append(f'{where}: give at least two cues (cue_1 and cue_2)')
        for col in ('how_made', 'respond', 'scoring'):
            if len(r[col].strip()) > MAX_PART:
                errors.append(f'{where}: {col} is longer than {MAX_PART} characters; keep cards short enough to read mid-game')
        for c in cues:
            if len(c) > MAX_CUE:
                errors.append(f'{where}: the cue "{c[:30]}…" is longer than {MAX_CUE} characters')
        if status == 'retired' or (release and status != 'approved'):
            continue
        mouth = picture('mouth_' + sid, '') if sid != DEFAULT else ''
        entries.append({
            'sound': sid, 'howMade': r['how_made'].strip(), 'cues': cues, 'respond': r['respond'].strip(),
            'scoring': r['scoring'].strip(), 'mouth': mouth or None, 'status': status,
        })

    if not any(e['sound'] == DEFAULT for e in entries) and entries:
        errors.append('coaching_cards.csv: a "default" card is required')
    lines = ['## Coaching cards', '', '| Sound | Card | Mouth picture |', '|---|---|---|']
    have = {e['sound']: e for e in entries}
    for s in config['sounds']:
        e = have.get(s['id'])
        if s['phase'] == 'P1' and e is None:
            warnings.append(f'coaching card: {s["id"]} has no card of its own; the general card is shown')
        lines.append(f'| {s["label"]} | {e["status"] if e else "general card"} | '
                     f'{"yes" if e and e["mouth"] else "to be supplied (mouth_" + s["id"] + ".webp)"} |')
    lines.append('')
    return entries, lines
