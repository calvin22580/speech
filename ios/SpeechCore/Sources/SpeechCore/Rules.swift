import Foundation

/// Adult gate (ADL-02): a written, randomised question pre-readers can't answer.
public final class AdultGate {
    public struct Question: Equatable {
        public let text: String
        public let answer: Int
    }

    private let words = ["zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve"]
    private var rng: Rng
    private let clock: () -> Int64
    private var failures = 0
    private var lockedUntil: Int64 = 0
    private var last: Question?

    public init(rng: Rng = Rng(), clock: @escaping () -> Int64 = Dates.nowMs) {
        self.rng = rng
        self.clock = clock
    }

    /// A new question every time the gate opens (AC-07).
    public func newQuestion() -> Question {
        var q: Question
        repeat {
            let a = Int.random(in: 3..<10, using: &rng)
            let b = Int.random(in: 2..<10, using: &rng)
            q = Question(text: "Type the answer: \(words[a]) plus \(words[b])", answer: a + b)
        } while q == last
        last = q
        return q
    }

    public var secondsLocked: Int { Int((max(lockedUntil - clock(), 0) + 999) / 1000) }

    /// After 3 failed attempts, a 30-second wait.
    public func check(_ q: Question, _ input: String) -> Bool {
        attempt(Int(input.trimmingCharacters(in: .whitespacesAndNewlines)) == q.answer)
    }

    /// Counts one try at the gate, whether it was the question or the PIN, so both share the 3-tries-then-wait rule.
    /// Returns false while the wait is running, even for a right answer.
    public func attempt(_ ok: Bool) -> Bool {
        if clock() < lockedUntil { return false }
        if ok {
            failures = 0
        } else {
            failures += 1
            if failures >= 3 {
                failures = 0
                lockedUntil = clock() + 30_000
            }
        }
        return ok
    }
}

/// Rewards for effort, never accuracy (spec 8). Pure rules; the data layer stores RewardState.
public final class RewardRules {
    public struct GameReward {
        public let state: RewardState
        public let sticker: String?
        public let goalSticker: String?
        public let newWorld: Bool
        public let newItems: [AvatarItem]
    }

    public static let gamesPerWorld = 5 // RWD-03
    /// Game stickers are won by the first three finished games each day, so they stay special (the daily-goal sticker is extra).
    public static let stickersPerDay = 3
    public static let worlds = 3 // one per theme (GAM-07)

    private let pack: ContentPack
    public init(pack: ContentPack) { self.pack = pack }

    public func worldsUnlocked(_ s: RewardState) -> Int { min(1 + s.completedGames / RewardRules.gamesPerWorld, RewardRules.worlds) }

    /// Dress-up items unlocked by `stars`: the everyday ones, plus those of the child's favourite `theme`.
    public func unlockedItems(_ stars: Int, theme: String? = nil) -> [AvatarItem] {
        pack.avatarItems.filter { stars >= $0.stars && ($0.theme == nil || $0.theme == theme) }
    }

    /// Every completed trial earns a star whatever its score (RWD-01); a finished game earns a sticker with no duplicates
    /// until the pack is complete (RWD-02); reaching today's goal earns a special sticker once per day (RWD-05).
    public func applyGame(_ before: RewardState, trialsCompleted: Int, finished: Bool, todayTrials: Int, dailyGoal: Int, today: String) -> GameReward {
        var s = before
        s.stars += trialsCompleted
        var sticker: String?
        let worldsBefore = worldsUnlocked(before)
        if s.stickerDay != today { s.stickerDay = today; s.stickersToday = 0 }
        if finished, !pack.stickerPacks.isEmpty {
            if (s.stickersToday ?? 0) < RewardRules.stickersPerDay {
                let packIdx = Int(floorMod(Int64(s.currentWorld), Int64(pack.stickerPacks.count)))
                let stickers = pack.stickerPacks[packIdx].stickers
                let owned = Set(s.stickers)
                let pick = stickers.first { !owned.contains($0) } ?? stickers[s.completedGames % stickers.count]
                sticker = pick
                s.stickers.append(pick)
                s.stickersToday = (s.stickersToday ?? 0) + 1
            }
            s.completedGames += 1
        }
        var goalSticker: String?
        if todayTrials >= dailyGoal && !s.goalDays.contains(today) && !pack.goalStickers.isEmpty {
            let g = pack.goalStickers[s.goalDays.count % pack.goalStickers.count]
            goalSticker = g
            s.goalDays.insert(today)
            s.stickers.append(g)
        }
        let newWorld = worldsUnlocked(s) > worldsBefore
        if newWorld { s.currentWorld = worldsUnlocked(s) - 1 }
        let had = Set(unlockedItems(before.stars))
        let newItems = unlockedItems(s.stars).filter { !had.contains($0) }
        return GameReward(state: s, sticker: sticker, goalSticker: goalSticker, newWorld: newWorld, newItems: newItems)
    }
}

/// Sticker book rules: each sticker won can be stuck once, a page holds a set number, and a full page opens the next.
public enum StickerBook {
    public static let pageCapacity = 10
    public static let pages = 4

    public static func count(_ s: RewardState, page: Int) -> Int { s.placements.filter { $0.page == page }.count }
    public static func isFull(_ s: RewardState, page: Int) -> Bool { count(s, page: page) >= pageCapacity }

    /// Pages the child can open: the first, plus one more for every page filled in order.
    public static func pagesOpen(_ s: RewardState) -> Int {
        var open = 1
        while open < pages && isFull(s, page: open - 1) { open += 1 }
        return open
    }

    /// Stickers won but not on a page yet, in the order they were won.
    public static func tray(_ s: RewardState) -> [String] {
        var placed: [String: Int] = [:]
        for p in s.placements { placed[p.sticker, default: 0] += 1 }
        var out: [String] = []
        for st in s.stickers {
            if let n = placed[st], n > 0 { placed[st] = n - 1 } else { out.append(st) }
        }
        return out
    }
}

/// LIC-01: one place decides what is unlocked, so pricing can change without touching games or data.
public struct Entitlement: Equatable, Sendable {
    public let type: String // family | therapist (older: full | school)
    public let source: String
    public let validUntil: Int64?
    public init(type: String, source: String, validUntil: Int64? = nil) { self.type = type; self.source = source; self.validUntil = validUntil }
}

public enum Plan: Sendable { case free, family, therapist }

/// The plans on sale. Prices shown in the app come from the store; the ones here are only the fallback wording.
public enum Plans {
    public static let familyProduct = "uk.speechpractice.app.family.yearly"
    public static let therapistProduct = "uk.speechpractice.app.therapist.yearly"
    public static let trialDays = 7
    public static let familyMaxProfiles = 4
    public static let familyPrice = "£39.99 a year"
    public static let therapistPrice = "£79.99 a year"
    public static let products = [familyProduct, therapistProduct]
    public static func planFor(_ productId: String) -> Plan { productId == familyProduct ? .family : productId == therapistProduct ? .therapist : .free }
    public static func entitlementType(_ plan: Plan) -> String { switch plan { case .family: return "family"; case .therapist: return "therapist"; case .free: return "" } }
    public static func name(_ plan: Plan) -> String { switch plan { case .family: return "Family"; case .therapist: return "Therapist"; case .free: return "Free" } }
}

public struct Entitlements {
    private let trialMaxProfiles = 1
    private let trialGames: Set<String> = ["ladder", "balloon"]
    private let trialSounds: Set<String> = ["k", "s"]
    private let flags: FeatureFlags
    private let owned: [Entitlement]
    private let clock: () -> Int64

    public init(flags: FeatureFlags, owned: [Entitlement], clock: @escaping () -> Int64 = Dates.nowMs) {
        self.flags = flags; self.owned = owned; self.clock = clock
    }

    private func has(_ types: Set<String>) -> Bool {
        let now = clock()
        return owned.contains { types.contains($0.type) && ($0.validUntil.map { $0 > now } ?? true) }
    }
    /// With the free/full split switched off (testing builds) everyone has everything.
    public var plan: Plan {
        if !flags.enforceTrial || has(["therapist", "school"]) { return .therapist }
        if has(["family", "full"]) { return .family }
        return .free
    }
    /// True when the free/full split is switched on, so the app should show plans and prices.
    public var selling: Bool { flags.enforceTrial }
    public var isFull: Bool { plan != .free }
    public var isTherapist: Bool { plan == .therapist }
    public func canAddProfile(existing: Int) -> Bool {
        switch plan { case .therapist: return true; case .family: return existing < Plans.familyMaxProfiles; case .free: return existing < trialMaxProfiles }
    }
    public func canPlay(_ gameId: String) -> Bool { isFull || trialGames.contains(gameId) }
    public func canTarget(_ soundId: String) -> Bool { isFull || trialSounds.contains(soundId) }
}

/// Voice trigger: decides from loudness alone when someone has said something and then stopped. It never looks at what was
/// said, so it cannot judge speech; it only saves the child a button press. Feed it microphone levels in decibels
/// (0 = as loud as the microphone goes, about -60 = a quiet room).
public final class VoiceGate {
    private let minSpeechMs: Int
    private let pauseMs: Int
    private let marginDb: Double
    private let settleMs: Int
    private var settled = 0
    private var floorDb = -60.0
    private var loudMs = 0
    private var quietMs = 0
    /// True once a voice has been heard (before the closing pause).
    public private(set) var heard = false
    /// True while the current sound is above the room's background level.
    public private(set) var loud = false

    public init(minSpeechMs: Int = 180, pauseMs: Int = 450, marginDb: Double = 12, settleMs: Int = 300) {
        self.minSpeechMs = minSpeechMs; self.pauseMs = pauseMs; self.marginDb = marginDb; self.settleMs = settleMs
    }

    /// How loud a sound must be to count: well above the room, but never so high that a quiet child is missed.
    public var thresholdDb: Double { min(max(floorDb + marginDb, -42), -14) }

    /// One reading of `db` covering `ms` milliseconds. Returns true once speech and then a pause have been heard.
    public func feed(_ db: Double, ms: Int) -> Bool {
        if settled < settleMs {
            // The first moments measure the room. A room louder than -30 is treated as -30 so the gate can still open.
            floorDb = settled == 0 ? db : max(floorDb, db)
            floorDb = min(max(floorDb, -70), -30)
            settled += ms
            return false
        }
        loud = db >= thresholdDb
        if loud {
            loudMs += ms
            quietMs = 0
            if loudMs >= minSpeechMs { heard = true }
        } else {
            quietMs += ms
            if !heard && quietMs >= 250 { loudMs = 0 } // a click or a bump, not a voice
            if heard && quietMs >= pauseMs { return true }
        }
        return false
    }

    public func reset() { settled = 0; loudMs = 0; quietMs = 0; heard = false; loud = false }
}

/// Home practice at a glance for the grown-up: which of the last seven days had any practice, and how many days in a
/// row. Shown only in the grown-ups' area, so it encourages a routine without putting pressure on the child.
public enum PracticeDays {
    private static let day: Int64 = 86_400_000
    /// Oldest first, today last.
    public static func lastWeek(_ days: Set<String>, nowMs: Int64, offsetMin: Int) -> [Bool] {
        stride(from: 6, through: 0, by: -1).map { days.contains(Dates.localDay(nowMs - Int64($0) * day, offsetMin)) }
    }
    /// Days in a row up to today, or up to yesterday if today has no practice yet (so the run is not "lost" at breakfast).
    public static func inARow(_ days: Set<String>, nowMs: Int64, offsetMin: Int) -> Int {
        var k: Int64 = days.contains(Dates.localDay(nowMs, offsetMin)) ? 0 : 1
        var n = 0
        while days.contains(Dates.localDay(nowMs - k * day, offsetMin)) { n += 1; k += 1 }
        return n
    }
    public static func summary(_ days: Set<String>, nowMs: Int64, offsetMin: Int, goalDays: Int? = nil) -> String {
        let week = lastWeek(days, nowMs: nowMs, offsetMin: offsetMin).filter { $0 }.count
        let run = inARow(days, nowMs: nowMs, offsetMin: offsetMin)
        var a = week == 0 ? "No practice in the last 7 days" : "Practised on \(week) of the last 7 days"
        if let goalDays { a += " (aim: \(goalDays))" }
        return run >= 2 ? "\(a), \(run) days in a row" : a
    }
}

/// A home programme: the sounds and settings a therapist wants a child to practise at home, packed into a short code
/// that can be sent by message or email and typed or pasted into the family's app. It holds no name and nothing about
/// the child, only what to practise.
public struct ProgrammeTarget: Equatable, Sendable {
    public let soundId: String
    public let position: Position
    public let level: Level
    public let mode: PromptMode
    public init(soundId: String, position: Position, level: Level, mode: PromptMode) {
        self.soundId = soundId; self.position = position; self.level = level; self.mode = mode
    }
}

public struct HomeProgramme: Equatable, Sendable {
    public static let prefix = "SP1-"
    public static let end = "."
    public static let maxNote = 200

    public let targets: [ProgrammeTarget]
    public let daysPerWeek: Int
    public let trialsPerGame: Int
    public let repetitions: Int
    public let note: String

    public init(targets: [ProgrammeTarget], daysPerWeek: Int = 5, trialsPerGame: Int = 20, repetitions: Int = 1, note: String = "") {
        self.targets = targets; self.daysPerWeek = daysPerWeek; self.trialsPerGame = trialsPerGame; self.repetitions = repetitions; self.note = note
    }

    public func encode() -> String {
        var lines = ["v1", "days=\(min(max(daysPerWeek, 1), 7))", "words=\(trialsPerGame)", "reps=\(repetitions)"]
        let trimmed = note.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmed.isEmpty {
            lines.append("note=" + String(trimmed.prefix(HomeProgramme.maxNote)).replacingOccurrences(of: "%", with: "%25").replacingOccurrences(of: "\n", with: "%0A"))
        }
        for t in targets.prefix(Target.maxActive) {
            lines.append("t=\(t.soundId)/\(t.position.rawValue)/\(t.level.rawValue)/\(t.mode.rawValue)")
        }
        let b64 = Data(lines.joined(separator: "\n").utf8).base64EncodedString()
            .replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
        return HomeProgramme.prefix + b64 + HomeProgramme.end
    }

    /// Reads a code however it was pasted (spaces, line breaks or words around it). Nil if it is not a programme.
    public static func decode(_ text: String) -> HomeProgramme? {
        guard let start = text.range(of: prefix) else { return nil }
        var rest = text[start.upperBound...]
        // The code ends at its full stop, so a line break in the middle or words after it do no harm.
        if let stop = rest.range(of: end) { rest = rest[..<stop.lowerBound] }
        var body = String(rest.filter { ($0.isASCII && ($0.isLetter || $0.isNumber)) || $0 == "-" || $0 == "_" })
            .replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while body.count % 4 != 0 { body += "=" }
        guard let data = Data(base64Encoded: body), let plain = String(data: data, encoding: .utf8) else { return nil }
        let lines = plain.components(separatedBy: "\n")
        guard lines.first == "v1" else { return nil }
        var days = 5, words = 20, reps = 1, note = ""
        var targets: [ProgrammeTarget] = []
        for line in lines.dropFirst() {
            guard let eq = line.firstIndex(of: "=") else { continue }
            let key = String(line[..<eq])
            let value = String(line[line.index(after: eq)...])
            switch key {
            case "days": days = Int(value) ?? days
            case "words": words = Int(value) ?? words
            case "reps": reps = Int(value) ?? reps
            case "note": note = String(value.replacingOccurrences(of: "%0A", with: "\n").replacingOccurrences(of: "%25", with: "%").prefix(maxNote))
            case "t":
                let p = value.components(separatedBy: "/")
                guard p.count == 4, let position = Position(rawValue: p[1]), let level = Level(rawValue: p[2]), let mode = PromptMode(rawValue: p[3]) else { return nil }
                targets.append(ProgrammeTarget(soundId: p[0], position: position, level: level, mode: mode))
            default: break
            }
        }
        guard !targets.isEmpty else { return nil }
        var settings = ProfileSettings()
        settings.trialsPerGame = words
        settings.repetitions = reps
        let clamped = settings.clamped()
        return HomeProgramme(targets: Array(targets.prefix(Target.maxActive)), daysPerWeek: min(max(days, 1), 7),
                             trialsPerGame: clamped.trialsPerGame, repetitions: clamped.repetitions, note: note)
    }
}

/// Vehicles for the map: a new one for every 200 words practised, eleven in all. After the last one, every further 200
/// words unlocks a paint colour or a map background, turn about.
public enum VehicleRules {
    public static let wordsEach = 200
    public static let ids = ["v_skates", "v_skateboard", "v_scooter", "v_bicycle", "v_car2", "v_car4", "v_jeep", "v_racecar", "v_helicopter", "v_plane", "v_rocket"]
    public static let names = ["Roller skates", "Skateboard", "Scooter", "Bicycle", "Little car", "Big car", "Jeep", "Racing car", "Helicopter", "Plane", "Rocket"]
    public static let paints = 6
    public static let backgrounds = 4
    /// How many vehicles a child with this many words has.
    public static func unlocked(_ words: Int) -> Int { min(max(words, 0) / wordsEach, ids.count) }
    private static func extras(_ words: Int) -> Int { max(0, (words - ids.count * wordsEach) / wordsEach) }
    /// Paint colours unlocked (the 1st, 3rd, 5th... reward after the last vehicle).
    public static func paintsUnlocked(_ words: Int) -> Int { min((extras(words) + 1) / 2, paints) }
    /// Map backgrounds unlocked (the 2nd, 4th, 6th... reward after the last vehicle).
    public static func backgroundsUnlocked(_ words: Int) -> Int { min(extras(words) / 2, backgrounds) }
    /// Words still to go until the next reward, or nil when everything is unlocked.
    public static func wordsToNext(_ words: Int) -> Int? {
        if paintsUnlocked(words) >= paints && backgroundsUnlocked(words) >= backgrounds { return nil }
        return wordsEach - max(words, 0) % wordsEach
    }
}

/// The caterpillar grows one part for every word. At these lengths the child is asked whether to add the tail or keep
/// going; at the last one the tail goes on by itself.
public enum CaterpillarRules {
    public static let askAt = [50, 70, 100]
    public static let tailAt = 150
    public static let styles = 6
}

/// Silly sentences: which box a practice word can go in, so the sentence always reads as real English.
/// Box 0 is who, 2 is what and 3 is where. Words that are not things (hug, thirty, north) are left out.
public enum SillyRules {
    public static let who = 0
    public static let what = 2
    public static let wherePlace = 3
    private static let whoWords: Set<String> = [
        "girl", "doctor", "chef", "princess", "teacher", "soldier", "magician", "engineer", "author", "athlete",
        "dragon", "fairy", "witch", "angel", "pirate", "ghost", "creature", "teddy", "robot", "doll", "snowman",
    ]
    private static let notThings: Set<String> = [
        "hug", "laughing", "dancing", "kiss", "juggling", "think", "thank you", "smile", "laugh", "speech", "magic", "wish",
        "hatching", "washing", "watching", "shopping", "north", "south", "night", "healthy", "half", "thirsty", "cough",
        "toothache", "breath", "thirteen", "thousand", "thursday", "thirty", "crash", "catch", "hockey", "golf", "yoga",
        "tennis", "skating", "surf", "fishing", "marathon", "chess", "birthday", "flash", "splash", "thunder", "sunshine",
        "rain", "froth", "cash", "luggage", "ice", "fire", "shadow",
    ]
    private static let whereWords: Set<String> = [
        "kitchen", "bathroom", "house", "shed", "bath", "bathtub", "shower", "bed", "sofa", "couch", "roof", "sea", "ocean",
        "volcano", "cliff", "reef", "wood", "bush", "hedge", "galaxy", "cloud", "rock", "bus", "boat", "ship", "slide",
    ]
    private static let notPlaces: Set<String> = ["deckchair", "statue"]

    /// The box for a word, or nil when it cannot be used.
    public static func box(word: String, category: String, plural: Bool) -> Int? {
        let w = word.lowercased()
        if notThings.contains(w) { return nil }
        let animal = category == "animals" && w != "cage"
        if !plural && (whoWords.contains(w) || animal) { return who }
        if animal { return nil }
        if whereWords.contains(w) || (category == "places" && !notPlaces.contains(w)) { return wherePlace }
        return what
    }

    /// Puts a describing word in front of the last word of a phrase: "an apple" with "big" is "a big apple".
    public static func describe(_ phrase: String, _ word: String) -> String {
        var parts = phrase.split(separator: " ").map(String.init)
        let adj = word.trimmingCharacters(in: .whitespaces)
        guard !parts.isEmpty, let first = adj.first else { return phrase }
        parts.insert(adj, at: parts.count - 1)
        let at = parts.count - 3
        if at >= 0, ["a", "an"].contains(parts[at].lowercased()) {
            let an = "aeiou".contains(first.lowercased())
            let upper = parts[at].first?.isUppercase == true
            parts[at] = an ? (upper ? "An" : "an") : (upper ? "A" : "a")
        }
        return parts.joined(separator: " ")
    }

    /// The whole sentence from the four boxes, with the describing word (if any) in front of box `at`.
    public static func sentence(_ parts: [String?], describing: String?, at: Int) -> String {
        var out: [String] = []
        for (i, p) in parts.enumerated() {
            guard let p else { continue }
            if let d = describing, i == at { out.append(describe(p, d)) } else { out.append(p) }
        }
        let text = out.joined(separator: " ")
        return text.prefix(1).uppercased() + String(text.dropFirst()) + "."
    }
}

/// Where an accessory sits on each animal friend so that it is worn, not balanced on top: glasses over the eyes, hats on
/// the head, the bow by one ear. All numbers are fractions of the friend's picture.
public enum AvatarFit {
    /// Centre (x, y) and width of the accessory's square picture, and how far it is tilted in degrees.
    public struct Spot: Equatable, Sendable {
        public let x: Double, y: Double, width: Double, tilt: Double
    }
    /// For each friend: how far down the eyes are, how far apart they are, and where the top of the head is.
    private static let faces: [String: [Double]] = [
        "bear": [0.45, 0.26, 0.16],
        "bee": [0.48, 0.22, 0.28],
        "butterfly": [0.52, 0.22, 0.33],
        "cat": [0.45, 0.28, 0.22],
        "chick": [0.43, 0.26, 0.19],
        "cow": [0.4, 0.21, 0.19],
        "dino": [0.42, 0.19, 0.23],
        "dog": [0.36, 0.21, 0.21],
        "dolphin": [0.44, 0.3, 0.28],
        "dragon": [0.42, 0.23, 0.22],
        "fox": [0.45, 0.22, 0.24],
        "frog": [0.31, 0.3, 0.21],
        "hamster": [0.43, 0.21, 0.22],
        "hedgehog": [0.52, 0.22, 0.3],
        "koala": [0.47, 0.25, 0.18],
        "lion": [0.43, 0.2, 0.21],
        "monkey": [0.43, 0.2, 0.16],
        "mouse": [0.42, 0.22, 0.21],
        "octopus": [0.43, 0.22, 0.12],
        "owl": [0.41, 0.22, 0.18],
        "panda": [0.44, 0.23, 0.16],
        "penguin": [0.36, 0.18, 0.16],
        "pig": [0.43, 0.26, 0.21],
        "rabbit": [0.52, 0.22, 0.35],
        "tiger": [0.42, 0.24, 0.21],
        "turtle": [0.35, 0.26, 0.18],
        "unicorn": [0.46, 0.2, 0.22],
        "whale": [0.43, 0.4, 0.19],
    ]
    private static let ids = [
        "🧢": "cap", "🎀": "bow", "🕶️": "glasses", "🎩": "tophat", "👑": "crown", "🥳": "party",
        // Theme items (Update Brief 4, 2.6).
        "🦕": "t_dino", "🍃": "t_leaf", "🏅": "t_medal", "🧣": "t_scarf", "💠": "t_gem", "💖": "t_heart",
        "🥽": "t_goggles", "🚗": "t_car", "🦚": "t_feather", "🌸": "t_daisy", "✨": "t_star", "🌛": "t_moon",
    ]

    /// `item` is the accessory's id or its emoji.
    public static func spot(avatarId: String, item: String) -> Spot {
        let f = faces[avatarId] ?? [0.43, 0.23, 0.2]
        let id = ids[item] ?? item
        switch id {
        case "glasses", "t_goggles": return Spot(x: 0.5, y: f[0], width: min(max(f[1] * 2.5, 0.45), 0.8), tilt: 0)
        case "bow": return Spot(x: 0.5 + f[1] * 0.95, y: f[2] + 0.04, width: 0.34, tilt: 16)
        // Hung round the neck, under the chin.
        case "t_medal": return Spot(x: 0.5, y: 0.86, width: 0.3, tilt: 0)
        case "t_scarf": return Spot(x: 0.5, y: 0.82, width: 0.5, tilt: 0)
        case "crown": return Spot(x: 0.5, y: f[2] - 0.08, width: 0.46, tilt: 0)
        case "party": return Spot(x: 0.5, y: f[2] - 0.13, width: 0.44, tilt: 8)
        // Other theme items are clipped on by one ear, like the bow.
        default:
            return id.hasPrefix("t_") ? Spot(x: 0.5 + f[1] * 0.95, y: f[2] + 0.03, width: 0.28, tilt: 16) : Spot(x: 0.5, y: f[2] - 0.1, width: 0.56, tilt: 0)
        }
    }
}

/// Where the child's friend sits in each vehicle, so they look as if they are driving it. Fractions of the vehicle's picture.
public enum VehicleSeats {
    public struct Seat: Equatable, Sendable {
        public let x: Double, y: Double, size: Double
    }
    private static let seats: [String: Seat] = [
        "v_skates": Seat(x: 0.45, y: 0.14, size: 0.42),
        "v_skateboard": Seat(x: 0.5, y: 0.36, size: 0.44),
        "v_scooter": Seat(x: 0.52, y: 0.3, size: 0.36),
        "v_bicycle": Seat(x: 0.4, y: 0.24, size: 0.34),
        "v_car2": Seat(x: 0.47, y: 0.38, size: 0.27),
        "v_car4": Seat(x: 0.52, y: 0.39, size: 0.24),
        "v_jeep": Seat(x: 0.42, y: 0.37, size: 0.27),
        "v_racecar": Seat(x: 0.47, y: 0.38, size: 0.23),
        "v_helicopter": Seat(x: 0.38, y: 0.5, size: 0.27),
        "v_plane": Seat(x: 0.62, y: 0.41, size: 0.21),
        "v_rocket": Seat(x: 0.55, y: 0.48, size: 0.22),
    ]
    public static func seat(_ vehicle: String) -> Seat { seats[vehicle] ?? Seat(x: 0.5, y: 0.3, size: 0.4) }
}

/// What a grown-up chose for the listening games: the sounds to tell apart (two to five), where in the word to listen
/// for them, how many sounds the child chooses between, and whether right answers are saved to progress.
public struct ListeningPlan: Equatable, Sendable {
    public var sounds: [String]
    public var places: Set<String>
    public var choices: Int
    public var save: Bool

    public init(sounds: [String] = [], places: Set<String> = ["initial"], choices: Int = 2, save: Bool = true) {
        self.sounds = sounds; self.places = places; self.choices = choices; self.save = save
    }

    /// A listening game needs at least two sounds to compare.
    public var ready: Bool { sounds.count >= ListeningRules.minSounds }
    public func encode() -> String {
        [sounds.joined(separator: ","), places.sorted().joined(separator: ","), String(choices), save ? "1" : "0"].joined(separator: "|")
    }

    public static func decode(_ text: String?) -> ListeningPlan {
        let parts = (text ?? "").components(separatedBy: "|")
        guard parts.count >= 4 else { return ListeningPlan() }
        let places = Set(parts[1].components(separatedBy: ",").filter { ListeningRules.places.contains($0) })
        return ListeningPlan(sounds: Array(parts[0].components(separatedBy: ",").filter { !$0.isEmpty }.prefix(ListeningRules.maxSounds)),
                             places: places.isEmpty ? ["initial"] : places, choices: min(max(Int(parts[2]) ?? 2, 2), 5), save: parts[3] == "1")
    }
}

public enum ListeningRules {
    public static let minSounds = 2
    public static let maxSounds = 5
    public static let alone = "alone"
    /// Where to listen: the sound on its own, or at the beginning, middle or end of words.
    public static let places = [alone, "initial", "medial", "final"]
    /// Games with a listening version. Hide and Seek and Silly Sentences are talking only.
    public static let games: Set<String> = ["ladder", "balloon", "monster", "dig", "rocket", "pairs", "caterpillar"]
    private static let prefix = "listen:"

    public static func planKey(_ profileId: String) -> String { "listening_" + profileId }
    public static func modeKey(_ profileId: String, _ gameId: String) -> String { "mode_\(profileId)_\(gameId)" }
    public static func isListening(_ targetId: String) -> Bool { targetId.hasPrefix(prefix) }
    /// The sound and the place a listening target stands for, or nil for a talking target.
    public static func parts(_ targetId: String) -> (sound: String, place: String)? {
        guard isListening(targetId) else { return nil }
        let bits = targetId.dropFirst(prefix.count).components(separatedBy: ":")
        guard bits.count == 2, !bits[0].isEmpty, places.contains(bits[1]) else { return nil }
        return (bits[0], bits[1])
    }
    /// How a place is written for a grown-up.
    public static func placeName(_ place: String) -> String {
        switch place {
        case alone: return "On its own"
        case "medial": return "Middle of words"
        case "final": return "End of words"
        default: return "Start of words"
        }
    }
    /// How a sound is written on the buttons the child chooses between.
    public static func symbol(_ soundId: String) -> String { soundId == "dh" ? "th" : soundId }

    /// One word list for each sound and place. Words never contain another of the chosen sounds, so there is one right answer.
    public static func targets(_ plan: ListeningPlan, profileId: String, now: Int64) -> [Target] {
        var out: [Target] = []
        for sound in plan.sounds.prefix(maxSounds) {
            for place in places where plan.places.contains(place) {
                out.append(Target(id: prefix + sound + ":" + place, profileId: profileId, soundId: sound,
                                  position: place == alone ? .initial : (Position(rawValue: place) ?? .initial),
                                  level: place == alone ? .isolation : .words,
                                  excludedSounds: Set(plan.sounds.filter { $0 != sound }), startedAt: now))
            }
        }
        return out
    }

    /// The sounds to show for one word: always the right one, with others from the plan, kept in the plan's order.
    public static func options<G: RandomNumberGenerator>(_ plan: ListeningPlan, correct: String, using rng: inout G) -> [String] {
        let others = Set(plan.sounds.filter { $0 != correct }.shuffled(using: &rng).prefix(min(max(plan.choices, 2), 5) - 1))
        let shown = plan.sounds.filter { $0 == correct || others.contains($0) }
        return shown.contains(correct) ? shown : shown + [correct]
    }
}
