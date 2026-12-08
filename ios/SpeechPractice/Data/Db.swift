import Foundation
import SpeechCore
import SQLite3

private let SQLITE_TRANSIENT = unsafeBitCast(-1, to: sqlite3_destructor_type.self)

/// One result row. Columns are read by name.
struct Row {
    fileprivate let stmt: OpaquePointer
    fileprivate let columns: [String: Int32]

    private func idx(_ c: String) -> Int32 { columns[c] ?? -1 }
    func isNull(_ c: String) -> Bool { sqlite3_column_type(stmt, idx(c)) == SQLITE_NULL }
    func str(_ c: String) -> String { strN(c) ?? "" }
    func strN(_ c: String) -> String? {
        guard !isNull(c), let p = sqlite3_column_text(stmt, idx(c)) else { return nil }
        return String(cString: p)
    }
    func int(_ c: String) -> Int { Int(sqlite3_column_int64(stmt, idx(c))) }
    func long(_ c: String) -> Int64 { sqlite3_column_int64(stmt, idx(c)) }
    func longN(_ c: String) -> Int64? { isNull(c) ? nil : long(c) }
    func bool(_ c: String) -> Bool { int(c) != 0 }

    /// Every column as it is stored, for a profile file (Update Brief 4, 3.3).
    func values() -> ProfileMove.Row {
        var out: ProfileMove.Row = [:]
        for (name, i) in columns {
            switch sqlite3_column_type(stmt, i) {
            case SQLITE_NULL: out[name] = .null
            case SQLITE_INTEGER: out[name] = .int(sqlite3_column_int64(stmt, i))
            case SQLITE_FLOAT: out[name] = .real(sqlite3_column_double(stmt, i))
            default: out[name] = sqlite3_column_text(stmt, i).map { .text(String(cString: $0)) } ?? .null
            }
        }
        return out
    }
}

/**
 On-device SQLite database (TEC-07), the same schema as the Android app. Every record has a UUID, created/updated times
 and a soft-delete flag so P3 cloud sync needs no schema rewrite. Migrations are numbered and must never be edited once
 released: add a new step instead (NFR-12).
 */
final class Db {
    static let common = "created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted INTEGER NOT NULL DEFAULT 0"

    /// migrations[i] upgrades schema version i to i + 1.
    static let migrations: [[String]] = [
        [
            """
            CREATE TABLE profiles (id TEXT PRIMARY KEY, nickname TEXT NOT NULL, avatar_id TEXT NOT NULL, grp TEXT,
               age_band TEXT, notes TEXT NOT NULL DEFAULT '', settings TEXT NOT NULL, last_played_at INTEGER,
               archived_at INTEGER, \(common))
            """,
            """
            CREATE TABLE targets (id TEXT PRIMARY KEY, profile_id TEXT NOT NULL, sound_id TEXT NOT NULL, position TEXT NOT NULL,
               level TEXT NOT NULL, prompt_mode TEXT NOT NULL, carrier_stem_id TEXT, weight INTEGER NOT NULL DEFAULT 1,
               excluded_sounds TEXT NOT NULL DEFAULT '', hidden_item_ids TEXT NOT NULL DEFAULT '', active INTEGER NOT NULL,
               started_at INTEGER NOT NULL, ended_at INTEGER, \(common))
            """,
            "CREATE INDEX targets_profile ON targets(profile_id)",
            """
            CREATE TABLE custom_items (id TEXT PRIMARY KEY, profile_id TEXT, text TEXT NOT NULL, sound_id TEXT NOT NULL,
               position TEXT NOT NULL, image TEXT NOT NULL, image_path TEXT, audio_path TEXT, \(common))
            """,
            """
            CREATE TABLE sessions (id TEXT PRIMARY KEY, game_id TEXT NOT NULL, theme_id TEXT NOT NULL, started_at INTEGER NOT NULL,
               ended_at INTEGER, end_reason TEXT, scored INTEGER NOT NULL, scoring_mode TEXT NOT NULL, note TEXT NOT NULL DEFAULT '',
               app_version TEXT NOT NULL, content_version TEXT NOT NULL, \(common))
            """,
            """
            CREATE TABLE session_players (session_id TEXT NOT NULL, seat INTEGER NOT NULL, profile_id TEXT, guest_icon TEXT,
               PRIMARY KEY (session_id, seat))
            """,
            """
            CREATE TABLE trials (id TEXT PRIMARY KEY, session_id TEXT NOT NULL, profile_id TEXT NOT NULL, target_id TEXT NOT NULL,
               item_id TEXT, custom_item_id TEXT, item_text TEXT NOT NULL, sound_id TEXT NOT NULL, position TEXT NOT NULL,
               level TEXT NOT NULL, prompt_mode TEXT NOT NULL, model_played INTEGER NOT NULL, repetition_index INTEGER NOT NULL,
               is_retry INTEGER NOT NULL, result TEXT NOT NULL, completed_by TEXT NOT NULL, presented_at INTEGER NOT NULL,
               completed_at INTEGER NOT NULL, scored_at INTEGER, score_edited INTEGER NOT NULL DEFAULT 0,
               tz_offset_min INTEGER NOT NULL, game_id TEXT NOT NULL, seat INTEGER NOT NULL DEFAULT 0, \(common))
            """,
            "CREATE INDEX trials_profile_time ON trials(profile_id, completed_at)",
            "CREATE INDEX trials_session ON trials(session_id)",
            "CREATE TABLE reward_state (profile_id TEXT PRIMARY KEY, data TEXT NOT NULL, updated_at INTEGER NOT NULL)",
            "CREATE TABLE device_settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)",
            "CREATE TABLE content_packs (id TEXT PRIMARY KEY, locale TEXT NOT NULL, version TEXT NOT NULL, installed_at INTEGER NOT NULL)",
            "CREATE TABLE entitlements (id TEXT PRIMARY KEY, type TEXT NOT NULL, source TEXT NOT NULL, valid_until INTEGER, \(common))",
        ],
        [
            // Word lengths ticked for a target ("1,2"); empty = the starting ticks for the child's age.
            "ALTER TABLE targets ADD COLUMN syllables TEXT NOT NULL DEFAULT ''",
        ],
        [
            // Update Brief 4. Only adds columns and tables: every existing row is kept, and the new columns start
            // at values that mean "as before" (a game trial, an active target, no theme).
            "ALTER TABLE trials ADD COLUMN source TEXT NOT NULL DEFAULT 'game'",
            "ALTER TABLE trials ADD COLUMN self_check TEXT NOT NULL DEFAULT 'none'",
            "ALTER TABLE targets ADD COLUMN status TEXT NOT NULL DEFAULT 'active'",
            "ALTER TABLE targets ADD COLUMN achieved_at INTEGER",
            "ALTER TABLE targets ADD COLUMN listen_first INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE profiles ADD COLUMN theme TEXT",
            "ALTER TABLE profiles ADD COLUMN last_active_day TEXT",
            "ALTER TABLE profiles ADD COLUMN growth_level INTEGER NOT NULL DEFAULT 0",
            """
            CREATE TABLE new_words_checks (id TEXT PRIMARY KEY, profile_id TEXT NOT NULL, target_id TEXT NOT NULL, sound_id TEXT NOT NULL,
               position TEXT NOT NULL, word TEXT NOT NULL, result TEXT NOT NULL, completed_at INTEGER NOT NULL, tz_offset_min INTEGER NOT NULL, \(common))
            """,
            "CREATE INDEX new_words_checks_profile ON new_words_checks(profile_id, completed_at)",
            """
            CREATE TABLE target_history (id TEXT PRIMARY KEY, profile_id TEXT NOT NULL, target_id TEXT, description TEXT NOT NULL,
               origin TEXT NOT NULL, at INTEGER NOT NULL, tz_offset_min INTEGER NOT NULL, \(common))
            """,
            "CREATE INDEX target_history_profile ON target_history(profile_id, at)",
            """
            CREATE TABLE handover_notes (id TEXT PRIMARY KEY, profile_id TEXT NOT NULL, text TEXT NOT NULL, author TEXT NOT NULL DEFAULT '',
               at INTEGER NOT NULL, tz_offset_min INTEGER NOT NULL, archived_at INTEGER, \(common))
            """,
            "CREATE INDEX handover_notes_profile ON handover_notes(profile_id, at)",
            "CREATE TABLE saved_sessions (id TEXT PRIMARY KEY, name TEXT NOT NULL, child_ids TEXT NOT NULL, game_id TEXT NOT NULL, \(common))",
            // The last day each child practised, worked out from the trials already on the device.
            """
            UPDATE profiles SET last_active_day = (SELECT date(MAX(t.completed_at + t.tz_offset_min * 60000) / 1000, 'unixepoch')
               FROM trials t WHERE t.profile_id = profiles.id AND t.deleted = 0)
            """,
        ],
    ]

    private var db: OpaquePointer?
    let url: URL

    init(url: URL) {
        self.url = url
        if sqlite3_open_v2(url.path, &db, SQLITE_OPEN_READWRITE | SQLITE_OPEN_CREATE | SQLITE_OPEN_FULLMUTEX, nil) != SQLITE_OK {
            fatalError("Could not open the database: \(String(cString: sqlite3_errmsg(db)))")
        }
        // A crash or flat battery loses at most the trial in progress (NFR-09).
        exec("PRAGMA journal_mode = WAL")
        migrate()
    }

    deinit { sqlite3_close(db) }

    private func migrate() {
        let version = query("PRAGMA user_version") { $0.int("user_version") }.first ?? 0
        guard version < Db.migrations.count else { return }
        transaction {
            for v in version..<Db.migrations.count {
                for sql in Db.migrations[v] { exec(sql) }
            }
            exec("PRAGMA user_version = \(Db.migrations.count)")
        }
    }

    private func prepare(_ sql: String, _ args: [Any?]) -> OpaquePointer? {
        var stmt: OpaquePointer?
        guard sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK else {
            assertionFailure("SQL error: \(String(cString: sqlite3_errmsg(db))) in \(sql)")
            return nil
        }
        for (i, a) in args.enumerated() {
            let n = Int32(i + 1)
            guard let v = a else { sqlite3_bind_null(stmt, n); continue }
            switch v {
            case let s as String: sqlite3_bind_text(stmt, n, s, -1, SQLITE_TRANSIENT)
            case let b as Bool: sqlite3_bind_int64(stmt, n, b ? 1 : 0)
            case let i as Int: sqlite3_bind_int64(stmt, n, Int64(i))
            case let i as Int64: sqlite3_bind_int64(stmt, n, i)
            case let i as Int32: sqlite3_bind_int64(stmt, n, Int64(i))
            case let d as Double: sqlite3_bind_double(stmt, n, d)
            default: sqlite3_bind_text(stmt, n, "\(v)", -1, SQLITE_TRANSIENT)
            }
        }
        return stmt
    }

    @discardableResult
    func exec(_ sql: String, _ args: [Any?] = []) -> Bool {
        guard let stmt = prepare(sql, args) else { return false }
        defer { sqlite3_finalize(stmt) }
        let rc = sqlite3_step(stmt)
        if rc != SQLITE_DONE && rc != SQLITE_ROW {
            assertionFailure("SQL error: \(String(cString: sqlite3_errmsg(db))) in \(sql)")
            return false
        }
        return true
    }

    func query<T>(_ sql: String, _ args: [Any?] = [], _ map: (Row) -> T) -> [T] {
        guard let stmt = prepare(sql, args) else { return [] }
        defer { sqlite3_finalize(stmt) }
        var columns: [String: Int32] = [:]
        for i in 0..<sqlite3_column_count(stmt) {
            if let name = sqlite3_column_name(stmt, i) { columns[String(cString: name)] = i }
        }
        var out: [T] = []
        while sqlite3_step(stmt) == SQLITE_ROW { out.append(map(Row(stmt: stmt, columns: columns))) }
        return out
    }

    private var depth = 0

    func transaction(_ block: () -> Void) {
        if depth > 0 { block(); return }
        depth += 1
        exec("BEGIN IMMEDIATE")
        block()
        exec("COMMIT")
        depth -= 1
    }

    /// SET-11: keep the database out of iCloud/iTunes backups when the adult turns backups off.
    func setExcludedFromBackup(_ excluded: Bool) {
        for suffix in ["", "-wal", "-shm"] {
            var u = URL(fileURLWithPath: url.path + suffix)
            guard FileManager.default.fileExists(atPath: u.path) else { continue }
            var values = URLResourceValues()
            values.isExcludedFromBackup = excluded
            try? u.setResourceValues(values)
        }
    }
}
