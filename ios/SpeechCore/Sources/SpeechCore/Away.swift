import Foundation

/// Practice away from the screen (Update Brief 4, 2.2): word hunts by room, routine cards with sentences for the grown-up
/// to say, a fridge sheet to print, and "Log it" afterwards. Everything is built from the child's own word list, using the
/// rooms and routines in content/away_activities.json. Kept in step with android/core/Away.kt.
///
/// Logged practice is stored as trials with the source "away from screen" and the game `gameId`. They count towards the
/// daily goal, vehicles and stars, and show as "Away from the screen" in reports, kept apart from in-app practice accuracy.
public enum AwayFromScreen {
    public static let gameId = "away"
    public static let name = "Away from the screen"
    public static let huntSize = 5
    public static let minHunt = 2
    public static let routineWords = 4
    public static let fridgeMax = 12
    public static let maxLogWords = 200
    public static let places = ["{word}", "{a word}", "{A word}"]
    public static let days = ["M", "T", "W", "T", "F", "S", "S"]

    /// Targets these activities use: the child's current talking targets with words (not single sounds or listening).
    public static func usableTargets(_ targets: [Target]) -> [Target] {
        targets.filter { $0.active && $0.status == .active && $0.level != .isolation && !ListeningRules.isListening($0.id) }
    }

    /// “k”, voiced “th”, s-clusters (sp, st, sn…): the sound as the grown-up reads it.
    public static func soundName(_ pack: ContentPack, _ soundId: String) -> String {
        guard let label = pack.soundById[soundId]?.label else { return soundId }
        let head = label.range(of: " as in ").map { String(label[..<$0.lowerBound]) } ?? label
        return head.trimmingCharacters(in: .whitespaces)
    }

    public struct WordHunt: Equatable {
        public let target: Target
        public let room: AwayRoom
        public let ideas: [PackItem]
        public var count: Int { min(huntSize, ideas.count) }
        public init(target: Target, room: AwayRoom, ideas: [PackItem]) { self.target = target; self.room = room; self.ideas = ideas }
    }

    /// "Find 5 things in the kitchen that start with “k”."
    public static func huntText(_ pack: ContentPack, _ h: WordHunt) -> String {
        // Whole sentences go through AdultText so a translator can reorder them; the sound stays as written.
        let one = h.count == 1
        let template: String
        switch h.target.position {
        case .initial: template = one ? "Find {count} thing in the {room} that start with {sound}." : "Find {count} things in the {room} that start with {sound}."
        case .medial: template = one ? "Find {count} thing in the {room} that have {sound} in the middle." : "Find {count} things in the {room} that have {sound} in the middle."
        case .final: template = one ? "Find {count} thing in the {room} that end with {sound}." : "Find {count} things in the {room} that end with {sound}."
        }
        return AdultText.f(template, [("count", h.count), ("room", AdultText.t(h.room.name)), ("sound", soundName(pack, h.target.soundId))])
    }

    /// One hunt for each target and room with at least `minHunt` of the child's words to find.
    public static func wordHunts<R: RandomNumberGenerator>(_ pack: ContentPack, _ targets: [Target], words: (Target) -> [PackItem], using random: inout R) -> [WordHunt] {
        guard let rooms = pack.away?.rooms else { return [] }
        var out: [WordHunt] = []
        for t in usableTargets(targets) {
            let pool = words(t)
            for r in rooms {
                let ideas = Array(pool.filter(r.match.matches).shuffled(using: &random).prefix(huntSize))
                if ideas.count >= minHunt { out.append(WordHunt(target: t, room: r, ideas: ideas)) }
            }
        }
        return out
    }

    public struct RoutineCard: Equatable {
        public let routine: AwayRoutine
        public let words: [PackItem]
        public let sentences: [String]
    }

    /// A card for each routine: up to `routineWords` of the child's words, those that suit the routine first, and its
    /// sentences each said with a different word.
    public static func routineCards<R: RandomNumberGenerator>(_ pack: ContentPack, _ targets: [Target], words: (Target) -> [PackItem], using random: inout R) -> [RoutineCard] {
        guard let routines = pack.away?.routines else { return [] }
        var seen = Set<String>()
        let pool = usableTargets(targets).flatMap(words).filter { seen.insert($0.id).inserted }
        if pool.isEmpty { return [] }
        return routines.map { r in
            let fit = pool.filter(r.match.matches).shuffled(using: &random)
            let fitIds = Set(fit.map(\.id))
            let rest = pool.filter { !fitIds.contains($0.id) }.shuffled(using: &random)
            let chosen = Array((fit + rest).prefix(routineWords))
            return RoutineCard(routine: r, words: chosen, sentences: r.sentences.enumerated().map { say($0.element, chosen[$0.offset % chosen.count]) })
        }
    }

    /// A sentence with the word in it: {word} → cake, {a word} → a cake (an apple, some peas), {A word} → A cake.
    public static func say(_ template: String, _ item: PackItem) -> String {
        let a = ["a", "an", "some"].contains(item.article) ? "\(item.article) \(item.text)" : item.text
        let capital = a.prefix(1).uppercased() + a.dropFirst()
        return template.replacingOccurrences(of: "{A word}", with: capital).replacingOccurrences(of: "{a word}", with: a)
            .replacingOccurrences(of: "{word}", with: item.text)
    }

    /// This week's words for the fridge sheet: taken in turn from each target, at most `fridgeMax`, no repeats.
    public static func fridgeWords<R: RandomNumberGenerator>(_ targets: [Target], words: (Target) -> [PackItem], using random: inout R) -> [PackItem] {
        let lists = usableTargets(targets).map { words($0).shuffled(using: &random) }
        var out: [PackItem] = []
        var ids = Set<String>()
        var i = 0
        while out.count < fridgeMax && lists.contains(where: { i < $0.count }) {
            for l in lists where i < l.count && out.count < fridgeMax {
                if ids.insert(l[i].id).inserted { out.append(l[i]) }
            }
            i += 1
        }
        return out
    }

    /// The A4 fridge sheet: each word with its picture and a tick box for each day. `colour` false gives the black and
    /// white sheet, with outline pictures to colour in (`picture` supplies a data: URL for each word, or nil).
    public static func fridgeHtml(appName: String, child: String, pack: ContentPack, targets: [Target], words: [PackItem], colour: Bool,
                                  weekOf: String, picture: (PackItem) -> String?) -> String {
        let accent = colour ? "#157A52" : "#000"
        var sb = """
        <!doctype html><html><head><meta charset="utf-8"><style>
        @page { size: A4; margin: 10mm; }
        body { font-family: -apple-system, Roboto, Helvetica, Arial, sans-serif; font-size: 12pt; color: #000; margin: 0; }
        h1 { font-size: 24pt; margin: 0 0 2pt; color: \(accent); } .meta { margin: 0 0 8pt; font-size: 11pt; }
        table.grid { width: 100%; border-collapse: separate; border-spacing: 4mm; table-layout: fixed; }
        td.cell { border: \(colour ? "2px solid \(accent)" : "1.5px solid #000"); border-radius: 10pt; padding: 3mm; text-align: center; vertical-align: top; page-break-inside: avoid; }
        td.cell img { width: 26mm; height: 26mm; object-fit: contain; } .emoji { font-size: 48pt; height: 26mm; line-height: 26mm; \(colour ? "" : "filter: grayscale(1);") }
        .word { font-size: 15pt; font-weight: bold; margin: 1.5mm 0; }
        .days { width: 100%; border-collapse: collapse; } .days td { text-align: center; font-size: 8.5pt; padding: 0; }
        .box { display: inline-block; width: 6mm; height: 6mm; border: 1.2px solid #000; border-radius: 1.5mm; margin-top: 1mm; }
        .foot { font-size: 9pt; margin-top: 4mm; border-top: 1px solid #000; padding-top: 2mm; }
        </style></head><body>
        """
        sb += "<h1>\(h(child))'s words this week</h1>"
        sb += "<p class=meta>Week starting \(h(SetupText.date(weekOf))) · \(h(usableTargets(targets).map { ReportHtml.targetLabel(pack, $0) }.joined(separator: "; ")))</p>"
        sb += "<p class=meta>Say each word together. Tick a box on each day you practise it.\(colour ? "" : " Then colour in the pictures!")</p>"
        let cols = words.count <= 4 ? 2 : 3
        sb += "<table class=grid>"
        var start = 0
        while start < words.count {
            let row = words[start..<min(start + cols, words.count)]
            sb += "<tr>"
            for w in row {
                sb += "<td class=cell>"
                if let src = picture(w) { sb += "<img src=\"\(h(src))\" alt=\"\">" } else { sb += "<div class=emoji>\(h(w.image.hasPrefix("img:") ? "" : w.image))</div>" }
                sb += "<div class=word>\(h(w.text))</div><table class=days><tr>"
                for d in days { sb += "<td>\(d)<br><span class=box></span></td>" }
                sb += "</tr></table></td>"
            }
            for _ in 0..<(cols - row.count) { sb += "<td></td>" }
            sb += "</tr>"
            start += cols
        }
        sb += "</table><div class=foot>\(h(appName)) · Practice sheet. This is a practice tool, not an assessment.</div></body></html>"
        return sb
    }

    /// What the grown-up enters after an activity: words practised, and how many were Correct, With help and Not yet.
    public struct Log: Equatable {
        public var words: Int
        public var correct: Int
        public var withHelp: Int
        public var notYet: Int
        public init(words: Int, correct: Int = 0, withHelp: Int = 0, notYet: Int = 0) {
            self.words = words; self.correct = correct; self.withHelp = withHelp; self.notYet = notYet
        }
        public var scored: Int { correct + withHelp + notYet }
        public var valid: Bool { (1...maxLogWords).contains(words) && correct >= 0 && withHelp >= 0 && notYet >= 0 && scored <= words }
    }

    /// The session a log is saved under, so reports can show each activity once.
    public static func session(id: String, profileId: String, now: Int64, log: Log, scoring: ScoringMode, appVersion: String, contentVersion: String) -> Session {
        Session(id: id, gameId: gameId, themeId: gameId, startedAt: now, endedAt: now, endReason: "finished", scored: log.scored > 0, scoringMode: scoring,
                appVersion: appVersion, contentVersion: contentVersion, players: [profileId])
    }

    /// One trial per word practised: the totals entered first (Correct, With help, Not yet), the rest unscored.
    public static func trials(_ log: Log, activity: String, target: Target, sessionId: String, now: Int64, tzOffsetMin: Int, newId: () -> String) -> [Trial] {
        guard log.valid else { return [] }
        let results: [TrialResult] = Array(repeating: .correct, count: log.correct) + Array(repeating: .withHelp, count: log.withHelp)
            + Array(repeating: .notYet, count: log.notYet) + Array(repeating: .unscored, count: log.words - log.scored)
        return results.enumerated().map { i, r in
            Trial(id: newId(), sessionId: sessionId, profileId: target.profileId, targetId: target.id, itemId: nil, customItemId: nil, itemText: activity,
                  soundId: target.soundId, position: target.position, level: target.level, promptMode: target.promptMode, modelPlayed: false,
                  result: r, completedBy: .adultScore, presentedAt: now + Int64(i), completedAt: now + Int64(i), tzOffsetMin: tzOffsetMin,
                  gameId: gameId, source: .awayFromScreen)
        }
    }

    /// One logged activity, for reports and the Progress page.
    public struct Logged: Equatable {
        public let day: String
        public let activity: String
        public let targetId: String
        public let soundId: String
        public let position: Position
        public let level: Level
        public let counts: Stats.Counts
    }

    /// Logged activities, newest first. Only away from the screen trials are used.
    public static func logs(_ trials: [Trial]) -> [Logged] {
        let groups = Dictionary(grouping: trials.filter { $0.source == .awayFromScreen }, by: { $0.sessionId })
        return groups.values.map { ts -> (Logged, Int64) in
            let f = ts.min { $0.completedAt < $1.completedAt }!
            return (Logged(day: f.localDay, activity: f.itemText, targetId: f.targetId, soundId: f.soundId, position: f.position, level: f.level,
                           counts: Stats.counts(ts)), f.completedAt)
        }.sorted { $0.1 > $1.1 }.map(\.0)
    }

    static func h(_ s: String) -> String { ReportHtml.h(s) }
}

/// Turns a coloured picture into black outlines on white for the colour-in fridge sheet: a light blur, then the strongest
/// edge in any colour channel (Sobel), shaded so lines stay smooth. Pixels are 0xAARRGGBB. Kept in step with Away.kt.
public enum Outline {
    private static let low = 40.0
    private static let high = 120.0

    public static func trace(_ argb: [UInt32], width w: Int, height h: Int) -> [UInt32] {
        precondition(argb.count == w * h && w > 0 && h > 0)
        // Over white, then a 3×3 blur, channel by channel.
        var ch = [[Double]](repeating: [Double](repeating: 0, count: w * h), count: 3)
        for i in 0..<argb.count {
            let p = argb[i]
            let a = Double((p >> 24) & 0xFF) / 255
            for c in 0..<3 { ch[c][i] = Double((p >> UInt32(16 - 8 * c)) & 0xFF) * a + 255 * (1 - a) }
        }
        func at(_ src: [Double], _ x: Int, _ y: Int) -> Double { src[min(max(y, 0), h - 1) * w + min(max(x, 0), w - 1)] }
        var blur = [[Double]](repeating: [Double](repeating: 0, count: w * h), count: 3)
        for c in 0..<3 {
            for i in 0..<(w * h) {
                let x = i % w, y = i / w
                var s = 0.0
                for dy in -1...1 { for dx in -1...1 { s += at(ch[c], x + dx, y + dy) } }
                blur[c][i] = s / 9
            }
        }
        var out = [UInt32](repeating: 0, count: w * h)
        for i in 0..<(w * h) {
            let x = i % w, y = i / w
            var g = 0.0
            for c in 0..<3 {
                let b = blur[c]
                let gx = (at(b, x + 1, y - 1) + 2 * at(b, x + 1, y) + at(b, x + 1, y + 1)) - (at(b, x - 1, y - 1) + 2 * at(b, x - 1, y) + at(b, x - 1, y + 1))
                let gy = (at(b, x - 1, y + 1) + 2 * at(b, x, y + 1) + at(b, x + 1, y + 1)) - (at(b, x - 1, y - 1) + 2 * at(b, x, y - 1) + at(b, x + 1, y - 1))
                g = max(g, (gx * gx + gy * gy).squareRoot())
            }
            let v = UInt32(min(max(255 - (g - low) * 255 / (high - low), 0), 255))
            out[i] = 0xFF00_0000 | (v << 16) | (v << 8) | v
        }
        return out
    }
}
