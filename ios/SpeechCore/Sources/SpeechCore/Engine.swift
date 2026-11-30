import Foundation

/// Random numbers: the system generator in the app, a seeded SplitMix64 in tests.
public struct Rng: RandomNumberGenerator {
    private var state: UInt64?
    public init(seed: UInt64? = nil) { state = seed }
    public mutating func next() -> UInt64 {
        guard var z = state else { var g = SystemRandomNumberGenerator(); return g.next() }
        z &+= 0x9E37_79B9_7F4A_7C15
        state = z
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        return z ^ (z >> 31)
    }
}

/// TEC-16 feature flags. Release builds must set allowDraftContent = false.
public struct FeatureFlags: Sendable {
    public var allowDraftContent = true
    public var multiplayer = false // P2
    public var voiceTrigger = false // P2
    public var enforceTrial = false // LIC-02: switch on once store purchase is set up
    public var edition = "home" // home | school
    public init(allowDraftContent: Bool = true, enforceTrial: Bool = false) {
        self.allowDraftContent = allowDraftContent
        self.enforceTrial = enforceTrial
    }
}

/// Practice engine (spec 6.3): item pools (ENG-01), no repeats (ENG-02), interleaving (ENG-03), level text (ENG-06, TGT-09).
public final class PracticeEngine {
    let pack: ContentPack
    let flags: FeatureFlags

    public init(pack: ContentPack, flags: FeatureFlags = FeatureFlags()) {
        self.pack = pack
        self.flags = flags
    }

    /// Items one target will use (also the adult's word preview, TGT-08, with hidden items kept).
    public func itemsFor(_ target: Target, ageBand: AgeBand?, includeHidden: Bool = false) -> [PackItem] {
        if target.level == .isolation { return [] }
        let wanted = SoundTarget(target.soundId, target.position)
        let excluded = target.excludedSounds.subtracting([target.soundId])
        return pack.items.filter { item in
            item.status != "retired" &&
                (item.status == "approved" || flags.allowDraftContent) &&
                pack.targetSet(item).contains(wanted) &&
                !item.sounds.contains(where: { excluded.contains($0) }) &&
                (ageBand != .young || item.syllables <= 2) &&
                (target.level != .sentence || item.sentence != nil) &&
                (includeHidden || !target.hiddenItemIds.contains(item.id))
        }
    }

    public func customFor(_ target: Target, custom: [CustomItem]) -> [CustomItem] {
        custom.filter { $0.soundId == target.soundId && $0.position == target.position }
    }

    /// Number of items the target can draw; the target editor warns under 5 (ENG-09).
    public func poolSize(_ target: Target, ageBand: AgeBand?, custom: [CustomItem]) -> Int {
        target.level == .isolation ? 1 : itemsFor(target, ageBand: ageBand).count + customFor(target, custom: custom).count
    }

    private func avoid(_ target: Target) -> Set<String> {
        var s = target.excludedSounds
        s.insert(target.soundId)
        if target.soundId == "sclusters" { s.insert("s") }
        return s
    }

    public func defaultCarrierStem(_ target: Target) -> CarrierStem {
        let a = avoid(target)
        return pack.carrierStems.first { stem in !stem.sounds.contains(where: { a.contains($0) }) } ?? pack.carrierStems[0]
    }

    public func carrierStem(_ target: Target) -> CarrierStem {
        if let id = target.carrierStemId, let s = pack.carrierStems.first(where: { $0.id == id }) { return s }
        return defaultCarrierStem(target)
    }

    private func describingWords(_ target: Target) -> [DescribingWord] {
        let a = avoid(target)
        let words = pack.describingWords.filter { w in !w.sounds.contains(where: { a.contains($0) }) }
        return words.isEmpty ? pack.describingWords : words
    }

    public func phrase(_ target: Target, word: String, article: String, sentence: String?, variant: Int) -> String {
        switch target.level {
        case .isolation:
            return pack.soundById[target.soundId]?.card?.say ?? word
        case .words:
            return word
        case .twoWord:
            let words = describingWords(target)
            return "\(words[Int(floorMod(Int64(variant), Int64(words.count)))].text) \(word)"
        case .carrier:
            let stem = carrierStem(target)
            if !stem.usesArticle { return stem.text.replacingOccurrences(of: "___", with: word) }
            switch article {
            case "an": return stem.text.replacingOccurrences(of: "a ___", with: "an \(word)")
            case "some": return stem.text.replacingOccurrences(of: "a ___", with: "some \(word)")
            case "none": return stem.text.replacingOccurrences(of: "a ___", with: word)
            default: return stem.text.replacingOccurrences(of: "___", with: word)
            }
        case .sentence:
            return sentence ?? word
        }
    }

    /// A fresh sequencer for one player's active targets.
    public func sequencer(_ targets: [Target], ageBand: AgeBand?, custom: [CustomItem], rng: Rng = Rng()) -> ItemSequencer {
        ItemSequencer(engine: self, pack: pack, targets: targets.filter { $0.active }, ageBand: ageBand, custom: custom, rng: rng)
    }
}

public final class ItemSequencer {
    private final class Source {
        let target: Target
        let items: [PracticeItem]
        var deck: [PracticeItem] = []
        init(target: Target, items: [PracticeItem]) { self.target = target; self.items = items }
    }

    private let engine: PracticeEngine
    private let pack: ContentPack
    private var rng: Rng
    private var sentenceLookup: [String: (article: String, sentence: String?)] = [:]
    private var sources: [Source] = []
    private var rotation: [Source] = []
    private var lastIdentity: String?
    private weak var lastSource: Source?
    private var variant = 0

    init(engine: PracticeEngine, pack: ContentPack, targets: [Target], ageBand: AgeBand?, custom: [CustomItem], rng: Rng) {
        self.engine = engine
        self.pack = pack
        self.rng = rng
        for t in targets {
            let items = buildItems(t, ageBand: ageBand, custom: custom)
            if !items.isEmpty { sources.append(Source(target: t, items: items)) }
        }
    }

    public var isEmpty: Bool { sources.isEmpty }
    public var targetIds: [String] { sources.map { $0.target.id } }

    private func buildItems(_ t: Target, ageBand: AgeBand?, custom: [CustomItem]) -> [PracticeItem] {
        if t.level == .isolation {
            guard let s = pack.soundById[t.soundId], let card = s.card else { return [] }
            return [PracticeItem(itemId: nil, customItemId: nil, targetId: t.id, soundId: t.soundId, position: t.position, level: t.level,
                                 promptMode: t.promptMode, word: card.name, display: card.say, image: card.emoji, isSoundCard: true)]
        }
        let builtIn = engine.itemsFor(t, ageBand: ageBand).map { item -> PracticeItem in
            sentenceLookup[item.id] = (item.article, item.sentence)
            return PracticeItem(itemId: item.id, customItemId: nil, targetId: t.id, soundId: t.soundId, position: t.position, level: t.level,
                                promptMode: t.promptMode, word: item.text, display: item.text, image: item.image)
        }
        let own = engine.customFor(t, custom: custom).map { c in
            PracticeItem(itemId: nil, customItemId: c.id, targetId: t.id, soundId: t.soundId, position: t.position, level: t.level,
                         promptMode: t.promptMode, word: c.text, display: c.text, image: c.image)
        }
        return builtIn + own
    }

    private func refillRotation() {
        var cycle: [Source] = []
        for s in sources { for _ in 0..<min(max(s.target.weight, 1), 2) { cycle.append(s) } }
        cycle.shuffle(using: &rng)
        // Avoid the same target twice in a row across cycles when there is a choice.
        if cycle.count > 1, let last = lastSource, cycle[0] === last, let i = cycle.firstIndex(where: { $0 !== last }) {
            cycle.swapAt(0, i)
        }
        rotation = cycle
    }

    private func draw(_ src: Source) -> PracticeItem {
        if src.deck.isEmpty {
            var fresh = src.items.shuffled(using: &rng)
            if fresh.count > 1 && fresh[0].identity == lastIdentity { fresh.swapAt(0, 1) }
            src.deck = fresh
        }
        var item = src.deck.removeFirst()
        if item.identity == lastIdentity && !src.deck.isEmpty {
            let alt = src.deck.removeFirst()
            src.deck.append(item)
            item = alt
        }
        return item
    }

    /// Next practice item (one per game step).
    public func next() -> PracticeItem {
        precondition(!isEmpty, "No practice items for these targets")
        if rotation.isEmpty { refillRotation() }
        let src = rotation.removeFirst()
        var raw = draw(src)
        lastIdentity = raw.identity
        lastSource = src
        let lookup = raw.itemId.flatMap { sentenceLookup[$0] }
        let article = lookup?.article ?? "a"
        let sentence = lookup?.sentence ?? nil
        if raw.isSoundCard {
            // display is already the card's sound
        } else if raw.customItemId != nil && src.target.level == .sentence {
            raw.display = raw.word
        } else {
            raw.display = engine.phrase(src.target, word: raw.word, article: article, sentence: sentence, variant: variant)
            variant += 1
        }
        return raw
    }

    /// Draws n items at once, e.g. for a Pairs board.
    public func take(_ n: Int) -> [PracticeItem] { (0..<max(n, 0)).map { _ in next() } }
}
