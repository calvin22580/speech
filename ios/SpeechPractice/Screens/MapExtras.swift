import SwiftUI
import SpeechCore

// A world that changes (Update Brief 4, 2.4): the season's touches drawn on the map, and the weekly visitor.
// Every touch is still: nothing falls, flashes or moves by itself, so it suits Calm mode too. Mirrors MapExtras.kt.

private let autumnLeaves = [Color(hex: 0xE8892B), Color(hex: 0xD9542C), Color(hex: 0xE9B23A)]
private let flowers = [Color(hex: 0xE85D75), Color(hex: 0xFFD54F), Color.white]
private let blossom = Color(hex: 0xF7B6D2)
private let baubles = [Color(hex: 0xE53935), Color(hex: 0xFFC107), Color(hex: 0x42A5F5)]
private let ice = Color(hex: 0xEAF7FF)
private let iceEdge = Color(hex: 0xB9E2F5)

private func dot(_ c: CGPoint, _ r: CGFloat) -> Path { Path(ellipseIn: CGRect(x: c.x - r, y: c.y - r, width: r * 2, height: r * 2)) }

extension GraphicsContext {
    /// Garden world: snow on the top of a hill in winter, little flowers on it in summer. `hill` is the hill's oval.
    func seasonHill(_ look: World.Look?, _ hill: CGRect, _ d: CGFloat) {
        switch look?.season ?? "" {
        case World.winter:
            var snow = self
            snow.clip(to: Path(ellipseIn: hill))
            snow.fill(Path(ellipseIn: CGRect(x: hill.midX - hill.width * 0.45, y: hill.minY - hill.height * 0.3, width: hill.width * 0.9, height: hill.height * 0.62)),
                      with: .color(Color.white.opacity(0.95)))
        case World.summer:
            for (j, f) in [(-0.42, 0.54), (0.42, 0.54), (-0.3, 0.72), (0.3, 0.72)].enumerated() {
                fill(dot(CGPoint(x: hill.midX + CGFloat(f.0) * hill.width, y: hill.minY + CGFloat(f.1) * hill.height), d * 0.035), with: .color(flowers[j % flowers.count]))
            }
        default: break
        }
    }

    /// Garden world: a tree's leaves for the season (autumn colours, spring blossom, winter snow, Christmas baubles).
    func seasonTree(_ look: World.Look?, _ k: Int, _ x: CGFloat, _ y: CGFloat, _ r: CGFloat, _ everyday: Color) {
        let crown = CGRect(x: x - r, y: y - r * 1.3, width: r * 2, height: r * 2)
        fill(Path(ellipseIn: crown), with: .color(look?.season == World.autumn ? autumnLeaves[k % autumnLeaves.count] : everyday))
        switch look?.season ?? "" {
        case World.spring:
            for f in [(-0.45, -0.6), (0.35, -0.85), (0.2, -0.1)] { fill(dot(CGPoint(x: x + CGFloat(f.0) * r, y: y + CGFloat(f.1) * r), r * 0.2), with: .color(blossom)) }
        case World.winter:
            var snow = self
            snow.clip(to: Path(ellipseIn: crown))
            snow.fill(Path(ellipseIn: CGRect(x: x - r, y: y - r * 1.45, width: r * 2, height: r * 0.95)), with: .color(.white))
            if look?.christmas == true {
                for (j, b) in [(-0.45, -0.05), (0.4, -0.25), (0.05, 0.35)].enumerated() {
                    fill(dot(CGPoint(x: x + CGFloat(b.0) * r, y: y + CGFloat(b.1) * r), r * 0.16), with: .color(baubles[j]))
                }
            }
        default: break
        }
    }

    /// Water world: the ring round an island. Frozen in winter; the usual surf otherwise. `isle` is the island's oval.
    func seasonShore(_ look: World.Look?, _ isle: CGRect, _ d: CGFloat) {
        if look?.season == World.winter {
            let edge = isle.insetBy(dx: -d * 0.2, dy: -d * 0.17)
            fill(Path(ellipseIn: edge), with: .color(ice))
            stroke(Path(ellipseIn: edge), with: .color(iceEdge), lineWidth: max(2, d * 0.02))
        } else {
            fill(Path(ellipseIn: isle.insetBy(dx: -d * 0.12, dy: -d * 0.1)), with: .color(Color.white.opacity(0.4)))
        }
    }

    /// Water world: flowers in spring and fallen leaves in autumn, on top of an island.
    func seasonIsland(_ look: World.Look?, _ isle: CGRect, _ d: CGFloat) {
        let colours: [Color]
        switch look?.season ?? "" {
        case World.spring: colours = flowers
        case World.autumn: colours = autumnLeaves
        default: return
        }
        for (j, f) in [(-0.36, 0.7), (0.38, 0.62), (0.3, 0.28)].enumerated() {
            fill(dot(CGPoint(x: isle.midX + CGFloat(f.0) * isle.width, y: isle.minY + CGFloat(f.1) * isle.height), d * 0.04), with: .color(colours[j % colours.count]))
        }
    }

    /// Water world in summer: sunshine sparkling on the water, away from the islands.
    func seasonWater(_ look: World.Look?, _ places: [CGPoint], _ d: CGFloat, _ size: CGSize) {
        guard look?.season == World.summer else { return }
        for k in 0..<36 {
            let p = CGPoint(x: (CGFloat(k) * 0.618034 + 0.29).truncatingRemainder(dividingBy: 1) * size.width,
                            y: (CGFloat(k) * 0.381966 + 0.53).truncatingRemainder(dividingBy: 1) * size.height)
            if places.contains(where: { hypot($0.x - p.x, $0.y - p.y) < d * 1.05 }) { continue }
            fill(dot(p, d * 0.025), with: .color(Color.white.opacity(0.65)))
        }
    }

    /// Space world in winter: extra stars, away from the planets.
    func seasonSky(_ look: World.Look?, _ places: [CGPoint], _ d: CGFloat, _ size: CGSize) {
        guard look?.season == World.winter else { return }
        for k in 0..<48 {
            let p = CGPoint(x: (CGFloat(k) * 0.618034 + 0.43).truncatingRemainder(dividingBy: 1) * size.width,
                            y: (CGFloat(k) * 0.381966 + 0.71).truncatingRemainder(dividingBy: 1) * size.height)
            if places.contains(where: { hypot($0.x - p.x, $0.y - p.y) < d * 0.7 }) { continue }
            fill(dot(p, d * (k % 4 == 0 ? 0.03 : 0.018)), with: .color(Color.white.opacity(k % 3 == 0 ? 0.95 : 0.7)))
        }
    }
}

/// This week's visitor. It looks at home in every world (a pond, a rubber ring or a space bubble, see World.dress) and
/// bobs gently. Tapped, it hops and wiggles while the bird says hello; in Calm mode it just rises a little, slowly.
struct MapVisitor: View {
    @EnvironmentObject var app: AppState
    let visitor: VisitorDef
    let world: Int
    let size: CGFloat
    let calm: Bool
    @State private var lift: CGFloat = 0
    @State private var turn: Double = 0
    @State private var up = false

    var body: some View {
        let dress = World.dress(visitor, world: world)
        Button(action: tap) {
            ZStack {
                // Under the visitor: a shadow, a pond or ripples.
                Canvas { ctx, sz in
                    let s = sz.width
                    switch dress {
                    case World.pond:
                        ctx.fill(Path(ellipseIn: CGRect(x: -s * 0.04, y: s * 0.7, width: s * 1.08, height: s * 0.34)), with: .color(Color(hex: 0x5DB3E3)))
                        ctx.fill(Path(ellipseIn: CGRect(x: s * 0.06, y: s * 0.74, width: s * 0.88, height: s * 0.24)), with: .color(Color(hex: 0x8FD0F2)))
                    case World.swim:
                        for i in 0...1 {
                            let k = CGFloat(i)
                            ctx.stroke(Path(ellipseIn: CGRect(x: s * (0.06 - k * 0.1), y: s * (0.78 - k * 0.03), width: s * (0.88 + k * 0.2), height: s * (0.2 + k * 0.08))),
                                       with: .color(Color.white.opacity(0.8 - Double(i) * 0.3)), lineWidth: s * 0.025)
                        }
                    case World.plain:
                        ctx.fill(Path(ellipseIn: CGRect(x: s * 0.16, y: s * 0.86, width: s * 0.68, height: s * 0.12)), with: .color(Color.black.opacity(0.12)))
                    default: break
                    }
                }
                Art(name: visitor.picture).padding(dress == World.bubble ? size * 0.12 : 0)
                // Over the visitor: a rubber ring or a space bubble.
                Canvas { ctx, sz in
                    let s = sz.width
                    switch dress {
                    case World.ring:
                        let ring = Path(ellipseIn: CGRect(x: s * 0.06, y: s * 0.7, width: s * 0.88, height: s * 0.24))
                        ctx.stroke(ring, with: .color(Color(hex: 0xFF6F61)), lineWidth: s * 0.09)
                        ctx.stroke(ring, with: .color(.white), style: StrokeStyle(lineWidth: s * 0.09, dash: [s * 0.12, s * 0.12]))
                    case World.bubble:
                        ctx.fill(Path(ellipseIn: CGRect(x: 0, y: 0, width: s, height: s)), with: .color(Color.white.opacity(0.15)))
                        ctx.stroke(Path(ellipseIn: CGRect(x: s * 0.015, y: s * 0.015, width: s * 0.97, height: s * 0.97)), with: .color(Color.white.opacity(0.85)), lineWidth: s * 0.03)
                        ctx.fill(Path(ellipseIn: CGRect(x: s * 0.2, y: s * 0.12, width: s * 0.22, height: s * 0.12)), with: .color(Color.white.opacity(0.6)))
                    default: break
                    }
                }
            }
            .frame(width: size, height: size)
            .rotationEffect(.degrees(turn))
            .offset(y: (calm ? 0 : (up ? -0.02 : 0.02)) * size - lift * size)
        }
        .buttonStyle(SquishStyle())
        .accessibilityLabel("Visitor: \(visitor.id)")
        .onAppear {
            guard !calm else { return }
            withAnimation(.easeInOut(duration: 1.4).repeatForever(autoreverses: true)) { up = true }
        }
    }

    private func tap() {
        app.voice.effect(.pop)
        app.voice.speak(visitor.says)
        if calm {
            withAnimation(.easeInOut(duration: 0.5)) { lift = 0.12 }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { withAnimation(.easeInOut(duration: 0.5)) { lift = 0 } }
            return
        }
        withAnimation(.easeOut(duration: 0.22)) { lift = 0.35 }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.22) { withAnimation(.interpolatingSpring(stiffness: 300, damping: 9)) { lift = 0 } }
        withAnimation(.easeInOut(duration: 0.12)) { turn = -12 }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) { withAnimation(.easeInOut(duration: 0.16)) { turn = 12 } }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.28) { withAnimation(.easeInOut(duration: 0.14)) { turn = -8 } }
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.42) { withAnimation(.easeInOut(duration: 0.12)) { turn = 0 } }
    }
}
