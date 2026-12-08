import SpeechCore
import SwiftUI
import UniformTypeIdentifiers

/// Update Brief 4, 3.3: the words shared by both screens.
private enum MoveText {
    static let recordings = "Recordings: this app doesn't keep children's recordings (each one is dropped as soon as it has played), so a file never contains any."
    static let largest = 50 * 1024 * 1024
}

/// "Export profile": one child or a whole group into a single file locked with a password, shared through the share
/// sheet (AirDrop, Mail, Files and so on). Nothing changes on this device.
struct ProfileExportScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String?
    /// A child's id, or "group:<name>".
    @State private var who: String?
    @State private var password = ""
    @State private var confirm = ""
    @State private var tried = false
    @State private var busy = false
    @State private var error: String?

    var body: some View {
        let _ = app.version
        let profiles = app.repo.profiles(includeArchived: true).sorted { $0.nickname.lowercased() < $1.nickname.lowercased() }
        let groups = Array(Set(profiles.compactMap(\.group))).sorted()
        let current = who ?? profileId ?? profiles.first(where: { $0.archivedAt == nil })?.id ?? profiles.first?.id
        let group: String? = current.flatMap { $0.hasPrefix("group:") ? String($0.dropFirst(6)) : nil }
        let chosen = group != nil ? profiles.filter { $0.group == group } : profiles.filter { $0.id == current }
        let problem = ProfileMove.passwordProblem(password, confirm)

        AdultScaffold(title: "Export profile", onBack: { app.back() }) {
            HelpText("Makes one file with a child's targets, progress, notes and rewards (or a whole group's), locked with a password you choose. Send it by AirDrop, Mail or Files, then use Import profile on the other device. Nothing is removed from this device.")
                .padding(.top, 8)
            SectionTitle("Who to move")
            if profiles.isEmpty { HelpText("There are no children on this device yet.") }
            Flow {
                ForEach(profiles) { p in Chip(p.nickname + (p.archivedAt != nil ? " (archived)" : ""), current == p.id) { who = p.id } }
            }
            if !groups.isEmpty {
                Flow { ForEach(groups, id: \.self) { g in Chip(trf("Group: {g}", ("g", g)), current == "group:\(g)") { who = "group:\(g)" } } }
                    .padding(.top, 4)
            }
            if group != nil { MetaText("\(chosen.count) children: " + chosen.map(\.nickname).joined(separator: ", ")) }

            SectionTitle("Password")
            HelpText("You'll need this password to open the file on the other device. Choose one you'll remember: it can't be recovered.")
            SecureField("Password (at least \(ProfileMove.minPassword) characters)", text: $password).textFieldStyle(.roundedBorder).frame(minHeight: 44)
            SecureField(tr("Type it again"), text: $confirm).textFieldStyle(.roundedBorder).frame(minHeight: 44)
            if tried, let problem { Text(problem).font(.scaled(15)).foregroundColor(Palette.help) }
            HelpText(MoveText.recordings).padding(.top, 4)

            Text(S.exportReminder).font(.scaled(15)).foregroundColor(Palette.help).padding(.top, 8)
            Button(tr("Make the file and send it")) { make(chosen, group: group, problem: problem) }
                .buttonStyle(.borderedProminent).disabled(busy || chosen.isEmpty).padding(.top, 8)
            if busy {
                ProgressView().padding(.top, 8)
                MetaText("Locking the file. This takes a few seconds.")
            }
        }
        .alert(error ?? "", isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
            Button(tr("OK")) { error = nil }
        }
    }

    private func make(_ chosen: [Profile], group: String?, problem: String?) {
        tried = true
        guard problem == nil, !chosen.isEmpty else { return }
        busy = true
        let bundle = ProfileMove.Bundle(createdAt: Dates.nowMs(), appVersion: app.appVersion, tables: app.repo.exportRows(chosen.map(\.id)))
        let name = ProfileMove.fileName(chosen.map(\.nickname), group: group, today: app.today())
        let pw = password
        Task { @MainActor in
            let data = await Task.detached { try? ProfileMove.seal(ProfileMove.toJson(bundle), password: pw) }.value
            busy = false
            guard let data, Exporter.shareData(data, fileName: name) else {
                error = "The file couldn't be made. Please try again."
                return
            }
        }
    }
}

/// "Import profile": open a profile file with its password, then add each child. A child already here can have the
/// progress merged or be kept as a copy. Nothing on this device is deleted or overwritten.
struct ProfileImportScreen: View {
    @EnvironmentObject var app: AppState
    @State private var picking = false
    @State private var data: Data?
    @State private var fileName: String?
    @State private var password = ""
    @State private var bundle: ProfileMove.Bundle?
    /// Children (by id in the file) to keep as a copy; the others already here are merged.
    @State private var copies: Set<String> = []
    @State private var busy = false
    @State private var error: String?
    @State private var done: [String]?

    var body: some View {
        let _ = app.version
        let here = app.repo.profiles(includeArchived: true)
        let children = bundle?.children ?? []
        let ent = app.entitlements()
        let existing = app.repo.profiles().count
        let adding = children.filter { c in ProfileMove.match(c, here) == nil || copies.contains(c["id"]?.string ?? "") }.count
        let allowed = (0..<adding).allSatisfy { ent.canAddProfile(existing: existing + $0) }

        AdultScaffold(title: "Import profile", onBack: { app.back() }) {
            if let done {
                CardBox {
                    Text(tr("Done")).font(.scaled(18, weight: .bold))
                    ForEach(Array(done.enumerated()), id: \.offset) { _, line in Text(line).font(.scaled(16)) }
                }
                .padding(.top, 8)
                Button(tr("Back")) { app.back() }.buttonStyle(.borderedProminent).padding(.top, 8)
            } else {
                HelpText("Brings in children from a profile file made with Export profile on another device. Nothing on this device is deleted or overwritten.")
                    .padding(.top, 8)
                SectionTitle("1. Choose the file")
                Button(data == nil ? "Choose the file" : "Choose a different file") { picking = true }.buttonStyle(.bordered).disabled(busy)
                if let fileName { MetaText(fileName) }

                if data != nil && bundle == nil {
                    SectionTitle("2. Type its password")
                    SecureField(tr("Password"), text: $password).textFieldStyle(.roundedBorder).frame(minHeight: 44)
                    Button(tr("Open the file")) { openFile() }.buttonStyle(.borderedProminent).disabled(busy || password.isEmpty).padding(.top, 8)
                }

                if let b = bundle {
                    SectionTitle("2. Check what's in it")
                    Text(ProfileMove.describe(b, tzOffsetMin: app.tzOffsetMin())).font(.scaled(16))
                    ForEach(Array(children.enumerated()), id: \.offset) { _, c in childCard(c, here: here) }
                    if !allowed {
                        HelpText(ent.plan == .family
                                 ? "The Family plan has up to \(Plans.familyMaxProfiles) children, so these can't all be added. The Therapist plan has no limit. See Settings, Purchases."
                                 : "The free version has one child, so these can't be added. See Settings, Purchases for the full version.")
                    }
                    Button(children.count == 1 ? "Import" : "Import \(children.count) children") { importAll(b, here: here) }
                        .buttonStyle(.borderedProminent).disabled(busy || !allowed || children.isEmpty).padding(.top, 8)
                }
                if busy { ProgressView().padding(.top, 8) }
                HelpText(MoveText.recordings).padding(.top, 8)
            }
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: [.data]) { result in
            guard case let .success(url) = result else { return }
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            if let size = (try? url.resourceValues(forKeys: [.fileSizeKey]))?.fileSize, size > MoveText.largest {
                error = "That file is too big to be a profile file."
                return
            }
            guard let d = try? Data(contentsOf: url) else {
                error = "That file couldn't be read."
                return
            }
            data = d
            fileName = url.lastPathComponent
            bundle = nil
            done = nil
            copies = []
        }
        .alert(error ?? "", isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
            Button(tr("OK")) { error = nil }
        }
    }

    @ViewBuilder private func childCard(_ c: ProfileMove.Row, here: [Profile]) -> some View {
        let id = c["id"]?.string ?? ""
        let name = c["nickname"]?.string ?? ""
        let m = ProfileMove.match(c, here)
        CardBox {
            Text(name).font(.scaled(17, weight: .bold))
            if let m {
                MetaText(m.id == id ? "\(name) is already on this device." : "There is already a child called \(m.nickname) on this device.")
                Flow {
                    Chip("Merge progress", !copies.contains(id)) { _ = copies.remove(id) }
                    Chip("Keep as a copy", copies.contains(id)) { _ = copies.insert(id) }
                }
                MetaText(copies.contains(id) ? "Adds \(ProfileMove.copyName(name)) as a separate child."
                         : "Adds the practice from the file to \(m.nickname)'s and keeps the newest targets. Rewards never go down.")
            } else {
                MetaText("New on this device")
            }
        }
    }

    private func openFile() {
        guard let data else { return }
        busy = true
        let pw = password
        Task { @MainActor in
            let result: Result<ProfileMove.Bundle, ProfileMove.MoveError> = await Task.detached {
                do {
                    return .success(try ProfileMove.fromJson(try ProfileMove.open(data, password: pw)))
                } catch let e as ProfileMove.MoveError {
                    return .failure(e)
                } catch {
                    return .failure(.notAFile)
                }
            }.value
            busy = false
            switch result {
            case let .success(b): bundle = b
            case let .failure(e): error = e.message
            }
        }
    }

    /// Adds the children on the main thread, where the database is used; each child is added in one go.
    private func importAll(_ b: ProfileMove.Bundle, here: [Profile]) {
        let tz = app.tzOffsetMin()
        var lines: [String] = []
        for c in b.children {
            guard let id = c["id"]?.string else { continue }
            let name = c["nickname"]?.string ?? ""
            let rows = ProfileMove.childRows(b, id)
            if let m = ProfileMove.match(c, here) {
                if copies.contains(id) {
                    app.repo.importChild(ProfileMove.asCopy(rows, nickname: name, newId: { app.repo.newId() }), mergeInto: nil,
                                         historyLine: ProfileMove.historyLine(merged: false, copy: true), tzOffsetMin: tz)
                    lines.append("\(name) was added as \(ProfileMove.copyName(name)).")
                } else {
                    app.repo.importChild(ProfileMove.retarget(rows, localId: m.id), mergeInto: m,
                                         historyLine: ProfileMove.historyLine(merged: true, copy: false), tzOffsetMin: tz)
                    lines.append("\(name)'s progress was merged with \(m.nickname) on this device.")
                }
            } else {
                app.repo.importChild(rows, mergeInto: nil, historyLine: ProfileMove.historyLine(merged: false, copy: false), tzOffsetMin: tz)
                lines.append("\(name) was added.")
            }
        }
        app.changed()
        done = lines
        bundle = nil
        data = nil
        password = ""
    }
}
