import SwiftUI
import SpeechCore

// Coaching cards for the grown-up (Update Brief 4, 1.3): how a sound is made, cues to try, how to respond when a word
// doesn't sound right yet, and when to press With help rather than Correct. Opened from the Help button on the scoring
// bar (the game waits underneath), by itself the first time a sound is scored, and from Settings, Help for adults.
// Everything here is for adults only: games show it on the grown-up's bar, and the list sits behind the adult gate.
// Kept in step with the Android Coaching.kt.

extension AppState {
    /// True when cards should open by themselves the first time a sound is scored (on unless "Don't show again" was pressed).
    var coachingAutomatic: Bool { repo.setting(SettingKey.coachAuto) != "off" }

    /// True once a sound's card has been shown on this device.
    func coachingShown(_ soundId: String) -> Bool { repo.setting(SettingKey.coachShown(soundId)) != nil }

    func markCoachingShown(_ soundId: String) { repo.setSetting(SettingKey.coachShown(soundId), "1") }
}

/// Which card to open, and whether it opened by itself (then it offers "Don't show again").
struct CoachingRequest: Identifiable, Equatable {
    let soundId: String
    let automatic: Bool
    var id: String { soundId }
}

/// The card as a sheet: full screen on a phone, a wide panel on a tablet.
struct CoachingSheet: View {
    @EnvironmentObject var app: AppState
    @Environment(\.dismiss) private var dismiss
    let request: CoachingRequest
    var closeLabel = "Back to the game"

    var body: some View {
        VStack(spacing: 0) {
            ScrollView {
                if let card = Coaching.card(app.pack, soundId: request.soundId) {
                    CoachingCardBody(card: card).padding(20).frame(maxWidth: 640, alignment: .leading).frame(maxWidth: .infinity)
                }
            }
            VStack(spacing: 6) {
                Button { dismiss() } label: {
                    Text(closeLabel).font(.scaled(18, weight: .semibold)).frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.borderedProminent).tint(Theme.brand)
                if request.automatic {
                    Button(tr("Don't show cards by themselves again")) {
                        app.repo.setSetting(SettingKey.coachAuto, "off")
                        dismiss()
                    }
                    .frame(minHeight: 44)
                }
            }
            .padding(.horizontal, 20).padding(.vertical, 12)
            .frame(maxWidth: 640).frame(maxWidth: .infinity)
            .background(Color.white.ignoresSafeArea())
        }
        .background(Palette.bg.ignoresSafeArea())
        .onAppear {
            app.voice.stop()
            app.markCoachingShown(request.soundId)
        }
    }
}

struct CoachingCardBody: View {
    @EnvironmentObject var app: AppState
    let card: Coaching.Card

    var body: some View {
        let sound = app.pack.soundById[card.soundId]
        VStack(alignment: .leading, spacing: 4) {
            Text(trf("How to help with {sound}", ("sound", sound?.label ?? card.soundId))).font(.scaled(24, weight: .heavy)).foregroundColor(Palette.ink)
            if card.general { MetaText("General tips: this sound has no card of its own yet.") }
            ViewThatFits(in: .horizontal) {
                HStack(alignment: .top, spacing: 16) {
                    mouth.frame(width: 200)
                    made.frame(minWidth: 260, alignment: .leading)
                }
                VStack(alignment: .leading, spacing: 4) {
                    mouth.frame(maxWidth: .infinity)
                    made
                }
            }
            .padding(.top, 10)
            heading("Cues to try")
            ForEach(Array(card.cues.enumerated()), id: \.offset) { _, cue in
                Text("• " + tr(cue)).font(.scaled(17)).foregroundColor(Palette.ink).padding(.vertical, 2)
            }
            heading("If it doesn't sound right yet")
            Text(tr(card.respond)).font(.scaled(17)).foregroundColor(Palette.ink)
            heading("Correct or With help?")
            Text(tr(card.scoring)).font(.scaled(17)).foregroundColor(Palette.ink)
            if card.draft {
                Text(tr("Draft wording, waiting for review by a speech and language therapist."))
                    .font(.scaled(13)).foregroundColor(Palette.muted).padding(.top, 14)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var made: some View {
        VStack(alignment: .leading, spacing: 4) {
            heading("How it's made")
            Text(tr(card.howMade)).font(.scaled(17)).foregroundColor(Palette.ink).fixedSize(horizontal: false, vertical: true)
        }
    }

    private func heading(_ text: String) -> some View {
        Text(tr(text)).font(.scaled(18, weight: .bold)).foregroundColor(Palette.ink).padding(.top, 14).padding(.bottom, 2)
    }

    /// The side-view mouth picture, or an empty frame until the speech and language therapy lead supplies it.
    @ViewBuilder private var mouth: some View {
        let sound = app.pack.soundById[card.soundId]
        let shape = RoundedRectangle(cornerRadius: 20, style: .continuous)
        if let ref = card.mouth, let img = Media.shared.image(ref: ref) {
            Image(uiImage: img).resizable().interpolation(.high).scaledToFit().frame(height: 200)
                .background(shape.fill(Color.white)).clipShape(shape)
                .accessibilityLabel(tr("Side view of the mouth making this sound"))
        } else {
            VStack(spacing: 6) {
                if let emoji = sound?.card?.emoji ?? sound?.emoji { Picture(emoji, size: 56) }
                Text(tr("Mouth picture coming soon")).font(.scaled(14)).foregroundColor(Palette.muted).multilineTextAlignment(.center)
            }
            .padding(12).frame(maxWidth: .infinity, minHeight: 150)
            .background(shape.fill(Color.white)).overlay(shape.stroke(Theme.line, lineWidth: 1))
        }
    }
}

/// Settings, Help for adults: every sound's card, and whether cards open by themselves the first time.
struct CoachingCardsScreen: View {
    @EnvironmentObject var app: AppState
    @State private var open: CoachingRequest?

    var body: some View {
        let _ = app.version
        AdultScaffold(title: "Help for adults", onBack: { app.back() }) {
            HelpText("A short card for each sound: how it's made, cues to try, what to say when a word doesn't sound right yet, and when to press With help. In a game, tap Help on the grown-up's buttons to see the card for the word on screen.")
            SwitchRow(label: "Show a card the first time you score a sound", isOn: app.coachingAutomatic,
                      help: "The game waits while the card is open.") { on in
                app.repo.setSetting(SettingKey.coachAuto, on ? nil : "off")
                app.changed()
            }
            SectionTitle("Sounds")
            ForEach(Coaching.listed(app.pack), id: \.id) { s in
                CardBox(onTap: { open = CoachingRequest(soundId: s.id, automatic: false) }) {
                    HStack(spacing: 12) {
                        Picture(s.emoji, size: 40)
                        Text(s.label).font(.scaled(17, weight: .bold)).foregroundColor(Palette.ink)
                        Spacer()
                        Image(systemName: "chevron.right").foregroundColor(Palette.muted)
                    }
                }
            }
        }
        .sheet(item: $open) { r in CoachingSheet(request: r, closeLabel: "Close").environmentObject(app) }
        .onAppear {
            if let s = app.coachOnOpen { app.coachOnOpen = nil; open = CoachingRequest(soundId: s, automatic: false) }
        }
    }
}
