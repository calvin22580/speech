import SwiftUI
import UIKit
import SpeechCore

// The weekly summary for parents (Update Brief 4, 1.4). A card on the grown-ups' home screen on the day chosen in
// Settings (Sunday to start with), and a button on each child's Progress page. Large friendly text, shared as a picture
// or a PDF with the child's first name only. Adults only. Kept in step with the Android WeeklySummaryScreen.kt.

extension AppState {
    /// The summary of the 7 days ending `toDay` for one child, from everything saved on the device.
    func weeklySummary(_ profile: Profile, toDay: String) -> WeeklySummary.Summary {
        let targets = repo.targets(profile.id)
        let rewards = repo.rewards(profile.id)
        let finished = repo.sessionsFor(profile.id).filter { $0.endReason == "finished" && $0.gameId != AwayFromScreen.gameId }.map { s -> String in
            let t = s.endedAt ?? s.startedAt
            return Dates.localDay(t, tzOffsetMin(ms: t))
        }
        var idea: String?
        if pack.away != nil {
            var r = Rng(seed: summarySeed("\(profile.id)|\(toDay)"))
            idea = WeeklySummary.idea(pack, AwayFromScreen.usableTargets(targets), words: awayWords(profile), using: &r)
        }
        return WeeklySummary.build(pack, nickname: profile.nickname, targets: targets, trials: repo.trials(profile.id) + repo.awayTrials(profile.id),
                                   checks: repo.checkResults(profile.id), finishedGames: finished, goalDays: rewards.goalDays,
                                   starsNow: rewards.stars, toDay: toDay, idea: idea, theme: profile.theme)
    }
}

/// A seed that stays the same between launches (Swift's own string hash changes every launch).
private func summarySeed(_ s: String) -> UInt64 {
    var h: UInt64 = 0xCBF2_9CE4_8422_2325
    for b in s.utf8 { h = (h ^ UInt64(b)) &* 0x0000_0100_0000_01B3 }
    return h
}

private struct DueSummary: Identifiable {
    let profile: Profile
    let end: String
    var id: String { profile.id }
}

/// On the grown-ups' home screen: each child's summary on the chosen day, until it is opened or put away.
struct WeeklySummaryCards: View {
    @EnvironmentObject var app: AppState
    let profiles: [Profile]

    var body: some View {
        let _ = app.version
        let today = app.today()
        let day = app.repo.adultSettings().weeklySummaryDay
        let due: [DueSummary] = profiles.filter { $0.archivedAt == nil }.compactMap { p in
            WeeklySummary.due(today, summaryDay: day, seen: app.repo.setting(WeeklySummary.seenKey(p.id)), firstPractice: app.repo.firstPracticeDay(p.id))
                .map { DueSummary(profile: p, end: $0) }
        }
        if !due.isEmpty {
            SectionTitle("This week")
            ForEach(due) { d in
                let p = d.profile, end = d.end
                CardBox {
                    HStack(spacing: 12) {
                        AvatarBubble(avatar: app.avatar(p.avatarId), size: 44)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(trf("{name}'s week", ("name", WeeklySummary.firstName(p.nickname)))).font(.scaled(18, weight: .bold)).foregroundColor(Palette.ink)
                            MetaText(WeeklySummary.dates(Dates.addDays(end, -6), end))
                        }
                    }
                    HStack {
                        Button(tr("See the summary")) {
                            app.repo.setSetting(WeeklySummary.seenKey(p.id), end)
                            app.changed()
                            app.go(.weeklySummary(p.id, end))
                        }
                        .buttonStyle(.borderedProminent).frame(minHeight: 48)
                        Button(tr("Not now")) { app.repo.setSetting(WeeklySummary.seenKey(p.id), end); app.changed() }.frame(minHeight: 48)
                    }
                    .padding(.top, 6)
                }
            }
        }
    }
}

struct WeeklySummaryScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    let toDay: String?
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

    @ViewBuilder
    private func content(_ profile: Profile) -> some View {
        let end = toDay ?? app.today()
        let lines = WeeklySummary.lines(app.weeklySummary(profile, toDay: end))
        let first = WeeklySummary.firstName(profile.nickname)
        let file = Exporter.safeName(first) + "-week-" + end
        let appName = Bundle.main.object(forInfoDictionaryKey: "CFBundleDisplayName") as? String ?? "Speech Practice"

        AdultScaffold(title: "Weekly summary", onBack: { app.back() }) {
            CardBox {
                ForEach(Array(lines.enumerated()), id: \.offset) { _, l in SummaryLineView(line: l) }
            }
            .padding(.top, 12)
            Flow {
                Button(tr("Share as a picture")) { Exporter.shareImage(SummaryPicture.image(lines, appName: appName), fileName: file + ".png") }
                    .buttonStyle(.borderedProminent)
                Button(tr("Share as a PDF")) {
                    busy = true
                    Exporter.sharePdf(html: WeeklySummary.html(appName: appName, lines), fileName: file + ".pdf", footer: "Weekly summary") { ok in
                        busy = false
                        if !ok { error = "The PDF couldn't be made. Try sharing it as a picture." }
                    }
                }
                .buttonStyle(.bordered)
            }
            .disabled(busy).frame(minHeight: 48).padding(.top, 8)
            if busy { ProgressView().padding(.top, 8) }
            HelpText(trf("Shared with {name}'s first name only. The detailed report is on the Progress page.", ("name", first)))
        }
        .onAppear { if !app.adultUnlocked { app.home() } }
        .alert(error ?? "", isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) { Button(tr("OK")) { error = nil } }
    }
}

private struct SummaryLineView: View {
    let line: WeeklySummary.Line
    var body: some View {
        switch line.style {
        case .title: Text(line.text).font(.scaled(30, weight: .black)).foregroundColor(Theme.brandDark)
        case .dates: Text(line.text).font(.scaled(16)).foregroundColor(Palette.muted).padding(.bottom, 8)
        case .big: Text(line.text).font(.scaled(26, weight: .bold)).foregroundColor(Palette.ink).padding(.vertical, 2)
        case .heading: Text(line.text).font(.scaled(20, weight: .black)).foregroundColor(Theme.brandDark).padding(.top, 16).padding(.bottom, 2)
        case .label: Text(line.text).font(.scaled(18, weight: .semibold)).foregroundColor(Palette.ink).padding(.top, 6)
        case .text: Text(line.text).font(.scaled(18)).foregroundColor(Palette.ink).padding(.vertical, 1)
        case .note: Text(line.text).font(.scaled(15)).foregroundColor(Palette.muted).padding(.top, 4)
        }
    }
}

/// The summary drawn as a picture (1080 pixels wide) for sharing in a message.
enum SummaryPicture {
    private static let width: CGFloat = 1080
    private static let pad: CGFloat = 72

    private static func attributes(_ style: WeeklySummary.Style) -> [NSAttributedString.Key: Any] {
        let size: CGFloat
        switch style {
        case .title: size = 76
        case .dates: size = 38
        case .big: size = 62
        case .heading: size = 48
        case .label, .text: size = 44
        case .note: size = 34
        }
        let bold = [.title, .big, .heading, .label].contains(style)
        let colour: UIColor
        switch style {
        case .title, .heading: colour = UIColor(red: 0x15 / 255, green: 0x7A / 255, blue: 0x52 / 255, alpha: 1)
        case .dates, .note: colour = UIColor(red: 0x5F / 255, green: 0x6B / 255, blue: 0x66 / 255, alpha: 1)
        default: colour = UIColor(red: 0x1D / 255, green: 0x2B / 255, blue: 0x24 / 255, alpha: 1)
        }
        let para = NSMutableParagraphStyle()
        para.lineHeightMultiple = 1.08
        return [.font: UIFont.systemFont(ofSize: size, weight: bold ? .bold : .regular), .foregroundColor: colour, .paragraphStyle: para]
    }

    private static func gap(_ style: WeeklySummary.Style) -> CGFloat {
        switch style {
        case .heading: return 44
        case .label: return 18
        case .dates: return 4
        case .note: return 10
        default: return 6
        }
    }

    static func image(_ lines: [WeeklySummary.Line], appName: String) -> UIImage {
        let all = lines + [WeeklySummary.Line(.note, appName)]
        let textWidth = width - 2 * pad
        let blocks = all.map { l -> (NSAttributedString, CGFloat, CGFloat) in
            let s = NSAttributedString(string: l.text, attributes: attributes(l.style))
            let h = ceil(s.boundingRect(with: CGSize(width: textWidth, height: .greatestFiniteMagnitude), options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil).height)
            return (s, h, gap(l.style))
        }
        let height = pad * 2 + blocks.reduce(0) { $0 + $1.1 + $1.2 }
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        return UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format).image { ctx in
            UIColor(red: 1, green: 0xFB / 255, blue: 0xF2 / 255, alpha: 1).setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: width, height: height))
            UIColor(red: 0x1F / 255, green: 0x9D / 255, blue: 0x6B / 255, alpha: 1).setFill()
            ctx.fill(CGRect(x: 0, y: 0, width: width, height: 18))
            var y = pad
            for (s, h, g) in blocks {
                y += g
                s.draw(with: CGRect(x: pad, y: y, width: textWidth, height: h), options: [.usesLineFragmentOrigin, .usesFontLeading], context: nil)
                y += h
            }
        }
    }
}
