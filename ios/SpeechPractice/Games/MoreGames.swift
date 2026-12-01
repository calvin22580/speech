import SpeechCore
import SwiftUI
import UIKit

// Three more games: hide and seek, the caterpillar and silly sentences. Like the others they only ask for the shared word
// card and react when a word has been said.

private let topBar: CGFloat = 78
private let big: CGFloat = UIDevice.current.userInterfaceIdiom == .pad ? 1.7 : 1

/// Saves a picture of a view to the device's photos.
enum PhotoSaver {
    @MainActor static func save<V: View>(_ view: V) -> Bool {
        let renderer = ImageRenderer(content: view)
        renderer.scale = 2
        guard let image = renderer.uiImage else { return false }
        UIImageWriteToSavedPhotosAlbum(image, nil, nil, nil)
        return true
    }
}

/// The button that saves a picture, and says so once it has.
private struct SaveButton: View {
    let saved: Bool
    let action: () -> Void
    var body: some View {
        BigButton(saved ? "Saved to photos" : "Save a picture", saved ? "sf:checkmark" : "sf:camera.fill", color: Theme.sky, height: 56, enabled: !saved, fill: true, pad: 10, action: action)
    }
}

// MARK: - 7. Hide and Seek

/// The players' animal friends hide behind the picture cards. Tap a card, say the word, and the card lifts to show who (if
/// anyone) is behind it. Playing together, finding someone else's friend wins a point.
struct HideAndSeek: View {
    @ObservedObject var c: GameHost
    private struct Card: Identifiable { let id: Int; let item: PracticeItem }
    @State private var cards: [Card] = []
    @State private var lifted: Set<Int> = []
    /// Which player's friend is behind which card.
    @State private var hiders: [Int: Int] = [:]
    @State private var found: Set<Int> = []
    @State private var points: [Int: Int] = [:]
    @State private var round = 0
    @State private var looking: Int?
    @State private var note: String?
    @State private var confetti = 0
    @State private var ending = false

    private func deal() {
        let items = c.drawBoard(c.ageBand == .older ? 8 : 6)
        cards = items.enumerated().map { Card(id: round * 100 + $0.offset, item: $0.element) }
        lifted = []; found = []
        var spots = cards.map(\.id).shuffled()
        var hide: [Int: Int] = [:]
        for p in 0..<c.players.count where !spots.isEmpty { hide[spots.removeLast()] = p }
        hiders = hide
    }

    private var rows: [ResultRow] { c.players.enumerated().map { i, p in ResultRow(id: i, player: p, count: points[i] ?? 0) } }
    private var resultTitle: String {
        if !c.isGroup {
            let n = points[0] ?? 0
            return n == 1 ? "You found your friend!" : "You found your friend \(n) times!"
        }
        let best = rows.map(\.count).max() ?? 0
        let top = rows.filter { $0.count == best }
        return top.count == 1 ? "\(top[0].player.name) found the most friends!" : "It's a draw!"
    }

    /// The number of columns that gives the biggest cards in this space.
    private func layout(_ size: CGSize) -> (cols: Int, side: CGFloat) {
        var best = (cols: 3, side: CGFloat(0))
        for cols in 2...4 {
            let rows = max(1, (cards.count + cols - 1) / cols)
            let w = size.width - 24 - CGFloat(cols - 1) * 12
            let h = size.height - topBar - 70 - CGFloat(rows - 1) * 12
            let side = min(w / CGFloat(cols), h / CGFloat(rows), 170 * big)
            if side > best.side { best = (cols, side) }
        }
        return best
    }

    var body: some View {
        GeometryReader { geo in
            let fit = layout(geo.size)
            let side = max(48, fit.side)
            ZStack {
                WorldBackground(world: c.theme, dim: 0.15)
                VStack(spacing: 8) {
                    LazyVGrid(columns: Array(repeating: GridItem(.fixed(side), spacing: 12), count: fit.cols), spacing: 12) {
                        ForEach(cards) { card in spot(card, side: side) }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    scores
                }
                .padding(EdgeInsets(top: topBar, leading: 12, bottom: 8, trailing: 12))
                ConfettiBurst(key: confetti, calm: c.calm, count: 26)
                if let note { GameNote(text: note) }
                if ending { Finale(c: c, art: "game_hide", title: resultTitle, rows: c.isGroup ? rows : []) }
            }
        }
        .onAppear { if cards.isEmpty { deal() } }
        .task(id: lifted.count + round * 100) {
            guard AutoPlay.on(c) else { return }
            await sleepMs(1300)
            if let card = cards.first(where: { !lifted.contains($0.id) }), c.prompt == nil { tap(card) }
        }
    }

    /// One hiding place: the picture card, and under it a friend or just a patch of grass.
    private func spot(_ card: Card, side: CGFloat) -> some View {
        let up = lifted.contains(card.id)
        return ZStack {
            RoundedRectangle(cornerRadius: side * 0.2, style: .continuous).fill(Color.black.opacity(0.18))
            if up {
                if let p = hiders[card.id] {
                    PlayerToken(player: c.players[min(p, c.players.count - 1)], size: side * 0.74).transition(.scale.combined(with: .opacity))
                } else {
                    Image(systemName: "leaf.fill").font(.system(size: side * 0.36, weight: .bold)).foregroundColor(Theme.brand.opacity(0.85))
                }
            }
            Button { tap(card) } label: {
                PictureCard(ref: card.item.image, size: side)
                    .overlay(RoundedRectangle(cornerRadius: side * 0.2, style: .continuous).stroke(Theme.sun, lineWidth: looking == card.id ? 6 : 0))
            }
            .buttonStyle(SquishStyle())
            .disabled(up || c.busy || looking != nil || ending)
            .offset(y: up ? -side * 0.7 : 0).opacity(up ? 0 : 1).rotationEffect(.degrees(up ? -12 : 0))
            .animation(c.calm ? nil : .easeOut(duration: 0.45), value: up)
            .accessibilityLabel(up ? "Looked here" : card.item.word).accessibilityHint("Tap to look behind this picture")
        }
        .frame(width: side, height: side)
    }

    /// Friends found so far, as stars.
    private var scores: some View {
        HStack(spacing: 14) {
            ForEach(Array(c.players.enumerated()), id: \.offset) { i, p in
                HStack(spacing: 4) {
                    PlayerToken(player: p, size: 34)
                    Star(size: 20)
                    Text("\(points[i] ?? 0)").font(.brand(19, .black)).foregroundColor(Theme.ink)
                }
                .accessibilityElement(children: .ignore).accessibilityLabel("\(p.name): \(points[i] ?? 0)")
            }
        }
        .padding(.horizontal, 14).frame(height: 48).panel(radius: 24)
    }

    private func tap(_ card: Card) {
        guard looking == nil, !lifted.contains(card.id) else { return }
        looking = card.id
        c.effect(.tap)
        c.showPrompt(card.item, label: "Look!", emoji: "sf:eye.fill") { _ in
            let who = c.stepPlayer
            // On the very last word a friend is always there, so the game ends on a find.
            if hiders[card.id] == nil, c.finished, let move = hiders.first(where: { !found.contains($0.value) && !lifted.contains($0.key) }) {
                hiders[move.key] = nil
                hiders[card.id] = move.value
            }
            let hid = hiders[card.id]
            withAnimation(.spring(response: 0.4, dampingFraction: 0.7)) { _ = lifted.insert(card.id) }
            looking = nil
            Task {
                if let p = hid {
                    found.insert(p)
                    confetti += 1
                    c.effect(.sparkle); Haptics.success()
                    c.say("You found me!")
                    if !c.isGroup {
                        points[0, default: 0] += 1
                        withAnimation(.spring()) { note = "You found me!" }
                    } else if p == who {
                        withAnimation(.spring()) { note = "\(c.name(who)) found their own friend!" }
                    } else {
                        points[who, default: 0] += 1
                        withAnimation(.spring()) { note = "\(c.name(who)) found \(c.name(p))! One point!" }
                    }
                    await c.pause(1500)
                    withAnimation { note = nil }
                } else {
                    c.effect(.whoosh)
                    await c.pause(300)
                }
                if c.finished {
                    withAnimation(.spring()) { ending = true }
                    c.effect(.cheer); Haptics.success(); await c.pause(c.isGroup ? 4200 : 3000); c.gameEnded()
                } else if found.count >= hiders.count || lifted.count >= cards.count {
                    // Everyone has been found: the friends hide again behind new pictures.
                    await c.pause(600)
                    round += 1
                    withAnimation(.spring()) { deal() }
                }
            }
        }
    }
}

// MARK: - 8. Caterpillar

/// One piece of the caterpillar, drawn rather than painted so every part can be a different colour and pattern.
struct CaterpillarPart: View {
    enum Kind: Equatable { case head, body(Int), tail }
    let kind: Kind
    let size: CGFloat
    static let colours: [Color] = [Color(hex: 0x6CCB5F), Color(hex: 0xF5821F), Color(hex: 0x4AA8FF), Color(hex: 0xFF8FB1), Color(hex: 0x7A5CD6), Color(hex: 0xFFB627)]

    var body: some View {
        ZStack {
            switch kind {
            case .head: head
            case .tail: tailPiece
            case .body(let style): segment(style)
            }
        }
        .frame(width: size, height: size * 1.2)
    }

    private var feet: some View {
        HStack(spacing: size * 0.22) {
            Capsule().fill(Color(hex: 0x3F5B2A)).frame(width: size * 0.15, height: size * 0.3)
            Capsule().fill(Color(hex: 0x3F5B2A)).frame(width: size * 0.15, height: size * 0.3)
        }
        .offset(y: size * 0.46)
    }

    private func ball(_ colour: Color, _ d: CGFloat) -> some View {
        Circle().fill(RadialGradient(colors: [colour.opacity(0.8), colour], center: UnitPoint(x: 0.35, y: 0.3), startRadius: 1, endRadius: d * 0.6))
            .overlay(Circle().stroke(Color.black.opacity(0.15), lineWidth: 2))
            .frame(width: d, height: d)
    }

    private func segment(_ style: Int) -> some View {
        let s = ((style % 6) + 6) % 6
        return ZStack {
            feet
            ball(CaterpillarPart.colours[s], size)
            switch [0, 1, 2, 3, 1, 2][s] {
            case 1: // spots
                Circle().fill(Color.white.opacity(0.75)).frame(width: size * 0.2, height: size * 0.2).offset(x: -size * 0.16, y: -size * 0.12)
                Circle().fill(Color.white.opacity(0.75)).frame(width: size * 0.15, height: size * 0.15).offset(x: size * 0.16, y: size * 0.02)
                Circle().fill(Color.white.opacity(0.75)).frame(width: size * 0.12, height: size * 0.12).offset(x: -size * 0.04, y: size * 0.22)
            case 2: // stripe
                Capsule().fill(Color.white.opacity(0.6)).frame(width: size * 0.2, height: size * 0.82)
            case 3: Star(size: size * 0.42)
            default: EmptyView()
            }
        }
    }

    private var head: some View {
        let green = CaterpillarPart.colours[0]
        return ZStack {
            // Antennae
            Path { p in
                p.move(to: CGPoint(x: size * 0.38, y: size * 0.2)); p.addLine(to: CGPoint(x: size * 0.26, y: -size * 0.02))
                p.move(to: CGPoint(x: size * 0.62, y: size * 0.2)); p.addLine(to: CGPoint(x: size * 0.74, y: -size * 0.02))
            }
            .stroke(Color(hex: 0x3F5B2A), style: StrokeStyle(lineWidth: size * 0.05, lineCap: .round))
            .frame(width: size, height: size)
            Circle().fill(Theme.coral).frame(width: size * 0.13, height: size * 0.13).offset(x: -size * 0.24, y: -size * 0.52)
            Circle().fill(Theme.coral).frame(width: size * 0.13, height: size * 0.13).offset(x: size * 0.24, y: -size * 0.52)
            ball(green, size)
            // Eyes
            ForEach([-1, 1], id: \.self) { m in
                Circle().fill(Color.white).frame(width: size * 0.24, height: size * 0.24).offset(x: CGFloat(m) * size * 0.17, y: -size * 0.1)
                Circle().fill(Color.black).frame(width: size * 0.1, height: size * 0.1).offset(x: CGFloat(m) * size * 0.17 - size * 0.02, y: -size * 0.08)
            }
            // Smile
            Path { p in
                p.move(to: CGPoint(x: size * 0.32, y: size * 0.62))
                p.addQuadCurve(to: CGPoint(x: size * 0.68, y: size * 0.62), control: CGPoint(x: size * 0.5, y: size * 0.82))
            }
            .stroke(Color(hex: 0x3F5B2A), style: StrokeStyle(lineWidth: size * 0.05, lineCap: .round))
            .frame(width: size, height: size)
        }
    }

    private var tailPiece: some View {
        ZStack {
            Path { p in
                p.move(to: CGPoint(x: size * 0.5, y: size * 0.3)); p.addLine(to: CGPoint(x: size * 0.98, y: size * 0.42)); p.addLine(to: CGPoint(x: size * 0.5, y: size * 0.74))
                p.closeSubpath()
            }
            .fill(CaterpillarPart.colours[0])
            .frame(width: size, height: size)
            ball(CaterpillarPart.colours[0], size * 0.72).offset(x: -size * 0.1)
        }
    }
}

/// The whole caterpillar wrapped onto a card, for the picture saved to photos.
struct CaterpillarPicture: View {
    let parts: [Int]
    let tail: Bool
    let name: String
    var body: some View {
        let perRow = 12
        let all: [CaterpillarPart.Kind] = [CaterpillarPart.Kind.head] + parts.map { CaterpillarPart.Kind.body($0) } + (tail ? [CaterpillarPart.Kind.tail] : [])
        let rows = stride(from: 0, to: all.count, by: perRow).map { Array(all[$0..<min($0 + perRow, all.count)]) }
        VStack(alignment: .leading, spacing: 4) {
            Text("\(name)'s caterpillar: \(parts.count) legs").font(.brand(26, .black)).foregroundColor(Theme.ink)
            ForEach(rows.indices, id: \.self) { r in
                HStack(spacing: -8) {
                    ForEach(rows[r].indices, id: \.self) { i in CaterpillarPart(kind: rows[r][i], size: 54) }
                }
            }
        }
        .padding(24)
        .frame(minWidth: 12 * 46 + 60, alignment: .leading)
        .background(Theme.cream)
    }
}

/// A caterpillar that grows by one part for every word and is kept between games. The child picks each new part. At 50, 70
/// and 100 legs they can add the tail or keep going; at 150 the tail goes on.
@MainActor struct CaterpillarGame: View {
    @ObservedObject var c: GameHost
    @State private var parts: [Int] = []
    @State private var tail = false
    @State private var options: [Int] = []
    @State private var turn = 0
    @State private var choosing = 0
    @State private var loaded = false
    /// The "do you want to make it longer?" pop-up, with the number of legs.
    @State private var ask: Int?
    @State private var endTitle: String?
    @State private var saved = false
    @State private var sparkle = 0

    private var key: String { "caterpillar_" + c.profile.id }

    private func load() {
        let stored = c.app.repo.setting(key) ?? ""
        // A caterpillar that already has its tail is finished: a new one starts.
        parts = stored.hasSuffix("T") ? [] : stored.compactMap { $0.wholeNumberValue }
        loaded = true
        c.goal = c.steps
    }

    private func store() { c.app.repo.setSetting(key, parts.map(String.init).joined() + (tail ? "T" : "")) }

    var body: some View {
        GeometryReader { geo in
            let seg = min((geo.size.height - topBar) * 0.34, 104 * big)
            ZStack {
                WorldBackground(world: c.theme, dim: 0.1)
                VStack(spacing: 6) {
                    HStack {
                        Text(parts.count == 1 ? "1 leg" : "\(parts.count) legs").font(.brand(18, .black)).foregroundColor(Theme.ink)
                            .padding(.horizontal, 14).frame(height: 40).panel(radius: 20)
                        Spacer()
                        RoundButton(symbol: saved ? "checkmark" : "camera.fill", label: "Save a picture to photos", size: 48) { savePicture() }
                    }
                    .padding(.horizontal, 12)
                    // The caterpillar: it scrolls sideways, and follows the newest part.
                    ScrollViewReader { proxy in
                        ScrollView(.horizontal, showsIndicators: false) {
                            LazyHStack(spacing: -seg * 0.14) {
                                CaterpillarPart(kind: .head, size: seg).id("head")
                                ForEach(Array(parts.enumerated()), id: \.offset) { i, style in
                                    CaterpillarPart(kind: .body(style), size: seg).offset(y: (i % 2 == 0 ? -1 : 1) * seg * 0.06)
                                        .transition(.scale.combined(with: .opacity))
                                }
                                if tail { CaterpillarPart(kind: .tail, size: seg) }
                                else if !options.isEmpty {
                                    Circle().stroke(Color.white, style: StrokeStyle(lineWidth: 4, dash: [8, 6])).frame(width: seg * 0.8, height: seg * 0.8)
                                        .padding(.leading, seg * 0.2)
                                }
                                Color.clear.frame(width: seg * 0.5, height: 1).id("end")
                            }
                            .padding(.horizontal, 16)
                            .frame(height: seg * 1.3)
                        }
                        .onChange(of: parts.count) { _ in withAnimation { proxy.scrollTo("end", anchor: .trailing) } }
                        .onChange(of: options.count) { _ in withAnimation { proxy.scrollTo("end", anchor: .trailing) } }
                        .onChange(of: loaded) { _ in proxy.scrollTo("end", anchor: .trailing) }
                    }
                    // The child's turn: two parts to choose from. If they wait, one is picked for them.
                    HStack(spacing: 18) {
                        ForEach(options, id: \.self) { style in
                            Button { choose(style) } label: {
                                CaterpillarPart(kind: .body(style), size: min(seg * 0.8, 84))
                                    .padding(.horizontal, 18).padding(.vertical, 6)
                                    .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(Color.white.opacity(0.9)))
                                    .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).stroke(Theme.sun, lineWidth: 4))
                            }
                            .buttonStyle(SquishStyle())
                            .accessibilityLabel("Caterpillar part").accessibilityHint("Tap to add this one")
                            .transition(.scale.combined(with: .opacity))
                        }
                    }
                    .frame(maxHeight: .infinity)
                }
                .padding(.top, topBar)
                ConfettiBurst(key: sparkle, calm: c.calm, count: 18)
                if let ask { askCard(ask) }
                if let endTitle { endCard(endTitle) }
            }
        }
        .onAppear { if !loaded { load() } }
        .task(id: turn + (loaded ? 1000 : 0)) {
            guard loaded, !tail, ask == nil, endTitle == nil, !c.finished else { return }
            c.showPrompt(label: "I said it!", emoji: "sf:checkmark") { _ in
                let pick = Array(0..<CaterpillarRules.styles).shuffled()
                withAnimation(.spring(response: 0.4, dampingFraction: 0.7)) { options = Array(pick.prefix(2)) }
                choosing += 1
            }
        }
        .task(id: choosing) {
            guard !options.isEmpty else { return }
            try? await Task.sleep(nanoseconds: AutoPlay.on(c) ? 800_000_000 : 6_000_000_000)
            if Task.isCancelled { return }
            if let first = options.first { choose(first) }
        }
    }

    private func card<V: View>(@ViewBuilder _ content: () -> V) -> some View {
        ZStack {
            Color.clear.contentShape(Rectangle()).background(Color.black.opacity(0.35))
            VStack(spacing: 10) { content() }
                .padding(18).frame(maxWidth: 340).card(radius: 32, fill: Theme.cream).padding(.horizontal, 10)
        }
        .transition(.opacity)
    }

    private func askCard(_ legs: Int) -> some View {
        card {
            Pip(pose: .cheer, size: 76, calm: c.calm)
            Text("Wow, your caterpillar has \(legs) legs! Do you want to make it longer?").font(.brand(21, .black)).foregroundColor(Theme.ink)
                .multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
            BigButton("Yes, let's keep going", "sf:arrow.right", color: Theme.brand, height: 58, fill: true, pad: 10) {
                withAnimation { ask = nil }
                if c.finished { finishSession() } else { turn += 1 }
            }
            BigButton("Add its tail", "sf:checkmark", color: Theme.sun, height: 58, fill: true, pad: 10) {
                withAnimation { ask = nil }
                addTail()
            }
        }
    }

    private func endCard(_ title: String) -> some View {
        card {
            Pip(pose: .cheer, size: 76, calm: c.calm)
            Text(title).font(.brand(21, .black)).foregroundColor(Theme.ink).multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
            SaveButton(saved: saved) { savePicture() }
            BigButton("Finish", "sf:flag.checkered", color: Theme.sun, height: 58, fill: true, pad: 10) { c.gameEnded() }
        }
    }

    private func savePicture() {
        guard !saved else { return }
        saved = PhotoSaver.save(CaterpillarPicture(parts: parts, tail: tail, name: c.profile.nickname))
        if saved { c.effect(.sticker); Haptics.success() }
    }

    private func choose(_ style: Int) {
        guard !options.isEmpty else { return }
        withAnimation(.spring(response: 0.35, dampingFraction: 0.6)) { parts.append(style); options = [] }
        saved = false
        store()
        sparkle += 1
        c.effect(.sparkle); Haptics.thud()
        if parts.count >= CaterpillarRules.tailAt { addTail() }
        else if CaterpillarRules.askAt.contains(parts.count) {
            c.effect(.cheer)
            c.say("Wow! What a long caterpillar! Do you want to make it longer?")
            withAnimation(.spring()) { ask = parts.count }
        } else if c.finished { finishSession() }
        else { turn += 1 }
    }

    /// The tail goes on: this caterpillar is finished, and so is the game.
    private func addTail() {
        withAnimation(.spring()) { tail = true }
        store()
        c.finishNow()
        c.effect(.cheer); Haptics.success()
        c.say("Your caterpillar is finished!")
        withAnimation(.spring()) { endTitle = "Wow, your caterpillar has \(parts.count) legs! Here is its tail. It is finished!" }
    }

    /// The words for this game are done. The caterpillar is kept and carries on growing next time.
    private func finishSession() {
        c.effect(.cheer); Haptics.success()
        c.say("Your caterpillar is growing!")
        let n = parts.count
        withAnimation(.spring()) { endTitle = "Your caterpillar has \(n) \(n == 1 ? "leg" : "legs")! It will be here next time, ready to grow." }
    }
}

// MARK: - 9. Silly Sentences

/// One word card in silly sentences: a target word with its picture, or a filler in words only.
struct SillyTile: Identifiable, Equatable {
    let id: Int
    /// 0 who, 1 doing, 2 what, 3 where.
    let slot: Int
    let text: String
    let item: PracticeItem?
    static func == (a: SillyTile, b: SillyTile) -> Bool { a.id == b.id }
}

enum Silly {
    static let labels = ["Who?", "Doing what?", "What?", "Where?"]
    static let symbols = ["person.fill", "figure.walk", "shippingbox.fill", "mappin.and.ellipse"]
    static let colours: [Color] = [Theme.coral, Theme.sky, Theme.sun, Theme.brand]
    static let who = ["a pirate", "my teacher", "a monkey", "the queen", "a dinosaur", "a clown", "a robot", "grandma"]
    static let doing = ["is tickling", "is washing", "is hugging", "is chasing", "is painting", "is kissing", "is juggling", "is hiding", "is carrying", "is licking", "is tidying"]
    static let what = ["a wobbly jelly", "a smelly sock", "a giant pie", "a pink wig", "a squeaky toy"]
    static let place = ["on the moon", "in the bath", "under the bed", "at the zoo", "on a bus", "in the jungle"]

    static func sentence(_ placed: [SillyTile?]) -> String {
        let words = placed.compactMap { $0?.text }.joined(separator: " ")
        return words.prefix(1).uppercased() + String(words.dropFirst()) + "."
    }
}

/// The finished sentence with its pictures: shown at the end of a round and saved to photos.
struct SillySentenceCard: View {
    let placed: [SillyTile?]
    var width: CGFloat = 320
    var body: some View {
        VStack(spacing: 10) {
            HStack(spacing: 8) {
                ForEach(placed.compactMap { $0 }.filter { $0.item != nil }) { t in PictureCard(ref: t.item?.image ?? "", size: min(84, (width - 40) / 3)) }
            }
            Text(Silly.sentence(placed)).font(.word(24)).foregroundColor(Theme.ink).multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(16).frame(width: width)
        .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(Color.white))
    }
}

/// Four boxes of words (who, doing what, what, where). The child picks one from each to build a silly sentence, saying each
/// of their target words as it goes in, then says the whole sentence.
@MainActor struct SillySentences: View {
    @ObservedObject var c: GameHost
    @State private var trays: [[SillyTile]] = [[], [], [], []]
    @State private var placed: [SillyTile?] = [nil, nil, nil, nil]
    @State private var round = 0
    @State private var pending: Int?
    @State private var saved = false
    @State private var confetti = 0
    @State private var made = 0

    private var done: Bool { !placed.contains(where: { $0 == nil }) }

    private func deal() {
        var seen: Set<String> = []
        let items = c.drawBoard(9).filter { !$0.isSoundCard && seen.insert($0.identity).inserted }
        func category(_ it: PracticeItem) -> String { it.itemId.flatMap { c.app.pack.itemById[$0]?.category } ?? "" }
        func article(_ it: PracticeItem) -> String {
            let a = it.itemId.flatMap { c.app.pack.itemById[$0]?.article } ?? ""
            return ["a", "an", "some"].contains(a) ? a : "the"
        }
        var who = items.filter { ["animals", "people", "fantasy"].contains(category($0)) }
        var place = items.filter { ["places", "nature"].contains(category($0)) }
        var what = items.filter { !who.contains($0) && !place.contains($0) }
        // Share the words out so every box has some of the child's own words where it can.
        while what.count > 3, who.count < 2, let x = what.popLast() { who.append(x) }
        while what.count > 3, place.count < 2, let x = what.popLast() { place.append(x) }
        while what.isEmpty, who.count > 1, let x = who.popLast() { what.append(x) }
        var id = round * 100
        func tile(_ slot: Int, _ text: String, _ item: PracticeItem?) -> SillyTile { id += 1; return SillyTile(id: id, slot: slot, text: text, item: item) }
        func fill(_ slot: Int, _ mine: [SillyTile], _ extra: [String]) -> [SillyTile] {
            var out = Array(mine.prefix(3))
            for text in extra.shuffled() where out.count < 3 { out.append(tile(slot, text, nil)) }
            return out.shuffled()
        }
        trays = [
            fill(0, who.map { tile(0, "the " + $0.word, $0) }, Silly.who),
            fill(1, [], Silly.doing),
            fill(2, what.map { tile(2, article($0) + " " + $0.word, $0) }, Silly.what),
            fill(3, place.map { tile(3, "next to the " + $0.word, $0) }, Silly.place),
        ]
        placed = [nil, nil, nil, nil]
        saved = false
    }

    var body: some View {
        GeometryReader { geo in
            let colW = (geo.size.width - 24 - 18) / 4
            let narrow = colW < 104
            ZStack {
                WorldBackground(world: c.theme, dim: 0.3)
                VStack(spacing: 8) {
                    // The page: four spaces that fill up to make the sentence.
                    HStack(spacing: 6) {
                        ForEach(0..<4, id: \.self) { s in slotView(s, width: colW, narrow: narrow) }
                    }
                    // The four boxes of words.
                    HStack(alignment: .top, spacing: 6) {
                        ForEach(0..<4, id: \.self) { s in
                            VStack(spacing: 5) {
                                ForEach(trays[s]) { t in tileButton(t, width: colW, narrow: narrow) }
                                Spacer(minLength: 0)
                            }
                            .padding(4).frame(width: colW)
                            .frame(maxHeight: .infinity)
                            .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Silly.colours[s].opacity(0.28)))
                        }
                    }
                }
                .padding(EdgeInsets(top: topBar, leading: 12, bottom: 8, trailing: 12))
                ConfettiBurst(key: confetti, calm: c.calm, count: 24)
                if done { finished(width: min(geo.size.width - 24, 360)) }
            }
        }
        .onAppear { if trays[1].isEmpty { deal() } }
        .task(id: placed.compactMap { $0?.id }.reduce(round * 1000, +)) {
            guard AutoPlay.on(c), !done else { return }
            await sleepMs(1200)
            if let s = (0..<4).first(where: { placed[$0] == nil }), let t = trays[s].first, c.prompt == nil { tap(t) }
        }
    }

    private func slotView(_ s: Int, width: CGFloat, narrow: Bool) -> some View {
        ZStack {
            RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Color.white.opacity(0.92))
            RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(Silly.colours[s], style: StrokeStyle(lineWidth: 3, dash: placed[s] == nil ? [7, 5] : []))
            if let t = placed[s] {
                tileFace(t, narrow: true).padding(4).transition(.scale.combined(with: .opacity))
            } else {
                VStack(spacing: 3) {
                    Image(systemName: Silly.symbols[s]).font(.system(size: 20, weight: .bold)).foregroundColor(Silly.colours[s])
                    Text(Silly.labels[s]).font(.brand(narrow ? 12 : 14, .bold)).foregroundColor(Theme.inkSoft).lineLimit(1).minimumScaleFactor(0.6)
                }
            }
        }
        .frame(width: width, height: narrow ? 86 : 80)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(placed[s].map { "\(Silly.labels[s]) \($0.text)" } ?? "\(Silly.labels[s]) Empty")
    }

    private func tileFace(_ t: SillyTile, narrow: Bool) -> some View {
        let layout = narrow ? AnyLayout(VStackLayout(spacing: 2)) : AnyLayout(HStackLayout(spacing: 5))
        return layout {
            if let item = t.item { Picture(item.image, size: narrow ? 30 : 34) }
            Text(t.text).font(.word(narrow ? 12 : 14)).foregroundColor(Theme.ink).multilineTextAlignment(.center)
                .lineLimit(2).minimumScaleFactor(0.6)
        }
    }

    private func tileButton(_ t: SillyTile, width: CGFloat, narrow: Bool) -> some View {
        let used = placed[t.slot]?.id == t.id
        return Button { tap(t) } label: {
            tileFace(t, narrow: narrow)
                .padding(.horizontal, 4)
                .frame(maxWidth: .infinity, minHeight: narrow ? 58 : 48)
                .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color.white))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(Theme.sun, lineWidth: pending == t.id ? 4 : 0))
                .shadow(color: Theme.shadow, radius: 2, y: 1)
        }
        .buttonStyle(SquishStyle())
        .disabled(used || done || c.busy || pending != nil)
        .opacity(used ? 0.35 : 1)
        .accessibilityLabel(t.text).accessibilityHint("Tap to put this in the sentence")
    }

    /// The finished sentence, big, with what to do next.
    private func finished(width: CGFloat) -> some View {
        ZStack {
            Color.clear.contentShape(Rectangle()).background(Color.black.opacity(0.35))
            VStack(spacing: 8) {
                Text("Now say your silly sentence!").font(.brand(20, .black)).foregroundColor(Theme.brand).multilineTextAlignment(.center)
                SillySentenceCard(placed: placed, width: width - 32)
                HStack(spacing: 8) {
                    SaveButton(saved: saved) {
                        saved = PhotoSaver.save(SillySentenceCard(placed: placed, width: 360).padding(20).background(Theme.cream))
                        if saved { c.effect(.sticker); Haptics.success() }
                    }
                    if c.finished {
                        BigButton("Finish", "sf:flag.checkered", color: Theme.sun, height: 56, fill: true, pad: 10) { c.gameEnded() }
                    } else {
                        BigButton("Another one", "sf:arrow.right", color: Theme.sun, height: 56, fill: true, pad: 10) {
                            round += 1
                            withAnimation(.spring()) { deal() }
                        }
                    }
                }
            }
            .padding(14).frame(width: width).card(radius: 28, fill: Theme.cream)
        }
        .transition(.opacity)
    }

    private func tap(_ t: SillyTile) {
        guard pending == nil, !done else { return }
        c.effect(.tap)
        // One of the child's own words is said before it goes in. Fillers, and anything after the words run out, go straight in.
        if let item = t.item, !c.finished {
            pending = t.id
            c.showPrompt(item, label: "I said it!", emoji: "sf:checkmark") { _ in place(t) }
        } else {
            place(t)
        }
    }

    private func place(_ t: SillyTile) {
        pending = nil
        withAnimation(.spring(response: 0.35, dampingFraction: 0.7)) { placed[t.slot] = t }
        c.effect(.pop); Haptics.thud()
        if done {
            made += 1
            confetti += 1
            c.effect(.cheer); Haptics.success()
            c.say("Now say your silly sentence!")
        }
    }
}
