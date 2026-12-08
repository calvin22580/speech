"""
The "No therapist yet" path (Update Brief 4, 3.5): the question asked when a child is added, the short guide for
grown-ups without targets from a therapist, the notice shown on every screen of the guide, and the gentle settings a
child starts with.

Read from content/no_therapist.json by tools/validate_content.py, which calls `check(...)`. The rules:

- enabled: true or false. The path ships switched off (false): adding a child works exactly as before.
- Every wording is required. Only {name}, {target} and {trials} may be used ({target} and {trials} only in summary).
- No wording may test, screen, diagnose or compare a child's speech (practice tool wording).
- notice is the brief's "This app is for practice..." sentence and must keep pointing to where to get help.
- gentle: level, position and promptMode must be ones the app knows; syllables 1 to 4; trialsPerGame 10 to 50 in
  fives; dailyGoal 20 to 200.
- The file is "placeholder" until the SLT lead approves it, then "approved" (with reviewer). A release pack refuses
  placeholder wording only while the path is switched on.
"""
import json
import os
import re

LEVELS = ['isolation', 'words', 'two_word', 'carrier', 'sentence']
POSITIONS = ['initial', 'medial', 'final']
MODES = ['listen_and_copy', 'say_it_yourself']
TEXTS = ['question', 'yes', 'notYet', 'yesHelp', 'title', 'pick', 'pickHelp', 'summary', 'start', 'notice', 'history']
BUTTONS = {'yes', 'notYet', 'start'}
MAX_TEXT = 300
MAX_BUTTON = 30
BANNED = ['diagnos', 'assess', 'screening', 'disorder', 'delay', 'normal', 'behind', 'age-appropriate', 'on track',
          'passed', 'failed']


def places(s):
    return set(re.findall(r'\{(\w+)\}', s))


def check(root, release, errors, warnings):
    """Validates content/no_therapist.json. Returns (pack entry or None, report lines)."""
    path = os.path.join(root, 'content', 'no_therapist.json')
    if not os.path.exists(path):
        warnings.append('content/no_therapist.json is missing: no "No therapist yet" path')
        return None, []
    try:
        data = json.load(open(path, encoding='utf-8'))
    except ValueError as e:
        errors.append(f'no_therapist.json: not valid JSON ({e})')
        return None, []

    enabled = data.get('enabled')
    if not isinstance(enabled, bool):
        errors.append('no_therapist.json: enabled must be true or false')
        enabled = False
    status = data.get('status', '')
    if status not in ('placeholder', 'approved'):
        errors.append('no_therapist.json: status must be placeholder or approved')
    if status == 'approved' and not str(data.get('reviewer', '')).strip():
        errors.append('no_therapist.json: approved wording needs the reviewer\'s initials and date')
    if release and enabled and status == 'placeholder':
        errors.append('no_therapist.json: placeholder wording cannot be switched on in a release pack')

    texts = {}
    for key in TEXTS:
        t = str(data.get(key, '')).strip()
        if not t:
            errors.append(f'no_therapist.json: {key} wording is required')
        limit = MAX_BUTTON if key in BUTTONS else MAX_TEXT
        if len(t) > limit:
            errors.append(f'no_therapist.json: {key} is longer than {limit} characters')
        texts[key] = t
    about = data.get('about', [])
    if not isinstance(about, list) or not about or not all(isinstance(a, str) and a.strip() for a in about):
        errors.append('no_therapist.json: about must be a list of one or more short paragraphs')
        about = []
    about = [a.strip() for a in about]
    for i, a in enumerate(about):
        if len(a) > MAX_TEXT:
            errors.append(f'no_therapist.json: about paragraph {i + 1} is longer than {MAX_TEXT} characters')

    for key, t in [*texts.items(), *[(f'about {i + 1}', a) for i, a in enumerate(about)]]:
        allowed = {'name', 'target', 'trials'} if key == 'summary' else {'name'}
        for p in sorted(places(t) - allowed):
            errors.append(f'no_therapist.json: {key} uses {{{p}}}, which the app does not fill in there')
        found = [w for w in BANNED if re.search(r'\b' + re.escape(w), t.lower())]
        if found:
            errors.append(f'no_therapist.json: {key} must not say {", ".join(found)} (practice tool wording, no screening)')
    if texts.get('notice') and 'speech and language therapy' not in texts['notice'].lower():
        errors.append('no_therapist.json: the notice must keep saying where to get help (speech and language therapy service)')

    g = data.get('gentle', {})
    if not isinstance(g, dict):
        g = {}
    gentle = {}
    for key, allowed in [('level', LEVELS), ('position', POSITIONS), ('promptMode', MODES)]:
        v = g.get(key)
        if v not in allowed:
            errors.append(f'no_therapist.json: gentle {key} must be one of {", ".join(allowed)}')
            v = allowed[1] if key == 'level' else allowed[0]
        gentle[key] = v
    syl = g.get('syllables', [])
    if not isinstance(syl, list) or not all(isinstance(n, int) and not isinstance(n, bool) and 1 <= n <= 4 for n in syl):
        errors.append('no_therapist.json: gentle syllables must be word lengths from 1 to 4 (or empty for the usual ones)')
        syl = []
    gentle['syllables'] = sorted(set(syl))
    for key, lo, hi, step in [('trialsPerGame', 10, 50, 5), ('dailyGoal', 20, 200, 1)]:
        v = g.get(key)
        if not isinstance(v, int) or isinstance(v, bool) or not lo <= v <= hi or v % step:
            errors.append(f'no_therapist.json: gentle {key} must be a whole number from {lo} to {hi}' + (f' in steps of {step}' if step > 1 else ''))
            v = lo
        gentle[key] = v

    entry = {'enabled': enabled, 'status': status, **texts, 'about': about, 'gentle': gentle}
    lines = [
        '## "No therapist yet" path', '',
        f'Switched {"on" if enabled else "off"}. Status: {status}. Starts at {gentle["level"]}, {gentle["position"]}, '
        f'{gentle["promptMode"]}, word lengths {gentle["syllables"] or "usual"}, {gentle["trialsPerGame"]} words a game, '
        f'daily goal {gentle["dailyGoal"]}.', '',
    ]
    return entry, lines
