"""
Ready for the next step? hints (Update Brief 4, 2.1): when to suggest moving a sound up a level, which level comes
next, and the wording of the card on the grown-ups' home screen.

Read from content/next_step.json by tools/validate_content.py, which calls `check(...)`. The rules:

- rule: threshold 50 to 100 (% Correct), sessions 1 to 10, minTrials 1 to 100. A grown-up can change these on the
  device in Settings; the file gives the starting values.
- nextLevel: each level may name a later level to suggest. A level that is left out never gets a card.
- levelNames: every level needs a name for the card.
- card must use {name}, {level}, {next} and {sound}; move must use {next}. Only the placeholders listed in the file's
  _about may be used.
- The file is "placeholder" until the SLT lead approves it, then "approved" (with reviewer). A release pack refuses
  placeholder wording.
"""
import json
import os
import re

LEVELS = ['isolation', 'words', 'two_word', 'carrier', 'sentence']
CARD_PLACES = {'name', 'level', 'next', 'sound', 'threshold', 'lastSessions'}
NEEDED = {'name', 'level', 'next', 'sound'}
MAX_CARD = 400
MAX_BUTTON = 40


def check(root, release, errors, warnings):
    """Validates content/next_step.json. Returns (pack entry or None, report lines)."""
    path = os.path.join(root, 'content', 'next_step.json')
    if not os.path.exists(path):
        warnings.append('content/next_step.json is missing: no next step hints')
        return None, []
    try:
        data = json.load(open(path, encoding='utf-8'))
    except ValueError as e:
        errors.append(f'next_step.json: not valid JSON ({e})')
        return None, []
    status = data.get('status', '')
    if status not in ('placeholder', 'approved'):
        errors.append('next_step.json: status must be placeholder or approved')
    if status == 'approved' and not str(data.get('reviewer', '')).strip():
        errors.append('next_step.json: approved wording needs the reviewer\'s initials and date')
    if release and status == 'placeholder':
        errors.append('next_step.json: placeholder wording cannot ship in a release pack')

    rule = data.get('rule', {})
    limits = {'threshold': (50, 100), 'sessions': (1, 10), 'minTrials': (1, 100)}
    values = {}
    for key, (lo, hi) in limits.items():
        v = rule.get(key) if isinstance(rule, dict) else None
        if not isinstance(v, int) or isinstance(v, bool) or not lo <= v <= hi:
            errors.append(f'next_step.json: rule {key} must be a whole number from {lo} to {hi}')
            v = lo
        values[key] = v

    nxt = data.get('nextLevel', {})
    if not isinstance(nxt, dict):
        errors.append('next_step.json: nextLevel must map a level to the next one')
        nxt = {}
    ladder = {}
    for a, b in nxt.items():
        if a not in LEVELS or b not in LEVELS:
            errors.append(f'next_step.json: nextLevel "{a}" -> "{b}" uses a level that does not exist ({", ".join(LEVELS)})')
        elif LEVELS.index(b) <= LEVELS.index(a):
            errors.append(f'next_step.json: nextLevel "{a}" -> "{b}" must move to a later level')
        else:
            ladder[a] = b

    names = data.get('levelNames', {})
    if not isinstance(names, dict):
        names = {}
    level_names = {}
    for lv in LEVELS:
        n = str(names.get(lv, '')).strip()
        if not n:
            errors.append(f'next_step.json: levelNames needs a name for "{lv}"')
        level_names[lv] = n

    def places(s):
        return set(re.findall(r'\{(\w+)\}', s))

    card = str(data.get('card', '')).strip()
    if not card:
        errors.append('next_step.json: card wording is required')
    elif len(card) > MAX_CARD:
        errors.append(f'next_step.json: card wording is longer than {MAX_CARD} characters')
    for p in sorted(places(card) - CARD_PLACES):
        errors.append(f'next_step.json: card uses {{{p}}}, which the app does not fill in')
    for p in sorted(NEEDED - places(card)):
        errors.append(f'next_step.json: card must use {{{p}}}')
    banned = [w for w in ('passed', 'failed', 'pass', 'fail', 'assessment', 'assess', 'diagnos') if re.search(r'\b' + w, card.lower())]
    if banned:
        errors.append(f'next_step.json: card must not say {", ".join(banned)} (practice tool wording)')

    buttons = {}
    for key in ('move', 'notYet', 'later'):
        b = str(data.get(key, '')).strip()
        if not b:
            errors.append(f'next_step.json: {key} button wording is required')
        elif len(b) > MAX_BUTTON:
            errors.append(f'next_step.json: {key} button wording is longer than {MAX_BUTTON} characters')
        if key == 'move' and '{next}' not in b:
            errors.append('next_step.json: the move button must use {next}')
        for p in sorted(places(b) - ({'next'} if key == 'move' else set())):
            errors.append(f'next_step.json: {key} button uses {{{p}}}, which the app does not fill in')
        buttons[key] = b

    entry = {
        'status': status, **values, 'nextLevel': ladder, 'levelNames': level_names, 'card': card, **buttons,
    }
    lines = [
        '## Ready for the next step? hints', '',
        f'Rule: {values["threshold"]}% Correct or more in each of the last {values["sessions"]} sessions, '
        f'each with at least {values["minTrials"]} scored turns. Status: {status}.', '',
        '| Level | Suggests |', '|---|---|',
        *[f'| {level_names[a]} | {level_names[b]} |' for a, b in ladder.items()], '',
    ]
    return entry, lines
