"""
Grown-ups' screens in other languages (Update Brief 4, 3.4).

Every piece of text on the grown-ups' screens goes through tr()/trf() in the apps (AdultText.t/f in the shared code),
keyed by its English wording. This tool keeps the translators' sheet, content/adult_text.csv, in step with the apps,
and builds the content pack field "adultLanguages" for tools/validate_content.py, which calls `check(...)`.

    python3 tools/adult_text.py sync     # add new wording to the sheet, keep every translation already made

The sheet has one row per English wording: `english`, `where` (the screens it appears on), then one column per
language code in content/adult_languages.json. A blank cell shows the English. Words in {braces} are filled in by the
app (a name, a number, a date) and must stay exactly as they are in every translation. Translations should use wording
that suits any number ("Words practised: {n}"), because the app picks the English singular or plural only.

Children's content (target words, phrases, the bird's voice, certificates) is never in the sheet and stays in English.
A language stays "needs_review" (a draft, hidden unless an adult switches on "Show languages that still need checking")
until a native speaker has checked it; then set its status to "reviewed" and fill in reviewer.
"""
import csv
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SHEET = os.path.join('content', 'adult_text.csv')
LANGUAGES = os.path.join('content', 'adult_languages.json')
ANDROID = os.path.join('android', 'app', 'src', 'main', 'kotlin', 'com', 'example', 'speechpractice')
IOS = os.path.join('ios', 'SpeechPractice')
CORE_K = os.path.join('android', 'core', 'src', 'main', 'kotlin', 'com', 'example', 'speechpractice', 'core')
CORE_S = os.path.join('ios', 'SpeechCore', 'Sources', 'SpeechCore')
STATUSES = {'needs_review', 'reviewed'}
UNUSED = '(not used now)'

# The grown-ups' screens. Every plain wording in these files is offered to translators.
ADULT_FILES = ['AdultScreens', 'AdultShared', 'ProgressScreen', 'NewWordsCheckScreen', 'SessionPlanner', 'CertificatesScreen',
               'HandoverNotes', 'SetupCodeScreens', 'Coaching', 'AwayScreen', 'Suggestions', 'WeeklySummaryScreen',
               'ProfileMoveScreens', 'ImpactReportScreen', 'ThemePicker', 'UsageScreens']
# Grown-up screens inside the children's screens file (first-time setup, game setup, the adult summary).
CHILD_FILE_ADULT_PARTS = {'kt': ['WelcomeScreen', 'GameSetupDialog', 'AdultSummaryDialog'],
                          'swift': ['WelcomeScreen', 'GameSetupView', 'AdultSummaryView']}

LIT = re.compile(r'"((?:[^"\\\n]|\\.)*)"')
SKIP_LINE = re.compile(r'^\s*(import |package |//|/\*|\*|@)|Log\.|print\(|fatalError|precondition|assert|require\(|check\(|'
                       r'setting\(|setSetting\(|Settings\.|SettingKey|UserDefaults|forKey|query\(|execSQL|rawQuery|'
                       r'"application/|mimeType|contentType|R\.string|getString\(|iconFor\(|systemImage: "[^"]*"\s*\)?$')
SQL = re.compile(r'^\s*(SELECT|INSERT|UPDATE|DELETE|CREATE|PRAGMA|ALTER|WITH|REPLACE|DROP)\b|\b(FROM|WHERE|VALUES)\b')
# Placeholders the apps fill in.
PLACEHOLDER = re.compile(r'\{[A-Za-z_][A-Za-z0-9_]*\}')


def unescape(s):
    s = re.sub(r'\\u\{([0-9A-Fa-f]+)\}', lambda m: chr(int(m.group(1), 16)), s)
    s = re.sub(r'\\u([0-9A-Fa-f]{4})', lambda m: chr(int(m.group(1), 16)), s)
    return s.replace('\\n', '\n').replace('\\t', '\t').replace('\\"', '"').replace("\\'", "'").replace('\\$', '$').replace('\\\\', '\\')


def interpolated(raw, swift):
    return ('\\(' in raw) if swift else bool(re.search(r'(?<!\\)\$[A-Za-z_{]', raw))


def prose(s):
    """True for wording a person reads, false for keys, codes, file names and SQL."""
    if len(s) < 2 or not re.search(r'[A-Za-z]', PLACEHOLDER.sub('', s).replace('\n', ' ')) or SQL.search(s):
        return False
    # Pieces of a longer sentence joined in code ("Last played " + date) can't be translated on their own.
    if s != s.strip() or re.match(r'^[)}\]]', s) or re.search(r'[({]$', s):
        return False
    if ' ' not in s:
        if not s[0].isupper() or re.search(r'[_0-9/#@]', s) or re.search(r'\.[a-z]{2,}$', s) or re.search(r'[a-z][A-Z]', s):
            return False
        if s.isupper() and len(s) > 1:
            return False
    if '://' in s:
        return False
    return True


def parts(text, names, swift):
    """Character ranges of the named functions (Kotlin) or structs (Swift)."""
    out = []
    for nm in names:
        m = re.search((r'\nstruct ' if swift else r'\nfun ') + nm + r'\b', text)
        if not m:
            continue
        nxt = re.search(r'\n(?:@Composable|struct |private struct |fun |private fun |// MARK)', text[m.end():])
        out.append((m.start(), m.end() + (nxt.start() if nxt else len(text))))
    return out


def literals(text, swift, ranges=None):
    """(wording, raw literal) for every string literal on lines worth translating."""
    pos = 0
    for line in text.split('\n'):
        start, pos = pos, pos + len(line) + 1
        if ranges is not None and not any(a <= start < b for a, b in ranges):
            continue
        if SKIP_LINE.search(line) or '"""' in line:
            continue
        for m in LIT.finditer(line):
            raw = m.group(1)
            if interpolated(raw, swift):
                continue
            yield unescape(raw)


def calls(text, names):
    """Wording passed straight to tr(), trf(), AdultText.t() or AdultText.f() (comments left out)."""
    pat = re.compile(r'\b(?:' + '|'.join(names) + r')\(\s*"((?:[^"\\\n]|\\.)*)"')
    code = '\n'.join(l for l in text.split('\n') if not re.match(r'\s*(//|/\*|\*)', l))
    return [unescape(m.group(1)) for m in pat.finditer(code)]


def read(path):
    with open(path, encoding='utf-8') as f:
        return f.read()


def harvest(root):
    """English wording -> set of screen names it appears on."""
    found = {}

    def add(s, where):
        s = s.strip('\n')
        if s:
            found.setdefault(s, set()).add(where)

    for base, ext in [(ANDROID, 'kt'), (IOS, 'swift')]:
        swift = ext == 'swift'
        for dirpath, _, files in os.walk(os.path.join(root, base)):
            for fn in sorted(files):
                if not fn.endswith('.' + ext):
                    continue
                stem = fn[:-len(ext) - 1]
                text = read(os.path.join(dirpath, fn))
                for s in calls(text, ['tr', 'trf']):
                    add(s, 'Setup' if stem == 'ChildScreens' else stem)
                if stem in ADULT_FILES:
                    for s in literals(text, swift):
                        if prose(s):
                            add(s, stem)
                elif stem == 'ChildScreens':
                    for s in literals(text, swift, parts(text, CHILD_FILE_ADULT_PARTS[ext], swift)):
                        if prose(s):
                            add(s, 'Setup')
    # Shared code: wording passed to AdultText, templates with {placeholders}, and constants passed to AdultText.t.
    for base, ext in [(CORE_K, 'kt'), (CORE_S, 'swift')]:
        for fn in sorted(os.listdir(os.path.join(root, base))):
            if not fn.endswith('.' + ext) or fn.startswith('AdultText'):
                continue
            stem = fn[:-len(ext) - 1]
            text = read(os.path.join(root, base, fn))
            for s in calls(text, [r'AdultText\.t', r'AdultText\.f']):
                add(s, stem)
            for line in text.split('\n'):
                if 'AdultText' in line or re.search(r'\bcount\(', line) or re.search(r'-> if \(one\)|one \?', line):
                    for m in LIT.finditer(line):
                        if PLACEHOLDER.search(m.group(1)) and prose(unescape(m.group(1))):
                            add(unescape(m.group(1)), stem)
            for name in re.findall(r'AdultText\.t\(([A-Za-z_][A-Za-z0-9_]*)\)', text):
                m = re.search(r'(?:const val|static let) ' + name + r' = "((?:[^"\\\n]|\\.)*)"', text)
                if m:
                    add(unescape(m.group(1)), stem)
    # Content shown on the grown-ups' screens: coaching cards and away-from-the-screen room and routine names.
    cards = os.path.join(root, 'content', 'coaching_cards.csv')
    if os.path.exists(cards):
        with open(cards, encoding='utf-8', newline='') as f:
            for r in csv.DictReader(f):
                for col in ['how_made', 'cue_1', 'cue_2', 'cue_3', 'respond', 'scoring']:
                    if (r.get(col) or '').strip():
                        add(r[col].strip(), 'Coaching cards')
    away = os.path.join(root, 'content', 'away_activities.json')
    if os.path.exists(away):
        data = json.loads(read(away))
        for r in data.get('rooms', []) + data.get('routines', []):
            add(r['name'], 'Away from the screen')
    guide = os.path.join(root, 'content', 'no_therapist.json')
    if os.path.exists(guide):
        data = json.loads(read(guide))
        for key in ['question', 'yes', 'notYet', 'yesHelp', 'title', 'pick', 'pickHelp', 'summary', 'start', 'notice']:
            if str(data.get(key, '')).strip():
                add(str(data[key]).strip(), 'Getting started')
        for a in data.get('about', []):
            if str(a).strip():
                add(str(a).strip(), 'Getting started')
    return found


def languages(root):
    return json.loads(read(os.path.join(root, LANGUAGES)))['languages']


def load_sheet(root, codes):
    path = os.path.join(root, SHEET)
    if not os.path.exists(path):
        return [], None
    with open(path, encoding='utf-8', newline='') as f:
        reader = csv.DictReader(f)
        return list(reader), reader.fieldnames


def sync(root):
    langs = languages(root)
    codes = [l['code'] for l in langs]
    rows, _ = load_sheet(root, codes)
    old = {r['english']: r for r in rows}
    found = harvest(root)
    out = []
    for english, where in found.items():
        r = {'english': english, 'where': ', '.join(sorted(where))}
        for c in codes:
            r[c] = (old.get(english) or {}).get(c, '') or ''
        out.append(r)
    kept = 0
    for english, r in old.items():
        if english not in found and any((r.get(c) or '').strip() for c in codes):
            out.append({'english': english, 'where': UNUSED, **{c: r.get(c, '') or '' for c in codes}})
            kept += 1
    out.sort(key=lambda r: (r['where'] == UNUSED, r['where'].split(', ')[0].lower(), r['english'].lower()))
    with open(os.path.join(root, SHEET), 'w', encoding='utf-8', newline='') as f:
        w = csv.DictWriter(f, fieldnames=['english', 'where'] + codes, lineterminator='\n')
        w.writeheader()
        w.writerows(out)
    added = len([e for e in found if e not in old])
    print(f'{SHEET}: {len(found)} wordings ({added} new), {kept} kept from wording no longer used')


def check(root, release, errors, warnings):
    """Validates the languages and the sheet. Returns (pack entries, report lines)."""
    path = os.path.join(root, LANGUAGES)
    if not os.path.exists(path):
        return [], []
    langs = languages(root)
    codes = [l.get('code') for l in langs]
    for l in langs:
        for key in ['code', 'name', 'english', 'status']:
            if not l.get(key):
                errors.append(f'adult_languages.json: {l.get("code", "?")}: {key} is missing')
        if l.get('status') not in STATUSES:
            errors.append(f'adult_languages.json: {l.get("code")}: status must be one of {sorted(STATUSES)}')
        if l.get('status') == 'reviewed' and not l.get('reviewer'):
            errors.append(f'adult_languages.json: {l.get("code")}: a reviewed language needs the reviewer\'s name and date')
        if l.get('code') == 'en':
            errors.append('adult_languages.json: English is built in; list only other languages')
    if len(set(codes)) != len(codes):
        errors.append('adult_languages.json: a language code is listed twice')
    rows, header = load_sheet(root, codes)
    if header is None:
        errors.append(f'{SHEET} is missing: run python3 tools/adult_text.py sync')
        return [], []
    if header != ['english', 'where'] + codes:
        errors.append(f'{SHEET}: header must be english,where,{",".join(codes)} (run python3 tools/adult_text.py sync)')
        return [], []
    found = harvest(root)
    missing = [e for e in found if e not in {r['english'] for r in rows}]
    if missing:
        warnings.append(f'{SHEET}: {len(missing)} wording(s) on the grown-ups\' screens are not in the sheet yet '
                        f'(they show in English): run python3 tools/adult_text.py sync')
    used = [r for r in rows if r['where'] != UNUSED]
    entries = []
    lines = ['## Grown-ups\' screens in other languages', '',
             f'{len(used)} wordings on the grown-ups\' screens. Blank cells show the English.', '',
             '| Language | Status | Translated | Right to left |', '|---|---|---|---|']
    for l in langs:
        c = l['code']
        strings = {}
        for r in rows:
            t = (r.get(c) or '').strip()
            if not t:
                continue
            if sorted(PLACEHOLDER.findall(r['english'])) != sorted(PLACEHOLDER.findall(t)):
                errors.append(f'{SHEET}: {c}: "{r["english"][:60]}" must keep the same {{placeholders}} as the English')
                continue
            strings[r['english']] = t
        done = sum(1 for r in used if r['english'] in strings)
        pct = done * 100 // len(used) if used else 0
        status = 'needs native speaker review' if l['status'] == 'needs_review' else f'reviewed ({l.get("reviewer")})'
        lines.append(f'| {l["name"]} ({l["english"]}) | {status} | {done} of {len(used)} ({pct}%) | {"yes" if l.get("rtl") else ""} |')
        entries.append({'code': c, 'name': l['name'], 'english': l['english'], 'rtl': bool(l.get('rtl')),
                        'status': l['status'], 'strings': dict(sorted(strings.items()))})
    lines.append('')
    return entries, lines


if __name__ == '__main__':
    if sys.argv[1:] == ['sync']:
        sync(ROOT)
    else:
        print(__doc__)
