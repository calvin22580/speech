import Foundation

/// Where trials go the moment they complete (ENG-10). Implemented by the data layer.
public protocol TrialSink: AnyObject {
    func write(_ trial: Trial)
    func rescore(trialId: String, result: TrialResult, scoredAt: Int64)
}

/// One player's seat in a session (MP-01: 1–4 seats). A guest seat is a grown-up joining in: they take a turn and say
/// the word as a model for the children, but nothing is logged for them. A guest borrows a child's profile and word list.
public final class Seat {
    public let profile: Profile
    public let sequencer: ItemSequencer
    public let guest: Bool
    public init(profile: Profile, sequencer: ItemSequencer, guest: Bool = false) { self.profile = profile; self.sequencer = sequencer; self.guest = guest }
}

public struct StepOutcome {
    public let trial: Trial
    /// True when this item needs another repetition ("Say it 3 times", ENG-05).
    public let repeatSameItem: Bool
    /// True when the step (one game action) is complete.
    public let stepDone: Bool
    public let gameDone: Bool
}

/// Game framework rules shared by every game (GAM-01, GAM-02, ENG-04/05/10, SCR-04/05/07).
/// Games decide what happens between items; this class decides what an item is, when the game ends and what is logged.
public final class SessionRunner {
    public let session: Session
    private let seats: [Seat]
    private let sink: TrialSink
    private let clock: () -> Int64
    private let tzOffsetMin: () -> Int
    private let newId: () -> String

    public let trialsTarget: Int
    public let repetitions: Int
    /// Game steps (balloons, mounds, rocket parts…). Each step is one item said `repetitions` times.
    public let steps: Int

    public private(set) var countedTrials = 0
    public private(set) var stepsDone = 0
    private var currentSeat = 0
    private var currentItem: PracticeItem?
    private var repIndex = 1
    private var retryPending = false
    private var retryUsedForItem = false
    public private(set) var trials: [Trial] = []

    public init(session: Session, seats: [Seat], sink: TrialSink, clock: @escaping () -> Int64 = Dates.nowMs,
                tzOffsetMin: @escaping () -> Int = { 0 }, newId: @escaping () -> String = { UUID().uuidString.lowercased() }) {
        self.session = session
        self.seats = seats
        self.sink = sink
        self.clock = clock
        self.tzOffsetMin = tzOffsetMin
        self.newId = newId
        let settings = (seats.first { !$0.guest } ?? seats[0]).profile.settings
        trialsTarget = settings.trialsPerGame
        repetitions = max(settings.repetitions, 1)
        steps = Int((Double(trialsTarget) / Double(repetitions)).rounded(.up))
    }

    /// Words used up by grown-ups joining in. They count towards the length of the game, not towards anyone's practice.
    private var guestTrials = 0

    /// Open-ended games (Pairs) carry on past the usual practice amount until the game itself says it is over.
    public var openEnded = false
    private var closed = false
    /// Ends the game now: an open-ended game that is over, or a game that finishes early (the caterpillar gets its tail).
    public func finishNow() { closed = true }
    public var isFinished: Bool { closed || (!openEnded && countedTrials + guestTrials >= trialsTarget) }
    /// How many steps a player takes before the turn passes on (Pairs: two cards). One in most games.
    public var stepsPerTurn = 1
    private var stepsThisTurn = 0
    /// Passes the turn on early (Pairs: a player who finds a match does not get stuck half way through a turn).
    public func endTurn() {
        stepsThisTurn = 0
        if seats.count > 1 && currentItem == nil { currentSeat = (currentSeat + 1) % seats.count }
    }
    public var seat: Seat { seats[currentSeat] }
    public var seatIndex: Int { currentSeat }
    public var seatCount: Int { seats.count }
    public var isGroup: Bool { seats.count > 1 }

    /// Practice trials logged for one child in this game (retries are extra and not counted).
    public func countedFor(_ profileId: String) -> Int { trials.filter { $0.profileId == profileId && !$0.isRetry }.count + (listened[profileId] ?? 0) }
    /// Listening goes that were played but not saved to the child's progress.
    private var listened: [String: Int] = [:]

    /// Listening games: the child picked the sound they heard. One go for each word, with no repeats or retries. It is saved
    /// as a scored trial only when `save` is on and the go is the child's own; a grown-up's go is never saved.
    @discardableResult
    public func completeListening(correct: Bool, save: Bool, presentedAt: Int64) -> Bool {
        completeListening(result: correct ? .correct : .notYet, by: .listening, save: save, presentedAt: presentedAt)
    }

    /// A listening answer. Without scoring the app marks it (`.listening`: right first time or not). With scoring on, the
    /// grown-up's button gives the result, the same three as in talking games, and it is always saved.
    public func completeListening(result: TrialResult, by: CompletedBy, save: Bool, presentedAt: Int64) -> Bool {
        guard !isFinished, let item = currentItem else { return false }
        if seat.guest {
            guestTrials += 1
        } else {
            if save {
                let now = clock()
                let trial = Trial(
                    id: newId(), sessionId: session.id, profileId: seat.profile.id, targetId: item.targetId,
                    itemId: item.itemId, customItemId: item.customItemId, itemText: item.display,
                    soundId: item.soundId, position: item.position, level: item.level, promptMode: item.promptMode,
                    modelPlayed: true, repetitionIndex: 1, isRetry: false, result: result, completedBy: by,
                    presentedAt: presentedAt, completedAt: now, scoredAt: now,
                    tzOffsetMin: tzOffsetMin(), gameId: session.gameId, seat: currentSeat
                )
                sink.write(trial)
                trials.append(trial)
            } else {
                listened[seat.profile.id, default: 0] += 1
            }
            countedTrials += 1
        }
        finishStep()
        return true
    }

    /// False when this turn is not anyone's practice: a grown-up joining in, or a child saying a card that belongs to
    /// another child's sounds (shared boards such as Pairs). The word is still said, but nothing is logged.
    public var turnIsLogged: Bool {
        if seat.guest { return false }
        guard let item = currentItem else { return true }
        return seat.sequencer.owns(item.targetId)
    }

    /// Finishes a turn that is not logged (see turnIsLogged): the game moves on.
    @discardableResult
    public func completeUnlogged() -> Bool {
        guard !isFinished, currentItem != nil, !turnIsLogged else { return false }
        guestTrials += repsThisStep()
        finishStep()
        return true
    }

    /// Repetitions for the current step: the last step may be shorter so the total is exact.
    private func repsThisStep() -> Int { openEnded ? repetitions : max(min(repetitions, trialsTarget - stepsDone * repetitions), 1) }

    /// The item for the next step (or the same item again for a repetition or retry).
    public func currentOrNext() -> PracticeItem {
        if let c = currentItem { return c }
        let item = seats[currentSeat].sequencer.next()
        currentItem = item
        repIndex = 1
        retryUsedForItem = false
        return item
    }

    /// Pre-draws items for a board (Pairs). They are then presented with present(_:).
    public func drawBoard(_ n: Int) -> [PracticeItem] {
        // With several children the board is shared out between their word lists, so everyone meets their own sounds.
        var children: [Seat] = []
        for s in seats where !s.guest && !children.contains(where: { $0.profile.id == s.profile.id }) { children.append(s) }
        if children.count < 2 { return seats[currentSeat].sequencer.take(n) }
        let start = children.firstIndex { $0.profile.id == seat.profile.id } ?? 0
        return (0..<n).flatMap { i in children[(start + i) % children.count].sequencer.take(1) }
    }

    /// Words for the player whose turn it is, to choose from (Feed the Monster).
    public func drawForTurn(_ n: Int) -> [PracticeItem] { seats[currentSeat].sequencer.take(n) }

    public func present(_ item: PracticeItem) {
        currentItem = item
        repIndex = 1
        retryUsedForItem = false
    }

    public var repetitionLabel: String? { repsThisStep() > 1 ? "\(repIndex)/\(repsThisStep())" : nil }
    public var repetitionIndex: Int { repIndex }
    public var repetitionsThisStep: Int { repsThisStep() }
    public var canRetry: Bool { retryPending }

    /// Completes the current attempt. Independent play: .unscored by .childTap. Scored play: the adult's tap completes the trial (SCR-04).
    @discardableResult
    /// `selfCheck` is the child's own check of their recording, when they made one (Update Brief 4, 2.3).
    public func complete(_ result: TrialResult, by: CompletedBy, modelPlayed: Bool, presentedAt: Int64, selfCheck: SelfCheck = .none) -> StepOutcome? {
        guard !isFinished || retryPending, turnIsLogged, let item = currentItem else { return nil }
        let now = clock()
        let isRetry = retryPending
        retryPending = false
        let trial = Trial(
            id: newId(), sessionId: session.id, profileId: seats[currentSeat].profile.id, targetId: item.targetId,
            itemId: item.itemId, customItemId: item.customItemId, itemText: item.display,
            soundId: item.soundId, position: item.position, level: item.level, promptMode: item.promptMode,
            modelPlayed: modelPlayed, repetitionIndex: repIndex, isRetry: isRetry, result: result, completedBy: by,
            presentedAt: presentedAt, completedAt: now, scoredAt: (result.isScored || result == .skipped) ? now : nil,
            tzOffsetMin: tzOffsetMin(), gameId: session.gameId, seat: currentSeat, selfCheck: selfCheck
        )
        sink.write(trial) // ENG-10: written immediately
        trials.append(trial)
        if isRetry {
            // A retry is an extra trial, flagged, outside the practice amount (SCR-07).
            let out = StepOutcome(trial: trial, repeatSameItem: false, stepDone: true, gameDone: isFinished)
            finishStep()
            return out
        }
        countedTrials += 1
        let more = repIndex < repsThisStep() && !isFinished
        if !more && result == .notYet && session.scored && !retryUsedForItem { retryPending = true }
        if more {
            repIndex += 1
            return StepOutcome(trial: trial, repeatSameItem: true, stepDone: false, gameDone: false)
        }
        let out = StepOutcome(trial: trial, repeatSameItem: false, stepDone: true, gameDone: isFinished)
        if !retryPending { finishStep() }
        return out
    }

    /// SCR-07: bring the same item back once, straight away.
    public func requestRetry() -> PracticeItem? {
        guard retryPending else { return nil }
        retryUsedForItem = true
        return currentItem
    }

    /// Declines a pending retry (the adult moved on).
    public func dismissRetry() {
        if retryPending {
            retryPending = false
            finishStep()
        }
    }

    /// An adult hid the word on the card: it is not offered again this game. False if it is the only word left.
    public func hideCurrentItem() -> Bool {
        guard let item = currentItem, !item.isSoundCard else { return false }
        return seats[currentSeat].sequencer.remove(identity: item.identity)
    }

    private func finishStep() {
        stepsDone += 1
        currentItem = nil
        stepsThisTurn += 1
        if stepsThisTurn >= stepsPerTurn {
            stepsThisTurn = 0
            if seats.count > 1 { currentSeat = (currentSeat + 1) % seats.count }
        }
    }

    /// SCR-05: re-mark the last scored trial.
    @discardableResult
    public func undoLast(_ newResult: TrialResult) -> Trial? {
        guard let idx = trials.lastIndex(where: { $0.completedBy == .adultScore }) else { return nil }
        let now = clock()
        trials[idx].result = newResult
        trials[idx].scoredAt = now
        trials[idx].scoreEdited = true
        sink.rescore(trialId: trials[idx].id, result: newResult, scoredAt: now)
        return trials[idx]
    }

    public var lastScored: Trial? { trials.last { $0.completedBy == .adultScore } }

    /// SCR-08 adult summary: counts by target.
    public func summary() -> [String: Stats.Counts] { Dictionary(grouping: trials, by: { $0.targetId }).mapValues { Stats.counts($0) } }
}

/// GAM-02 for Ladder Climb: natural dice values that land the token on the top square on the last step.
public struct LadderPlan {
    public let squares: Int
    public let ladders: [Int: Int]
    public let slides: [Int: Int]
    public let rolls: [Int]
    public let path: [Int]
    /// Presents: landing on one moves the counter a few squares on (or, now and then, back).
    public var presents: [Int: Int] = [:]

    /// About 30 squares at the default practice amount; scales with the number of rolls (7.3).
    public static func boardSize(_ steps: Int) -> Int {
        steps <= 4 ? steps * 5 : min(max(Int(Double(steps) * 2.2 / 10) * 10, 20), 100)
    }

    /// Columns on the board for a given size (the game draws the board with the same number).
    public static func columns(_ squares: Int) -> Int { squares <= 30 ? 6 : (squares <= 64 ? 8 : 10) }

    /// Moves the far end of a ladder or slide so it sits above or below its start on the winding board.
    /// A ladder standing up reads far more clearly than one lying across the whole board.
    private static func straighten(_ a: Int, _ b: Int, _ n: Int) -> Int {
        let cols = columns(n)
        func row(_ s: Int) -> Int { (s - 1) / cols }
        func col(_ s: Int) -> Int { let k = (s - 1) % cols; return row(s) % 2 == 0 ? k : cols - 1 - k }
        func square(_ r: Int, _ c: Int) -> Int { r * cols + (r % 2 == 0 ? c : cols - 1 - c) + 1 }
        let up = b > a
        var r = row(b)
        if r == row(a) { r += up ? 1 : -1 }
        if r < 0 { return b }
        // Slides lean one square sideways so they curve.
        let ca = col(a)
        let c = up ? ca : (ca + 1 < cols ? ca + 1 : ca - 1)
        let s = square(r, c)
        return (s >= 2 && s <= n - 2 && s != a && (s > a) == up) ? s : b
    }

    /// One plan for each player on the same board. The winner lands on the top square on their last roll; the others
    /// finish their rolls somewhere below it. `turns` is how many rolls each player gets.
    public static func createShared(turns: [Int], winner: Int, rng: inout Rng) -> [LadderPlan] {
        let w = min(max(winner, 0), turns.count - 1)
        let lead = create(max(turns[w], 1), rng: &rng)
        return turns.enumerated().map { i, t in
            if i == w { return lead }
            return tryCreate(max(t, 1), lead.squares, &rng, maxSlides: max(t, 1), finish: false)
                ?? LadderPlan(squares: lead.squares, ladders: lead.ladders, slides: lead.slides, rolls: Array(repeating: 1, count: max(t, 1)),
                              path: Array(1...max(t, 1)), presents: [:])
        }
    }

    public static func create(_ steps: Int, rng: inout Rng) -> LadderPlan {
        // Shrink the board until the plan needs at most one slide (slides are gentle and rare, GAM-03).
        var size = boardSize(steps)
        while true {
            if let p = tryCreate(steps, size, &rng, maxSlides: 1) { return p }
            size -= 1
            if size < steps {
                return tryCreate(steps, steps, &rng, maxSlides: steps)
                    ?? LadderPlan(squares: steps, ladders: [:], slides: [:], rolls: Array(repeating: 1, count: steps), path: Array(1...max(steps, 1)), presents: [:])
            }
        }
    }

    /// Where the presents sit and where each one sends the counter. The same for every plan on a board of this size.
    static func presentsFor(_ n: Int, ladders: [Int: Int], slides: [Int: Int]) -> [Int: Int] {
        guard n >= 16 else { return [:] }
        var taken = Set(ladders.keys).union(ladders.values).union(slides.keys).union(slides.values)
        var out: [Int: Int] = [:]
        for (f, d) in [(0.18, 2), (0.30, -1), (0.47, 3), (0.60, 2), (0.76, -2), (0.86, 1)] {
            let a = min(max(Int(Double(n) * f), 3), n - 3), b = a + d
            if b < 2 || b > n - 1 || taken.contains(a) || taken.contains(b) { continue }
            out[a] = b
            taken.insert(a); taken.insert(b)
        }
        return out
    }

    private static func tryCreate(_ steps: Int, _ n: Int, _ rng: inout Rng, maxSlides: Int, finish: Bool = true) -> LadderPlan? {
        guard n >= 4 else { return nil }
        func at(_ f: Double) -> Int { min(max(Int(Double(n) * f), 2), n - 2) }
        var ladders: [Int: Int] = [:]
        func link(_ from: Double, _ to: Double) -> (Int, Int) { let a = at(from); return (a, straighten(a, at(to), n)) }
        for (a, b) in [link(0.10, 0.37), link(0.43, 0.63), link(0.70, 0.90)] where b > a && ladders[a] == nil { ladders[a] = b }
        var slides: [Int: Int] = [:]
        for (a, b) in [link(0.53, 0.33), link(0.83, 0.60)] where b < a && ladders[a] == nil && slides[a] == nil { slides[a] = b }
        let presents = presentsFor(n, ladders: ladders, slides: slides)
        func land(_ p: Int) -> Int { ladders[p] ?? slides[p] ?? presents[p] ?? p }
        func cost(_ p: Int, _ d: Int) -> Int { slides[p + d] != nil ? 1 : 0 }
        let inf = Int.max / 2
        // best[r][p]: fewest slides on a path landing exactly on n from p in exactly r rolls.
        var best = Array(repeating: Array(repeating: inf, count: n + 1), count: steps + 1)
        if finish { best[0][n] = 0 } else { for p in 0..<n { best[0][p] = 0 } }
        if steps >= 1 {
            for r in 1...steps {
                for p in 0..<n {
                    for d in 1...6 where p + d <= n {
                        let q = land(p + d)
                        if (q == n) != (finish && r == 1) { continue }
                        let c = cost(p, d) + best[r - 1][q]
                        if c < best[r][p] { best[r][p] = c }
                    }
                }
            }
        }
        if best[steps][0] > maxSlides { return nil }
        var budget = best[steps][0]
        var rolls: [Int] = []
        var path: [Int] = []
        var p = 0
        var r = steps
        while r >= 1 {
            let options = (1...6).filter { d in
                guard p + d <= n else { return false }
                let q = land(p + d)
                return (q == n) == (finish && r == 1) && cost(p, d) + best[r - 1][q] <= budget
            }
            guard let pick = options.randomElement(using: &rng) else { return nil }
            budget -= cost(p, pick)
            rolls.append(pick)
            p = land(p + pick)
            path.append(p)
            r -= 1
        }
        return LadderPlan(squares: n, ladders: ladders, slides: slides, rolls: rolls, path: path, presents: presents)
    }
}

/// Treasure Dig layout (7.3): 10 = 2×5, 20 = 4×5, 30 = 5×6; more continue on another beach.
public enum DigLayout {
    public static func beaches(_ steps: Int) -> [(rows: Int, cols: Int)] {
        var out: [(rows: Int, cols: Int)] = []
        var left = steps
        while left > 0 {
            let take = min(left, 30)
            out.append(grid(take))
            left -= take
        }
        return out
    }

    public static func grid(_ mounds: Int) -> (rows: Int, cols: Int) {
        switch mounds {
        case ...5: return (1, max(mounds, 1))
        case ...10: return (2, 5)
        case ...15: return (3, 5)
        case ...20: return (4, 5)
        case ...25: return (5, 5)
        default: return (5, 6)
        }
    }
}

/// Pairs (7.3): 4 pairs for age 4–5 or unset, 6 pairs for 6–8.
public enum PairsRules {
    public static func pairsFor(_ ageBand: AgeBand?) -> Int { ageBand == .older ? 6 : 4 }
}

/// Rocket Builder (7.3): one launch per 10 parts.
public enum RocketRules {
    public static let partsPerRocket = 10
    public static func rockets(_ steps: Int) -> Int { (steps + partsPerRocket - 1) / partsPerRocket }
}
