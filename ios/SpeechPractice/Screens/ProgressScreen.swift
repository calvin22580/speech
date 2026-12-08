import SpeechCore
import SwiftUI

private enum RangeChoice: String, CaseIterable {
    case week = "7 days", month = "30 days", term = "13 weeks", all = "All", custom = "Choose dates"
    var days: Int? {
        switch self {
        case .week: return 7
        case .month: return 30
        case .term: return 91
        case .all, .custom: return nil
        }
    }
}

private let dayFormatter: DateFormatter = {
    let f = DateFormatter()
    f.locale = Locale(identifier: "en_US_POSIX")
    f.calendar = Calendar(identifier: .gregorian)
    f.dateFormat = "yyyy-MM-dd"
    return f
}()

private let weekdayNames = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]

/// RPT-01..08 and EXP-01..05: progress for one child, with filters, charts and exports.
struct ProgressScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String

    @State private var range: RangeChoice = .month
    @State private var customFrom = Calendar.current.date(byAdding: .day, value: -29, to: Date()) ?? Date()
    @State private var customTo = Date()
    @State private var targetFilter: String?
    @State private var gameFilter: String?
    @State private var scoredOnly = false
    @State private var nameMode: NameMode = .nickname
    @State private var wordHighlights = true
    @State private var sessionNotes = true
    @State private var therapistQr = false
    @State private var noteFor: Session?
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        let _ = app.version
        if let profile = app.repo.profile(profileId) {
            content(profile)
        } else {
            Color.clear.onAppear { app.back() }
        }
    }

    @ViewBuilder private func content(_ profile: Profile) -> some View {
        let allTrials = app.repo.trials(profileId)
        let allAway = app.repo.awayTrials(profileId)
        let allSessions = app.repo.sessionsFor(profileId)
        let targets = app.repo.targets(profileId)
        let today = app.today()
        let earliest = (allTrials + allAway).map(\.localDay).min() ?? today
        let span = period(today: today, earliest: earliest)
        let from = span.0, to = span.1
        let filter = Stats.Filter(fromDay: from, toDay: to, targetIds: targetFilter.map { [$0] }, gameId: gameFilter, scoredOnly: scoredOnly)
        let trials = Stats.filter(allTrials, filter)
        // New words checks in the same dates and for the same sounds. Kept apart from the practice figures throughout.
        let checks = app.repo.checkResults(profileId).filter { $0.localDay >= from && $0.localDay <= to && (targetFilter == nil || $0.targetId == targetFilter) }
        let checkRuns = NewWordsCheck.runs(checks)
        // Practice logged away from the screen in the same dates and for the same sounds (not a game, so hidden when one game is picked).
        let away = gameFilter != nil ? [] : allAway.filter { $0.localDay >= from && $0.localDay <= to && (targetFilter == nil || $0.targetId == targetFilter) }
        let trialTargets = Set(trials.map(\.targetId))
        let shownTargets = targets.filter { t in (targetFilter == nil || t.id == targetFilter) && (t.active || trialTargets.contains(t.id)) }
        let sessionIds = Set(trials.map(\.sessionId))
        let sessions = allSessions.filter { sessionIds.contains($0.id) }
        let weekStart = Dates.weekStart(today)
        let child = displayName(profile, nameMode)
        let fileBase = Exporter.safeName(child) + "-" + from + "-to-" + to
        // Update Brief 4, 1.1: a summary of the period for the therapist (figures only, no name), as a QR code or a code to type.
        let summary = { ProgressSummary.build(targets: shownTargets, trials: allTrials, checks: app.repo.checkResults(profileId), from: from, to: to) }
        let report = { () -> String in
            let code = therapistQr ? Codes.encodeSummary(summary()) : nil
            return ReportHtml.build(appName: "Speech Practice", child: child, from: from, to: to, created: today, pack: app.pack,
                                    targets: shownTargets, trials: trials, sessions: sessions,
                                    options: ReportHtml.Options(wordHighlights: wordHighlights, sessionNotes: sessionNotes,
                                                                therapistQrSvg: code.map { Qr.svg(QrCodes.modules($0), sizeMm: 45) }, therapistCode: code),
                                    checks: checks, away: away)
        }
        let history = app.repo.history(profileId)
        let historyLines = lines(history, app.repo.handoverNotes(profileId, includeArchived: true))

        AdultScaffold(title: "Progress: \(profile.nickname)", onBack: { app.back() }) {
            filters(targets: targets)
            MetaText(trf("{from} to {to} · {count} words practised · {sessions} sessions · {practiceDays} practice days", ("from", from), ("to", to), ("count", trials.count), ("sessions", Stats.sessions(trials)), ("practiceDays", Stats.practiceDays(trials))))
            Button(tr("Weekly summary for parents")) { app.go(.weeklySummary(profileId, nil)) }.buttonStyle(.bordered).frame(minHeight: 48).padding(.top, 6)

            // RPT-02: practice volume against the daily goal (last 7 days)
            SectionTitle("Practice this week")
            VolumeChart(days: Stats.volumeByDay(allTrials + allAway, from: Dates.addDays(today, -6), to: today), goal: profile.settings.dailyGoal)
            HelpText(trf("Bars show words practised each day (darker = scored). The dashed line is the daily goal of {dailyGoal}.", ("dailyGoal", profile.settings.dailyGoal)))

            // RPT-01, RPT-03..06 per target
            ForEach(shownTargets) { t in
                targetCard(t, trials: trials.filter { $0.targetId == t.id }, all: allTrials.filter { $0.targetId == t.id }, weekStart: weekStart, profile: profile,
                           runs: checkRuns.filter { $0.targetId == t.id })
            }
            if shownTargets.isEmpty { HelpText("No sounds to show.") }

            listeningSection(trials)
            towerSection(trials)
            awaySection(away, targets: targets, profile: profile)
            words(trials)
            sessionList(sessions, trials: trials)

            // Update Brief 4, 1.1: changes to the child's sounds, such as a setup code.
            if !historyLines.isEmpty {
                SectionTitle("History")
                ForEach(Array(historyLines.enumerated()), id: \.offset) { _, h in
                    Text(h.line).font(.scaled(15)).padding(.vertical, 3)
                }
            }

            // EXP-01..05
            SectionTitle("Share or print")
            Text(S.exportReminder).font(.scaled(15)).foregroundColor(Palette.help)
            Text(tr("Name on the report")).font(.scaled(16)).padding(.top, 8)
            Flow {
                Chip(profile.nickname, nameMode == .nickname) { nameMode = .nickname }
                Chip("Initials (\(displayName(profile, .initials)))", nameMode == .initials) { nameMode = .initials }
                Chip("Code (\(displayName(profile, .code)))", nameMode == .code) { nameMode = .code }
            }
            SwitchRow(label: "Include words to watch", isOn: wordHighlights) { wordHighlights = $0 }
            SwitchRow(label: "Include session notes", isOn: sessionNotes) { sessionNotes = $0 }
            SwitchRow(label: "Add a summary QR code for the therapist", isOn: therapistQr,
                      help: "The PDF gets a QR code with this period's figures (no name). The therapist can scan it with this app to see them on screen.") { therapistQr = $0 }
            Flow {
                Button(tr("PDF report")) {
                    busy = true
                    Exporter.sharePdf(html: report(), fileName: fileBase + ".pdf") { ok in
                        busy = false
                        if !ok { error = "The PDF couldn't be made. Try Print and choose Save to Files." }
                    }
                }
                .buttonStyle(.borderedProminent)
                Button(tr("Spreadsheet (CSV)")) {
                    let map = Dictionary(allSessions.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
                    var files: [(String, String)] = [
                        (fileBase + "-trials.csv", Csv.trials(child: child, trials: trials + away, sessions: map, appVersion: app.appVersion)),
                        (fileBase + "-summary.csv", Csv.summary(child: child, from: from, to: to, targets: shownTargets, trials: trials)),
                    ]
                    if !checks.isEmpty { files.append((fileBase + "-new-words-check.csv", Csv.newWordsChecks(child: child, checks: checks))) }
                    if ChildSelfCheck.any(trials) { files.append((fileBase + "-self-check.csv", Csv.selfChecks(child: child, trials: trials))) }
                    Exporter.shareCsv(files)
                }
                .buttonStyle(.borderedProminent)
                Button(tr("Print")) {
                    busy = true
                    Exporter.print(html: report(), jobName: "Speech practice report") { ok in
                        busy = false
                        if !ok { error = "Printing isn't available right now." }
                    }
                }
                .buttonStyle(.bordered)
            }
            .disabled(busy)
            .padding(.top, 6)
            if busy { ProgressView().padding(.top, 8) }
            Button(tr("Send a summary to the therapist")) {
                let s = summary()
                let text = "Speech practice summary for \(child)\n\n" + s.lines(app.pack).joined(separator: "\n") +
                    "\n\nIf you use Speech Practice, you can see these figures in the app: Settings, For therapists and teachers, Scan or type a summary, then type this code:\n" +
                    Codes.encodeSummary(s) + "\n\n" + ReportHtml.disclaimer
                Exporter.shareText(text)
            }
            .buttonStyle(.bordered).disabled(busy).padding(.top, 8)
            HelpText("Sends this period's figures as a message (email or any app you choose), with a code the therapist can type into the app. It uses the name chosen above.")
            HelpText("Own words are never included. Results are adult judgements recorded during practice, not an assessment.")
        }
        .sheet(item: $noteFor) { s in
            NoteEditor(initial: s.note, onCancel: { noteFor = nil }) { text in
                app.repo.setSessionNote(s.id, text)
                noteFor = nil
                app.changed()
            }
        }
        .alert(error ?? "", isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
            Button(tr("OK")) { error = nil }
        }
    }

    private func period(today: String, earliest: String) -> (String, String) {
        switch range {
        case .all:
            return (earliest, today)
        case .custom:
            let a = dayFormatter.string(from: customFrom), b = dayFormatter.string(from: customTo)
            return a <= b ? (a, b) : (b, a)
        default:
            return (Dates.addDays(today, -((range.days ?? 30) - 1)), today)
        }
    }

    @ViewBuilder private func filters(targets: [Target]) -> some View {
        SectionTitle("Show")
        Flow { ForEach(RangeChoice.allCases, id: \.self) { r in Chip(r.rawValue, r == range) { range = r } } }
        if range == .custom {
            HStack {
                DatePicker(tr("From"), selection: $customFrom, displayedComponents: .date)
                DatePicker(tr("To"), selection: $customTo, displayedComponents: .date).padding(.leading, 12)
            }
            .padding(.top, 4)
        }
        if targets.count > 1 {
            Flow {
                Chip("All sounds", targetFilter == nil) { targetFilter = nil }
                ForEach(targets) { t in
                    Chip(ReportHtml.targetLabel(app.pack, t) + (t.active ? "" : " (ended)"), targetFilter == t.id) { targetFilter = t.id }
                }
            }
            .padding(.top, 4)
        }
        Flow {
            Chip("All games", gameFilter == nil) { gameFilter = nil }
            ForEach(Games.ids, id: \.self) { id in Chip(Games.name(id), gameFilter == id) { gameFilter = id } }
        }
        .padding(.top, 4)
        SwitchRow(label: "Scored sessions only", isOn: scoredOnly) { scoredOnly = $0 }
    }

    private func targetCard(_ t: Target, trials tt: [Trial], all: [Trial], weekStart: String, profile: Profile, runs: [NewWordsCheck.Run]) -> some View {
        let c = Stats.counts(tt)
        let series = Stats.series(tt, bySession: true)
        let checkPoints = NewWordsCheck.chartPoints(series.map(\.label), runs)
        let threshold = profile.settings.reviewThreshold
        return CardBox {
            Text(ReportHtml.targetLabel(app.pack, t)).font(.scaled(19, weight: .bold)).foregroundColor(Palette.ink)
            MetaText(ReportHtml.levelName(t.level) + " · " + modeName(t.promptMode) + (t.status == .achieved ? " · achieved" : t.active ? "" : " · ended"))
            if c.total == 0 {
                HelpText("No practice in this period.")
            } else {
                HStack {
                    StatBox(label: "% Correct", value: Stats.whole(c.pctCorrect), color: Palette.correct)
                    StatBox(label: "% With help", value: Stats.whole(c.pctWithHelp), color: Palette.help)
                    StatBox(label: "% Not yet", value: Stats.whole(c.pctNotYet), color: Palette.notYet)
                }
                .padding(.vertical, 6)
                MetaText("\(c.scored) scored · \(c.unscored + c.skipped) unscored or skipped · \(Stats.practiceDays(all.filter { $0.localDay >= weekStart })) practice days this week")
                // Child self-check (Update Brief 4, 2.3): only for a child who has checked their own words.
                if let a = ChildSelfCheck.agreement(tt) {
                    Text(a.line).font(.scaled(16, weight: .semibold)).foregroundColor(Palette.ink).padding(.top, 4)
                    MetaText(a.detail)
                }
                if let last = tt.max(by: { $0.completedAt < $1.completedAt }) { MetaText(trf("Last practised {localDay}", ("localDay", last.localDay))) }
                if series.isEmpty { HelpText("The chart appears after a scored session.") } else { AccuracyChart(points: series, checks: checkPoints) }
                if Stats.readyForReview(all, threshold: threshold) {
                    Text(trf("Ready for review: 3 scored sessions in a row at {threshold}% or more. You might check with the therapist about moving on.", ("threshold", threshold)))
                        .font(.scaled(15)).foregroundColor(Palette.correct)
                }
            }
            newWordsCheckPanel(t, runs: runs)
        }
    }

    /// The new words check on one target's progress card: its latest results, each on its own line, and a way to run it at
    /// any time. The check uses words the child has not practised in the app; its results never change the practice figures.
    @ViewBuilder private func newWordsCheckPanel(_ t: Target, runs: [NewWordsCheck.Run]) -> some View {
        let available = NewWordsCheck.available(app.pack, t)
        if !ListeningRules.isListening(t.id) && (available || !runs.isEmpty) {
            Divider().padding(.vertical, 8)
            Text(tr("New words check")).font(.scaled(16, weight: .bold)).foregroundColor(Palette.ink)
            if runs.isEmpty { MetaText("No check in these dates. It uses words that are not in any game, so it shows how the sound is carrying over.") }
            ForEach(Array(runs.suffix(3).reversed().enumerated()), id: \.offset) { _, r in MetaText("\(r.day): \(NewWordsCheck.line(r))") }
            if available && t.active && t.status == .active {
                Button(tr("Start a new words check")) { app.go(.checkWords(profileId, t.id)) }.buttonStyle(.bordered).frame(minHeight: 48).padding(.top, 4)
            }
        }
    }

    /// Listening games: how well each sound was picked out, kept apart from the talking scores.
    @ViewBuilder private func listeningSection(_ trials: [Trial]) -> some View {
        let rows = Stats.listening(trials)
        if !rows.isEmpty {
            SectionTitle("Listening games")
            HelpText("The app says a word or a sound and the child taps the sound they heard. These results are separate from the talking scores above.")
            ForEach(Array(rows.enumerated()), id: \.offset) { _, r in
                CardBox {
                    Text((app.pack.soundById[r.soundId]?.label ?? r.soundId) + " · " + ListeningRules.placeName(r.place))
                        .font(.scaled(19, weight: .bold)).foregroundColor(Palette.ink)
                    HStack {
                        StatBox(label: "% Right first time", value: Stats.whole(r.counts.pctCorrect), color: Palette.correct)
                        // "With help" comes only from a grown-up scoring a listening game.
                        if r.counts.withHelp > 0 {
                            StatBox(label: "% With help", value: Stats.whole(r.counts.pctWithHelp), color: Palette.help)
                        }
                        StatBox(label: "% Another listen", value: Stats.whole(r.counts.pctNotYet), color: Palette.notYet)
                    }
                    .padding(.vertical, 6)
                    MetaText(trf("{scored} heard", ("scored", r.counts.scored)))
                }
            }
        }
    }

    /// Sound Tower: the same sounds said at other levels, kept apart from each sound's own scores.
    @ViewBuilder private func towerSection(_ trials: [Trial]) -> some View {
        let climbed = Stats.otherLevels(trials)
        if !climbed.isEmpty {
            SectionTitle("Sound Tower: other levels")
            HelpText("In Sound Tower each word is said at every level. Levels other than the one set for the sound are shown here and do not change the scores above.")
            ForEach(Array(climbed.enumerated()), id: \.offset) { _, r in
                CardBox {
                    Text(ReportHtml.soundPlace(app.pack, r.soundId, r.position) + " · " + ReportHtml.levelName(r.level))
                        .font(.scaled(19, weight: .bold)).foregroundColor(Palette.ink)
                    if r.counts.scored == 0 {
                        MetaText(trf("{total} said, not scored", ("total", r.counts.total)))
                    } else {
                        HStack {
                            StatBox(label: "% Correct", value: Stats.whole(r.counts.pctCorrect), color: Palette.correct)
                            StatBox(label: "% With help", value: Stats.whole(r.counts.pctWithHelp), color: Palette.help)
                            StatBox(label: "% Not yet", value: Stats.whole(r.counts.pctNotYet), color: Palette.notYet)
                        }
                        .padding(.vertical, 6)
                        MetaText(trf("{scored} scored · {other} unscored or skipped", ("scored", r.counts.scored), ("other", r.counts.total - r.counts.scored)))
                    }
                }
            }
        }
    }

    /// Update Brief 4, 2.2: practice logged away from the screen, kept apart from the in-app scores.
    @ViewBuilder private func awaySection(_ away: [Trial], targets: [Target], profile: Profile) -> some View {
        let logs = AwayFromScreen.logs(away)
        SectionTitle("Away from the screen")
        if logs.isEmpty {
            HelpText("Nothing logged in these dates. Word hunts, routine cards and the fridge sheet are on the grown-ups' home screen.")
        } else {
            HelpText("Logged by a grown-up after activities away from the screen. They count towards practice and rewards, and are kept separate from the in-app scores above.")
            ForEach(Array(logs.prefix(15).enumerated()), id: \.offset) { _, l in
                CardBox {
                    Text(l.activity).font(.scaled(17, weight: .bold)).foregroundColor(Palette.ink)
                    MetaText(SetupText.date(l.day) + " · " + (targets.first { $0.id == l.targetId }.map { ReportHtml.targetLabel(app.pack, $0) } ?? l.soundId))
                    Text(trf("{total} words practised", ("total", l.counts.total))).font(.scaled(15))
                    if l.counts.scored > 0 {
                        Text(trf("{correct} Correct", ("correct", l.counts.correct))).font(.scaled(15)).foregroundColor(Palette.correct)
                        if l.counts.withHelp > 0 || profile.settings.scoringButtons == .three {
                            Text(trf("{withHelp} With help", ("withHelp", l.counts.withHelp))).font(.scaled(15)).foregroundColor(Palette.help)
                        }
                        Text(trf("{notYet} Not yet", ("notYet", l.counts.notYet))).font(.scaled(15)).foregroundColor(Palette.notYet)
                    }
                }
            }
        }
        Button(tr("Ideas and Log it")) { app.go(.away(profileId)) }.buttonStyle(.bordered).frame(minHeight: 48).padding(.top, 4)
    }

    // RPT-04: word-level breakdown
    @ViewBuilder private func words(_ trials: [Trial]) -> some View {
        let words = Stats.wordLevel(trials)
        if !words.isEmpty {
            SectionTitle("Words to watch")
            HelpText("Words with 3 or more scored tries, lowest % Correct first.")
            ForEach(Array(words.prefix(10).enumerated()), id: \.offset) { _, w in
                HStack {
                    Text(w.item).font(.scaled(16)).frame(maxWidth: .infinity, alignment: .leading)
                    Text(trf("{scored} tries", ("scored", w.counts.scored))).foregroundColor(Palette.muted).frame(width: 80, alignment: .leading)
                    Text(Stats.whole(w.counts.pctCorrect)).fontWeight(.semibold).frame(width: 60, alignment: .trailing)
                }
                .padding(.vertical, 3)
            }
        }
    }

    // RPT-05: sessions and their notes
    @ViewBuilder private func sessionList(_ sessions: [Session], trials: [Trial]) -> some View {
        if !sessions.isEmpty {
            SectionTitle("Sessions")
            ForEach(Array(sessions.sorted { $0.startedAt > $1.startedAt }.prefix(15))) { s in
                let n = trials.filter { $0.sessionId == s.id }.count
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(Dates.localDay(s.startedAt, app.tzOffsetMin(ms: s.startedAt))) · \(Games.name(s.gameId)) · \(n) words\(s.scored ? " · scored" : "")")
                            .font(.scaled(15))
                        if !s.note.trimmingCharacters(in: .whitespaces).isEmpty { MetaText("Note: " + s.note) }
                    }
                    Spacer()
                    Button(s.note.isEmpty ? "Add note" : "Edit note") { noteFor = s }
                }
                .padding(.vertical, 3)
            }
        }
    }
}

private struct StatBox: View {
    let label: String
    let value: String
    let color: Color
    var body: some View {
        VStack {
            Text(value).font(.scaled(26, weight: .bold)).foregroundColor(color)
            Text(label).font(.scaled(13)).foregroundColor(Palette.muted)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }
}

extension ProgressScreen {
    /// The History list: changes to the sounds and, since Update Brief 4 (3.2), handover notes, pinned or taken down. Newest first.
    func lines(_ history: [TargetHistoryEntry], _ notes: [HandoverNote]) -> [(at: Int64, line: String)] {
        var out: [(at: Int64, line: String)] = history.map { e in (at: e.at, line: "\(e.description), \(SetupText.date(e.localDay))") }
        for n in notes {
            var line = Handover.historyLine(n) + ", " + SetupText.date(Dates.localDay(n.at, n.tzOffsetMin))
            if let down = Handover.takenDown(n, tzOffsetMin: app.tzOffsetMin(ms: n.archivedAt ?? n.at)) { line += ". " + down }
            out.append((at: n.at, line: line))
        }
        return out.sorted { $0.at > $1.at }
    }
}

struct NoteEditor: View {
    let onCancel: () -> Void
    let onSave: (String) -> Void
    @State private var text: String

    init(initial: String, onCancel: @escaping () -> Void, onSave: @escaping (String) -> Void) {
        self.onCancel = onCancel
        self.onSave = onSave
        _text = State(initialValue: initial)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextEditor(text: $text).frame(minHeight: 140).accessibilityLabel(tr("Session note"))
                        .onChange(of: text) { if $0.count > 500 { text = String($0.prefix(500)) } }
                } footer: { Text("\(text.count)/500") }
            }
            .navigationTitle(tr("Session note")).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(tr("Cancel"), action: onCancel) }
                ToolbarItem(placement: .confirmationAction) { Button(tr("Save")) { onSave(text.trimmingCharacters(in: .whitespacesAndNewlines)) } }
            }
        }
    }
}

/// RPT-01: % Correct as a solid line with circles, % With help dashed with squares (not colour alone, UX-20).
struct AccuracyChart: View {
    let points: [Stats.Point]
    /// New words check results (x in session index units, % Correct), drawn as their own dotted line when there are any.
    var checks: [(Double, Double)] = []

    var body: some View {
        let last = points.last?.counts ?? Stats.Counts()
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .top, spacing: 4) {
                VStack(alignment: .leading) {
                    Text(verbatim: "100%"); Spacer(); Text(verbatim: "50%"); Spacer(); Text(verbatim: "0%")
                }
                .font(.scaled(11)).foregroundColor(Palette.muted).frame(width: 36, height: 150)
                Canvas { ctx, size in draw(ctx, size) }
                    .frame(height: 150)
                    .accessibilityLabel("Chart of \(points.count) sessions. Latest: \(Stats.whole(last.pctCorrect)) correct, \(Stats.whole(last.pctWithHelp)) with help.")
            }
            Flow {
                Text(verbatim: "● % Correct").foregroundColor(Palette.correct).padding(.trailing, 16)
                Text(verbatim: "□ - - % With help").foregroundColor(Palette.help).padding(.trailing, 16)
                if !checks.isEmpty { Text(verbatim: "△ · · New words check").foregroundColor(checkColour) }
            }
            .font(.scaled(13)).padding(.leading, 40)
            if let first = points.first, let lastPoint = points.last {
                Text(trf("{label} to {label2} · one point per scored session", ("label", first.label), ("label2", lastPoint.label))).font(.scaled(12)).foregroundColor(Palette.muted).padding(.leading, 40)
            }
        }
        .padding(.top, 8)
    }

    private func draw(_ ctx: GraphicsContext, _ size: CGSize) {
        let w = size.width, h = size.height
        for f in [0, 0.5, 1] as [CGFloat] {
            var grid = Path()
            grid.move(to: CGPoint(x: 0, y: h * f)); grid.addLine(to: CGPoint(x: w, y: h * f))
            ctx.stroke(grid, with: .color(Color(hex: 0xDDDDDD)), lineWidth: 1)
        }
        func x(_ i: Int) -> CGFloat { points.count == 1 ? w / 2 : CGFloat(i) * w / CGFloat(points.count - 1) }
        func y(_ p: Double?) -> CGFloat { h - CGFloat((p ?? 0) / 100) * h }
        var correct = Path(), help = Path()
        for (i, p) in points.enumerated() {
            let a = CGPoint(x: x(i), y: y(p.counts.pctCorrect)), b = CGPoint(x: x(i), y: y(p.counts.pctWithHelp))
            if i == 0 { correct.move(to: a); help.move(to: b) } else { correct.addLine(to: a); help.addLine(to: b) }
        }
        ctx.stroke(correct, with: .color(Palette.correct), lineWidth: 2.5)
        ctx.stroke(help, with: .color(Palette.help), style: StrokeStyle(lineWidth: 2, dash: [6, 4]))
        for (i, p) in points.enumerated() {
            let a = CGPoint(x: x(i), y: y(p.counts.pctCorrect)), b = CGPoint(x: x(i), y: y(p.counts.pctWithHelp))
            ctx.fill(Path(ellipseIn: CGRect(x: a.x - 4, y: a.y - 4, width: 8, height: 8)), with: .color(Palette.correct))
            ctx.stroke(Path(CGRect(x: b.x - 3.5, y: b.y - 3.5, width: 7, height: 7)), with: .color(Palette.help), lineWidth: 1.5)
        }
        if !checks.isEmpty {
            // New words check: dotted line with hollow triangles, in its own colour.
            func cx(_ d: Double) -> CGFloat { points.count == 1 ? w / 2 : CGFloat(d) * w / CGFloat(points.count - 1) }
            var line = Path()
            for (i, c) in checks.enumerated() {
                let p = CGPoint(x: cx(c.0), y: y(c.1))
                if i == 0 { line.move(to: p) } else { line.addLine(to: p) }
            }
            if checks.count > 1 { ctx.stroke(line, with: .color(checkColour), style: StrokeStyle(lineWidth: 2, lineCap: .round, dash: [1.5, 4])) }
            for c in checks {
                let px = cx(c.0), py = y(c.1)
                var tri = Path()
                tri.move(to: CGPoint(x: px, y: py - 5)); tri.addLine(to: CGPoint(x: px - 4.5, y: py + 3.5)); tri.addLine(to: CGPoint(x: px + 4.5, y: py + 3.5)); tri.closeSubpath()
                ctx.fill(tri, with: .color(.white))
                ctx.stroke(tri, with: .color(checkColour), lineWidth: 1.5)
            }
        }
    }
}

/// The new words check's colour on charts.
private let checkColour = Color(hex: 0x7A5CD6)

/// RPT-02: words practised per day, scored on the bottom, with the daily goal as a dashed line.
struct VolumeChart: View {
    let days: [Stats.Volume]
    let goal: Int

    var body: some View {
        VStack(spacing: 2) {
            Canvas { ctx, size in draw(ctx, size) }
                .frame(height: 120)
                .accessibilityLabel("Words practised in the last 7 days: " + days.map { "\($0.total)" }.joined(separator: ", ") + ". Daily goal \(goal).")
            HStack(spacing: 0) {
                ForEach(days, id: \.day) { d in
                    Text("\(weekdayNames[Dates.weekday(d.day)])\n\(d.total)").font(.scaled(12)).foregroundColor(Palette.muted)
                        .multilineTextAlignment(.center).frame(maxWidth: .infinity)
                }
            }
        }
    }

    private func draw(_ ctx: GraphicsContext, _ size: CGSize) {
        guard !days.isEmpty else { return }
        let top = CGFloat(max(goal, days.map(\.total).max() ?? 0, 1)) * 1.15
        let slot = size.width / CGFloat(days.count), bw = slot * 0.6
        for (i, d) in days.enumerated() {
            let left = CGFloat(i) * slot + (slot - bw) / 2
            let hs = CGFloat(d.scored) / top * size.height
            let hi = CGFloat(d.independent) / top * size.height
            ctx.fill(Path(CGRect(x: left, y: size.height - hs, width: bw, height: hs)), with: .color(Palette.primary))
            ctx.fill(Path(CGRect(x: left, y: size.height - hs - hi, width: bw, height: hi)), with: .color(Palette.primary.opacity(0.35)))
        }
        let gy = size.height - CGFloat(goal) / top * size.height
        var line = Path()
        line.move(to: CGPoint(x: 0, y: gy)); line.addLine(to: CGPoint(x: size.width, y: gy))
        ctx.stroke(line, with: .color(Palette.accent), style: StrokeStyle(lineWidth: 2, dash: [7, 5]))
    }
}
