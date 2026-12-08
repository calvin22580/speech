import Foundation
import SpeechCore

/// Device-level setting keys (same as Android).
enum SettingKey {
    static let setupDone = "setup_done"
    static let barSide = "scoring_bar_side" // left | right (SET-08)
    static let pin = "pin" // salted hash (SET-09)
    static let pinRecovery = "pin_recovery"
    static let switching = "profile_switching" // children | adults (SET-10)
    static let backups = "backups" // on | off (SET-11)
    static let reminderHour = "reminder_hour" // hour of the day for the daily practice reminder, or absent for none
    static let lockedProfile = "locked_profile" // PRF-05
    static let lastProfile = "last_profile"
    static func seenGame(_ profileId: String, _ gameId: String) -> String { "seen:\(profileId):\(gameId)" }
    static let coachAuto = "coach_auto" // off once "Don't show again" is pressed on a coaching card; absent = on
    static func coachShown(_ soundId: String) -> String { "coach_shown:\(soundId)" }
    static let sessionScored = "session_scored" // off when planned sessions start without grown-up scoring; absent = on
}

/// The hidden profile that holds a therapist's setup code while it is being made ("For therapists and teachers").
let setupDraftId = "setup-code-draft"

/// Device settings that hold the therapist's note, name and review date while a setup code is being made.
enum DraftKey {
    static let note = "setup_draft_note"
    static let name = "setup_draft_name"
    static let review = "setup_draft_review"
}

/// All reads and writes of local data. Trials are written the moment they complete (ENG-10).
final class Repo: TrialSink {
    let db: Db
    private let clock: () -> Int64

    init(db: Db, clock: @escaping () -> Int64 = Dates.nowMs) {
        self.db = db
        self.clock = clock
    }

    func newId() -> String { UUID().uuidString.lowercased() }

    private func joined(_ s: Set<String>) -> String { s.sorted().joined(separator: ",") }
    private func set(_ s: String) -> Set<String> { Set(s.split(separator: ",").map(String.init).filter { !$0.isEmpty }) }

    // MARK: device settings

    func setting(_ key: String) -> String? { db.query("SELECT value FROM device_settings WHERE key = ?", [key]) { $0.str("value") }.first }

    func setSetting(_ key: String, _ value: String?) {
        if let value { db.exec("INSERT OR REPLACE INTO device_settings (key, value) VALUES (?, ?)", [key, value]) }
        else { db.exec("DELETE FROM device_settings WHERE key = ?", [key]) }
    }

    // MARK: profiles

    private func settingsJson(_ s: ProfileSettings) -> String {
        (try? String(decoding: JSONEncoder().encode(s.clamped()), as: UTF8.self)) ?? "{}"
    }

    private func parseSettings(_ json: String) -> ProfileSettings {
        (try? JSONDecoder().decode(ProfileSettings.self, from: Data(json.utf8))) ?? ProfileSettings()
    }

    private func profile(_ r: Row) -> Profile {
        Profile(id: r.str("id"), nickname: r.str("nickname"), avatarId: r.str("avatar_id"), group: r.strN("grp"),
                ageBand: r.strN("age_band").flatMap(AgeBand.init(rawValue:)), notes: r.str("notes"), settings: parseSettings(r.str("settings")),
                createdAt: r.long("created_at"), updatedAt: r.long("updated_at"), lastPlayedAt: r.longN("last_played_at"), archivedAt: r.longN("archived_at"),
                theme: r.strN("theme"), lastActiveDay: r.strN("last_active_day"), growthLevel: r.int("growth_level"))
    }

    /// Every child. The therapist's setup code draft (`setupDraftId`) is not a child, so it is never listed.
    func profiles(includeArchived: Bool = false) -> [Profile] {
        db.query("SELECT * FROM profiles WHERE deleted = 0 AND id != ? \(includeArchived ? "" : "AND archived_at IS NULL") ORDER BY COALESCE(last_played_at, created_at) DESC",
                 [setupDraftId]) { profile($0) }
    }

    func profile(_ id: String) -> Profile? { db.query("SELECT * FROM profiles WHERE id = ? AND deleted = 0", [id]) { profile($0) }.first }

    func saveProfile(_ p: Profile) {
        let group = p.group?.trimmingCharacters(in: .whitespaces)
        db.exec("""
            INSERT OR REPLACE INTO profiles (id, nickname, avatar_id, grp, age_band, notes, settings, last_played_at, archived_at, created_at, updated_at, deleted,
              theme, last_active_day, growth_level)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?)
            """, [p.id, p.nickname.trimmingCharacters(in: .whitespaces), p.avatarId, (group?.isEmpty ?? true) ? nil : group, p.ageBand?.rawValue, p.notes,
                  settingsJson(p.settings), p.lastPlayedAt, p.archivedAt, p.createdAt, clock(), p.theme, p.lastActiveDay, max(p.growthLevel, 0)])
    }

    @discardableResult
    func createProfile(nickname: String, avatarId: String, group: String?, ageBand: AgeBand?) -> Profile {
        let now = clock()
        let p = Profile(id: newId(), nickname: nickname.trimmingCharacters(in: .whitespaces), avatarId: avatarId, group: group, ageBand: ageBand, createdAt: now, updatedAt: now)
        saveProfile(p)
        return p
    }

    func touchProfile(_ id: String) { db.exec("UPDATE profiles SET last_played_at = ?, updated_at = ? WHERE id = ?", [clock(), clock(), id]) }

    /// PRF-07: delete removes the profile and all of its data.
    func deleteProfile(_ id: String) {
        let sessions = db.query("SELECT DISTINCT session_id FROM session_players WHERE profile_id = ?", [id]) { $0.str("session_id") }
        db.transaction {
            db.exec("DELETE FROM trials WHERE profile_id = ?", [id])
            for s in sessions {
                db.exec("DELETE FROM session_players WHERE session_id = ?", [s])
                db.exec("DELETE FROM sessions WHERE id = ?", [s])
            }
            db.exec("DELETE FROM targets WHERE profile_id = ?", [id])
            db.exec("DELETE FROM custom_items WHERE profile_id = ?", [id])
            db.exec("DELETE FROM reward_state WHERE profile_id = ?", [id])
            db.exec("DELETE FROM new_words_checks WHERE profile_id = ?", [id])
            db.exec("DELETE FROM target_history WHERE profile_id = ?", [id])
            db.exec("DELETE FROM handover_notes WHERE profile_id = ?", [id])
            db.exec("DELETE FROM profiles WHERE id = ?", [id])
            // A saved session keeps its other children; one with nobody left is removed.
            for saved in savedSessions() where saved.childIds.contains(id) {
                let left = saved.childIds.filter { $0 != id }
                if left.isEmpty { db.exec("DELETE FROM saved_sessions WHERE id = ?", [saved.id]) }
                else { var c = saved; c.childIds = left; saveSavedSession(c) }
            }
        }
    }

    /// RPT-08: clear history before a local day (exclusive).
    func clearHistoryBefore(_ profileId: String, day: String) {
        let ids = (trials(profileId) + awayTrials(profileId)).filter { $0.localDay < day }.map(\.id)
        db.transaction { for i in ids { db.exec("DELETE FROM trials WHERE id = ?", [i]) } }
    }

    // MARK: targets

    private func target(_ r: Row) -> Target {
        Target(id: r.str("id"), profileId: r.str("profile_id"), soundId: r.str("sound_id"), position: Position(rawValue: r.str("position")) ?? .initial,
               level: Level(rawValue: r.str("level")) ?? .words, promptMode: PromptMode(rawValue: r.str("prompt_mode")) ?? .listenAndCopy,
               carrierStemId: r.strN("carrier_stem_id"), weight: r.int("weight"), excludedSounds: set(r.str("excluded_sounds")),
               hiddenItemIds: set(r.str("hidden_item_ids")), syllables: Set(set(r.str("syllables")).compactMap { Int($0) }), active: r.bool("active"), startedAt: r.long("started_at"), endedAt: r.longN("ended_at"),
               status: TargetStatus.parse(r.strN("status")), achievedAt: r.longN("achieved_at"), listenFirst: r.bool("listen_first"))
    }

    func targets(_ profileId: String) -> [Target] {
        db.query("SELECT * FROM targets WHERE profile_id = ? AND deleted = 0 ORDER BY active DESC, started_at", [profileId]) { target($0) }
    }

    func saveTarget(_ t: Target) {
        db.exec("""
            INSERT OR REPLACE INTO targets (id, profile_id, sound_id, position, level, prompt_mode, carrier_stem_id, weight, excluded_sounds,
              hidden_item_ids, syllables, active, started_at, ended_at, created_at, updated_at, deleted, status, achieved_at, listen_first)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?)
            """, [t.id, t.profileId, t.soundId, t.position.rawValue, t.level.rawValue, t.promptMode.rawValue, t.carrierStemId, t.weight,
                  joined(t.excludedSounds), joined(t.hiddenItemIds), joined(Set(t.syllables.map(String.init))), t.active, t.startedAt, t.endedAt, t.startedAt, clock(),
                  t.status.rawValue, t.achievedAt, t.listenFirst])
    }

    @discardableResult
    func newTarget(_ profileId: String, sound: String, position: Position, level: Level, mode: PromptMode, excluded: Set<String> = []) -> Target {
        let t = Target(id: newId(), profileId: profileId, soundId: sound, position: position, level: level, promptMode: mode, excludedSounds: excluded, startedAt: clock())
        saveTarget(t)
        return t
    }

    /// TGT-12: changing sound, position or level ends the old target and starts a new one.
    func replaceTarget(_ old: Target, sound: String, position: Position, level: Level) -> Target {
        var ended = old
        ended.active = false
        ended.endedAt = clock()
        saveTarget(ended)
        var t = old
        t.id = newId(); t.soundId = sound; t.position = position; t.level = level; t.active = true; t.startedAt = clock(); t.endedAt = nil
        saveTarget(t)
        return t
    }

    /// Empties the therapist's setup code draft. Only ever the draft: a child's targets are never deleted this way.
    func clearSetupDraftTargets() { db.exec("DELETE FROM targets WHERE profile_id = ?", [setupDraftId]) }

    func setTargetActive(_ t: Target, _ active: Bool) {
        var c = t
        c.active = active
        c.endedAt = active ? nil : clock()
        saveTarget(c)
    }

    // MARK: custom items (TGT-10): never exported

    func customItems(_ profileId: String) -> [CustomItem] {
        db.query("SELECT * FROM custom_items WHERE deleted = 0 AND (profile_id = ? OR profile_id IS NULL)", [profileId]) { r in
            CustomItem(id: r.str("id"), profileId: r.strN("profile_id"), text: r.str("text"), soundId: r.str("sound_id"),
                       position: Position(rawValue: r.str("position")) ?? .initial, image: r.str("image"))
        }
    }

    func saveCustomItem(_ c: CustomItem) {
        let now = clock()
        db.exec("INSERT OR REPLACE INTO custom_items (id, profile_id, text, sound_id, position, image, created_at, updated_at, deleted) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0)",
                [c.id, c.profileId, c.text.trimmingCharacters(in: .whitespaces), c.soundId, c.position.rawValue, c.image, now, now])
    }

    func deleteCustomItem(_ id: String) { db.exec("UPDATE custom_items SET deleted = 1, updated_at = ? WHERE id = ?", [clock(), id]) }

    // MARK: sessions and trials

    func startSession(_ s: Session) {
        let now = clock()
        db.transaction {
            db.exec("""
                INSERT INTO sessions (id, game_id, theme_id, started_at, scored, scoring_mode, note, app_version, content_version, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, [s.id, s.gameId, s.themeId, s.startedAt, s.scored, s.scoringMode.rawValue, s.note, s.appVersion, s.contentVersion, now, now])
            for (seat, pid) in s.players.enumerated() {
                db.exec("INSERT INTO session_players (session_id, seat, profile_id) VALUES (?, ?, ?)", [s.id, seat, pid])
            }
        }
    }

    /// Writes finished sessions and their trials in one go (demo data for testers, see DemoData).
    func importHistory(_ sessions: [Session], _ trials: [Trial]) {
        db.transaction {
            for s in sessions {
                startSession(s)
                db.exec("UPDATE sessions SET ended_at = ?, end_reason = ? WHERE id = ?", [s.endedAt, s.endReason, s.id])
            }
            for t in trials { write(t) }
        }
    }

    func endSession(_ id: String, reason: String) {
        db.exec("UPDATE sessions SET ended_at = ?, end_reason = ?, updated_at = ? WHERE id = ?", [clock(), reason, clock(), id])
    }

    func setSessionNote(_ id: String, _ note: String) {
        db.exec("UPDATE sessions SET note = ?, updated_at = ? WHERE id = ?", [note, clock(), id])
    }

    /// Update Brief 4, 3.6: each saved session's game and times, started in [fromMs, toMs), for the anonymous usage counts.
    func sessionTimes(_ fromMs: Int64, _ toMs: Int64) -> [Usage.SessionTime] {
        db.query("SELECT game_id, started_at, ended_at FROM sessions WHERE deleted = 0 AND started_at >= ? AND started_at < ?", [fromMs, toMs]) { r in
            Usage.SessionTime(gameId: r.str("game_id"), startedAt: r.long("started_at"), endedAt: r.longN("ended_at"))
        }
    }

    func sessionsFor(_ profileId: String) -> [Session] {
        let rows = db.query("SELECT s.* FROM sessions s JOIN session_players p ON p.session_id = s.id WHERE p.profile_id = ? AND s.deleted = 0", [profileId]) { r in
            Session(id: r.str("id"), gameId: r.str("game_id"), themeId: r.str("theme_id"), startedAt: r.long("started_at"), endedAt: r.longN("ended_at"),
                    endReason: r.strN("end_reason"), scored: r.bool("scored"), scoringMode: ScoringMode(rawValue: r.str("scoring_mode")) ?? .three,
                    note: r.str("note"), appVersion: r.str("app_version"), contentVersion: r.str("content_version"), players: [])
        }
        return rows.map { s in
            var c = s
            c.players = db.query("SELECT profile_id FROM session_players WHERE session_id = ? ORDER BY seat", [s.id]) { $0.strN("profile_id") ?? "guest" }
            return c
        }
    }

    func write(_ t: Trial) {
        let now = clock()
        db.exec("""
            INSERT INTO trials (id, session_id, profile_id, target_id, item_id, custom_item_id, item_text, sound_id, position, level, prompt_mode,
              model_played, repetition_index, is_retry, result, completed_by, presented_at, completed_at, scored_at, score_edited, tz_offset_min,
              game_id, seat, created_at, updated_at, source, self_check)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, [t.id, t.sessionId, t.profileId, t.targetId, t.itemId, t.customItemId, t.itemText, t.soundId, t.position.rawValue, t.level.rawValue,
                  t.promptMode.rawValue, t.modelPlayed, t.repetitionIndex, t.isRetry, t.result.rawValue, t.completedBy.rawValue, t.presentedAt,
                  t.completedAt, t.scoredAt, t.scoreEdited, t.tzOffsetMin, t.gameId, t.seat, now, now, t.source.rawValue, t.selfCheck.rawValue])
        // Keeps "last active day" current for the welcome back and the session planner.
        db.exec("UPDATE profiles SET last_active_day = ? WHERE id = ? AND (last_active_day IS NULL OR last_active_day < ?)",
                [t.localDay, t.profileId, t.localDay])
    }

    func rescore(trialId: String, result: TrialResult, scoredAt: Int64) {
        db.exec("UPDATE trials SET result = ?, scored_at = ?, score_edited = 1, updated_at = ? WHERE id = ?", [result.rawValue, scoredAt, clock(), trialId])
    }

    /// In-app practice: every trial except practice logged away from the screen, which is kept out of practice accuracy
    /// and read with `awayTrials`. Both count towards the daily goal and rewards (`trialsSince`).
    func trials(_ profileId: String) -> [Trial] { trialRows("source != 'away_from_screen'", profileId) }

    /// Practice the grown-up logged away from the screen (Update Brief 4, 2.2).
    func awayTrials(_ profileId: String) -> [Trial] { trialRows("source = 'away_from_screen'", profileId) }

    private func trialRows(_ condition: String, _ profileId: String) -> [Trial] {
        db.query("SELECT * FROM trials WHERE profile_id = ? AND deleted = 0 AND \(condition) ORDER BY completed_at", [profileId]) { r in
            Trial(id: r.str("id"), sessionId: r.str("session_id"), profileId: r.str("profile_id"), targetId: r.str("target_id"), itemId: r.strN("item_id"),
                  customItemId: r.strN("custom_item_id"), itemText: r.str("item_text"), soundId: r.str("sound_id"),
                  position: Position(rawValue: r.str("position")) ?? .initial, level: Level(rawValue: r.str("level")) ?? .words,
                  promptMode: PromptMode(rawValue: r.str("prompt_mode")) ?? .listenAndCopy, modelPlayed: r.bool("model_played"),
                  repetitionIndex: r.int("repetition_index"), isRetry: r.bool("is_retry"), result: TrialResult(rawValue: r.str("result")) ?? .unscored,
                  completedBy: CompletedBy(rawValue: r.str("completed_by")) ?? .childTap, presentedAt: r.long("presented_at"),
                  completedAt: r.long("completed_at"), scoredAt: r.longN("scored_at"), scoreEdited: r.bool("score_edited"),
                  tzOffsetMin: r.int("tz_offset_min"), gameId: r.str("game_id"), seat: r.int("seat"),
                  source: TrialSource.parse(r.strN("source")), selfCheck: SelfCheck.parse(r.strN("self_check")))
        }
    }

    /// Trials since a moment (the daily goal), counted in SQL so the hub stays fast with large histories.
    /// The local day of a child's first practice of any kind, or nil if they haven't practised yet.
    /// The local day of the child's latest practice, or nil if they have none.
    func lastPracticeDay(_ profileId: String) -> String? {
        db.query("SELECT completed_at, tz_offset_min FROM trials WHERE profile_id = ? AND deleted = 0 ORDER BY completed_at DESC LIMIT 1", [profileId]) {
            Dates.localDay($0.long("completed_at"), $0.int("tz_offset_min"))
        }.first
    }

    func firstPracticeDay(_ profileId: String) -> String? {
        db.query("SELECT completed_at, tz_offset_min FROM trials WHERE profile_id = ? AND deleted = 0 ORDER BY completed_at LIMIT 1", [profileId]) {
            Dates.localDay($0.long("completed_at"), $0.int("tz_offset_min"))
        }.first
    }

    func trialsSince(_ profileId: String, _ sinceMs: Int64) -> Int {
        db.query("SELECT COUNT(*) AS n FROM trials WHERE profile_id = ? AND completed_at >= ? AND deleted = 0", [profileId, sinceMs]) { $0.int("n") }.first ?? 0
    }

    // MARK: rewards

    func rewards(_ profileId: String) -> RewardState {
        guard let json = db.query("SELECT data FROM reward_state WHERE profile_id = ?", [profileId], { $0.str("data") }).first,
              let r = try? JSONDecoder().decode(RewardState.self, from: Data(json.utf8)) else { return RewardState(profileId: profileId) }
        return r
    }

    func saveRewards(_ r: RewardState) {
        guard let data = try? JSONEncoder().encode(r) else { return }
        db.exec("INSERT OR REPLACE INTO reward_state (profile_id, data, updated_at) VALUES (?, ?, ?)", [r.profileId, String(decoding: data, as: UTF8.self), clock()])
    }

    // MARK: new words checks (kept apart from practice trials, never counted in practice accuracy)

    func saveCheckResult(_ r: NewWordsCheckResult) {
        let now = clock()
        db.exec("""
            INSERT OR REPLACE INTO new_words_checks (id, profile_id, target_id, sound_id, position, word, result, completed_at, tz_offset_min, created_at, updated_at, deleted)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)
            """, [r.id, r.profileId, r.targetId, r.soundId, r.position.rawValue, r.word, r.result.rawValue, r.completedAt, r.tzOffsetMin, now, now])
    }

    func checkResults(_ profileId: String) -> [NewWordsCheckResult] {
        db.query("SELECT * FROM new_words_checks WHERE profile_id = ? AND deleted = 0 ORDER BY completed_at", [profileId]) { r in
            NewWordsCheckResult(id: r.str("id"), profileId: r.str("profile_id"), targetId: r.str("target_id"), soundId: r.str("sound_id"),
                                position: Position(rawValue: r.str("position")) ?? .initial, word: r.str("word"),
                                result: TrialResult(rawValue: r.str("result")) ?? .unscored, completedAt: r.long("completed_at"), tzOffsetMin: r.int("tz_offset_min"))
        }
    }

    // MARK: target history

    func addHistory(_ e: TargetHistoryEntry) {
        let now = clock()
        db.exec("""
            INSERT OR REPLACE INTO target_history (id, profile_id, target_id, description, origin, at, tz_offset_min, created_at, updated_at, deleted)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0)
            """, [e.id, e.profileId, e.targetId, e.description, e.origin.rawValue, e.at, e.tzOffsetMin, now, now])
    }

    func history(_ profileId: String) -> [TargetHistoryEntry] {
        db.query("SELECT * FROM target_history WHERE profile_id = ? AND deleted = 0 ORDER BY at", [profileId]) { r in
            TargetHistoryEntry(id: r.str("id"), profileId: r.str("profile_id"), targetId: r.strN("target_id"), description: r.str("description"),
                               origin: HistoryOrigin.parse(r.strN("origin")), at: r.long("at"), tzOffsetMin: r.int("tz_offset_min"))
        }
    }

    // MARK: handover notes ("Notes for the next adult"); dismissed notes are archived, never deleted

    func saveHandoverNote(_ n: HandoverNote) {
        db.exec("""
            INSERT OR REPLACE INTO handover_notes (id, profile_id, text, author, at, tz_offset_min, archived_at, created_at, updated_at, deleted)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0)
            """, [n.id, n.profileId, String(n.text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(HandoverNote.maxText)),
                  n.author.trimmingCharacters(in: .whitespaces), n.at, n.tzOffsetMin, n.archivedAt, n.at, clock()])
    }

    func handoverNotes(_ profileId: String, includeArchived: Bool = false) -> [HandoverNote] {
        db.query("SELECT * FROM handover_notes WHERE profile_id = ? AND deleted = 0 \(includeArchived ? "" : "AND archived_at IS NULL") ORDER BY at DESC", [profileId]) { r in
            HandoverNote(id: r.str("id"), profileId: r.str("profile_id"), text: r.str("text"), author: r.str("author"), at: r.long("at"),
                         tzOffsetMin: r.int("tz_offset_min"), archivedAt: r.longN("archived_at"))
        }
    }

    // MARK: saved sessions (session planner)

    func savedSessions() -> [SavedSession] {
        db.query("SELECT * FROM saved_sessions WHERE deleted = 0 ORDER BY name COLLATE NOCASE") { r in
            SavedSession(id: r.str("id"), name: r.str("name"), childIds: r.str("child_ids").split(separator: ",").map(String.init).filter { !$0.isEmpty },
                         gameId: r.str("game_id"))
        }
    }

    func saveSavedSession(_ s: SavedSession) {
        let now = clock()
        let created = db.query("SELECT created_at FROM saved_sessions WHERE id = ?", [s.id]) { $0.long("created_at") }.first ?? now
        db.exec("""
            INSERT OR REPLACE INTO saved_sessions (id, name, child_ids, game_id, created_at, updated_at, deleted) VALUES (?, ?, ?, ?, ?, ?, 0)
            """, [s.id, String(s.name.trimmingCharacters(in: .whitespaces).prefix(SavedSession.maxName)),
                  s.childIds.prefix(SavedSession.maxChildren).joined(separator: ","), s.gameId, created, now])
    }

    func deleteSavedSession(_ id: String) { db.exec("UPDATE saved_sessions SET deleted = 1, updated_at = ? WHERE id = ?", [clock(), id]) }

    /// A child's latest practice session for the planner's picker: its day and the words practised in it (as SessionPlanner.lastSession).
    func lastSession(_ profileId: String) -> SessionPlanner.LastSession? {
        db.query("""
            SELECT MAX(completed_at) AS at, MAX(tz_offset_min) AS tz, COUNT(*) AS n FROM trials WHERE profile_id = ? AND deleted = 0
            AND source = 'game' GROUP BY session_id ORDER BY at DESC LIMIT 1
            """, [profileId]) { r in SessionPlanner.LastSession(day: Dates.localDay(r.long("at"), r.int("tz")), words: r.int("n")) }.first
    }

    // MARK: grown-up settings (device-wide)

    func adultSettings() -> AdultSettings { AdultSettings.fromMap { setting($0) } }

    func saveAdultSettings(_ a: AdultSettings) {
        db.transaction { for (k, v) in a.toMap() { setSetting(k, v) } }
    }

    // MARK: entitlements and content packs

    func entitlements() -> [Entitlement] {
        db.query("SELECT * FROM entitlements WHERE deleted = 0") { Entitlement(type: $0.str("type"), source: $0.str("source"), validUntil: $0.longN("valid_until")) }
    }

    /// What the store says is owned replaces whatever was recorded from the store before.
    func setStoreEntitlement(type: String?, validUntil: Int64?) {
        let now = clock()
        db.exec("UPDATE entitlements SET deleted = 1, updated_at = ? WHERE source = 'store' AND deleted = 0", [now])
        guard let type, !type.isEmpty else { return }
        db.exec("INSERT INTO entitlements (id, type, source, valid_until, created_at, updated_at, deleted) VALUES (?, ?, 'store', ?, ?, ?, 0)",
                [newId(), type, validUntil, now, now])
    }

    func recordContentPack(_ pack: ContentPack) {
        db.exec("INSERT OR IGNORE INTO content_packs (id, locale, version, installed_at) VALUES (?, ?, ?, ?)", [pack.id, pack.locale, pack.version, clock()])
    }

    // MARK: moving children to another device (Update Brief 4, 3.3)

    /// Every record of these children, for a profile file. Rewards go in the plain form both apps read.
    func exportRows(_ profileIds: [String]) -> ProfileMove.Tables {
        let ids = Array(Set(profileIds)).filter { $0 != setupDraftId }
        let q = ids.map { _ in "?" }.joined(separator: ",")
        let a: [Any?] = ids.map { $0 }
        func rows(_ sql: String, _ args: [Any?]) -> [ProfileMove.Row] { db.query(sql, args) { $0.values() } }
        func own(_ table: String) -> [ProfileMove.Row] { rows("SELECT * FROM \(table) WHERE deleted = 0 AND profile_id IN (\(q))", a) }
        return [
            "profiles": rows("SELECT * FROM profiles WHERE deleted = 0 AND id IN (\(q))", a),
            "targets": own("targets"),
            "target_history": own("target_history"),
            "custom_items": rows("SELECT * FROM custom_items WHERE deleted = 0 AND (profile_id IN (\(q)) OR id IN (SELECT custom_item_id FROM trials WHERE profile_id IN (\(q))))", a + a),
            "sessions": rows("SELECT * FROM sessions WHERE deleted = 0 AND id IN (SELECT session_id FROM session_players WHERE profile_id IN (\(q)) "
                + "UNION SELECT session_id FROM trials WHERE profile_id IN (\(q)))", a + a),
            "session_players": rows("SELECT * FROM session_players WHERE profile_id IN (\(q))", a),
            "trials": own("trials"),
            "new_words_checks": own("new_words_checks"),
            "handover_notes": own("handover_notes"),
            "reward_state": ids.compactMap { id in
                guard let at = db.query("SELECT updated_at FROM reward_state WHERE profile_id = ?", [id], { $0.long("updated_at") }).first else { return nil }
                return ProfileMove.rewardRow(rewards(id), updatedAt: at)
            },
        ]
    }

    private var tableColumns: [String: Set<String>] = [:]
    private func columnsOf(_ table: String) -> Set<String> {
        if let c = tableColumns[table] { return c }
        let c = Set(db.query("PRAGMA table_info(\(table))") { $0.str("name") })
        tableColumns[table] = c
        return c
    }

    /// Adds a row as it is; columns this version doesn't know are left out. `replace`: replace a row with the same key.
    private func addRow(_ table: String, _ row: ProfileMove.Row, replace: Bool = false) {
        let known = columnsOf(table)
        let cols = row.keys.filter { known.contains($0) }.sorted()
        guard !cols.isEmpty else { return }
        let args: [Any?] = cols.map { c -> Any? in
            switch row[c] ?? .null {
            case let .text(s): return s
            case let .int(i): return i
            case let .real(d): return d
            case .null: return nil
            }
        }
        let verb = replace ? "INSERT OR REPLACE" : "INSERT OR IGNORE"
        db.exec("\(verb) INTO \(table) (\(cols.joined(separator: ", "))) VALUES (\(cols.map { _ in "?" }.joined(separator: ", ")))", args)
    }

    /// Adds one child's records from a profile file, already prepared by ProfileMove (a copy has new ids; a merge has
    /// the local child's id). Only adds: records already here are kept. On a merge the newest targets are kept: when the
    /// file's are newer, the targets here are ended (kept with their data); when not, the file's are added as ended.
    /// Rewards never go down. Returns the child's id, or nil when the rows hold no child.
    @discardableResult
    func importChild(_ rows: ProfileMove.Tables, mergeInto: Profile?, historyLine: String, tzOffsetMin: Int) -> String? {
        guard let incoming = rows["profiles"]?.first, let pid = mergeInto?.id ?? incoming["id"]?.string else { return nil }
        let now = clock()
        let incomingTargets = rows["targets"] ?? []
        db.transaction {
            let newer = mergeInto == nil || ProfileMove.incomingTargetsNewer(targets(pid), incomingTargets)
            for table in ProfileMove.tables {
                let list = rows[table] ?? []
                switch table {
                case "profiles":
                    if let mergeInto {
                        let here = profile(pid) ?? mergeInto
                        var p = here
                        p.growthLevel = max(here.growthLevel, Int(incoming["growth_level"]?.int64 ?? 0))
                        p.lastActiveDay = [here.lastActiveDay, incoming["last_active_day"]?.string].compactMap { $0 }.max()
                        p.lastPlayedAt = [here.lastPlayedAt, incoming["last_played_at"]?.int64].compactMap { $0 }.max()
                        saveProfile(p)
                    } else {
                        list.forEach { addRow(table, $0) }
                    }
                case "targets":
                    for r in list {
                        guard let id = r["id"]?.string else { continue }
                        let existing = db.query("SELECT updated_at FROM targets WHERE id = ?", [id]) { $0.long("updated_at") }.first
                        var row = r
                        if !newer {
                            row["active"] = .int(0)
                            if row["ended_at"] == nil || row["ended_at"] == .null { row["ended_at"] = .int(now) }
                        }
                        if let existing {
                            if newer && (r["updated_at"]?.int64 ?? 0) > existing { addRow(table, row, replace: true) }
                        } else {
                            addRow(table, row)
                        }
                    }
                case "reward_state":
                    if let r = list.first {
                        let theirs = ProfileMove.rewardsFrom(r, profileId: pid)
                        saveRewards(mergeInto == nil ? theirs : ProfileMove.mergeRewards(rewards(pid), theirs))
                    }
                default:
                    list.forEach { addRow(table, $0) }
                }
            }
            if mergeInto != nil && newer {
                let keep = Set(incomingTargets.compactMap { $0["id"]?.string })
                for t in targets(pid) where t.active && !keep.contains(t.id) {
                    var ended = t
                    ended.active = false
                    ended.endedAt = t.endedAt ?? now
                    saveTarget(ended)
                }
            }
            addHistory(TargetHistoryEntry(id: newId(), profileId: pid, targetId: nil, description: historyLine, origin: .manual, at: now, tzOffsetMin: tzOffsetMin))
        }
        return pid
    }

    /// SET-12: delete all data on this device.
    func deleteEverything() {
        db.transaction {
            for t in ["trials", "session_players", "sessions", "targets", "custom_items", "reward_state", "profiles", "device_settings",
                      "new_words_checks", "target_history", "handover_notes", "saved_sessions"] {
                db.exec("DELETE FROM \(t)")
            }
        }
    }
}
