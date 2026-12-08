import SwiftUI
import SpeechCore

/// Cards at the top of the grown-ups' home screen with things the app suggests doing next (Update Brief 4). This area sits
/// behind the adult gate and is never shown to a child: "Ready for the next step?" when a sound may be ready to move up a
/// level, and the new words check, offered after every 5 practice sessions on a target. Kept in step with the Android
/// Suggestions.kt.
struct SuggestionCards: View {
    @EnvironmentObject var app: AppState
    let profiles: [Profile]
    @State private var confirm: HintItem?

    var body: some View {
        let _ = app.version
        let live = profiles.filter { $0.archivedAt == nil }
        let hints = nextStepHints(live)
        let due = dueChecks(live)
        if !hints.isEmpty || !due.isEmpty {
            SectionTitle("Suggestions")
            ForEach(hints) { item in hintCard(item) }
            ForEach(due) { item in card(item.profile, item.target) }
        }
    }

    // "Ready for the next step?": the grown-up decides. The level only changes if they press the move button and confirm.
    private struct HintItem: Identifiable {
        let profile: Profile
        let hint: NextStep.Hint
        var id: String { hint.target.id }
    }

    private func hintCard(_ item: HintItem) -> some View {
        let p = item.profile, h = item.hint
        return CardBox {
            HStack(spacing: 12) {
                AvatarBubble(avatar: app.avatar(p.avatarId), size: 44)
                VStack(alignment: .leading, spacing: 2) {
                    Text(tr("Ready for the next step?")).font(.scaled(18, weight: .bold)).foregroundColor(Palette.ink)
                    MetaText(ReportHtml.targetLabel(app.pack, h.target))
                }
            }
            Text(h.text).font(.scaled(16)).foregroundColor(Palette.ink).fixedSize(horizontal: false, vertical: true).padding(.vertical, 6)
            ViewThatFits(in: .horizontal) {
                HStack { hintButtons(item) }
                VStack(alignment: .leading) { hintButtons(item) }
            }
        }
        .alert("\(h.move)?", isPresented: Binding(get: { confirm?.id == item.id }, set: { if !$0 { confirm = nil } })) {
            Button(tr("Move")) { confirm = nil; app.moveToNextLevel(p, h) }
            Button(tr("Cancel"), role: .cancel) { confirm = nil }
        } message: {
            Text("\(WeeklySummary.targetName(app.pack, h.target)) will be practised as \(NextStep.levelName(app.pack, h.next)) from the next game. "
                 + "Everything practised so far stays in Progress. You can change the level again at any time under Sounds – Production in \(p.nickname)'s profile.")
        }
    }

    @ViewBuilder private func hintButtons(_ item: HintItem) -> some View {
        let h = item.hint
        Button(h.move) { confirm = item }.buttonStyle(.borderedProminent).frame(minHeight: 48)
        Button(h.notYet) {
            app.repo.setSetting(NextStep.notYetKey(h.target.id), String(Dates.nowMs()))
            app.changed()
        }
        .buttonStyle(.bordered).frame(minHeight: 48)
        Button(h.later) {
            app.repo.setSetting(NextStep.laterKey(h.target.id), app.today())
            app.changed()
        }
        .frame(minHeight: 48)
    }

    private func nextStepHints(_ profiles: [Profile]) -> [HintItem] {
        let rule = NextStep.rule(app.pack, stored: app.repo.setting(AdultSettings.nextStepKey))
        let today = app.today()
        return profiles.flatMap { p -> [HintItem] in
            let targets = app.repo.targets(p.id).filter { $0.active && $0.status == .active }
            if targets.isEmpty { return [] }
            let trials = app.repo.trials(p.id)
            return targets.compactMap { t in
                NextStep.hint(app.pack, nickname: p.nickname, target: t, trials: trials, rule: rule,
                              notYetAt: app.repo.setting(NextStep.notYetKey(t.id)).flatMap { Int64($0) },
                              laterDay: app.repo.setting(NextStep.laterKey(t.id)), today: today)
                    .map { HintItem(profile: p, hint: $0) }
            }
        }
    }

    private func card(_ p: Profile, _ t: Target) -> some View {
        CardBox {
            HStack(spacing: 12) {
                AvatarBubble(avatar: app.avatar(p.avatarId), size: 44)
                VStack(alignment: .leading, spacing: 2) {
                    Text(trf("New words check for {name}", ("name", p.nickname))).font(.scaled(18, weight: .bold)).foregroundColor(Palette.ink)
                    MetaText(ReportHtml.targetLabel(app.pack, t))
                }
            }
            HelpText("\(p.nickname) has had \(NewWordsCheck.sessionsBetween) practice sessions on this sound since the last check. "
                     + "A short check with words \(p.nickname) hasn't practised in the app shows how the sound is carrying over into new words. "
                     + "It takes about two minutes and is kept separate from practice scores.")
            HStack {
                Button(tr("Start the check")) { app.go(.checkWords(p.id, t.id)) }.buttonStyle(.borderedProminent).frame(minHeight: 48)
                Button(tr("Skip for now")) {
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
