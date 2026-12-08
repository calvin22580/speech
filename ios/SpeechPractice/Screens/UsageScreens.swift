import SpeechCore
import SwiftUI
import UIKit

// Update Brief 4, 3.6: anonymous usage counts kept on this device, sent only when the adult chooses, and a feedback form.
// The app has no network code: both go out through the adult's own email or messaging app.

private var platform: String { UIDevice.current.userInterfaceIdiom == .pad ? "iPad" : "iPhone" }

/// The feature counted when `s` is opened, or nil. Ids are the same on both apps (Usage.features).
func usageFeature(_ s: Screen) -> String? {
    switch s {
    case .progress: return "progress"
    case .weeklySummary: return "weekly_summary"
    case .checkWords: return "new_words_check"
    case .coachingCards: return "coaching_cards"
    case .sessionPlanner: return "session_planner"
    case .away: return "away"
    case .certificates: return "certificates"
    case .customWords: return "own_words"
    case .setupCodeCreate: return "setup_code_create"
    case .setupCodeScan: return "setup_code_scan"
    case .groupOverview: return "group_overview"
    case .impactReport: return "impact_report"
    case .profileExport: return "profile_export"
    case .profileImport: return "profile_import"
    case .stickers: return "sticker_book"
    case .garden: return "garden"
    case .feedback: return "feedback"
    default: return nil
    }
}

extension AppState {
    /// Counts one opening of `feature` in this week's on-device counts. Nothing is sent.
    func countUsage(_ feature: String) {
        let key = Usage.featuresKey(Dates.weekStart(today()))
        repo.setSetting(key, Usage.count(repo.setting(key), feature))
    }

    var usageSharing: Bool { repo.setting(Usage.shareSetting) == "on" }

    /// The counts for the week starting `weekStart` (a Monday).
    func usageWeek(_ weekStart: String) -> Usage.Week {
        let window = Usage.window(weekStart)
        let profiles = repo.profiles(includeArchived: true)
        let l = AdultText.language
        let switches = Usage.switches(
            profiles: profiles, targets: profiles.flatMap { repo.targets($0.id) },
            reminder: repo.adultSettings().reminderMinutes != nil,
            seasonalOff: repo.setting(AdultSettings.seasonalKey) == "off",
            pin: hasPin, coachingAutomatic: coachingAutomatic,
            language: l.code == AdultText.english.code ? nil : l.english)
        return Usage.week(weekStart, sessions: repo.sessionTimes(window.from, window.to), tzOffsetMin: tzOffsetMin(),
                          features: Usage.decode(repo.setting(Usage.featuresKey(weekStart))), switches: switches)
    }

    func usageText(_ weekStart: String) -> String {
        Usage.text(usageWeek(weekStart), appVersion: appVersion, platform: platform) { Games.name($0) }
    }
}

/// Opens the adult's email app addressed to the developer, or the share sheet while no address is set.
func sendToDeveloper(subject: String, text: String) {
    if !S.developerEmail.isEmpty {
        var c = URLComponents()
        c.scheme = "mailto"
        c.path = S.developerEmail
        c.queryItems = [URLQueryItem(name: "subject", value: subject), URLQueryItem(name: "body", value: text)]
        // No canOpenURL check: it needs the scheme declared. open() reports whether an email app took it.
        if let url = c.url {
            UIApplication.shared.open(url) { ok in if !ok { Exporter.shareText(text) } }
            return
        }
    }
    Exporter.shareText(text)
}

/// Settings: what is counted, the sharing switch (off by default) and a way to see the counts.
struct UsageSection: View {
    @EnvironmentObject var app: AppState
    var body: some View {
        let _ = app.version
        SectionTitle("Anonymous usage counts")
        HelpText("The app counts, on this device only, how it is used: sessions, minutes and days each week, which games and features are opened, and which settings are switched on. No names, words, scores, recordings or device details.")
        SwitchRow(label: "Share anonymous usage with the developer", isOn: app.usageSharing,
                  help: "Off unless you switch it on. Once a week the grown-ups' home screen offers last week's counts. You see exactly what they say, and they are sent only if you press Send, from your own email or messaging app. Nothing is sent by itself.") { on in
            app.repo.setSetting(Usage.shareSetting, on ? "on" : nil)
            app.changed()
        }
        Button(tr("See the counts")) { app.go(.usage(nil)) }.buttonStyle(.bordered).frame(minHeight: 48)
    }
}

/// Adult home: once a week while sharing is on, offers last week's counts.
struct UsageCard: View {
    @EnvironmentObject var app: AppState
    var body: some View {
        let _ = app.version
        if let week = Usage.due(today: app.today(), shareOn: app.usageSharing, offered: { app.repo.setting($0) }) {
            CardBox {
                Text(tr("Last week's anonymous usage counts")).font(.scaled(18, weight: .bold)).foregroundColor(Palette.ink)
                HelpText("You chose to share these with the developer. See exactly what they say, then send them from your email or messaging app.")
                HStack {
                    Button(tr("See and send")) { app.go(.usage(week)) }.buttonStyle(.borderedProminent)
                    Button(tr("Not this week")) { app.repo.setSetting(Usage.offeredKey(week), "skipped"); app.changed() }.buttonStyle(.bordered)
                }
                .frame(minHeight: 48)
            }
        }
    }
}

struct UsageScreen: View {
    @EnvironmentObject var app: AppState
    let weekStart: String?
    @State private var week: String?

    var body: some View {
        let _ = app.version
        let thisWeek = Dates.weekStart(app.today())
        let lastWeek = Dates.addDays(thisWeek, -7)
        let shown = week ?? weekStart ?? lastWeek
        let text = app.usageText(shown)
        AdultScaffold(title: "Anonymous usage counts", onBack: { app.back() }) {
            Flow {
                Chip("Last week", shown == lastWeek) { week = lastWeek }
                Chip("This week so far", shown == thisWeek) { week = thisWeek }
            }
            .padding(.top, 8)
            HelpText("This is everything that would be sent, word for word. It stays on this device unless you press Send.")
            CardBox { Text(text).font(.system(size: 14, design: .monospaced)).foregroundColor(Palette.ink).frame(maxWidth: .infinity, alignment: .leading) }
            if app.usageSharing {
                Button(tr("Send to the developer")) {
                    sendToDeveloper(subject: Usage.usageSubject, text: text)
                    if shown != thisWeek { app.repo.setSetting(Usage.offeredKey(shown), "sent"); app.changed() }
                }
                .buttonStyle(.borderedProminent).frame(minHeight: 48).padding(.top, 8)
            } else {
                HelpText("Sharing is off. To send these, switch it on in Settings, under Anonymous usage counts.")
            }
        }
    }
}

struct FeedbackScreen: View {
    @EnvironmentObject var app: AppState
    @State private var rating: Int?
    @State private var message = ""
    @State private var sent = false

    var body: some View {
        AdultScaffold(title: "Send feedback", onBack: { app.back() }) {
            HelpText("Tell the developer what works well and what could be better. Your message opens in your email or messaging app, so you can check it before it goes.")
                .padding(.top, 8)
            Text(tr("How would you rate the app? (optional)")).font(.scaled(16, weight: .semibold)).padding(.top, 8)
            Flow {
                ForEach(1...5, id: \.self) { n in Chip(String(repeating: "★", count: n), rating == n) { rating = rating == n ? nil : n } }
            }
            HelpText("1 star: not helpful. 5 stars: very helpful.")
            TextField(tr("Your feedback"), text: Binding(get: { message }, set: { message = String($0.prefix(Usage.maxFeedback)) }), axis: .vertical)
                .lineLimit(5...12).textFieldStyle(.roundedBorder).padding(.top, 8)
            MetaText(trf("{length}/{max}. Please don't include your child's name or other personal details.", ("length", message.count), ("max", Usage.maxFeedback)))
            Button(tr("Send")) {
                sendToDeveloper(subject: Usage.feedbackSubject, text: Usage.feedback(rating: rating, message: message, appVersion: app.appVersion, platform: platform))
                sent = true
            }
            .buttonStyle(.borderedProminent).frame(minHeight: 48).padding(.top, 8)
            .disabled(message.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && rating == nil)
            if sent { HelpText("Thank you. If your email or messaging app didn't open, you can press Send again.") }
        }
    }
}
