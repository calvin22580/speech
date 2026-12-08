import SpeechCore
import SwiftUI

// Update Brief 4, 3.5: the "No therapist yet" path, built switched off (content/no_therapist.json "enabled").
// When on, adding a child asks whether a speech and language therapist has given targets; "Not yet" opens a short guide.

extension AppState {
    /// True when the question and guide are shown. Off unless the content file switches it on.
    var noTherapistOn: Bool { NoTherapist.on(pack, trySetting: repo.setting(NoTherapist.trySetting)) }

    /// Starts a child on the guide: one target with the gentle settings, the gentle words per game and goal, and a history line.
    @discardableResult
    func startGentle(_ profileId: String, soundId: String) -> Target? {
        guard var profile = repo.profile(profileId) else { return nil }
        let now = Dates.nowMs()
        let t = NoTherapist.target(pack, engine: engine, profile: profile, soundId: soundId, id: repo.newId(), now: now)
        repo.saveTarget(t)
        profile.settings = NoTherapist.settings(profile.settings, pack.noTherapist?.gentle ?? GentleStart())
        repo.saveProfile(profile)
        repo.addHistory(NoTherapist.history(pack, profileId: profileId, targetId: t.id, id: repo.newId(), now: now, tzOffsetMin: tzOffsetMin(ms: now)))
        changed()
        return t
    }
}

/// "Has a speech and language therapist given you targets?" with Yes and Not yet.
struct TherapistQuestion: View {
    let content: NoTherapistContent
    let answer: Bool?
    let onAnswer: (Bool) -> Void

    var body: some View {
        SectionTitle(content.question)
        HStack {
            Chip(content.yes, answer == true) { onAnswer(true) }
            Chip(content.notYet, answer == false) { onAnswer(false) }
        }
    }
}

/// "This app is for practice…": on every screen of the guide.
struct NoTherapistNotice: View {
    let content: NoTherapistContent

    var body: some View {
        CardBox {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: "info.circle.fill").font(.system(size: 22)).foregroundColor(Palette.primary).accessibilityHidden(true)
                Text(tr(content.notice)).font(.scaled(16)).foregroundColor(Palette.ink).frame(maxWidth: .infinity, alignment: .leading)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(.top, 12)
    }
}

/// What the app is for, then one sound the grown-up has noticed the child finds hard, and how the child will start.
struct NoTherapistGuide: View {
    @EnvironmentObject var app: AppState
    let content: NoTherapistContent
    let name: String
    @Binding var sound: String?

    var body: some View {
        ForEach(Array(content.about.enumerated()), id: \.offset) { _, line in
            Text(NoTherapist.text(line, name: name)).font(.scaled(17)).foregroundColor(Palette.ink)
                .frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true).padding(.top, 8)
        }
        SectionTitle(NoTherapist.text(content.pick, name: name))
        HelpText(content.pickHelp)
        SoundGrid(selected: Set([sound].compactMap { $0 }), targetableOnly: true) { id in sound = sound == id ? nil : id }
        if let sid = sound {
            let preview = NoTherapist.target(app.pack, engine: app.engine, profile: Profile(id: "preview", nickname: name, avatarId: "", createdAt: 0, updatedAt: 0),
                                             soundId: sid, id: "preview", now: 0)
            Text(NoTherapist.summary(app.pack, name: name, target: preview)).font(.scaled(16, weight: .semibold)).foregroundColor(Palette.ink)
                .frame(maxWidth: .infinity, alignment: .leading).fixedSize(horizontal: false, vertical: true).padding(.top, 10)
        }
    }
}

/// After adding a child: the question, then a setup code, the usual sound choice, or the guide.
struct GettingStartedScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    let initialAnswer: Bool?
    @State private var answer: Bool?
    @State private var answered = false
    @State private var sound: String?

    var body: some View {
        let _ = app.version
        if let profile = app.repo.profile(profileId), let c = app.pack.noTherapist {
            let shown = answered ? answer : initialAnswer
            AdultScaffold(title: c.title, onBack: { app.back() }) {
                // At the top, so it is seen without scrolling.
                NoTherapistNotice(content: c)
                TherapistQuestion(content: c, answer: shown) { answer = $0; answered = true }
                if shown == true {
                    HelpText(NoTherapist.text(c.yesHelp, name: profile.nickname))
                    Flow {
                        Button(tr("Scan or type a setup code")) { app.back(); app.go(.setupCodeScan(profileId)) }.buttonStyle(.borderedProminent)
                        Button(tr("Choose the sounds myself")) { app.back() }.buttonStyle(.bordered)
                    }
                    .frame(minHeight: 48)
                } else if shown == false {
                    NoTherapistGuide(content: c, name: profile.nickname, sound: $sound)
                    Button(tr(c.start)) {
                        if let s = sound { app.startGentle(profileId, soundId: s) }
                        app.back()
                    }
                    .buttonStyle(.borderedProminent).frame(minHeight: 48).padding(.top, 12).disabled(sound == nil)
                }
            }
        } else {
            Color.clear.onAppear { app.back() }
        }
    }
}
