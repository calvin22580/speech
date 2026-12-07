import SwiftUI
import SpeechCore

/// Cards at the top of the grown-ups' home screen with things the app suggests doing next (Update Brief 4). This area sits
/// behind the adult gate and is never shown to a child. Today: the new words check, offered after every 5 practice sessions
/// on a target. Kept in step with the Android Suggestions.kt.
struct SuggestionCards: View {
    @EnvironmentObject var app: AppState
    let profiles: [Profile]

    var body: some View {
        let _ = app.version
        let due = dueChecks(profiles.filter { $0.archivedAt == nil })
        if !due.isEmpty {
            SectionTitle("Suggestions")
            ForEach(due) { item in card(item.profile, item.target) }
        }
    }

    private func card(_ p: Profile, _ t: Target) -> some View {
        CardBox {
            HStack(spacing: 12) {
                AvatarBubble(avatar: app.avatar(p.avatarId), size: 44)
                VStack(alignment: .leading, spacing: 2) {
                    Text("New words check for \(p.nickname)").font(.scaled(18, weight: .bold)).foregroundColor(Palette.ink)
                    MetaText(ReportHtml.targetLabel(app.pack, t))
                }
            }
            HelpText("\(p.nickname) has had \(NewWordsCheck.sessionsBetween) practice sessions on this sound since the last check. "
                     + "A short check with words \(p.nickname) hasn't practised in the app shows how the sound is carrying over into new words. "
                     + "It takes about two minutes and is kept separate from practice scores.")
            HStack {
                Button("Start the check") { app.go(.checkWords(p.id, t.id)) }.buttonStyle(.borderedProminent).frame(minHeight: 48)
                Button("Skip for now") {
                    app.repo.setSetting(NewWordsCheck.skipKey(t.id), String(Dates.nowMs()))
                    app.changed()
                }
                .frame(minHeight: 48)
            }
        }
    }

    private struct Due: Identifiable {
        let profile: Profile
        let target: Target
        var id: String { target.id }
    }

    private func dueChecks(_ profiles: [Profile]) -> [Due] {
        profiles.flatMap { p -> [Due] in
            let targets = app.repo.targets(p.id).filter { $0.active && $0.status == .active && NewWordsCheck.available(app.pack, $0) }
            if targets.isEmpty { return [] }
            let trials = app.repo.trials(p.id)
            let checks = app.repo.checkResults(p.id)
            return targets.filter { t in
                NewWordsCheck.due(app.pack, t, trials: trials, checks: checks, skippedAt: app.repo.setting(NewWordsCheck.skipKey(t.id)).flatMap { Int64($0) })
            }.map { Due(profile: p, target: $0) }
        }
    }
}
