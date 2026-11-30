import SpeechCore
import SwiftUI

// Game modules (GAM-01). Adding a game = adding a view here and a case in GamePlayView; the engine, data and reports don't change.
// Every game: asks for the shared prompt, plays a short reaction (GAM-06), and calls c.gameEnded() after its ending.

private let dice = ["⚀", "⚁", "⚂", "⚃", "⚄", "⚅"]

private func sleepMs(_ ms: Int) async { try? await Task.sleep(nanoseconds: UInt64(max(ms, 0)) * 1_000_000) }

// MARK: - 1. Ladder Climb

struct LadderClimb: View {
    @ObservedObject var c: GameHost
    @State private var plan: LadderPlan?
    @State private var pos = 0
    @State private var turn = 0
    @State private var die = "🎲"
    @State private var celebrate = false
    private let themes: [(Color, String, String)] = [
        (Color(hex: 0xB8E0A8), "🌿", "💧"), // jungle: vines and waterfalls
        (Color(hex: 0xD6D3CF), "🪜", "🛝"), // castle: stairs and chutes
        (Color(hex: 0x283058), "🚀", "☄️"), // space: rocket boosts and comet tails
    ]

    var body: some View {
        let (bg, up, down) = themes[c.theme]
        HStack {
            if let plan {
                let cols = 10
                let rows = (plan.squares + cols - 1) / cols
                VStack(spacing: 3) {
                    ForEach((0..<rows).reversed(), id: \.self) { r in
                        HStack(spacing: 3) {
                            ForEach(0..<cols, id: \.self) { k0 in
                                let k = r % 2 == 0 ? k0 : cols - 1 - k0 // winding path
                                let sq = r * cols + k + 1
                                ZStack {
                                    if sq <= plan.squares {
                                        RoundedRectangle(cornerRadius: 8).fill(Color.white.opacity((sq + r) % 2 == 0 ? 0.8 : 0.55))
                                        if sq == plan.squares { Text("🏁").font(.system(size: 20)) }
                                        else if plan.ladders[sq] != nil { Text(up).font(.system(size: 18)) }
                                        else if plan.slides[sq] != nil { Text(down).font(.system(size: 18)) }
                                        if sq == pos { Text(c.avatarEmoji).font(.system(size: 26)).scaleEffect(celebrate ? 1.4 : 1) }
                                    } else {
                                        Color.clear
                                    }
                                }
                                .frame(maxWidth: .infinity, maxHeight: .infinity)
                            }
                        }
                    }
                }
            }
            VStack {
                if pos == 0 { Text(c.avatarEmoji).font(.system(size: 40)) }
                Text(die).font(.system(size: 72)).foregroundColor(.black).accessibilityLabel("Dice")
                if celebrate { Text("👑🎉").font(.system(size: 48)) }
            }
            .frame(width: 140)
        }
        .padding(EdgeInsets(top: 72, leading: 8, bottom: 8, trailing: 8))
        .background(bg.ignoresSafeArea())
        .onAppear { if plan == nil { var rng = Rng(); plan = LadderPlan.create(c.steps, rng: &rng) } }
        .task(id: turn) {
            guard turn < c.steps, plan != nil else { return }
            await c.pause(400)
            c.showPrompt(label: "Roll!", emoji: "🎲") { _ in Task { await move() } }
        }
    }

    private func move() async {
        guard let plan else { return }
        let roll = plan.rolls[turn]
        if !c.calm { for _ in 0..<6 { die = dice.randomElement()!; await sleepMs(80) } }
        die = dice[roll - 1]
        c.effect(.tap)
        let target = pos + roll
        while pos < target { pos += 1; await sleepMs(c.calm ? 40 : 160) }
        let landed = plan.path[turn]
        if landed != pos { await sleepMs(250); c.effect(.pop); withAnimation { pos = landed } }
        if turn == c.steps - 1 {
            celebrate = true
            c.effect(.cheer)
            await c.pause(2400)
            c.gameEnded()
        } else {
            turn += 1
        }
    }
}

// MARK: - 2. Balloon Pop

struct BalloonPop: View {
    @ObservedObject var c: GameHost
    private struct Balloon: Identifiable { let id: Int; let color: Color; let phase: Double }
    private let colors = [Color(hex: 0xE53935), Color(hex: 0x1E88E5), Color(hex: 0x43A047), Color(hex: 0xFDD835), Color(hex: 0x8E24AA), Color(hex: 0xFB8C00)]
    @State private var wave: [Balloon] = []
    @State private var gone: Set<Int> = []
    @State private var strip: [String] = []
    @State private var popped = 0
    @State private var confetti = 0
    @State private var ending = false

    private var icon: String { c.theme == 2 ? "🫧" : "🎈" }
    private var bg: Color { [Color(hex: 0xFFF1D6), Color(hex: 0xCDE9FF), Color(hex: 0xB9E3EA)][c.theme] }
    private var waveSize: Int { min(20, c.steps) }

    private func makeWave(_ n: Int, base: Int) -> [Balloon] {
        (0..<n).map { Balloon(id: base + $0, color: colors[$0 % colors.count], phase: Double.random(in: 0...6)) }
    }

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                TimelineView(.animation(minimumInterval: 1 / 30, paused: c.calm)) { tl in
                    let t = tl.date.timeIntervalSinceReferenceDate
                    let rows = stride(from: 0, to: wave.count, by: 5).map { Array(wave[$0..<min($0 + 5, wave.count)]) }
                    VStack(spacing: 8) {
                        ForEach(rows.indices, id: \.self) { ri in
                            HStack {
                                ForEach(rows[ri]) { b in
                                    let dy = c.calm ? 0 : sin(t * 1.05 + b.phase) * 8
                                    ZStack {
                                        if !gone.contains(b.id) {
                                            Button { pop(b) } label: {
                                                Text(icon).font(.system(size: 34)).frame(width: 68, height: 68).background(Circle().fill(b.color.opacity(0.85)))
                                            }
                                            .buttonStyle(.plain).disabled(c.busy || ending).accessibilityLabel("Balloon").accessibilityHint("Tap to pop it")
                                        }
                                    }
                                    .frame(width: 72, height: 72).offset(y: dy).frame(maxWidth: .infinity)
                                }
                            }
                        }
                    }
                    .padding(16)
                }
                if confetti > 0 && !c.calm { Confetti(key: confetti) }
                if ending { Text("🎈🎁").font(.system(size: 96)) }
            }
            .frame(maxHeight: .infinity)
            HStack(spacing: 2) { ForEach(Array(strip.suffix(18).enumerated()), id: \.offset) { _, s in Text(s).font(.system(size: 28)) }; Spacer() }
                .padding(.horizontal, 8).frame(height: 56).background(Color.white.opacity(0.6))
        }
        .padding(.top, 72)
        .background(bg.ignoresSafeArea())
        .onAppear { if wave.isEmpty { wave = makeWave(waveSize, base: 0) } }
    }

    private func pop(_ b: Balloon) {
        c.effect(.tap)
        c.showPrompt(label: "Pop!", emoji: icon) { item in
            gone.insert(b.id)
            strip.append(item.image)
            confetti += 1
            popped += 1
            Task {
                if popped >= c.steps {
                    ending = true; c.effect(.cheer); await c.pause(2500); c.gameEnded()
                } else if gone.count == wave.count {
                    await c.pause(600)
                    gone = []
                    wave = makeWave(min(waveSize, c.steps - popped), base: 1000 * popped)
                }
            }
        }
    }
}

private struct Confetti: View {
    let key: Int
    @State private var t: CGFloat = 0
    var body: some View {
        Text("🎉").font(.system(size: 40 + 80 * t)).opacity(t < 1 ? 1 : 0).scaleEffect(1 - t * 0.3)
            .onAppear { animate() }
            .onChange(of: key) { _ in animate() }
    }
    private func animate() { t = 0; withAnimation(.easeOut(duration: 0.9)) { t = 1 } }
}

// MARK: - 3. Feed the Monster

struct FeedTheMonster: View {
    @ObservedObject var c: GameHost
    @State private var fed = 0
    @State private var card: String?
    @State private var munch = false
    @State private var dancing = false
    @State private var arrive: CGFloat = 1
    @State private var fly: CGFloat = 0
    @State private var wiggle = false
    private let bodies = [Color(hex: 0x7CB342), Color(hex: 0x5C6BC0), Color(hex: 0xEF6C00)] // three monster friends

    var body: some View {
        let grow = 1 + 0.5 * CGFloat(fed) / CGFloat(max(c.steps, 1))
        ZStack(alignment: .bottomTrailing) {
            Color(hex: 0xFFF4E0).ignoresSafeArea()
            Rectangle().fill(Color(hex: 0x8D6E63)).frame(height: 28).frame(maxWidth: .infinity) // conveyor belt
            ZStack(alignment: .topTrailing) {
                Canvas { ctx, size in
                    let w = size.width, h = size.height
                    ctx.fill(Path(ellipseIn: CGRect(origin: .zero, size: size)), with: .color(bodies[c.theme]))
                    for x in [0.35, 0.65] as [CGFloat] { ctx.fill(Path(ellipseIn: CGRect(x: w * x - 13, y: h * 0.32 - 13, width: 26, height: 26)), with: .color(.white)) }
                    for x in [0.37, 0.63] as [CGFloat] { ctx.fill(Path(ellipseIn: CGRect(x: w * x - 5.5, y: h * 0.34 - 5.5, width: 11, height: 11)), with: .color(.black)) }
                    let mouthH = munch ? h * 0.08 : h * 0.28
                    ctx.fill(Path(ellipseIn: CGRect(x: w * 0.27, y: h * 0.55, width: w * 0.46, height: mouthH)), with: .color(Color(hex: 0x5D1F1F)))
                    // Spots appear as the monster eats ("changes pattern").
                    for i in 0..<min(fed / 3, 8) {
                        let cx = w * (0.2 + 0.08 * CGFloat(i)), cy = h * (0.85 - CGFloat(i % 2) * 0.08)
                        ctx.fill(Path(ellipseIn: CGRect(x: cx - 6, y: cy - 6, width: 12, height: 12)), with: .color(.white.opacity(0.35)))
                    }
                }
                .frame(width: 180, height: 180)
                .accessibilityLabel("Monster")
                if dancing { Text("🎁").font(.system(size: 48)) }
            }
            .scaleEffect(grow)
            .rotationEffect(.degrees(dancing && !c.calm ? (wiggle ? 8 : -8) : 0))
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            .padding(.leading, 60)
            if let card {
                Text(card).font(.system(size: 72))
                    .padding(.trailing, min(40 + 500 * arrive, 600)).padding(.bottom, 30)
                    .offset(x: -400 * fly, y: -120 * fly)
            }
        }
        .padding(.top, 72)
        .task(id: fed) {
            guard fed < c.steps else { return }
            fly = 0
            card = "🃏"
            arrive = 1
            if c.calm { arrive = 0 } else { withAnimation(.easeOut(duration: 0.7)) { arrive = 0 } }
            await sleepMs(c.calm ? 0 : 700)
            c.showPrompt(label: "Feed!", emoji: "🍴") { item in
                Task {
                    card = item.image
                    withAnimation(.easeIn(duration: c.calm ? 0.1 : 0.5)) { fly = 1 }
                    await sleepMs(c.calm ? 100 : 500)
                    card = nil
                    munch = true
                    c.effect(.pop)
                    await c.pause(600)
                    munch = false
                    if fed + 1 >= c.steps {
                        dancing = true
                        withAnimation(.easeInOut(duration: 0.3).repeatForever(autoreverses: true)) { wiggle = true }
                        c.effect(.cheer); await c.pause(2500); c.gameEnded()
                    } else {
                        fed += 1
                    }
                }
            }
        }
    }
}

// MARK: - 4. Treasure Dig

struct TreasureDig: View {
    @ObservedObject var c: GameHost
    @State private var beach = 0
    @State private var found: [Int: String] = [:]
    @State private var digging: Int?
    @State private var bag = 0
    @State private var chest = false
    private let themes: [(Color, String)] = [(Color(hex: 0xF6E0A8), "⛰️"), (Color(hex: 0xB5D99C), "🟫"), (Color(hex: 0xEAF4FB), "🏔️")] // beach, garden, snowy hill

    var body: some View {
        let beaches = DigLayout.beaches(c.steps)
        let b = min(beach, beaches.count - 1)
        let (rows, cols) = (beaches[b].rows, beaches[b].cols)
        let before = beaches.prefix(b).reduce(0) { $0 + $1.rows * $1.cols }
        let moundsHere = min(c.steps - before, rows * cols)
        let (bg, mound) = themes[c.theme]
        HStack {
            VStack(spacing: 6) {
                ForEach(0..<rows, id: \.self) { r in
                    HStack {
                        ForEach(0..<cols, id: \.self) { k in
                            let idx = r * cols + k
                            let key = b * 100 + idx
                            if idx < moundsHere {
                                Button { dig(key, moundsHere: moundsHere) } label: {
                                    Text(found[key] ?? (digging == key ? "⛏️" : mound)).font(.system(size: 40)).frame(width: 72, height: 72)
                                }
                                .buttonStyle(.plain)
                                .disabled(c.busy || found[key] != nil || digging != nil || chest)
                                .accessibilityLabel(found[key] != nil ? "Treasure found" : "Sand hill, row \(r + 1), column \(k + 1)")
                                .accessibilityHint("Tap to dig")
                                .frame(maxWidth: .infinity)
                            } else {
                                Color.clear.frame(width: 72, height: 72).frame(maxWidth: .infinity)
                            }
                        }
                    }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            VStack {
                Text(chest ? "🧰🎁" : "👜").font(.system(size: 64))
                // The bag fills as a picture, not a number (GAM-04).
                Text(String(repeating: "🪙", count: min(bag * 6 / max(c.steps, 1), 6))).font(.system(size: 18))
                Text("🗺️").font(.system(size: 40))
            }
            .frame(width: 130)
        }
        .padding(EdgeInsets(top: 72, leading: 8, bottom: 8, trailing: 8))
        .background(bg.ignoresSafeArea())
    }

    private func dig(_ key: Int, moundsHere: Int) {
        digging = key
        c.effect(.tap)
        Task {
            await c.pause(400)
            c.showPrompt(label: "Dig!", emoji: "⛏️") { _ in
                found[key] = ["🪙", "🐚", "💎"].randomElement()!
                digging = nil
                bag += 1
                c.effect(.pop)
                Task {
                    if bag >= c.steps {
                        chest = true; c.effect(.cheer); await c.pause(2500); c.gameEnded()
                    } else if found.keys.filter({ $0 / 100 == beach }).count >= moundsHere {
                        await c.pause(700); beach += 1
                    }
                }
            }
        }
    }
}

// MARK: - 5. Rocket Builder

struct RocketBuilder: View {
    @ObservedObject var c: GameHost
    @State private var built = 0
    @State private var countdown: String?
    @State private var lift: CGFloat = 0
    @State private var turn = 0
    // Bottom to top: one part per word, 10 parts per build.
    private let themes = [
        ["🔥🔥", "◀️🟥▶️", "⬜⬜", "🔵", "⬜⬜", "🔵", "⬜⬜", "🟥", "⬜", "🔺"],
        ["🦿🦿", "🟦🟦", "🦾🟦🦾", "🔋", "🟦🟦", "⚙️", "🟦", "🤖", "📡", "💡"],
        ["🟨🟨🟨🟨", "🟨🚪🟨", "🟨🟨🟨", "🐚", "🟨🟨", "🟨🟨", "🟨", "🟨", "🏰", "🚩"],
    ]
    private let bgs = [Color(hex: 0x1B2440), Color(hex: 0xE3E8EE), Color(hex: 0xF6E0A8)]

    var body: some View {
        let parts = themes[c.theme]
        ZStack(alignment: .bottom) {
            bgs[c.theme].ignoresSafeArea()
            VStack(spacing: 0) {
                ForEach((0..<built).reversed(), id: \.self) { i in Text(parts[i % parts.count]).font(.system(size: 34)) }
            }
            .padding(.bottom, 30)
            .offset(y: -700 * lift)
            Rectangle().fill(Color(hex: 0x616161)).frame(height: 24)
            if let countdown {
                Text(countdown).font(.system(size: 72, weight: .bold, design: .rounded)).foregroundColor(Palette.accent)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            // Ghost of the parts still to come, so children see the goal.
            VStack(spacing: 0) {
                ForEach(parts.indices.reversed(), id: \.self) { i in Text(parts[i]).font(.system(size: 14)).opacity(i < built ? 1 : 0.45) }
            }
            .padding(24)
            .frame(maxWidth: .infinity, alignment: .trailing)
        }
        .padding(.top, 72)
        .task(id: turn) {
            guard turn < c.steps else { return }
            c.showPrompt(label: "Build!", emoji: "🔧") { _ in Task { await add() } }
        }
    }

    private func add() async {
        built += 1
        c.effect(.pop)
        let lastStep = turn == c.steps - 1
        if built == RocketRules.partsPerRocket || lastStep {
            for n in ["3", "2", "1"] { countdown = n; c.say(n); await c.pause(700) }
            let shout = c.theme == 0 ? "Blast off!" : "Hooray!"
            countdown = shout
            c.say(shout)
            c.effect(.cheer)
            withAnimation(.easeIn(duration: c.calm ? 0.2 : 1.5)) { lift = 1 }
            await sleepMs(c.calm ? 200 : 1500)
            countdown = nil
            if lastStep { c.gameEnded(); return }
            built = 0
            lift = 0
        }
        turn += 1
    }
}

// MARK: - 6. Pairs

struct PairsGame: View {
    @ObservedObject var c: GameHost
    private struct PairCard: Identifiable { let id: Int; let item: PracticeItem }
    @State private var deal = 0
    @State private var cards: [PairCard] = []
    @State private var up: Set<Int> = []
    @State private var matched: Set<Int> = []
    @State private var first: PairCard?
    @State private var pile = 0
    @State private var revealAll = false
    private let backs = ["🐄", "🐟", "🚀"] // farm, ocean, space card backs

    private func dealCards() {
        let items = c.drawBoard(PairsRules.pairsFor(c.ageBand))
        cards = (items + items).enumerated().map { PairCard(id: deal * 100 + $0.offset, item: $0.element) }.shuffled()
        up = []; matched = []; first = nil
    }

    var body: some View {
        let cols = cards.count <= 8 ? 4 : 6
        HStack {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: cols), spacing: 10) {
                ForEach(cards) { card in
                    let faceUp = up.contains(card.id) || matched.contains(card.id) || revealAll
                    Button { flip(card) } label: {
                        ZStack {
                            RoundedRectangle(cornerRadius: 14)
                                .fill(matched.contains(card.id) ? Color.white.opacity(0.3) : (faceUp ? Color.white : Color(hex: 0x7E57C2)))
                            RoundedRectangle(cornerRadius: 14).stroke(Color(hex: 0x4527A0), lineWidth: 2)
                            if !matched.contains(card.id) { Text(faceUp ? card.item.image : backs[c.theme]).font(.system(size: 44)) }
                        }
                        .frame(width: 84, height: 104)
                    }
                    .buttonStyle(.plain)
                    .disabled(faceUp || c.busy || c.finished || up.count >= 2)
                    .accessibilityLabel(matched.contains(card.id) ? "Matched: \(card.item.word)" : (faceUp ? card.item.word : "Face-down card"))
                    .accessibilityHint("Tap to turn over")
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            VStack {
                Text("🗂️").font(.system(size: 56))
                Text(String(repeating: "🟪", count: min(pile, 8))).font(.system(size: 16))
                if revealAll { Text("🎉").font(.system(size: 56)) }
            }
            .frame(width: 110)
        }
        .padding(EdgeInsets(top: 72, leading: 12, bottom: 12, trailing: 12))
        .background(Color(hex: 0xE8F5E9).ignoresSafeArea())
        .onAppear { if cards.isEmpty { dealCards() } }
    }

    private func flip(_ card: PairCard) {
        up.insert(card.id)
        c.effect(.tap)
        c.showPrompt(card.item, label: "I said it!", emoji: "🗣️") { _ in
            Task {
                if let f = first {
                    first = nil
                    if f.item.identity == card.item.identity {
                        await c.pause(400); matched.insert(f.id); matched.insert(card.id); pile += 1; c.effect(.pop)
                    } else {
                        await c.pause(900) // both flip back gently
                    }
                    up.remove(f.id); up.remove(card.id)
                } else {
                    first = card
                }
                if c.finished {
                    revealAll = true; c.effect(.cheer); await c.pause(2500); c.gameEnded()
                } else if matched.count == cards.count {
                    await c.pause(600); deal += 1; dealCards() // a cleared board deals a new one
                }
            }
        }
    }
}
