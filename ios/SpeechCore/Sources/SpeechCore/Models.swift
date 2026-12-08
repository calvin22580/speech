import Foundation

// Data model (spec 6.1). Field names and stored codes match android/core and the CSV exports.

public enum Position: String, CaseIterable, Codable, Sendable {
    case initial, medial, `final`
}

public enum Level: String, CaseIterable, Codable, Sendable {
    case isolation, words
    case twoWord = "two_word"
    case carrier, sentence
}

public enum PromptMode: String, CaseIterable, Codable, Sendable {
    case listenAndCopy = "listen_and_copy"
    case sayItYourself = "say_it_yourself"
}

/// Result of one trial. Named TrialResult to avoid clashing with Swift.Result.
public enum TrialResult: String, CaseIterable, Codable, Sendable {
    case correct
    case withHelp = "with_help"
    case notYet = "not_yet"
    case skipped, unscored

    public var isScored: Bool { self == .correct || self == .withHelp || self == .notYet }
}

public enum CompletedBy: String, Codable, Sendable {
    case childTap = "child_tap"
    case adultScore = "adult_score"
    case voice
    /// A listening game: the child picked the sound they heard.
    case listening
}

/// Where a trial came from. Only games and logged away-from-screen practice count as practice; a new words check never does.
public enum TrialSource: String, CaseIterable, Codable, Sendable {
    case game
    case awayFromScreen = "away_from_screen"
    case newWordsCheck = "new_words_check"

    /// Unknown or missing codes read as a game trial, which is what every trial before this field was.
    public static func parse(_ s: String?) -> TrialSource { s.flatMap(TrialSource.init(rawValue:)) ?? .game }
}

/// What the child said about their own recording, when "Child checks their own word" is on.
public enum SelfCheck: String, CaseIterable, Codable, Sendable {
    case none
    case thumbsUp = "thumbs_up"
    case tryAgain = "try_again"

    public static func parse(_ s: String?) -> SelfCheck { s.flatMap(SelfCheck.init(rawValue:)) ?? SelfCheck.none }
}

/// A target the adult has marked as achieved moves to the "Achieved" list and keeps all of its data.
public enum TargetStatus: String, CaseIterable, Codable, Sendable {
    case active, achieved

    public static func parse(_ s: String?) -> TargetStatus { s.flatMap(TargetStatus.init(rawValue:)) ?? .active }
}

public enum ScoringMode: String, Codable, Sendable { case three, two }

public enum AgeBand: String, CaseIterable, Codable, Sendable {
    case young = "4-5"
    case older = "6-8"
}

public struct SoundTarget: Hashable, Sendable, CustomStringConvertible {
    public let sound: String
    public let position: Position
    public init(_ sound: String, _ position: Position) { self.sound = sound; self.position = position }
    public var description: String { "\(sound):\(position.rawValue)" }

    public static func parse(_ s: String) -> SoundTarget? {
        let parts = s.split(separator: ":").map(String.init)
        guard parts.count == 2, let p = Position(rawValue: parts[1]) else { return nil }
        return SoundTarget(parts[0], p)
    }
}

public struct ProfileSettings: Equatable, Codable, Sendable {
    public var trialsPerGame = 20 // SET-01, 10...50 step 5
    public var repetitions = 1 // SET-02, 1...5
    public var dailyGoal = 60 // SET-03, 20...200
    public var scoringButtons = ScoringMode.three // SET-04
    public var writtenWord = false // SET-05
    public var calmMode = false // SET-06
    public var voiceVolume: Double = 1 // SET-07
    public var effectsVolume: Double = 0.7
    public var musicVolume: Double = 0.4
    public var reviewThreshold = 80 // RPT-06
    /// The game moves on when it hears the child say something. It listens for a voice only and never judges the speech.
    public var voiceTrigger = false
    /// The child can record a word and hear themselves, then the model again. Nothing is kept after the game.
    public var recordPlayback = false
    /// After listening back, the child says whether it sounded right (thumbs up or try again). Off by default.
    public var childSelfCheck = false
    /// A "First, then" board before each game: the game, then the reward, ticked as each is done. Off by default.
    public var firstThen = false

    public init() {}

    public func clamped() -> ProfileSettings {
        var s = self
        s.trialsPerGame = (min(max(trialsPerGame, 10), 50) / 5) * 5
        s.repetitions = min(max(repetitions, 1), 5)
        s.dailyGoal = min(max(dailyGoal, 20), 200)
        s.voiceVolume = min(max(voiceVolume, 0), 1)
        s.effectsVolume = min(max(effectsVolume, 0), 1)
        s.musicVolume = min(max(musicVolume, 0), 1)
        s.reviewThreshold = min(max(reviewThreshold, 50), 100)
        return s
    }

    enum CodingKeys: String, CodingKey {
        case trialsPerGame, repetitions, dailyGoal, scoringButtons, writtenWord, calmMode, voiceVolume, effectsVolume, musicVolume, reviewThreshold, voiceTrigger, recordPlayback
        case childSelfCheck, firstThen
    }

    /// Lenient decoding: missing keys keep their defaults, so older stored settings still load.
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        trialsPerGame = try c.decodeIfPresent(Int.self, forKey: .trialsPerGame) ?? trialsPerGame
        repetitions = try c.decodeIfPresent(Int.self, forKey: .repetitions) ?? repetitions
        dailyGoal = try c.decodeIfPresent(Int.self, forKey: .dailyGoal) ?? dailyGoal
        scoringButtons = try c.decodeIfPresent(ScoringMode.self, forKey: .scoringButtons) ?? scoringButtons
        writtenWord = try c.decodeIfPresent(Bool.self, forKey: .writtenWord) ?? writtenWord
        calmMode = try c.decodeIfPresent(Bool.self, forKey: .calmMode) ?? calmMode
        voiceVolume = try c.decodeIfPresent(Double.self, forKey: .voiceVolume) ?? voiceVolume
        effectsVolume = try c.decodeIfPresent(Double.self, forKey: .effectsVolume) ?? effectsVolume
        musicVolume = try c.decodeIfPresent(Double.self, forKey: .musicVolume) ?? musicVolume
        reviewThreshold = try c.decodeIfPresent(Int.self, forKey: .reviewThreshold) ?? reviewThreshold
        voiceTrigger = try c.decodeIfPresent(Bool.self, forKey: .voiceTrigger) ?? voiceTrigger
        recordPlayback = try c.decodeIfPresent(Bool.self, forKey: .recordPlayback) ?? recordPlayback
        childSelfCheck = try c.decodeIfPresent(Bool.self, forKey: .childSelfCheck) ?? childSelfCheck
        firstThen = try c.decodeIfPresent(Bool.self, forKey: .firstThen) ?? firstThen
    }
}

public struct Profile: Identifiable, Equatable, Sendable {
    public static let maxNickname = 20 // PRF-01
    public static let maxNotes = 500

    public var id: String
    public var nickname: String
    public var avatarId: String
    public var group: String?
    public var ageBand: AgeBand?
    public var notes: String
    public var settings: ProfileSettings
    public var createdAt: Int64
    public var updatedAt: Int64
    public var lastPlayedAt: Int64?
    public var archivedAt: Int64?
    /// Favourite theme (dinosaurs, football, unicorns, vehicles, animals, space), or nil for none.
    public var theme: String?
    /// The last local day (yyyy-mm-dd) this child practised, kept up to date as trials are written.
    public var lastActiveDay: String?
    /// How far the child's garden has grown. Only ever goes up.
    public var growthLevel: Int

    public init(id: String, nickname: String, avatarId: String, group: String? = nil, ageBand: AgeBand? = nil, notes: String = "",
                settings: ProfileSettings = ProfileSettings(), createdAt: Int64, updatedAt: Int64, lastPlayedAt: Int64? = nil, archivedAt: Int64? = nil,
                theme: String? = nil, lastActiveDay: String? = nil, growthLevel: Int = 0) {
        self.id = id; self.nickname = String(nickname.prefix(Profile.maxNickname)); self.avatarId = avatarId; self.group = group
        self.ageBand = ageBand; self.notes = String(notes.prefix(Profile.maxNotes)); self.settings = settings
        self.createdAt = createdAt; self.updatedAt = updatedAt; self.lastPlayedAt = lastPlayedAt; self.archivedAt = archivedAt
        self.theme = theme; self.lastActiveDay = lastActiveDay; self.growthLevel = growthLevel
    }
}

public struct Target: Identifiable, Equatable, Hashable, Sendable {
    public static let maxActive = 6 // TGT-04

    public var id: String
    public var profileId: String
    public var soundId: String
    public var position: Position
    public var level: Level
    public var promptMode: PromptMode
    public var carrierStemId: String? // nil = automatic default (TGT-09)
    public var weight: Int // ENG-03: 1 normal, 2 extra
    public var excludedSounds: Set<String>
    public var hiddenItemIds: Set<String>
    /// Word lengths the adult ticked: 1, 2, 3 and 4 (four or more syllables). Empty = the starting ticks for the child's age.
    public var syllables: Set<Int>
    public var active: Bool
    public var startedAt: Int64
    public var endedAt: Int64?
    /// Achieved targets keep their data and sit in their own list.
    public var status: TargetStatus
    public var achievedAt: Int64?
    /// Play 10 to 15 words with the sound, just to listen to, before each game. Off by default.
    public var listenFirst: Bool

    public init(id: String, profileId: String, soundId: String, position: Position, level: Level, promptMode: PromptMode = .listenAndCopy,
                carrierStemId: String? = nil, weight: Int = 1, excludedSounds: Set<String> = [], hiddenItemIds: Set<String> = [],
                syllables: Set<Int> = [], active: Bool = true, startedAt: Int64, endedAt: Int64? = nil,
                status: TargetStatus = .active, achievedAt: Int64? = nil, listenFirst: Bool = false) {
        self.id = id; self.profileId = profileId; self.soundId = soundId; self.position = position; self.level = level
        self.promptMode = promptMode; self.carrierStemId = carrierStemId; self.weight = weight; self.excludedSounds = excludedSounds
        self.hiddenItemIds = hiddenItemIds; self.syllables = syllables; self.active = active; self.startedAt = startedAt; self.endedAt = endedAt
        self.status = status; self.achievedAt = achievedAt; self.listenFirst = listenFirst
    }
}

public struct CustomItem: Identifiable, Equatable, Sendable {
    public var id: String
    public var profileId: String? // nil = device-wide
    public var text: String
    public var soundId: String
    public var position: Position
    public var image: String
    public init(id: String, profileId: String?, text: String, soundId: String, position: Position, image: String) {
        self.id = id; self.profileId = profileId; self.text = text; self.soundId = soundId; self.position = position; self.image = image
    }
}

public struct PracticeItem: Equatable, Hashable, Sendable {
    public var itemId: String?
    public var customItemId: String?
    public var targetId: String
    public var soundId: String
    public var position: Position
    public var level: Level
    public var promptMode: PromptMode
    public var word: String
    public var display: String
    public var image: String
    public var isSoundCard = false
    /// How the picture should act out a two-word phrase ("color:#E5352B", "scale:0.55", "anim:jump", "sparkle").
    public var effect: String?
    /// Small symbol for the carrier phrase in use ("eye" for "I can see a…").
    public var stemIcon: String?

    public init(itemId: String?, customItemId: String?, targetId: String, soundId: String, position: Position, level: Level,
                promptMode: PromptMode, word: String, display: String, image: String, isSoundCard: Bool = false) {
        self.itemId = itemId; self.customItemId = customItemId; self.targetId = targetId; self.soundId = soundId; self.position = position
        self.level = level; self.promptMode = promptMode; self.word = word; self.display = display; self.image = image; self.isSoundCard = isSoundCard
    }

    public var identity: String { itemId ?? customItemId ?? "card:\(soundId)" }
}

public struct Session: Identifiable, Equatable, Sendable {
    public var id: String
    public var gameId: String
    public var themeId: String
    public var startedAt: Int64
    public var endedAt: Int64?
    public var endReason: String? // finished | quit
    public var scored: Bool
    public var scoringMode: ScoringMode
    public var note: String
    public var appVersion: String
    public var contentVersion: String
    public var players: [String] // seat = index (MP-01)

    public init(id: String, gameId: String, themeId: String, startedAt: Int64, endedAt: Int64? = nil, endReason: String? = nil, scored: Bool,
                scoringMode: ScoringMode, note: String = "", appVersion: String, contentVersion: String, players: [String]) {
        self.id = id; self.gameId = gameId; self.themeId = themeId; self.startedAt = startedAt; self.endedAt = endedAt; self.endReason = endReason
        self.scored = scored; self.scoringMode = scoringMode; self.note = note; self.appVersion = appVersion; self.contentVersion = contentVersion; self.players = players
    }
}

public struct Trial: Identifiable, Equatable, Sendable {
    public var id: String
    public var sessionId: String
    public var profileId: String
    public var targetId: String
    public var itemId: String?
    public var customItemId: String?
    public var itemText: String
    public var soundId: String
    public var position: Position
    public var level: Level
    public var promptMode: PromptMode
    public var modelPlayed: Bool
    public var repetitionIndex: Int
    public var isRetry: Bool
    public var result: TrialResult
    public var completedBy: CompletedBy
    public var presentedAt: Int64 // epoch ms, UTC
    public var completedAt: Int64
    public var scoredAt: Int64?
    public var scoreEdited: Bool
    public var tzOffsetMin: Int // TEC-15: device offset at the time
    public var gameId: String
    public var seat: Int
    public var source: TrialSource
    public var selfCheck: SelfCheck

    public init(id: String, sessionId: String, profileId: String, targetId: String, itemId: String?, customItemId: String?, itemText: String,
                soundId: String, position: Position, level: Level, promptMode: PromptMode, modelPlayed: Bool, repetitionIndex: Int = 1,
                isRetry: Bool = false, result: TrialResult, completedBy: CompletedBy, presentedAt: Int64, completedAt: Int64,
                scoredAt: Int64? = nil, scoreEdited: Bool = false, tzOffsetMin: Int, gameId: String, seat: Int = 0,
                source: TrialSource = .game, selfCheck: SelfCheck = .none) {
        self.id = id; self.sessionId = sessionId; self.profileId = profileId; self.targetId = targetId; self.itemId = itemId
        self.customItemId = customItemId; self.itemText = itemText; self.soundId = soundId; self.position = position; self.level = level
        self.promptMode = promptMode; self.modelPlayed = modelPlayed; self.repetitionIndex = repetitionIndex; self.isRetry = isRetry
        self.result = result; self.completedBy = completedBy; self.presentedAt = presentedAt; self.completedAt = completedAt
        self.scoredAt = scoredAt; self.scoreEdited = scoreEdited; self.tzOffsetMin = tzOffsetMin; self.gameId = gameId; self.seat = seat
        self.source = source; self.selfCheck = selfCheck
    }

    /// Local calendar day ("practice day"), yyyy-mm-dd.
    public var localDay: String { Dates.localDay(completedAt, tzOffsetMin) }
}

public struct StickerPlacement: Codable, Equatable, Sendable {
    public var sticker: String
    public var x: Double
    public var y: Double
    public var page: Int
    public init(sticker: String, x: Double, y: Double, page: Int) { self.sticker = sticker; self.x = x; self.y = y; self.page = page }
}

public struct RewardState: Codable, Equatable, Sendable {
    public var profileId: String
    public var stars = 0
    public var stickers: [String] = []
    public var completedGames = 0
    public var currentWorld = 0
    public var equippedItem: String?
    public var goalDays: Set<String> = []
    public var placements: [StickerPlacement] = []
    /// Stickers won from finished games on `stickerDay` (limit per day, RewardRules.stickersPerDay).
    public var stickerDay: String?
    public var stickersToday: Int?
    public init(profileId: String) { self.profileId = profileId }
}

// MARK: - Dates without Calendar, so results match Android exactly

func floorDiv(_ a: Int64, _ b: Int64) -> Int64 {
    let q = a / b
    return (a % b != 0 && ((a < 0) != (b < 0))) ? q - 1 : q
}

func floorMod(_ a: Int64, _ b: Int64) -> Int64 { a - floorDiv(a, b) * b }

public enum Dates {
    static let day: Int64 = 86_400_000

    public static func nowMs() -> Int64 { Int64((Date().timeIntervalSince1970 * 1000).rounded()) }

    /// yyyy-mm-dd for an instant shifted by a fixed offset.
    public static func localDay(_ epochMs: Int64, _ offsetMin: Int) -> String {
        civil(floorDiv(epochMs + Int64(offsetMin) * 60_000, day))
    }

    public static func localTime(_ epochMs: Int64, _ offsetMin: Int) -> String {
        let ms = floorMod(epochMs + Int64(offsetMin) * 60_000, day)
        let s = ms / 1000
        return String(format: "%02d:%02d:%02d", Int(s / 3600), Int((s / 60) % 60), Int(s % 60))
    }

    public static func isoUtc(_ epochMs: Int64) -> String { localDay(epochMs, 0) + "T" + localTime(epochMs, 0) + "Z" }

    /// Days since epoch to a civil date (Howard Hinnant's algorithm).
    public static func civil(_ daysSinceEpoch: Int64) -> String {
        let z = daysSinceEpoch + 719_468
        let era = floorDiv(z, 146_097)
        let doe = z - era * 146_097
        let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146_096) / 365
        var y = yoe + era * 400
        let doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        let mp = (5 * doy + 2) / 153
        let d = doy - (153 * mp + 2) / 5 + 1
        let m = mp < 10 ? mp + 3 : mp - 9
        if m <= 2 { y += 1 }
        return String(format: "%04d-%02d-%02d", Int(y), Int(m), Int(d))
    }

    public static func dayNumber(_ day: String) -> Int64 {
        let parts = day.split(separator: "-").compactMap { Int64($0) }
        guard parts.count == 3 else { return 0 }
        let (y0, m, d) = (parts[0], parts[1], parts[2])
        let y = m <= 2 ? y0 - 1 : y0
        let era = floorDiv(y, 400)
        let yoe = y - era * 400
        let mp = (m + 9) % 12
        let doy = (153 * mp + 2) / 5 + d - 1
        let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146_097 + doe - 719_468
    }

    public static func addDays(_ day: String, _ n: Int) -> String { civil(dayNumber(day) + Int64(n)) }

    /// Monday-based week key (yyyy-mm-dd of that Monday). 1970-01-01 was a Thursday.
    public static func weekStart(_ day: String) -> String {
        let n = dayNumber(day)
        return civil(n - floorMod(n + 3, 7))
    }

    /// 0 = Monday.
    public static func weekday(_ day: String) -> Int { Int(floorMod(dayNumber(day) + 3, 7)) }
}
