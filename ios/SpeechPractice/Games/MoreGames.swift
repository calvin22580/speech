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

/// Where one piece of the caterpillar sits: its centre, and a little tilt.
struct CatSpot { let x: CGFloat; let y: CGFloat; let tilt: Double }

/// How the caterpillar is laid out: rows that snake left to right, then right to left, down the page, with room between
/// the pieces, a gentle wave up and down and a slight tilt, so it looks alive rather than lined up in a grid.
enum CaterpillarLayout {
    /// Room between pieces, and between rows, as parts of a piece's width. The pieces no longer overlap.
    static let step: CGFloat = 1.12
    static let row: CGFloat = 1.6
    static func perRow(_ width: CGFloat, _ seg: CGFloat) -> Int { max(3, Int((width - seg) / (seg * step)) + 1) }
    static func spots(_ count: Int, width: CGFloat, seg: CGFloat) -> [CatSpot] {
        let per = perRow(width, seg)
        let left = (width - (seg * step * CGFloat(per - 1) + seg)) / 2 + seg / 2
        return (0..<count).map { i in
            let r = i / per, k = i % per
            let col = r % 2 == 0 ? k : per - 1 - k
            return CatSpot(x: left + CGFloat(col) * seg * step, y: seg * 0.75 + CGFloat(r) * seg * row + CGFloat(sin(Double(i) * 1.15)) * seg * 0.13,
                           tilt: i == 0 ? 0 : sin(Double(i) * 0.8) * 8)
        }
    }
    /// The height the caterpillar needs for `count` pieces.
    static func height(_ count: Int, width: CGFloat, seg: CGFloat) -> CGFloat {
        let per = perRow(width, seg)
        let rows = (count + per - 1) / per
        return seg * 0.75 + CGFloat(max(rows - 1, 0)) * seg * row + seg * 0.9
    }
}

/// The caterpillar drawn at piece size `seg` across `width`. A nil piece marks where the next part will go.
struct CaterpillarBody: View {
    let all: [CaterpillarPart.Kind?]
    let seg: CGFloat
    let width: CGFloat
    var body: some View {
        let spots = CaterpillarLayout.spots(all.count, width: width, seg: seg)
        ZStack(alignment: .topLeading) {
            ForEach(all.indices, id: \.self) { i in
                Group {
                    if let kind = all[i] { CaterpillarPart(kind: kind, size: seg) }
                    else {
                        Circle().stroke(Color.white, style: StrokeStyle(lineWidth: 4, dash: [8, 6]))
                            .frame(width: seg * 0.8, height: seg * 0.8).frame(width: seg, height: seg * 1.2)
                    }
                }
                .rotationEffect(.degrees(spots[i].tilt))
                .position(x: spots[i].x, y: spots[i].y)
            }
        }
        .frame(width: width, height: CaterpillarLayout.height(all.count, width: width, seg: seg), alignment: .topLeading)
    }
}

/// The whole caterpillar on a card, for the picture saved to photos.
struct CaterpillarPicture: View {
    let parts: [Int]
    let tail: Bool
    let name: String
    var body: some View {
        let all: [CaterpillarPart.Kind?] = [CaterpillarPart.Kind.head] + parts.map { CaterpillarPart.Kind.body($0) } + (tail ? [CaterpillarPart.Kind.tail] : [])
        VStack(alignment: .leading, spacing: 4) {
            Text("\(name)'s caterpillar: \(parts.count) legs").font(.brand(26, .black)).foregroundColor(Theme.ink)
            CaterpillarBody(all: all, seg: 54, width: 54 * CaterpillarLayout.step * 11 + 55)
        }
        .padding(24)
        .background(Theme.cream)
    }
}

/// A caterpillar that starts again from its head every game and grows by one part for every word. The child picks each new
/// part. Every twenty parts they can add the tail or keep going; at 150 the tail goes on. It winds down the screen like
/// lines in a book: left to right, then back again. Once the tail is on, the whole caterpillar is shown, with a way home.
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
    @State private var saved = false
    @State private var sparkle = 0

    private func load() {
        loaded = true
        c.goal = 999 // a long game: the star row shows the count of words said
    }

    var body: some View {
        GeometryReader { geo in
            let inner = geo.size.width - 32
            let seg = max(40, min(inner / 6.8, 92 * big))
            // Everything in order: head, parts, then the tail or the space where the next part will go.
            let all: [CaterpillarPart.Kind?] = [CaterpillarPart.Kind.head] + parts.map { CaterpillarPart.Kind.body($0) }
                + (tail ? [CaterpillarPart.Kind.tail] : (options.isEmpty ? [] : [nil]))
            ZStack {
                WorldBackground(world: c.theme, dim: 0.1)
                if tail {
                    // Finished: the whole caterpillar, made small enough to fit, with buttons underneath that never cover it.
                    let fit = fittedSeg(all.count, width: inner, room: geo.size.height - topBar - 64 - 76)
                    VStack(spacing: 8) {
                        Text("Finished! Your caterpillar has \(parts.count) legs").font(.brand(19, .black)).foregroundColor(Theme.ink)
                            .multilineTextAlignment(.center).padding(.horizontal, 14).padding(.vertical, 8).panel(radius: 20).padding(.horizontal, 12)
                        CaterpillarBody(all: all, seg: fit, width: inner).frame(maxWidth: .infinity, maxHeight: .infinity)
                        HStack(spacing: 10) {
                            SaveButton(saved: saved) { savePicture() }
                            BigButton("Home", "sf:house.fill", color: Theme.sky, height: 56, fill: true, pad: 10) { c.goHome() }
                            BigButton("Finish", "sf:flag.checkered", color: Theme.brand, height: 56, fill: true, pad: 10) { c.gameEnded() }
                        }
                        .padding(.horizontal, 12).padding(.bottom, 8)
                    }
                    .padding(.top, topBar)
                } else {
                    VStack(spacing: 6) {
                        HStack {
                            Text(parts.count == 1 ? "1 leg" : "\(parts.count) legs").font(.brand(18, .black)).foregroundColor(Theme.ink)
                                .padding(.horizontal, 14).frame(height: 40).panel(radius: 20)
                            Spacer()
                            RoundButton(symbol: saved ? "checkmark" : "camera.fill", label: "Save a picture to photos", size: 48) { savePicture() }
                        }
                        .padding(.horizontal, 12)
                        // The caterpillar winds down the screen, and the view follows the newest part.
                        ScrollViewReader { proxy in
                            ScrollView(.vertical, showsIndicators: false) {
                                VStack(spacing: 0) {
                                    CaterpillarBody(all: all, seg: seg, width: inner)
                                    Color.clear.frame(height: 10).id("end")
                                }
                                .padding(.horizontal, 16).padding(.top, 4)
                            }
                            .onChange(of: all.count) { _ in withAnimation { proxy.scrollTo("end", anchor: .bottom) } }
                        }
                        .frame(maxHeight: .infinity)
                        // The child's turn: two parts to choose from. If they wait, one is picked for them.
                        HStack(spacing: 18) {
                            ForEach(options, id: \.self) { style in
                                Button { choose(style) } label: {
                                    CaterpillarPart(kind: .body(style), size: min(seg * 0.9, 84))
                                        .padding(.horizontal, 18).padding(.vertical, 6)
                                        .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(Color.white.opacity(0.9)))
                                        .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).stroke(Theme.sun, lineWidth: 4))
                                }
                                .buttonStyle(SquishStyle())
                                .accessibilityLabel("Caterpillar part").accessibilityHint("Tap to add this one")
                                .transition(.scale.combined(with: .opacity))
                            }
                        }
                        .frame(height: min(seg * 0.9, 84) + 24)
                        .padding(.bottom, 8)
                    }
                    .padding(.top, topBar)
                }
                ConfettiBurst(key: sparkle, calm: c.calm, count: 18)
                if let ask { askCard(ask) }
            }
        }
        .onAppear { if !loaded { load() } }
        .task(id: turn + (loaded ? 1000 : 0)) {
            guard loaded, !tail, ask == nil, !c.finished else { return }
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
                turn += 1
            }
            BigButton("Add its tail", "sf:checkmark", color: Theme.sun, height: 58, fill: true, pad: 10) {
                withAnimation { ask = nil }
                addTail()
            }
        }
    }

    /// The largest piece size at which the whole caterpillar fits in `room`.
    private func fittedSeg(_ count: Int, width: CGFloat, room: CGFloat) -> CGFloat {
        var seg = min(width / 6.8, 92 * big)
        while seg > 14 && CaterpillarLayout.height(count, width: width, seg: seg) > room { seg *= 0.94 }
        return seg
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
        sparkle += 1
        c.effect(.sparkle); Haptics.thud()
        if parts.count >= CaterpillarRules.tailAt { addTail() }
        else if CaterpillarRules.asksAt(parts.count) {
            c.effect(.cheer)
            c.say("Wow! What a long caterpillar! Do you want to make it longer?")
            withAnimation(.spring()) { ask = parts.count }
        } else { turn += 1 }
    }

    /// The tail goes on: this caterpillar is finished, and so is the game. The whole caterpillar stays on the screen.
    private func addTail() {
        withAnimation(.spring()) { tail = true }
        c.finishNow()
        sparkle += 1
        c.effect(.cheer); Haptics.success()
        c.say("Your caterpillar is finished!")
    }
}

// MARK: - 9. Silly Sentences

/// One word card in silly sentences: a target word with its picture, a ready-made word with its own picture, or a word
/// somebody typed in.
struct SillyTile: Identifiable, Equatable {
    let id: Int
    /// 0 who, 1 doing, 2 what, 3 where, 4 describing word.
    let slot: Int
    let text: String
    let item: PracticeItem?
    var picture: String? = nil
    /// The picture to draw, if there is one.
    var ref: String? { item?.image ?? picture.map { "img:" + $0 } }
    static func == (a: SillyTile, b: SillyTile) -> Bool { a.id == b.id }
}

enum Silly {
    static let labels = ["Who?", "Doing what?", "What?", "Where?", "What kind?"]
    static let symbols = ["person.fill", "figure.walk", "shippingbox.fill", "mappin.and.ellipse", "sparkles"]
    static let colours: [Color] = [Theme.coral, Theme.sky, Theme.sun, Theme.brand, Color(hex: 0xB583E6)]
    /// What to type in each box, shown as an example.
    static let hints = ["the cat", "is eating", "a hat", "in the park", "sparkly"]
    static let who = [("a pirate", "ss_pirate"), ("my teacher", "ss_teacher"), ("a monkey", "ss_monkey"), ("the queen", "ss_queen"),
                      ("a dinosaur", "ss_dinosaur"), ("a clown", "ss_clown"), ("a robot", "ss_robot"), ("grandma", "ss_grandma")]
    static let doing = [("is tickling", "ss_tickling"), ("is washing", "ss_washing"), ("is hugging", "ss_hugging"), ("is chasing", "ss_chasing"),
                        ("is painting", "ss_painting"), ("is kissing", "ss_kissing"), ("is juggling", "ss_juggling"), ("is hiding", "ss_hiding"),
                        ("is carrying", "ss_carrying"), ("is licking", "ss_licking"), ("is tidying", "ss_tidying")]
    static let what = [("a jelly", "ss_jelly"), ("a sock", "ss_sock"), ("a pie", "ss_pie"), ("a wig", "ss_wig"), ("a toy", "ss_toy")]
    static let place = [("on the moon", "ss_moon"), ("in the bath", "ss_bath"), ("under the bed", "ss_bed"), ("at the zoo", "ss_zoo"),
                        ("on a bus", "ss_bus"), ("in the jungle", "ss_jungle")]
    /// The boxes a describing word can sit in front of.
    static let describable = [0, 2, 3]

    static func sentence(_ placed: [SillyTile?], at: Int) -> String {
        SillyRules.sentence((0..<4).map { placed[$0]?.text }, describing: placed.count > 4 ? placed[4]?.text : nil, at: at)
    }
    static func ownKey(_ slot: Int, _ profileId: String) -> String { "silly_own_\(slot)_\(profileId)" }
}

/// The finished sentence with its pictures: shown at the end of a round and saved to photos.
struct SillySentenceCard: View {
    let placed: [SillyTile?]
    var at = 2
    var width: CGFloat = 320
    var body: some View {
        let pics = placed.prefix(4).compactMap { $0?.ref }
        let n = CGFloat(max(pics.count, 1))
        VStack(spacing: 10) {
            HStack(spacing: 8) {
                ForEach(Array(pics.enumerated()), id: \.offset) { _, ref in PictureCard(ref: ref, size: min(84, (width - 32 - 8 * (n - 1)) / n)) }
            }
            Text(Silly.sentence(placed, at: at)).font(.word(24)).foregroundColor(Theme.ink).multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(16).frame(width: width)
        .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(Color.white))
    }
}

/// Four boxes of words (who, doing what, what, where) and, if wanted, a fifth of describing words. The child picks one from
/// each to build a silly sentence, saying each of their target words as it goes in, then says the whole sentence. When
/// people play together, one player builds a whole sentence before the next player has a go.
@MainActor struct SillySentences: View {
    @ObservedObject var c: GameHost
    @State private var trays: [[SillyTile]] = [[], [], [], [], []]
    @State private var placed: [SillyTile?] = [nil, nil, nil, nil, nil]
    @State private var round = 0
    @State private var pending: Int?
    @State private var saved = false
    @State private var confetti = 0
    @State private var describing = false
    /// The box the describing word sits in front of.
    @State private var at = 2
    @State private var typing = false
    @State private var typeSlot = 0
    @State private var typed = ""
    @State private var ids = 10_000

    private var done: Bool { !(0..<4).contains(where: { placed[$0] == nil }) && (!describing || placed[4] != nil) }
    private var order: [Int] {
        guard describing else { return [0, 1, 2, 3] }
        var o = [0, 1, 2, 3]
        o.insert(4, at: o.firstIndex(of: at) ?? 2)
        return o
    }

    private func own(_ slot: Int) -> [String] {
        (c.app.repo.setting(Silly.ownKey(slot, c.profile.id)) ?? "").split(separator: "\n").map(String.init)
    }

    private func deal() {
        var seen: Set<String> = []
        // Playing together, the sentence is made from the words of the player whose go it is.
        let items = (c.isGroup ? c.drawForTurn(9) : c.drawBoard(9)).filter { !$0.isSoundCard && seen.insert($0.identity).inserted }
        func info(_ it: PracticeItem) -> PackItem? { it.itemId.flatMap { c.app.pack.itemById[$0] } }
        // Only real people, animals and things go in the sentence, each in a box where it makes sense.
        func box(_ it: PracticeItem) -> Int? {
            guard let i = info(it) else { return SillyRules.what }
            return SillyRules.box(word: it.word, category: i.category, plural: i.plural ?? false)
        }
        func article(_ it: PracticeItem) -> String {
            let a = info(it)?.article ?? ""
            return ["a", "an", "some"].contains(a) ? a : "the"
        }
        var id = round * 100
        func tile(_ slot: Int, _ text: String, _ item: PracticeItem?, _ picture: String? = nil) -> SillyTile {
            id += 1
            return SillyTile(id: id, slot: slot, text: text, item: item, picture: picture)
        }
        func fill(_ slot: Int, _ mine: [SillyTile], _ extra: [(String, String)]) -> [SillyTile] {
            var out = Array(mine.prefix(3))
            for e in extra.shuffled() where out.count < 3 { out.append(tile(slot, e.0, nil, e.1)) }
            out.shuffle()
            // Words typed in earlier come back, two at a time.
            for text in own(slot).shuffled().prefix(2) { out.append(tile(slot, text, nil)) }
            return out
        }
        let who = items.filter { box($0) == SillyRules.who }
        let what = items.filter { box($0) == SillyRules.what }
        let place = items.filter { box($0) == SillyRules.wherePlace }
        var kinds = c.app.pack.describingWords.map(\.text).shuffled().prefix(3).map { tile(4, $0, nil) }
        for text in own(4).shuffled().prefix(2) { kinds.append(tile(4, text, nil)) }
        trays = [
            fill(0, who.map { tile(0, "the " + $0.word, $0) }, Silly.who),
            fill(1, [], Silly.doing),
            fill(2, what.map { tile(2, article($0) + " " + $0.word, $0) }, Silly.what),
            fill(3, place.map { tile(3, "next to the " + $0.word, $0) }, Silly.place),
            Array(kinds),
        ]
        placed = [nil, nil, nil, nil, nil]
        saved = false
    }

    var body: some View {
        GeometryReader { geo in
            let n = CGFloat(order.count)
            let colW = (geo.size.width - 24 - 6 * (n - 1)) / n
            let narrow = colW < 104
            let upright = geo.size.height > geo.size.width
            ZStack {
                WorldBackground(world: c.theme, dim: 0.3)
                VStack(spacing: 8) {
                    // The page: the spaces that fill up to make the sentence.
                    HStack(spacing: 6) {
                        ForEach(order, id: \.self) { s in slotView(s, width: colW, narrow: narrow) }
                    }
                    // The boxes of words.
                    HStack(alignment: .top, spacing: 6) {
                        ForEach(order, id: \.self) { s in
                            ScrollView(showsIndicators: false) {
                                VStack(spacing: 5) {
                                    ForEach(trays[s]) { t in tileButton(t, width: colW, narrow: narrow) }
                                    ownButton(s, narrow: narrow)
                                }
                                .padding(4)
                            }
                            .frame(width: colW)
                            .frame(maxHeight: .infinity)
                            .background(RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Silly.colours[s].opacity(0.28)))
                        }
                    }
                    HStack(spacing: 8) {
                        Button {
                            c.effect(.tap)
                            withAnimation(.spring()) {
                                describing.toggle()
                                if !describing { placed[4] = nil }
                            }
                        } label: {
                            Label(describing ? "No describing word" : "Add a describing word", systemImage: describing ? "minus.circle.fill" : "plus.circle.fill")
                                .font(.brand(15, .black)).foregroundColor(.white).lineLimit(1).minimumScaleFactor(0.7)
                                .padding(.horizontal, 14).frame(minHeight: 44)
                                .background(Capsule().fill(Silly.colours[4]))
                        }
                        .buttonStyle(SquishStyle())
                        .disabled(done || pending != nil)
                        if describing && upright {
                            Label("Turn your screen sideways for more room", systemImage: "rectangle.landscape.rotate")
                                .font(.brand(13, .bold)).foregroundColor(Theme.ink).lineLimit(2).minimumScaleFactor(0.7)
                                .padding(.horizontal, 10).padding(.vertical, 6)
                                .background(RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color.white.opacity(0.9)))
                        }
                        Spacer(minLength: 0)
                    }
                }
                .padding(EdgeInsets(top: topBar, leading: 12, bottom: 8, trailing: 12))
                ConfettiBurst(key: confetti, calm: c.calm, count: 24)
                if done { finished(width: min(geo.size.width - 24, 360)) }
            }
        }
        .onAppear { if trays[1].isEmpty { deal() } }
        .alert("Type your own word", isPresented: $typing) {
            TextField(Silly.hints[typeSlot], text: $typed)
            Button("Add") { addOwn() }
            Button("Cancel", role: .cancel) { typed = "" }
        } message: {
            Text("\(Silly.labels[typeSlot]) For example: \(Silly.hints[typeSlot])")
        }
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
            VStack(spacing: 2) {
                if let t = placed[s] {
                    tileFace(t, narrow: true).padding(.horizontal, 4).transition(.scale.combined(with: .opacity))
                } else {
                    Image(systemName: Silly.symbols[s]).font(.system(size: 20, weight: .bold)).foregroundColor(Silly.colours[s])
                    Text(Silly.labels[s]).font(.brand(narrow ? 12 : 14, .bold)).foregroundColor(Theme.inkSoft).lineLimit(1).minimumScaleFactor(0.6)
                }
                if s == 4 {
                    // The describing word can go in front of who, what or where.
                    HStack(spacing: 4) {
                        moveButton(-1)
                        moveButton(1)
                    }
                }
            }
        }
        .frame(width: width, height: narrow ? 92 : 86)
        .accessibilityElement(children: s == 4 ? .contain : .ignore)
        .accessibilityLabel(placed[s].map { "\(Silly.labels[s]) \($0.text)" } ?? "\(Silly.labels[s]) Empty")
    }

    private func moveButton(_ by: Int) -> some View {
        let i = Silly.describable.firstIndex(of: at) ?? 1
        let to = i + by
        let ok = Silly.describable.indices.contains(to)
        return Button {
            guard ok else { return }
            c.effect(.tap); Haptics.thud()
            withAnimation(.spring(response: 0.35, dampingFraction: 0.75)) { at = Silly.describable[to] }
        } label: {
            Image(systemName: by < 0 ? "arrow.left.circle.fill" : "arrow.right.circle.fill").font(.system(size: 26, weight: .bold))
                .foregroundColor(Silly.colours[4]).frame(width: 34, height: 30)
        }
        .buttonStyle(SquishStyle())
        .opacity(ok ? 1 : 0.25).disabled(!ok || done)
        .accessibilityLabel(by < 0 ? "Move the describing word left" : "Move the describing word right")
    }

    private func tileFace(_ t: SillyTile, narrow: Bool) -> some View {
        let layout = narrow ? AnyLayout(VStackLayout(spacing: 2)) : AnyLayout(HStackLayout(spacing: 5))
        return layout {
            if let ref = t.ref { Picture(ref, size: narrow ? 30 : 34) }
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

    /// The pencil at the bottom of each box: type a word of your own.
    private func ownButton(_ s: Int, narrow: Bool) -> some View {
        Button {
            c.effect(.tap)
            typeSlot = s; typed = ""; typing = true
        } label: {
            HStack(spacing: 4) {
                Image(systemName: "pencil").font(.system(size: 14, weight: .heavy))
                if !narrow { Text("My word").font(.brand(13, .black)).lineLimit(1).minimumScaleFactor(0.7) }
            }
            .foregroundColor(Theme.inkSoft)
            .frame(maxWidth: .infinity, minHeight: 40)
            .background(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(Theme.inkSoft.opacity(0.6), style: StrokeStyle(lineWidth: 2, dash: [5, 4])))
        }
        .buttonStyle(SquishStyle())
        .disabled(done || pending != nil)
        .accessibilityLabel("Type your own word for \(Silly.labels[s])")
    }

    private func addOwn() {
        let text = String(typed.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "\n", with: " ").prefix(30))
        typed = ""
        guard !text.isEmpty else { return }
        // The last six typed words for each box are kept for next time.
        var all = own(typeSlot).filter { $0.caseInsensitiveCompare(text) != .orderedSame }
        all.append(text)
        c.app.repo.setSetting(Silly.ownKey(typeSlot, c.profile.id), all.suffix(6).joined(separator: "\n"))
        ids += 1
        withAnimation(.spring()) { trays[typeSlot].append(SillyTile(id: ids, slot: typeSlot, text: text, item: nil)) }
    }

    /// The finished sentence, big, with what to do next.
    private func finished(width: CGFloat) -> some View {
        ZStack {
            Color.clear.contentShape(Rectangle()).background(Color.black.opacity(0.35))
            VStack(spacing: 8) {
                Text("Now say your silly sentence!").font(.brand(20, .black)).foregroundColor(Theme.brand).multilineTextAlignment(.center)
                SillySentenceCard(placed: placed, at: at, width: width - 32)
                HStack(spacing: 8) {
                    SaveButton(saved: saved) {
                        saved = PhotoSaver.save(SillySentenceCard(placed: placed, at: at, width: 360).padding(20).background(Theme.cream))
                        if saved { c.effect(.sticker); Haptics.success() }
                    }
                    if c.finished {
                        BigButton("Finish", "sf:flag.checkered", color: Theme.sun, height: 56, fill: true, pad: 10) { c.gameEnded() }
                    } else {
                        BigButton(c.isGroup ? "Next player" : "Another one", "sf:arrow.right", color: Theme.sun, height: 56, fill: true, pad: 10) {
                            round += 1
                            // A go is a whole sentence: now it is the next player's.
                            c.passTurn()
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
        // One of the child's own words is said before it goes in. Other words, and anything after the words run out, go straight in.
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
            confetti += 1
            c.effect(.cheer); Haptics.success()
            c.say("Now say your silly sentence!")
        }
    }
}
