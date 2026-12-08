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

/// A word that goes with the noun at the two-word level: a describing word before it or an action word after it.
public struct PhraseModifier: Equatable, Sendable {
    public let text: String
    public let after: Bool
    public let effect: String?
    public func join(_ word: String) -> String { after ? "\(word) \(text)" : "\(text) \(word)" }
}

/// Practice engine (spec 6.3): item pools (ENG-01), no repeats (ENG-02), interleaving (ENG-03), level text (ENG-06, TGT-09).
public final class PracticeEngine {
    let pack: ContentPack
    let flags: FeatureFlags

    /// Word-length choices in the target editor; 4 stands for four or more syllables.
    public static let syllableBuckets = [1, 2, 3, 4]

    public init(pack: ContentPack, flags: FeatureFlags = FeatureFlags()) {
        self.pack = pack
        self.flags = flags
    }

    /// The word lengths in use: the adult's ticks, or the starting ticks for the child's age (4–5: one and two syllables).
    public func syllables(_ target: Target, ageBand: AgeBand?) -> Set<Int> {
        if !target.syllables.isEmpty { return target.syllables }
        return ageBand == .young ? [1, 2] : Set(PracticeEngine.syllableBuckets)
    }

    /// Phrase levels use single things you can count ("a dog"), so the phrase reads naturally; plurals stay at word level.
    func phraseable(_ item: PackItem, _ level: Level) -> Bool {
        if item.plural == true { return false }
        switch level {
        case .twoWord: return item.article == "a" || item.article == "an"
        case .carrier: return item.article != "none"
        default: return true
        }
    }

    /// Everything that fits the target apart from the word-length ticks.
    private func candidates(_ target: Target, includeHidden: Bool) -> [PackItem] {
        if target.level == .isolation { return [] }
        let wanted = SoundTarget(target.soundId, target.position)
        // A cluster is never left out for the single sounds it is made of (s-clusters with "s" left out still have "spoon").
        let excluded = target.excludedSounds.subtracting([target.soundId]).subtracting(pack.soundById[target.soundId]?.partSounds ?? [])
        let all = pack.items.filter { item in
            item.status != "retired" &&
                (item.status == "approved" || flags.allowDraftContent) &&
                pack.targetSet(item).contains(wanted) &&
                !item.sounds.contains(where: { excluded.contains($0) }) &&
                !pack.isCheckWord(item.text) &&
                (target.level != .sentence || item.sentence != nil) &&
                (includeHidden || !target.hiddenItemIds.contains(item.id))
        }
        if target.level == .twoWord || target.level == .carrier {
            let fit = all.filter { phraseable($0, target.level) }
            if !fit.isEmpty { return fit }
        }
        return all
    }

    /// Items one target will use (also the adult's word preview, TGT-08, with hidden items kept).
    public func itemsFor(_ target: Target, ageBand: AgeBand?, includeHidden: Bool = false) -> [PackItem] {
        let lengths = syllables(target, ageBand: ageBand)
        return candidates(target, includeHidden: includeHidden).filter { lengths.contains(min($0.syllables, 4)) }
    }

    /// How many words each length would add, whatever is ticked now, so the editor can grey out lengths with none.
    public func syllableCounts(_ target: Target) -> [Int: Int] {
        var out: [Int: Int] = [:]
        for item in candidates(target, includeHidden: false) { out[min(item.syllables, 4), default: 0] += 1 }
        return out
    }

    /// Own words for the target. One that matches a new words check word is left out, so the check stays a fair test.
    public func customFor(_ target: Target, custom: [CustomItem]) -> [CustomItem] {
        custom.filter { $0.soundId == target.soundId && $0.position == target.position && !pack.isCheckWord($0.text) }
    }

    /// Number of items the target can draw; the target editor warns under 5 (ENG-09).
    public func poolSize(_ target: Target, ageBand: AgeBand?, custom: [CustomItem]) -> Int {
        target.level == .isolation ? 1 : itemsFor(target, ageBand: ageBand).count + customFor(target, custom: custom).count
    }

    /// Sounds a phrase must not contain: the target, the sounds the adult left out, and the target's partner sound.
    private func avoid(_ target: Target) -> Set<String> {
        var s = target.excludedSounds
        s.insert(target.soundId)
        // A cluster also avoids its main sound: "s" for s-clusters, "l" for l-clusters.
        var own: Set<String> = [target.soundId]
        own.formUnion(pack.soundById[target.soundId]?.avoidSounds ?? [])
        if target.soundId == "sclusters" { own.insert("s") }
        s.formUnion(own)
        for pair in pack.soundPairs ?? [] where pair.contains(where: { own.contains($0) }) { for x in pair { s.insert(x) } }
        return s
    }

    /// Carrier phrases that suit the target (sound filter) and, when given, the word's category. Never empty.
    public func carrierStems(_ target: Target, category: String? = nil) -> [CarrierStem] {
        let a = avoid(target)
        let bySound = pack.carrierStems.filter { stem in !stem.sounds.contains(where: { a.contains($0) }) }
        guard let category else { return bySound.isEmpty ? [pack.carrierStems[0]] : bySound }
        let both = bySound.filter { $0.categories?.contains(category) ?? true }
        if !both.isEmpty { return both }
        return bySound.isEmpty ? [pack.carrierStems[0]] : bySound
    }

    public func defaultCarrierStem(_ target: Target) -> CarrierStem { carrierStems(target)[0] }

    /// The one phrase used every time, or nil when the target mixes phrases.
    public func fixedCarrierStem(_ target: Target) -> CarrierStem? {
        target.carrierStemId.flatMap { id in pack.carrierStems.first { $0.id == id } }
    }

    public func carrierStem(_ target: Target) -> CarrierStem { fixedCarrierStem(target) ?? defaultCarrierStem(target) }

    /// Describing words (before the noun) and action words (after it) that pass the sound filter. Never empty.
    public func modifiers(_ target: Target) -> [PhraseModifier] {
        let a = avoid(target)
        func ok(_ w: DescribingWord) -> Bool { !w.sounds.contains(where: { a.contains($0) }) }
        let out = pack.describingWords.filter(ok).map { PhraseModifier(text: $0.text, after: false, effect: $0.effect) }
            + (pack.actionWords ?? []).filter(ok).map { PhraseModifier(text: $0.text, after: true, effect: $0.effect) }
        return out.isEmpty ? pack.describingWords.map { PhraseModifier(text: $0.text, after: false, effect: $0.effect) } : out
    }

    public func carrierText(_ stem: CarrierStem, word: String, article: String) -> String {
        if !stem.usesArticle { return stem.text.replacingOccurrences(of: "___", with: word) }
        switch article {
        case "an": return stem.text.replacingOccurrences(of: "a ___", with: "an \(word)")
        case "some": return stem.text.replacingOccurrences(of: "a ___", with: "some \(word)")
        case "none": return stem.text.replacingOccurrences(of: "a ___", with: word)
        default: return stem.text.replacingOccurrences(of: "___", with: word)
        }
    }

    /// The text for one level. `variant` steps through the phrases in order (used for previews; games mix them at random).
    public func phrase(_ target: Target, word: String, article: String, sentence: String?, variant: Int) -> String {
        switch target.level {
        case .isolation:
            return pack.soundById[target.soundId]?.card?.say ?? word
        case .words:
            return word
        case .twoWord:
            let mods = modifiers(target)
            return mods[Int(floorMod(Int64(variant), Int64(mods.count)))].join(word)
        case .carrier:
            if let fixed = fixedCarrierStem(target) { return carrierText(fixed, word: word, article: article) }
            let stems = carrierStems(target)
            return carrierText(stems[Int(floorMod(Int64(variant), Int64(stems.count)))], word: word, article: article)
        case .sentence:
            return sentence ?? word
        }
    }

    /// A fresh sequencer for one player's active targets. Words that fit the child's favourite `theme` come first.
    public func sequencer(_ targets: [Target], ageBand: AgeBand?, custom: [CustomItem], rng: Rng = Rng(), theme: String? = nil) -> ItemSequencer {
        ItemSequencer(engine: self, pack: pack, targets: targets.filter { $0.active }, ageBand: ageBand, custom: custom, rng: rng,
                      favourite: Themes.itemIds(pack, theme))
    }
}

public final class ItemSequencer {
    private final class Source {
        let target: Target
        var items: [PracticeItem]
        var deck: [PracticeItem] = []
        init(target: Target, items: [PracticeItem]) { self.target = target; self.items = items }
    }

    private let engine: PracticeEngine
    private let pack: ContentPack
    private var rng: Rng
    private var sources: [Source] = []
    private var rotation: [Source] = []
    private var lastIdentity: String?
    private weak var lastSource: Source?
    /// Listening games pick the next sound at random, so the child cannot guess it from the order (two sounds would
    /// otherwise simply take turns). The same sound never comes more than three times running.
    public let randomOrder: Bool
    private var lastSound: String?
    private var run = 0

    /// True when a word came from one of this list's targets.
    public func owns(_ targetId: String) -> Bool {
        if sources.contains(where: { $0.target.id == targetId }) { return true }
        // Sound Tower: the same sound at another level ("<target>@two_word"), or the listening step for one of the sounds.
        let base = TowerRules.baseTargetId(targetId)
        if base != targetId && sources.contains(where: { $0.target.id == base }) { return true }
        if let heard = ListeningRules.parts(targetId)?.sound { return sources.contains { $0.target.soundId == heard } }
        return false
    }

    /// The targets this list draws from (Sound Tower climbs each one through the levels).
    public var targets: [Target] { sources.map(\.target) }
    private var lastStemId: String?
    private var lastModifier: String?
    /// Words that fit the child's favourite theme (Update Brief 4, 2.6): they lead each new deck.
    private let favourite: Set<String>

    init(engine: PracticeEngine, pack: ContentPack, targets: [Target], ageBand: AgeBand?, custom: [CustomItem], rng: Rng, favourite: Set<String> = []) {
        self.engine = engine
        self.pack = pack
        self.rng = rng
        self.favourite = favourite
        self.randomOrder = !targets.isEmpty && targets.allSatisfy { ListeningRules.isListening($0.id) }
        for t in targets {
            let items = buildItems(t, ageBand: ageBand, custom: custom)
            if !items.isEmpty { sources.append(Source(target: t, items: items)) }
        }
    }

    public var isEmpty: Bool { sources.isEmpty }
    public var targetIds: [String] { sources.map { $0.target.id } }
    /// Different items left to draw from.
    public var poolSize: Int { sources.reduce(0) { $0 + $1.items.count } }

    private func buildItems(_ t: Target, ageBand: AgeBand?, custom: [CustomItem]) -> [PracticeItem] {
        if t.level == .isolation {
            guard let s = pack.soundById[t.soundId] else { return [] }
            guard let card = s.card else {
                // Listening games can use any sound that can be said on its own, with or without a cue card. Clusters cannot.
                guard ListeningRules.isListening(t.id), s.alone else { return [] }
                return [PracticeItem(itemId: nil, customItemId: nil, targetId: t.id, soundId: t.soundId, position: t.position, level: t.level,
                                     promptMode: t.promptMode, word: s.label, display: pack.symbol(t.soundId), image: s.emoji, isSoundCard: true)]
            }
            return [PracticeItem(itemId: nil, customItemId: nil, targetId: t.id, soundId: t.soundId, position: t.position, level: t.level,
                                 promptMode: t.promptMode, word: card.name, display: card.say, image: card.emoji, isSoundCard: true)]
        }
        let builtIn = engine.itemsFor(t, ageBand: ageBand).map { item in
            PracticeItem(itemId: item.id, customItemId: nil, targetId: t.id, soundId: t.soundId, position: t.position, level: t.level,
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
            let shuffled = src.items.shuffled(using: &rng)
            var fresh = favourite.isEmpty ? shuffled : Themes.favouritesFirst(shuffled) { item in
                if let id = item.itemId { return self.favourite.contains(id) }
                return false
            }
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
        let src: Source
        if randomOrder && sources.count > 1 {
            var pool = sources
            if run >= 3 { pool = sources.filter { $0.target.soundId != lastSound }; if pool.isEmpty { pool = sources } }
            src = pool.randomElement(using: &rng)!
        } else {
            if rotation.isEmpty { refillRotation() }
            src = rotation.removeFirst()
        }
        run = src.target.soundId == lastSound ? run + 1 : 1
        lastSound = src.target.soundId
        var raw = draw(src)
        lastIdentity = raw.identity
        lastSource = src
        let packItem = raw.itemId.flatMap { pack.itemById[$0] }
        let article = packItem?.article ?? "a"
        let target = src.target
        if raw.isSoundCard { return raw } // display is already the card's sound
        switch target.level {
        case .twoWord:
            // A different describing or action word each time, never the same twice in a row.
            var mods = engine.modifiers(target)
            if mods.count > 1 { mods.removeAll { $0.text == lastModifier } }
            let m = mods.randomElement(using: &rng)!
            lastModifier = m.text
            raw.display = m.join(raw.word)
            raw.effect = m.effect
        case .carrier:
            let stem: CarrierStem
            if let fixed = engine.fixedCarrierStem(target) {
                stem = fixed
            } else {
                var stems = engine.carrierStems(target, category: packItem?.category)
                if stems.count > 1 { stems.removeAll { $0.id == lastStemId } }
                stem = stems.randomElement(using: &rng)!
            }
            lastStemId = stem.id
            raw.display = engine.carrierText(stem, word: raw.word, article: article)
            raw.stemIcon = stem.icon
        case .sentence:
            raw.display = raw.customItemId != nil ? raw.word : (packItem?.sentence ?? raw.word)
        default:
            raw.display = raw.word
        }
        return raw
    }

    /// Draws n items at once, e.g. for a Pairs board.
    public func take(_ n: Int) -> [PracticeItem] { (0..<max(n, 0)).map { _ in next() } }

    /// Stops offering an item for the rest of the game (an adult hid it from the word card). Keeps at least one item.
    @discardableResult
    public func remove(identity: String) -> Bool {
        guard poolSize > 1 else { return false }
        var removed = false
        for s in sources where s.items.contains(where: { $0.identity == identity }) {
            s.items.removeAll { $0.identity == identity }
            s.deck.removeAll { $0.identity == identity }
            removed = true
        }
        if removed {
            sources.removeAll { $0.items.isEmpty }
            rotation.removeAll { $0.items.isEmpty }
        }
        return removed
    }
}
