import SwiftUI
import UIKit
import SpeechCore

// Practice away from the screen (Update Brief 4, 2.2). Grown-ups only: word hunts by room, routine cards with sentences
// to say, and a fridge sheet to print in colour or black and white to colour in, all from the child's own words. After an
// activity, "Log it" adds the words to the child's practice: they count towards the daily goal, stars and vehicles, and
// are tagged "Away from the screen" in reports. Kept in step with the Android AwayScreen.kt.

extension AppState {
    /// The words a target uses away from the screen: the child's own word list for that sound, as single words.
    func awayWords(_ profile: Profile) -> (Target) -> [PackItem] {
        { [engine] t in
            var w = t
            w.level = .words
            return engine.itemsFor(w, ageBand: profile.ageBand)
        }
    }
}

/// On the grown-ups' home screen: the "Away from the screen" section, with a button for each child who has sounds.
struct AwaySection: View {
    @EnvironmentObject var app: AppState
    let profiles: [Profile]

    var body: some View {
        let _ = app.version
        let ready = app.pack.away == nil ? [] : profiles.filter { $0.archivedAt == nil && !AwayFromScreen.usableTargets(app.repo.targets($0.id)).isEmpty }
        if !ready.isEmpty {
            SectionTitle("Away from the screen")
            HelpText("Word hunts, routine cards and a fridge sheet to do together in everyday life, using each child's own words.")
            Flow {
                ForEach(ready) { p in
                    Button { app.go(.away(p.id)) } label: {
                        Label(ready.count == 1 ? trf("Ideas for {name}", ("name", p.nickname)) : p.nickname, systemImage: "figure.walk").frame(minHeight: 36)
                    }
                    .buttonStyle(.bordered)
                }
            }
        }
    }
}

private enum AwayTab: String, CaseIterable {
    case hunts = "Word hunts", routines = "Routine cards", fridge = "Fridge sheet"
}

/// What "Log it" was pressed on: the activity's name, the sounds it can be logged for, and the words it suggested.
private struct LogFor: Identifiable {
    let id = UUID()
    let activity: String
    let targets: [Target]
    let suggested: Int
}

/// A seed that stays the same between launches (Swift's own string hash changes every launch).
private func stableSeed(_ s: String) -> UInt64 {
    var h: UInt64 = 0xCBF2_9CE4_8422_2325
    for b in s.utf8 { h = (h ^ UInt64(b)) &* 0x0000_0100_0000_01B3 }
    return h
}

private let sheetFailed = "The sheet couldn't be made. Try again, or use Print and choose Save as PDF."

struct AwayScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    @State private var tab = AwayTab.hunts
    @State private var shuffle = 0
    @State private var logging: LogFor?
    @State private var logged: String?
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
        let targets = AwayFromScreen.usableTargets(app.repo.targets(profileId))
        // The same ideas all week (so a printed sheet matches the screen), with "Different ideas" for a fresh set.
        let weekStart = Dates.weekStart(app.today())
        let set = ideas(profile, targets, weekStart: weekStart)
        let hunts = set.0, routines = set.1, fridge = set.2

        AdultScaffold(title: "Away from the screen", onBack: { app.back() }) {
            HStack(spacing: 12) {
                AvatarBubble(avatar: app.avatar(profile.avatarId), size: 48)
                VStack(alignment: .leading, spacing: 2) {
                    Text(trf("Ideas for {name}", ("name", profile.nickname))).font(.scaled(20, weight: .bold)).foregroundColor(Palette.ink)
                    MetaText(targets.map { ReportHtml.targetLabel(app.pack, $0) }.joined(separator: "; "))
                }
            }
            .padding(.top, 12)
            if targets.isEmpty {
                HelpText(trf("{name} needs a sound practised in words for these ideas. Single sounds and listening games are practised in the app.", ("name", profile.nickname)))
            } else {
                HelpText(trf("Do these together in everyday life. Afterwards, tap Log it to add the words to {name}'s practice: they count towards the daily goal, stars and vehicles.", ("name", profile.nickname)))
                Flow { ForEach(AwayTab.allCases, id: \.self) { t in Chip(t.rawValue, tab == t) { tab = t } } }.padding(.vertical, 4)
                switch tab {
                case .hunts:
                    if hunts.isEmpty { HelpText(trf("There aren't enough of {name}'s words in any one room for a word hunt. Try the routine cards or the fridge sheet.", ("name", profile.nickname))) }
                    ForEach(Array(hunts.enumerated()), id: \.offset) { _, h in
                        CardBox {
                            HStack(alignment: .center, spacing: 10) {
                                Text(h.room.emoji).font(.system(size: 30))
                                Text(AwayFromScreen.huntText(app.pack, h)).font(.scaled(18, weight: .bold)).foregroundColor(Palette.ink)
                            }
                            MetaText("Ideas if you get stuck:")
                            WordRow(words: h.ideas)
                            logButton { logging = LogFor(activity: "Word hunt: \(h.room.name)", targets: [h.target], suggested: h.count) }
                        }
                    }
                case .routines:
                    ForEach(Array(routines.enumerated()), id: \.offset) { _, c in
                        CardBox {
                            HStack(spacing: 10) {
                                Text(c.routine.emoji).font(.system(size: 30))
                                Text(tr(c.routine.name)).font(.scaled(19, weight: .bold)).foregroundColor(Palette.ink)
                            }
                            WordRow(words: c.words)
                            MetaText("Things to say:")
                            ForEach(c.sentences, id: \.self) { s in Text("• \(s)").font(.scaled(17)).foregroundColor(Palette.ink).padding(.vertical, 2) }
                            logButton { logging = LogFor(activity: "Routine card: \(c.routine.name)", targets: targets, suggested: c.words.count) }
                        }
                    }
                case .fridge:
                    CardBox {
                        Text(tr("This week's words")).font(.scaled(19, weight: .bold)).foregroundColor(Palette.ink)
                        HelpText(trf("An A4 page of {count} words with pictures and a tick box for each day. Pin it up and tick a box each time you practise a word.", ("count", fridge.count)))
                        WordRow(words: fridge)
                        Text(tr("In colour")).font(.scaled(16, weight: .semibold)).padding(.top, 8)
                        sheetButtons(profile, targets: targets, words: fridge, weekStart: weekStart, colour: true)
                        Text(tr("Black and white, to colour in")).font(.scaled(16, weight: .semibold)).padding(.top, 8)
                        sheetButtons(profile, targets: targets, words: fridge, weekStart: weekStart, colour: false)
                        if busy { ProgressView().padding(.top, 8) }
                        logButton { logging = LogFor(activity: "Fridge sheet", targets: targets, suggested: fridge.count) }
                    }
                }
                Button { shuffle += 1 } label: { Label(tr("Different ideas"), systemImage: "dice").frame(minHeight: 36) }
                    .buttonStyle(.bordered).padding(.top, 10)
            }
        }
        .onAppear { if !app.adultUnlocked { app.home() } }
        .sheet(item: $logging) { l in
            AwayLogSheet(profile: profile, request: l, onCancel: { logging = nil }) { message in logging = nil; logged = message }
                .environmentObject(app)
        }
        .alert(logged ?? "", isPresented: Binding(get: { logged != nil }, set: { if !$0 { logged = nil } })) { Button(tr("OK")) { logged = nil } }
        .alert(error ?? "", isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) { Button(tr("OK")) { error = nil } }
    }

    /// This week's word hunts, routine cards and fridge words, the same each time the screen is drawn.
    private func ideas(_ profile: Profile, _ targets: [Target], weekStart: String) -> ([AwayFromScreen.WordHunt], [AwayFromScreen.RoutineCard], [PackItem]) {
        let words = app.awayWords(profile)
        let seed = stableSeed("\(profileId)|\(weekStart)|\(shuffle)")
        var r1 = Rng(seed: seed), r2 = Rng(seed: seed &+ 1), r3 = Rng(seed: seed &+ 2)
        return (AwayFromScreen.wordHunts(app.pack, targets, words: words, using: &r1),
                AwayFromScreen.routineCards(app.pack, targets, words: words, using: &r2),
                AwayFromScreen.fridgeWords(targets, words: words, using: &r3))
    }

    private func logButton(_ action: @escaping () -> Void) -> some View {
        Button(tr("Log it"), action: action).buttonStyle(.borderedProminent).frame(minHeight: 48).padding(.top, 6)
    }

    private func sheetButtons(_ profile: Profile, targets: [Target], words: [PackItem], weekStart: String, colour: Bool) -> some View {
        HStack(spacing: 8) {
            Button(tr("Share")) {
                makeSheet(profile, targets: targets, words: words, weekStart: weekStart, colour: colour) { html in
                    let file = Exporter.safeName(profile.nickname) + (colour ? "-fridge-sheet.pdf" : "-colour-in-sheet.pdf")
                    Exporter.sharePdf(html: html, fileName: file, footer: "Practice sheet") { ok in busy = false; if !ok { error = sheetFailed } }
                }
            }
            .buttonStyle(.borderedProminent).disabled(busy)
            Button(tr("Print")) {
                makeSheet(profile, targets: targets, words: words, weekStart: weekStart, colour: colour) { html in
                    Exporter.print(html: html, jobName: colour ? "Fridge sheet" : "Fridge sheet to colour in", footer: "Practice sheet") { ok in
                        busy = false
                        if !ok { error = "Printing isn't available on this device." }
                    }
                }
            }
            .buttonStyle(.bordered).disabled(busy)
        }
        .frame(minHeight: 48)
    }

    /// Builds the sheet's page away from the main thread (tracing outlines takes a moment), then hands it back.
    private func makeSheet(_ profile: Profile, targets: [Target], words: [PackItem], weekStart: String, colour: Bool, then: @escaping (String) -> Void) {
        busy = true
        let pack = app.pack
        let appName = Bundle.main.object(forInfoDictionaryKey: "CFBundleDisplayName") as? String ?? "Speech Practice"
        let refs = words.map(\.image)
        DispatchQueue.global(qos: .userInitiated).async {
            var pictures: [String: String] = [:]
            for ref in refs { pictures[ref] = colour ? FridgePictures.colour(ref) : FridgePictures.outline(ref) }
            let html = AwayFromScreen.fridgeHtml(appName: appName, child: profile.nickname, pack: pack, targets: targets, words: words, colour: colour,
                                                 weekOf: weekStart) { pictures[$0.image] }
            DispatchQueue.main.async { then(html) }
        }
    }
}

/// Word pictures with their names, wrapping onto more lines on a narrow screen.
private struct WordRow: View {
    let words: [PackItem]
    var body: some View {
        Flow {
            ForEach(words) { w in
                VStack(spacing: 2) {
                    PictureCard(ref: w.image, size: 64)
                    Text(w.text).font(.scaled(14)).foregroundColor(Palette.ink).multilineTextAlignment(.center).lineLimit(2)
                }
                .frame(width: 76)
            }
        }
        .padding(.vertical, 6)
    }
}

/// "Log it": which sound (if there's a choice), how many words, and optionally how they went.
private struct AwayLogSheet: View {
    @EnvironmentObject var app: AppState
    let profile: Profile
    let request: LogFor
    let onCancel: () -> Void
    let onSaved: (String) -> Void
    @State private var targetId = ""
    @State private var words = 1
    @State private var correct = 0
    @State private var withHelp = 0
    @State private var notYet = 0

    private var two: Bool { profile.settings.scoringButtons == .two }
    private var log: AwayFromScreen.Log { .init(words: words, correct: correct, withHelp: two ? 0 : withHelp, notYet: notYet) }

    var body: some View {
        let room = words - log.scored
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 4) {
                    if request.targets.count > 1 {
                        Text(tr("Which sound?")).font(.scaled(16, weight: .semibold))
                        Flow { ForEach(request.targets) { t in Chip(ReportHtml.targetLabel(app.pack, t), targetId == t.id) { targetId = t.id } } }
                    }
                    StepperRow(label: "Words practised", value: words, range: 1...AwayFromScreen.maxLogWords, step: 1) { n in
                        words = n
                        correct = min(correct, n)
                        withHelp = min(withHelp, n - correct)
                        notYet = min(notYet, n - correct - withHelp)
                    }
                    Text(tr("How did they go? (optional)")).font(.scaled(16, weight: .semibold)).padding(.top, 8)
                    StepperRow(label: "Correct", value: correct, range: 0...(correct + room), step: 1) { correct = $0 }
                    if !two { StepperRow(label: "With help", value: withHelp, range: 0...(withHelp + room), step: 1) { withHelp = $0 } }
                    StepperRow(label: "Not yet", value: notYet, range: 0...(notYet + room), step: 1) { notYet = $0 }
                    HelpText(log.scored == 0 ? "Leave these at 0 if you didn't keep count." : "\(room) word\(room == 1 ? "" : "s") not scored.")
                }
                .padding(16)
            }
            .background(Palette.bg.ignoresSafeArea())
            .navigationTitle(trf("Log it: {activity}", ("activity", request.activity))).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(tr("Cancel"), action: onCancel) }
                ToolbarItem(placement: .confirmationAction) { Button(tr("Save")) { save() }.disabled(!log.valid) }
            }
        }
        .onAppear {
            if targetId.isEmpty { targetId = request.targets.first?.id ?? "" }
            words = min(max(request.suggested, 1), AwayFromScreen.maxLogWords)
        }
    }

    private func save() {
        guard let target = request.targets.first(where: { $0.id == targetId }) else { return }
        let now = Dates.nowMs()
        let sessionId = app.repo.newId()
        let session = AwayFromScreen.session(id: sessionId, profileId: profile.id, now: now, log: log, scoring: profile.settings.scoringButtons,
                                             appVersion: app.appVersion, contentVersion: app.pack.version)
        let trials = AwayFromScreen.trials(log, activity: request.activity, target: target, sessionId: sessionId, now: now,
                                           tzOffsetMin: app.tzOffsetMin(ms: now)) { app.repo.newId() }
        guard !trials.isEmpty else { return }
        app.repo.importHistory([session], trials)
        // Rewards for effort: a star for every word, and the daily goal sticker if this reaches it. No game sticker.
        let before = app.repo.rewards(profile.id)
        let res = app.rewards.applyGame(before, trialsCompleted: trials.count, finished: false, todayTrials: app.repo.trialsSince(profile.id, app.startOfTodayMs()),
                                        dailyGoal: profile.settings.dailyGoal, today: app.today())
        app.repo.saveRewards(res.state)
        app.changed()
        let n = trials.count
        onSaved("Logged \(n) word\(n == 1 ? "" : "s") for \(profile.nickname): \(n) more star\(n == 1 ? "" : "s")."
                + (res.goalSticker != nil ? " \(profile.nickname) reached today's goal and won a sticker!" : ""))
    }
}

/// Pictures for the fridge sheet, as data: URLs the PDF can hold: the illustration itself in colour, or its outline in
/// black on white to colour in (traced on the device by Outline, at most 256 pixels across).
enum FridgePictures {
    private static let side = 256

    static func colour(_ ref: String) -> String? {
        Media.shared.assetName(ref).flatMap { Media.shared.imageData(named: $0) }.map { "data:image/webp;base64," + $0.base64EncodedString() }
    }

    static func outline(_ ref: String) -> String? {
        guard let data = Media.shared.assetName(ref).flatMap({ Media.shared.imageData(named: $0) }),
              let cg = UIImage(data: data)?.cgImage, cg.width > 0, cg.height > 0 else { return nil }
        let scale = Double(side) / Double(max(cg.width, cg.height))
        let w = max(1, Int((Double(cg.width) * scale).rounded())), h = max(1, Int((Double(cg.height) * scale).rounded()))
        var rgba = [UInt8](repeating: 255, count: w * h * 4)
        let space = CGColorSpaceCreateDeviceRGB()
        let drawn: Bool = rgba.withUnsafeMutableBytes { buf in
            guard let ctx = CGContext(data: buf.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: space,
                                      bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue) else { return false }
            // White first, so see-through parts of the picture come out white.
            ctx.setFillColor(UIColor.white.cgColor)
            ctx.fill(CGRect(x: 0, y: 0, width: w, height: h))
            ctx.interpolationQuality = .high
            ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
            return true
        }
        guard drawn else { return nil }
        var argb = [UInt32](repeating: 0, count: w * h)
        for i in 0..<(w * h) {
            argb[i] = 0xFF00_0000 | UInt32(rgba[i * 4]) << 16 | UInt32(rgba[i * 4 + 1]) << 8 | UInt32(rgba[i * 4 + 2])
        }
        let lines = Outline.trace(argb, width: w, height: h)
        var out = [UInt8](repeating: 255, count: w * h * 4)
        for i in 0..<(w * h) {
            let v = UInt8(lines[i] & 0xFF)
            out[i * 4] = v; out[i * 4 + 1] = v; out[i * 4 + 2] = v
        }
        let png: Data? = out.withUnsafeMutableBytes { buf in
            guard let ctx = CGContext(data: buf.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: space,
                                      bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue), let img = ctx.makeImage() else { return nil }
            return UIImage(cgImage: img).pngData()
        }
        return png.map { "data:image/png;base64," + $0.base64EncodedString() }
    }
}
