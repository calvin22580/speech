import UIKit
import XCTest

/// Play-through on the iPhone simulator, the same test as tools/playthrough_android.py on Android. The smoke test opens
/// every screen; this one plays every game to the end. Each game (and the listening, scored and playing-together modes)
/// opens with the demo child ("-smoke <screen>" in debug builds), then the test plays like a child who taps whatever
/// they can: the word card's button ("I said it!", "Pop!"...) when a word is up, then something in the game made for
/// tapping, then anything else, and the box in What's in the box? last because it can be shaken forever. It reads the
/// screen from the accessibility tree each time and taps a random spot inside the button, so games with one big
/// tappable area get hit in different places. It never taps Pause, Home, Finish now or the grown-ups' buttons.
///
/// A game passes when the reward screen ("Again" and "Home") appears. It is "stuck" if that hasn't happened after 400
/// taps or ten minutes, which is how "the game never ends" bugs show up. Run by tools/playthrough_ios.sh, which passes
/// the games in PLAY_GAMES and a folder in PLAY_OUT for the report and a screenshot of where each game ended. Stuck
/// games are a report; the test fails only if the app crashes.
final class PlaythroughTests: XCTestCase {

    static let allGames = ["game-ladder", "game-balloon", "game-monster", "game-dig", "game-rocket", "game-pairs", "game-hide",
                           "game-caterpillar", "game-sentences", "game-tower", "game-busy", "game-box", "game-describe",
                           "listen", "listen-pairs", "listen-scored", "scored", "together"]
    static let maxTaps = 400
    static let maxSeconds: TimeInterval = 600
    /// Never tapped. "The secret picture" in Describe and find only sends the describer back to peek again.
    static let never = "^(pause|how to play|home|finish now|grown-?ups?.*|back|settings|play again|again|the secret picture)$"
    /// Tapped first when on screen: the word card's button, the grown-up's "Correct" in a scored game, and Easy in Pairs.
    static let wordCard = "(i said it|pop!|feed!|dig!|look!|got it|keep playing|next|ready|let's go|start|done|ok\\b|^correct$|^easy\\b|^peek$)"
    /// Then something in the game made for tapping. (On the iPhone "Tap to catch it" is a hint, which the test can't
    /// read, so the names are used.)
    static let inGame = "(something is hiding|balloon)"
    /// Only when there is nothing else: the box can be shaken forever without the game moving on.
    static let last = "^a box with something inside$"

    struct Target { let name: String; let frame: CGRect }

    @MainActor
    func testPlayEveryGame() throws {
        continueAfterFailure = true
        let env = ProcessInfo.processInfo.environment
        let games = env["PLAY_GAMES"].map { $0.split(separator: " ").map(String.init) } ?? Self.allGames
        let out = env["PLAY_OUT"]
        if let out { try? FileManager.default.createDirectory(atPath: out, withIntermediateDirectories: true) }
        var rng = SplitMix(seed: 8)
        var rows: [String] = []
        var crashes: [String] = []
        for game in games {
            let t0 = Date()
            let (result, taps, note) = play(game, rng: &rng)
            let secs = Int(Date().timeIntervalSince(t0))
            if let out { try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: "\(out)/play-\(game).png")) }
            let first = note.split(separator: "\n", maxSplits: 1).first.map(String.init) ?? ""
            print("\(result.padding(toLength: 9, withPad: " ", startingAt: 0)) \(game) (\(taps) taps, \(secs) s) \(first)")
            if result == "stuck" { print(note.split(separator: "\n").dropFirst().joined(separator: "\n")) }
            if result == "crashed" { crashes.append(game) }
            rows.append("| \(game) | \(result) | \(taps) | \(secs) s | \(first) |")
        }
        XCUIApplication().terminate()

        let done = rows.filter { $0.contains("| finished |") }.count
        let report = (["# iPhone play-through (\(done) of \(rows.count) reached the reward screen)", "",
                       "| Game | Result | Taps | Time | Note |", "|---|---|---|---|---|"] + rows + [""]).joined(separator: "\n")
        print("=====PLAY-BEGIN\n\(report)\n=====PLAY-END")
        if let out { try? report.write(toFile: "\(out)/playthrough-report.md", atomically: true, encoding: .utf8) }
        for game in crashes { XCTFail("Play-through: the app crashed in \(game)") }
    }

    /// Plays one game. Returns "finished", "stuck" or "crashed", the number of taps, and a note for a stuck game.
    @MainActor
    func play(_ game: String, rng: inout SplitMix) -> (String, Int, String) {
        let app = XCUIApplication()
        app.launchArguments = ["-smoke", game]
        app.launch()
        Thread.sleep(forTimeInterval: 3)   // the smoke screen opens a moment after launch
        let start = Date()
        var taps = 0
        var lastTapped = "nothing"
        var tally: [String: Int] = [:]
        var seen: [Target] = []
        while taps < Self.maxTaps && Date().timeIntervalSince(start) < Self.maxSeconds {
            guard app.state == .runningForeground else { return ("crashed", taps, "the app stopped") }
            var pick: Target?
            if let root = try? app.snapshot() {
                var labels = Set<String>()
                var targets: [Target] = []
                Self.collect(root, screen: root.frame, labels: &labels, targets: &targets)
                if labels.contains("Again") && labels.contains("Home") { return ("finished", taps, "") }
                let items = targets.filter { !Self.matches($0.name, Self.never) }
                let word = items.filter { Self.matches($0.name, Self.wordCard) }
                let inGame = items.filter { Self.matches($0.name, Self.inGame) }
                let rest = items.filter { !Self.matches($0.name, Self.last) }
                let tier = !word.isEmpty ? word : !inGame.isEmpty ? inGame : !rest.isEmpty ? rest : items
                pick = tier.isEmpty ? nil : tier[Int(rng.next() % UInt64(tier.count))]
                seen = items
            }
            let point: CGPoint
            if let pick {
                let f = pick.frame.insetBy(dx: min(2, pick.frame.width / 4), dy: min(2, pick.frame.height / 4))
                point = CGPoint(x: f.minX + CGFloat(rng.unit()) * f.width, y: f.minY + CGFloat(rng.unit()) * f.height)
                lastTapped = pick.name.isEmpty ? "(no name)" : pick.name
                tally[lastTapped, default: 0] += 1
            } else {
                // Nothing readable: a permission alert may be in the way, otherwise tap somewhere in the middle.
                dismissAlerts()
                let size = app.frame.size
                point = CGPoint(x: size.width * CGFloat(0.17 + 0.66 * rng.unit()), y: size.height * CGFloat(0.25 + 0.5 * rng.unit()))
                lastTapped = "somewhere in the game"
            }
            app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: point.x, dy: point.y)).tap()
            taps += 1
            Thread.sleep(forTimeInterval: 0.6)
        }
        // What the test tapped most, and what it could tap at the end, so a stuck game can be understood from the log.
        let most = tally.sorted { $0.value > $1.value }.prefix(8).map { "\($0.key) x\($0.value)" }.joined(separator: ", ")
        let could = seen.map { "\($0.name.isEmpty ? "(no name)" : $0.name) \(Self.box($0.frame))" }.joined(separator: "; ")
        return ("stuck", taps, "last tapped: \(lastTapped)\n  tapped most: \(most)\n  could tap at the end: \(could.isEmpty ? "nothing" : could)")
    }

    /// Every label on screen, and every enabled button that is at least partly on screen (the part on screen).
    static func collect(_ node: XCUIElementSnapshot, screen: CGRect, labels: inout Set<String>, targets: inout [Target]) {
        if !node.label.isEmpty { labels.insert(node.label) }
        if node.elementType == .button && node.isEnabled {
            let f = node.frame.intersection(screen)
            if !f.isNull && f.width >= 4 && f.height >= 4 { targets.append(Target(name: node.label, frame: f)) }
        }
        for child in node.children { collect(child, screen: screen, labels: &labels, targets: &targets) }
    }

    static func matches(_ text: String, _ pattern: String) -> Bool {
        text.range(of: pattern, options: [.regularExpression, .caseInsensitive]) != nil
    }

    static func box(_ f: CGRect) -> String { "(\(Int(f.minX)), \(Int(f.minY)), \(Int(f.maxX)), \(Int(f.maxY)))" }

    /// A system alert (for example the microphone) would block the game: allow it.
    @MainActor
    func dismissAlerts() {
        let alert = XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.firstMatch
        guard alert.exists else { return }
        for name in ["Allow", "OK", "Allow While Using App"] where alert.buttons[name].exists {
            alert.buttons[name].tap()
            return
        }
    }
}

/// A small random number generator with a fixed seed, so a run can be repeated.
struct SplitMix: RandomNumberGenerator {
    var state: UInt64
    init(seed: UInt64) { state = seed }
    mutating func next() -> UInt64 {
        state &+= 0x9E37_79B9_7F4A_7C15
        var z = state
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        return z ^ (z >> 31)
    }
    /// A number from 0 up to (not including) 1.
    mutating func unit() -> Double { Double(next() >> 11) / Double(1 << 53) }
}
