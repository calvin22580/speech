#!/usr/bin/env python3
"""
Checks the database migrations of both apps.

1. The Android (Db.kt) and iPhone (Db.swift) migrations must be the same SQL, step for step.
2. Upgrading a database that already holds data must keep every row and value, and give the new columns their
   "as before" values. This builds a database at each earlier version, fills it with sample data the way that
   version of the app would have, runs the remaining migrations, and compares.
3. A fresh install (version 0 to the latest) must work.
4. Every column the Android and iPhone code writes must exist after migrating.

Run from the repository root: python3 tools/check_migrations.py
"""
import re
import sqlite3
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
KT = ROOT / "android/app/src/main/kotlin/com/example/speechpractice/data/Db.kt"
SWIFT = ROOT / "ios/SpeechPractice/Data/Db.swift"
REPO_KT = ROOT / "android/app/src/main/kotlin/com/example/speechpractice/data/Repo.kt"
REPO_SWIFT = ROOT / "ios/SpeechPractice/Data/Repo.swift"

STRING = re.compile(r'"""(.*?)"""|"((?:[^"\\\n]|\\.)*)"', re.S)


def norm(sql: str) -> str:
    return re.sub(r"\s+", " ", sql).strip()


def strings(block: str):
    block = "\n".join(l for l in block.split("\n") if not l.strip().startswith("//"))
    return [m.group(1) if m.group(1) is not None else m.group(2) for m in STRING.finditer(block)]


def kotlin_migrations():
    src = KT.read_text()
    common = re.search(r'private const val COMMON = "([^"]*)"', src).group(1)
    start = src.index("val MIGRATIONS")
    end = src.index("\n        )\n", start)
    body = src[src.index("listOf(", start) + len("listOf("):end]
    groups = body.split("listOf(")[1:]
    return [[norm(s.replace("$COMMON", common)) for s in strings(g)] for g in groups]


def swift_migrations():
    src = SWIFT.read_text()
    common = re.search(r'static let common = "([^"]*)"', src).group(1)
    start = src.index("static let migrations")
    end = src.index("\n    ]\n", start)
    body = src[start:end]
    groups = re.split(r"\n        \[\n", body)[1:]
    return [[norm(s.replace("\\(common)", common)) for s in strings(g)] for g in groups]


def columns(db):
    out = {}
    for (t,) in db.execute("SELECT name FROM sqlite_master WHERE type = 'table'"):
        out[t] = [r[1] for r in db.execute(f"PRAGMA table_info({t})")]
    return out


def migrate(db, migrations, start, end):
    for v in range(start, end):
        for sql in migrations[v]:
            db.execute(sql)
    db.execute(f"PRAGMA user_version = {end}")


def fill(db, version):
    """Sample data as an app at `version` would have written it."""
    c = "created_at, updated_at, deleted"
    db.execute(f"INSERT INTO profiles (id, nickname, avatar_id, grp, age_band, notes, settings, last_played_at, archived_at, {c}) VALUES "
               "('p1', 'Alfie', 'fox', 'Group A', '4-5', 'likes cars', '{\"trialsPerGame\":25,\"calmMode\":true}', 1796600000000, NULL, 1, 2, 0),"
               "('p2', 'Bea', 'owl', NULL, NULL, '', '{}', NULL, NULL, 1, 2, 0)")
    syl_col, syl_val = (", syllables", ", '1,2'") if version >= 2 else ("", "")
    db.execute(f"INSERT INTO targets (id, profile_id, sound_id, position, level, prompt_mode, carrier_stem_id, weight, excluded_sounds, "
               f"hidden_item_ids, active, started_at, ended_at{syl_col}, {c}) VALUES "
               f"('t1', 'p1', 'k', 'initial', 'words', 'listen_and_copy', NULL, 1, 'g', 'W0001', 1, 10, NULL{syl_val}, 1, 2, 0)")
    db.execute(f"INSERT INTO sessions (id, game_id, theme_id, started_at, ended_at, end_reason, scored, scoring_mode, note, app_version, "
               f"content_version, {c}) VALUES ('s1', 'ladder', 'garden', 100, 200, 'finished', 1, 'three', '', '1.0', '1', 1, 2, 0)")
    db.execute("INSERT INTO session_players (session_id, seat, profile_id) VALUES ('s1', 0, 'p1')")
    trial = (f"INSERT INTO trials (id, session_id, profile_id, target_id, item_id, custom_item_id, item_text, sound_id, position, level, "
             f"prompt_mode, model_played, repetition_index, is_retry, result, completed_by, presented_at, completed_at, scored_at, "
             f"score_edited, tz_offset_min, game_id, seat, {c}) VALUES ")
    # 6 Dec 2026 23:30 UTC, and the same moment one hour ahead (00:30 on 7 Dec local): the newest local day is 7 Dec.
    db.execute(trial + "('r1', 's1', 'p1', 't1', 'W0001', NULL, 'kite', 'k', 'initial', 'words', 'listen_and_copy', 1, 1, 0, 'correct', "
                       "'adult_score', 1796599700000, 1796599700000, 1796599700000, 0, 0, 'ladder', 0, 1, 2, 0),"
                       "('r2', 's1', 'p1', 't1', 'W0002', NULL, 'cat', 'k', 'initial', 'words', 'listen_and_copy', 1, 1, 0, 'with_help', "
                       "'adult_score', 1796599800000, 1796599800000, NULL, 0, 60, 'ladder', 0, 1, 2, 0)")
    db.execute("INSERT INTO reward_state (profile_id, data, updated_at) VALUES ('p1', '{\"stars\":12}', 5)")
    db.execute("INSERT INTO device_settings (key, value) VALUES ('reminder_hour', '16'), ('pin', 'hash'), ('listening_p1', 'k,t|initial|2|1')")
    db.execute(f"INSERT INTO custom_items (id, profile_id, text, sound_id, position, image, {c}) VALUES ('c1', 'p1', 'Kipper', 'k', 'initial', 'dog', 1, 2, 0)")
    db.execute(f"INSERT INTO entitlements (id, type, source, valid_until, {c}) VALUES ('e1', 'family', 'store', NULL, 1, 2, 0)")


def snapshot(db):
    out = {}
    for t, cols in columns(db).items():
        out[t] = (cols, sorted(db.execute(f"SELECT * FROM {t}").fetchall(), key=repr))
    return out


def written_columns_kotlin():
    return set(re.findall(r'put\("([a-z_]+)"', REPO_KT.read_text()))


def written_columns_swift():
    out = set()
    for cols in re.findall(r"INSERT (?:OR REPLACE |OR IGNORE )?INTO \w+ \(([^)]*)\)", REPO_SWIFT.read_text()):
        out |= {c.strip() for c in cols.split(",")}
    return out


def main():
    problems = []
    kt, sw = kotlin_migrations(), swift_migrations()
    if len(kt) != len(sw):
        problems.append(f"Android has {len(kt)} migration steps, iPhone has {len(sw)}")
    for v, (a, b) in enumerate(zip(kt, sw)):
        if a != b:
            for i, (x, y) in enumerate(zip(a, b)):
                if x != y:
                    problems.append(f"step {v}, statement {i} differs:\n  Android: {x}\n  iPhone:  {y}")
            if len(a) != len(b):
                problems.append(f"step {v}: Android has {len(a)} statements, iPhone has {len(b)}")
    latest = len(kt)

    # Fresh install.
    fresh = sqlite3.connect(":memory:")
    migrate(fresh, kt, 0, latest)
    schema = columns(fresh)

    # Upgrade from every earlier version that held data (version 1 onwards).
    for start in range(1, latest):
        db = sqlite3.connect(":memory:")
        migrate(db, kt, 0, start)
        fill(db, start)
        before = snapshot(db)
        migrate(db, kt, start, latest)
        after = snapshot(db)
        for t, (cols, rows) in before.items():
            acols, arows = after[t]
            if len(rows) != len(arows):
                problems.append(f"upgrade from v{start}: {t} had {len(rows)} rows, now {len(arows)}")
                continue
            idx = [acols.index(c) for c in cols]
            kept = sorted((tuple(r[i] for i in idx) for r in arows), key=repr)
            if kept != rows:
                problems.append(f"upgrade from v{start}: values in {t} changed")
        if columns(db) != schema:
            problems.append(f"upgrade from v{start} gives a different schema from a fresh install")
        if latest >= 3:
            q = lambda sql: db.execute(sql).fetchall()
            if q("SELECT DISTINCT source, self_check FROM trials") != [("game", "none")]:
                problems.append(f"upgrade from v{start}: old trials should read as game trials with no self-check")
            if q("SELECT status, achieved_at, listen_first FROM targets") != [("active", None, 0)]:
                problems.append(f"upgrade from v{start}: old targets should be active with listen first off")
            got = dict(q("SELECT id, last_active_day FROM profiles"))
            if got != {"p1": "2026-12-07", "p2": None}:
                problems.append(f"upgrade from v{start}: last active day worked out wrongly: {got}")
            if q("SELECT theme, growth_level FROM profiles WHERE id = 'p1'") != [(None, 0)]:
                problems.append(f"upgrade from v{start}: theme and garden should start empty")
            for t in ("new_words_checks", "target_history", "handover_notes", "saved_sessions"):
                if q(f"SELECT COUNT(*) FROM {t}") != [(0,)]:
                    problems.append(f"upgrade from v{start}: {t} should start empty")

    all_columns = {c for cols in schema.values() for c in cols}
    for name, cols in (("Android", written_columns_kotlin()), ("iPhone", written_columns_swift())):
        missing = sorted(c for c in cols if c not in all_columns and c not in ("key", "value"))
        if missing:
            problems.append(f"{name} code writes columns the database does not have: {', '.join(missing)}")

    if problems:
        print("Migration check FAILED:")
        for p in problems:
            print(" -", p)
        sys.exit(1)
    print(f"Migration check passed: {latest} steps match on both apps; upgrades from v1..v{latest - 1} keep every row; "
          f"fresh install works; every written column exists.")


if __name__ == "__main__":
    main()
