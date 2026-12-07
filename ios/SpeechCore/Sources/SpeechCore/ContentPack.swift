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

public struct AvatarItem: Decodable, Equatable, Hashable, Sendable, Identifiable {
    public let id: String
    public let emoji: String
    public let stars: Int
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
