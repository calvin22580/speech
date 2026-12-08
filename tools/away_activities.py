"""
Away from the screen activities (Update Brief 4, 2.2): rooms for word hunts and routines (bath time, car journeys,
mealtimes, bedtime stories) with sentences for the grown-up to say.

Read from content/away_activities.json by tools/validate_content.py, which calls `check(...)`. The rules:

- Each room and routine has an id, a name, an emoji and the words that fit it: word bank `categories`, plus single
  words under `include`, minus words under `exclude`. Categories must exist in the word bank.
- Each routine has two or three sentences, and each sentence must use the word: {word}, {a word} or {A word}.
- The file is "placeholder" until the SLT lead approves it, then "approved" (with reviewer). A release pack refuses
  placeholder wording.
"""
import json
import os

PLACES = ('{word}', '{a word}', '{A word}')


def check(root, rows, release, errors, warnings):
    """Validates content/away_activities.json. Returns (pack entry or None, report lines)."""
    path = os.path.join(root, 'content', 'away_activities.json')
    if not os.path.exists(path):
        warnings.append('content/away_activities.json is missing: no away from the screen activities')
        return None, []
    try:
        data = json.load(open(path, encoding='utf-8'))
    except ValueError as e:
        errors.append(f'away_activities.json: not valid JSON ({e})')
        return None, []
    status = data.get('status', '')
    if status not in ('placeholder', 'approved'):
        errors.append('away_activities.json: status must be placeholder or approved')
    if status == 'approved' and not str(data.get('reviewer', '')).strip():
        errors.append('away_activities.json: approved wording needs the reviewer\'s initials and date')
    if release and status == 'placeholder':
        errors.append('away_activities.json: placeholder wording cannot ship in a release pack')
    categories = {r['category'] for r in rows if r['type'] == 'word'}
    words = [r for r in rows if r['type'] == 'word' and r['status'] != 'retired']

    def match(where, spec):
        out = {}
        for key in ('categories', 'include', 'exclude'):
            v = spec.get(key, [])
            if not isinstance(v, list) or not all(isinstance(x, str) for x in v):
                errors.append(f'{where}: {key} must be a list of words')
                v = []
            out[key] = [x.strip() for x in v if x.strip()]
        for c in out['categories']:
            if c not in categories:
                errors.append(f'{where}: no word bank category called "{c}"')
        return out

    def fits(m, r):
        t = r['text'].strip().lower()
        return t not in {x.lower() for x in m['exclude']} and (r['category'] in m['categories'] or t in {x.lower() for x in m['include']})

    entry = {'status': status, 'rooms': [], 'routines': []}
    lines = ['## Away from the screen', '', '| Activity | Words in the word bank that fit |', '|---|---|']
    for kind in ('rooms', 'routines'):
        seen = set()
        items = data.get(kind, [])
        if not items:
            errors.append(f'away_activities.json: no {kind}')
        for i, spec in enumerate(items):
            rid = str(spec.get('id', '')).strip()
            where = f'away_activities.json {kind} {i + 1} ({rid or "no id"})'
            for key in ('id', 'name', 'emoji'):
                if not str(spec.get(key, '')).strip():
                    errors.append(f'{where}: {key} is required')
            if rid in seen:
                errors.append(f'{where}: id used twice')
            seen.add(rid)
            m = match(where, spec)
            e = {'id': rid, 'name': str(spec.get('name', '')).strip(), 'emoji': str(spec.get('emoji', '')).strip(), **m}
            if kind == 'routines':
                sentences = [str(s).strip() for s in spec.get('sentences', []) if str(s).strip()]
                if not 2 <= len(sentences) <= 3:
                    errors.append(f'{where}: give two or three sentences')
                for s in sentences:
                    if not any(p in s for p in PLACES):
                        errors.append(f'{where}: the sentence "{s}" must use {{word}}, {{a word}} or {{A word}}')
                e['sentences'] = sentences
            n = sum(1 for r in words if fits(m, r))
            if n < 10:
                warnings.append(f'{where}: only {n} words in the word bank fit')
            lines.append(f'| {e["name"]} | {n} |')
            entry[kind].append(e)
    lines.append('')
    return entry, lines
