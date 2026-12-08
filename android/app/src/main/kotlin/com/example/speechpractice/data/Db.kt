package com.example.speechpractice.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * On-device SQLite database (TEC-07). Every record has a UUID, created/updated times and a
 * soft-delete flag so P3 cloud sync needs no schema rewrite. Migrations are numbered and must
 * never be edited once released: add a new step instead (NFR-12).
 */
class Db(context: Context, name: String? = NAME) : SQLiteOpenHelper(context, name, null, MIGRATIONS.size) {
    companion object {
        const val NAME = "speech-practice.db"

        private const val COMMON = "created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, deleted INTEGER NOT NULL DEFAULT 0"

        /** MIGRATIONS[i] upgrades schema version i to i + 1. */
        val MIGRATIONS: List<List<String>> = listOf(
            listOf(
                """CREATE TABLE profiles (id TEXT PRIMARY KEY, nickname TEXT NOT NULL, avatar_id TEXT NOT NULL, grp TEXT,
                   age_band TEXT, notes TEXT NOT NULL DEFAULT '', settings TEXT NOT NULL, last_played_at INTEGER,
                   archived_at INTEGER, $COMMON)""",
                """CREATE TABLE targets (id TEXT PRIMARY KEY, profile_id TEXT NOT NULL, sound_id TEXT NOT NULL, position TEXT NOT NULL,
                   level TEXT NOT NULL, prompt_mode TEXT NOT NULL, carrier_stem_id TEXT, weight INTEGER NOT NULL DEFAULT 1,
                   excluded_sounds TEXT NOT NULL DEFAULT '', hidden_item_ids TEXT NOT NULL DEFAULT '', active INTEGER NOT NULL,
                   started_at INTEGER NOT NULL, ended_at INTEGER, $COMMON)""",
                "CREATE INDEX targets_profile ON targets(profile_id)",
                """CREATE TABLE custom_items (id TEXT PRIMARY KEY, profile_id TEXT, text TEXT NOT NULL, sound_id TEXT NOT NULL,
                   position TEXT NOT NULL, image TEXT NOT NULL, image_path TEXT, audio_path TEXT, $COMMON)""",
                """CREATE TABLE sessions (id TEXT PRIMARY KEY, game_id TEXT NOT NULL, theme_id TEXT NOT NULL, started_at INTEGER NOT NULL,
                   ended_at INTEGER, end_reason TEXT, scored INTEGER NOT NULL, scoring_mode TEXT NOT NULL, note TEXT NOT NULL DEFAULT '',
                   app_version TEXT NOT NULL, content_version TEXT NOT NULL, $COMMON)""",
                """CREATE TABLE session_players (session_id TEXT NOT NULL, seat INTEGER NOT NULL, profile_id TEXT, guest_icon TEXT,
                   PRIMARY KEY (session_id, seat))""",
                """CREATE TABLE trials (id TEXT PRIMARY KEY, session_id TEXT NOT NULL, profile_id TEXT NOT NULL, target_id TEXT NOT NULL,
                   item_id TEXT, custom_item_id TEXT, item_text TEXT NOT NULL, sound_id TEXT NOT NULL, position TEXT NOT NULL,
                   level TEXT NOT NULL, prompt_mode TEXT NOT NULL, model_played INTEGER NOT NULL, repetition_index INTEGER NOT NULL,
                   is_retry INTEGER NOT NULL, result TEXT NOT NULL, completed_by TEXT NOT NULL, presented_at INTEGER NOT NULL,
                   completed_at INTEGER NOT NULL, scored_at INTEGER, score_edited INTEGER NOT NULL DEFAULT 0,
                   tz_offset_min INTEGER NOT NULL, game_id TEXT NOT NULL, seat INTEGER NOT NULL DEFAULT 0, $COMMON)""",
                "CREATE INDEX trials_profile_time ON trials(profile_id, completed_at)",
                "CREATE INDEX trials_session ON trials(session_id)",
                "CREATE TABLE reward_state (profile_id TEXT PRIMARY KEY, data TEXT NOT NULL, updated_at INTEGER NOT NULL)",
                "CREATE TABLE device_settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)",
                "CREATE TABLE content_packs (id TEXT PRIMARY KEY, locale TEXT NOT NULL, version TEXT NOT NULL, installed_at INTEGER NOT NULL)",
                """CREATE TABLE entitlements (id TEXT PRIMARY KEY, type TEXT NOT NULL, source TEXT NOT NULL, valid_until INTEGER, $COMMON)""",
            ),
            listOf(
                // Word lengths ticked for a target ("1,2"); empty = the starting ticks for the child's age.
                "ALTER TABLE targets ADD COLUMN syllables TEXT NOT NULL DEFAULT ''",
            ),
            listOf(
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
                """CREATE TABLE new_words_checks (id TEXT PRIMARY KEY, profile_id TEXT NOT NULL, target_id TEXT NOT NULL, sound_id TEXT NOT NULL,
                   position TEXT NOT NULL, word TEXT NOT NULL, result TEXT NOT NULL, completed_at INTEGER NOT NULL, tz_offset_min INTEGER NOT NULL, $COMMON)""",
                "CREATE INDEX new_words_checks_profile ON new_words_checks(profile_id, completed_at)",
                """CREATE TABLE target_history (id TEXT PRIMARY KEY, profile_id TEXT NOT NULL, target_id TEXT, description TEXT NOT NULL,
                   origin TEXT NOT NULL, at INTEGER NOT NULL, tz_offset_min INTEGER NOT NULL, $COMMON)""",
                "CREATE INDEX target_history_profile ON target_history(profile_id, at)",
                """CREATE TABLE handover_notes (id TEXT PRIMARY KEY, profile_id TEXT NOT NULL, text TEXT NOT NULL, author TEXT NOT NULL DEFAULT '',
                   at INTEGER NOT NULL, tz_offset_min INTEGER NOT NULL, archived_at INTEGER, $COMMON)""",
                "CREATE INDEX handover_notes_profile ON handover_notes(profile_id, at)",
                "CREATE TABLE saved_sessions (id TEXT PRIMARY KEY, name TEXT NOT NULL, child_ids TEXT NOT NULL, game_id TEXT NOT NULL, $COMMON)",
                // The last day each child practised, worked out from the trials already on the device.
                """UPDATE profiles SET last_active_day = (SELECT date(MAX(t.completed_at + t.tz_offset_min * 60000) / 1000, 'unixepoch')
                   FROM trials t WHERE t.profile_id = profiles.id AND t.deleted = 0)""",
            ),
        )
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.enableWriteAheadLogging() // a crash or flat battery loses at most the trial in progress (NFR-09)
    }

    override fun onCreate(db: SQLiteDatabase) = onUpgrade(db, 0, MIGRATIONS.size)

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        for (v in oldVersion until newVersion) for (sql in MIGRATIONS[v]) db.execSQL(sql)
    }
}
