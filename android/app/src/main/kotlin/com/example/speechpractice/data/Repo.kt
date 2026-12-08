package com.example.speechpractice.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Result
import com.example.speechpractice.core.Target
import java.util.UUID

/** The hidden profile that holds a therapist's setup code while it is being made ("For therapists and teachers"). */
const val SETUP_DRAFT_ID = "setup-code-draft"

/** The only code that touches the database (TEC-06). */
class Repo(private val helper: Db, private val clock: () -> Long = System::currentTimeMillis) : TrialSink {
    private val db: SQLiteDatabase get() = helper.writableDatabase

    fun newId(): String = UUID.randomUUID().toString()

    // ---- helpers
    private fun Cursor.str(c: String): String = getString(getColumnIndexOrThrow(c))
    private fun Cursor.strN(c: String): String? = getColumnIndexOrThrow(c).let { if (isNull(it)) null else getString(it) }
    private fun Cursor.long(c: String): Long = getLong(getColumnIndexOrThrow(c))
    private fun Cursor.longN(c: String): Long? = getColumnIndexOrThrow(c).let { if (isNull(it)) null else getLong(it) }
    private fun Cursor.int(c: String): Int = getInt(getColumnIndexOrThrow(c))
    private fun Cursor.bool(c: String) = int(c) != 0
    private fun <T> query(sql: String, vararg args: String, map: Cursor.() -> T): List<T> =
        db.rawQuery(sql, args).use { c -> buildList { while (c.moveToNext()) add(c.map()) } }
    private fun Boolean.i() = if (this) 1 else 0
    private fun Set<String>.joined() = joinToString(",")
    private fun String.set() = split(',').filter { it.isNotBlank() }.toSet()

    // ---- device settings
    fun setting(key: String): String? = query("SELECT value FROM device_settings WHERE key = ?", key) { str("value") }.firstOrNull()
    fun setSetting(key: String, value: String?) {
        if (value == null) db.delete("device_settings", "key = ?", arrayOf(key))
        else db.insertWithOnConflict("device_settings", null, ContentValues().apply { put("key", key); put("value", value) }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ---- profiles
    private fun settingsJson(s: ProfileSettings) = MiniJson.write(
        mapOf(
            "trialsPerGame" to s.trialsPerGame, "repetitions" to s.repetitions, "dailyGoal" to s.dailyGoal,
            "scoringButtons" to s.scoringButtons.code, "writtenWord" to s.writtenWord, "calmMode" to s.calmMode,
            "voiceVolume" to s.voiceVolume.toDouble(), "effectsVolume" to s.effectsVolume.toDouble(),
            "musicVolume" to s.musicVolume.toDouble(), "reviewThreshold" to s.reviewThreshold,
            "voiceTrigger" to s.voiceTrigger, "recordPlayback" to s.recordPlayback, "childSelfCheck" to s.childSelfCheck,
            "firstThen" to s.firstThen,
        ),
    )

    @Suppress("UNCHECKED_CAST")
    private fun parseSettings(json: String): ProfileSettings {
        val m = MiniJson.parse(json) as Map<String, Any?>
        fun n(k: String) = m[k] as? Number
        val d = ProfileSettings()
        return ProfileSettings(
            trialsPerGame = n("trialsPerGame")?.toInt() ?: d.trialsPerGame, repetitions = n("repetitions")?.toInt() ?: d.repetitions,
            dailyGoal = n("dailyGoal")?.toInt() ?: d.dailyGoal,
            scoringButtons = (m["scoringButtons"] as? String)?.let(ScoringMode::parse) ?: d.scoringButtons,
            writtenWord = m["writtenWord"] as? Boolean ?: d.writtenWord, calmMode = m["calmMode"] as? Boolean ?: d.calmMode,
            voiceVolume = n("voiceVolume")?.toFloat() ?: d.voiceVolume, effectsVolume = n("effectsVolume")?.toFloat() ?: d.effectsVolume,
            musicVolume = n("musicVolume")?.toFloat() ?: d.musicVolume, reviewThreshold = n("reviewThreshold")?.toInt() ?: d.reviewThreshold,
            voiceTrigger = m["voiceTrigger"] as? Boolean ?: d.voiceTrigger, recordPlayback = m["recordPlayback"] as? Boolean ?: d.recordPlayback,
            childSelfCheck = m["childSelfCheck"] as? Boolean ?: d.childSelfCheck,
            firstThen = m["firstThen"] as? Boolean ?: d.firstThen,
        )
    }

    private fun Cursor.profile() = Profile(
        id = str("id"), nickname = str("nickname"), avatarId = str("avatar_id"), group = strN("grp"),
        ageBand = AgeBand.parse(strN("age_band")), notes = str("notes"), settings = parseSettings(str("settings")),
        createdAt = long("created_at"), updatedAt = long("updated_at"), lastPlayedAt = longN("last_played_at"), archivedAt = longN("archived_at"),
        theme = strN("theme"), lastActiveDay = strN("last_active_day"), growthLevel = int("growth_level"),
    )

    /** Every child. The therapist's setup code draft ([SETUP_DRAFT_ID]) is not a child, so it is never listed. */
    fun profiles(includeArchived: Boolean = false): List<Profile> =
        query("SELECT * FROM profiles WHERE deleted = 0 AND id != ? ${if (includeArchived) "" else "AND archived_at IS NULL"} ORDER BY COALESCE(last_played_at, created_at) DESC", SETUP_DRAFT_ID) { profile() }

    fun profile(id: String) = query("SELECT * FROM profiles WHERE id = ? AND deleted = 0", id) { profile() }.firstOrNull()

    fun saveProfile(p: Profile) {
        val now = clock()
        val v = ContentValues().apply {
            put("id", p.id); put("nickname", p.nickname.trim()); put("avatar_id", p.avatarId); put("grp", p.group?.trim()?.ifEmpty { null })
            put("age_band", p.ageBand?.code); put("notes", p.notes); put("settings", settingsJson(p.settings.clamped()))
            put("last_played_at", p.lastPlayedAt); put("archived_at", p.archivedAt); put("created_at", p.createdAt); put("updated_at", now); put("deleted", 0)
            put("theme", p.theme); put("last_active_day", p.lastActiveDay); put("growth_level", p.growthLevel.coerceAtLeast(0))
        }
        db.insertWithOnConflict("profiles", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun createProfile(nickname: String, avatarId: String, group: String?, ageBand: AgeBand?): Profile {
        val now = clock()
        val p = Profile(newId(), nickname.trim(), avatarId, group, ageBand, createdAt = now, updatedAt = now)
        saveProfile(p)
        return p
    }

    fun touchProfile(id: String) {
        db.execSQL("UPDATE profiles SET last_played_at = ?, updated_at = ? WHERE id = ?", arrayOf<Any>(clock(), clock(), id))
    }

    /** PRF-07: delete removes the profile and all of its data. */
    fun deleteProfile(id: String) {
        val sessions = query("SELECT DISTINCT session_id FROM session_players WHERE profile_id = ?", id) { str("session_id") }
        db.transaction { deleteProfileRows(id, sessions) }
    }

    private fun SQLiteDatabase.deleteProfileRows(id: String, sessions: List<String>) {
        execSQL("DELETE FROM trials WHERE profile_id = ?", arrayOf(id))
        for (s in sessions) {
            execSQL("DELETE FROM session_players WHERE session_id = ?", arrayOf(s))
            execSQL("DELETE FROM sessions WHERE id = ?", arrayOf(s))
        }
        execSQL("DELETE FROM targets WHERE profile_id = ?", arrayOf(id))
        execSQL("DELETE FROM custom_items WHERE profile_id = ?", arrayOf(id))
        execSQL("DELETE FROM reward_state WHERE profile_id = ?", arrayOf(id))
        execSQL("DELETE FROM new_words_checks WHERE profile_id = ?", arrayOf(id))
        execSQL("DELETE FROM target_history WHERE profile_id = ?", arrayOf(id))
        execSQL("DELETE FROM handover_notes WHERE profile_id = ?", arrayOf(id))
        execSQL("DELETE FROM profiles WHERE id = ?", arrayOf(id))
        // A saved session keeps its other children; one with nobody left is removed.
        for (saved in savedSessions()) {
            if (id !in saved.childIds) continue
            val left = saved.childIds - id
            if (left.isEmpty()) execSQL("DELETE FROM saved_sessions WHERE id = ?", arrayOf(saved.id)) else saveSavedSession(saved.copy(childIds = left))
        }
    }

    /** RPT-08: clear history before a date (local day, exclusive). */
    fun clearHistoryBefore(profileId: String, day: String) {
        val ids = (trials(profileId) + awayTrials(profileId)).filter { it.localDay < day }.map { it.id }
        db.transaction { ids.forEach { execSQL("DELETE FROM trials WHERE id = ?", arrayOf(it)) } }
    }

    // ---- targets
    private fun Cursor.target() = Target(
        id = str("id"), profileId = str("profile_id"), soundId = str("sound_id"), position = Position.parse(str("position")),
        level = Level.parse(str("level")), promptMode = PromptMode.parse(str("prompt_mode")), carrierStemId = strN("carrier_stem_id"),
        weight = int("weight"), excludedSounds = str("excluded_sounds").set(), hiddenItemIds = str("hidden_item_ids").set(),
        syllables = str("syllables").set().mapNotNull { it.toIntOrNull() }.toSet(),
        active = bool("active"), startedAt = long("started_at"), endedAt = longN("ended_at"),
        status = TargetStatus.parse(strN("status")), achievedAt = longN("achieved_at"), listenFirst = bool("listen_first"),
    )

    fun targets(profileId: String): List<Target> =
        query("SELECT * FROM targets WHERE profile_id = ? AND deleted = 0 ORDER BY active DESC, started_at", profileId) { target() }

    fun saveTarget(t: Target) {
        val now = clock()
        val v = ContentValues().apply {
            put("id", t.id); put("profile_id", t.profileId); put("sound_id", t.soundId); put("position", t.position.code)
            put("level", t.level.code); put("prompt_mode", t.promptMode.code); put("carrier_stem_id", t.carrierStemId)
            put("weight", t.weight); put("excluded_sounds", t.excludedSounds.joined()); put("hidden_item_ids", t.hiddenItemIds.joined())
            put("syllables", t.syllables.map { it.toString() }.toSet().joined())
            put("active", t.active.i()); put("started_at", t.startedAt); put("ended_at", t.endedAt)
            put("status", t.status.code); put("achieved_at", t.achievedAt); put("listen_first", t.listenFirst.i())
            put("created_at", t.startedAt); put("updated_at", now); put("deleted", 0)
        }
        db.insertWithOnConflict("targets", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun newTarget(profileId: String, sound: String, position: Position, level: Level, mode: PromptMode, excluded: Set<String> = emptySet()) =
        Target(newId(), profileId, sound, position, level, mode, excludedSounds = excluded, startedAt = clock()).also { saveTarget(it) }

    /** TGT-12: changing sound, position or level ends the old target and starts a new one. */
    fun replaceTarget(old: Target, sound: String, position: Position, level: Level): Target {
        saveTarget(old.copy(active = false, endedAt = clock()))
        return old.copy(id = newId(), soundId = sound, position = position, level = level, active = true, startedAt = clock(), endedAt = null)
            .also { saveTarget(it) }
    }

    fun setTargetActive(t: Target, active: Boolean) = saveTarget(t.copy(active = active, endedAt = if (active) null else clock()))

    /** Empties the therapist's setup code draft. Only ever the draft: a child's targets are never deleted this way. */
    fun clearSetupDraftTargets() = db.execSQL("DELETE FROM targets WHERE profile_id = ?", arrayOf(SETUP_DRAFT_ID))

    // ---- custom items (TGT-10): never exported
    fun customItems(profileId: String): List<CustomItem> = query(
        "SELECT * FROM custom_items WHERE deleted = 0 AND (profile_id = ? OR profile_id IS NULL)", profileId,
    ) { CustomItem(str("id"), strN("profile_id"), str("text"), str("sound_id"), Position.parse(str("position")), str("image")) }

    fun saveCustomItem(c: CustomItem) {
        val now = clock()
        db.insertWithOnConflict("custom_items", null, ContentValues().apply {
            put("id", c.id); put("profile_id", c.profileId); put("text", c.text.trim()); put("sound_id", c.soundId)
            put("position", c.position.code); put("image", c.image); put("created_at", now); put("updated_at", now); put("deleted", 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteCustomItem(id: String) = db.execSQL("UPDATE custom_items SET deleted = 1, updated_at = ? WHERE id = ?", arrayOf<Any>(clock(), id))

    // ---- sessions and trials
    fun startSession(s: Session) = db.transaction {
        val now = clock()
        insert("sessions", null, ContentValues().apply {
            put("id", s.id); put("game_id", s.gameId); put("theme_id", s.themeId); put("started_at", s.startedAt)
            put("scored", s.scored.i()); put("scoring_mode", s.scoringMode.code); put("note", s.note)
            put("app_version", s.appVersion); put("content_version", s.contentVersion); put("created_at", now); put("updated_at", now)
        })
        s.players.forEachIndexed { seat, pid ->
            insert("session_players", null, ContentValues().apply { put("session_id", s.id); put("seat", seat); put("profile_id", pid) })
        }
    }

    /** Writes finished sessions and their trials in one go (demo data for testers, see DemoData). */
    fun importHistory(sessions: List<Session>, trials: List<Trial>) = db.transaction {
        for (s in sessions) {
            startSession(s)
            execSQL("UPDATE sessions SET ended_at = ?, end_reason = ? WHERE id = ?", arrayOf<Any?>(s.endedAt, s.endReason, s.id))
        }
        trials.forEach { write(it) }
    }

    fun endSession(id: String, reason: String) =
        db.execSQL("UPDATE sessions SET ended_at = ?, end_reason = ?, updated_at = ? WHERE id = ?", arrayOf<Any>(clock(), reason, clock(), id))

    fun setSessionNote(id: String, note: String) =
        db.execSQL("UPDATE sessions SET note = ?, updated_at = ? WHERE id = ?", arrayOf<Any>(note, clock(), id))

    private fun Cursor.session() = Session(
        id = str("id"), gameId = str("game_id"), themeId = str("theme_id"), startedAt = long("started_at"), endedAt = longN("ended_at"),
        endReason = strN("end_reason"), scored = bool("scored"), scoringMode = ScoringMode.parse(str("scoring_mode")), note = str("note"),
        appVersion = str("app_version"), contentVersion = str("content_version"), players = emptyList(),
    )

    /** Update Brief 4, 3.6: each saved session's game and times, started in [fromMs, toMs), for the anonymous usage counts. */
    fun sessionTimes(fromMs: Long, toMs: Long): List<com.example.speechpractice.core.Usage.SessionTime> = query(
        "SELECT game_id, started_at, ended_at FROM sessions WHERE deleted = 0 AND started_at >= ? AND started_at < ?", fromMs.toString(), toMs.toString(),
    ) { com.example.speechpractice.core.Usage.SessionTime(str("game_id"), long("started_at"), longN("ended_at")) }

    fun sessionsFor(profileId: String): List<Session> = query(
        "SELECT s.* FROM sessions s JOIN session_players p ON p.session_id = s.id WHERE p.profile_id = ? AND s.deleted = 0", profileId,
    ) { session() }.map { s -> s.copy(players = query("SELECT profile_id FROM session_players WHERE session_id = ? ORDER BY seat", s.id) { strN("profile_id") ?: "guest" }) }

    override fun write(trial: Trial) {
        val now = clock()
        db.insertOrThrow("trials", null, ContentValues().apply {
            put("id", trial.id); put("session_id", trial.sessionId); put("profile_id", trial.profileId); put("target_id", trial.targetId)
            put("item_id", trial.itemId); put("custom_item_id", trial.customItemId); put("item_text", trial.itemText)
            put("sound_id", trial.soundId); put("position", trial.position.code); put("level", trial.level.code)
            put("prompt_mode", trial.promptMode.code); put("model_played", trial.modelPlayed.i()); put("repetition_index", trial.repetitionIndex)
            put("is_retry", trial.isRetry.i()); put("result", trial.result.code); put("completed_by", trial.completedBy.code)
            put("presented_at", trial.presentedAt); put("completed_at", trial.completedAt); put("scored_at", trial.scoredAt)
            put("score_edited", trial.scoreEdited.i()); put("tz_offset_min", trial.tzOffsetMin); put("game_id", trial.gameId)
            put("seat", trial.seat); put("source", trial.source.code); put("self_check", trial.selfCheck.code)
            put("created_at", now); put("updated_at", now)
        })
        // Keeps "last active day" current for the welcome back and the session planner.
        db.execSQL(
            "UPDATE profiles SET last_active_day = ? WHERE id = ? AND (last_active_day IS NULL OR last_active_day < ?)",
            arrayOf<Any>(trial.localDay, trial.profileId, trial.localDay),
        )
    }

    override fun rescore(trialId: String, result: Result, scoredAt: Long) =
        db.execSQL("UPDATE trials SET result = ?, scored_at = ?, score_edited = 1, updated_at = ? WHERE id = ?", arrayOf<Any>(result.code, scoredAt, clock(), trialId))

    /**
     * In-app practice: every trial except practice logged away from the screen, which is kept out of practice accuracy
     * and read with [awayTrials]. Both count towards the daily goal and rewards ([trialsSince]).
     */
    fun trials(profileId: String): List<Trial> = trialRows("source != 'away_from_screen'", profileId)

    /** Practice the grown-up logged away from the screen (Update Brief 4, 2.2). */
    fun awayTrials(profileId: String): List<Trial> = trialRows("source = 'away_from_screen'", profileId)

    private fun trialRows(where: String, profileId: String): List<Trial> = query("SELECT * FROM trials WHERE profile_id = ? AND deleted = 0 AND $where ORDER BY completed_at", profileId) {
        Trial(
            id = str("id"), sessionId = str("session_id"), profileId = str("profile_id"), targetId = str("target_id"), itemId = strN("item_id"),
            customItemId = strN("custom_item_id"), itemText = str("item_text"), soundId = str("sound_id"), position = Position.parse(str("position")),
            level = Level.parse(str("level")), promptMode = PromptMode.parse(str("prompt_mode")), modelPlayed = bool("model_played"),
            repetitionIndex = int("repetition_index"), isRetry = bool("is_retry"), result = Result.parse(str("result")),
            completedBy = CompletedBy.parse(str("completed_by")), presentedAt = long("presented_at"), completedAt = long("completed_at"),
            scoredAt = longN("scored_at"), scoreEdited = bool("score_edited"), tzOffsetMin = int("tz_offset_min"), gameId = str("game_id"), seat = int("seat"),
            source = TrialSource.parse(strN("source")), selfCheck = SelfCheck.parse(strN("self_check")),
        )
    }

    /** The local day of a child's first practice of any kind, or null if they haven't practised yet. */
    /** The local day of the child's latest practice, or null if they have none. */
    fun lastPracticeDay(profileId: String): String? =
        query("SELECT completed_at, tz_offset_min FROM trials WHERE profile_id = ? AND deleted = 0 ORDER BY completed_at DESC LIMIT 1", profileId) {
            Dates.localDay(long("completed_at"), int("tz_offset_min"))
        }.firstOrNull()

    fun firstPracticeDay(profileId: String): String? =
        query("SELECT completed_at, tz_offset_min FROM trials WHERE profile_id = ? AND deleted = 0 ORDER BY completed_at LIMIT 1", profileId) {
            Dates.localDay(long("completed_at"), int("tz_offset_min"))
        }.firstOrNull()

    /** Trials today for the daily goal, counted in SQL so the hub stays fast with large histories. */
    fun trialsSince(profileId: String, sinceMs: Long): Int =
        query("SELECT COUNT(*) AS n FROM trials WHERE profile_id = ? AND completed_at >= ? AND deleted = 0", profileId, sinceMs.toString()) { int("n") }.first()

    // ---- rewards
    @Suppress("UNCHECKED_CAST")
    fun rewards(profileId: String): RewardState {
        val json = query("SELECT data FROM reward_state WHERE profile_id = ?", profileId) { str("data") }.firstOrNull() ?: return RewardState(profileId)
        val m = MiniJson.parse(json) as Map<String, Any?>
        fun strs(k: String) = (m[k] as? List<Any?>)?.map { it.toString() } ?: emptyList()
        return RewardState(
            profileId = profileId, stars = (m["stars"] as? Number)?.toInt() ?: 0, stickers = strs("stickers"),
            completedGames = (m["completedGames"] as? Number)?.toInt() ?: 0, currentWorld = (m["currentWorld"] as? Number)?.toInt() ?: 0,
            equippedItem = m["equippedItem"] as? String, goalDays = strs("goalDays").toSet(),
            placements = (m["placements"] as? List<Any?>)?.map {
                val p = it as Map<String, Any?>
                StickerPlacement(p["s"] as String, (p["x"] as Number).toFloat(), (p["y"] as Number).toFloat(), (p["p"] as Number).toInt())
            } ?: emptyList(),
            stickerDay = m["stickerDay"] as? String, stickersToday = (m["stickersToday"] as? Number)?.toInt() ?: 0,
        )
    }

    fun saveRewards(r: RewardState) {
        val json = MiniJson.write(
            mapOf(
                "stars" to r.stars, "stickers" to r.stickers, "completedGames" to r.completedGames, "currentWorld" to r.currentWorld,
                "equippedItem" to r.equippedItem, "goalDays" to r.goalDays.toList(),
                "placements" to r.placements.map { mapOf("s" to it.sticker, "x" to it.x.toDouble(), "y" to it.y.toDouble(), "p" to it.page) },
                "stickerDay" to r.stickerDay, "stickersToday" to r.stickersToday,
            ),
        )
        db.insertWithOnConflict("reward_state", null, ContentValues().apply {
            put("profile_id", r.profileId); put("data", json); put("updated_at", clock())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ---- new words checks (kept apart from practice trials, never counted in practice accuracy)
    fun saveCheckResult(r: NewWordsCheckResult) {
        val now = clock()
        db.insertWithOnConflict("new_words_checks", null, ContentValues().apply {
            put("id", r.id); put("profile_id", r.profileId); put("target_id", r.targetId); put("sound_id", r.soundId)
            put("position", r.position.code); put("word", r.word); put("result", r.result.code); put("completed_at", r.completedAt)
            put("tz_offset_min", r.tzOffsetMin); put("created_at", now); put("updated_at", now); put("deleted", 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun checkResults(profileId: String): List<NewWordsCheckResult> =
        query("SELECT * FROM new_words_checks WHERE profile_id = ? AND deleted = 0 ORDER BY completed_at", profileId) {
            NewWordsCheckResult(
                id = str("id"), profileId = str("profile_id"), targetId = str("target_id"), soundId = str("sound_id"),
                position = Position.parse(str("position")), word = str("word"), result = Result.parse(str("result")),
                completedAt = long("completed_at"), tzOffsetMin = int("tz_offset_min"),
            )
        }

    // ---- target history
    fun addHistory(e: TargetHistoryEntry) {
        val now = clock()
        db.insertWithOnConflict("target_history", null, ContentValues().apply {
            put("id", e.id); put("profile_id", e.profileId); put("target_id", e.targetId); put("description", e.description)
            put("origin", e.origin.code); put("at", e.at); put("tz_offset_min", e.tzOffsetMin)
            put("created_at", now); put("updated_at", now); put("deleted", 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun history(profileId: String): List<TargetHistoryEntry> =
        query("SELECT * FROM target_history WHERE profile_id = ? AND deleted = 0 ORDER BY at", profileId) {
            TargetHistoryEntry(
                id = str("id"), profileId = str("profile_id"), targetId = strN("target_id"), description = str("description"),
                origin = HistoryOrigin.parse(str("origin")), at = long("at"), tzOffsetMin = int("tz_offset_min"),
            )
        }

    // ---- handover notes ("Notes for the next adult"); dismissed notes are archived, never deleted
    fun saveHandoverNote(n: HandoverNote) {
        val now = clock()
        db.insertWithOnConflict("handover_notes", null, ContentValues().apply {
            put("id", n.id); put("profile_id", n.profileId); put("text", n.text.trim().take(HandoverNote.MAX_TEXT)); put("author", n.author.trim())
            put("at", n.at); put("tz_offset_min", n.tzOffsetMin); put("archived_at", n.archivedAt)
            put("created_at", n.at); put("updated_at", now); put("deleted", 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun handoverNotes(profileId: String, includeArchived: Boolean = false): List<HandoverNote> = query(
        "SELECT * FROM handover_notes WHERE profile_id = ? AND deleted = 0 ${if (includeArchived) "" else "AND archived_at IS NULL"} ORDER BY at DESC", profileId,
    ) {
        HandoverNote(
            id = str("id"), profileId = str("profile_id"), text = str("text"), author = str("author"), at = long("at"),
            tzOffsetMin = int("tz_offset_min"), archivedAt = longN("archived_at"),
        )
    }

    // ---- saved sessions (session planner)
    fun savedSessions(): List<SavedSession> = query("SELECT * FROM saved_sessions WHERE deleted = 0 ORDER BY name COLLATE NOCASE") {
        SavedSession(str("id"), str("name"), str("child_ids").split(',').filter { it.isNotBlank() }, str("game_id"))
    }

    fun saveSavedSession(s: SavedSession) {
        val now = clock()
        val created = query("SELECT created_at FROM saved_sessions WHERE id = ?", s.id) { long("created_at") }.firstOrNull() ?: now
        db.insertWithOnConflict("saved_sessions", null, ContentValues().apply {
            put("id", s.id); put("name", s.name.trim().take(SavedSession.MAX_NAME)); put("child_ids", s.childIds.take(SavedSession.MAX_CHILDREN).joinToString(","))
            put("game_id", s.gameId); put("created_at", created); put("updated_at", now); put("deleted", 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteSavedSession(id: String) = db.execSQL("UPDATE saved_sessions SET deleted = 1, updated_at = ? WHERE id = ?", arrayOf<Any>(clock(), id))

    /** A child's latest practice session for the planner's picker: its day and the words practised in it (as SessionPlanner.lastSession). */
    fun lastSession(profileId: String): SessionPlanner.LastSession? = query(
        "SELECT MAX(completed_at) AS at, MAX(tz_offset_min) AS tz, COUNT(*) AS n FROM trials WHERE profile_id = ? AND deleted = 0 " +
            "AND source = 'game' GROUP BY session_id ORDER BY at DESC LIMIT 1",
        profileId,
    ) { SessionPlanner.LastSession(Dates.localDay(long("at"), int("tz")), int("n")) }.firstOrNull()

    // ---- grown-up settings (device-wide)
    fun adultSettings(): AdultSettings = AdultSettings.fromMap { setting(it) }

    fun saveAdultSettings(a: AdultSettings) = db.transaction { for ((k, v) in a.toMap()) setSetting(k, v) }

    // ---- entitlements and content packs
    fun entitlements(): List<Entitlement> =
        query("SELECT * FROM entitlements WHERE deleted = 0") { Entitlement(str("type"), str("source"), longN("valid_until")) }

    /** What the store says is owned replaces whatever was recorded from the store before. */
    fun setStoreEntitlement(type: String?, validUntil: Long? = null) {
        val now = clock()
        db.execSQL("UPDATE entitlements SET deleted = 1, updated_at = ? WHERE source = 'store' AND deleted = 0", arrayOf<Any>(now))
        if (type.isNullOrEmpty()) return
        db.insert("entitlements", null, ContentValues().apply {
            put("id", newId()); put("type", type); put("source", "store"); if (validUntil != null) put("valid_until", validUntil)
            put("created_at", now); put("updated_at", now); put("deleted", 0)
        })
    }

    fun recordContentPack(pack: ContentPack) = db.insertWithOnConflict("content_packs", null, ContentValues().apply {
        put("id", pack.id); put("locale", pack.locale); put("version", pack.version); put("installed_at", clock())
    }, SQLiteDatabase.CONFLICT_IGNORE)

    // ---- moving children to another device (Update Brief 4, 3.3)
    private fun Cursor.moveRow(): MoveRow = LinkedHashMap<String, Any?>().also { m ->
        for (i in 0 until columnCount) m[getColumnName(i)] = when (getType(i)) {
            Cursor.FIELD_TYPE_NULL -> null
            Cursor.FIELD_TYPE_INTEGER -> getLong(i)
            Cursor.FIELD_TYPE_FLOAT -> getDouble(i)
            else -> getString(i)
        }
    }

    private fun moveRows(sql: String, args: List<String>): List<MoveRow> =
        db.rawQuery(sql, args.toTypedArray()).use { c -> buildList { while (c.moveToNext()) add(c.moveRow()) } }

    /** Every record of these children, for a profile file. Rewards go in the plain form both apps read. */
    fun exportRows(profileIds: Collection<String>): MoveTables {
        val ids = profileIds.distinct().filter { it != SETUP_DRAFT_ID }
        val q = ids.joinToString(",") { "?" }
        fun own(table: String) = moveRows("SELECT * FROM $table WHERE deleted = 0 AND profile_id IN ($q)", ids)
        return linkedMapOf(
            "profiles" to moveRows("SELECT * FROM profiles WHERE deleted = 0 AND id IN ($q)", ids),
            "targets" to own("targets"),
            "target_history" to own("target_history"),
            "custom_items" to moveRows(
                "SELECT * FROM custom_items WHERE deleted = 0 AND (profile_id IN ($q) OR id IN (SELECT custom_item_id FROM trials WHERE profile_id IN ($q)))", ids + ids,
            ),
            "sessions" to moveRows(
                "SELECT * FROM sessions WHERE deleted = 0 AND id IN (SELECT session_id FROM session_players WHERE profile_id IN ($q) " +
                    "UNION SELECT session_id FROM trials WHERE profile_id IN ($q))", ids + ids,
            ),
            "session_players" to moveRows("SELECT * FROM session_players WHERE profile_id IN ($q)", ids),
            "trials" to own("trials"),
            "new_words_checks" to own("new_words_checks"),
            "handover_notes" to own("handover_notes"),
            "reward_state" to ids.mapNotNull { id ->
                val at = query("SELECT updated_at FROM reward_state WHERE profile_id = ?", id) { long("updated_at") }.firstOrNull() ?: return@mapNotNull null
                ProfileMove.rewardRow(rewards(id), at)
            },
        )
    }

    private val tableColumns = HashMap<String, Set<String>>()
    private fun columnsOf(table: String) = tableColumns.getOrPut(table) { query("PRAGMA table_info($table)") { str("name") }.toSet() }

    /** Adds a row as it is; columns this version doesn't know are left out. [conflict]: ignore (keep what's here) or replace. */
    private fun SQLiteDatabase.addRow(table: String, row: MoveRow, conflict: Int) {
        val known = columnsOf(table)
        val cv = ContentValues()
        for ((k, v) in row) if (k in known) when (v) {
            null -> cv.putNull(k)
            is String -> cv.put(k, v)
            is Long -> cv.put(k, v)
            is Int -> cv.put(k, v)
            is Double -> cv.put(k, v)
            is Boolean -> cv.put(k, v.i())
            is Number -> cv.put(k, v.toLong())
            else -> cv.put(k, v.toString())
        }
        insertWithOnConflict(table, null, cv, conflict)
    }

    /**
     * Adds one child's records from a profile file, already prepared by [ProfileMove] (a copy has new ids; a merge has
     * the local child's id). Only adds: records already here are kept. On a merge the newest targets are kept: when the
     * file's are newer, the targets here are ended (kept with their data); when not, the file's are added as ended.
     * Rewards never go down. Returns the child's id.
     */
    fun importChild(rows: MoveTables, mergeInto: Profile?, historyLine: String, tzOffsetMin: Int): String = db.transaction {
        val now = clock()
        val incoming = rows["profiles"]?.firstOrNull() ?: throw ProfileMove.NotAFile()
        val pid = mergeInto?.id ?: incoming["id"] as? String ?: throw ProfileMove.NotAFile()
        val incomingTargets = rows["targets"].orEmpty()
        val newer = mergeInto == null || ProfileMove.incomingTargetsNewer(targets(pid), incomingTargets)
        for (table in ProfileMove.TABLES) {
            val list = rows[table].orEmpty()
            when (table) {
                "profiles" -> if (mergeInto == null) list.forEach { addRow(table, it, SQLiteDatabase.CONFLICT_IGNORE) } else {
                    val here = profile(pid) ?: mergeInto
                    fun n(k: String) = (incoming[k] as? Number)?.toLong()
                    saveProfile(here.copy(
                        growthLevel = maxOf(here.growthLevel, n("growth_level")?.toInt() ?: 0),
                        lastActiveDay = listOfNotNull(here.lastActiveDay, incoming["last_active_day"] as? String).maxOrNull(),
                        lastPlayedAt = listOfNotNull(here.lastPlayedAt, n("last_played_at")).maxOrNull(),
                    ))
                }
                "targets" -> for (r in list) {
                    val id = r["id"] as? String ?: continue
                    val existing = this@Repo.query("SELECT updated_at FROM targets WHERE id = ?", id) { long("updated_at") }.firstOrNull()
                    val row = if (newer) r else r + mapOf("active" to 0L, "ended_at" to (r["ended_at"] ?: now))
                    if (existing == null) addRow(table, row, SQLiteDatabase.CONFLICT_IGNORE)
                    else if (newer && ((r["updated_at"] as? Number)?.toLong() ?: 0L) > existing) addRow(table, row, SQLiteDatabase.CONFLICT_REPLACE)
                }
                "reward_state" -> list.firstOrNull()?.let { r ->
                    val theirs = ProfileMove.rewardsFrom(r, pid)
                    saveRewards(if (mergeInto == null) theirs else ProfileMove.mergeRewards(rewards(pid), theirs))
                }
                else -> list.forEach { addRow(table, it, SQLiteDatabase.CONFLICT_IGNORE) }
            }
        }
        if (mergeInto != null && newer) {
            val keep = incomingTargets.mapNotNull { it["id"] as? String }.toSet()
            for (t in targets(pid)) if (t.active && t.id !in keep) saveTarget(t.copy(active = false, endedAt = t.endedAt ?: now))
        }
        addHistory(TargetHistoryEntry(newId(), pid, null, historyLine, HistoryOrigin.MANUAL, now, tzOffsetMin))
        pid
    }

    /** SET-12: delete all data on this device. */
    fun deleteEverything() = db.transaction {
        for (t in listOf(
            "trials", "session_players", "sessions", "targets", "custom_items", "reward_state", "profiles", "device_settings",
            "new_words_checks", "target_history", "handover_notes", "saved_sessions",
        )) execSQL("DELETE FROM $t")
    }

    private inline fun <T> SQLiteDatabase.transaction(block: SQLiteDatabase.() -> T): T {
        beginTransaction()
        try {
            val r = block()
            setTransactionSuccessful()
            return r
        } finally {
            endTransaction()
        }
    }
}
