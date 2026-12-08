import SwiftUI
import SpeechCore

// Handover notes (Update Brief 4, 3.2): "Notes for the next adult", pinned on the child's profile and shown at the start of
// every scored session with that child until dismissed for that session. Taking a note down keeps it in the history.

/// The pinned box on the child's profile page (adult area).
struct HandoverSection: View {
    @EnvironmentObject var app: AppState
    let profile: Profile
    @State private var adding = false
    @State private var takingDown: HandoverNote?

    var body: some View {
        let _ = app.version
        let notes = app.repo.handoverNotes(profile.id)
        SectionTitle("Notes for the next adult")
        HelpText(trf("Pinned notes show at the start of every scored session with {name}, beside the scoring buttons, until they are dismissed for that session. Notes taken down stay in the History on the Progress page.", ("name", profile.nickname)))
        ForEach(notes) { n in
            CardBox {
                HandoverNoteRow(note: n)
                Button(tr("Take down")) { takingDown = n }.frame(minHeight: 48)
            }
        }
        Button(notes.isEmpty ? "Add a note" : "Add another note") { adding = true }
            .buttonStyle(.bordered).frame(minHeight: 48)
            .sheet(isPresented: $adding) {
                HandoverEditor(childName: profile.nickname, author: app.repo.setting(Handover.authorKey) ?? "", onCancel: { adding = false }) { text, author in
                    let now = Dates.nowMs()
                    if let n = Handover.newNote(id: app.repo.newId(), profileId: profile.id, text: text, author: author, at: now, tzOffsetMin: app.tzOffsetMin(ms: now)) {
                        app.repo.saveHandoverNote(n)
                        app.repo.setSetting(Handover.authorKey, n.author)
                        app.changed()
                    }
                    adding = false
                }
            }
            .alert(tr("Take this note down?"), isPresented: Binding(get: { takingDown != nil }, set: { if !$0 { takingDown = nil } })) {
                Button(tr("Take down")) {
                    if var n = takingDown {
                        n.archivedAt = Dates.nowMs()
                        app.repo.saveHandoverNote(n)
                        app.changed()
                    }
                    takingDown = nil
                }
                Button(tr("Cancel"), role: .cancel) { takingDown = nil }
            } message: {
                Text(trf("It will stop showing at the start of sessions. It stays in {name}'s History on the Progress page.", ("name", profile.nickname)))
            }
    }
}

/// One note: who wrote it (their initial as a little badge), what it says and when.
struct HandoverNoteRow: View {
    let note: HandoverNote
    var textSize: CGFloat = 17
    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            AuthorBadge(author: note.author, size: 36)
            VStack(alignment: .leading, spacing: 2) {
                Text(note.text).font(.scaled(textSize)).foregroundColor(Theme.ink).fixedSize(horizontal: false, vertical: true)
                MetaText(Handover.signature(note))
            }
            Spacer(minLength: 0)
        }
    }
}

/// The note writer's "icon": their initial in a coloured circle, or a person for an unsigned note.
private struct AuthorBadge: View {
    let author: String
    let size: CGFloat
    var body: some View {
        let letter = Handover.initial(author)
        let colours = [Theme.brand, Theme.sky, Theme.grape, Theme.coral, Theme.sunDark]
        let colour = letter.isEmpty ? Theme.inkSoft : colours[Int(letter.unicodeScalars.first?.value ?? 0) % colours.count]
        ZStack {
            Circle().fill(colour)
            if letter.isEmpty {
                Image(systemName: "person.fill").font(.system(size: size * 0.5, weight: .bold)).foregroundColor(.white)
            } else {
                Text(letter).font(.brand(size * 0.5, .black)).foregroundColor(.white)
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

/// Writing a note: the text (up to 300 characters) and who is writing it, remembered for next time on this device.
private struct HandoverEditor: View {
    let childName: String
    let onCancel: () -> Void
    let onSave: (String, String) -> Void
    @State private var text = ""
    @State private var author: String

    init(childName: String, author: String, onCancel: @escaping () -> Void, onSave: @escaping (String, String) -> Void) {
        self.childName = childName
        self.onCancel = onCancel
        self.onSave = onSave
        _author = State(initialValue: author)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextEditor(text: $text).frame(minHeight: 140).accessibilityLabel(tr("Notes for the next adult"))
                        .onChange(of: text) { if $0.count > HandoverNote.maxText { text = String($0.prefix(HandoverNote.maxText)) } }
                } header: {
                    Text(tr("For example: He needs the mirror cue for /f/"))
                } footer: {
                    Text(trf("{count}/{maxText}. Never shown to {childName}.", ("count", text.count), ("maxText", HandoverNote.maxText), ("childName", childName)))
                }
                Section {
                    TextField(tr("Name"), text: $author)
                        .onChange(of: author) { if $0.count > Handover.maxAuthor { author = String($0.prefix(Handover.maxAuthor)) } }
                    Flow { ForEach(Handover.suggestions, id: \.self) { s in Chip(s, author == s) { author = s } } }
                } header: {
                    Text(tr("Who's writing? (optional)"))
                }
            }
            .navigationTitle(tr("Note for the next adult")).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(tr("Cancel"), action: onCancel) }
                ToolbarItem(placement: .confirmationAction) {
                    Button(tr("Pin note")) { onSave(text, author) }.disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
    }
}

/// The card at the start of a scored session, over the game and beside the scoring buttons: each playing child's pinned
/// notes. "Got it" puts it away for this session; it shows again next session until the note is taken down.
struct HandoverCard: View {
    let groups: [Handover.Group]
    let onDismiss: () -> Void
    var body: some View {
        ZStack {
            Color.black.opacity(0.45).ignoresSafeArea().contentShape(Rectangle()).onTapGesture {}
            // Scrolls only when the notes are too long for the screen.
            ViewThatFits(in: .vertical) {
                card
                ScrollView { card }
            }
        }
    }

    private var card: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(tr("Notes for the next adult")).font(.brand(22, .black)).foregroundColor(Theme.ink)
            ForEach(Array(groups.enumerated()), id: \.offset) { _, g in
                if groups.count > 1 { Text(g.name).font(.brand(17, .bold)).foregroundColor(Theme.inkSoft) }
                ForEach(g.notes) { n in HandoverNoteRow(note: n, textSize: 19) }
            }
            HStack {
                Spacer()
                BigButton("Got it", "sf:checkmark", color: Theme.brand, height: 60, action: onDismiss)
                Spacer()
            }
        }
        .padding(20)
        .frame(maxWidth: 520)
        .card(radius: 28)
        .padding(16)
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(tr("Notes for the next adult"))
    }
}
