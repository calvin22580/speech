import SpeechCore
import SwiftUI

// MARK: - Adult home (ADL-01, PRF-01..03)

struct AdultHomeScreen: View {
    @EnvironmentObject var app: AppState
    @State private var showArchived = false
    @State private var search = ""
    @State private var groupFilter: String?
    @State private var adding = false

    var body: some View {
        let _ = app.version
        let profiles = app.repo.profiles(includeArchived: showArchived)
        let groups = Array(Set(profiles.compactMap(\.group))).sorted()
        let ent = app.entitlements()
        let canAdd = ent.canAddProfile(existing: profiles.count)
        let q = search.trimmingCharacters(in: .whitespaces)
        let shown = profiles.filter { p in
            (groupFilter == nil || p.group == groupFilter) && (q.isEmpty || p.nickname.localizedCaseInsensitiveContains(q))
        }

        AdultScaffold(title: "Grown-ups", onBack: nil, actions: {
            Button(tr("Back to games")) { app.lockAdult(); app.home() }.buttonStyle(.borderedProminent).frame(minHeight: 48)
        }) {
            if !app.pack.release { Text(S.draftContent).font(.scaled(14)).foregroundColor(Palette.help).padding(.top, 8) }
            HStack {
                Button(tr("Add a child")) { adding = true }.buttonStyle(.borderedProminent).disabled(!canAdd)
                Button(tr("Add several")) { app.go(.bulkAdd) }.buttonStyle(.bordered).disabled(!ent.isTherapist)
            }
            .padding(.top, 8)
            if !canAdd {
                HelpText(ent.plan == .family ? "The Family plan has up to \(Plans.familyMaxProfiles) children. The Therapist plan has no limit. See Settings, Purchases."
                         : "The free version has one child. See Settings, Purchases for the full version.")
            }
            SessionStarter(profiles: profiles)
            if profiles.count > 4 { TextField(tr("Search"), text: $search).textFieldStyle(.roundedBorder).padding(.top, 8) }
            if !groups.isEmpty {
                Flow {
                    Chip("Everyone", groupFilter == nil) { groupFilter = nil }
                    ForEach(groups, id: \.self) { g in Chip(g, groupFilter == g) { groupFilter = g } }
                }
                .padding(.top, 8)
            }
            TherapistNoteCards(profiles: profiles)
            WeeklySummaryCards(profiles: profiles)
            SuggestionCards(profiles: profiles)
            UsageCard()
            AwaySection(profiles: profiles)
            SectionTitle("Children")
            if shown.isEmpty { HelpText("No children yet. Add one to get started.") }
            ForEach(shown) { p in profileRow(p) }
            SwitchRow(label: "Show archived children", isOn: showArchived) { showArchived = $0 }
            Flow {
                if !groups.isEmpty { Button(tr("Group overview")) { app.go(.groupOverview) }.buttonStyle(.bordered) }
                // Update Brief 4, 3.1
                if !profiles.isEmpty { Button(tr("Group impact report")) { app.go(.impactReport) }.buttonStyle(.bordered) }
            }
            .padding(.top, 8)
            SectionTitle("This device")
            Flow {
                Button(tr("Settings")) { app.go(.deviceSettings) }.buttonStyle(.bordered)
                Button(tr("About and privacy")) { app.go(.about) }.buttonStyle(.bordered)
                // Update Brief 4, 3.6
                Button(tr("Send feedback")) { app.go(.feedback) }.buttonStyle(.bordered)
            }
        }
        .sheet(isPresented: $adding) {
            AddChildView(onDismiss: { adding = false }) { p, scan in
                adding = false
                app.go(.profileDetail(p.id))
                // Update Brief 4, 3.5 (switched off unless the content file turns it on): ask about a therapist's targets next.
                if app.noTherapistOn { app.go(.gettingStarted(p.id, nil)) } else if scan { app.go(.setupCodeScan(p.id)) }
            }
            .environmentObject(app)
        }
    }

    private func profileRow(_ p: Profile) -> some View {
        let targets = app.repo.targets(p.id).filter(\.active)
        let sounds = targets.isEmpty ? "No sounds chosen" : targets.map { ReportHtml.targetLabel(app.pack, $0) }.joined(separator: ", ")
        let meta = [p.group, sounds].compactMap { $0 }.joined(separator: " · ")
        let played = p.lastPlayedAt.map { "Last played " + Dates.localDay($0, app.tzOffsetMin(ms: $0)) } ?? "Not played yet"
        return CardBox(onTap: { app.go(.profileDetail(p.id)) }) {
            HStack(spacing: 12) {
                AvatarBubble(avatar: app.avatar(p.avatarId), size: 48)
                VStack(alignment: .leading, spacing: 2) {
                    Text(p.nickname + (p.archivedAt != nil ? " (archived)" : "")).font(.scaled(18, weight: .bold)).foregroundColor(Palette.ink)
                    MetaText(meta)
                    MetaText(played)
                }
                Spacer()
                Image(systemName: "chevron.right").foregroundColor(Palette.muted)
            }
        }
    }
}

struct AddChildView: View {
    @EnvironmentObject var app: AppState
    let onDismiss: () -> Void
    let onAdded: (Profile, Bool) -> Void
    @State private var nickname = ""
    @State private var avatar = ""
    @State private var group = ""
    @State private var age: AgeBand?
    @State private var withCode = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading) {
                    ProfileFields(nickname: $nickname, avatar: $avatar, group: $group, age: $age)
                    // Setup codes (Update Brief 4, 1.1): a therapist's code can set the new child up straight away.
                    // With the "No therapist yet" path on, the next screen asks instead.
                    if !app.noTherapistOn {
                        SwitchRow(label: "Then scan or type a setup code", isOn: withCode, help: "If a therapist gave you a QR code or a code for this child.") { withCode = $0 }
                    }
                }
                .padding(16)
            }
            .background(Palette.bg.ignoresSafeArea())
            .navigationTitle(tr("Add a child")).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(tr("Cancel"), action: onDismiss) }
                ToolbarItem(placement: .confirmationAction) {
                    Button(tr("Add")) {
                        let g = group.trimmingCharacters(in: .whitespaces)
                        let p = app.repo.createProfile(nickname: nickname, avatarId: avatar, group: g.isEmpty ? nil : g, ageBand: age)
                        app.changed()
                        onAdded(p, withCode)
                    }
                    .disabled(nickname.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
        }
        .onAppear {
            // Give each new child a picture nobody else has yet.
            let used = Set(app.repo.profiles(includeArchived: true).map(\.avatarId))
            avatar = (app.pack.avatars.first { !used.contains($0.id) } ?? app.pack.avatars[0]).id
        }
    }
}

// MARK: - Profile detail (PRF-04..07, TGT-01..04, SET-01..07)

private enum DetailSheet: String, Identifiable {
    case delete, clear, copy
    var id: String { rawValue }
}

struct ProfileDetailScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    @State private var editing = false
    @State private var nickname = ""
    @State private var avatar = ""
    @State private var group = ""
    @State private var age: AgeBand?
    @State private var notes = ""
    @State private var sheet: DetailSheet?
    @State private var scoredPicker = false
    @State private var message: String?
    @State private var micRefused = false

    var body: some View {
        let _ = app.version
        if let profile = app.repo.profile(profileId) {
            detail(profile)
        } else {
            Color.clear.onAppear { app.back() }
        }
    }

    /// Turning a microphone feature on asks for the microphone first; if that is refused the switch stays off.
    private func withMicrophone(_ on: Bool, _ set: @escaping (Bool) -> Void) {
        if !on { set(false); return }
        Mic.ask { ok in
            micRefused = !ok
            set(ok)
        }
    }

    private func saveSettings(_ p: Profile, _ change: (inout ProfileSettings) -> Void) {
        var c = p
        change(&c.settings)
        app.repo.saveProfile(c)
        app.changed()
    }

    @ViewBuilder private func detail(_ profile: Profile) -> some View {
        let targets = app.repo.targets(profileId)
        let active = targets.filter(\.active)
        let others = app.repo.profiles().filter { $0.id != profileId }
        let lockedHere = app.lockedProfileId == profileId
        let ent = app.entitlements()

        AdultScaffold(title: profile.nickname, onBack: { app.back() }) {
            header(profile)

            Text(PracticeDays.summary(Set((app.repo.trials(profileId) + app.repo.awayTrials(profileId)).map(\.localDay)), nowMs: Dates.nowMs(), offsetMin: app.tzOffsetMin(), goalDays: app.weeklyAim(profileId)))
                .font(.scaled(16)).foregroundColor(Theme.inkSoft).padding(.top, 10)
            if let n = app.therapistNote(profileId) {
                Text("From \(n.by ?? "your therapist"): \(n.text)").font(.scaled(16)).foregroundColor(Theme.ink).padding(.top, 4)
                if let r = n.reviewDate { MetaText(trf("Review date: {date}", ("date", SetupText.date(r)))) }
            }
            HStack {
                Button(tr("Progress")) { app.go(.progress(profileId)) }.buttonStyle(.borderedProminent)
                Button(tr("Scored session")) { scoredPicker = true }.buttonStyle(.borderedProminent).disabled(active.isEmpty)
            }
            .padding(.top, 12)
            HelpText("In a scored session you mark each word as Correct, With help or Not yet. Children never see a score.")

            HandoverSection(profile: profile)

            SectionTitle(trf("Sounds – Production ({count} of {maxActive} active)", ("count", active.count), ("maxActive", Target.maxActive)))
            if targets.isEmpty { HelpText(trf("No sounds yet. Add one so {name} can play.", ("name", profile.nickname))) }
            // Sounds marked as achieved are listed in their own section below (Update Brief 4, 2.10).
            ForEach(targets.filter { $0.status != .achieved }) { t in targetRow(t, activeCount: active.count) }
            HStack {
                Button(tr("Add a sound")) { app.go(.targetEditor(profileId, nil)) }.buttonStyle(.borderedProminent).disabled(active.count >= Target.maxActive)
                if !active.isEmpty && !others.isEmpty { Button(tr("Copy sounds to…")) { sheet = .copy }.buttonStyle(.bordered) }
            }
            Button(tr("Own words and pictures")) { app.go(.customWords(profileId)) }.buttonStyle(.bordered).padding(.top, 8)

            AchievedSection(profile: profile, targets: targets) { message = $0 }

            ListeningSettings(profile: profile)

            SectionTitle("Setup code")
            HelpText(trf("A therapist can set up {name}'s sounds and settings with a setup code: a QR code to scan or a code to type. Using a code replaces the current sounds. Past progress is always kept.", ("name", profile.nickname)))
            Flow {
                Button(tr("Scan or type a setup code")) { app.go(.setupCodeScan(profileId)) }.buttonStyle(.borderedProminent)
                Button(tr("Make a code from these sounds")) { app.resetSetupDraft(from: profile); app.go(.setupCodeCreate) }.buttonStyle(.bordered).disabled(active.isEmpty)
            }

            ThemePicker(profile: profile)

            settingsSection(profile)

            SectionTitle("This device")
            SwitchRow(label: "Only \(profile.nickname) can play on this device", isOn: lockedHere,
                      help: "Skips \"Who's playing?\". Useful on a child's own iPad or iPhone.") { on in
                app.repo.setSetting(SettingKey.lockedProfile, on ? profileId : nil)
                app.changed()
            }

            SectionTitle("History and profile")
            HStack {
                Button(tr("Clear old history")) { sheet = .clear }.buttonStyle(.bordered)
                Button(profile.archivedAt == nil ? "Archive" : "Unarchive") {
                    var c = profile
                    let archiving = profile.archivedAt == nil
                    c.archivedAt = archiving ? Dates.nowMs() : nil
                    app.repo.saveProfile(c)
                    app.changed()
                    if archiving { app.back() }
                }
                .buttonStyle(.bordered)
            }
            HelpText("Archived children are hidden from \"Who's playing?\" but keep their history.")
            Button(trf("Delete {name} and all their data", ("name", profile.nickname)), role: .destructive) { sheet = .delete }
                .buttonStyle(.bordered).tint(Palette.notYet).padding(.top, 8)
        }
        .alert(message ?? "", isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } })) {
            Button(tr("OK")) { message = nil }
        }
        .confirmationDialog(tr("Scored session: pick a game"), isPresented: $scoredPicker, titleVisibility: .visible) {
            ForEach(Games.ids.filter { ent.canPlay($0) }, id: \.self) { id in
                Button(Games.name(id)) { app.go(.play(profileId, id, true)) }
            }
            Button(tr("Cancel"), role: .cancel) {}
        }
        .sheet(item: $sheet) { which in
            Group {
                switch which {
                case .delete:
                    ConfirmTypedView(
                        title: "Delete \(profile.nickname)?",
                        message: "This removes the profile, sounds, rewards and all practice history from this device. It can't be undone.",
                        word: profile.nickname, onCancel: { sheet = nil }
                    ) {
                        app.repo.deleteProfile(profileId)
                        if lockedHere { app.repo.setSetting(SettingKey.lockedProfile, nil) }
                        sheet = nil
                        app.changed()
                        app.back()
                    }
                case .clear:
                    ClearHistoryView(onCancel: { sheet = nil }) { days in
                        app.repo.clearHistoryBefore(profileId, day: Dates.addDays(app.today(), -days))
                        sheet = nil
                        app.changed()
                    }
                case .copy:
                    CopySoundsView(profile: profile, active: active, others: others, onCancel: { sheet = nil }) { skipped in
                        sheet = nil
                        app.changed()
                        message = skipped > 0
                            ? "Copied. \(skipped) sound(s) were skipped because a child already had \(Target.maxActive) active sounds."
                            : "Copied."
                    }
                }
            }
            .environmentObject(app)
        }
    }

    @ViewBuilder private func header(_ profile: Profile) -> some View {
        HStack(spacing: 12) {
            AvatarBubble(avatar: app.avatar(profile.avatarId), size: 64)
            VStack(alignment: .leading, spacing: 2) {
                Text(profile.nickname).font(.scaled(22, weight: .bold)).foregroundColor(Palette.ink)
                MetaText([profile.group, "Age " + ageLabel(profile.ageBand)].compactMap { $0 }.joined(separator: " · "))
            }
            Spacer()
            Button(editing ? "Close" : "Edit") {
                if !editing {
                    nickname = profile.nickname; avatar = profile.avatarId; group = profile.group ?? ""; age = profile.ageBand; notes = profile.notes
                }
                editing.toggle()
            }
            .buttonStyle(.bordered)
        }
        .padding(.top, 12)
        if editing {
            ProfileFields(nickname: $nickname, avatar: $avatar, group: $group, age: $age)
            Text(tr("Notes for adults (optional)")).font(.scaled(16, weight: .semibold))
            TextEditor(text: $notes).accessibilityLabel(tr("Notes for adults (optional)"))
                .frame(minHeight: 100)
                .overlay(RoundedRectangle(cornerRadius: 8).stroke(Color(hex: 0xCBD2D9)))
                .onChange(of: notes) { if $0.count > Profile.maxNotes { notes = String($0.prefix(Profile.maxNotes)) } }
            HelpText(trf("{count}/{maxNotes}. Never shown to the child.", ("count", notes.count), ("maxNotes", Profile.maxNotes)))
            Button(tr("Save")) {
                var c = profile
                let g = group.trimmingCharacters(in: .whitespaces)
                c.nickname = nickname; c.avatarId = avatar; c.group = g.isEmpty ? nil : g; c.ageBand = age; c.notes = notes
                app.repo.saveProfile(c)
                editing = false
                app.changed()
            }
            .buttonStyle(.borderedProminent)
            .disabled(nickname.trimmingCharacters(in: .whitespaces).isEmpty)
        }
    }

    private func targetRow(_ t: Target, activeCount: Int) -> some View {
        // The switch sits beside the tappable area, not inside it, so both respond.
        CardBox {
            HStack {
                Button { app.go(.targetEditor(profileId, t.id)) } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(ReportHtml.targetLabel(app.pack, t)).font(.scaled(18, weight: .semibold))
                                .foregroundColor(t.active ? Palette.ink : Palette.muted)
                            MetaText(ReportHtml.levelName(t.level) + " · " + modeName(t.promptMode) + (t.weight > 1 ? " · extra practice" : ""))
                        }
                        Spacer()
                        Image(systemName: "chevron.right").foregroundColor(Palette.muted)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                Toggle(tr("Active"), isOn: Binding(get: { t.active }, set: { on in
                    if on && activeCount >= Target.maxActive {
                        message = "A child can have up to \(Target.maxActive) active sounds. Turn one off first."
                    } else {
                        app.repo.setTargetActive(t, on)
                        app.changed()
                    }
                }))
                .labelsHidden()
            }
        }
    }

    @ViewBuilder private func settingsSection(_ profile: Profile) -> some View {
        let s = profile.settings
        SectionTitle("Practice settings")
        StepperRow(label: "Words per game", value: s.trialsPerGame, range: 10...50, step: 5) { v in saveSettings(profile) { $0.trialsPerGame = v } }
        Text(tr("Say each word")).font(.scaled(16)).padding(.top, 6)
        HStack {
            ForEach([1, 3, 5], id: \.self) { n in
                Chip(n == 1 ? "Once" : "\(n) times", s.repetitions == n || (n == 3 && (s.repetitions == 2 || s.repetitions == 4))) { saveSettings(profile) { $0.repetitions = n } }
            }
        }
        HelpText("How many times the child says a word before their turn in the game.")
        StepperRow(label: "Daily goal", value: s.dailyGoal, range: 20...200, step: 10, help: "Words per day. It fills the rainbow on the child's home screen.") { v in
            saveSettings(profile) { $0.dailyGoal = v }
        }
        Text(tr("Scoring buttons")).font(.scaled(16)).padding(.top, 6)
        HStack {
            Chip("Correct / With help / Not yet", s.scoringButtons == .three) { saveSettings(profile) { $0.scoringButtons = .three } }
            Chip("Correct / Not yet", s.scoringButtons == .two) { saveSettings(profile) { $0.scoringButtons = .two } }
        }
        SwitchRow(label: "Show the written word", isOn: s.writtenWord, help: "For children who are reading.") { v in saveSettings(profile) { $0.writtenWord = v } }
        SwitchRow(label: "Calm mode", isOn: s.calmMode,
                  help: "Less movement, no confetti, quieter sound effects and softer colours. Pip's voice stays the same, buttons stay where they are, and nothing pops up by surprise: a new vehicle is shown at the end of a game.") { v in
            saveSettings(profile) { $0.calmMode = v }
        }
        SwitchRow(label: "\"First, then\" board", isOn: s.firstThen,
                  help: "Before each game, a board shows what comes first (the game) and then (the sticker or stars). Each part gets a tick when it is done.") { v in
            saveSettings(profile) { $0.firstThen = v }
        }
        SwitchRow(label: "Move on when the child speaks", isOn: s.voiceTrigger && Mic.allowed,
                  help: "The game moves on when it hears the child say something, so they don't need to press the button. It only listens for a voice. It does not check the word, and nothing is recorded or sent anywhere. Works best in a quiet room.") { v in
            withMicrophone(v) { ok in saveSettings(profile) { $0.voiceTrigger = ok } }
        }
        SwitchRow(label: "Record and listen back", isOn: s.recordPlayback && Mic.allowed,
                  help: "Adds a microphone button so the child can hear themselves, then the model again. The recording is deleted as soon as it has played.") { v in
            withMicrophone(v) { ok in saveSettings(profile) { $0.recordPlayback = ok } }
        }
        // Child self-check (Update Brief 4, 2.3) works on the recording, so it is offered once Record and listen back is on.
        if (s.recordPlayback && Mic.allowed) || s.childSelfCheck {
            SwitchRow(label: "Child checks their own word", isOn: s.childSelfCheck,
                      help: s.recordPlayback && Mic.allowed
                        ? "After hearing their recording, Pip asks \"Did that sound right?\" and the child taps thumbs up or try again. They get a star either way. Then you score as usual. Progress shows how often the child agreed with you."
                        : "Needs Record and listen back, above.") { v in saveSettings(profile) { $0.childSelfCheck = v } }
        }
        if micRefused { Text(tr("The microphone is switched off for this app. Turn it on in the Settings app, under Speech Practice.")).font(.scaled(15)).foregroundColor(Palette.help) }
        SliderRow(label: "Voice", value: s.voiceVolume) { v in saveSettings(profile) { $0.voiceVolume = v } }
        SliderRow(label: "Effects", value: s.effectsVolume) { v in saveSettings(profile) { $0.effectsVolume = v } }
        SliderRow(label: "Music", value: s.musicVolume) { v in saveSettings(profile) { $0.musicVolume = v } }
        StepperRow(label: "Review flag at", value: s.reviewThreshold, range: 50...100, step: 5,
                   help: "Progress shows a \"ready for review\" note after 3 scored sessions in a row at or above this % Correct. It's only a prompt to check with the therapist.") { v in
            saveSettings(profile) { $0.reviewThreshold = v }
        }
    }
}

struct ClearHistoryView: View {
    let onCancel: () -> Void
    let onConfirm: (Int) -> Void
    @State private var days = 90

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack {
                        ForEach([30, 90, 365], id: \.self) { d in Chip(d == 365 ? "1 year" : "\(d) days", days == d) { days = d } }
                    }
                } header: { Text(tr("Delete practice records older than")) } footer: { Text(tr("Rewards and sounds are kept.")) }
                Section { Button(tr("Delete records"), role: .destructive) { onConfirm(days) } }
            }
            .navigationTitle(tr("Clear old history")).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button(tr("Cancel"), action: onCancel) } }
        }
    }
}

struct CopySoundsView: View {
    @EnvironmentObject var app: AppState
    let profile: Profile
    let active: [Target]
    let others: [Profile]
    let onCancel: () -> Void
    let onDone: (Int) -> Void
    @State private var chosen: Set<String> = []

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    ForEach(others) { o in
                        Toggle(o.nickname + (o.group.map { " · \($0)" } ?? ""), isOn: Binding(
                            get: { chosen.contains(o.id) },
                            set: { if $0 { chosen.insert(o.id) } else { chosen.remove(o.id) } }
                        ))
                    }
                } header: {
                    Text(trf("Copy {name}'s active sounds (with their settings) to:", ("name", profile.nickname)))
                } footer: {
                    Text(trf("Sounds a child already has are skipped. A child can have up to {maxActive} active sounds.", ("maxActive", Target.maxActive)))
                }
            }
            .navigationTitle(tr("Copy sounds")).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(tr("Cancel"), action: onCancel) }
                ToolbarItem(placement: .confirmationAction) { Button(tr("Copy"), action: copy).disabled(chosen.isEmpty) }
            }
        }
    }

    private func copy() {
        var skipped = 0
        for id in chosen {
            let theirs = app.repo.targets(id).filter(\.active)
            var count = theirs.count
            for t in active {
                if theirs.contains(where: { $0.soundId == t.soundId && $0.position == t.position }) { continue }
                if count >= Target.maxActive { skipped += 1; continue }
                var c = t
                c.id = app.repo.newId(); c.profileId = id; c.hiddenItemIds = []; c.startedAt = Dates.nowMs(); c.endedAt = nil
                app.repo.saveTarget(c)
                count += 1
            }
        }
        onDone(skipped)
    }
}

// MARK: - Target editor (TGT-01..12)

struct TargetEditorScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    let targetId: String?

    var body: some View {
        let _ = app.version
        if let profile = app.repo.profile(profileId) {
            let all = app.repo.targets(profileId)
            TargetEditorForm(profile: profile, all: all, existing: all.first { $0.id == targetId })
        } else {
            Color.clear.onAppear { app.back() }
        }
    }
}

struct TargetEditorForm: View {
    @EnvironmentObject var app: AppState
    let profile: Profile
    let all: [Target]
    let existing: Target?

    @State private var sound: String?
    @State private var positions: Set<Position>
    @State private var level: Level
    @State private var mode: PromptMode
    @State private var stem: String?
    @State private var excluded: Set<String>
    @State private var weight: Int
    @State private var listenFirst: Bool
    @State private var hidden: Set<String>
    @State private var lengths: Set<Int>
    @State private var showExcluded: Bool
    @State private var confirmReplace = false
    @State private var confirmAchieved = false

    init(profile: Profile, all: [Target], existing: Target?) {
        self.profile = profile
        self.all = all
        self.existing = existing
        _sound = State(initialValue: existing?.soundId)
        _positions = State(initialValue: existing.map { [$0.position] } ?? [.initial])
        _level = State(initialValue: existing?.level ?? .words)
        _mode = State(initialValue: existing?.promptMode ?? .listenAndCopy)
        _stem = State(initialValue: existing?.carrierStemId)
        _excluded = State(initialValue: existing?.excludedSounds ?? [])
        _weight = State(initialValue: existing?.weight ?? 1)
        _listenFirst = State(initialValue: existing?.listenFirst ?? false)
        _hidden = State(initialValue: existing?.hiddenItemIds ?? [])
        // Start from what was saved, or from the ticks for the child's age (4–5: one and two syllables).
        _lengths = State(initialValue: existing.flatMap { $0.syllables.isEmpty ? nil : $0.syllables } ?? (profile.ageBand == .young ? [1, 2] : [1, 2, 3, 4]))
        _showExcluded = State(initialValue: !(existing?.excludedSounds.isEmpty ?? true))
    }

    private var def: SoundDef? { sound.flatMap { app.pack.soundById[$0] } }

    private var validPositions: [Position] {
        guard let def else { return [] }
        // A sound with one place only (clusters, "ng", some vowels) always uses that place.
        if def.positionList.count == 1 { return def.positionList }
        return def.positionList.filter { positions.contains($0) }
    }

    private var previews: [Target] {
        validPositions.map { p in
            var t = existing ?? Target(id: "preview", profileId: profile.id, soundId: sound ?? "", position: p, level: level, promptMode: mode, startedAt: 0)
            t.soundId = sound ?? ""; t.position = p; t.level = level; t.promptMode = mode
            t.carrierStemId = stem; t.excludedSounds = excluded; t.hiddenItemIds = hidden; t.syllables = lengths
            return t
        }
    }

    private var identityChanged: Bool {
        guard let e = existing else { return false }
        return e.soundId != sound || e.position != validPositions.first || e.level != level
    }

    private func save() {
        if let e = existing {
            guard let p = validPositions.first, let s = sound else { return }
            var base = identityChanged ? app.repo.replaceTarget(e, sound: s, position: p, level: level) : e
            base.promptMode = mode; base.carrierStemId = stem; base.excludedSounds = excluded; base.weight = weight; base.hiddenItemIds = hidden; base.syllables = lengths
            base.listenFirst = listenFirst
            app.repo.saveTarget(base)
        } else {
            for t in previews {
                var c = t
                c.id = app.repo.newId(); c.weight = weight; c.listenFirst = listenFirst; c.startedAt = Dates.nowMs()
                app.repo.saveTarget(c)
            }
        }
        app.changed()
        app.back()
    }

    var body: some View {
        let activeOthers = all.filter { $0.active && $0.id != existing?.id }
        let duplicates = validPositions.filter { p in activeOthers.contains { $0.soundId == sound && $0.position == p } }
        let tooMany = activeOthers.count + validPositions.count > Target.maxActive

        AdultScaffold(title: existing == nil ? "Add a sound" : "Edit sound", onBack: { app.back() }) {
            SectionTitle("Sound")
            SoundGrid(selected: Set([sound].compactMap { $0 }), targetableOnly: true) { id in
                sound = id
                guard let d = app.pack.soundById[id] else { return }
                if d.card == nil && level == .isolation { level = .words }
                let kept = positions.filter { d.positionList.contains($0) }
                positions = kept.isEmpty ? Set(d.positionList.prefix(1)) : kept
            }
            if let d = def { soundOptions(d) }

            Spacer(minLength: 16)
            if !duplicates.isEmpty { Text(trf("{name} already has this sound in that position.", ("name", profile.nickname))).foregroundColor(Palette.help) }
            if tooMany { Text(trf("A child can have up to {maxActive} active sounds. Turn one off first.", ("maxActive", Target.maxActive))).foregroundColor(Palette.help) }
            if identityChanged {
                HelpText("Changing the sound, position or level starts a new target so progress stays accurate. The old one is kept in history.")
            }
            Button { if identityChanged { confirmReplace = true } else { save() } } label: {
                Text(existing == nil ? "Add" : "Save").font(.scaled(18, weight: .semibold)).frame(minWidth: 100, minHeight: 40)
            }
            .buttonStyle(.borderedProminent)
            .disabled(def == nil || validPositions.isEmpty || !duplicates.isEmpty || tooMany)
            if let e = existing {
                Button(tr("Stop practising this sound")) {
                    if e.active { app.repo.setTargetActive(e, false); app.changed() }
                    app.back()
                }
                .buttonStyle(.bordered).padding(.top, 8)
                // Update Brief 4, 2.10: the sound moves to the Achieved list, keeps all its practice, and gets a certificate.
                if e.status == .active {
                    Button(tr("Mark this sound as achieved")) { confirmAchieved = true }.buttonStyle(.bordered).padding(.top, 8)
                }
            }
        }
        .alert(tr("Mark as achieved?"), isPresented: $confirmAchieved) {
            Button(tr("Mark as achieved")) {
                if let e = existing { app.replace(.certificate(profile.id, app.markAchieved(profile.id, e))) }
            }
            Button(tr("Cancel"), role: .cancel) {}
        } message: {
            Text("\(existing.map { ReportHtml.targetLabel(app.pack, $0) } ?? "This sound") moves to the Achieved list on \(profile.nickname)'s page and stops coming up in games. All its practice stays in Progress, and you can practise it again at any time. Next, you can print or share a certificate.")
        }
        .alert(tr("Start a new target?"), isPresented: $confirmReplace) {
            Button(tr("Start new target")) { save() }
            Button(tr("Cancel"), role: .cancel) {}
        } message: {
            Text(tr("The old target ends today and keeps its history. Progress for the new one starts from zero."))
        }
    }

    private func lengthLabel(_ n: Int) -> String {
        switch n {
        case 1: return "1 syllable"
        case 4: return "4+ syllables"
        default: return "\(n) syllables"
        }
    }

    private func mixedHelp(_ stems: [CarrierStem]) -> String {
        let list = stems.map { "\"" + $0.text.replacingOccurrences(of: "___", with: "…") + "\"" }.joined(separator: ", ")
        return "Mixed changes the phrase every time and never uses one twice in a row: \(list). Phrases with the target sound, its partner sound (like k and g) or a left-out sound are not used."
    }

    private func twoWordHelp(_ mods: [PhraseModifier]) -> String {
        let before = mods.first { !$0.after }?.text ?? "big"
        let after = mods.first { $0.after }?.text ?? "jumping"
        let list = mods.map(\.text).joined(separator: ", ")
        return "A describing word before (\"\(before) …\") or an action word after (\"… \(after)\"), changing every time. The picture acts the phrase out. Words used: \(list)."
    }

    @ViewBuilder private func soundOptions(_ def: SoundDef) -> some View {
        if def.positionList.count > 1 {
            SectionTitle("Word position")
            HelpText(S.positionHelp + (existing == nil ? " Pick more than one to add a sound for each." : ""))
            HStack {
                ForEach(def.positionList, id: \.self) { p in
                    Chip(positionShort(p), positions.contains(p)) {
                        if existing != nil { positions = [p] } else if positions.contains(p) { positions.remove(p) } else { positions.insert(p) }
                    }
                }
            }
        }
        LevelPicker(level: $level, noIsolation: def.card == nil)
        PromptModePicker(mode: $mode)

        if level != .isolation, let first = previews.first {
            let counts = app.engine.syllableCounts(first)
            SectionTitle("Word length")
            HStack {
                ForEach(PracticeEngine.syllableBuckets, id: \.self) { n in
                    let have = counts[n] ?? 0
                    Chip(lengthLabel(n), lengths.contains(n) && have > 0) {
                        if lengths.contains(n) { if lengths.count > 1 { lengths.remove(n) } } else { lengths.insert(n) }
                    }
                    .disabled(have == 0).opacity(have == 0 ? 0.4 : 1)
                }
            }
            let total = previews.reduce(0) { $0 + app.engine.poolSize($1, ageBand: profile.ageBand, custom: app.repo.customItems(profile.id)) }
            Text(total == 1 ? "1 word matches" : "\(total) words match").font(.scaled(16, weight: .bold)).foregroundColor(total < 5 ? Palette.help : Palette.primary)
            HelpText("Tick the word lengths to practise. Greyed-out lengths have no words for this sound and position.")
        }

        if level == .carrier, let first = previews.first {
            let suitable = app.engine.carrierStems(first)
            SectionTitle("Carrier phrase")
            Flow {
                Chip("Mixed", stem == nil) { stem = nil }
                ForEach(app.pack.carrierStems) { c in Chip("\"" + c.text.replacingOccurrences(of: "___", with: "…") + "\"", stem == c.id) { stem = c.id } }
            }
            HelpText(stem == nil ? mixedHelp(suitable) : "The same phrase every time.")
        }
        if level == .twoWord, let first = previews.first {
            let mods = app.engine.modifiers(first)
            SectionTitle("Two-word phrases")
            HelpText(twoWordHelp(mods))
        }

        SwitchRow(label: "Practise this sound more often", isOn: weight > 1, help: "Comes up about twice as often as the others.") { weight = $0 ? 2 : 1 }
        // Update Brief 4, 2.8: off by default.
        SwitchRow(label: "Listen first", isOn: listenFirst,
                  help: "Before each game, the bird says 10 to 15 words with this sound while their pictures float past. The child just listens: about 30 seconds, with a Skip button for you.") { listenFirst = $0 }
        SwitchRow(label: "Leave out words with other sounds", isOn: showExcluded,
                  help: "For example, leave out words with \"r\" if the child can't say it yet.") { on in
            showExcluded = on
            if !on { excluded = [] }
        }
        if showExcluded {
            SoundGrid(selected: excluded, targetableOnly: false, disabled: Set([sound].compactMap { $0 })) { id in
                if excluded.contains(id) { excluded.remove(id) } else { excluded.insert(id) }
            }
        }

        ForEach(previews, id: \.position) { t in wordPreview(t, def: def) }
    }

    @ViewBuilder private func wordPreview(_ t: Target, def: SoundDef) -> some View {
        let custom = app.repo.customItems(profile.id)
        let items = app.engine.itemsFor(t, ageBand: profile.ageBand, includeHidden: true)
        let usable = app.engine.poolSize(t, ageBand: profile.ageBand, custom: custom)
        SectionTitle("Words: \(ReportHtml.targetLabel(app.pack, t)) (\(usable))")
        if level == .isolation {
            HelpText("Uses the sound card: \(def.card?.name ?? def.label).")
        } else {
            if usable < 5 {
                Text(trf("Only {usable} words fit these choices. Try a different level, fewer left-out sounds, or add your own words.", ("usable", usable)))
                    .font(.scaled(15)).foregroundColor(Palette.help)
            }
            HelpText("Tap a word to hide it (for example, if the child doesn't know it). Tap again to bring it back.")
            Flow(spacing: 6) {
                ForEach(items) { item in
                    let isHidden = hidden.contains(item.id)
                    Chip(item.text + (isHidden ? " (hidden)" : ""), !isHidden) {
                        if isHidden { hidden.remove(item.id) } else { hidden.insert(item.id) }
                    }
                }
            }
            if let f = items.first {
                MetaText("Example: " + app.engine.phrase(t, word: f.text, article: f.article, sentence: f.sentence, variant: 0))
            }
        }
    }
}

// MARK: - Bulk add (PRF-08)

struct BulkAddScreen: View {
    @EnvironmentObject var app: AppState
    @State private var text = ""
    @State private var group = ""
    @State private var age: AgeBand?

    private var names: [String] {
        var seen = Set<String>()
        return text.split(whereSeparator: \.isNewline)
            .map { String($0.trimmingCharacters(in: .whitespaces).prefix(Profile.maxNickname)) }
            .filter { !$0.isEmpty && seen.insert($0).inserted }
    }

    var body: some View {
        AdultScaffold(title: "Add several children", onBack: { app.back() }) {
            HelpText("One first name or nickname per line. Each child gets a different picture, which you can change later.")
            Text(tr("Names")).font(.scaled(16, weight: .semibold))
            TextEditor(text: $text).frame(minHeight: 180).overlay(RoundedRectangle(cornerRadius: 8).stroke(Color(hex: 0xCBD2D9)))
                .accessibilityLabel(tr("Names"))
            TextField(tr("Group (optional)"), text: $group).textFieldStyle(.roundedBorder).padding(.top, 8)
                .onChange(of: group) { if $0.count > 30 { group = String($0.prefix(30)) } }
            SectionTitle("Age")
            HStack { ForEach([AgeBand.young, AgeBand.older, nil], id: \.self) { a in Chip(ageLabel(a), age == a) { age = a } } }
            Button(trf("Add {count} children", ("count", names.count))) {
                var used = Set(app.repo.profiles(includeArchived: true).map(\.avatarId))
                let g = group.trimmingCharacters(in: .whitespaces)
                for n in names {
                    let av = app.pack.avatars.first { !used.contains($0.id) } ?? app.pack.avatars.randomElement()!
                    used.insert(av.id)
                    app.repo.createProfile(nickname: n, avatarId: av.id, group: g.isEmpty ? nil : g, ageBand: age)
                }
                app.changed()
                app.back()
            }
            .buttonStyle(.borderedProminent).disabled(names.isEmpty).padding(.top, 16)
            HelpText("Then open each child to choose their sounds, or set one child up and use \"Copy sounds to…\".")
        }
    }
}

// MARK: - Group overview (RPT-07)

struct GroupOverviewScreen: View {
    @EnvironmentObject var app: AppState
    @State private var picked = false
    @State private var chosen: String?

    var body: some View {
        let _ = app.version
        let profiles = app.repo.profiles()
        let groups = Array(Set(profiles.compactMap(\.group))).sorted()
        let group = picked ? chosen : groups.first
        let today = app.today()
        let weekStart = Dates.weekStart(today)

        AdultScaffold(title: "Group overview", onBack: { app.back() }) {
            Flow {
                ForEach(groups, id: \.self) { g in Chip(g, g == group) { picked = true; chosen = g } }
                Chip("No group", group == nil) { picked = true; chosen = nil }
            }
            .padding(.top, 8)
            HelpText(trf("This week is from Monday {weekStart}. Accuracy uses scored trials in the last 30 days.", ("weekStart", weekStart)))
            HStack {
                Text(tr("Child")).bold().frame(maxWidth: .infinity, alignment: .leading).layoutPriority(2)
                Text(tr("Words this week")).bold().frame(width: 90, alignment: .leading)
                Text(tr("Days this week")).bold().frame(width: 80, alignment: .leading)
                Text(verbatim: "% Correct").bold().frame(width: 80, alignment: .leading)
            }
            .font(.scaled(14))
            .padding(8)
            .background(Color(hex: 0xEDE6D8))
            ForEach(profiles.filter { $0.group == group }) { p in row(p, today: today, weekStart: weekStart) }
        }
    }

    private func row(_ p: Profile, today: String, weekStart: String) -> some View {
        let trials = app.repo.trials(p.id)
        let week = (trials + app.repo.awayTrials(p.id)).filter { $0.localDay >= weekStart }
        let since = Dates.addDays(today, -29)
        let recent = trials.filter { $0.localDay >= since && $0.result.isScored }
        let targets = app.repo.targets(p.id).filter(\.active)
        let review = targets.contains { t in Stats.readyForReview(trials.filter { $0.targetId == t.id }, threshold: p.settings.reviewThreshold) }
        return CardBox(onTap: { app.go(.progress(p.id)) }) {
            HStack {
                HStack(spacing: 8) {
                    AvatarBubble(avatar: app.avatar(p.avatarId), size: 36)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(p.nickname).font(.scaled(16, weight: .semibold)).foregroundColor(Palette.ink)
                        if review { MetaText("Ready for review") }
                        if targets.isEmpty { MetaText("No sounds chosen") }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading).layoutPriority(2)
                Text("\(week.count)").frame(width: 90, alignment: .leading)
                Text("\(Stats.practiceDays(week))").frame(width: 80, alignment: .leading)
                Text(Stats.whole(Stats.counts(recent).pctCorrect)).frame(width: 80, alignment: .leading)
            }
            .monospacedDigit()
        }
    }
}

// MARK: - Device settings (SET-08..12, ADL-05)

private enum SettingsSheet: String, Identifiable {
    case pin, delete, plans
    var id: String { rawValue }
}

struct DeviceSettingsScreen: View {
    @EnvironmentObject var app: AppState
    @EnvironmentObject var store: Store
    @State private var sheet: SettingsSheet?
    @State private var recovery: String?
    @State private var reminderRefused = false

    private func saveReminder(_ minutes: Int?, _ days: Set<Int>) {
        Reminder.save(app.repo, minutes: minutes, days: days)
        app.changed()
        Reminder.reschedule(app)
    }

    private func saveLanguage(_ key: String, _ value: String?) {
        app.repo.setSetting(key, value)
        app.changed()
        app.applyAdultLanguage()
    }

    private func reminderDate(_ minutes: Int) -> Date {
        Calendar.current.date(bySettingHour: minutes / 60, minute: minutes % 60, second: 0, of: Date()) ?? Date()
    }

    var body: some View {
        let _ = app.version
        let backupsOn = app.repo.setting(SettingKey.backups) != "off"
        let ent = app.entitlements()

        AdultScaffold(title: "Settings", onBack: { app.back() }) {
            // Update Brief 4, 3.4: the grown-ups' screens in another language. Languages still waiting for a native
            // speaker's check are offered only when the switch below is on.
            if !app.pack.adultLanguages.isEmpty {
                let drafts = app.repo.setting(AdultText.draftsSetting) == "on"
                SectionTitle("Language for grown-ups' screens")
                HelpText("Settings, coaching cards, the weekly summary, progress and away-from-the-screen ideas. Children's words, phrases and the bird's voice stay in English, and so do the reports you share.")
                Flow {
                    ForEach(AdultText.offered(app.pack.adultLanguages, drafts: drafts), id: \.code) { l in
                        Chip(AdultText.label(l), app.adultLanguage == l.code) { saveLanguage(AdultText.setting, l.code) }
                    }
                }
                SwitchRow(label: "Show languages that still need checking", isOn: drafts,
                          help: "These are first drafts made by computer. A native speaker has not checked them yet, so some wording may be wrong. Anything not yet translated shows in English.") { on in saveLanguage(AdultText.draftsSetting, on ? "on" : nil) }
            }

            SectionTitle("Scoring buttons")
            HelpText("Which side of the screen the adult's scoring buttons sit, so they're easy to reach.")
            HStack {
                Chip("Left or top", app.barOnLeft) { app.barOnLeft = true }
                Chip("Right or bottom", !app.barOnLeft) { app.barOnLeft = false }
            }

            SectionTitle("Daily practice reminder")
            let rs = app.repo.adultSettings()
            SwitchRow(label: "Remind me to practise", isOn: rs.reminderMinutes != nil,
                      help: "A friendly reminder for you, never for the child, at the time and on the days you choose. It is made on this device and is skipped on days when the practice has already happened.") { on in
                if on {
                    // Permission is asked for only now, when the reminder is switched on.
                    Reminder.ask { ok in
                        reminderRefused = !ok
                        if ok { saveReminder(rs.reminderMinutes ?? Reminders.defaultMinutes, rs.reminderDays) }
                    }
                } else {
                    reminderRefused = false
                    saveReminder(nil, rs.reminderDays)
                }
            }
            if let minutes = rs.reminderMinutes {
                DatePicker(tr("Time"), selection: Binding(get: { reminderDate(minutes) }, set: { d in
                    let c = Calendar.current.dateComponents([.hour, .minute], from: d)
                    saveReminder((c.hour ?? 0) * 60 + (c.minute ?? 0), rs.reminderDays)
                }), displayedComponents: .hourAndMinute)
                .font(.scaled(16)).frame(minHeight: 44)
                Text(tr("Days")).font(.scaled(16)).padding(.top, 4)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack {
                        ForEach(0..<7, id: \.self) { d in
                            Chip(Reminders.dayShort[d], rs.reminderDays.contains(d)) {
                                var next = rs.reminderDays
                                if next.contains(d) { next.remove(d) } else { next.insert(d) }
                                if !next.isEmpty { saveReminder(minutes, next) }
                            }
                        }
                    }
                }
                HStack {
                    Chip("Every day", rs.reminderDays == AdultSettings.allDays) { saveReminder(minutes, AdultSettings.allDays) }
                    Chip("Weekdays", rs.reminderDays == Reminders.weekdays) { saveReminder(minutes, Reminders.weekdays) }
                }
                let named = Reminders.named(app.repo.profiles(), lockedProfileId: app.lockedProfileId)
                MetaText("\(Reminders.summary(rs)): \"\(Reminders.message(named.map(\.nickname)))\"")
            }
            if reminderRefused { HelpText("Notifications are switched off for this app. Allow them in the device's Settings, then switch the reminder on again.") }

            SectionTitle("Weekly summary")
            HelpText("A short, friendly summary of each child's week appears on the grown-ups' home screen on this day. It is also on each child's Progress page at any time.")
            ScrollView(.horizontal, showsIndicators: false) {
                HStack {
                    let summaryDay = app.repo.adultSettings().weeklySummaryDay
                    ForEach(0..<7, id: \.self) { d in
                        Chip(String(WeeklySummary.dayNames[d].prefix(3)), summaryDay == d) {
                            app.repo.setSetting(AdultSettings.summaryDayKey, String(d))
                            app.changed()
                        }
                    }
                }
            }

            // Update Brief 4, 2.4: on by default. Only the season's touches go; the weekly visitor stays.
            SectionTitle("The children's map")
            SwitchRow(label: "Seasonal decorations", isOn: app.repo.adultSettings().seasonalDecorations,
                      help: "Snow in winter, flowers in spring, sunshine in summer, autumn leaves and Christmas in December, by this device's date.") { on in
                app.repo.setSetting(AdultSettings.seasonalKey, on ? nil : "off")
                app.changed()
            }

            NextStepSettings()

            SectionTitle("Switching player")
            HStack {
                Chip("Children can switch", !app.adultsSwitch) { app.repo.setSetting(SettingKey.switching, nil); app.changed() }
                Chip("Only adults can switch", app.adultsSwitch) { app.repo.setSetting(SettingKey.switching, "adults"); app.changed() }
            }
            HelpText("In a classroom, \"only adults\" stops children playing as each other.")

            SectionTitle("Adult PIN")
            if app.hasPin {
                Text(tr("A PIN is set.")).font(.scaled(16))
                HStack {
                    Button(tr("Change PIN")) { sheet = .pin }.buttonStyle(.bordered)
                    Button(tr("Remove PIN")) { app.clearPin() }.buttonStyle(.bordered)
                }
            } else {
                HelpText("Optional. Adds a 4-digit PIN after the grown-up question.")
                Button(tr("Set a PIN")) { sheet = .pin }.buttonStyle(.borderedProminent)
            }

            SectionTitle("Help for adults")
            HelpText("Short cards for each sound: how it's made, cues to try, and when to press With help. In a game, tap Help on the grown-up's buttons.")
            Button(tr("Coaching cards")) { app.go(.coachingCards) }.buttonStyle(.bordered)

            SectionTitle("For therapists and teachers")
            HelpText("Make a setup code that sets up a child's sounds on a family's device, or look at a progress summary a family sent you.")
            HStack {
                Button(tr("Create setup code")) { app.go(.setupCodeCreate) }.buttonStyle(.borderedProminent)
                Button(tr("Scan or type a summary")) { app.go(.setupCodeScan(nil)) }.buttonStyle(.bordered)
            }

            // Update Brief 4, 3.3
            SectionTitle("Move children to another device")
            HelpText("Export a child (or a whole group) to a file locked with a password, then import it on the other phone or tablet, iPhone or Android.")
            Flow {
                Button(tr("Export profile")) { app.go(.profileExport(nil)) }.buttonStyle(.bordered)
                Button(tr("Import profile")) { app.go(.profileImport) }.buttonStyle(.bordered)
            }

            SectionTitle("Backups")
            SwitchRow(label: "Include in device backups", isOn: backupsOn,
                      help: "When on, the app's data is included in your own iCloud or computer backup if you use one. Nothing is sent to us.") { app.setBackups($0) }

            UsageSection()

            SectionTitle("Purchases")
            if ent.selling {
                Text(trf("{name} plan", ("name", Plans.name(ent.plan)))).font(.scaled(16))
                HStack {
                    Button(ent.isFull ? "See plans" : "See plans and start a free week") { sheet = .plans }.buttonStyle(.borderedProminent)
                    if ent.isFull, let manage = URL(string: "https://apps.apple.com/account/subscriptions") {
                        Link(tr("Manage or cancel"), destination: manage).buttonStyle(.bordered)
                    }
                }
            } else {
                Text(tr("Everything is unlocked in this test version.")).font(.scaled(16))
                Button(tr("See the plans that will be on sale")) { sheet = .plans }.buttonStyle(.bordered)
            }

            if !app.pack.release {
                SectionTitle("Testing")
                HelpText("Development builds only. Adds a child called Demo with about four weeks of made-up practice, so you can try progress, the review note and exports straight away. Delete it like any other child.")
                Button(tr("Add a demo child")) { let p = app.addDemoChild(); app.go(.progress(p.id)) }.buttonStyle(.bordered)
            }

            SectionTitle("Delete all data")
            HelpText("Removes every child, all history and all settings from this device.")
            Button(tr("Delete all data"), role: .destructive) { sheet = .delete }.buttonStyle(.bordered).tint(Palette.notYet)
        }
        .sheet(item: $sheet) { which in
            switch which {
            case .pin:
                NewPinView(onCancel: { sheet = nil }) { pin in
                    sheet = nil
                    recovery = app.setPin(pin)
                }
            case .plans:
                PlansView(onClose: { sheet = nil }).environmentObject(app).environmentObject(store)
            case .delete:
                ConfirmTypedView(
                    title: "Delete all data?",
                    message: "Every child, all practice history, rewards and settings will be removed from this device. This can't be undone.",
                    word: "DELETE", onCancel: { sheet = nil }
                ) {
                    sheet = nil
                    app.repo.deleteEverything()
                    app.lockAdult()
                    app.changed()
                    app.resetTo(.welcome)
                }
            }
        }
        .onAppear { if app.showPlansOnOpen { app.showPlansOnOpen = false; sheet = .plans } }
        .alert(tr("Recovery code"), isPresented: Binding(get: { recovery != nil }, set: { _ in })) {
            Button(tr("I've written it down")) { recovery = nil }
        } message: {
            Text("Write this down. It's shown only once and lets you reset the PIN if you forget it.\n\n\(recovery ?? "")")
        }
    }
}

struct NewPinView: View {
    let onCancel: () -> Void
    let onSet: (String) -> Void
    @State private var pin = ""
    @State private var pin2 = ""

    private func digits(_ s: String) -> String { String(s.filter(\.isNumber).prefix(4)) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    SecureField(tr("4 digits"), text: $pin).keyboardType(.numberPad)
                        .onChange(of: pin) { let d = digits($0); if d != $0 { pin = d } }
                    SecureField(tr("Type it again"), text: $pin2).keyboardType(.numberPad)
                        .onChange(of: pin2) { let d = digits($0); if d != $0 { pin2 = d } }
                } footer: {
                    if pin2.count == 4 && pin != pin2 { Text(tr("The two PINs don't match.")) }
                }
            }
            .navigationTitle(tr("New PIN")).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(tr("Cancel"), action: onCancel) }
                ToolbarItem(placement: .confirmationAction) { Button(tr("Set PIN")) { onSet(pin) }.disabled(pin.count != 4 || pin != pin2) }
            }
        }
    }
}

// MARK: - About (ADL-06, TEC-13)

struct AboutScreen: View {
    @EnvironmentObject var app: AppState

    var body: some View {
        AdultScaffold(title: "About", onBack: { app.back() }) {
            SectionTitle("Privacy")
            Text(S.privacy).font(.scaled(16))
            HelpText("The app never connects to the internet. Reports leave the device only when you share or print them.")
            SectionTitle("What this app is for")
            Text(S.intendedPurpose).font(.scaled(16))
            SectionTitle("Version")
            Text("App \(app.appVersion) · Word list \(app.pack.version)\(app.pack.release ? "" : " (draft)")").font(.scaled(16))
            if !app.pack.release { Text(S.draftContent).font(.scaled(14)).foregroundColor(Palette.help) }
            SectionTitle("Licences")
            Text(tr("Built with Apple's SwiftUI and SQLite (public domain). Fonts: Nunito and Andika (SIL Open Font License). Pictures and recorded voice were made for this app; words without a recording use your device's voice."))
                .font(.scaled(14))
            SectionTitle("Help and contact")
            Text(tr("Support contact: to be added before release.")).font(.scaled(14)).foregroundColor(Palette.muted)
        }
    }
}

// MARK: - Own words (TGT-10)

struct CustomWordsScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    @State private var text = ""
    @State private var emoji = ""
    @State private var sound: String?
    @State private var position: Position = .initial
    @State private var everyone = false

    var body: some View {
        let _ = app.version
        if let profile = app.repo.profile(profileId) {
            content(profile)
        } else {
            Color.clear.onAppear { app.back() }
        }
    }

    @ViewBuilder private func content(_ profile: Profile) -> some View {
        let items = app.repo.customItems(profileId)
        let def = sound.flatMap { app.pack.soundById[$0] }
        AdultScaffold(title: "Own words", onBack: { app.back() }) {
            HelpText(trf("Add words that matter to {name}, like a pet's name. Own words stay on this device and are never included in reports or exports.", ("name", profile.nickname)))
            ForEach(items) { c in
                CardBox {
                    HStack {
                        Text(c.image).font(.scaled(30))
                        VStack(alignment: .leading, spacing: 2) {
                            Text(c.text).font(.scaled(18, weight: .semibold))
                            MetaText((app.pack.soundById[c.soundId]?.label ?? c.soundId) + ", " + positionShort(c.position).lowercased()
                                     + (c.profileId == nil ? " · all children" : ""))
                        }
                        .padding(.leading, 10)
                        Spacer()
                        Button(tr("Remove")) { app.repo.deleteCustomItem(c.id); app.changed() }
                    }
                }
            }
            SectionTitle("Add a word")
            TextField(tr("Word"), text: $text).textFieldStyle(.roundedBorder)
                .onChange(of: text) { if $0.count > 30 { text = String($0.prefix(30)) } }
            TextField(tr("Picture (an emoji, optional)"), text: $emoji).textFieldStyle(.roundedBorder).padding(.top, 6)
                .onChange(of: emoji) { if $0.count > 8 { emoji = String($0.prefix(8)) } }
            SectionTitle("Which sound does it practise?")
            SoundGrid(selected: Set([sound].compactMap { $0 }), targetableOnly: true) { id in
                sound = id
                position = app.pack.soundById[id]?.positionList.first ?? .initial
            }
            if let def, def.positionList.count > 1 {
                HStack { ForEach(def.positionList, id: \.self) { p in Chip(positionShort(p), p == position) { position = p } } }.padding(.top, 6)
            }
            SwitchRow(label: "Use for all children on this device", isOn: everyone) { everyone = $0 }
            Button(tr("Add word")) {
                guard let def else { return }
                let e = emoji.trimmingCharacters(in: .whitespaces)
                app.repo.saveCustomItem(CustomItem(id: app.repo.newId(), profileId: everyone ? nil : profileId, text: text.trimmingCharacters(in: .whitespaces),
                                                   soundId: def.id, position: def.positionList.count == 1 ? def.positionList[0] : position, image: e.isEmpty ? "⭐" : e))
                text = ""
                emoji = ""
                app.changed()
            }
            .buttonStyle(.borderedProminent)
            .disabled(text.trimmingCharacters(in: .whitespaces).isEmpty || def == nil)
            HelpText("Own words show up when the child practises that sound at word level or above.")
        }
    }
}

// MARK: - Plans and purchases (LIC-01..03). Always behind the grown-ups' gate, never shown to a child.

struct PlansView: View {
    @EnvironmentObject var app: AppState
    @EnvironmentObject var store: Store
    let onClose: () -> Void

    var body: some View {
        let _ = app.version
        let ent = app.entitlements()
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Text(tr("Choose a plan")).font(.scaled(26, weight: .bold)).foregroundColor(Theme.ink)
                    Spacer()
                    Button(tr("Close"), action: onClose).buttonStyle(.bordered)
                }
                Text(trf("Try everything free for {trialDays} days. Cancel any time in that week and you pay nothing.", ("trialDays", Plans.trialDays)))
                    .font(.scaled(16)).foregroundColor(Theme.inkSoft)
                if !ent.selling { HelpText("This is a test version, so everything is already unlocked and buying is switched off.") }

                planCard(.family, title: "Family", owned: ent.selling && ent.plan == .family, canBuy: ent.selling && ent.plan == .free, points: [
                    "Every sound and all six games",
                    "Up to \(Plans.familyMaxProfiles) children, each with their own progress",
                    "Playing together, sticker book and rewards",
                    "Progress charts and a note to share with your therapist",
                ])
                planCard(.therapist, title: "Therapist", owned: ent.selling && ent.plan == .therapist, canBuy: ent.selling && ent.plan != .therapist, points: [
                    "Everything in Family",
                    "As many children as you need, in groups",
                    "Add several children at once",
                    "Scored sessions, reports and exports for your records",
                ])
                planCard(.free, title: "Free", owned: ent.selling && ent.plan == .free, canBuy: false, points: [
                    "One child", "Two games: Ladder Climb and Balloon Pop", "Two sounds: k and s",
                ])

                HStack {
                    Button(tr("Restore purchases")) { Task { await store.restore() } }.buttonStyle(.bordered).disabled(store.busy)
                    if store.busy { ProgressView() }
                }
                HelpText("Plans renew each year until cancelled. After the free week the yearly price is charged to your Apple account. Cancel at least a day before it renews, in your Apple account's Subscriptions page. Buying is for grown-ups only and nothing is ever sold inside the children's games.")
                HStack(spacing: 18) {
                    if let u = URL(string: S.privacyUrl) { Link(tr("Privacy policy"), destination: u) }
                    if let u = URL(string: S.termsUrl) { Link(tr("Terms of use"), destination: u) }
                }
                .font(.scaled(15))
            }
            .padding(22)
            .frame(maxWidth: 640)
            .frame(maxWidth: .infinity)
        }
        .background(Theme.paper.ignoresSafeArea())
        .task { await store.load() }
        .alert(tr("Purchases"), isPresented: Binding(get: { store.message != nil }, set: { if !$0 { store.message = nil } })) {
            Button(tr("OK")) { store.message = nil }
        } message: { Text(store.message ?? "") }
    }

    private func planCard(_ plan: Plan, title: String, owned: Bool, canBuy: Bool, points: [String]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .firstTextBaseline) {
                Text(title).font(.scaled(21, weight: .bold)).foregroundColor(Theme.ink)
                Spacer()
                Text(plan == .free ? "No charge" : store.price(plan)).font(.scaled(17, weight: .semibold)).foregroundColor(Theme.brandDark)
            }
            ForEach(points, id: \.self) { p in
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Image(systemName: "checkmark.circle.fill").foregroundColor(Theme.brand)
                    Text(p).font(.scaled(16)).foregroundColor(Theme.ink)
                }
            }
            if owned {
                Text(tr("This is your plan")).font(.scaled(15, weight: .semibold)).foregroundColor(Theme.brandDark).padding(.top, 2)
            } else if plan != .free {
                Button(trf("Start {trialDays} days free", ("trialDays", Plans.trialDays))) { Task { await store.buy(plan) } }
                    .buttonStyle(.borderedProminent).disabled(!canBuy || store.busy).padding(.top, 2)
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(RoundedRectangle(cornerRadius: 18).fill(Color.white))
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(owned ? Theme.brand : Theme.line, lineWidth: owned ? 2 : 1))
    }
}

/// "Sounds – Listening": the sounds a child tells apart in the listening games, where to listen for them, how many
/// sounds they choose between, and whether right answers go into their progress.
struct ListeningSettings: View {
    @EnvironmentObject var app: AppState
    let profile: Profile
    /// In a setup code the family's own choice stays: whether answers are saved is not part of the code.
    var forCode = false
    @State private var plan = ListeningPlan()
    @State private var loaded = false
    @State private var onlyOne = false
    @State private var warned = false

    private static let placeNames = ["alone": "On its own", "initial": "Start of words", "medial": "Middle of words", "final": "End of words"]

    private func save(_ change: (inout ListeningPlan) -> Void) {
        change(&plan)
        app.repo.setSetting(ListeningRules.planKey(profile.id), plan.encode())
        app.changed()
    }

    var body: some View {
        let chosen = Set(plan.sounds)
        let full = plan.sounds.count >= ListeningRules.maxSounds
        // A sixth sound cannot be added.
        let off = Set(app.pack.targetableSounds.map(\.id).filter { full && !chosen.contains($0) })
        let notAlone = plan.sounds.compactMap { app.pack.soundById[$0] }.filter { !$0.alone }
        VStack(alignment: .leading, spacing: 6) {
            SectionTitle(trf("Sounds – Listening ({count} of {maxSounds})", ("count", plan.sounds.count), ("maxSounds", ListeningRules.maxSounds)))
            HelpText(trf("For the listening games. Choose two to five sounds to compare. The app says a word or a sound, and {name} taps the sound they hear.", ("name", profile.nickname)))
            SoundGrid(selected: chosen, targetableOnly: true, disabled: off) { id in
                save { p in
                    if let i = p.sounds.firstIndex(of: id) { p.sounds.remove(at: i) } else { p.sounds.append(id) }
                }
                if plan.sounds.count == 1 && !warned { warned = true; onlyOne = true }
            }
            if plan.sounds.count == 1 {
                Text(tr("Choose at least one more sound, so there are two to compare.")).font(.scaled(15, weight: .semibold)).foregroundColor(Palette.notYet)
            }
            Text(tr("Where to listen for the sound")).font(.scaled(16, weight: .semibold)).padding(.top, 6)
            Flow {
                ForEach(ListeningRules.places, id: \.self) { place in
                    Chip(ListeningSettings.placeNames[place] ?? place, plan.places.contains(place)) {
                        save { p in
                            if p.places.contains(place) { if p.places.count > 1 { p.places.remove(place) } } else { p.places.insert(place) }
                        }
                    }
                }
            }
            if plan.places.contains(ListeningRules.alone) && !notAlone.isEmpty {
                HelpText(notAlone.map(shortSoundLabel).joined(separator: ", ") + (notAlone.count == 1
                    ? " can't be said on its own, so it is only heard in words." : " can't be said on their own, so they are only heard in words."))
            }
            StepperRow(label: "Sounds to choose between", value: plan.choices, range: 2...5, step: 1,
                       help: "How many sounds are shown each time. The right one is always there.") { v in save { $0.choices = v } }
            if !forCode {
                SwitchRow(label: "Save right and wrong answers to progress", isOn: plan.save,
                          help: "A grown-up's own turns are never saved.") { on in save { $0.save = on } }
            }
        }
        .onAppear {
            if !loaded { loaded = true; plan = ListeningPlan.decode(app.repo.setting(ListeningRules.planKey(profile.id))) }
        }
        .alert(tr("Choose at least two sounds"), isPresented: $onlyOne) {
            Button(tr("OK")) {}
        } message: {
            Text(tr("A listening game compares sounds, so it needs two or more. Add another sound and the listening games will be ready."))
        }
    }
}

/// Settings: when "Ready for the next step?" cards appear. Starts from the content file's values; once changed here, the
/// device keeps the grown-up's own values. Kept in step with the Android DeviceSettingsScreen.
struct NextStepSettings: View {
    @EnvironmentObject var app: AppState

    var body: some View {
        let _ = app.version
        let stored = app.repo.setting(AdultSettings.nextStepKey)
        let rule = NextStep.rule(app.pack, stored: stored)
        let suggested = app.pack.nextStep?.rule ?? NextStepRule()
        SectionTitle("Ready for the next step?")
        HelpText(NextStep.ruleText(rule))
        StepperRow(label: "% Correct", value: rule.threshold, range: 50...100, step: 5) { v in var r = rule; r.threshold = v; set(r) }
        StepperRow(label: "Sessions in a row", value: rule.sessions, range: 1...10, step: 1) { v in var r = rule; r.sessions = v; set(r) }
        StepperRow(label: "Scored turns in each session", value: rule.minTrials, range: 5...100, step: 5) { v in var r = rule; r.minTrials = v; set(r) }
        if stored != nil && rule != suggested {
            Button(trf("Use the suggested values ({threshold}%, {sessions} sessions, {minTrials} turns)", ("threshold", suggested.threshold), ("sessions", suggested.sessions), ("minTrials", suggested.minTrials))) {
                app.repo.setSetting(AdultSettings.nextStepKey, nil)
                app.changed()
            }
            .frame(minHeight: 44)
        }
    }

    private func set(_ r: NextStepRule) {
        app.repo.setSetting(AdultSettings.nextStepKey, r.encode())
        app.changed()
    }
}
