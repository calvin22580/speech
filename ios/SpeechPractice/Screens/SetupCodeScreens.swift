import AVFoundation
import CoreImage
import CoreImage.CIFilterBuiltins
import SpeechCore
import SwiftUI
import UIKit

// Update Brief 4, 1.1: therapist setup codes. A therapist (or teacher) builds a child's sounds and settings with the
// same screens as for a child, and the app turns them into a QR code and a code to type. A family scans or types it on
// their own device. Everything travels inside the code, so nothing needs the internet, and the code holds no name.

/// QR patterns, made on the device with Core Image.
enum QrCodes {
    /// The squares of the QR code for `text`, without its white margin.
    static func modules(_ text: String) -> [[Bool]] {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "M"
        guard let image = filter.outputImage,
              let cg = CIContext(options: [.useSoftwareRenderer: true]).createCGImage(image, from: image.extent) else { return [] }
        let w = cg.width, h = cg.height
        guard w > 0, h > 0,
              let ctx = CGContext(data: nil, width: w, height: h, bitsPerComponent: 8, bytesPerRow: 0, space: CGColorSpaceCreateDeviceGray(),
                                  bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return [] }
        ctx.interpolationQuality = .none
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h))
        guard let data = ctx.data else { return [] }
        let row = ctx.bytesPerRow
        let px = data.bindMemory(to: UInt8.self, capacity: row * h)
        // The bitmap's first row in memory is the top of the picture.
        var grid = (0..<h).map { y in (0..<w).map { x in px[y * row + x] < 128 } }
        // Core Image adds a white margin; the drawing code adds its own, so take this one off.
        while let first = grid.first, !first.contains(true) { grid.removeFirst() }
        while let last = grid.last, !last.contains(true) { grid.removeLast() }
        guard !grid.isEmpty else { return [] }
        let left = grid.map { $0.firstIndex(of: true) ?? Int.max }.min() ?? 0
        let right = grid.map { $0.lastIndex(of: true) ?? -1 }.max() ?? 0
        guard left <= right else { return [] }
        grid = grid.map { Array($0[left...right]) }
        // A QR code has its three corner squares top left, top right and bottom left. If the bottom right has one
        // instead, the picture came out upside down, so turn it the right way.
        let n = grid.count
        if n > 7, grid[n - 1][(n - 7)...].allSatisfy({ $0 }), !grid[0][(n - 7)...].allSatisfy({ $0 }) { grid.reverse() }
        return grid
    }
}

private extension Target {
    var asSetup: SetupTarget {
        SetupTarget(soundId: soundId, position: position, level: level, mode: promptMode, syllables: syllables, excludedSounds: excludedSounds,
                    carrierStemId: carrierStemId, weight: weight, listenFirst: listenFirst)
    }
}

private func capitalised(_ s: String) -> String { s.prefix(1).uppercased() + s.dropFirst() }

// MARK: - "For therapists and teachers": make a code

struct SetupCodeCreateScreen: View {
    @EnvironmentObject var app: AppState
    @State private var note = ""
    @State private var name = ""
    @State private var loaded = false
    @State private var picking = false
    @State private var pickedDate = Date()
    @State private var clearing = false
    @State private var epoch = 0

    private func saveSettings(_ d: Profile, _ change: (inout ProfileSettings) -> Void) {
        var c = d
        change(&c.settings)
        app.repo.saveProfile(c)
        app.changed()
    }

    var body: some View {
        let _ = app.version
        let draft = app.setupDraft()
        let targets = app.repo.targets(draft.id).filter(\.active)
        let listening = ListeningPlan.decode(app.repo.setting(ListeningRules.planKey(draft.id)))
        let review = app.repo.setting(DraftKey.review)
        let s = draft.settings
        let ready = !targets.isEmpty || listening.ready

        AdultScaffold(title: "For therapists and teachers", onBack: { app.back() }) {
            SectionTitle("Create setup code")
            HelpText("Choose a child's sounds and settings here, then give the family a QR code to scan or a code to type. Everything travels inside the code, so it works without the internet. No name or personal details go in the code.")

            SectionTitle(trf("Sounds – Production ({count} of {maxActive})", ("count", targets.count), ("maxActive", Target.maxActive)))
            if targets.isEmpty { HelpText("No sounds yet.") }
            ForEach(targets) { t in
                CardBox(onTap: { app.go(.targetEditor(draft.id, t.id)) }) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(ReportHtml.targetLabel(app.pack, t)).font(.scaled(18, weight: .semibold)).foregroundColor(Palette.ink)
                            MetaText(SetupText.target(app.pack, t.asSetup))
                        }
                        Spacer()
                        Image(systemName: "chevron.right").foregroundColor(Palette.muted)
                    }
                }
            }
            Button(tr("Add a sound")) { app.go(.targetEditor(draft.id, nil)) }.buttonStyle(.borderedProminent).disabled(targets.count >= Target.maxActive)

            ListeningSettings(profile: draft, forCode: true).id(epoch)

            SectionTitle("Practice settings")
            StepperRow(label: "Words per game", value: s.trialsPerGame, range: 10...50, step: 5) { v in saveSettings(draft) { $0.trialsPerGame = v } }
            Text(tr("Say each word")).font(.scaled(16)).padding(.top, 6)
            HStack {
                ForEach([1, 3, 5], id: \.self) { n in Chip(n == 1 ? "Once" : "\(n) times", s.repetitions == n) { saveSettings(draft) { $0.repetitions = n } } }
            }
            StepperRow(label: "Daily goal", value: s.dailyGoal, range: 20...200, step: 10, help: "Words per day.") { v in saveSettings(draft) { $0.dailyGoal = v } }
            Text(tr("Scoring buttons")).font(.scaled(16)).padding(.top, 6)
            HStack {
                Chip("Correct / With help / Not yet", s.scoringButtons == .three) { saveSettings(draft) { $0.scoringButtons = .three } }
                Chip("Correct / Not yet", s.scoringButtons == .two) { saveSettings(draft) { $0.scoringButtons = .two } }
            }

            SectionTitle("For the family (optional)")
            Text(tr("A note to the family")).font(.scaled(16, weight: .semibold))
            TextEditor(text: $note).accessibilityLabel(tr("A note to the family"))
                .frame(minHeight: 100)
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(Color(hex: 0xCBD2D9)))
                .onChange(of: note) { v in
                    if v.count > SetupCode.maxNote { note = String(v.prefix(SetupCode.maxNote)) }
                    let t = note.trimmingCharacters(in: .whitespacesAndNewlines)
                    app.repo.setSetting(DraftKey.note, t.isEmpty ? nil : note)
                }
            HelpText(trf("{count}/{maxNote}. For example: practise 5 minutes after school.", ("count", note.count), ("maxNote", SetupCode.maxNote)))
            TextField(tr("Your first name"), text: $name).textFieldStyle(.roundedBorder).textInputAutocapitalization(.words).padding(.top, 6)
                .onChange(of: name) { v in
                    if v.count > SetupCode.maxName { name = String(v.prefix(SetupCode.maxName)) }
                    let t = name.trimmingCharacters(in: .whitespaces)
                    app.repo.setSetting(DraftKey.name, t.isEmpty ? nil : name)
                }
            Text(tr("Review date")).font(.scaled(16)).padding(.top, 10)
            HStack(spacing: 12) {
                Text(review.map(SetupText.date) ?? "None").font(.scaled(17, weight: .semibold))
                Button(tr("Choose a date")) {
                    let day = review ?? Dates.addDays(app.today(), 42)
                    pickedDate = Date(timeIntervalSince1970: Double(Dates.dayNumber(day) * 86_400) + 43_200)
                    picking = true
                }
                .buttonStyle(.bordered)
                if review != nil { Button(tr("Remove")) { app.repo.setSetting(DraftKey.review, nil); app.changed() } }
            }

            Button { app.go(.setupCodeShow) } label: { Text(tr("Make the code")).font(.scaled(18, weight: .semibold)).frame(minHeight: 40) }
                .buttonStyle(.borderedProminent).disabled(!ready).padding(.top, 18)
            if !ready { HelpText("Add a sound, or two or more listening sounds, to make a code.") }
            Button(tr("Clear and start again")) { clearing = true }.buttonStyle(.bordered).padding(.top, 8)

            SectionTitle("Progress summaries from families")
            HelpText("A family can send you a summary of their child's practice: a QR code on their progress report, or a code in a message. Scan or type it here to see the figures. It holds no name.")
            Button(tr("Scan or type a summary")) { app.go(.setupCodeScan(nil)) }.buttonStyle(.bordered)
        }
        .onAppear {
            if !loaded {
                loaded = true
                note = app.repo.setting(DraftKey.note) ?? ""
                name = app.repo.setting(DraftKey.name) ?? ""
            }
        }
        .sheet(isPresented: $picking) {
            NavigationStack {
                DatePicker(tr("Review date"), selection: $pickedDate, in: Date()..., displayedComponents: .date)
                    .datePickerStyle(.graphical).padding()
                    .navigationTitle(tr("Review date")).navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .cancellationAction) { Button(tr("Cancel")) { picking = false } }
                        ToolbarItem(placement: .confirmationAction) {
                            Button(tr("OK")) {
                                let c = Calendar.current.dateComponents([.year, .month, .day], from: pickedDate)
                                app.repo.setSetting(DraftKey.review, String(format: "%04d-%02d-%02d", c.year ?? 2026, c.month ?? 1, c.day ?? 1))
                                app.changed()
                                picking = false
                            }
                        }
                    }
            }
        }
        .alert(tr("Start again?"), isPresented: $clearing) {
            Button(tr("Clear"), role: .destructive) { app.resetSetupDraft(); note = ""; name = ""; epoch += 1 }
            Button(tr("Cancel"), role: .cancel) {}
        } message: {
            Text(tr("This clears the sounds, settings and note on this screen. No child is changed."))
        }
    }
}

// MARK: - The finished code

struct SetupCodeShowScreen: View {
    @EnvironmentObject var app: AppState
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        let _ = app.version
        let code = app.setupDraftCode()
        let text = Codes.encodeSetup(code)
        let modules = QrCodes.modules(text)
        GeometryReader { geo in
            // Big enough to scan from across a desk, and small enough to fit on screen whichever way the device is held.
            let side = max(200, min(geo.size.width - 32, geo.size.height - 120, 440))
            AdultScaffold(title: "Setup code", onBack: { app.back() }) {
                HelpText("The family scans this in their own app: the grown-ups' area, their child, then Scan or type a setup code.")
                QrImage(modules: modules).frame(width: side, height: side).clipShape(RoundedRectangle(cornerRadius: 12))
                    .frame(maxWidth: .infinity).padding(.vertical, 8)
                SectionTitle("Or type this code")
                Text(text).font(.system(size: 19, design: .monospaced)).foregroundColor(Palette.ink).textSelection(.enabled)
                    .padding(12).frame(maxWidth: .infinity, alignment: .leading)
                    .background(RoundedRectangle(cornerRadius: 10).fill(Color.white))
                HelpText("Capital letters and numbers. Small letters, spaces and dashes don't matter, and a mistyped code is refused rather than misread.")
                SectionTitle("What it sets")
                ForEach(Array(SetupText.lines(app.pack, code).enumerated()), id: \.offset) { _, line in
                    Text("• " + capitalised(line)).font(.scaled(16)).foregroundColor(Palette.ink).padding(.vertical, 2)
                }
                if !code.note.isEmpty { Text(trf("Note: {note}", ("note", code.note))).font(.scaled(16)).foregroundColor(Palette.ink).padding(.top, 6) }
                if !code.therapistName.isEmpty { MetaText(trf("From {therapistName}", ("therapistName", code.therapistName))) }
                if let r = code.reviewDate { MetaText(trf("Review date: {date}", ("date", SetupText.date(r)))) }
                HStack {
                    Button(tr("Share")) {
                        busy = true
                        Exporter.sharePdf(html: homeworkHtml(code, text), fileName: "homework-card.pdf", text: "Speech practice setup code: \(text)",
                                          footer: "Speech practice homework card") { ok in
                            busy = false
                            if !ok { error = "The homework card couldn't be made. Try Print instead." }
                        }
                    }
                    .buttonStyle(.borderedProminent).disabled(busy)
                    Button(tr("Print")) {
                        busy = true
                        Exporter.print(html: homeworkHtml(code, text), jobName: "Homework card", footer: "Speech practice homework card") { ok in
                            busy = false
                            if !ok { error = "Printing isn't available on this device." }
                        }
                    }
                    .buttonStyle(.bordered).disabled(busy)
                }
                .padding(.top, 14)
                HelpText("Share and Print make a homework card: the QR code, the code to type, the sounds in plain English with example pictures, and your note.")
                if busy { ProgressView().padding(.top, 8) }
            }
        }
        .alert(error ?? "", isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) { Button(tr("OK")) { error = nil } }
    }

    /// The homework card's HTML, with up to four example pictures for each sound.
    private func homeworkHtml(_ code: SetupCode, _ text: String) -> String {
        let examples: [[SetupText.CardWord]] = code.targets.map { st in
            guard st.level != .isolation, SetupApply.usable(app.pack, st) else { return [] }
            let t = Target(id: "card", profileId: setupDraftId, soundId: st.soundId, position: st.position, level: st.level, promptMode: st.mode,
                           carrierStemId: st.carrierStemId, weight: st.weight, excludedSounds: st.excludedSounds, syllables: st.syllables, startedAt: 0)
            return app.engine.itemsFor(t, ageBand: nil).prefix(4).map { item in
                let src = Media.shared.assetName(item.image).flatMap { Media.shared.imageData(named: $0) }.map { "data:image/webp;base64," + $0.base64EncodedString() }
                return SetupText.CardWord(text: item.text, imageSrc: src, emoji: item.image.hasPrefix("img:") ? "" : item.image)
            }
        }
        let appName = Bundle.main.object(forInfoDictionaryKey: "CFBundleDisplayName") as? String ?? "Speech Practice"
        return SetupText.homeworkCard(appName: appName, pack: app.pack, code: code, codeText: text, qrSvg: Qr.svg(QrCodes.modules(text), sizeMm: 60), examples: examples)
    }
}

/// A QR code on white, drawn square by square so it stays sharp at any size.
struct QrImage: View {
    let modules: [[Bool]]
    var body: some View {
        Canvas { ctx, size in
            ctx.fill(Path(CGRect(origin: .zero, size: size)), with: .color(.white))
            let n = CGFloat(modules.count + 8)
            let scale = UIScreen.main.scale
            // Whole device pixels per square, so neighbouring squares meet without hairline gaps.
            let cell = max(1, (min(size.width, size.height) / n * scale).rounded(.down)) / scale
            let ox = (size.width - cell * n) / 2 + 4 * cell, oy = (size.height - cell * n) / 2 + 4 * cell
            var path = Path()
            for (y, row) in modules.enumerated() {
                for (x, on) in row.enumerated() where on { path.addRect(CGRect(x: ox + CGFloat(x) * cell, y: oy + CGFloat(y) * cell, width: cell, height: cell)) }
            }
            ctx.fill(path, with: .color(.black))
        }
        .background(Color.white)
        .accessibilityLabel(tr("QR code"))
    }
}

// MARK: - Scan or type a code

struct SetupCodeScanScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String?
    @State private var typed = ""
    @State private var scanned: String?
    @State private var otherQr = false
    @State private var done: String?

    var body: some View {
        let _ = app.version
        let profile = profileId.flatMap { app.repo.profile($0) }
        let read = scanned.flatMap { Codes.read($0) } ?? Codes.read(typed)
        let forChild = profileId != nil
        GeometryReader { geo in
            AdultScaffold(title: forChild ? "Scan or type a setup code" : "Scan or type a summary", onBack: { app.back() }) {
                switch read {
                case .none:
                    HelpText(forChild
                             ? "Point the camera at the QR code on the homework card or the therapist's screen. The camera is used only to read the code: nothing is photographed or saved."
                             : "Point the camera at the QR code on the family's progress report. The camera is used only to read the code: nothing is photographed or saved.")
                    QrScanner { t in if Codes.read(t) != nil { scanned = t } else { otherQr = true } }
                        .frame(height: max(180, min(geo.size.height - 220, 360))).frame(maxWidth: .infinity)
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                    if otherQr { Text(tr("That QR code isn't one from this app.")).font(.scaled(15)).foregroundColor(Palette.help).padding(.top, 4) }
                    SectionTitle("Or type the code")
                    TextEditor(text: $typed).font(.system(size: 17, design: .monospaced)).frame(minHeight: 100).accessibilityLabel(tr("Or type the code"))
                        .textInputAutocapitalization(.characters).autocorrectionDisabled()
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(Theme.line))
                    Button(tr("Paste")) { typed = UIPasteboard.general.string ?? typed }.buttonStyle(.bordered).padding(.top, 6)
                    if !typed.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        HelpText("That isn't a whole code yet. Check each letter and number; small letters, spaces and dashes don't matter.")
                    }
                case .setup(let code)?:
                    if let profile {
                        ApplySetupView(profile: profile, code: code, onCancel: { app.back() }) { plan in
                            let n = plan.skipped.count
                            let skipped = n == 0 ? "" : " \(n) sound\(n == 1 ? " was" : "s were") left out because this version of the app doesn't have \(n == 1 ? "it" : "them") yet."
                            done = "Done. \(profile.nickname)'s targets are set from the code, and all past progress is kept.\(skipped)"
                        }
                    } else {
                        Text(tr("This is a setup code for a child.")).font(.scaled(19, weight: .bold)).foregroundColor(Palette.ink)
                        ForEach(Array(SetupText.lines(app.pack, code).enumerated()), id: \.offset) { _, line in
                            Text("• " + capitalised(line)).font(.scaled(16)).foregroundColor(Palette.ink)
                        }
                        HelpText("To use it, open the child in the grown-ups' area and choose Scan or type a setup code.")
                        Button(tr("Scan another code")) { scanned = nil; typed = "" }.buttonStyle(.bordered)
                    }
                case .summary(let summary)?:
                    SummaryView(summary: summary)
                    Button(tr("Scan another code")) { scanned = nil; typed = ""; otherQr = false }.buttonStyle(.bordered).padding(.top, 10)
                }
            }
        }
        .alert(done ?? "", isPresented: Binding(get: { done != nil }, set: { _ in })) {
            Button(tr("OK")) { done = nil; app.back() }
        }
    }
}

/// "This will set Alfie's targets to: …" with Apply and Cancel.
private struct ApplySetupView: View {
    @EnvironmentObject var app: AppState
    let profile: Profile
    let code: SetupCode
    let onCancel: () -> Void
    let onApplied: (SetupApply.Plan) -> Void

    var body: some View {
        let usable = code.targets.filter { SetupApply.usable(app.pack, $0) }
        let canApply = !usable.isEmpty || code.listening != nil
        // Older codes (version 1) carry words per game, repetitions and days a week only.
        let settings = code.v >= 2 ? SetupText.settings(code)
            : ["\(code.trialsPerGame) words per game", code.repetitions == 1 ? "say each word once" : "say each word \(code.repetitions) times",
               code.daysPerWeek.map { "\($0) days a week" }].compactMap { $0 }.joined(separator: ", ")
        VStack(alignment: .leading, spacing: 6) {
            Text(trf("This will set {name}'s targets to:", ("name", profile.nickname))).font(.scaled(19, weight: .bold)).foregroundColor(Palette.ink).padding(.top, 8)
            ForEach(Array(code.targets.enumerated()), id: \.offset) { _, t in
                Text("• " + SetupText.target(app.pack, t)).font(.scaled(17)).foregroundColor(Palette.ink)
            }
            if let l = code.listening { Text("• " + SetupText.listening(app.pack, l)).font(.scaled(17)).foregroundColor(Palette.ink) }
            Text(capitalised(settings) + ".").font(.scaled(16)).foregroundColor(Theme.inkSoft).padding(.top, 4)
            if !code.note.isEmpty {
                Text("Note from \(code.therapistName.isEmpty ? "your therapist" : code.therapistName): \(code.note)").font(.scaled(16)).foregroundColor(Palette.ink).padding(.top, 6)
            } else if !code.therapistName.isEmpty {
                MetaText(trf("From {therapistName}", ("therapistName", code.therapistName)))
            }
            if let r = code.reviewDate { MetaText(trf("Review date: {date}", ("date", SetupText.date(r)))) }
            HelpText(trf("Sounds {name} practises now that aren't in the code are switched off, not deleted. All past progress is kept.", ("name", profile.nickname)))
            HStack {
                Button { onApplied(app.applySetupCode(code, to: app.repo.profile(profile.id) ?? profile)) } label: {
                    Text(tr("Apply")).font(.scaled(18, weight: .semibold)).frame(minHeight: 40)
                }
                .buttonStyle(.borderedProminent).disabled(!canApply)
                Button { onCancel() } label: { Text(tr("Cancel")).font(.scaled(18)).frame(minHeight: 40) }.buttonStyle(.bordered)
            }
            .padding(.top, 8)
            if !canApply { HelpText("None of the sounds in this code are in this version of the app. Update the app on this device, then scan the code again.") }
        }
    }
}

/// A progress summary a family sent, each figure on its own line.
private struct SummaryView: View {
    @EnvironmentObject var app: AppState
    let summary: ProgressSummary

    var body: some View {
        let lines = summary.lines(app.pack)
        var groups: [[String]] = []
        for l in lines.dropFirst() {
            if l.isEmpty { groups.append([]) } else if !groups.isEmpty { groups[groups.count - 1].append(l) }
        }
        let shown = groups.filter { !$0.isEmpty }
        return VStack(alignment: .leading, spacing: 4) {
            Text(tr("Progress summary")).font(.scaled(22, weight: .bold)).foregroundColor(Palette.ink).padding(.top, 8)
            MetaText(lines.first ?? "")
            if summary.rows.isEmpty { HelpText("No practice in this period.") }
            ForEach(Array(shown.enumerated()), id: \.offset) { _, g in
                CardBox {
                    Text(g[0]).font(.scaled(18, weight: .bold)).foregroundColor(Palette.ink)
                    ForEach(Array(g.dropFirst().enumerated()), id: \.offset) { _, l in Text(l).font(.scaled(16)).foregroundColor(Palette.ink) }
                }
            }
            HelpText(ReportHtml.disclaimer)
        }
    }
}

// MARK: - The camera

/// Reads QR codes with the camera (AVFoundation reads the code itself). Nothing is photographed or saved. Without a
/// camera, or if the adult says no, it says so and the code can be typed instead.
struct QrScanner: View {
    let onText: (String) -> Void
    @State private var status = AVCaptureDevice.authorizationStatus(for: .video)
    @State private var failed = false

    var body: some View {
        Group {
            if AVCaptureDevice.default(for: .video) == nil || failed {
                notice(failed ? "The camera couldn't be started. Type the code below instead." : "This device has no camera the app can use. Type the code below instead.")
            } else {
                switch status {
                case .authorized:
                    ScannerRepresentable(onText: onText, onFail: { failed = true })
                case .notDetermined:
                    VStack(spacing: 10) {
                        Button {
                            AVCaptureDevice.requestAccess(for: .video) { _ in
                                DispatchQueue.main.async { status = AVCaptureDevice.authorizationStatus(for: .video) }
                            }
                        } label: { Text(tr("Use the camera")).font(.scaled(18, weight: .semibold)).frame(minHeight: 40) }
                        .buttonStyle(.borderedProminent)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity).background(Theme.paper)
                default:
                    notice("The camera is switched off for this app. Turn it on in Settings, under Privacy & Security, Camera, or type the code below.")
                }
            }
        }
    }

    private func notice(_ text: String) -> some View {
        Text(text).font(.scaled(15)).foregroundColor(Palette.help).padding(16)
            .frame(maxWidth: .infinity, maxHeight: .infinity).background(Theme.paper)
    }
}

private struct ScannerRepresentable: UIViewControllerRepresentable {
    let onText: (String) -> Void
    let onFail: () -> Void
    func makeUIViewController(context: Context) -> ScannerController {
        let c = ScannerController()
        c.onText = onText
        c.onFail = onFail
        return c
    }
    func updateUIViewController(_ c: ScannerController, context: Context) { c.onText = onText }
}

/// The camera picture with QR reading. The session runs only while this is on screen.
final class ScannerController: UIViewController, AVCaptureMetadataOutputObjectsDelegate {
    var onText: ((String) -> Void)?
    var onFail: (() -> Void)?
    private let session = AVCaptureSession()
    private let queue = DispatchQueue(label: "qr.camera")
    private var preview: AVCaptureVideoPreviewLayer?

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        guard let device = AVCaptureDevice.default(for: .video), let input = try? AVCaptureDeviceInput(device: device), session.canAddInput(input) else {
            DispatchQueue.main.async { self.onFail?() }
            return
        }
        session.beginConfiguration()
        session.addInput(input)
        let output = AVCaptureMetadataOutput()
        guard session.canAddOutput(output) else {
            session.commitConfiguration()
            DispatchQueue.main.async { self.onFail?() }
            return
        }
        session.addOutput(output)
        output.setMetadataObjectsDelegate(self, queue: .main)
        if output.availableMetadataObjectTypes.contains(.qr) { output.metadataObjectTypes = [.qr] }
        session.commitConfiguration()
        let layer = AVCaptureVideoPreviewLayer(session: session)
        layer.videoGravity = .resizeAspectFill
        view.layer.addSublayer(layer)
        preview = layer
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        preview?.frame = view.bounds
        turnPicture()
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        let s = session
        queue.async { if !s.isRunning && !s.inputs.isEmpty { s.startRunning() } }
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        let s = session
        queue.async { if s.isRunning { s.stopRunning() } }
    }

    deinit {
        let s = session
        queue.async { if s.isRunning { s.stopRunning() } }
    }

    /// Keeps the picture upright whichever way the device is held.
    private func turnPicture() {
        guard let connection = preview?.connection else { return }
        let orientation = view.window?.windowScene?.interfaceOrientation ?? .portrait
        if #available(iOS 17.0, *) {
            let angle: CGFloat
            switch orientation {
            case .landscapeLeft: angle = 180
            case .landscapeRight: angle = 0
            case .portraitUpsideDown: angle = 270
            default: angle = 90
            }
            if connection.isVideoRotationAngleSupported(angle) { connection.videoRotationAngle = angle }
        } else if connection.isVideoOrientationSupported {
            switch orientation {
            case .landscapeLeft: connection.videoOrientation = .landscapeLeft
            case .landscapeRight: connection.videoOrientation = .landscapeRight
            case .portraitUpsideDown: connection.videoOrientation = .portraitUpsideDown
            default: connection.videoOrientation = .portrait
            }
        }
    }

    func metadataOutput(_ output: AVCaptureMetadataOutput, didOutput objects: [AVMetadataObject], from connection: AVCaptureConnection) {
        for case let code as AVMetadataMachineReadableCodeObject in objects {
            if let text = code.stringValue { onText?(text) }
        }
    }
}

// MARK: - The therapist's note on the grown-ups' home screen

/// The note that came with a child's setup code, shown until the adult dismisses it.
struct TherapistNoteCards: View {
    @EnvironmentObject var app: AppState
    let profiles: [Profile]

    private struct Item: Identifiable {
        let p: Profile
        let n: AppState.TherapistNote
        var id: String { p.id }
    }

    var body: some View {
        let _ = app.version
        let notes = profiles.filter { $0.archivedAt == nil }.compactMap { p in app.therapistNoteOnHome(p.id).map { Item(p: p, n: $0) } }
        ForEach(notes) { item in
            let p = item.p
            let n = item.n
            CardBox {
                HStack(spacing: 12) {
                    AvatarBubble(avatar: app.avatar(p.avatarId), size: 44)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(trf("A note for {name}", ("name", p.nickname))).font(.scaled(18, weight: .bold)).foregroundColor(Palette.ink)
                        MetaText("From \(n.by ?? "the therapist"), with the setup code")
                    }
                }
                Text(n.text).font(.scaled(17)).foregroundColor(Palette.ink).padding(.top, 8)
                if let r = n.reviewDate { MetaText(trf("Review date: {date}", ("date", SetupText.date(r)))) }
                Button(tr("Dismiss")) { app.dismissTherapistNote(p.id) }.frame(minHeight: 48)
            }
        }
    }
}
