import Foundation

/// Group impact report (Update Brief 4, 3.1): practice for a group of children over a date range, for SENCos, head teachers
/// and EHCP or annual review paperwork. A one-page summary, then a row per child; PDF and CSV. It describes practice in the
/// app: it is not an assessment and never says whether a child has a difficulty.
public enum ImpactReport {
    /// The most one game counts for in practice minutes, so a game left open doesn't count as practice.
    public static let sessionCapMs: Int64 = 60 * 60_000

    /// Scored sessions compared at each end for the change in accuracy: the first 3 and the last 3.
    public static let sessionsCompared = 3

    /// A date range (local days, both included) with a plain name.
    public struct Period: Equatable, Sendable {
        public let name: String
        public let fromDay: String
        public let toDay: String
        public init(name: String, fromDay: String, toDay: String) { self.name = name; self.fromDay = fromDay; self.toDay = toDay }
    }

    /// School terms in England, kept simple because half-terms and Easter move: autumn 1 Sep to 31 Dec, spring 1 Jan to
    /// 31 Mar, summer 1 Apr to 31 Aug. "This term" runs from the start of the term to today.
    public static func thisTerm(_ today: String) -> Period { Period(name: "This term", fromDay: termOf(today).0, toDay: today) }

    /// The whole term before this one.
    public static func lastTerm(_ today: String) -> Period {
        let (s, e) = termOf(Dates.addDays(termOf(today).0, -1))
        return Period(name: "Last term", fromDay: s, toDay: e)
    }

    /// The school year so far: from 1 September to today.
    public static func schoolYear(_ today: String) -> Period {
        let y = Int(today.prefix(4)) ?? 2000
        let m = Int(today.dropFirst(5).prefix(2)) ?? 1
        return Period(name: "This school year", fromDay: "\(m >= 9 ? y : y - 1)-09-01", toDay: today)
    }

    private static func termOf(_ day: String) -> (String, String) {
        let y = String(day.prefix(4))
        switch Int(day.dropFirst(5).prefix(2)) ?? 1 {
        case 9...12: return ("\(y)-09-01", "\(y)-12-31")
        case 1...3: return ("\(y)-01-01", "\(y)-03-31")
        default: return ("\(y)-04-01", "\(y)-08-31")
        }
    }

    /// A sound marked as achieved, and the local day it was marked.
    public struct Achieved: Equatable, Sendable {
        public let label: String
        public let day: String
        public init(label: String, day: String) { self.label = label; self.day = day }
    }

    /// One child's records: practice trials from games, practice logged away from the screen, new words checks.
    public struct Child {
        public let name: String
        public let trials: [Trial]
        public let away: [Trial]
        public let checks: [NewWordsCheckResult]
        public let achieved: [Achieved]
        public init(name: String, trials: [Trial], away: [Trial] = [], checks: [NewWordsCheckResult] = [], achieved: [Achieved] = []) {
            self.name = name; self.trials = trials; self.away = away; self.checks = checks; self.achieved = achieved
        }
    }

    /// One child's line in the report. Percentages are exact; they are rounded when shown.
    public struct Row: Equatable {
        public let name: String
        public let sessions: Int
        public let minutes: Int
        public let words: Int
        public let awayWords: Int
        public let scoredSessions: Int
        /// Scored sessions in each of the two groups compared (up to 3; fewer when there are under 6). 0 = no figure.
        public let compared: Int
        public let accuracyStart: Double?
        public let accuracyEnd: Double?
        public let checkStart: Double?
        public let checkEnd: Double?
        public let achieved: [String]
        /// Change in % Correct, in percentage points, or nil without enough scored sessions.
        public var change: Double? {
            guard let s = accuracyStart, let e = accuracyEnd else { return nil }
            return e - s
        }
    }

    public struct Report {
        public let group: String
        public let period: Period
        public let rows: [Row]
        public var children: Int { rows.count }
        public var minutes: Int { rows.reduce(0) { $0 + $1.minutes } }
        public var words: Int { rows.reduce(0) { $0 + $1.words } }
        public var awayWords: Int { rows.reduce(0) { $0 + $1.awayWords } }
        public var sessions: Int { rows.reduce(0) { $0 + $1.sessions } }
        public var achieved: Int { rows.reduce(0) { $0 + $1.achieved.count } }
        public var withChange: Int { rows.filter { $0.change != nil }.count }
        public var averageChange: Double? { ImpactReport.average(rows.compactMap(\.change)) }
        /// Children with a first and a latest new words check to compare.
        public var withChecks: Int { rows.filter { $0.checkStart != nil && $0.checkEnd != nil }.count }
        public var averageCheckStart: Double? { ImpactReport.average(rows.filter { $0.checkEnd != nil }.compactMap(\.checkStart)) }
        public var averageCheckEnd: Double? { ImpactReport.average(rows.filter { $0.checkStart != nil }.compactMap(\.checkEnd)) }
    }

    static func average(_ v: [Double]) -> Double? { v.isEmpty ? nil : v.reduce(0, +) / Double(v.count) }

    public static func build(group: String, period: Period, children: [Child]) -> Report {
        Report(group: group, period: period, rows: children.map { row($0, period: period) })
    }

    public static func row(_ c: Child, period: Period) -> Row {
        func inRange(_ day: String) -> Bool { day >= period.fromDay && day <= period.toDay }
        let trials = c.trials.filter { inRange($0.localDay) }
        let away = c.away.filter { inRange($0.localDay) }
        let acc = accuracy(trials)
        let chk = checks(c.checks.filter { inRange($0.localDay) })
        return Row(name: c.name, sessions: Stats.sessions(trials), minutes: minutes(trials), words: trials.count, awayWords: away.count,
                   scoredSessions: acc.scoredSessions, compared: acc.compared, accuracyStart: acc.start, accuracyEnd: acc.end,
                   checkStart: chk.start, checkEnd: chk.end, achieved: c.achieved.filter { inRange($0.day) }.map(\.label))
    }

    /// Like Kotlin's roundToLong: halves round up.
    private static func roundLong(_ v: Double) -> Int64 { Int64((v + 0.5).rounded(.down)) }

    /// Minutes spent on practice words: for each game, from the first word shown to the last word finished (at most an hour).
    public static func minutes(_ trials: [Trial]) -> Int {
        let ms = Dictionary(grouping: trials, by: \.sessionId).values.reduce(Int64(0)) { sum, g in
            let span = (g.map(\.completedAt).max() ?? 0) - (g.map(\.presentedAt).min() ?? 0)
            return sum + min(max(span, 0), sessionCapMs)
        }
        return Int(roundLong(Double(ms) / 60_000))
    }

    public struct Accuracy: Equatable {
        public let scoredSessions: Int
        public let compared: Int
        public let start: Double?
        public let end: Double?
    }

    /// % Correct over the first 3 scored sessions and over the last 3 (With help and Not yet are not correct). With fewer
    /// than 6 scored sessions each end uses half of them, so the two never overlap; with fewer than 2 there is no figure.
    public static func accuracy(_ trials: [Trial]) -> Accuracy {
        let sessions = Dictionary(grouping: trials, by: \.sessionId).values
            .filter { g in g.contains { $0.result.isScored } }
            .sorted { ($0.map(\.completedAt).min() ?? 0) < ($1.map(\.completedAt).min() ?? 0) }
        let k = min(sessionsCompared, sessions.count / 2)
        if k == 0 { return Accuracy(scoredSessions: sessions.count, compared: 0, start: nil, end: nil) }
        let start = Stats.counts(sessions.prefix(k).flatMap { $0 }).pctCorrect
        let end = Stats.counts(sessions.suffix(k).flatMap { $0 }).pctCorrect
        return Accuracy(scoredSessions: sessions.count, compared: k, start: start, end: end)
    }

    /// New words check % Correct at the start and at the end of the period. For sounds checked more than once: their first
    /// checks against their latest checks, pooled. When no sound was checked twice there is only a start figure.
    public static func checks(_ checks: [NewWordsCheckResult]) -> (start: Double?, end: Double?) {
        var order: [String] = []
        var byTarget: [String: [NewWordsCheck.Run]] = [:]
        for r in NewWordsCheck.runs(checks) {
            if byTarget[r.targetId] == nil { order.append(r.targetId) }
            byTarget[r.targetId, default: []].append(r)
        }
        let groups = order.compactMap { byTarget[$0] }
        if groups.isEmpty { return (nil, nil) }
        func pooled(_ runs: [NewWordsCheck.Run]) -> Double? {
            Stats.pct(runs.reduce(0) { $0 + $1.counts.correct }, runs.reduce(0) { $0 + $1.counts.scored })
        }
        let twice = groups.filter { $0.count >= 2 }
        if twice.isEmpty { return (pooled(groups.map { $0[0] }), nil) }
        return (pooled(twice.map { $0[0] }), pooled(twice.map { $0[$0.count - 1] }))
    }

    /// "+12", "−5" or "0": a change in percentage points, whole numbers.
    public static func points(_ change: Double?) -> String {
        guard let change else { return "–" }
        let n = roundLong(change)
        if n > 0 { return "+\(n)" }
        if n < 0 { return "\u{2212}\(-n)" }
        return "0"
    }

    /// "45% → 62%", "45% when there is no end figure, or "–".
    public static func fromTo(_ start: Double?, _ end: Double?) -> String {
        guard let start else { return "–" }
        guard let end else { return Stats.whole(start) }
        return "\(Stats.whole(start)) \u{2192} \(Stats.whole(end))"
    }

    static func thousands(_ n: Int) -> String {
        let digits = String(abs(n))
        var out = ""
        for (i, ch) in digits.enumerated() {
            if i > 0 && (digits.count - i) % 3 == 0 { out.append(",") }
            out.append(ch)
        }
        return (n < 0 ? "-" : "") + out
    }

    private static func perChild(_ total: Int, _ children: Int) -> String {
        if children == 0 { return "0" }
        let v = Double(total) / Double(children)
        return v >= 10 ? String(roundLong(v)) : Stats.roundHalfUp(v, places: 1)
    }

    /// The summary lines, in order, for the PDF and the screen.
    public static func summary(_ r: Report) -> [(String, String)] {
        var out: [(String, String)] = []
        out.append(("Children", "\(r.children)"))
        out.append(("Practice time in the app", "\(thousands(r.minutes)) minutes (\(perChild(r.minutes, r.children)) per child on average)"))
        out.append(("Words practised", thousands(r.words) + " in the app" + (r.awayWords > 0 ? ", plus \(thousands(r.awayWords)) away from the screen" : "")))
        out.append(("Practice sessions", "\(thousands(r.sessions)) (\(perChild(r.sessions, r.children)) per child on average)"))
        if let c = r.averageChange {
            out.append(("Change in practice accuracy", "\(points(c)) percentage points on average, from the first to the last 3 scored sessions (\(r.withChange) of \(r.children) children had enough scored sessions)"))
        } else {
            out.append(("Change in practice accuracy", "Not enough scored sessions to compare yet"))
        }
        if r.withChecks > 0 {
            out.append(("New words check", "\(Stats.whole(r.averageCheckStart)) correct at the first check, \(Stats.whole(r.averageCheckEnd)) at the latest, on average (\(r.withChecks) of \(r.children) children checked more than once)"))
        } else {
            out.append(("New words check", "No child had a new words check more than once in these dates"))
        }
        out.append(("Sounds marked as achieved", "\(r.achieved)"))
        return out
    }

    public static let about = "Practice accuracy is the share of words marked Correct by an adult in scored sessions; With help and Not yet "
        + "are not counted as correct. The new words check uses words with the target sound that the child has not practised in the "
        + "app, and is kept separate from practice accuracy. Practice time counts the time spent on practice words in the app's games "
        + "(up to an hour for any one game); practice away from the screen is counted in words only. This report describes practice "
        + "with the app. It is not an assessment and does not identify or diagnose any difficulty."

    private static func h(_ s: String) -> String {
        s.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;").replacingOccurrences(of: "\"", with: "&quot;")
    }

    /// The PDF: a one-page summary, then one row per child.
    public static func html(_ r: Report, appName: String, createdDay: String) -> String {
        var s = """
            <!doctype html><html><head><meta charset="utf-8"><style>
            @page { margin: 16mm 14mm 20mm 14mm; }
            body { font-family: -apple-system, Roboto, Helvetica, Arial, sans-serif; font-size: 11pt; color: #000; }
            h1 { font-size: 18pt; margin: 0 0 4pt; } h2 { font-size: 13pt; margin: 16pt 0 6pt; border-bottom: 1px solid #000; }
            table { border-collapse: collapse; width: 100%; } th, td { border: 1px solid #444; padding: 4pt 5pt; text-align: left; font-size: 10.5pt; vertical-align: top; }
            th { background: #eee; } .meta { margin: 2pt 0; } .sum th { width: 34%; } .about { font-size: 10pt; margin-top: 10pt; }
            .rows { page-break-before: always; } .foot { position: fixed; bottom: 0; left: 0; right: 0; font-size: 9.5pt; border-top: 1px solid #000; padding-top: 3pt; }
            </style></head><body>
            """
        s += "<h1>\(h(appName)): group impact report</h1>"
        s += "<p class=meta><b>Group:</b> \(h(r.group))</p>"
        s += "<p class=meta><b>Dates:</b> \(SetupText.date(r.period.fromDay)) to \(SetupText.date(r.period.toDay)) (\(h(r.period.name.lowercased()))) &nbsp; <b>Created:</b> \(SetupText.date(createdDay))</p>"
        s += "<h2>Summary</h2><table class=sum>"
        for (k, v) in summary(r) { s += "<tr><th>\(h(k))</th><td>\(h(v))</td></tr>" }
        s += "</table><p class=about>\(h(about))</p>"
        s += "<div class=rows><h2>Each child</h2><table><tr><th>Child</th><th>Sessions</th><th>Minutes</th><th>Words</th>"
        s += "<th>Practice accuracy (first → last scored sessions)</th><th>Change</th><th>New words check (first → latest)</th><th>Sounds achieved</th></tr>"
        for row in r.rows {
            let words = thousands(row.words) + (row.awayWords > 0 ? " + \(thousands(row.awayWords)) away" : "")
            let acc = row.compared == 0 ? "Not enough scored sessions" : fromTo(row.accuracyStart, row.accuracyEnd) + " (\(row.compared) each)"
            let achieved = row.achieved.isEmpty ? "–" : row.achieved.joined(separator: "; ")
            s += "<tr><td>\(h(row.name))</td><td>\(row.sessions)</td><td>\(row.minutes)</td><td>\(words)</td><td>\(h(acc))</td><td>\(points(row.change))</td>"
            s += "<td>\(h(fromTo(row.checkStart, row.checkEnd)))</td><td>\(h(achieved))</td></tr>"
        }
        s += "</table><p class=about>Change is in percentage points. \"3 each\" means the first 3 and the last 3 scored sessions were compared; with fewer than 6 scored sessions, half of them at each end.</p></div>"
        s += "<div class=foot>\(h(ReportHtml.disclaimer))</div></body></html>"
        return s
    }

    /// The spreadsheet: one row per child, then a row for the whole group. Percentages to one decimal place.
    public static func csv(_ r: Report) -> String {
        var s = Csv.bom + "group,from_date,to_date,child,sessions,practice_minutes,words_in_app,words_away,scored_sessions,sessions_compared,"
        s += "accuracy_start_pct,accuracy_end_pct,accuracy_change_points,check_start_pct,check_end_pct,sounds_achieved\n"
        let lead = "\(Csv.esc(r.group)),\(r.period.fromDay),\(r.period.toDay)"
        for row in r.rows {
            s += "\(lead),\(Csv.esc(row.name)),\(row.sessions),\(row.minutes),\(row.words),\(row.awayWords),\(row.scoredSessions),\(row.compared),"
            s += "\(Stats.oneDp(row.accuracyStart)),\(Stats.oneDp(row.accuracyEnd)),\(Stats.oneDp(row.change)),\(Stats.oneDp(row.checkStart)),\(Stats.oneDp(row.checkEnd)),"
            s += "\(Csv.esc(row.achieved.joined(separator: "; ")))\n"
        }
        s += "\(lead),All \(r.children) children,\(r.sessions),\(r.minutes),\(r.words),\(r.awayWords),\(r.rows.reduce(0) { $0 + $1.scoredSessions }),,"
        s += ",,\(Stats.oneDp(r.averageChange)),\(Stats.oneDp(r.averageCheckStart)),\(Stats.oneDp(r.averageCheckEnd)),\(r.achieved)\n"
        return s
    }
}
