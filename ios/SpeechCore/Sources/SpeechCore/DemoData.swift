import Foundation

/// Made-up practice history for testing and demonstrations. It is only ever written to a new child created for it
/// (named "Demo"), never mixed into a real child's records, so testers can see progress charts, the review flag and
/// exports without playing for weeks. Mirrors DemoData.kt.
///
/// Shape: about five practice days a week over `days` days, one or two games a day, roughly every third game scored
/// by an adult, with accuracy improving over time so the charts and the "ready for review" note have something to show.
public enum DemoData {
    public static let nickname = "Demo"
    private static let day: Int64 = 86_400_000

    public struct History {
        public let sessions: [Session]
        public let trials: [Trial]
    }

    /// Sound targets for the demo child: the first two launch sounds in the pack, start of word, single words.
    public static func targets(_ pack: ContentPack, profileId: String, startedAt: Int64, newId: () -> String) -> [Target] {
        pack.targetableSounds.filter { !$0.isCluster }.prefix(2).map { s in
            Target(id: newId(), profileId: profileId, soundId: s.id, position: .initial, level: .words, promptMode: .listenAndCopy, startedAt: startedAt)
        }
    }

    public static func history(profileId: String, targets: [Target], engine: PracticeEngine, ageBand: AgeBand?, nowMs: Int64,
                               tzOffsetMin: Int, appVersion: String, contentVersion: String, newId: () -> String,
                               days: Int = 28, rng: Rng = Rng()) -> History {
        var sessions: [Session] = []
        var trials: [Trial] = []
        guard !targets.isEmpty else { return History(sessions: [], trials: []) }
        var r = rng
        let seq = engine.sequencer(targets, ageBand: ageBand, custom: [], rng: Rng(seed: r.next()))
        guard !seq.isEmpty else { return History(sessions: [], trials: []) }
        let off = Int64(tzOffsetMin) * 60_000
        let todayMidnight = floorDiv(nowMs + off, day) * day - off
        var gameCount = 0

        for daysAgo in stride(from: days, through: 1, by: -1) {
            if Double.random(in: 0..<1, using: &r) > 0.72 { continue } // about five days a week
            let progress = 1.0 - Double(daysAgo - 1) / Double(days) // 0 → 1 as the weeks go by
            let games = Double.random(in: 0..<1, using: &r) < 0.35 ? 2 : 1
            var clock = todayMidnight - Int64(daysAgo) * day + Int64(16 * 60 + Int.random(in: 0..<90, using: &r)) * 60_000
            for _ in 0..<games {
                gameCount += 1
                let scored = gameCount % 3 == 0
                let gameId = Games.ids[Int.random(in: 0..<Games.ids.count, using: &r)]
                var session = Session(id: newId(), gameId: gameId, themeId: "\(gameId)-0", startedAt: clock, scored: scored, scoringMode: .three,
                                      note: scored && gameCount % 2 == 0 ? "Demo note: good focus today." : "",
                                      appVersion: appVersion, contentVersion: contentVersion, players: [profileId])
                let count = Int.random(in: 12...20, using: &r)
                for _ in 0..<count {
                    let item = seq.next()
                    let presented = clock
                    clock += Int64.random(in: 9_000..<25_000, using: &r)
                    let result: TrialResult = scored ? pickResult(progress, &r) : .unscored
                    trials.append(Trial(id: newId(), sessionId: session.id, profileId: profileId, targetId: item.targetId, itemId: item.itemId,
                                        customItemId: nil, itemText: item.display, soundId: item.soundId, position: item.position,
                                        level: item.level, promptMode: item.promptMode, modelPlayed: true, result: result,
                                        completedBy: scored ? .adultScore : .childTap, presentedAt: presented, completedAt: clock,
                                        scoredAt: scored ? clock : nil, tzOffsetMin: tzOffsetMin, gameId: gameId))
                }
                session.endedAt = clock
                session.endReason = "finished"
                sessions.append(session)
                clock += Int64.random(in: 10..<40, using: &r) * 60_000
            }
        }
        return History(sessions: sessions, trials: trials)
    }

    /// Two new words checks on the first target (24 and 10 days ago), so testers can see the check line and report section.
    public static func checks(_ pack: ContentPack, target: Target, nowMs: Int64, tzOffsetMin: Int, newId: () -> String) -> [NewWordsCheckResult] {
        let words = NewWordsCheck.words(pack, target)
        let runs: [(Int64, [Character])] = [(24, Array("CNHCNNHNCN")), (10, Array("CCHCNCCHCN"))]
        return runs.flatMap { daysAgo, pattern in
            words.enumerated().map { i, w -> NewWordsCheckResult in
                let r: TrialResult
                switch pattern[i % pattern.count] {
                case "C": r = .correct
                case "H": r = .withHelp
                default: r = .notYet
                }
                return NewWordsCheckResult(id: newId(), profileId: target.profileId, targetId: target.id, soundId: target.soundId, position: target.position,
                                           word: w.text, result: r, completedAt: nowMs - daysAgo * 86_400_000 + Int64(i) * 20_000, tzOffsetMin: tzOffsetMin)
            }
        }
    }

    private static func pickResult(_ progress: Double, _ r: inout Rng) -> TrialResult {
        let correct = 0.35 + 0.55 * progress
        let withHelp = (1 - correct) * 0.6
        let x = Double.random(in: 0..<1, using: &r)
        if x < correct { return .correct }
        if x < correct + withHelp { return .withHelp }
        return .notYet
    }
}
