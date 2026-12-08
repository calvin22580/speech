import SpeechCore
import SwiftUI

/// Update Brief 4, 3.1: the dates the report can cover.
private enum ImpactRange: String, CaseIterable { case term = "This term", last = "Last term", year = "This school year", custom = "Choose dates" }

private let impactDayFormatter: DateFormatter = {
    let f = DateFormatter()
    f.locale = Locale(identifier: "en_US_POSIX")
    f.dateFormat = "yyyy-MM-dd"
    return f
}()

/// Group impact report (Update Brief 4, 3.1): for any group and dates (this term to start with), a one-page summary and
/// a row per child, shared as a PDF or a spreadsheet. Children who have been archived are included when they practised
/// in the dates chosen, so a term's report still counts a child who has since left.
struct ImpactReportScreen: View {
    @EnvironmentObject var app: AppState
    @State private var picked = false
    @State private var chosen: String?
    @State private var range: ImpactRange = .term
    @State private var customFrom = Date()
    @State private var customTo = Date()
    @State private var seeded = false
    @State private var nameMode: NameMode = .nickname
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        let _ = app.version
        let today = app.today()
        let all = app.repo.profiles(includeArchived: true)
        let groups = Array(Set(all.compactMap(\.group))).sorted()
        let group = picked ? chosen : groups.first
        let span = period(today)
        let members = all.filter { group == nil || $0.group == group }
            .sorted { $0.nickname.lowercased() < $1.nickname.lowercased() }
        let children: [ImpactReport.Child] = members.compactMap { p in
            let trials = app.repo.trials(p.id), away = app.repo.awayTrials(p.id)
            // An archived child counts only when they practised in these dates.
            if p.archivedAt != nil && !(trials + away).contains(where: { $0.localDay >= span.fromDay && $0.localDay <= span.toDay }) { return nil }
            let achieved: [ImpactReport.Achieved] = app.repo.targets(p.id).compactMap { t in
                guard t.status == .achieved, let at = t.achievedAt else { return nil }
                return ImpactReport.Achieved(label: WeeklySummary.targetName(app.pack, t), day: Dates.localDay(at, app.tzOffsetMin(ms: at)))
            }
            return ImpactReport.Child(name: displayName(p, nameMode), trials: trials, away: away, checks: app.repo.checkResults(p.id), achieved: achieved)
        }
        let groupName = group ?? "All children"
        let report = ImpactReport.build(group: groupName, period: span, children: children)
        let fileBase = Exporter.safeName(groupName) + "-impact-report-" + span.fromDay + "-to-" + span.toDay
        let appName = Bundle.main.object(forInfoDictionaryKey: "CFBundleDisplayName") as? String ?? "Speech Practice"
        let html = { ImpactReport.html(report, appName: appName, createdDay: today) }

        AdultScaffold(title: "Group impact report", onBack: { app.back() }) {
            HelpText("Practice for a group over a term or any dates you choose, written for SENCos, head teachers and review paperwork. It describes practice with the app and is not an assessment.")
                .padding(.top, 8)
            SectionTitle("Group")
            Flow {
                ForEach(groups, id: \.self) { g in Chip(g, g == group) { picked = true; chosen = g } }
                Chip("All children", group == nil) { picked = true; chosen = nil }
            }
            SectionTitle("Dates")
            Flow { ForEach(ImpactRange.allCases, id: \.self) { r in Chip(r.rawValue, r == range) { range = r } } }
            if range == .custom {
                HStack {
                    DatePicker(tr("From"), selection: $customFrom, displayedComponents: .date)
                    DatePicker(tr("To"), selection: $customTo, displayedComponents: .date).padding(.leading, 12)
                }
                .padding(.top, 4)
            }
            MetaText(trf("{date} to {date2}", ("date", SetupText.date(span.fromDay)), ("date2", SetupText.date(span.toDay))))

            SectionTitle("Summary")
            if report.rows.isEmpty {
                HelpText("There are no children in this group yet.")
            } else {
                CardBox {
                    ForEach(Array(ImpactReport.summary(report).enumerated()), id: \.offset) { _, line in
                        VStack(alignment: .leading, spacing: 1) {
                            Text(line.0).font(.scaled(14)).foregroundColor(Palette.muted)
                            Text(line.1).font(.scaled(16)).fixedSize(horizontal: false, vertical: true)
                        }
                        .padding(.vertical, 3)
                    }
                }
                SectionTitle("Each child")
                ForEach(Array(report.rows.enumerated()), id: \.offset) { _, row in childRow(row) }
            }

            SectionTitle("Share or print")
            Text(S.exportReminder).font(.scaled(15)).foregroundColor(Palette.help)
            Text(tr("Names on the report")).font(.scaled(16)).padding(.top, 8)
            Flow {
                Chip("Nicknames", nameMode == .nickname) { nameMode = .nickname }
                Chip("Initials", nameMode == .initials) { nameMode = .initials }
                Chip("Codes", nameMode == .code) { nameMode = .code }
            }
            Flow {
                Button(tr("PDF report")) {
                    busy = true
                    Exporter.sharePdf(html: html(), fileName: fileBase + ".pdf") { ok in
                        busy = false
                        if !ok { error = "The PDF couldn't be made. Try Print and choose Save to Files." }
                    }
                }
                .buttonStyle(.borderedProminent)
                Button(tr("Spreadsheet (CSV)")) { Exporter.shareCsv([(fileBase + ".csv", ImpactReport.csv(report))]) }
                    .buttonStyle(.borderedProminent)
                Button(tr("Print")) {
                    busy = true
                    Exporter.print(html: html(), jobName: "Group impact report") { ok in
                        busy = false
                        if !ok { error = "Printing isn't available right now." }
                    }
                }
                .buttonStyle(.bordered)
            }
            .disabled(busy || report.rows.isEmpty)
            .padding(.top, 6)
            if busy { ProgressView().padding(.top, 8) }
            HelpText(ImpactReport.about).padding(.top, 8)
        }
        .onAppear {
            // "Choose dates" starts at the start of this term.
            if !seeded { seeded = true; customFrom = impactDayFormatter.date(from: ImpactReport.thisTerm(today).fromDay) ?? Date() }
        }
        .alert(error ?? "", isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
            Button(tr("OK")) { error = nil }
        }
    }

    private func period(_ today: String) -> ImpactReport.Period {
        switch range {
        case .term: return ImpactReport.thisTerm(today)
        case .last: return ImpactReport.lastTerm(today)
        case .year: return ImpactReport.schoolYear(today)
        case .custom:
            let a = impactDayFormatter.string(from: customFrom), b = impactDayFormatter.string(from: customTo)
            return ImpactReport.Period(name: "Chosen dates", fromDay: min(a, b), toDay: max(a, b))
        }
    }

    @ViewBuilder private func childRow(_ row: ImpactReport.Row) -> some View {
        let words = "\(row.sessions) sessions · \(row.minutes) minutes · \(row.words) words" + (row.awayWords > 0 ? " (+\(row.awayWords) away from the screen)" : "")
        let accuracy = row.compared == 0 ? "not enough scored sessions yet"
            : "\(ImpactReport.fromTo(row.accuracyStart, row.accuracyEnd)) (\(ImpactReport.points(row.change)))"
        CardBox {
            Text(row.name).font(.scaled(17, weight: .bold))
            Text(words).font(.scaled(15))
            Text("Practice accuracy: " + accuracy).font(.scaled(15))
            if row.checkStart != nil { Text("New words check: " + ImpactReport.fromTo(row.checkStart, row.checkEnd)).font(.scaled(15)) }
            if !row.achieved.isEmpty { Text("Achieved: " + row.achieved.joined(separator: ", ")).font(.scaled(15)) }
        }
    }
}
