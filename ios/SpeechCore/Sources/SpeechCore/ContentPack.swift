import Foundation

// Content pack (spec 9, TEC-19). Built by tools/validate_content.py; the app refuses a pack that fails validate().

public struct SoundCard: Decodable, Equatable, Sendable {
    public let emoji: String
    public let name: String
    public let say: String
}

public struct SoundDef: Decodable, Equatable, Sendable, Identifiable {
    public let id: String
    public let ipa: String
    public let label: String
    public let emoji: String
    public let positions: [String]
    public let phase: String
    private let cluster: Bool?
    public let card: SoundCard?
    private let vowel: Bool?
    /// How the sound is written on the buttons in the listening games ("k", "ee", "sp st").
    public let symbol: String?
    private let avoid: [String]?
    private let parts: [String]?

    public var isCluster: Bool { cluster ?? false }
    /// A vowel sound ("ee", "a", "oa").
    public var isVowel: Bool { vowel ?? false }
    /// Sounds a carrier phrase or describing word should not contain when this sound is practised (s-clusters: "s").
    public var avoidSounds: [String] { avoid ?? [] }
    /// The single sounds a cluster is made of. A word is not left out for containing one of them.
    public var partSounds: [String] { parts ?? [] }
    /// The sound can be said on its own: a consonant, or a vowel with a sound card. Clusters cannot.
    public var alone: Bool { !isCluster && (!isVowel || card != nil) }
    /// Consonants, clusters or vowels, for grouping the sounds in a grown-up's list.
    public var group: String { isVowel ? "vowel" : isCluster ? "cluster" : "consonant" }
    public var positionList: [Position] { positions.compactMap(Position.init(rawValue:)) }
    public var targetable: Bool { phase == "P1" }
}

public struct CarrierStem: Decodable, Equatable, Sendable, Identifiable {
    public let id: String
    public let text: String
    public let sounds: [String]
    public let usesArticle: Bool
    /// Symbol shown on the word card for this phrase.
    public let icon: String?
    /// Word categories the phrase suits; nil = any.
    public let categories: [String]?
}

public struct DescribingWord: Decodable, Equatable, Sendable {
    public let text: String
    public let sounds: [String]
    /// How the picture acts the word out (see PracticeItem.effect).
    public let effect: String?
}

public struct Avatar: Decodable, Equatable, Sendable, Identifiable {
    public let id: String
    public let emoji: String
    public let name: String
    public let color: String
}

public struct StickerPack: Decodable, Equatable, Sendable {
    public let id: String
    public let stickers: [String]
}

/// A dress-up item. One with a `theme` is offered only to a child who picked that favourite theme (Update Brief 4, 2.6).
public struct AvatarItem: Decodable, Equatable, Hashable, Sendable, Identifiable {
    public let id: String
    public let emoji: String
    public let stars: Int
    public let theme: String?
}

public struct PackItem: Decodable, Equatable, Sendable, Identifiable {
    public let id: String
    public let text: String
    public let article: String
    public let ipa: String
    public let targets: [String]
    public let sounds: [String]
    public let syllables: Int
    public let ageBand: String
    public let category: String
    public let image: String
    public let sentence: String?
    public let accentFlag: String?
    public let status: String
    public let plural: Bool?

    public var targetSet: Set<SoundTarget> { Set(targets.compactMap(SoundTarget.parse)) }
}

/// A word kept for the new words check only (Update Brief 4, 1.2). It comes from content/check_words.csv, never from the
/// practice word bank, and never appears in any game, phrase or listening activity.
public struct CheckWord: Decodable, Equatable, Sendable, Identifiable {
    public let id: String
    public let text: String
    public let targets: [String]
    public let image: String
    public let status: String

    public var targetSet: Set<SoundTarget> { Set(targets.compactMap(SoundTarget.parse)) }
}

/// A help card for the grown-up about one sound (Update Brief 4, 1.3), from content/coaching_cards.csv. The card called
/// `Coaching.defaultId` fills any part a sound's card leaves blank. `mouth` is the side-view mouth picture, once supplied.
public struct CoachingCard: Decodable, Equatable, Sendable {
    public let sound: String
    public let howMade: String
    public let cues: [String]
    public let respond: String
    public let scoring: String
    public let mouth: String?
    public let status: String

    public init(sound: String, howMade: String, cues: [String], respond: String, scoring: String, mouth: String?, status: String) {
        self.sound = sound; self.howMade = howMade; self.cues = cues; self.respond = respond; self.scoring = scoring; self.mouth = mouth; self.status = status
    }
}

/// Words that fit a room or routine (Update Brief 4, 2.2): whole word bank categories, plus single words added or left out.
public struct WordMatch: Decodable, Equatable, Sendable {
    public let categories: [String]
    public let include: [String]
    public let exclude: [String]

    public init(categories: [String], include: [String] = [], exclude: [String] = []) {
        self.categories = categories; self.include = include; self.exclude = exclude
    }

    enum CodingKeys: String, CodingKey { case categories, include, exclude }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        categories = try c.decodeIfPresent([String].self, forKey: .categories) ?? []
        include = try c.decodeIfPresent([String].self, forKey: .include) ?? []
        exclude = try c.decodeIfPresent([String].self, forKey: .exclude) ?? []
    }

    public func matches(_ item: PackItem) -> Bool {
        let t = item.text.trimmingCharacters(in: .whitespaces).lowercased()
        return !exclude.contains { $0.lowercased() == t } && (categories.contains(item.category) || include.contains { $0.lowercased() == t })
    }
}

/// A favourite theme (Update Brief 4, 2.6), from content/themes.json: the words that fit it come up first in games, and
/// its `decorations` (picture names) are shown on the map. The first decoration is the theme's picture in the picker.
public struct ThemeDef: Decodable, Equatable, Sendable {
    public let id: String
    public let name: String
    public let match: WordMatch
    public let decorations: [String]

    enum CodingKeys: String, CodingKey { case id, name, decorations }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id); name = try c.decode(String.self, forKey: .name)
        decorations = try c.decodeIfPresent([String].self, forKey: .decorations) ?? []
        match = try WordMatch(from: decoder)
    }
}

/// content/themes.json as it sits in the pack.
struct ThemeContent: Decodable, Equatable, Sendable {
    let status: String
    let themes: [ThemeDef]
}

/// A listen first word list (Update Brief 4, 2.8), from content/listen_first.csv: the word bank items the bird says for
/// one sound and position before a game. `position` is a Position raw value.
public struct ListenFirstList: Decodable, Equatable, Sendable {
    public let sound: String
    public let position: String
    public let items: [String]
    public let status: String
}

/// A season's map pictures (Update Brief 4, 2.4): `land` for the garden and water worlds, `space` for the space world.
public struct SeasonPictures: Decodable, Equatable, Sendable {
    public let land: [String]
    public let space: [String]

    public init(land: [String], space: [String]) { self.land = land; self.space = space }
}

/// A weekly visitor on the map (Update Brief 4, 2.4). `home` is "land", "water" or "space", and decides how it is drawn
/// in the other worlds. `says` is what the bird says when it is tapped. Its picture is visitor_<id>.
public struct VisitorDef: Decodable, Equatable, Sendable {
    public let id: String
    public let home: String
    public let says: String
    public var picture: String { "visitor_" + id }

    public init(id: String, home: String, says: String) { self.id = id; self.home = home; self.says = says }
}

/// Seasonal pictures (winter, spring, summer, autumn, christmas) and visitors, from content/world.json.
public struct WorldContent: Decodable, Equatable, Sendable {
    public let seasons: [String: SeasonPictures]
    public let visitors: [VisitorDef]
}

/// One shape of a busy picture (Update Brief 4, 2.7), in scene units: a scene is 100 units tall. `kind` is rect, oval,
/// poly, line or grad, and `p` holds its numbers (see tools/busy_scenes.py). Colours are 0xAARRGGBB; `colour2` is the
/// bottom colour of a grad, and `width` the thickness of a line.
public struct SceneShape: Decodable, Equatable, Sendable {
    public let kind: String
    public let p: [Double]
    public let colour: UInt32
    public let colour2: UInt32
    public let width: Double

    enum CodingKeys: String, CodingKey { case k, p, c, c2, w }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        kind = try c.decode(String.self, forKey: .k)
        p = try c.decode([Double].self, forKey: .p)
        colour = TalkingGames.argb(try c.decode(String.self, forKey: .c))
        colour2 = try c.decodeIfPresent(String.self, forKey: .c2).map(TalkingGames.argb) ?? 0
        width = try c.decodeIfPresent(Double.self, forKey: .w) ?? 0
    }
}

/// A hiding place in a busy picture: a picture `size` units across centred on (`x`, `y`), turned `turn` degrees, under `cover`.
public struct SceneSpot: Decodable, Equatable, Sendable {
    public let x: Double
    public let y: Double
    public let size: Double
    public let turn: Double
    public let cover: [SceneShape]

    enum CodingKeys: String, CodingKey { case x, y, s, r, cover }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        x = try c.decode(Double.self, forKey: .x)
        y = try c.decode(Double.self, forKey: .y)
        size = try c.decode(Double.self, forKey: .s)
        turn = try c.decodeIfPresent(Double.self, forKey: .r) ?? 0
        cover = try c.decode([SceneShape].self, forKey: .cover)
    }
}

/// A busy picture scene (the park, the kitchen, the beach), 100 units tall and `width` units wide, from content/busy_scenes.json.
public struct BusyScene: Decodable, Equatable, Sendable {
    public let id: String
    public let name: String
    public let width: Double
    public let back: [SceneShape]
    public let spots: [SceneSpot]
}

/// A room for word hunts ("Find 5 things in the kitchen…").
public struct AwayRoom: Decodable, Equatable, Sendable {
    public let id: String
    public let name: String
    public let emoji: String
    public let match: WordMatch

    enum CodingKeys: String, CodingKey { case id, name, emoji }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id); name = try c.decode(String.self, forKey: .name); emoji = try c.decode(String.self, forKey: .emoji)
        match = try WordMatch(from: decoder)
    }
}

/// A daily routine for routine cards, with sentences for the grown-up to say ({word}, {a word}, {A word}).
public struct AwayRoutine: Decodable, Equatable, Sendable {
    public let id: String
    public let name: String
    public let emoji: String
    public let match: WordMatch
    public let sentences: [String]

    enum CodingKeys: String, CodingKey { case id, name, emoji, sentences }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id); name = try c.decode(String.self, forKey: .name); emoji = try c.decode(String.self, forKey: .emoji)
        sentences = try c.decode([String].self, forKey: .sentences)
        match = try WordMatch(from: decoder)
    }
}

/// Away from the screen activities, from content/away_activities.json.
public struct AwayActivities: Decodable, Equatable, Sendable {
    public let rooms: [AwayRoom]
    public let routines: [AwayRoutine]
    public let status: String
}

/// Ready for the next step? hints, from content/next_step.json: the starting rule, which level to suggest after each one,
/// how levels are named on the card, and the card's wording ({name}, {level}, {next}, {sound}, {threshold}, {lastSessions}).
public struct NextStepContent: Decodable, Equatable, Sendable {
    public let status: String
    public let rule: NextStepRule
    public let nextLevel: [Level: Level]
    public let levelNames: [Level: String]
    public let card: String
    public let move: String
    public let notYet: String
    public let later: String

    enum CodingKeys: String, CodingKey { case status, threshold, sessions, minTrials, nextLevel, levelNames, card, move, notYet, later }

    public init(status: String, rule: NextStepRule, nextLevel: [Level: Level], levelNames: [Level: String], card: String, move: String, notYet: String, later: String) {
        self.status = status; self.rule = rule; self.nextLevel = nextLevel; self.levelNames = levelNames
        self.card = card; self.move = move; self.notYet = notYet; self.later = later
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        status = try c.decode(String.self, forKey: .status)
        rule = NextStepRule(threshold: try c.decode(Int.self, forKey: .threshold), sessions: try c.decode(Int.self, forKey: .sessions),
                            minTrials: try c.decode(Int.self, forKey: .minTrials))
        // Level names a newer pack may add are skipped, so an older app still reads it.
        var next: [Level: Level] = [:]
        for (a, b) in try c.decodeIfPresent([String: String].self, forKey: .nextLevel) ?? [:] {
            if let la = Level(rawValue: a), let lb = Level(rawValue: b) { next[la] = lb }
        }
        nextLevel = next
        var names: [Level: String] = [:]
        for (a, b) in try c.decodeIfPresent([String: String].self, forKey: .levelNames) ?? [:] {
            if let la = Level(rawValue: a) { names[la] = b }
        }
        levelNames = names
        card = try c.decode(String.self, forKey: .card); move = try c.decode(String.self, forKey: .move)
        notYet = try c.decode(String.self, forKey: .notYet); later = try c.decode(String.self, forKey: .later)
    }
}

public struct InvalidContentPack: Error, CustomStringConvertible {
    public let message: String
    public var description: String { message }
}

public final class ContentPack: Decodable, @unchecked Sendable {
    public static let supportedSchema = 1

    public let schema: Int
    public let id: String
    public let locale: String
    public let version: String
    public let checksum: String
    public let release: Bool
    public let sounds: [SoundDef]
    public let carrierStems: [CarrierStem]
    public let describingWords: [DescribingWord]
    /// "-ing" words said after the noun at the two-word level ("dog running").
    public let actionWords: [DescribingWord]?
    /// Sounds made the same way apart from voicing (k/g, t/d…). A phrase with the partner of the target sound is left out too.
    public let soundPairs: [[String]]?
    public let avatars: [Avatar]
    public let stickerPacks: [StickerPack]
    public let goalStickers: [String]
    public let avatarItems: [AvatarItem]
    public let items: [PackItem]
    /// New words check lists. Packs made before this field have none, and the check is simply not offered.
    private let checkWordList: [CheckWord]?
    public var checkWords: [CheckWord] { checkWordList ?? [] }
    /// Coaching cards for grown-ups. Packs made before this field have none, and no help card is offered.
    private let coachingCardList: [CoachingCard]?
    public var coachingCards: [CoachingCard] { coachingCardList ?? [] }
    /// Away from the screen activities. Packs made before this field have none, and the section is not shown.
    public let away: AwayActivities?
    /// Ready for the next step? hints. Packs made before this field have none, and no hint is shown.
    public let nextStep: NextStepContent?
    /// Favourite themes. Packs made before this field have none, and the theme picker is not shown.
    private let themeContent: ThemeContent?
    public var themes: [ThemeDef] { themeContent?.themes ?? [] }
    /// Seasonal pictures and visitors. Packs made before this field have none, and the map is drawn as before.
    public let world: WorldContent?
    /// Listen first word lists. Packs made before this field have none, and each target's practice words are used.
    private let listenFirstLists: [ListenFirstList]?
    public var listenFirst: [ListenFirstList] { listenFirstLists ?? [] }
    /// Busy picture scenes. Packs made before this field have none, and Busy picture is not offered.
    private let busySceneList: [BusyScene]?
    public var busyScenes: [BusyScene] { busySceneList ?? [] }
    /// Languages for the grown-ups' screens besides English. Packs made before this field have none.
    private let adultLanguageList: [AdultText.Language]?
    public var adultLanguages: [AdultText.Language] { adultLanguageList ?? [] }
    /// The "No therapist yet" path. Packs made before this field have none, and adding a child works as before.
    public let noTherapist: NoTherapistContent?

    private lazy var checkTexts: Set<String> = Set(checkWords.map { $0.text.trimmingCharacters(in: .whitespaces).lowercased() })

    /// True for a new words check word. Practice leaves these out everywhere, own words included.
    public func isCheckWord(_ text: String) -> Bool { checkTexts.contains(text.trimmingCharacters(in: .whitespaces).lowercased()) }

    public private(set) lazy var soundById: [String: SoundDef] = Dictionary(sounds.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
    public private(set) lazy var itemById: [String: PackItem] = Dictionary(items.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
    public private(set) lazy var avatarById: [String: Avatar] = Dictionary(avatars.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
    /// Cached target sets, so filtering hundreds of items per draw stays cheap.
    private lazy var targetSets: [String: Set<SoundTarget>] = Dictionary(items.map { ($0.id, $0.targetSet) }, uniquingKeysWith: { a, _ in a })

    public var targetableSounds: [SoundDef] { sounds.filter { $0.targetable } }

    /// How a sound is written on a listening button.
    public func symbol(_ soundId: String) -> String { soundById[soundId]?.symbol ?? (soundId == "dh" ? "th" : soundId) }

    func targetSet(_ item: PackItem) -> Set<SoundTarget> { targetSets[item.id] ?? item.targetSet }

    enum CodingKeys: String, CodingKey {
        case schema, id, locale, version, checksum, release, sounds, carrierStems, describingWords, actionWords, soundPairs, avatars, stickerPacks, goalStickers, avatarItems, items
        case checkWordList = "checkWords"
        case coachingCardList = "coachingCards"
        case away, nextStep, world
        case themeContent = "themes"
        case listenFirstLists = "listenFirst"
        case busySceneList = "busyScenes"
        case adultLanguageList = "adultLanguages"
        case noTherapist
    }

    /// Parses and validates a pack. Throws InvalidContentPack when it should be refused.
    public static func load(_ data: Data) throws -> ContentPack {
        let pack: ContentPack
        do {
            pack = try JSONDecoder().decode(ContentPack.self, from: data)
        } catch {
            throw InvalidContentPack(message: "Unreadable content pack: \(error)")
        }
        try pack.validate()
        return pack
    }

    public func validate() throws {
        func fail(_ m: String) -> InvalidContentPack { InvalidContentPack(message: m) }
        if schema != ContentPack.supportedSchema { throw fail("Unsupported pack schema \(schema)") }
        if locale.trimmingCharacters(in: .whitespaces).isEmpty { throw fail("Pack has no locale") }
        if items.isEmpty { throw fail("Pack has no items") }
        var ids = Set<String>()
        for i in items {
            if !ids.insert(i.id).inserted { throw fail("Duplicate item \(i.id)") }
            if i.text.trimmingCharacters(in: .whitespaces).isEmpty || i.image.trimmingCharacters(in: .whitespaces).isEmpty {
                throw fail("Item \(i.id) is missing text or picture")
            }
            if !["draft", "approved", "retired"].contains(i.status) { throw fail("Item \(i.id) has bad status") }
            if release && i.status != "approved" { throw fail("Release pack contains unapproved item \(i.id)") }
            let derived: Set<SoundTarget>
            do { derived = Set(try Ipa.deriveTargets(i.ipa)) } catch let e as InvalidContentPack { throw fail("Item \(i.id): \(e.message)") }
            if derived != i.targetSet || i.targetSet.count != i.targets.count { throw fail("Item \(i.id) targets do not match its transcription") }
            for t in i.targetSet where soundById[t.sound] == nil { throw fail("Item \(i.id) uses unknown sound \(t.sound)") }
        }
        var checkIds = Set<String>()
        let itemTexts = Set(items.map { $0.text.trimmingCharacters(in: .whitespaces).lowercased() })
        for c in checkWords {
            if !checkIds.insert(c.id).inserted { throw fail("Duplicate check word \(c.id)") }
            if c.text.trimmingCharacters(in: .whitespaces).isEmpty || c.image.trimmingCharacters(in: .whitespaces).isEmpty {
                throw fail("Check word \(c.id) is missing text or picture")
            }
            if !["placeholder", "approved", "retired"].contains(c.status) { throw fail("Check word \(c.id) has bad status") }
            if release && c.status == "placeholder" { throw fail("Release pack contains placeholder check word \(c.id)") }
            if itemTexts.contains(c.text.trimmingCharacters(in: .whitespaces).lowercased()) { throw fail("Check word \(c.id) is also a practice word") }
            for t in c.targetSet where soundById[t.sound] == nil { throw fail("Check word \(c.id) uses unknown sound \(t.sound)") }
        }
        var cardSounds = Set<String>()
        for c in coachingCards {
            if !cardSounds.insert(c.sound).inserted { throw fail("Two coaching cards for \(c.sound)") }
            if c.sound != Coaching.defaultId && soundById[c.sound] == nil { throw fail("Coaching card for unknown sound \(c.sound)") }
            if !["placeholder", "approved"].contains(c.status) { throw fail("Coaching card \(c.sound) has bad status") }
            if release && c.status == "placeholder" { throw fail("Release pack contains placeholder coaching card \(c.sound)") }
        }
        if !coachingCards.isEmpty && !cardSounds.contains(Coaching.defaultId) { throw fail("Coaching cards have no default card") }
        if let a = away {
            if !["placeholder", "approved"].contains(a.status) { throw fail("Away from the screen activities have bad status") }
            if release && a.status == "placeholder" { throw fail("Release pack contains placeholder away from the screen activities") }
            if Set(a.rooms.map(\.id)).count != a.rooms.count || Set(a.routines.map(\.id)).count != a.routines.count { throw fail("Away from the screen ids used twice") }
            for r in a.routines where r.sentences.contains(where: { s in !AwayFromScreen.places.contains { s.contains($0) } }) {
                throw fail("Routine \(r.id) has a sentence without the word")
            }
        }
        if let n = nextStep {
            if !["placeholder", "approved"].contains(n.status) { throw fail("Next step hints have bad status") }
            if release && n.status == "placeholder" { throw fail("Release pack contains placeholder next step wording") }
            let r = n.rule
            if !(50...100).contains(r.threshold) || !(1...10).contains(r.sessions) || !(1...100).contains(r.minTrials) { throw fail("Next step rule is out of range") }
            let order = Level.allCases
            for (a, b) in n.nextLevel where order.firstIndex(of: b)! <= order.firstIndex(of: a)! {
                throw fail("Next step after \(a.rawValue) must be a later level")
            }
            for p in ["{name}", "{level}", "{next}", "{sound}"] where !n.card.contains(p) { throw fail("Next step card must use \(p)") }
            if !n.move.contains("{next}") { throw fail("Next step move button must use {next}") }
        }
        if Set(themes.map(\.id)).count != themes.count { throw fail("Two themes with the same id") }
        if let w = world, Set(w.visitors.map(\.id)).count != w.visitors.count { throw fail("Two visitors with the same id") }
        // Placeholder lists are refused for release by tools/listen_first.py when the pack is built.
        for l in listenFirst {
            for id in l.items where itemById[id] == nil { throw fail("Listen first list \(l.sound) \(l.position) uses unknown item \(id)") }
        }
        if Set(busyScenes.map(\.id)).count != busyScenes.count { throw fail("Two busy pictures with the same id") }
        for i in avatarItems {
            if let t = i.theme, !themes.isEmpty, !themes.contains(where: { $0.id == t }) { throw fail("Dress-up item \(i.id) has unknown theme \(t)") }
        }
        if checksum.count != 64 { throw fail("Bad checksum") }
    }
}

/// Reads broad SSBE transcriptions. Mirrors tools/validate_content.py and the Kotlin Ipa object exactly.
public enum Ipa {
    static let toSound: [String: String] = [
        "tʃ": "ch", "dʒ": "j", "k": "k", "ɡ": "g", "g": "g", "t": "t", "d": "d", "f": "f",
        "s": "s", "ʃ": "sh", "l": "l", "r": "r", "ɹ": "r", "θ": "th", "p": "p", "b": "b",
        "m": "m", "n": "n", "ŋ": "ng", "h": "h", "w": "w", "j": "y", "v": "v", "z": "z",
        "ð": "dh", "ʒ": "zh",
    ]
    static let vowels = Set("aeiouæɑɒɔəɜɪʊʌɛɐː".unicodeScalars.map { String($0) })
    static let ignored = Set("ˈˌ. ".unicodeScalars.map { String($0) })
    static let sClusterSeconds: Set<String> = ["p", "t", "k", "m", "n", "l", "w"]
    static let lClusterFirsts: Set<String> = ["p", "b", "k", "ɡ", "g", "f"]
    static let rClusterFirsts: Set<String> = ["p", "b", "t", "d", "k", "ɡ", "g", "f", "θ", "ʃ"]
    /// Vowels are read as whole sounds, longest first: "aɪə" (fire), then two-symbol vowels, then single symbols.
    static let vowelTokens: [[String]] = ["aɪə", "aʊə", "iː", "ɑː", "ɔː", "uː", "ɜː", "eɪ", "aɪ", "ɔɪ", "aʊ", "əʊ", "eə", "ɪə", "ʊə", "uə"]
        .map { $0.unicodeScalars.map { String($0) } }
    /// The vowel sound each spelling stands for. Schwa (ə) and the rare "ʊə" are never practice targets.
    static let vowelId: [String: String] = [
        "iː": "ee", "i": "ee", "ɪ": "i", "e": "e", "ɛ": "e", "æ": "a", "a": "a", "ʌ": "u", "ɐ": "u",
        "ɑː": "ar", "ɑ": "ar", "ɒ": "o", "ɔː": "or", "ɔ": "or", "uː": "oo", "u": "oo", "ʊ": "oo_short",
        "ɜː": "er", "ɜ": "er", "eɪ": "ay", "aɪ": "igh", "aɪə": "igh", "ɔɪ": "oy", "aʊ": "ow", "aʊə": "ow",
        "əʊ": "oa", "eə": "air", "ɪə": "ear",
    ]

    struct Seg { let consonant: Bool; let sym: String }

    static func segment(_ ipa: String) throws -> [Seg] {
        // Work on Unicode scalars: IPA symbols are single scalars, and String's grapheme clustering could merge a
        // length mark or stress mark with its neighbour.
        let chars = ipa.unicodeScalars.map { String($0) }
        var out: [Seg] = []
        var i = 0
        while i < chars.count {
            if i + 1 < chars.count {
                let two = chars[i] + chars[i + 1]
                if two == "tʃ" || two == "dʒ" { out.append(Seg(consonant: true, sym: two)); i += 2; continue }
            }
            let c = chars[i]
            if ignored.contains(c) {
                i += 1
            } else if toSound[c] != nil {
                out.append(Seg(consonant: true, sym: c))
                i += 1
            } else if vowels.contains(c) {
                // The longest vowel spelling that starts here, or this symbol on its own.
                let tok = vowelTokens.first { t in i + t.count <= chars.count && Array(chars[i..<(i + t.count)]) == t } ?? [c]
                out.append(Seg(consonant: false, sym: tok.joined()))
                i += tok.count
            } else {
                throw InvalidContentPack(message: "unknown IPA symbol \"\(c)\" in \"\(ipa)\"")
            }
        }
        return out
    }

    /// Single consonants in each position, consonant clusters and vowels.
    public static func deriveTargets(_ ipa: String) throws -> [SoundTarget] {
        let s = try segment(ipa)
        let n = s.count
        var ic = 0
        while ic < n && s[ic].consonant { ic += 1 }
        var fc = 0
        while fc < n && s[n - 1 - fc].consonant { fc += 1 }
        let onset = s.prefix(ic).map(\.sym)
        var out: [SoundTarget] = []
        func add(_ t: SoundTarget) { if !out.contains(t) { out.append(t) } }
        if ic == 1 { add(SoundTarget(toSound[s[0].sym]!, .initial)) }
        if ic == 2 && onset[0] == "s" && sClusterSeconds.contains(onset[1]) { add(SoundTarget("sclusters", .initial)) }
        if fc == 1 && n > 1 { add(SoundTarget(toSound[s[n - 1].sym]!, .final)) }
        if ic < n - fc {
            for i in ic..<(n - fc) where s[i].consonant { add(SoundTarget(toSound[s[i].sym]!, .medial)) }
        }
        if ic == 2 && onset[1] == "l" && lClusterFirsts.contains(onset[0]) { add(SoundTarget("lclusters", .initial)) }
        if ic == 2 && (onset[1] == "r" || onset[1] == "ɹ") && rClusterFirsts.contains(onset[0]) { add(SoundTarget("rclusters", .initial)) }
        if ic == 3 && onset[0] == "s" && ["p", "t", "k"].contains(onset[1]) && ["l", "r", "ɹ", "w", "j"].contains(onset[2]) {
            add(SoundTarget("s3clusters", .initial))
        }
        if fc >= 2 && n > fc { add(SoundTarget("finalclusters", .final)) }
        // Vowels: the first full vowel in the word, and the last sound too when the word ends in a full vowel.
        let first = (0..<n).first { !s[$0].consonant && vowelId[s[$0].sym] != nil }
        if let first {
            add(SoundTarget(vowelId[s[first].sym]!, first == 0 ? .initial : first == n - 1 ? .final : .medial))
        }
        if n > 0, !s[n - 1].consonant, let last = vowelId[s[n - 1].sym], first != n - 1 { add(SoundTarget(last, .final)) }
        return out
    }
}
