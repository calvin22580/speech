import SpeechCore
import SwiftUI
import UIKit

// ------------------------------------------------------------------ 10. Sound Tower

private let topBar: CGFloat = 78
private let big: CGFloat = UIDevice.current.userInterfaceIdiom == .pad ? 1.7 : 1
/// The ground the towers stand on, matching the world: grass in the garden, sand by the water, moon rock in space.
private let towerGround = [Color(hex: 0x8BCF6E), Color(hex: 0xF4DC96), Color(hex: 0xB9B4D0)]
private let towerColours = [Color(hex: 0xFF8FB1), Color(hex: 0x4AA8FF), Color(hex: 0x6CCB5F), Color(hex: 0xFFB627), Color(hex: 0x7A5CD6), Color(hex: 0xF5821F)]

/// One tower: whose it is, the word it is built on, and the floors built so far.
private struct TowerBuild: Identifiable {
    let id: Int
    let player: Int
    let image: String
    let floors: Int
    var blocks: [Int] = []
    var done = false
}

/// Sound Tower (opens at 500 words). Each tower is one of the child's words, climbed through every level: first a
/// listening floor (which sound is in the word?), then the sound on its own, the word, two words, a phrase and a sentence,
/// as far as the word allows. Every floor said adds a block; the roof and flag go on at the top. Playing together, each
/// player builds a whole tower on their go. The game ends after a tower once the usual amount of practice is done, and
/// the finished towers stay on the screen with a way home.
struct SoundTower: View {
    @ObservedObject var c: GameHost
    @State private var towers: [TowerBuild] = []
    @State private var turn = 0
    @State private var finale = false
    @State private var sparkle = 0

    var body: some View {
        GeometryReader { geo in
            let ground: CGFloat = 34
            let buttons: CGFloat = finale ? 76 : 0
            let roomH = geo.size.height - topBar - ground - buttons - 12
            // Room for six floors and the roof. The tower being built is big; earlier towers stand smaller beside it.
            let shown = finale ? towers : Array(towers.suffix(3))
            let bigW = finale ? (geo.size.width - 24) / CGFloat(max(shown.count, 1)) - 10 : (geo.size.width - 24) / 2.4
            let blockH = max(14, min(roomH / 8.4, 64 * big, bigW / 2.4))
            ZStack(alignment: .bottom) {
                WorldBackground(world: c.theme, dim: 0.1)
                TopRounded(radius: 30).fill(towerGround[min(max(c.theme, 0), towerGround.count - 1)]).frame(height: ground + buttons)
                HStack(alignment: .bottom, spacing: 10) {
                    ForEach(shown) { t in
                        let current = !finale && t.id == towers.last?.id
                        TowerView(c: c, t: t, blockH: current || finale ? blockH : blockH * 0.62, current: current)
                    }
                }
                .frame(maxWidth: .infinity)
                .padding(.bottom, ground * 0.55 + buttons)
                if finale {
                    HStack(spacing: 10) {
                        BigButton("Home", "sf:house.fill", color: Theme.sky, height: 56, fill: true, pad: 10) { c.goHome() }
                        BigButton("Finish", "sf:flag.checkered", color: Theme.brand, height: 56, fill: true, pad: 10) { c.gameEnded() }
                    }
                    .padding(.horizontal, 12).padding(.vertical, 8).frame(height: buttons)
                    Text(towers.count == 1 ? "Look at your tower!" : "Look at all your towers!")
                        .font(.brand(20, .black)).foregroundColor(Theme.ink).multilineTextAlignment(.center)
                        .padding(.horizontal, 14).padding(.vertical, 8).panel(radius: 20)
                        .padding(.top, topBar + 12)
                        .frame(maxHeight: .infinity, alignment: .top)
                }
                ConfettiBurst(key: sparkle, calm: c.calm, count: 30)
            }
        }
        .onAppear { c.goal = c.steps }
        .task(id: turn) { await buildTower() }
    }

    /// One whole tower for the player whose go it is: the listening floor, then every level the word allows.
    private func buildTower() async {
        if finale { return }
        guard let plan = c.nextTower(), !plan.floors.isEmpty else { c.finishNow(); finale = true; return }
        var steps: [(item: PracticeItem, choices: [String]?)] = []
        if let l = plan.listen { steps.append((l, plan.choices)) }
        steps += plan.floors.map { ($0, nil) }
        let image = (plan.floors.first { !$0.isSoundCard } ?? plan.floors[0]).image
        let id = towers.count
        towers.append(TowerBuild(id: id, player: c.playerNow, image: image, floors: steps.count))
        for (i, s) in steps.enumerated() {
            guard await ask(s.item, s.choices), !Task.isCancelled else { return }
            withAnimation(c.calm ? nil : .default) { towers[id].blocks.append((turn + i) % towerColours.count) }
            c.effect(.pop)
            await c.pause(450)
        }
        towers[id].done = true
        sparkle += 1
        c.effect(.cheer)
        await c.sayAndWait(c.isGroup ? "\(c.name(towers[id].player))'s tower is finished!" : "Your tower is finished!")
        await c.pause(500)
        if Task.isCancelled { return }
        if c.stepsDone >= c.steps {
            c.finishNow()
            finale = true
            c.say("Look at all your towers!")
        } else {
            c.passTurn()
            turn += 1
        }
    }

    /// Shows one floor's card (or the listening question) and waits until it has been said. False if the game is over.
    private func ask(_ item: PracticeItem, _ choices: [String]?) async -> Bool {
        final class Once { var done = false }
        let once = Once()
        return await withCheckedContinuation { (k: CheckedContinuation<Bool, Never>) in
            let finish: (Bool) -> Void = { ok in if !once.done { once.done = true; k.resume(returning: ok) } }
            if let choices { c.listen(item, choices: choices) { _ in finish(true) } } else { c.showPrompt(item) { _ in finish(true) } }
            // The card is not shown once the game has ended.
            if c.prompt == nil { finish(false) }
        }
    }
}

/// The grass along the bottom, rounded at its top corners only.
private struct TopRounded: Shape {
    let radius: CGFloat
    func path(in rect: CGRect) -> Path {
        let r = min(radius, rect.height, rect.width / 2)
        var p = Path()
        p.move(to: CGPoint(x: rect.minX, y: rect.maxY))
        p.addLine(to: CGPoint(x: rect.minX, y: rect.minY + r))
        p.addQuadCurve(to: CGPoint(x: rect.minX + r, y: rect.minY), control: CGPoint(x: rect.minX, y: rect.minY))
        p.addLine(to: CGPoint(x: rect.maxX - r, y: rect.minY))
        p.addQuadCurve(to: CGPoint(x: rect.maxX, y: rect.minY + r), control: CGPoint(x: rect.maxX, y: rect.minY))
        p.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        p.closeSubpath()
        return p
    }
}

/// One tower: the blocks built so far (the first shows the word's picture), the space for the next one, and the roof once done.
private struct TowerView: View {
    let c: GameHost
    let t: TowerBuild
    let blockH: CGFloat
    let current: Bool

    var body: some View {
        let w = blockH * 2.4
        VStack(spacing: 0) {
            if t.done {
                if c.isGroup, t.player < c.players.count, let a = c.players[t.player].avatar {
                    AvatarBubble(avatar: a, size: blockH * 0.9, item: c.players[t.player].item)
                }
                TowerRoof().frame(width: w * 1.1, height: blockH * 1.7)
            } else if current && t.blocks.count < t.floors {
                // Where the next floor will go.
                RoundedRectangle(cornerRadius: blockH * 0.25, style: .continuous)
                    .stroke(Color.white, style: StrokeStyle(lineWidth: 3, dash: [8, 6]))
                    .frame(width: w, height: blockH).padding(.bottom, 3)
            }
            ForEach(Array(t.blocks.indices.reversed()), id: \.self) { i in
                TowerBlock(colour: t.blocks[i], w: w * (1 - 0.03 * CGFloat(i)), h: blockH, picture: i == 0 ? t.image : nil, calm: c.calm)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(t.done ? "A finished tower" : "A tower being built")
    }
}

/// The roof and flag that go on top of a finished tower.
private struct TowerRoof: View {
    var body: some View {
        Canvas { ctx, size in
            let w = size.width, h = size.height, pole = w / 2
            var stick = Path()
            stick.move(to: CGPoint(x: pole, y: h * 0.02)); stick.addLine(to: CGPoint(x: pole, y: h * 0.5))
            ctx.stroke(stick, with: .color(Color(hex: 0x7A5438)), lineWidth: h * 0.05)
            var flag = Path()
            flag.move(to: CGPoint(x: pole, y: h * 0.03)); flag.addLine(to: CGPoint(x: pole + w * 0.22, y: h * 0.13)); flag.addLine(to: CGPoint(x: pole, y: h * 0.24))
            flag.closeSubpath()
            ctx.fill(flag, with: .color(Theme.sun))
            var roof = Path()
            roof.move(to: CGPoint(x: 0, y: h)); roof.addLine(to: CGPoint(x: w / 2, y: h * 0.42)); roof.addLine(to: CGPoint(x: w, y: h)); roof.closeSubpath()
            ctx.fill(roof, with: .color(Color(hex: 0xD9584A)))
            var light = Path()
            light.move(to: CGPoint(x: w * 0.12, y: h * 0.96)); light.addLine(to: CGPoint(x: w / 2, y: h * 0.5)); light.addLine(to: CGPoint(x: w / 2, y: h * 0.96))
            light.closeSubpath()
            ctx.fill(light, with: .color(Color(hex: 0xEC7262)))
        }
    }
}

/// One floor of a tower. It drops into place when it is added.
private struct TowerBlock: View {
    let colour: Int
    let w: CGFloat
    let h: CGFloat
    let picture: String?
    let calm: Bool
    @State private var drop: CGFloat

    init(colour: Int, w: CGFloat, h: CGFloat, picture: String?, calm: Bool) {
        self.colour = colour; self.w = w; self.h = h; self.picture = picture; self.calm = calm
        _drop = State(initialValue: calm ? 0 : -2.5)
    }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: h * 0.25, style: .continuous)
        ZStack {
            shape.fill(towerColours[colour % towerColours.count])
            shape.stroke(Color.black.opacity(0.12), lineWidth: 2)
            Capsule().fill(Color.white.opacity(0.35)).frame(width: w * 0.8, height: h * 0.14)
                .padding(.top, h * 0.1).frame(maxHeight: .infinity, alignment: .top)
            if let picture {
                PictureCard(ref: picture, size: h * 0.78)
            } else {
                HStack(spacing: w * 0.12) {
                    ForEach(0..<(w > h * 2 ? 3 : 2), id: \.self) { _ in
                        RoundedRectangle(cornerRadius: h * 0.1).fill(Color(hex: 0xFFF9E6)).frame(width: h * 0.34, height: h * 0.34)
                    }
                }
                .padding(.top, h * 0.12)
            }
        }
        .frame(width: w, height: h)
        .offset(y: h * drop)
        .padding(.bottom, 3)
        .onAppear { if drop != 0 { withAnimation(.spring(response: 0.45, dampingFraction: 0.55)) { drop = 0 } } }
    }
}
