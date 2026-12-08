import SpeechCore
import SwiftUI

// Milestone certificates and "Mark this sound as achieved" (Update Brief 4, 2.10). Adults only: the list is reached
// from the child's profile, and a sound is marked as achieved from its own settings page. A certificate is an A4 page,
// sideways, with the child's first name, their character and the achievement, to print or share as a PDF.
// Kept in step with the Android CertificatesScreen.kt.

extension AppState {
    /// Everything the child has earned a certificate for, newest first.
    func certificates(_ profileId: String) -> [Certificates.Certificate] {
        Certificates.all(pack, targets: repo.targets(profileId), sessions: repo.sessionsFor(profileId), trials: repo.trials(profileId),
                         away: repo.awayTrials(profileId), tzOffsetMin: tzOffsetMin())
    }

    /// Moves a sound to the Achieved list and notes it in the history. All of its practice stays. Returns its certificate's id.
    @discardableResult
    func markAchieved(_ profileId: String, _ t: Target) -> String {
        let now = Dates.nowMs()
        repo.saveTarget(Certificates.markAchieved(t, now: now))
        repo.addHistory(TargetHistoryEntry(id: repo.newId(), profileId: profileId, targetId: t.id, description: Certificates.achievedHistory(pack, t),
                                           origin: .manual, at: now, tzOffsetMin: tzOffsetMin(ms: now)))
        changed()
        return "ach:\(t.id)"
    }

    /// Why an achieved sound can't go back to practice just now, or nil when it can.
    func practiseAgainBlocked(_ profileId: String, _ t: Target) -> String? {
        let active = repo.targets(profileId).filter(\.active)
        if active.count >= Target.maxActive { return "A child can have up to \(Target.maxActive) active sounds. Turn one off first." }
        if active.contains(where: { $0.soundId == t.soundId && $0.position == t.position }) { return "This sound is already being practised in that position." }
        return nil
    }

    /// Back from the Achieved list to practise again, noted in the history.
    func practiseAgain(_ profileId: String, _ t: Target) {
        let now = Dates.nowMs()
        repo.saveTarget(Certificates.practiseAgain(t))
        repo.addHistory(TargetHistoryEntry(id: repo.newId(), profileId: profileId, targetId: t.id, description: Certificates.practiseAgainHistory(pack, t),
                                           origin: .manual, at: now, tzOffsetMin: tzOffsetMin(ms: now)))
        changed()
    }

    /// The printable page, with the child's character and the prize drawn in.
    func certificateHtml(appName: String, _ profile: Profile, _ c: Certificates.Certificate) -> String {
        let a = avatar(profile.avatarId)
        return Certificates.html(appName: appName, nickname: profile.nickname, c, character: certificateDataUrl(Media.shared.assetName(a.emoji)),
                                 characterEmoji: a.emoji, prize: certificateDataUrl(prizeArt(c)))
    }
}

/// The caterpillar game's own picture, used for caterpillar certificates.
private let caterpillarArt = "game_caterpillar"

private func certificateDataUrl(_ name: String?) -> String? {
    name.flatMap { Media.shared.imageData(named: $0) }.map { "data:image/webp;base64," + $0.base64EncodedString() }
}

/// The prize's picture file: the vehicle's drawing, the caterpillar game's picture, or the trophy sticker.
private func prizeArt(_ c: Certificates.Certificate) -> String? {
    switch c.kind {
    case .vehicle: return c.picture
    case .caterpillar: return Media.shared.image(named: caterpillarArt) != nil ? caterpillarArt : Media.shared.assetName(c.picture)
    case .achieved: return Media.shared.assetName(c.picture)
    }
}

private struct PrizePicture: View {
    let c: Certificates.Certificate
    let size: CGFloat
    var body: some View {
        switch c.kind {
        case .vehicle:
            if Media.shared.image(named: c.picture) != nil { Art(name: c.picture).frame(width: size, height: size) } else { Picture(c.emoji, size: size) }
        case .caterpillar:
            if Media.shared.image(named: caterpillarArt) != nil { Art(name: caterpillarArt).frame(width: size, height: size) } else { Picture(c.picture, size: size) }
        case .achieved:
            Picture(c.picture, size: size)
        }
    }
}

struct CertificatesScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String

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
        let list = app.certificates(profileId)
        let first = WeeklySummary.firstName(profile.nickname)
        AdultScaffold(title: "Certificates", onBack: { app.back() }) {
            HelpText(trf("A certificate to print or share for each vehicle {first} unlocks, each caterpillar they finish and each sound you mark as achieved. It shows {first}'s first name, their character and the achievement.", ("first", first)))
                .padding(.top, 12)
            if list.isEmpty {
                Text(trf("No certificates yet. The first one comes with {first}'s first vehicle, at {wordsEach} words.", ("first", first), ("wordsEach", VehicleRules.wordsEach)))
                    .font(.scaled(17)).foregroundColor(Palette.ink).padding(.top, 12)
            }
            ForEach(list) { c in
                CardBox(onTap: { app.go(.certificate(profileId, c.id)) }) {
                    HStack(spacing: 12) {
                        PrizePicture(c: c, size: 52)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(c.label).font(.scaled(18, weight: .semibold)).foregroundColor(Palette.ink)
                            MetaText(Certificates.longDate(c.day))
                        }
                        Spacer()
                        Image(systemName: "chevron.right").foregroundColor(Palette.muted)
                    }
                }
            }
        }
        .onAppear { if !app.adultUnlocked { app.home() } }
    }
}

struct CertificateScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    let certId: String
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        let _ = app.version
        if let profile = app.repo.profile(profileId), let c = app.certificates(profileId).first(where: { $0.id == certId }) {
            content(profile, c)
        } else {
            Color.clear.onAppear { app.back() }
        }
    }

    @ViewBuilder
    private func content(_ profile: Profile, _ c: Certificates.Certificate) -> some View {
        let first = WeeklySummary.firstName(profile.nickname)
        let appName = Bundle.main.object(forInfoDictionaryKey: "CFBundleDisplayName") as? String ?? "Speech Practice"
        let file = Exporter.safeName(first) + "-certificate-" + c.day
        AdultScaffold(title: "Certificate", onBack: { app.back() }) {
            CardBox {
                VStack(spacing: 6) {
                    Text(Certificates.heading.uppercased()).font(.scaled(16, weight: .black)).kerning(4).foregroundColor(Theme.brandDark)
                    // The certificate itself is the child's, so it stays in English (Update Brief 4, 3.4).
                    Text("Well done, \(first)!").font(.scaled(30, weight: .black)).foregroundColor(Palette.ink).multilineTextAlignment(.center)
                    HStack(spacing: 24) {
                        AvatarBubble(avatar: app.avatar(profile.avatarId), size: 96)
                        PrizePicture(c: c, size: 96)
                    }
                    .padding(.vertical, 12)
                    Text(c.sentence(first)).font(.scaled(20, weight: .bold)).foregroundColor(Palette.ink).multilineTextAlignment(.center)
                    Text(Certificates.longDate(c.day)).font(.scaled(16)).foregroundColor(Palette.muted)
                }
                .frame(maxWidth: .infinity).padding(.vertical, 8)
            }
            .padding(.top, 12)
            Flow {
                Button(tr("Print")) {
                    busy = true
                    Exporter.print(html: app.certificateHtml(appName: appName, profile, c), jobName: "Certificate", footer: "", landscape: true) { ok in
                        busy = false
                        if !ok { error = "Printing isn't available on this device. Try Share as a PDF." }
                    }
                }
                .buttonStyle(.borderedProminent)
                Button(tr("Share as a PDF")) {
                    busy = true
                    Exporter.sharePdf(html: app.certificateHtml(appName: appName, profile, c), fileName: file + ".pdf", footer: "", landscape: true) { ok in
                        busy = false
                        if !ok { error = "The certificate couldn't be made. Try Print and choose \"Save as PDF\"." }
                    }
                }
                .buttonStyle(.bordered)
            }
            .disabled(busy).frame(minHeight: 48).padding(.top, 8)
            if busy { ProgressView().padding(.top, 8) }
            HelpText(trf("An A4 page, sideways. It shows {first}'s first name only.", ("first", first)))
        }
        .onAppear { if !app.adultUnlocked { app.home() } }
        .alert(error ?? "", isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) { Button(tr("OK")) { error = nil } }
    }
}

/// On the child's profile: sounds marked as achieved, each with its certificate and "Practise again", and all certificates.
struct AchievedSection: View {
    @EnvironmentObject var app: AppState
    let profile: Profile
    let targets: [Target]
    let onMessage: (String) -> Void

    var body: some View {
        let _ = app.version
        let achieved = targets.filter { $0.status == .achieved }
        let count = app.certificates(profile.id).count
        SectionTitle(trf("Achieved ({count})", ("count", achieved.count)))
        if achieved.isEmpty {
            HelpText(trf("When {name} can say a sound well, open it and choose \"Mark this sound as achieved\". It moves here with all its practice kept, and you can make a certificate.", ("name", profile.nickname)))
        }
        ForEach(achieved) { t in
            CardBox {
                Text(ReportHtml.targetLabel(app.pack, t)).font(.scaled(18, weight: .semibold)).foregroundColor(Palette.ink)
                if let at = t.achievedAt { MetaText("Achieved " + Certificates.longDate(Dates.localDay(at, app.tzOffsetMin(ms: at)))) }
                HStack {
                    Button(tr("Certificate")) { app.go(.certificate(profile.id, "ach:\(t.id)")) }.buttonStyle(.bordered).frame(minHeight: 48)
                    Button(tr("Practise again")) {
                        if let blocked = app.practiseAgainBlocked(profile.id, t) { onMessage(blocked) } else { app.practiseAgain(profile.id, t) }
                    }
                    .frame(minHeight: 48)
                }
                .padding(.top, 4)
            }
        }
        Button(count == 0 ? "Certificates" : "Certificates (\(count))") { app.go(.certificates(profile.id)) }
            .buttonStyle(.bordered).frame(minHeight: 48).padding(.top, 4)
    }
}
