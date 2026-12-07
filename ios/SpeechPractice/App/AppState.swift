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
    case adultHome
    case profileDetail(String)
    case targetEditor(String, String?)
    case progress(String)
    case bulkAdd, groupOverview, deviceSettings, about
    case customWords(String)

    var child: Bool {
        switch self {
        case .whoIsPlaying, .hub, .play, .reward, .stickers: return true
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

    var screen: Screen { stack.last ?? .whoIsPlaying }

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
        #if DEBUG
        if let name = UserDefaults.standard.string(forKey: "smoke") { openForSmokeTest(name) }
        #endif
    }

    func changed() { version += 1 }

    func go(_ s: Screen) { stack.append(s) }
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

    func applyVolumes(_ p: Profile) { voice.voiceVolume = p.settings.voiceVolume; voice.effectsVolume = p.settings.effectsVolume }

    func avatar(_ id: String) -> Avatar { pack.avatarById[id] ?? pack.avatars[0] }

    // MARK: home programme (the therapist's plan for practice at home, sent as a short code)

    func weeklyAim(_ profileId: String) -> Int? { repo.setting("aim_days_" + profileId).flatMap { Int($0) } }
    func programmeNote(_ profileId: String) -> String? { repo.setting("plan_note_" + profileId) }

    /// The child's current sounds and settings as a programme to send home.
    func programme(for profile: Profile, daysPerWeek: Int, note: String) -> HomeProgramme {
        let active = repo.targets(profile.id).filter(\.active)
        return HomeProgramme(targets: active.map { ProgrammeTarget(soundId: $0.soundId, position: $0.position, level: $0.level, mode: $0.promptMode) },
                             daysPerWeek: daysPerWeek, trialsPerGame: profile.settings.trialsPerGame, repetitions: profile.settings.repetitions, note: note)
    }

    /// Makes a received programme this child's current plan. Sounds already there are kept and updated, others are
    /// switched off (never deleted, so history stays). Returns how many sounds were set.
    @discardableResult
    func apply(_ plan: HomeProgramme, to profile: Profile) -> Int {
        let wanted = plan.targets.filter { pack.soundById[$0.soundId]?.targetable == true }
        guard !wanted.isEmpty else { return 0 }
        let existing = repo.targets(profile.id)
        for t in existing where t.active && !wanted.contains(where: { $0.soundId == t.soundId && $0.position == t.position }) {
            repo.setTargetActive(t, false)
        }
        for w in wanted {
            if var t = existing.first(where: { $0.soundId == w.soundId && $0.position == w.position }) {
                if !t.active { repo.setTargetActive(t, true); t = repo.targets(profile.id).first { $0.id == t.id } ?? t }
                t.level = w.level
                t.promptMode = w.mode
                repo.saveTarget(t)
            } else {
                _ = repo.newTarget(profile.id, sound: w.soundId, position: w.position, level: w.level, mode: w.mode)
            }
        }
        var p = profile
        p.settings.trialsPerGame = plan.trialsPerGame
        p.settings.repetitions = plan.repetitions
        repo.saveProfile(p)
        repo.setSetting("aim_days_" + profile.id, String(plan.daysPerWeek))
        repo.setSetting("plan_note_" + profile.id, plan.note.isEmpty ? nil : plan.note)
        changed()
        return wanted.count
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
