"""
A world that changes (Update Brief 4, 2.4): seasonal map pictures and the weekly visitors.

Read from content/world.json by tools/validate_content.py, which calls `check(...)`. The rules:

- seasons has winter, spring, summer, autumn and christmas (used instead of winter in December). Each has "land"
  pictures (the garden and water worlds) and "space" pictures (the space world), one to six of each, and every picture
  must be in content/assets/images.
- visitors: at least 12, each with a unique id, a home (land, water or space) and the line the bird says when it is
  tapped. Its picture is visitor_<id> in content/assets/images (made by tools/theme_pictures.py).

These are pictures and greetings, not practice words, so there is no SLT sign-off status.
"""
import json
import os

SEASONS = ('winter', 'spring', 'summer', 'autumn', 'christmas')
HOMES = ('land', 'water', 'space')
MIN_VISITORS = 12


def check(root, errors, warnings):
    """Validates content/world.json. Returns (pack entry or None, report lines)."""
    path = os.path.join(root, 'content', 'world.json')
    if not os.path.exists(path):
        warnings.append('content/world.json is missing: no seasonal pictures or visitors')
        return None, []
    try:
        data = json.load(open(path, encoding='utf-8'))
    except ValueError as e:
        errors.append(f'world.json: not valid JSON ({e})')
        return None, []
    images = os.path.join(root, 'content', 'assets', 'images')

    def picture(name, where):
        if not os.path.exists(os.path.join(images, name + '.webp')):
            errors.append(f'{where}: picture {name} is not in content/assets/images')

    seasons = {}
    for sid in SEASONS:
        spec = data.get('seasons', {}).get(sid)
        if not isinstance(spec, dict):
            errors.append(f'world.json: season {sid} is missing')
            continue
        entry = {}
        for part in ('land', 'space'):
            names = [str(n).strip() for n in spec.get(part, [])]
            if not 1 <= len(names) <= 6:
                errors.append(f'world.json season {sid}: {part} needs one to six pictures')
            for n in names:
                picture(n, f'world.json season {sid}')
            entry[part] = names
        seasons[sid] = entry
    for sid in data.get('seasons', {}):
        if sid not in SEASONS:
            errors.append(f'world.json: unknown season {sid}')

    visitors = []
    seen = set()
    for i, spec in enumerate(data.get('visitors', [])):
        vid = str(spec.get('id', '')).strip()
        where = f'world.json visitor {i + 1} ({vid or "no id"})'
        if not vid:
            errors.append(f'{where}: no id')
        if vid in seen:
            errors.append(f'{where}: id used twice')
        seen.add(vid)
        home = spec.get('home')
        if home not in HOMES:
            errors.append(f'{where}: home must be one of {", ".join(HOMES)}')
        says = str(spec.get('says', '')).strip()
        if not says:
            errors.append(f'{where}: says is empty')
        picture('visitor_' + vid, where)
        visitors.append({'id': vid, 'home': home, 'says': says})
    if len(visitors) < MIN_VISITORS:
        errors.append(f'world.json: at least {MIN_VISITORS} visitors are needed (found {len(visitors)})')

    lines = ['## A world that changes', '', '| Season | Land pictures | Space pictures |', '|---|---|---|']
    for sid, entry in seasons.items():
        lines.append(f'| {sid} | {", ".join(entry["land"])} | {", ".join(entry["space"])} |')
    lines += ['', f'Visitors ({len(visitors)}, one a week in turn): ' + ', '.join(v['id'] for v in visitors), '']
    return {'seasons': seasons, 'visitors': visitors}, lines
