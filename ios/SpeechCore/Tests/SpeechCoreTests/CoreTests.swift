import Foundation
import XCTest
@testable import SpeechCore

// Same checks as android/core's CoreTest.kt, so both apps are held to the same acceptance criteria.

let packURL = URL(fileURLWithPath: #filePath)
    .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
    .appendingPathComponent("SpeechPractice/Resources/content-pack.en-GB.json")

let packData: Data = try! Data(contentsOf: packURL)
let pack: ContentPack = try! ContentPack.load(packData)

func profile(_ trials: Int = 20, reps: Int = 1, age: AgeBand? = nil) -> Profile {
    var s = ProfileSettings()
    s.trialsPerGame = trials
    s.repetitions = reps
    return Profile(id: "p1", nickname: "Amira", avatarId: "fox", ageBand: age, settings: s, createdAt: 0, updatedAt: 0)
}

func target(_ id: String, _ sound: String, _ pos: Position, _ level: Level = .words, excluded: Set<String> = [], weight: Int = 1) -> Target {
    Target(id: id, profileId: "p1", soundId: sound, position: pos, level: level, weight: weight, excludedSounds: excluded, startedAt: 0)
}

final class MemorySink: TrialSink {
    var order: [String] = []
    var trials: [String: Trial] = [:]
    var all: [Trial] { order.compactMap { trials[$0] } }
    func write(_ trial: Trial) { if trials[trial.id] == nil { order.append(trial.id) }; trials[trial.id] = trial }
    func rescore(trialId: String, result: TrialResult, scoredAt: Int64) {
        trials[trialId]?.result = result
        trials[trialId]?.scoredAt = scoredAt
        trials[trialId]?.scoreEdited = true
    }
}

func runner(_ p: Profile, _ targets: [Target], scored: Bool, sink: MemorySink = MemorySink(), seed: UInt64 = 1) -> SessionRunner {
    var n = 0
    let engine = PracticeEngine(pack: pack)
    let session = Session(id: "s1", gameId: "ladder", themeId: "jungle", startedAt: 0, scored: scored, scoringMode: .three,
                          appVersion: "1.0.0", contentVersion: pack.version, players: [p.id])
    let seat = Seat(profile: p, sequencer: engine.sequencer(targets, ageBand: p.ageBand, custom: [], rng: Rng(seed: seed)))
    return SessionRunner(session: session, seats: [seat], sink: sink, newId: { n += 1; return "t\(n)" })
}

final class ContentTests: XCTestCase {
    func testPackLoadsAndValidates() {
        XCTAssertGreaterThan(pack.items.count, 250)
        XCTAssertEqual(pack.locale, "en-GB")
        XCTAssertGreaterThanOrEqual(pack.avatars.count, 24, "PRF-01 needs at least 24 avatars")
    }

    func testDerivesPositionsFromTranscription() throws {
        // Consonants first, then the word's first full vowel ("u" as in duck; the unstressed /ɪ/ is not a target).
        XCTAssertEqual(try Ipa.deriveTargets("ˈbʌkɪt"), [SoundTarget("b", .initial), SoundTarget("t", .final), SoundTarget("k", .medial), SoundTarget("u", .medial)])
        // Initial clusters are not singleton targets: "truck" is not a /t/ word, but is /k/ final and an r-cluster word.
        XCTAssertEqual(try Ipa.deriveTargets("trʌk"), [SoundTarget("k", .final), SoundTarget("rclusters", .initial), SoundTarget("u", .medial)])
        XCTAssertTrue(try Ipa.deriveTargets("spuːn").contains(SoundTarget("sclusters", .initial)))
        XCTAssertTrue(try Ipa.deriveTargets("tʃeə").contains(SoundTarget("ch", .initial)))
        XCTAssertThrowsError(try Ipa.deriveTargets("kæɣ"))
    }

    func testDerivesClustersAndVowels() throws {
        func t(_ ipa: String) throws -> Set<String> { Set(try Ipa.deriveTargets(ipa).map { "\($0.sound):\($0.position.rawValue)" }) }
        XCTAssertTrue(try t("klɒk").contains("lclusters:initial"))
        XCTAssertTrue(try t("treɪn").contains("rclusters:initial"))
        XCTAssertTrue(try t("strɔː").contains("s3clusters:initial"))
        XCTAssertFalse(try t("strɔː").contains("sclusters:initial"))
        XCTAssertTrue(try t("hænd").contains("finalclusters:final"))
        XCTAssertFalse(try t("hænd").contains("d:final"))
        // Vowels: two-symbol and three-symbol vowels are one sound; schwa is never a target.
        XCTAssertEqual(try t("tiː"), ["t:initial", "ee:final"])
        XCTAssertEqual(try t("aɪ"), ["igh:initial"])
        XCTAssertEqual(try t("kɑː"), ["k:initial", "ar:final"])
        XCTAssertTrue(try t("æpəl").contains("a:initial"))
        XCTAssertTrue(try t("təmɑːtəʊ").contains("oa:final"))
        XCTAssertTrue(try t("təmɑːtəʊ").contains("ar:medial"))
        // Every derived sound is in the pack, and the pack's words carry them.
        for i in pack.items { for x in i.targetSet { XCTAssertNotNil(pack.soundById[x.sound], "\(i.text) \(x.sound)") } }
        let vowels = pack.sounds.filter { $0.isVowel }
        XCTAssertGreaterThanOrEqual(vowels.count, 15)
        for v in vowels { for p in v.positionList { XCTAssertGreaterThanOrEqual(pack.items.filter { $0.targetSet.contains(SoundTarget(v.id, p)) }.count, 3, "\(v.id) \(p)") } }
        for c in ["sclusters", "lclusters", "rclusters", "s3clusters", "finalclusters"] { XCTAssertTrue(pack.soundById[c]!.isCluster) }
    }

    func testClusterAndVowelTargetsHaveWords() {
        let engine = PracticeEngine(pack: pack)
        for id in ["lclusters", "rclusters", "s3clusters"] { XCTAssertGreaterThanOrEqual(engine.itemsFor(target("t", id, .initial), ageBand: nil).count, 5, id) }
        XCTAssertGreaterThanOrEqual(engine.itemsFor(target("t", "finalclusters", .final), ageBand: nil).count, 5)
        XCTAssertGreaterThanOrEqual(engine.itemsFor(target("t", "ee", .final), ageBand: nil).count, 5)
        // A cluster target keeps its words when one of its own single sounds is left out.
        let withL = engine.itemsFor(target("t", "lclusters", .initial), ageBand: nil).count
        XCTAssertEqual(engine.itemsFor(target("t", "lclusters", .initial, excluded: ["l", "k"]), ageBand: nil).count, withL)
        // Phrases avoid the cluster's main sound: no "Look, a…" for l-clusters.
        XCTAssertTrue(engine.carrierStems(target("t", "lclusters", .initial, .carrier)).allSatisfy { !$0.sounds.contains("l") })
        // Clusters have no "on its own" level; vowels with a sound card do.
        XCTAssertFalse(pack.soundById["rclusters"]!.alone)
        XCTAssertTrue(pack.soundById["ee"]!.alone)
        XCTAssertFalse(pack.soundById["a"]!.alone)
        XCTAssertEqual(pack.symbol("oo_short"), "ŏŏ")
        XCTAssertEqual(pack.symbol("k"), "k")
    }

    func testRefusesTamperedPack() {
        let text = String(decoding: packData, as: UTF8.self).replacingOccurrences(of: "\"k:initial\"", with: "\"k:final\"")
        XCTAssertThrowsError(try ContentPack.load(Data(text.utf8)))
        XCTAssertThrowsError(try ContentPack.load(Data("{not json".utf8)))
    }

    func testUkPositionsOnly() {
        XCTAssertFalse(pack.items.contains { $0.targetSet.contains(SoundTarget("r", .final)) })
    }
}

final class EngineTests: XCTestCase {
    let engine = PracticeEngine(pack: pack)

    func testAC02_initialKWithSExcluded() {
        let t = target("t1", "k", .initial, excluded: ["s"])
        let items = engine.itemsFor(t, ageBand: nil)
        XCTAssertGreaterThanOrEqual(items.count, 5)
        for i in items {
            XCTAssertTrue(i.targetSet.contains(SoundTarget("k", .initial)), i.text)
            XCTAssertFalse(i.sounds.contains("s"), i.text)
        }
        let ids = Set(items.map(\.id))
        let seq = engine.sequencer([t], ageBand: nil, custom: [], rng: Rng(seed: 3))
        for _ in 0..<60 { XCTAssertTrue(ids.contains(seq.next().itemId ?? "")) }
    }

    func testHiddenItemsAndAgeBand() {
        let t = target("t1", "k", .initial)
        let all = engine.itemsFor(t, ageBand: nil)
        var hidden = t
        hidden.hiddenItemIds = [all[0].id]
        XCTAssertEqual(engine.itemsFor(hidden, ageBand: nil).count, all.count - 1)
        XCTAssertTrue(engine.itemsFor(t, ageBand: .young).allSatisfy { $0.syllables <= 2 })
    }

    func testENG02_noRepeatsUntilUsedUpAndNeverTwiceInARow() {
        let t = target("t1", "g", .final)
        let n = engine.itemsFor(t, ageBand: nil).count
        let seq = engine.sequencer([t], ageBand: nil, custom: [], rng: Rng(seed: 9))
        let first = (0..<n).map { _ in seq.next().identity }
        XCTAssertEqual(Set(first).count, n)
        var last = first.last!
        for _ in 0..<500 {
            let id = seq.next().identity
            XCTAssertNotEqual(id, last)
            last = id
        }
    }

    func testAC14_twoTargetsInterleaveEvenly() {
        for seed in 0..<20 {
            let r = runner(profile(20), [target("a", "k", .initial), target("b", "s", .final)], scored: false, seed: UInt64(seed))
            var counts: [String: Int] = [:]
            while !r.isFinished {
                counts[r.currentOrNext().targetId, default: 0] += 1
                r.complete(.unscored, by: .childTap, modelPlayed: true, presentedAt: 0)
            }
            XCTAssertTrue(counts.values.allSatisfy { (8...12).contains($0) }, "\(counts)")
        }
    }

    func testExtraWeightGivesMore() {
        let r = runner(profile(30), [target("a", "k", .initial, weight: 2), target("b", "s", .final)], scored: false)
        var counts: [String: Int] = [:]
        while !r.isFinished {
            counts[r.currentOrNext().targetId, default: 0] += 1
            r.complete(.unscored, by: .childTap, modelPlayed: true, presentedAt: 0)
        }
        XCTAssertEqual(counts["a"], 20)
        XCTAssertEqual(counts["b"], 10)
    }

    func testLevelsBuildTheRightText() {
        var carrier = target("c", "k", .initial, .carrier)
        XCTAssertEqual(engine.defaultCarrierStem(carrier).id, "my")
        carrier.excludedSounds = ["m"]
        XCTAssertEqual(engine.defaultCarrierStem(carrier).id, "its")
        carrier.excludedSounds = []
        carrier.carrierStemId = "ivegot"
        XCTAssertEqual(engine.phrase(carrier, word: "apple", article: "an", sentence: nil, variant: 0), "I’ve got an apple")
        carrier.carrierStemId = "look"
        XCTAssertEqual(engine.phrase(carrier, word: "milk", article: "some", sentence: nil, variant: 0), "Look, some milk")
        let phrase = engine.phrase(target("w", "k", .initial, .twoWord), word: "car", article: "a", sentence: nil, variant: 0)
        XCTAssertTrue(phrase.hasSuffix(" car") && !phrase.hasPrefix("pink"))
        let sentence = engine.sequencer([target("s", "k", .initial, .sentence)], ageBand: nil, custom: []).next()
        XCTAssertTrue([".", "?", "!"].contains(String(sentence.display.suffix(1))))
        XCTAssertTrue(engine.sequencer([target("i", "s", .initial, .isolation)], ageBand: nil, custom: []).next().isSoundCard)
    }

    func testAC03_levelNeverChangesOnItsOwn() {
        let r = runner(profile(20), [target("c", "k", .initial, .carrier)], scored: true)
        while !r.isFinished { _ = r.currentOrNext(); r.complete(.correct, by: .adultScore, modelPlayed: true, presentedAt: 0) }
        XCTAssertTrue(r.trials.allSatisfy { $0.level == .carrier })
    }

    func testPoolSizeWarnsUnderFive() {
        // Leaving out every other sound leaves almost no "th" words: the ENG-09 warning case.
        let others = Set(pack.sounds.map(\.id).filter { $0 != "th" })
        XCTAssertLessThan(engine.poolSize(target("t", "th", .medial, excluded: others), ageBand: nil, custom: []), 5)
    }
}

final class SessionTests: XCTestCase {
    let one = [target("a", "k", .initial)]

    func testAC04_exactlyTheSetNumberOfTrials() {
        for n in [10, 15, 20, 35, 50] {
            for reps in 1...5 {
                let sink = MemorySink()
                let r = runner(profile(n, reps: reps), one, scored: false, sink: sink)
                var steps = 0
                while !r.isFinished {
                    _ = r.currentOrNext()
                    if r.complete(.unscored, by: .childTap, modelPlayed: true, presentedAt: 0)?.stepDone == true { steps += 1 }
                }
                XCTAssertEqual(sink.all.count, n, "n=\(n) reps=\(reps)")
                XCTAssertEqual(steps, r.steps)
                XCTAssertTrue(sink.all.allSatisfy { $0.result == .unscored }) // AC-05
            }
        }
    }

    func testRepetitionsRepeatTheSameItem() {
        let r = runner(profile(20, reps: 3), one, scored: false)
        let a = r.currentOrNext()
        XCTAssertEqual(r.repetitionLabel, "1/3")
        XCTAssertEqual(r.complete(.unscored, by: .childTap, modelPlayed: true, presentedAt: 0)?.repeatSameItem, true)
        XCTAssertEqual(r.currentOrNext(), a)
        r.complete(.unscored, by: .childTap, modelPlayed: true, presentedAt: 0)
        XCTAssertEqual(r.complete(.unscored, by: .childTap, modelPlayed: true, presentedAt: 0)?.stepDone, true)
        XCTAssertEqual(r.trials.map(\.repetitionIndex), [1, 2, 3])
    }

    func testAC06_scoreUndoSkipMatchSummary() {
        let sink = MemorySink()
        let r = runner(profile(10), one, scored: true, sink: sink)
        let script: [TrialResult] = [.correct, .withHelp, .notYet, .skipped, .correct, .correct, .notYet, .correct, .withHelp, .correct]
        for res in script {
            _ = r.currentOrNext()
            r.complete(res, by: .adultScore, modelPlayed: true, presentedAt: 0)
            r.dismissRetry()
        }
        r.undoLast(.notYet)
        let logged = Stats.counts(sink.all)
        XCTAssertEqual(r.summary().values.first, logged)
        var expected = Stats.Counts()
        expected.total = 10; expected.correct = 4; expected.withHelp = 2; expected.notYet = 3; expected.skipped = 1
        XCTAssertEqual(logged, expected)
        XCTAssertTrue(sink.all.last!.scoreEdited)
    }

    func testSCR07_retryIsAnExtraFlaggedTrial() {
        let sink = MemorySink()
        let r = runner(profile(10), one, scored: true, sink: sink)
        let item = r.currentOrNext()
        r.complete(.notYet, by: .adultScore, modelPlayed: true, presentedAt: 0)
        XCTAssertTrue(r.canRetry)
        XCTAssertEqual(r.requestRetry(), item)
        r.complete(.correct, by: .adultScore, modelPlayed: true, presentedAt: 0)
        XCTAssertFalse(r.canRetry)
        XCTAssertEqual(r.countedTrials, 1)
        XCTAssertTrue(sink.all.last!.isRetry)
        while !r.isFinished { _ = r.currentOrNext(); r.complete(.correct, by: .adultScore, modelPlayed: true, presentedAt: 0) }
        XCTAssertEqual(sink.all.count, 11)
    }
}

func trial(_ id: String, _ session: String, _ day: Int64, _ r: TrialResult, item: String = "car", target: String = "a") -> Trial {
    Trial(id: id, sessionId: session, profileId: "p1", targetId: target, itemId: item, customItemId: nil, itemText: item, soundId: "k",
          position: .initial, level: .words, promptMode: .listenAndCopy, modelPlayed: true, result: r, completedBy: .adultScore,
          presentedAt: day, completedAt: day, tzOffsetMin: 0, gameId: "ladder")
}


final class StatsTests: XCTestCase {
    // AC-09 fixed dataset, hand-checked: 117 correct, 36 with help, 27 not yet, 4 skipped, 456 unscored.
    lazy var dataset: [Trial] = {
        var out: [Trial] = []
        var i = 0
        func add(_ r: TrialResult, _ n: Int) {
            for _ in 0..<n {
                let idx = i
                i += 1
                out.append(trial("t\(idx)", "s\(i % 32)", 1_800_000_000_000 + Int64(i % 18) * 86_400_000, r))
            }
        }
        add(.correct, 117); add(.withHelp, 36); add(.notYet, 27); add(.skipped, 4); add(.unscored, 456)
        return out
    }()

    func testAC09_percentagesMatchHandChecked() {
        let c = Stats.counts(dataset)
        XCTAssertEqual(c.total, 640)
        XCTAssertEqual(c.scored, 180)
        XCTAssertEqual(Stats.whole(c.pctCorrect), "65%")
        XCTAssertEqual(Stats.whole(c.pctWithHelp), "20%")
        XCTAssertEqual(Stats.whole(c.pctNotYet), "15%")
        XCTAssertEqual(Stats.oneDp(c.pctCorrect), "65.0")
        XCTAssertEqual(Stats.oneDp(c.pctWithHelp), "20.0")
        XCTAssertEqual(Stats.oneDp(c.pctNotYet), "15.0")
        XCTAssertEqual(Stats.practiceDays(dataset), 18)
        XCTAssertEqual(Stats.sessions(dataset), 32)
    }

    func testRoundingHalfUpAndNothingScored() {
        XCTAssertEqual(Stats.whole(Stats.pct(2, 3)), "67%")
        XCTAssertEqual(Stats.oneDp(Stats.pct(1, 3)), "33.3")
        XCTAssertEqual(Stats.whole(12.5), "13%")
        XCTAssertNil(Stats.pct(0, 0))
        XCTAssertEqual(Stats.whole(nil), "–")
    }

    func testReviewFlag() {
        var good: [Trial] = []
        for s in 0..<3 { for i in 0..<10 { good.append(trial("g\(s)\(i)", "s\(s)", Int64(s * 100 + i), i < 8 ? .correct : .notYet)) } }
        XCTAssertTrue(Stats.readyForReview(good))
        XCTAssertFalse(Stats.readyForReview(Array(good.dropFirst())))
    }

    func testWordLevelNeedsThreeScored() {
        let rows = Stats.wordLevel([trial("1", "s", 0, .correct, item: "car"), trial("2", "s", 0, .notYet, item: "car"), trial("3", "s", 0, .notYet, item: "car"), trial("4", "s", 0, .correct, item: "cat")])
        XCTAssertEqual(rows.map(\.item), ["car"])
    }

    func testListeningIsKeptApartFromTalking() {
        let all = [
            trial("1", "s", 0, .correct, item: "car", target: "listen:k:initial"), trial("2", "s", 0, .notYet, item: "car", target: "listen:k:initial"),
            trial("3", "s", 0, .correct, item: "car", target: "listen:k:initial"), trial("4", "s", 0, .correct, item: "tea", target: "listen:t:initial"),
            trial("5", "s", 0, .correct, item: "k", target: "listen:k:alone"), trial("6", "s", 0, .correct, item: "cat", target: "a"),
        ]
        // Three listening goes on "car" are not three scored tries at saying it.
        XCTAssertEqual(Stats.wordLevel(all), [])
        let rows = Stats.listening(all)
        XCTAssertEqual(rows.map { $0.soundId + ":" + $0.place }, ["k:alone", "k:initial", "t:initial"])
        XCTAssertEqual(rows[1].counts.scored, 3)
        XCTAssertEqual(rows[1].counts.correct, 2)
        XCTAssertNil(ListeningRules.parts("a"))
        XCTAssertNil(ListeningRules.parts("listen:k:nowhere"))
    }

    func testDatesAndWeeks() {
        XCTAssertEqual(Dates.localDay(1_801_669_330_000, 0), "2027-02-03")
        XCTAssertEqual(Dates.localTime(1_801_669_330_000, 0), "15:42:10")
        XCTAssertEqual(Dates.weekStart("2027-02-03"), "2027-02-01")
        XCTAssertEqual(Dates.addDays("2024-02-28", 2), "2024-03-01")
        XCTAssertEqual(Dates.localDay(1_801_697_400_000, 60), "2027-02-04")
    }
}

final class ExportTests: XCTestCase {
    func testCsvMatchesAppendixB() {
        let tr = Trial(id: "t-000101", sessionId: "s-000017", profileId: "p1", targetId: "a", itemId: "W0001", customItemId: nil, itemText: "car, red",
                       soundId: "k", position: .initial, level: .words, promptMode: .listenAndCopy, modelPlayed: true, result: .correct,
                       completedBy: .adultScore, presentedAt: 1_801_669_330_000, completedAt: 1_801_669_330_000, tzOffsetMin: 0, gameId: "ladder")
        let s = Session(id: "s-000017", gameId: "ladder", themeId: "jungle", startedAt: 0, scored: true, scoringMode: .three, appVersion: "1.0.0", contentVersion: "x", players: ["p1"])
        let csv = String(Csv.trials(child: "Amira", trials: [tr], sessions: [s.id: s], appVersion: "1.0.0").dropFirst()).components(separatedBy: "\n")
        XCTAssertEqual(csv[0], "trial_id,session_id,child,date_local,time_local,timestamp_utc,game,target_sound,position,level,item,prompt_mode,model_played,repetition,retry,result,scored,players,app_version")
        XCTAssertEqual(csv[1], "t-000101,s-000017,Amira,2027-02-03,15:42:10,2027-02-03T15:42:10Z,Ladder Climb,k,initial,words,\"car, red\",listen_and_copy,yes,1,no,correct,yes,1,1.0.0")
        let sum = String(Csv.summary(child: "Amira", from: "2027-01-01", to: "2027-01-31", targets: [target("a", "k", .initial)], trials: [tr]).dropFirst()).components(separatedBy: "\n")
        XCTAssertEqual(sum[1], "Amira,2027-01-01,2027-01-31,k,initial,words,1,1,1,0,0,0,100.0,0.0,0.0,1,1")
    }

    func testNamesCanBeHidden() {
        var p = profile()
        p.nickname = "Amira Khan"
        XCTAssertEqual(displayName(p, .initials), "AK")
        XCTAssertTrue(displayName(p, .code).hasPrefix("C-"))
    }

    func testReportHasDisclaimer() {
        let html = ReportHtml.build(appName: "Speech Practice", child: "Amira", from: "2027-01-01", to: "2027-01-31", created: "2027-02-01",
                                    pack: pack, targets: [target("a", "k", .initial)], trials: [], sessions: [])
        XCTAssertTrue(html.contains(ReportHtml.disclaimer))
    }
}

final class GamesTests: XCTestCase {
    func testGAM02_ladderLandsOnTopOnTheLastRoll() {
        for steps in 2...50 {
            for seed in 0..<5 {
                var rng = Rng(seed: UInt64(seed))
                let plan = LadderPlan.create(steps, rng: &rng)
                XCTAssertEqual(plan.rolls.count, steps)
                XCTAssertTrue(plan.rolls.allSatisfy { (1...6).contains($0) })
                XCTAssertEqual(plan.path.last, plan.squares)
                XCTAssertTrue(plan.path.dropLast().allSatisfy { $0 < plan.squares }, "reached the top early: \(steps)")
                let before = [0] + plan.path.dropLast()
                XCTAssertLessThanOrEqual(zip(before, plan.rolls).filter { plan.slides[$0 + $1] != nil }.count, 1, "slides should be rare: \(steps)")
            }
        }
    }

    func testLadderSharedBoardHasOneWinner() {
        for turns in [[10, 10], [7, 7, 6], [5, 5, 5, 5], [3, 2]] {
            for seed in 0..<5 {
                for w in turns.indices {
                    var rng = Rng(seed: UInt64(seed))
                    let plans = LadderPlan.createShared(turns: turns, winner: w, rng: &rng)
                    XCTAssertEqual(plans.count, turns.count)
                    for (i, p) in plans.enumerated() {
                        XCTAssertEqual(p.squares, plans[w].squares)
                        XCTAssertEqual(p.rolls.count, turns[i])
                        if i == w { XCTAssertEqual(p.path.last, p.squares) } else { XCTAssertTrue(p.path.allSatisfy { $0 < p.squares }, "only the winner reaches the top") }
                        var pos = 0
                        for (d, q) in zip(p.rolls, p.path) {
                            let raw = pos + d
                            XCTAssertEqual(p.ladders[raw] ?? p.slides[raw] ?? p.presents[raw] ?? raw, q)
                            pos = q
                        }
                    }
                }
            }
        }
    }

    func testPairsTakesTwoCardsPerTurnAndRunsUntilTheGameEndsIt() {
        let a = profile()
        let engine = PracticeEngine(pack: pack)
        let seats = [Seat(profile: a, sequencer: engine.sequencer([target("a", "k", .initial)], ageBand: a.ageBand, custom: [], rng: Rng(seed: 1))),
                     Seat(profile: a, sequencer: engine.sequencer([target("a", "k", .initial)], ageBand: a.ageBand, custom: [], rng: Rng(seed: 2)), guest: true)]
        let session = Session(id: "s1", gameId: "pairs", themeId: "jungle", startedAt: 0, scored: false, scoringMode: .three,
                              appVersion: "1.0.0", contentVersion: pack.version, players: [a.id])
        var n = 0
        let r = SessionRunner(session: session, seats: seats, sink: MemorySink(), newId: { n += 1; return "t\(n)" })
        r.stepsPerTurn = 2
        r.openEnded = true
        var order: [Int] = []
        for _ in 0..<60 {
            order.append(r.seatIndex)
            _ = r.currentOrNext()
            if r.turnIsLogged { r.complete(.unscored, by: .childTap, modelPlayed: false, presentedAt: 0) } else { r.completeUnlogged() }
        }
        XCTAssertEqual(Array(order.prefix(8)), [0, 0, 1, 1, 0, 0, 1, 1])
        XCTAssertFalse(r.isFinished, "an open-ended game does not stop at the practice amount")
        r.finishNow()
        XCTAssertTrue(r.isFinished)
    }

    func testDigLayout() {
        XCTAssertEqual(DigLayout.beaches(10).map { [$0.rows, $0.cols] }, [[2, 5]])
        XCTAssertEqual(DigLayout.beaches(20).map { [$0.rows, $0.cols] }, [[4, 5]])
        XCTAssertEqual(DigLayout.beaches(30).map { [$0.rows, $0.cols] }, [[5, 6]])
        XCTAssertEqual(DigLayout.beaches(50).map { [$0.rows, $0.cols] }, [[5, 6], [4, 5]])
        XCTAssertEqual(RocketRules.rockets(20), 2)
    }

    func testRewardsForEffort() {
        let rules = RewardRules(pack: pack)
        var s = RewardState(profileId: "p1")
        let r1 = rules.applyGame(s, trialsCompleted: 20, finished: true, todayTrials: 20, dailyGoal: 60, today: "2027-01-01")
        XCTAssertEqual(r1.state.stars, 20)
        XCTAssertEqual(r1.state.stickers.count, 1)
        XCTAssertNil(r1.goalSticker)
        s = r1.state
        for _ in 0..<4 { s = rules.applyGame(s, trialsCompleted: 20, finished: true, todayTrials: 60, dailyGoal: 60, today: "2027-01-01").state }
        XCTAssertEqual(rules.worldsUnlocked(s), 2)
        XCTAssertEqual(s.goalDays.count, 1)
        let stickers = s.stickers.filter { !pack.goalStickers.contains($0) }
        XCTAssertEqual(stickers.count, Set(stickers).count)
        let quit = rules.applyGame(s, trialsCompleted: 7, finished: false, todayTrials: 0, dailyGoal: 60, today: "2027-01-02")
        XCTAssertEqual(quit.state.stars, s.stars + 7)
        XCTAssertNil(quit.sticker)
    }

    func testWordLengthTicks() {
        let engine = PracticeEngine(pack: pack)
        let t = target("t1", "k", .initial)
        let counts = engine.syllableCounts(t)
        XCTAssertEqual(engine.itemsFor(t, ageBand: nil).count, counts.values.reduce(0, +))
        XCTAssertEqual(engine.syllables(t, ageBand: .young), [1, 2])
        var long = t
        long.syllables = [3, 4]
        let items = engine.itemsFor(long, ageBand: .young)
        XCTAssertEqual(items.count, (counts[3] ?? 0) + (counts[4] ?? 0))
        XCTAssertTrue(items.allSatisfy { $0.syllables >= 3 })
        XCTAssertNil(engine.syllableCounts(target("m", "k", .medial))[1])
    }

    func testCarrierPhrasesMixAndRespectSounds() {
        let engine = PracticeEngine(pack: pack)
        var t = target("c", "t", .initial, .carrier)
        let stems = engine.carrierStems(t)
        XCTAssertFalse(stems.contains { $0.sounds.contains("t") || $0.sounds.contains("d") })
        XCTAssertTrue(stems.contains { $0.id == "thisismy" } && stems.contains { $0.id == "theres" } && stems.contains { $0.id == "ihave" })
        let seq = engine.sequencer([t], ageBand: nil, custom: [], rng: Rng(seed: 5))
        var seen = Set<String>()
        var last = ""
        for _ in 0..<200 {
            let item = seq.next()
            var opener = String(item.display.dropLast(item.word.count)).trimmingCharacters(in: .whitespaces)
            for art in [" a", " an", " some"] where opener.hasSuffix(art) { opener = String(opener.dropLast(art.count)); break }
            XCTAssertNotEqual(opener, last)
            last = opener
            seen.insert(opener)
            XCTAssertNotNil(item.stemIcon)
            XCTAssertNotEqual(pack.itemById[item.itemId!]!.plural, true)
        }
        XCTAssertGreaterThanOrEqual(seen.count, 4)
        t.carrierStemId = "icansee"
        let fixed = engine.sequencer([t], ageBand: nil, custom: [], rng: Rng(seed: 5))
        for _ in 0..<20 { XCTAssertTrue(fixed.next().display.hasPrefix("I can see ")) }
        XCTAssertFalse(engine.carrierStems(t, category: "body").contains { $0.id == "iwant" })
    }

    func testTwoWordPhrasesVary() {
        let engine = PracticeEngine(pack: pack)
        let t = target("w", "k", .initial, .twoWord)
        let mods = engine.modifiers(t)
        XCTAssertFalse(mods.contains { ["pink", "big", "green", "grey"].contains($0.text) })
        XCTAssertTrue(mods.contains { $0.after } && mods.contains { !$0.after })
        let seq = engine.sequencer([t], ageBand: nil, custom: [], rng: Rng(seed: 2))
        var last: String?
        var before = 0, after = 0
        for _ in 0..<100 {
            let item = seq.next()
            let mod: String
            if item.display.hasPrefix(item.word + " ") { after += 1; mod = String(item.display.dropFirst(item.word.count + 1)) }
            else { before += 1; mod = String(item.display.dropLast(item.word.count + 1)) }
            XCTAssertNotEqual(mod, last)
            last = mod
            XCTAssertNotNil(item.effect)
            let article = pack.itemById[item.itemId!]!.article
            XCTAssertTrue(article == "a" || article == "an")
        }
        XCTAssertTrue(before > 10 && after > 10)
    }

    func testHidingAWordMidGame() {
        let r = runner(profile(20), [target("a", "g", .final)], scored: false)
        let first = r.currentOrNext()
        XCTAssertTrue(r.hideCurrentItem())
        r.complete(.skipped, by: .adultScore, modelPlayed: false, presentedAt: 0)
        while !r.isFinished {
            XCTAssertNotEqual(r.currentOrNext().identity, first.identity)
            r.complete(.unscored, by: .childTap, modelPlayed: true, presentedAt: 0)
        }
    }

    func testStickerLimitsAndBook() {
        let rules = RewardRules(pack: pack)
        var s = RewardState(profileId: "p1")
        var won = 0
        for _ in 0..<5 {
            let r = rules.applyGame(s, trialsCompleted: 10, finished: true, todayTrials: 10, dailyGoal: 60, today: "2027-01-01")
            s = r.state
            if r.sticker != nil { won += 1 }
        }
        XCTAssertEqual(won, 3)
        XCTAssertNotNil(rules.applyGame(s, trialsCompleted: 10, finished: true, todayTrials: 10, dailyGoal: 60, today: "2027-01-02").sticker)
        XCTAssertEqual(StickerBook.tray(s), s.stickers)
        s.placements = [StickerPlacement(sticker: s.stickers[0], x: 0.5, y: 0.5, page: 0)]
        XCTAssertEqual(StickerBook.tray(s), Array(s.stickers.dropFirst()))
        XCTAssertEqual(StickerBook.pagesOpen(s), 1)
        s.placements = (0..<StickerBook.pageCapacity).map { _ in StickerPlacement(sticker: "x", x: 0.5, y: 0.5, page: 0) }
        XCTAssertEqual(StickerBook.pagesOpen(s), 2)
    }

    func testPinTriesShareTheWait() {
        var now: Int64 = 0
        let gate = AdultGate(rng: Rng(seed: 1), clock: { now })
        for _ in 0..<3 { XCTAssertFalse(gate.attempt(false)) }
        XCTAssertFalse(gate.attempt(true))
        XCTAssertGreaterThan(gate.secondsLocked, 0)
        now += 30_001
        XCTAssertTrue(gate.attempt(true))
    }

    func testGateLocksAfterThreeFailures() {
        var now: Int64 = 0
        let gate = AdultGate(rng: Rng(seed: 1), clock: { now })
        let q = gate.newQuestion()
        XCTAssertTrue(q.text.hasPrefix("Type the answer:"))
        XCTAssertNotEqual(gate.newQuestion(), q)
        for _ in 0..<3 { XCTAssertFalse(gate.check(q, "999")) }
        XCTAssertFalse(gate.check(q, "\(q.answer)"))
        now += 30_001
        XCTAssertTrue(gate.check(q, "\(q.answer)"))
    }

    func testPracticeDays() {
        let now: Int64 = 20_000 * 86_400_000 + 9 * 3_600_000
        func d(_ back: Int64) -> String { Dates.localDay(now - back * 86_400_000, 0) }
        let days: Set<String> = [d(1), d(2), d(3), d(5)]
        XCTAssertEqual(PracticeDays.inARow(days, nowMs: now, offsetMin: 0), 3)
        XCTAssertEqual(PracticeDays.inARow(days.union([d(0)]), nowMs: now, offsetMin: 0), 4)
        XCTAssertEqual(PracticeDays.inARow([d(2)], nowMs: now, offsetMin: 0), 0)
        XCTAssertEqual(PracticeDays.lastWeek(days, nowMs: now, offsetMin: 0), [false, true, false, true, true, true, false])
        XCTAssertEqual(PracticeDays.summary(days, nowMs: now, offsetMin: 0), "Practised on 4 of the last 7 days, 3 days in a row")
        XCTAssertEqual(PracticeDays.summary([], nowMs: now, offsetMin: 0), "No practice in the last 7 days")
    }

    func testHomeProgrammeCode() {
        let plan = HomeProgramme(
            targets: [ProgrammeTarget(soundId: "k", position: .initial, level: .words, mode: .listenAndCopy),
                      ProgrammeTarget(soundId: "s", position: .final, level: .twoWord, mode: .sayItYourself)],
            daysPerWeek: 4, trialsPerGame: 30, repetitions: 3, note: "5 minutes after tea.\n100% effort!")
        let code = plan.encode()
        XCTAssertTrue(code.hasPrefix("SP1-"))
        XCTAssertEqual(HomeProgramme.decode(code), plan)
        let cut = code.index(code.startIndex, offsetBy: 20)
        let messy = "Here is the plan: \(code[..<cut])\n \(code[cut...]) thanks"
        XCTAssertEqual(HomeProgramme.decode(messy), plan)
        XCTAssertNil(HomeProgramme.decode("hello"))
        XCTAssertNil(HomeProgramme.decode("SP1-!!!!."))
        // A fixed code, so both platforms are known to read the same thing.
        XCTAssertEqual(HomeProgramme(targets: [ProgrammeTarget(soundId: "k", position: .initial, level: .words, mode: .listenAndCopy)]).encode(),
                       "SP1-djEKZGF5cz01CndvcmRzPTIwCnJlcHM9MQp0PWsvaW5pdGlhbC93b3Jkcy9saXN0ZW5fYW5kX2NvcHk.")
    }

    func testEntitlements() {
        let trial = Entitlements(flags: FeatureFlags(enforceTrial: true), owned: [])
        XCTAssertFalse(trial.canAddProfile(existing: 1))
        XCTAssertFalse(trial.canPlay("pairs"))
        let full = Entitlements(flags: FeatureFlags(enforceTrial: true), owned: [Entitlement(type: "full", source: "store")])
        XCTAssertTrue(full.canAddProfile(existing: 3) && full.canPlay("pairs") && full.canTarget("th"))
        XCTAssertFalse(full.canAddProfile(existing: 4))
        XCTAssertEqual(full.plan, .family)
        let therapist = Entitlements(flags: FeatureFlags(enforceTrial: true), owned: [Entitlement(type: Plans.entitlementType(Plans.planFor(Plans.therapistProduct)), source: "store")])
        XCTAssertTrue(therapist.canAddProfile(existing: 100) && therapist.isTherapist)
        let lapsed = Entitlements(flags: FeatureFlags(enforceTrial: true), owned: [Entitlement(type: "family", source: "store", validUntil: 10)], clock: { 20 })
        XCTAssertEqual(lapsed.plan, .free)
        XCTAssertTrue(Entitlements(flags: FeatureFlags(), owned: []).isTherapist)
    }
}

final class DemoDataTests: XCTestCase {
    private func make(_ seed: UInt64) -> ([Target], DemoData.History) {
        var n = 0
        func id() -> String { n += 1; return "id\(n)" }
        let now: Int64 = 1_767_225_600_000 // 2026-01-01T00:00Z
        let targets = DemoData.targets(pack, profileId: "demo", startedAt: now - 40 * 86_400_000, newId: id)
        let h = DemoData.history(profileId: "demo", targets: targets, engine: PracticeEngine(pack: pack), ageBand: nil, nowMs: now, tzOffsetMin: 60,
                                 appVersion: "1.0.0", contentVersion: pack.version, newId: id, rng: Rng(seed: seed))
        return (targets, h)
    }

    func testDemoHistoryLooksLikeRealPractice() {
        let (targets, h) = make(7)
        XCTAssertEqual(targets.count, 2)
        XCTAssertTrue(targets.allSatisfy { $0.level == .words && $0.position == .initial })
        XCTAssertGreaterThanOrEqual(h.sessions.count, 15, "about four weeks of games")
        let sessionIds = Set(h.sessions.map(\.id)), targetIds = Set(targets.map(\.id))
        XCTAssertTrue(h.trials.allSatisfy { sessionIds.contains($0.sessionId) && targetIds.contains($0.targetId) })
        XCTAssertTrue(h.trials.allSatisfy { $0.localDay < "2026-01-01" })
        XCTAssertEqual(h.trials.count, Set(h.trials.map(\.id)).count)
        let scored = Set(h.sessions.filter(\.scored).map(\.id))
        XCTAssertFalse(scored.isEmpty)
        XCTAssertTrue(h.trials.filter { scored.contains($0.sessionId) }.allSatisfy { $0.result.isScored && $0.completedBy == .adultScore })
        XCTAssertTrue(h.trials.filter { !scored.contains($0.sessionId) }.allSatisfy { $0.result == .unscored })
    }

    func testDemoAccuracyImprovesOverTime() {
        let (_, h) = make(11)
        let scored = h.trials.filter { $0.result.isScored }.sorted { $0.completedAt < $1.completedAt }
        let half = scored.count / 2
        let early = Stats.counts(scored.prefix(half)).pctCorrect!
        let late = Stats.counts(scored.dropFirst(half)).pctCorrect!
        XCTAssertGreaterThan(late, early)
    }

    func testGroupPlayTakesTurnsAndGrownUpsAreNotLogged() {
        let a = profile(12)
        var b = a
        b.id = "p2"
        let engine = PracticeEngine(pack: pack)
        var tb = target("b", "s", .final)
        tb.profileId = "p2"
        let seqA = engine.sequencer([target("a", "k", .initial)], ageBand: nil, custom: [], rng: Rng(seed: 1))
        let seqB = engine.sequencer([tb], ageBand: nil, custom: [], rng: Rng(seed: 2))
        let session = Session(id: "s1", gameId: "ladder", themeId: "jungle", startedAt: 0, scored: false, scoringMode: .three,
                              appVersion: "1.0.0", contentVersion: pack.version, players: ["p1", "p2"])
        var n = 0
        let r = SessionRunner(session: session, seats: [Seat(profile: a, sequencer: seqA), Seat(profile: b, sequencer: seqB), Seat(profile: a, sequencer: seqA, guest: true)],
                              sink: MemorySink(), newId: { n += 1; return "t\(n)" })
        var order: [Int] = []
        while !r.isFinished {
            order.append(r.seatIndex)
            _ = r.currentOrNext()
            if !r.turnIsLogged { XCTAssertTrue(r.completeUnlogged()) } else { r.complete(.unscored, by: .childTap, modelPlayed: true, presentedAt: 0) }
        }
        // Twelve turns, shared in order between two children and a grown-up.
        XCTAssertEqual(order, (0..<12).map { $0 % 3 })
        XCTAssertEqual(r.stepsDone, r.steps)
        XCTAssertEqual(r.countedFor("p1"), 4)
        XCTAssertEqual(r.countedFor("p2"), 4)
        XCTAssertEqual(r.trials.count, 8)
        XCTAssertTrue(r.trials.filter { $0.profileId == "p2" }.allSatisfy { $0.soundId == "s" && $0.seat == 1 })
        // A shared board mixes both children's words, and a child saying another child's word is not logged.
        let r2 = SessionRunner(session: session, seats: [Seat(profile: a, sequencer: seqA), Seat(profile: b, sequencer: seqB)], sink: MemorySink(), newId: { n += 1; return "u\(n)" })
        let board = r2.drawBoard(4)
        XCTAssertEqual(board.map(\.targetId), ["a", "b", "a", "b"])
        r2.present(board[1])
        XCTAssertFalse(r2.turnIsLogged)
        XCTAssertTrue(r2.completeUnlogged())
        XCTAssertEqual(r2.seatIndex, 1)
        r2.present(board[1])
        XCTAssertTrue(r2.turnIsLogged)
    }

    func testVoiceGateOpensOnSpeechThenAPause() {
        let g = VoiceGate()
        func run(_ levels: [(Double, Int)]) -> Bool {
            var done = false
            for (db, n) in levels { for _ in 0..<n where g.feed(db, ms: 50) { done = true } }
            return done
        }
        // A quiet room, then a short bump: not a voice.
        XCTAssertFalse(run([(-55, 8), (-20, 2), (-55, 20)]))
        XCTAssertFalse(g.heard)
        // A word (about half a second), then a pause.
        XCTAssertFalse(run([(-22, 10)]))
        XCTAssertTrue(g.heard)
        XCTAssertTrue(run([(-55, 10)]))
        // A noisy room needs a louder voice, but a voice still opens it.
        g.reset()
        XCTAssertFalse(run([(-34, 8), (-30, 20)]))
        XCTAssertTrue(run([(-12, 8), (-34, 10)]))
    }

    func testVehiclesUnlockEveryTwoHundredWords() {
        XCTAssertEqual(VehicleRules.unlocked(199), 0)
        XCTAssertEqual(VehicleRules.unlocked(200), 1)
        XCTAssertEqual(VehicleRules.unlocked(2200), 11)
        XCTAssertEqual(VehicleRules.unlocked(9999), 11)
        XCTAssertEqual(VehicleRules.paintsUnlocked(2399), 0)
        XCTAssertEqual(VehicleRules.paintsUnlocked(2400), 1)
        XCTAssertEqual(VehicleRules.backgroundsUnlocked(2400), 0)
        XCTAssertEqual(VehicleRules.backgroundsUnlocked(2600), 1)
        XCTAssertEqual(VehicleRules.paintsUnlocked(2800), 2)
        XCTAssertEqual(VehicleRules.wordsToNext(150), 50)
        XCTAssertNil(VehicleRules.wordsToNext(2200 + 200 * 20))
    }

    func testNewMapLooksAtFiveNineAndThirteenHundredWords() {
        XCTAssertEqual(VehicleRules.mapLooks(499), [0])
        XCTAssertEqual(VehicleRules.mapLooks(500), [0, 5])
        XCTAssertEqual(VehicleRules.mapLooks(900), [0, 5, 6])
        XCTAssertEqual(VehicleRules.mapLooks(1300), [0, 5, 6, 7])
        XCTAssertEqual(VehicleRules.mapLooks(2600), [0, 5, 6, 7, 1])
        XCTAssertEqual(VehicleRules.mapLooks(99999), [0, 5, 6, 7, 1, 2, 3, 4])
        XCTAssertEqual(VehicleRules.wordsForLook(5), 500)
        XCTAssertEqual(VehicleRules.wordsForLook(7), 1300)
        XCTAssertEqual(VehicleRules.wordsForLook(1), 2600)
        XCTAssertEqual(VehicleRules.wordsToNext(450), 50) // the Autumn map comes before the next vehicle at 600
        XCTAssertEqual(VehicleRules.wordsToNext(500), 100)
    }

    func testCaterpillarAsksEveryTwentyParts() {
        XCTAssertEqual((1...200).filter { CaterpillarRules.asksAt($0) }, [20, 40, 60, 80, 100, 120, 140])
        XCTAssertEqual(CaterpillarRules.tailAt, 150)
    }

    func testSoundTowerClimbsTheLevels() {
        let engine = PracticeEngine(pack: pack)
        let t = target("t1", "k", .initial, .words)
        let cat = pack.items.first { $0.text == "cat" }!
        let base = PracticeItem(itemId: cat.id, customItemId: nil, targetId: t.id, soundId: "k", position: .initial, level: .words,
                                promptMode: .listenAndCopy, word: "cat", display: "cat", image: cat.image)
        var rng = Rng(seed: 1)
        let floors = TowerRules.floors(engine, pack, t, base, using: &rng)
        // Sound on its own (k has a sound card), word, two words, a phrase and a sentence.
        XCTAssertEqual(floors.map(\.level), [.isolation, .words, .twoWord, .carrier, .sentence])
        XCTAssertTrue(floors[0].isSoundCard)
        XCTAssertEqual(floors[1].display, "cat")
        XCTAssertTrue(floors[2].display.split(separator: " ").contains("cat") && floors[2].display != "cat")
        XCTAssertEqual(floors[4].display, cat.sentence)
        // The child's own level is saved under the target; the others are kept apart.
        XCTAssertEqual(floors[1].targetId, "t1")
        XCTAssertEqual(floors[2].targetId, "t1@two_word")
        XCTAssertEqual(TowerRules.levelOf(floors[2].targetId), .twoWord)
        XCTAssertNil(TowerRules.levelOf("t1"))
        XCTAssertNil(TowerRules.levelOf("listen:k:initial"))
        XCTAssertEqual(TowerRules.baseTargetId(floors[2].targetId), "t1")
        // A cluster has no "on its own" floor.
        let tr = target("t2", "rclusters", .initial)
        let train = pack.items.first { $0.text == "train" }!
        var trainBase = base
        trainBase.itemId = train.id; trainBase.targetId = "t2"; trainBase.soundId = "rclusters"; trainBase.word = "train"; trainBase.display = "train"
        XCTAssertEqual(TowerRules.floors(engine, pack, tr, trainBase, using: &rng).first?.level, .words)
        // The listening floor: the word's own sound and one other sound that is not in the word.
        for i in 0..<10 {
            var r = Rng(seed: UInt64(i))
            let step = TowerRules.listenStep(pack, t, base, using: &r)!
            XCTAssertEqual(step.item.targetId, "listen:k:initial")
            XCTAssertEqual(step.choices.count, 2)
            XCTAssertTrue(step.choices.contains("k"))
            XCTAssertTrue(step.choices.allSatisfy { $0 == "k" || !cat.sounds.contains($0) })
        }
        var r1 = Rng(seed: 1)
        XCTAssertEqual(TowerRules.listenStep(pack, t, base, using: &r1)!.choices.first { $0 != "k" }, "g") // k's partner sound
        var r2 = Rng(seed: 2)
        XCTAssertTrue(TowerRules.listenStep(pack, tr, trainBase, using: &r2)!.choices.allSatisfy { pack.soundById[$0]!.isCluster })
        // A target practised as a sound on its own climbs from the sound card through a word with the sound.
        let iso = target("t3", "k", .initial, .isolation)
        let card = PracticeItem(itemId: nil, customItemId: nil, targetId: "t3", soundId: "k", position: .initial, level: .isolation,
                                promptMode: .listenAndCopy, word: "Coughing", display: "k", image: "x", isSoundCard: true)
        var r3 = Rng(seed: 3)
        let word = TowerRules.baseWord(engine, iso, card, ageBand: nil, using: &r3)
        XCTAssertFalse(word.isSoundCard)
        XCTAssertTrue(pack.itemById[word.itemId!]!.targetSet.contains { $0.sound == "k" && $0.position == .initial })
        let isoFloors = TowerRules.floors(engine, pack, iso, word, using: &r3)
        XCTAssertEqual(isoFloors[0].targetId, "t3")
        XCTAssertEqual(isoFloors[1].targetId, "t3@words")
        XCTAssertEqual(TowerRules.baseWord(engine, t, base, ageBand: nil, using: &r3), base)
        // Opens at 500 words; it is a game like the others.
        XCTAssertFalse(TowerRules.unlocked(499))
        XCTAssertTrue(TowerRules.unlocked(500))
        XCTAssertEqual(Games.name("tower"), "Sound Tower")
        // The tower's other levels and its listening floor count as this child's own practice.
        let seq = engine.sequencer([t], ageBand: nil, custom: [])
        XCTAssertTrue(seq.owns("t1@sentence"))
        XCTAssertTrue(seq.owns("listen:k:initial"))
        XCTAssertFalse(seq.owns("listen:s:initial"))
        XCTAssertFalse(seq.owns("other@sentence"))
        // Other levels are reported apart from the target's own scores.
        let now: Int64 = 1_700_000_000_000
        func trial(_ id: String, _ targetId: String, _ level: Level, _ r: TrialResult) -> Trial {
            Trial(id: id, sessionId: "s", profileId: "p1", targetId: targetId, itemId: cat.id, customItemId: nil, itemText: "cat", soundId: "k",
                  position: .initial, level: level, promptMode: .listenAndCopy, modelPlayed: true, result: r, completedBy: .adultScore,
                  presentedAt: now, completedAt: now, tzOffsetMin: 0, gameId: "tower")
        }
        let trials = [trial("a", "t1", .words, .correct), trial("b", "t1@sentence", .sentence, .notYet), trial("c", "t1@sentence", .sentence, .correct)]
        let rows = Stats.otherLevels(trials)
        XCTAssertEqual(rows.count, 1)
        XCTAssertEqual(rows[0].level, .sentence)
        XCTAssertEqual(rows[0].counts.scored, 2)
        let html = ReportHtml.build(appName: "App", child: "Amira", from: "2023-11-14", to: "2023-11-14", created: "2023-11-14", pack: pack,
                                    targets: [t], trials: trials, sessions: [])
        XCTAssertTrue(html.contains("Sound Tower: other levels"))
    }

    func testSillySentencesUseRealSubjectsAndPlaces() {
        XCTAssertEqual(SillyRules.box(word: "cat", category: "animals", plural: false), SillyRules.who)
        XCTAssertEqual(SillyRules.box(word: "pirate", category: "fantasy", plural: false), SillyRules.who)
        XCTAssertNil(SillyRules.box(word: "hug", category: "people", plural: false))
        XCTAssertNil(SillyRules.box(word: "Thursday", category: "school", plural: false))
        XCTAssertEqual(SillyRules.box(word: "witches", category: "fantasy", plural: true), SillyRules.what)
        XCTAssertEqual(SillyRules.box(word: "castle", category: "places", plural: false), SillyRules.wherePlace)
        XCTAssertEqual(SillyRules.box(word: "kitchen", category: "home", plural: false), SillyRules.wherePlace)
        XCTAssertEqual(SillyRules.box(word: "statue", category: "places", plural: false), SillyRules.what)
        XCTAssertEqual(SillyRules.describe("an apple", "big"), "a big apple")
        XCTAssertEqual(SillyRules.describe("a sock", "orange"), "an orange sock")
        XCTAssertEqual(SillyRules.describe("next to the castle", "tiny"), "next to the tiny castle")
        XCTAssertEqual(SillyRules.describe("grandma", "shiny"), "shiny grandma")
        XCTAssertEqual(SillyRules.sentence(["the cat", "is hugging", "a sock", "on the moon"], describing: "pink", at: 2), "The cat is hugging a pink sock on the moon.")
        XCTAssertEqual(SillyRules.sentence(["the cat", "is hugging", nil, nil], describing: nil, at: 2), "The cat is hugging.")
    }

    func testListeningPlanAndChoices() {
        let plan = ListeningPlan(sounds: ["k", "t", "s", "sh"], places: ["alone", "initial"], choices: 3, save: true)
        XCTAssertEqual(ListeningPlan.decode(plan.encode()), plan)
        XCTAssertFalse(ListeningPlan.decode(nil).ready)
        XCTAssertFalse(ListeningPlan(sounds: ["k"]).ready)
        let targets = ListeningRules.targets(plan, profileId: "p", now: 0)
        XCTAssertEqual(targets.count, 8)
        XCTAssertEqual(targets.first?.level, .isolation)
        XCTAssertEqual(targets.first?.excludedSounds, ["t", "s", "sh"])
        XCTAssertTrue(ListeningRules.isListening(targets[0].id))
        // The choices come in a new order each time, so the right one is not always in the same place.
        var rng = Rng(seed: 5)
        var firsts = Set<String>()
        for _ in 0..<40 {
            let shown = ListeningRules.options(plan, correct: "s", using: &rng)
            XCTAssertEqual(shown.count, 3)
            XCTAssertTrue(shown.contains("s"))
            XCTAssertEqual(Set(shown).count, 3)
            firsts.insert(shown[0])
        }
        XCTAssertGreaterThanOrEqual(firsts.count, 3)
        XCTAssertEqual(Set(ListeningRules.options(ListeningPlan(sounds: ["k", "t"], choices: 5), correct: "t", using: &rng)), ["k", "t"])
    }

    func testListeningSoundsComeInARandomOrder() {
        let plan = ListeningPlan(sounds: ["k", "t"], places: ["initial"], choices: 2, save: true)
        let seq = PracticeEngine(pack: pack).sequencer(ListeningRules.targets(plan, profileId: "p", now: 0), ageBand: nil, custom: [], rng: Rng(seed: 7))
        XCTAssertTrue(seq.randomOrder)
        let order = (0..<60).map { _ in seq.next().soundId }
        // Not simply taking turns, never more than three the same in a row, and both sounds come up.
        XCTAssertTrue(zip(order, order.dropFirst()).contains { $0 == $1 })
        XCTAssertFalse((0..<(order.count - 3)).contains { i in Set(order[i..<(i + 4)]).count == 1 })
        XCTAssertEqual(Set(order), ["k", "t"])
        // Talking targets keep taking turns as before.
        XCTAssertFalse(PracticeEngine(pack: pack).sequencer([target("a", "k", .initial), target("b", "t", .initial)], ageBand: nil, custom: []).randomOrder)
    }

    func testListeningWithAdultScoring() {
        let plan = ListeningPlan(sounds: ["k", "t"], places: ["initial"], choices: 2, save: false)
        let sink = MemorySink()
        let p = profile(10)
        let seq = PracticeEngine(pack: pack).sequencer(ListeningRules.targets(plan, profileId: "p1", now: 0), ageBand: nil, custom: [], rng: Rng(seed: 3))
        let session = Session(id: "s1", gameId: "balloon", themeId: "t", startedAt: 0, scored: true, scoringMode: .three, appVersion: "1", contentVersion: "1", players: ["p1"])
        var n = 0
        let r = SessionRunner(session: session, seats: [Seat(profile: p, sequencer: seq)], sink: sink, newId: { n += 1; return "t\(n)" })
        _ = r.currentOrNext()
        // The grown-up's "With help" is saved even though the plan does not save automatic answers, and it can be changed.
        XCTAssertTrue(r.completeListening(result: .withHelp, by: .adultScore, save: true, presentedAt: 0))
        XCTAssertEqual(sink.all.count, 1)
        XCTAssertEqual(sink.all[0].result, .withHelp)
        XCTAssertTrue(ListeningRules.isListening(sink.all[0].targetId))
        XCTAssertNotNil(r.lastScored)
        _ = r.undoLast(.correct)
        XCTAssertEqual(sink.all[0].result, .correct)
    }
}
