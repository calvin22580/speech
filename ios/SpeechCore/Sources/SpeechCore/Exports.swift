import Foundation

// CSV exports (EXP-03, Appendix B) and the HTML used for the PDF report (EXP-01, Appendix B.3).

public enum Games {
    public static let ids = ["ladder", "balloon", "monster", "dig", "rocket", "pairs", "hide", "caterpillar", "sentences", "busy", "box", "describe", "tower"]
    public static let names: [String: String] = [
        "ladder": "Ladder Climb", "balloon": "Balloon Pop", "monster": "Feed the Monster",
        "dig": "Treasure Dig", "rocket": "Rocket Builder", "pairs": "Pairs",
        "hide": "Hide and Seek", "caterpillar": "Caterpillar", "sentences": "Silly Sentences",
        // Talking games (Update Brief 4, 2.7)
        "busy": "Busy Picture", "box": "What's in the Box?", "describe": "Describe and Find",
        "tower": "Sound Tower",
    ]
    public static func name(_ id: String) -> String { names[id] ?? (id == AwayFromScreen.gameId ? AwayFromScreen.name : id) }
}

/// EXP-07: replace a nickname with initials or a code for sharing outside the family or school.
public enum NameMode: CaseIterable { case nickname, initials, code }

public func displayName(_ profile: Profile, _ mode: NameMode) -> String {
    switch mode {
    case .nickname:
        return profile.nickname
    case .initials:
        return profile.nickname.split(whereSeparator: { $0.isWhitespace }).compactMap { $0.first.map { String($0).uppercased() } }.joined()
    case .code:
        return "C-" + String(profile.id.filter { $0.isLetter || $0.isNumber }.prefix(6)).uppercased()
    }
}

public enum Csv {
    static let bom = "\u{FEFF}" // helps Excel open UTF-8 correctly

    public static func esc(_ v: String) -> String {
        v.contains(where: { $0 == "," || $0 == "\"" || $0 == "\n" || $0 == "\r" || $0 == "\r\n" })
            ? "\"" + v.replacingOccurrences(of: "\"", with: "\"\"") + "\"" : v
    }

    private static func row(_ v: [Any?]) -> String { v.map { esc($0.map { "\($0)" } ?? "") }.joined(separator: ",") }
    private static func yn(_ b: Bool) -> String { b ? "yes" : "no" }

    /// B.1 trial-level file. Custom items' text is exported; their pictures and recordings never are.
    public static func trials(child: String, trials: [Trial], sessions: [String: Session], appVersion: String) -> String {
        var out = bom
        out += "trial_id,session_id,child,date_local,time_local,timestamp_utc,game,target_sound,position,level,item,prompt_mode,model_played,repetition,retry,result,scored,players,app_version\n"
        for t in trials.sorted(by: { $0.completedAt < $1.completedAt }) {
            let s = sessions[t.sessionId]
            out += row([
                t.id, t.sessionId, child, t.localDay, Dates.localTime(t.completedAt, t.tzOffsetMin), Dates.isoUtc(t.completedAt),
                Games.name(t.gameId), t.soundId, t.position.rawValue, t.level.rawValue, t.itemText, t.promptMode.rawValue,
                yn(t.modelPlayed), t.repetitionIndex, yn(t.isRetry), t.result.rawValue, yn(s?.scored ?? t.result.isScored),
                s?.players.count ?? 1, s?.appVersion ?? appVersion,
            ]) + "\n"
        }
        return out
    }

    /// B.2 summary file: one row per child and target for the chosen dates.
    public static func summary(child: String, from: String, to: String, targets: [Target], trials: [Trial]) -> String {
        var out = bom
        out += "child,date_from,date_to,target_sound,position,level,trials_total,trials_scored,correct,with_help,not_yet,skipped,pct_correct,pct_with_help,pct_not_yet,sessions,practice_days\n"
        let byTarget = Dictionary(grouping: trials, by: { $0.targetId })
        for tg in targets {
            guard let t = byTarget[tg.id] else { continue }
            let c = Stats.counts(t)
            out += row([
                child, from, to, tg.soundId, tg.position.rawValue, tg.level.rawValue, c.total, c.scored, c.correct, c.withHelp,
                c.notYet, c.skipped, Stats.oneDp(c.pctCorrect), Stats.oneDp(c.pctWithHelp), Stats.oneDp(c.pctNotYet),
                Stats.sessions(t), Stats.practiceDays(t),
            ]) + "\n"
        }
        return out
    }

    /// The child's own checks (Update Brief 4, 2.3), one row per word they checked. A file of its own, so the practice files
    /// above stay as they were. agreed is yes or no when the grown-up scored Correct or Not yet, and blank otherwise.
    public static func selfChecks(child: String, trials: [Trial]) -> String {
        var out = bom
        out += "trial_id,session_id,child,date_local,time_local,timestamp_utc,game,target_sound,position,level,item,child_check,adult_result,agreed\n"
        for t in trials.filter({ $0.selfCheck != .none }).sorted(by: { $0.completedAt < $1.completedAt }) {
            out += row([
                t.id, t.sessionId, child, t.localDay, Dates.localTime(t.completedAt, t.tzOffsetMin), Dates.isoUtc(t.completedAt),
                Games.name(t.gameId), t.soundId, t.position.rawValue, t.level.rawValue, t.itemText, t.selfCheck.rawValue, t.result.rawValue,
                ChildSelfCheck.agrees(t).map { yn($0) },
            ]) + "\n"
        }
        return out
    }

    /// New words check results, one row per word. A file of its own, so the practice files above stay as they were.
    public static func newWordsChecks(child: String, checks: [NewWordsCheckResult]) -> String {
        var out = bom
        out += "check_id,child,date_local,time_local,timestamp_utc,target_sound,position,word,result\n"
        for c in checks.sorted(by: { $0.completedAt < $1.completedAt }) {
            out += row([
                c.id, child, c.localDay, Dates.localTime(c.completedAt, c.tzOffsetMin), Dates.isoUtc(c.completedAt),
                c.soundId, c.position.rawValue, c.word, c.result.rawValue,
            ]) + "\n"
        }
        return out
    }
}

/// Builds the printable report as HTML; each platform turns it into a PDF or sends it to print.
public enum ReportHtml {
    public static let disclaimer = "Results are adult judgements recorded during practice. This is not an assessment."

    /// `therapistQrSvg` and `therapistCode`: an optional QR code (and the same code as text) carrying a summary of the
    /// period for the therapist to scan with the app (Update Brief 4, 1.1). Left out unless the adult switches it on.
    public struct Options {
        public var wordHighlights = true
        public var sessionNotes = true
        public var therapistQrSvg: String?
        public var therapistCode: String?
        public init(wordHighlights: Bool = true, sessionNotes: Bool = true, therapistQrSvg: String? = nil, therapistCode: String? = nil) {
            self.wordHighlights = wordHighlights; self.sessionNotes = sessionNotes; self.therapistQrSvg = therapistQrSvg; self.therapistCode = therapistCode
        }
    }

    static func h(_ s: String) -> String {
        s.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;").replacingOccurrences(of: "\"", with: "&quot;")
    }

    public static func targetLabel(_ pack: ContentPack, _ t: Target) -> String {
        let s = pack.soundById[t.soundId]
        let pos = (s?.isCluster ?? false) ? "" : ", \(t.position.rawValue)"
        return "\(s?.label ?? t.soundId) /\(s?.ipa ?? t.soundId)/\(pos), \(levelName(t.level))"
    }

    /// A sound and where it is, without the level ("“k” as in car /k/, initial").
    public static func soundPlace(_ pack: ContentPack, _ soundId: String, _ position: Position) -> String {
        let s = pack.soundById[soundId]
        let pos = (s?.isCluster ?? false) ? "" : ", \(position.rawValue)"
        return "\(s?.label ?? soundId) /\(s?.ipa ?? soundId)/\(pos)"
    }

    public static func levelName(_ l: Level) -> String {
        switch l {
        case .isolation: return "sound on its own"
        case .words: return "single words"
        case .twoWord: return "two-word phrases"
        case .carrier: return "carrier phrases"
        case .sentence: return "sentences"
        }
    }

    public static func build(appName: String, child: String, from: String, to: String, created: String, pack: ContentPack,
                             targets: [Target], trials: [Trial], sessions: [Session], options: Options = Options(),
                             checks: [NewWordsCheckResult] = [], away: [Trial] = []) -> String {
        let byTarget = Dictionary(grouping: trials, by: { $0.targetId })
        let checkRuns = NewWordsCheck.runs(checks)
        let shown = targets.filter { byTarget[$0.id] != nil || $0.active }
        var sb = """
        <!doctype html><html><head><meta charset="utf-8"><style>
        @page { margin: 16mm 14mm 20mm 14mm; }
        body { font-family: -apple-system, Roboto, Helvetica, Arial, sans-serif; font-size: 11pt; color: #000; }
        h1 { font-size: 18pt; margin: 0 0 4pt; } h2 { font-size: 13pt; margin: 16pt 0 6pt; border-bottom: 1px solid #000; }
        table { border-collapse: collapse; width: 100%; } th, td { border: 1px solid #444; padding: 3pt 5pt; text-align: left; font-size: 11pt; }
        th { background: #eee; } .meta { margin: 2pt 0; } .chart { page-break-inside: avoid; margin-bottom: 10pt; }
        .note { margin: 4pt 0; } .foot { position: fixed; bottom: 0; left: 0; right: 0; font-size: 9.5pt; border-top: 1px solid #000; padding-top: 3pt; }
        </style></head><body>
        """
        sb += "<h1>\(h(appName)): practice report</h1>"
        sb += "<p class=meta><b>Child:</b> \(h(child))</p>"
        sb += "<p class=meta><b>Dates:</b> \(from) to \(to) &nbsp; <b>Created:</b> \(created)</p>"
        let active = targets.filter { $0.active }.map { targetLabel(pack, $0) }.joined(separator: "; ")
        sb += "<p class=meta><b>Active targets:</b> \(h(active.isEmpty ? "none" : active))</p>"

        sb += "<h2>Summary</h2><table><tr><th>Target</th><th>Trials</th><th>Scored</th><th>% Correct</th><th>% With help</th><th>% Not yet</th><th>Sessions</th><th>Practice days</th></tr>"
        for tg in shown {
            let t = byTarget[tg.id] ?? []
            let c = Stats.counts(t)
            sb += "<tr><td>\(h(targetLabel(pack, tg)))</td><td>\(c.total)</td><td>\(c.scored)</td><td>\(Stats.whole(c.pctCorrect))</td><td>\(Stats.whole(c.pctWithHelp))</td><td>\(Stats.whole(c.pctNotYet))</td><td>\(Stats.sessions(t))</td><td>\(Stats.practiceDays(t))</td></tr>"
        }
        sb += "</table><p style='font-size:10pt'>Percentages use scored trials only (Correct + With help + Not yet). Skipped and unscored trials count towards practice but not accuracy.</p>"

        sb += "<h2>Accuracy over time</h2>"
        for tg in shown {
            let series = Stats.series(byTarget[tg.id] ?? [], bySession: true)
            sb += "<div class=chart><p><b>\(h(targetLabel(pack, tg)))</b></p>"
            let checkPoints = NewWordsCheck.chartPoints(series.map { $0.label }, checkRuns.filter { $0.targetId == tg.id })
            sb += series.isEmpty ? "<p>No scored sessions in this period.</p>" : lineChart(series, checks: checkPoints)
            sb += "</div>"
        }

        if !checkRuns.isEmpty {
            sb += "<h2>New words check</h2><table><tr><th>Date</th><th>Target</th><th>Words</th><th>Correct</th><th>With help</th><th>Not yet</th><th>% Correct</th></tr>"
            let targetById = Dictionary(targets.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
            for r in checkRuns {
                let first = r.words[0]
                let label = targetById[r.targetId].map { targetLabel(pack, $0) } ?? "\(pack.soundById[first.soundId]?.label ?? first.soundId), \(first.position.rawValue)"
                sb += "<tr><td>\(r.day)</td><td>\(h(label))</td><td>\(r.counts.scored)</td><td>\(r.counts.correct)</td><td>\(r.counts.withHelp)</td><td>\(r.counts.notYet)</td><td>\(Stats.whole(r.counts.pctCorrect))</td></tr>"
            }
            sb += "</table><p style='font-size:10pt'>The new words check uses words with the target sound that the child has not practised in the app, scored by an adult. These results are kept separate from practice accuracy and are not included in any figure above.</p>"
        }

        let awayLogs = AwayFromScreen.logs(away)
        if !awayLogs.isEmpty {
            sb += "<h2>Practice away from the screen</h2><table><tr><th>Date</th><th>Target</th><th>Activity</th><th>Words</th><th>Correct</th><th>With help</th><th>Not yet</th></tr>"
            let targetById = Dictionary(targets.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
            for l in awayLogs {
                let label = targetById[l.targetId].map { targetLabel(pack, $0) } ?? "\(pack.soundById[l.soundId]?.label ?? l.soundId), \(l.position.rawValue)"
                sb += "<tr><td>\(l.day)</td><td>\(h(label))</td><td>\(h(l.activity))</td><td>\(l.counts.total)</td><td>\(l.counts.correct)</td><td>\(l.counts.withHelp)</td><td>\(l.counts.notYet)</td></tr>"
            }
            sb += "</table><p style='font-size:10pt'>Activities done away from the screen and logged by the adult afterwards. They count towards practice and rewards, and are kept separate from the in-app practice figures above.</p>"
        }

        if ChildSelfCheck.any(trials) {
            sb += "<h2>Child's own check</h2>"
            let rows = shown.compactMap { tg in ChildSelfCheck.agreement(byTarget[tg.id] ?? []).map { (tg, $0) } }
            if rows.isEmpty {
                sb += "<p>No words were checked by both the child and the adult in this period.</p>"
            } else {
                sb += "<table><tr><th>Target</th><th>Words checked by both</th><th>Child agreed with adult</th></tr>"
                for (tg, a) in rows { sb += "<tr><td>\(h(targetLabel(pack, tg)))</td><td>\(a.compared)</td><td>\(Stats.whole(a.pct))</td></tr>" }
                sb += "</table>"
            }
            sb += "<p style='font-size:10pt'>\(h(ChildSelfCheck.note))</p>"
        }

        sb += "<h2>Practice volume (trials per week)</h2>"
        let weeks = Stats.volumeByWeek(trials)
        if weeks.isEmpty {
            sb += "<p>No practice in this period.</p>"
        } else {
            sb += "<table><tr><th>Week starting</th><th>Unscored</th><th>Scored</th><th>Total</th></tr>"
            for w in weeks { sb += "<tr><td>\(w.day)</td><td>\(w.independent)</td><td>\(w.scored)</td><td>\(w.total)</td></tr>" }
            sb += "</table>"
        }

        let heard = Stats.listening(trials)
        if !heard.isEmpty {
            // "With help" only appears when a grown-up scored listening games.
            let helped = heard.contains { $0.counts.withHelp > 0 }
            sb += "<h2>Listening games</h2><table><tr><th>Sound</th><th>Where</th><th>Heard</th><th>% Right first time</th>\(helped ? "<th>% With help</th>" : "")<th>% Needed another listen</th></tr>"
            for r in heard {
                let help = helped ? "<td>\(Stats.whole(r.counts.pctWithHelp))</td>" : ""
                sb += "<tr><td>\(h(pack.soundById[r.soundId]?.label ?? r.soundId))</td><td>\(ListeningRules.placeName(r.place))</td><td>\(r.counts.scored)</td><td>\(Stats.whole(r.counts.pctCorrect))</td>\(help)<td>\(Stats.whole(r.counts.pctNotYet))</td></tr>"
            }
            sb += "</table><p style='font-size:10pt'>In a listening game the app says a word or a sound and the child taps the sound they heard. These results are separate from the talking targets above.</p>"
        }

        let climbed = Stats.otherLevels(trials)
        if !climbed.isEmpty {
            sb += "<h2>Sound Tower: other levels</h2><table><tr><th>Sound</th><th>Level</th><th>Scored</th><th>% Correct</th><th>% With help</th><th>% Not yet</th></tr>"
            for r in climbed {
                sb += "<tr><td>\(h(soundPlace(pack, r.soundId, r.position)))</td><td>\(levelName(r.level))</td><td>\(r.counts.scored)</td><td>\(Stats.whole(r.counts.pctCorrect))</td><td>\(Stats.whole(r.counts.pctWithHelp))</td><td>\(Stats.whole(r.counts.pctNotYet))</td></tr>"
            }
            sb += "</table><p style='font-size:10pt'>Sound Tower climbs each word from the sound on its own up to a sentence. Practice at the target's own level is in the table above; the other levels are shown here and never change the target's own scores.</p>"
        }

        if options.wordHighlights {
            let words = Stats.wordLevel(trials).prefix(5)
            if !words.isEmpty {
                sb += "<h2>Word highlights (lowest % Correct, 3+ scored trials)</h2><table><tr><th>Item</th><th>Scored</th><th>% Correct</th><th>% With help</th><th>% Not yet</th></tr>"
                for w in words {
                    sb += "<tr><td>\(h(w.item))</td><td>\(w.counts.scored)</td><td>\(Stats.whole(w.counts.pctCorrect))</td><td>\(Stats.whole(w.counts.pctWithHelp))</td><td>\(Stats.whole(w.counts.pctNotYet))</td></tr>"
                }
                sb += "</table>"
            }
        }
        if options.sessionNotes {
            let notes = sessions.filter { !$0.note.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }.sorted { $0.startedAt > $1.startedAt }
            if !notes.isEmpty {
                sb += "<h2>Session notes</h2>"
                for s in notes { sb += "<p class=note><b>\(Dates.localDay(s.startedAt, 0)) · \(h(Games.name(s.gameId))):</b> \(h(s.note))</p>" }
            }
        }
        if let svg = options.therapistQrSvg {
            sb += "<div style='page-break-inside: avoid'><h2>For the therapist</h2><table style='width:auto'><tr><td style='border:none;padding:0 10pt 0 0'>\(svg)</td>"
            sb += "<td style='border:none;vertical-align:top'>Scan this QR code with the app (Settings, For therapists and teachers, Scan or type a summary) to see this period's figures on screen: words practised, accuracy and new words check results. It holds no name."
            if let code = options.therapistCode { sb += "<p style='font-family:monospace;font-size:9pt;word-break:break-all'>\(h(code))</p>" }
            sb += "</td></tr></table></div>"
        }
        sb += "<div class=foot>\(disclaimer)</div></body></html>"
        return sb
    }

    private static func num(_ d: Double) -> String { String(format: "%.1f", d) }

    /// Black-and-white friendly: % Correct solid line with circles, % With help dashed with squares (EXP-02).
    public static func lineChart(_ points: [Stats.Point], checks: [(Double, Double)] = []) -> String {
        let w = 640.0, hgt = 200.0, left = 40.0, bottom = 30.0, top = 10.0, right = 10.0
        let pw = w - left - right, ph = hgt - top - bottom
        func xAt(_ i: Double) -> Double { left + (points.count == 1 ? pw / 2 : i * pw / Double(points.count - 1)) }
        func x(_ i: Int) -> Double { xAt(Double(i)) }
        func y(_ p: Double) -> Double { top + ph - p / 100 * ph }
        var sb = "<svg xmlns='http://www.w3.org/2000/svg' width='100%' viewBox='0 0 \(Int(w)) \(Int(hgt))'>"
        for g in [0, 25, 50, 75, 100] {
            let gy = num(y(Double(g)))
            sb += "<line x1='\(Int(left))' x2='\(Int(w - right))' y1='\(gy)' y2='\(gy)' stroke='#bbb' stroke-width='0.5'/>"
            sb += "<text x='\(Int(left - 4))' y='\(num(y(Double(g)) + 4))' font-size='10' text-anchor='end'>\(g)%</text>"
        }
        let c = points.enumerated().map { (x($0.offset), y($0.element.counts.pctCorrect ?? 0)) }
        let hp = points.enumerated().map { (x($0.offset), y($0.element.counts.pctWithHelp ?? 0)) }
        sb += "<polyline fill='none' stroke='#000' stroke-width='2' points='\(c.map { "\(num($0.0)),\(num($0.1))" }.joined(separator: " "))'/>"
        sb += "<polyline fill='none' stroke='#000' stroke-width='1.5' stroke-dasharray='6,4' points='\(hp.map { "\(num($0.0)),\(num($0.1))" }.joined(separator: " "))'/>"
        for p in c { sb += "<circle cx='\(num(p.0))' cy='\(num(p.1))' r='3.5' fill='#000'/>" }
        for p in hp { sb += "<rect x='\(num(p.0 - 3))' y='\(num(p.1 - 3))' width='6' height='6' fill='#fff' stroke='#000'/>" }
        let every = max(1, points.count / 8)
        for (i, p) in points.enumerated() where i % every == 0 {
            sb += "<text x='\(num(x(i)))' y='\(Int(hgt - 10))' font-size='9' text-anchor='middle'>\(String(p.label.dropFirst(5)))</text>"
        }
        sb += "<circle cx='\(Int(left + 10))' cy='\(Int(top + 6))' r='3.5'/><text x='\(Int(left + 18))' y='\(Int(top + 10))' font-size='10'>% Correct (solid)</text>"
        sb += "<rect x='\(Int(left + 127))' y='\(Int(top + 3))' width='6' height='6' fill='#fff' stroke='#000'/><text x='\(Int(left + 138))' y='\(Int(top + 10))' font-size='10'>% With help (dashed)</text>"
        if !checks.isEmpty {
            // New words check: dotted line with triangles, drawn only when there are checks, so other charts stay as they were.
            let k = checks.map { (xAt($0.0), y($0.1)) }
            if k.count > 1 { sb += "<polyline fill='none' stroke='#000' stroke-width='1.5' stroke-dasharray='2,3' points='\(k.map { "\(num($0.0)),\(num($0.1))" }.joined(separator: " "))'/>" }
            for p in k { sb += "<polygon points='\(num(p.0)),\(num(p.1 - 4.5)) \(num(p.0 - 4.5)),\(num(p.1 + 3.5)) \(num(p.0 + 4.5)),\(num(p.1 + 3.5))' fill='#fff' stroke='#000'/>" }
            sb += "<polygon points='\(num(left + 262)),\(num(top + 1.5)) \(num(left + 257.5)),\(num(top + 9.5)) \(num(left + 266.5)),\(num(top + 9.5))' fill='#fff' stroke='#000'/><text x='\(Int(left + 272))' y='\(Int(top + 10))' font-size='10'>New words check, % Correct (dotted)</text>"
        }
        sb += "</svg>"
        return sb
    }
}
