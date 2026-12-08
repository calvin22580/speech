#!/usr/bin/env python3
"""Builds databases as earlier versions of the app left them, for the upgrade test on a real emulator and simulator.

tools/check_migrations.py already proves the SQL upgrades keep every row. This makes the same sample databases as
files, so tools/upgrade_android.sh and tools/upgrade_ios.sh can put one inside a freshly installed app and check the
new app opens it: both children are listed, and Alfie's home screen (targets, stickers, history) loads.

Usage: python3 tools/make_upgrade_db.py <output-folder>
Writes upgrade-v1.db (the first schema that held data) and upgrade-v<latest-1>.db (the one just before this build).

       python3 tools/make_upgrade_db.py --verify <database-file> <label>
Checks a database copied back out of the app after it opened one of those files: the app upgraded it to this build's
schema and every child, target, word history, sticker and custom word is still there.
"""
import os
import sqlite3
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import check_migrations as cm  # noqa: E402


def build(path, version, migrations):
    if os.path.exists(path):
        os.remove(path)
    db = sqlite3.connect(path)
    cm.migrate(db, migrations, 0, version)
    cm.fill(db, version)
    # Setup was finished on that device, so the app opens on "Who's playing?" rather than first-run setup.
    db.execute("INSERT INTO device_settings (key, value) VALUES ('setup_done', '1')")
    db.commit()
    db.close()


def verify(path, label):
    latest = len(cm.kotlin_migrations())
    if not os.path.exists(path):
        print(f"::error::Upgrade from {label}: the app's database could not be copied back out")
        return 1
    with open(path, "rb") as f:
        head = f.read(100)
    if not head.startswith(b"SQLite format 3\0"):
        print(f"::error::Upgrade from {label}: the copied file ({os.path.getsize(path)} bytes) is not a database. "
              f"It starts {head[:80]!r}")
        return 1
    db = sqlite3.connect(path)
    q = lambda sql: db.execute(sql).fetchall()
    problems = []
    version = q("PRAGMA user_version")[0][0]
    if version != latest:
        problems.append(f"the app left the database at schema v{version}, not v{latest}: it did not upgrade it")
    else:
        names = sorted(n for (n,) in q("SELECT nickname FROM profiles WHERE deleted = 0"))
        if names != ["Alfie", "Bea"]:
            problems.append(f"children are {names}, expected Alfie and Bea")
        if q("SELECT COUNT(*) FROM targets WHERE profile_id = 'p1' AND sound_id = 'k'") != [(1,)]:
            problems.append("Alfie's k target is missing")
        if q("SELECT COUNT(*) FROM trials WHERE profile_id = 'p1'") != [(2,)]:
            problems.append("Alfie's two practised words are missing")
        if '"stars":12' not in "".join(d for (d,) in q("SELECT data FROM reward_state WHERE profile_id = 'p1'")):
            problems.append("Alfie's stickers and stars are missing")
        if q("SELECT text FROM custom_items") != [("Kipper",)]:
            problems.append("the custom word Kipper is missing")
    for p in problems:
        print(f"::error::Upgrade from {label}: {p}")
    if not problems:
        print(f"ok  upgrade from {label}: schema v{latest}, both children, targets, history, stickers and custom words kept")
    return 1 if problems else 0


def main(argv):
    if argv and argv[0] == "--verify":
        sys.exit(verify(argv[1], argv[2] if len(argv) > 2 else argv[1]))
    out = argv[0] if argv else "upgrade-dbs"
    os.makedirs(out, exist_ok=True)
    migrations = cm.kotlin_migrations()
    latest = len(migrations)
    versions = sorted({1, latest - 1})
    for v in versions:
        path = os.path.join(out, f"upgrade-v{v}.db")
        build(path, v, migrations)
        print(f"wrote {path} (schema v{v}; this build is v{latest})")


if __name__ == "__main__":
    main(sys.argv[1:])
