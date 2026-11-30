package com.example.speechpractice.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Result
import com.example.speechpractice.core.Target
import java.util.UUID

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
            "voiceTrigger" to s.voiceTrigger, "recordPlayback" to s.recordPlayback,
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
        )
    }

    private fun Cursor.profile() = Profile(
        id = str("id"), nickname = str("nickname"), avatarId = str("avatar_id"), group = strN("grp"),
        ageBand = AgeBand.parse(strN("age_band")), notes = str("notes"), settings = parseSettings(str("settings")),
        createdAt = long("created_at"), updatedAt = long("updated_at"), lastPlayedAt = longN("last_played_at"), archivedAt = longN("archived_at"),
    )

    fun profiles(includeArchived: Boolean = false): List<Profile> =
        query("SELECT * FROM profiles WHERE deleted = 0 ${if (includeArchived) "" else "AND archived_at IS NULL"} ORDER BY COALESCE(last_played_at, created_at) DESC") { profile() }

    fun profile(id: String) = query("SELECT * FROM profiles WHERE id = ? AND deleted = 0", id) { profile() }.firstOrNull()

    fun saveProfile(p: Profile) {
        val now = clock()
        val v = ContentValues().apply {
            put("id", p.id); put("nickname", p.nickname.trim()); put("avatar_id", p.avatarId); put("grp", p.group?.trim()?.ifEmpty { null })
            put("age_band", p.ageBand?.code); put("notes", p.notes); put("settings", settingsJson(p.settings.clamped()))
            put("last_played_at", p.lastPlayedAt); put("archived_at", p.archivedAt); put("created_at", p.createdAt); put("updated_at", now); put("deleted", 0)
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
        execSQL("DELETE FROM profiles WHERE id = ?", arrayOf(id))
    }

    /** RPT-08: clear history before a date (local day, exclusive). */
    fun clearHistoryBefore(profileId: String, day: String) {
        val ids = trials(profileId).filter { it.localDay < day }.map { it.id }
        db.transaction { ids.forEach { execSQL("DELETE FROM trials WHERE id = ?", arrayOf(it)) } }
    }

    // ---- targets
    private fun Cursor.target() = Target(
        id = str("id"), profileId = str("profile_id"), soundId = str("sound_id"), position = Position.parse(str("position")),
        level = Level.parse(str("level")), promptMode = PromptMode.parse(str("prompt_mode")), carrierStemId = strN("carrier_stem_id"),
        weight = int("weight"), excludedSounds = str("excluded_sounds").set(), hiddenItemIds = str("hidden_item_ids").set(),
        syllables = str("syllables").set().mapNotNull { it.toIntOrNull() }.toSet(),
        active = bool("active"), startedAt = long("started_at"), endedAt = longN("ended_at"),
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
            put("seat", trial.seat); put("created_at", now); put("updated_at", now)
        })
    }

    override fun rescore(trialId: String, result: Result, scoredAt: Long) =
        db.execSQL("UPDATE trials SET result = ?, scored_at = ?, score_edited = 1, updated_at = ? WHERE id = ?", arrayOf<Any>(result.code, scoredAt, clock(), trialId))

    fun trials(profileId: String): List<Trial> = query("SELECT * FROM trials WHERE profile_id = ? AND deleted = 0 ORDER BY completed_at", profileId) {
        Trial(
            id = str("id"), sessionId = str("session_id"), profileId = str("profile_id"), targetId = str("target_id"), itemId = strN("item_id"),
            customItemId = strN("custom_item_id"), itemText = str("item_text"), soundId = str("sound_id"), position = Position.parse(str("position")),
            level = Level.parse(str("level")), promptMode = PromptMode.parse(str("prompt_mode")), modelPlayed = bool("model_played"),
            repetitionIndex = int("repetition_index"), isRetry = bool("is_retry"), result = Result.parse(str("result")),
            completedBy = CompletedBy.parse(str("completed_by")), presentedAt = long("presented_at"), completedAt = long("completed_at"),
            scoredAt = longN("scored_at"), scoreEdited = bool("score_edited"), tzOffsetMin = int("tz_offset_min"), gameId = str("game_id"), seat = int("seat"),
        )
    }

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

    /** SET-12: delete all data on this device. */
    fun deleteEverything() = db.transaction {
        for (t in listOf("trials", "session_players", "sessions", "targets", "custom_items", "reward_state", "profiles", "device_settings")) execSQL("DELETE FROM $t")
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
