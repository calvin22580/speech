"""
Favourite themes (Update Brief 4, 2.6): which words come first for a child who picked a theme, and the pictures shown
on the map.

Read from content/themes.json by tools/validate_content.py, which calls `check(...)`. The rules:

- Each theme has an id (one of the six in the brief), a name, the words that fit it (word bank `categories`, plus
  single words under `include`, minus words under `exclude`) and two to six map decorations.
- Categories must exist in the word bank. Decorations must be pictures in content/assets/images (made by
  tools/theme_pictures.py).
- Themed dress-up items live in content/config.json (avatarItems with a "theme"); each theme needs at least one, and
  an item's theme must be one of these.
- The file is "placeholder" until the SLT lead approves it, then "approved" (with reviewer). A release pack refuses
  placeholder lists.
"""
import json
import os

IDS = ('dinosaurs', 'football', 'unicorns', 'vehicles', 'animals', 'space')


def check(root, rows, config, release, errors, warnings):
    """Validates content/themes.json. Returns (pack entry or None, report lines)."""
    path = os.path.join(root, 'content', 'themes.json')
    if not os.path.exists(path):
        warnings.append('content/themes.json is missing: no favourite themes')
        return None, []
    try:
        data = json.load(open(path, encoding='utf-8'))
    except ValueError as e:
        errors.append(f'themes.json: not valid JSON ({e})')
        return None, []
    status = data.get('status', '')
    if status not in ('placeholder', 'approved'):
        errors.append('themes.json: status must be placeholder or approved')
    if status == 'approved' and not str(data.get('reviewer', '')).strip():
        errors.append('themes.json: approved lists need the reviewer\'s initials and date')
    if release and status == 'placeholder':
        errors.append('themes.json: placeholder lists cannot ship in a release pack')
    categories = {r['category'] for r in rows if r['type'] == 'word'}
    words = [r for r in rows if r['type'] == 'word' and r['status'] != 'retired']
    images = os.path.join(root, 'content', 'assets', 'images')
    item_themes = {}
    for it in config.get('avatarItems', []):
        if it.get('theme'):
            item_themes.setdefault(it['theme'], []).append(it['id'])

    entry = {'status': status, 'themes': []}
    lines = ['## Favourite themes', '', '| Theme | Words in the word bank that fit | Dress-up items |', '|---|---|---|']
    seen = set()
    for i, spec in enumerate(data.get('themes', [])):
        tid = str(spec.get('id', '')).strip()
        where = f'themes.json theme {i + 1} ({tid or "no id"})'
        if tid not in IDS:
            errors.append(f'{where}: id must be one of {", ".join(IDS)}')
        if tid in seen:
            errors.append(f'{where}: id used twice')
        seen.add(tid)
        name = str(spec.get('name', '')).strip()
        if not name:
            errors.append(f'{where}: name is required')
        out = {'id': tid, 'name': name}
        for key in ('categories', 'include', 'exclude', 'decorations'):
            v = spec.get(key, [])
            if not isinstance(v, list) or not all(isinstance(x, str) for x in v):
                errors.append(f'{where}: {key} must be a list')
                v = []
            out[key] = [x.strip() for x in v if x.strip()]
        for c in out['categories']:
            if c not in categories:
                errors.append(f'{where}: no word bank category called "{c}"')
        if not 2 <= len(out['decorations']) <= 6:
            errors.append(f'{where}: give two to six decorations')
        for d in out['decorations']:
            if not os.path.exists(os.path.join(images, d + '.webp')):
                errors.append(f'{where}: no picture content/assets/images/{d}.webp (run tools/theme_pictures.py)')
        inc = {x.lower() for x in out['include']}
        exc = {x.lower() for x in out['exclude']}
        n = sum(1 for r in words if r['text'].strip().lower() not in exc and (r['category'] in out['categories'] or r['text'].strip().lower() in inc))
        if n < 10:
            warnings.append(f'{where}: only {n} words in the word bank fit')
        if not item_themes.get(tid):
            errors.append(f'{where}: no dress-up items in config.json avatarItems with "theme": "{tid}"')
        lines.append(f'| {name} | {n} | {len(item_themes.get(tid, []))} |')
        entry['themes'].append(out)
    for t in item_themes:
        if t not in seen:
            errors.append(f'config.json avatarItems: no theme called "{t}" in themes.json')
    lines.append('')
    return entry, lines
