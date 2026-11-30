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

    public func unlockedItems(_ stars: Int) -> [AvatarItem] { pack.avatarItems.filter { stars >= $0.stars } }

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
    public let type: String // trial | full | school
    public let source: String
    public let validUntil: Int64?
    public init(type: String, source: String, validUntil: Int64? = nil) { self.type = type; self.source = source; self.validUntil = validUntil }
}

public struct Entitlements {
    // Trial limits are an open product decision (D2); the spec's example is used until it is made.
    private let trialMaxProfiles = 1
    private let trialGames: Set<String> = ["ladder", "balloon"]
    private let trialSounds: Set<String> = ["k", "s"]
    private let flags: FeatureFlags
    private let owned: [Entitlement]
    private let clock: () -> Int64

    public init(flags: FeatureFlags, owned: [Entitlement], clock: @escaping () -> Int64 = Dates.nowMs) {
        self.flags = flags; self.owned = owned; self.clock = clock
    }

    public var isFull: Bool {
        !flags.enforceTrial || owned.contains { ($0.type == "full" || $0.type == "school") && ($0.validUntil.map { $0 > clock() } ?? true) }
    }
    public func canAddProfile(existing: Int) -> Bool { isFull || existing < trialMaxProfiles }
    public func canPlay(_ gameId: String) -> Bool { isFull || trialGames.contains(gameId) }
    public func canTarget(_ soundId: String) -> Bool { isFull || trialSounds.contains(soundId) }
}
