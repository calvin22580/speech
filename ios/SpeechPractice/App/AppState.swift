import CryptoKit
import Foundation
import SpeechCore
import SwiftUI
import UIKit

struct GameFinish: Hashable {
    let sessionId: String
    let gameId: String
    let trials: Int
    let finished: Bool
    let scored: Bool
    let summary: [String: Stats.Counts]
    let sticker: String?
    let goalSticker: String?
    let newWorld: Bool
    let goalReachedToday: Bool
    /// Pictures of the words said in the game, for "Look at all the words you said!".
    var words: [String] = []

    static func == (a: GameFinish, b: GameFinish) -> Bool { a.sessionId == b.sessionId }
    func hash(into h: inout Hasher) { h.combine(sessionId) }
}

/// Every screen in the app. Adult screens (child == false) can rotate; the child area is landscape (UX-04).
enum Screen: Hashable {
    case welcome, whoIsPlaying
    case hub(String)
    case play(String, String, Bool) // profile, game, scored
    case reward(String, GameFinish)
    case stickers(String)
    /// The child's garden that grows as they practise (Update Brief 4, 2.5).
    case garden(String)
    case adultHome
    case profileDetail(String)
    case targetEditor(String, String?)
    case progress(String)
    case bulkAdd, groupOverview, deviceSettings, about
    /// Group impact report for SENCos and head teachers: a group, a date range, PDF and spreadsheet.
    case impactReport
    /// Export one child or a group to a password-locked file for another device (the child picked first, if given).
    case profileExport(String?)
    /// Open a profile file from another device and add, merge or copy its children.
    case profileImport
    case customWords(String)
    /// The new words check for one target (profile, target), run and scored by an adult.
    case checkWords(String, String)
    /// "For therapists and teachers": make a setup code, then show it (QR code, code to type, homework card).
    case setupCodeCreate, setupCodeShow
    /// Scan or type a code. With a child: a setup code for them. Without: a progress summary to look at.
    case setupCodeScan(String?)
    /// Settings, Help for adults: the coaching card for each sound.
    case coachingCards
    /// "Start a session": pick up to four children and a game, then straight into it.
    case sessionPlanner
    /// Practice away from the screen for one child: word hunts, routine cards, the fridge sheet and "Log it".
    case away(String)
    /// The weekly summary for parents: the 7 days ending on the day given, or ending today when nil.
    case weeklySummary(String, String?)
    /// All of one child's certificates (vehicles, caterpillars, sounds marked as achieved).
    case certificates(String)
    /// One certificate (profile, certificate id), to print or share.
    case certificate(String, String)
    /// The anonymous usage counts for one week (the Monday it starts, or nil for last week), to look at and send.
    case usage(String?)
    /// "Send feedback": a star rating and a short message, sent by the adult from their own email or share sheet.
    case feedback
    /// "Getting started" after adding a child, when the "No therapist yet" path is on: the question, then the guide.
    /// The answer, if given: true = Yes, false = Not yet.
    case gettingStarted(String, Bool?)

    var child: Bool {
        switch self {
        case .whoIsPlaying, .hub, .play, .reward, .stickers, .garden: return true
        default: return false
        }
    }
}

/// App-wide state: content, data, navigation and the adult lock.
final class AppState: ObservableObject {
    let pack: ContentPack
    let flags: FeatureFlags
    let repo: Repo
    let engine: PracticeEngine
    let rewards: RewardRules
    let voice = Voice()
    let gate = AdultGate()
    let appVersion = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0.1.0"

    @Published private(set) var stack: [Screen] = []
    /// Bumped whenever data changes so screens reload.
    @Published private(set) var version = 0
    // ADL-04: the adult area locks after 5 minutes without input or when the app goes to the background.
    @Published private(set) var adultUnlocked = false
    private var lastAdultInput: Date = .distantPast
    /// The language picked for the grown-ups' screens (Update Brief 4, 3.4). The root view is rebuilt when it changes.
    @Published private(set) var adultLanguage = AdultText.english.code

    var screen: Screen { stack.last ?? .whoIsPlaying }

    /// Applies the saved language choice. A draft language falls back to English when drafts are switched off.
    func applyAdultLanguage() {
        let l = AdultText.pick(pack.adultLanguages, code: repo.setting(AdultText.setting), drafts: repo.setting(AdultText.draftsSetting) == "on")
        AdultText.use(l)
        if adultLanguage != l.code { adultLanguage = l.code }
    }

    init() {
        guard let url = Bundle.main.url(forResource: "content-pack.en-GB", withExtension: "json"),
              let data = try? Data(contentsOf: url) else { fatalError("Content pack missing from the app bundle") }
        do {
            pack = try ContentPack.load(data)
        } catch {
            fatalError("Content pack refused: \(error)") // TEC-19: never run with a bad pack
        }
        flags = FeatureFlags(allowDraftContent: !pack.release)
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let db = Db(url: dir.appendingPathComponent("speech-practice.sqlite"))
        repo = Repo(db: db)
        engine = PracticeEngine(pack: pack, flags: flags)
        rewards = RewardRules(pack: pack)
        repo.recordContentPack(pack)
        db.setExcludedFromBackup(repo.setting(SettingKey.backups) == "off")
        stack = [repo.setting(SettingKey.setupDone) == nil ? .welcome : .whoIsPlaying]
        applyAdultLanguage()
        #if DEBUG
        if let name = UserDefaults.standard.string(forKey: "smoke") { openForSmokeTest(name) }
        #endif
    }

    func changed() { version += 1 }

    func go(_ s: Screen) {
        if let f = usageFeature(s) { countUsage(f) }
        stack.append(s)
    }
    func replace(_ s: Screen) { if !stack.isEmpty { stack.removeLast() }; stack.append(s) }
    func back() { if stack.count > 1 { stack.removeLast() } }
    func home() { stack = [.whoIsPlaying] }
    func resetTo(_ s: Screen...) { stack = s }
    func resetTo(_ s: [Screen]) { stack = s }

    func unlockAdult() { adultUnlocked = true; lastAdultInput = Date() }
    func adultInput() { if adultUnlocked { lastAdultInput = Date() } }

    /// Called on a timer and when the app goes to the background.
    func checkAdultLock(background: Bool = false) {
        guard adultUnlocked else { return }
        if background || Date().timeIntervalSince(lastAdultInput) > 5 * 60 {
            adultUnlocked = false
            if !screen.child && repo.setting(SettingKey.setupDone) != nil { home() }
        }
    }

    func lockAdult() { adultUnlocked = false }

    // MARK: playing together

    /// A grown-up joining in, in the list of extra players.
    static let grownUp = "grownup"
    static let maxPlayers = 4
    private var partyOwner = ""
    private var partyOthers: [String] = []

    /// Who else is taking turns with this child: other children's ids, or `grownUp`. Kept until another child is chosen.
    func party(for profileId: String) -> [String] { partyOwner == profileId ? partyOthers : [] }
    func setParty(_ others: [String], for profileId: String) { partyOwner = profileId; partyOthers = Array(others.prefix(AppState.maxPlayers - 1)) }

    // MARK: device settings helpers

    var barOnLeft: Bool {
        get { repo.setting(SettingKey.barSide) == "left" }
        set { repo.setSetting(SettingKey.barSide, newValue ? "left" : "right"); changed() }
    }

    var adultsSwitch: Bool { repo.setting(SettingKey.switching) == "adults" }
    var lockedProfileId: String? { repo.setting(SettingKey.lockedProfile) }
    var hasPin: Bool { repo.setting(SettingKey.pin) != nil }

    func hash(_ s: String) -> String {
        SHA256.hash(data: Data(("speech-practice:" + s).utf8)).map { String(format: "%02x", $0) }.joined()
    }

    func checkPin(_ pin: String) -> Bool { repo.setting(SettingKey.pin) == hash(pin) }
    func checkRecovery(_ code: String) -> Bool {
        repo.setting(SettingKey.pinRecovery) == hash(code.replacingOccurrences(of: "-", with: "").trimmingCharacters(in: .whitespaces).uppercased())
    }

    /// ADL-05: sets a PIN and returns the one-time recovery code to show the adult.
    func setPin(_ pin: String) -> String {
        let letters = Array("ABCDEFGHJKLMNPQRSTUVWXYZ23456789")
        let code = String((0..<8).map { _ in letters.randomElement()! })
        repo.setSetting(SettingKey.pin, hash(pin))
        repo.setSetting(SettingKey.pinRecovery, hash(code))
        changed()
        return String(code.prefix(4)) + "-" + String(code.suffix(4))
    }

    func clearPin() { repo.setSetting(SettingKey.pin, nil); repo.setSetting(SettingKey.pinRecovery, nil); changed() }

    func tzOffsetMin(_ at: Date = Date()) -> Int { TimeZone.current.secondsFromGMT(for: at) / 60 }
    func tzOffsetMin(ms: Int64) -> Int { tzOffsetMin(Date(timeIntervalSince1970: Double(ms) / 1000)) }

    func today() -> String { Dates.localDay(Dates.nowMs(), tzOffsetMin()) }

    func startOfTodayMs() -> Int64 {
        let now = Dates.nowMs()
        let off = Int64(tzOffsetMin()) * 60_000
        let dayMs: Int64 = 86_400_000
        let shifted = now + off
        let start = (shifted >= 0 ? shifted / dayMs : (shifted - dayMs + 1) / dayMs) * dayMs
        return start - off
    }

    /// SET-06 / UX-08: calm mode is on when the profile asks for it or the device has Reduce Motion on.
    func calm(_ p: Profile?) -> Bool { (p?.settings.calmMode ?? false) || UIAccessibility.isReduceMotionEnabled }

    /// The child's volumes. Calm mode halves the sound effects and leaves the voice as it is (Update Brief 4, 2.9).
    func applyVolumes(_ p: Profile) { voice.voiceVolume = CalmMode.voiceVolume(p.settings); voice.effectsVolume = CalmMode.effectsVolume(p.settings) }

    /// Calm mode's softer colours for a child screen: on when that child's Calm mode setting is on.
    func softColours(_ screen: Screen) -> Bool {
        let id: String?
        switch screen {
        case .hub(let p), .stickers(let p), .garden(let p): id = p
        case .play(let p, _, _): id = p
        case .reward(let p, _): id = p
        default: id = nil
        }
        return id.flatMap { repo.profile($0) }?.settings.calmMode == true
    }

    func avatar(_ id: String) -> Avatar { pack.avatarById[id] ?? pack.avatars[0] }

    /// The garden's level (Update Brief 4, 2.5): one plant per 50 words, never below the highest reached. A higher level
    /// is saved on the profile so the garden can never go backwards.
    @discardableResult
    func gardenLevel(_ profileId: String) -> Int {
        guard var p = repo.profile(profileId) else { return 0 }
        let level = Garden.level(totalWords: totalWords(profileId), stored: p.growthLevel)
        if level > p.growthLevel { p.growthLevel = level; repo.saveProfile(p) }
        return level
    }

    /// Marks the child as here today (and grows the garden). True when they are back after a week or more away.
    func arrive(_ profileId: String) -> Bool {
        gardenLevel(profileId)
        guard var p = repo.profile(profileId) else { return false }
        let day = today()
        let back = Garden.welcomeBack(lastActiveDay: p.lastActiveDay ?? repo.lastPracticeDay(profileId), today: day)
        if p.lastActiveDay != day { p.lastActiveDay = day; repo.saveProfile(p) }
        return back
    }

    // MARK: setup codes (Update Brief 4, 1.1; they replace the older home programme codes, which are still read)

    func weeklyAim(_ profileId: String) -> Int? { repo.setting("aim_days_" + profileId).flatMap { Int($0) } }
    func programmeNote(_ profileId: String) -> String? { repo.setting("plan_note_" + profileId) }

    /// The note that came with a child's setup code, who wrote it and the review date.
    struct TherapistNote: Equatable {
        let text: String
        let by: String?
        let reviewDate: String?
    }

    func therapistNote(_ profileId: String) -> TherapistNote? {
        programmeNote(profileId).map { TherapistNote(text: $0, by: repo.setting("plan_by_" + profileId), reviewDate: repo.setting("plan_review_" + profileId)) }
    }

    /// The note shows on the grown-ups' home screen until it is dismissed (a new code brings it back).
    func therapistNoteOnHome(_ profileId: String) -> TherapistNote? {
        repo.setting("plan_note_hidden_" + profileId) != nil ? nil : therapistNote(profileId)
    }
    func dismissTherapistNote(_ profileId: String) { repo.setSetting("plan_note_hidden_" + profileId, "1"); changed() }

    /// The hidden profile a therapist's setup code is built in, made the first time it is needed. Never listed as a child.
    func setupDraft() -> Profile {
        if let d = repo.profile(setupDraftId) { return d }
        let now = Dates.nowMs()
        let d = Profile(id: setupDraftId, nickname: "the child", avatarId: pack.avatars[0].id, createdAt: now, updatedAt: now)
        repo.saveProfile(d)
        return d
    }

    func setupDraftCode() -> SetupCode {
        let d = setupDraft()
        return Codes.setupFrom(repo.targets(d.id), settings: d.settings, listening: ListeningPlan.decode(repo.setting(ListeningRules.planKey(d.id))),
                               note: repo.setting(DraftKey.note) ?? "", therapistName: repo.setting(DraftKey.name) ?? "", reviewDate: repo.setting(DraftKey.review))
    }

    /// Empties the draft. `from` fills it with a child's current sounds and settings instead ("Make a code from these sounds").
    func resetSetupDraft(from child: Profile? = nil) {
        var d = setupDraft()
        repo.clearSetupDraftTargets()
        let now = Dates.nowMs()
        for t in child.map({ repo.targets($0.id).filter(\.active) }) ?? [] {
            var c = t
            c.id = repo.newId(); c.profileId = d.id; c.hiddenItemIds = []; c.startedAt = now; c.endedAt = nil
            repo.saveTarget(c)
        }
        let s = child?.settings ?? ProfileSettings()
        d.settings.trialsPerGame = s.trialsPerGame; d.settings.repetitions = s.repetitions; d.settings.dailyGoal = s.dailyGoal; d.settings.scoringButtons = s.scoringButtons
        repo.saveProfile(d)
        repo.setSetting(ListeningRules.planKey(d.id), child.flatMap { repo.setting(ListeningRules.planKey($0.id)) })
        for k in [DraftKey.note, DraftKey.name, DraftKey.review] { repo.setSetting(k, nil) }
        changed()
    }

    /// Makes a setup code this child's plan (see `SetupApply`): the code's sounds become their current sounds, the
    /// others are switched off, nothing is deleted, and the change goes into their history.
    @discardableResult
    func applySetupCode(_ code: SetupCode, to profile: Profile) -> SetupApply.Plan {
        let now = Dates.nowMs()
        let listening = ListeningPlan.decode(repo.setting(ListeningRules.planKey(profile.id)))
        let plan = SetupApply.plan(pack, code: code, profileId: profile.id, existing: repo.targets(profile.id), settings: profile.settings,
                                   listening: listening, now: now) { repo.newId() }
        if plan.active.isEmpty && plan.listening == nil { return plan }
        for t in plan.save { repo.saveTarget(t) }
        var p = profile
        p.settings = plan.settings
        repo.saveProfile(p)
        if let l = plan.listening { repo.setSetting(ListeningRules.planKey(profile.id), l.encode()) }
        if let days = code.daysPerWeek { repo.setSetting("aim_days_" + profile.id, String(days)) }
        func orNil(_ s: String) -> String? { let t = s.trimmingCharacters(in: .whitespacesAndNewlines); return t.isEmpty ? nil : t }
        repo.setSetting("plan_note_" + profile.id, orNil(code.note))
        repo.setSetting("plan_by_" + profile.id, orNil(code.therapistName))
        repo.setSetting("plan_review_" + profile.id, code.reviewDate)
        repo.setSetting("plan_note_hidden_" + profile.id, nil)
        repo.addHistory(TargetHistoryEntry(id: repo.newId(), profileId: profile.id, targetId: nil, description: "Targets updated from setup code",
                                           origin: .setupCode, at: now, tzOffsetMin: tzOffsetMin(ms: now)))
        changed()
        return plan
    }

    /// "Ready for the next step?": the grown-up pressed the move button and confirmed. The sound starts again as a new
    /// target at the next level (like changing the level by hand), so the old level's scores stay as they were, and the
    /// change is kept in the child's target history.
    func moveToNextLevel(_ profile: Profile, _ hint: NextStep.Hint) {
        guard let t = repo.targets(profile.id).first(where: { $0.id == hint.target.id && $0.active }) else { return }
        let now = Dates.nowMs()
        let moved = repo.replaceTarget(t, sound: t.soundId, position: t.position, level: hint.next)
        repo.addHistory(TargetHistoryEntry(id: repo.newId(), profileId: profile.id, targetId: moved.id, description: NextStep.historyText(pack, t, hint.next),
                                           origin: .manual, at: now, tzOffsetMin: tzOffsetMin(ms: now)))
        changed()
    }

    // MARK: the child's map

    /// Rockets the child has finished building, newest last, each as ten colour numbers. The map shows the last few.
    func parkedRockets(_ profileId: String) -> [[Int]] {
        (repo.setting("rockets_" + profileId) ?? "").split(separator: ";").map { $0.split(separator: ",").compactMap { Int($0) } }.filter { !$0.isEmpty }
    }
    func parkRocket(_ profileId: String, _ colours: [Int]) {
        let all = (parkedRockets(profileId) + [colours]).suffix(4)
        repo.setSetting("rockets_" + profileId, all.map { $0.map(String.init).joined(separator: ",") }.joined(separator: ";"))
    }
    /// Where the child's friend is standing on the map: the game they last walked to.
    func mapPlace(_ profileId: String) -> String? { repo.setting("place_" + profileId) }
    func setMapPlace(_ profileId: String, _ gameId: String) { repo.setSetting("place_" + profileId, gameId) }

    // MARK: vehicles (a new one for every 200 words said)

    /// Set by the smoke test so the garage can be photographed with everything collected.
    var bonusWords = 0
    var showGarageOnOpen = false
    /// Set by the smoke test to photograph the map in another season and world (Update Brief 4, 2.4).
    var seasonDay: String?
    var mapWorld: Int?
    /// Every word the child has ever practised.
    func totalWords(_ profileId: String) -> Int { repo.trialsSince(profileId, 0) + bonusWords }
    /// The vehicle the child rides on the map: the one they chose, else their newest. Nil means on foot.
    func vehicle(_ profileId: String) -> String? {
        let open = VehicleRules.unlocked(totalWords(profileId))
        guard open > 0 else { return nil }
        let chosen = repo.setting("vehicle_" + profileId)
        if chosen == "walk" { return nil }
        if let chosen, let i = VehicleRules.ids.firstIndex(of: chosen), i < open { return chosen }
        return VehicleRules.ids[open - 1]
    }
    func setVehicle(_ profileId: String, _ id: String?) { repo.setSetting("vehicle_" + profileId, id ?? "walk"); changed() }
    func paint(_ profileId: String) -> Int {
        min(Int(repo.setting("paint_" + profileId) ?? "") ?? 0, VehicleRules.paintsUnlocked(totalWords(profileId)))
    }
    func setPaint(_ profileId: String, _ paint: Int) { repo.setSetting("paint_" + profileId, String(paint)); changed() }
    func mapStyle(_ profileId: String) -> Int {
        let chosen = Int(repo.setting("mapstyle_" + profileId) ?? "") ?? 0
        return VehicleRules.mapLooks(totalWords(profileId)).contains(chosen) ? chosen : 0
    }
    func setMapStyle(_ profileId: String, _ style: Int) { repo.setSetting("mapstyle_" + profileId, String(style)); changed() }
    /// The newest map look earned at 500, 900 or 1300 words that the child has not been shown yet, if any.
    func newMapLook(_ profileId: String) -> Int? {
        let words = totalWords(profileId)
        let earned = VehicleRules.lookWords.filter { words >= $0 }.count
        let seen = Int(repo.setting("lookseen_" + profileId) ?? "") ?? 0
        return earned > seen ? VehicleRules.firstEarlyLook + earned - 1 : nil
    }
    /// Showing a new map look also puts it on the map.
    func sawMapLook(_ profileId: String, _ look: Int) {
        repo.setSetting("lookseen_" + profileId, String(look - VehicleRules.firstEarlyLook + 1))
        repo.setSetting("mapstyle_" + profileId, String(look))
        changed()
    }
    /// The newest vehicle the child has earned but not been shown yet, if any. Showing it also puts them on it.
    func newVehicle(_ profileId: String) -> Int? {
        let open = VehicleRules.unlocked(totalWords(profileId))
        let seen = Int(repo.setting("vehseen_" + profileId) ?? "") ?? 0
        return open > seen ? open - 1 : nil
    }
    func sawVehicle(_ profileId: String, _ index: Int) {
        repo.setSetting("vehseen_" + profileId, String(index + 1))
        repo.setSetting("vehicle_" + profileId, VehicleRules.ids[index])
        changed()
    }

    /// Set by the smoke test so the plans page can be photographed without the store.
    var showPlansOnOpen = false

    /// Set by the smoke test so a coaching card can be photographed: the sound whose card opens straight away.
    /// Smoke test only: the first word of the game opens with "Did that sound right?" showing, for its screenshot.
    var selfCheckOnOpen = false
    var coachOnOpen: String?

    /// Called by the store whenever it has checked what is owned.
    func setStorePlan(_ plan: Plan, validUntil: Int64?) {
        let before = repo.entitlements()
        repo.setStoreEntitlement(type: plan == .free ? nil : Plans.entitlementType(plan), validUntil: validUntil)
        if repo.entitlements() != before { changed() }
    }

    func entitlements() -> Entitlements { Entitlements(flags: flags, owned: repo.entitlements()) }

    func setBackups(_ on: Bool) {
        repo.setSetting(SettingKey.backups, on ? nil : "off")
        repo.db.setExcludedFromBackup(!on)
        changed()
    }
}
