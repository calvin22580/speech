import SpeechCore
import SwiftUI

/// The looks a child can give their map. The first is the everyday one; 1 to 4 come after every vehicle is collected,
/// and 5 to 7 are earned along the way at 500, 900 and 1300 words.
enum MapStyle {
    static let names = ["Meadow", "Beach", "Snow", "Sunset", "Night", "Autumn", "Candy", "Lavender"]
    static let ground = [Color(hex: 0x86D072), Color(hex: 0xF4DC96), Color(hex: 0xECF5FB), Color(hex: 0xF7B07A), Color(hex: 0x3B3F7A),
                         Color(hex: 0xE9A15A), Color(hex: 0xF7B8D2), Color(hex: 0xC7B3E8)]
    static let road = [Color(hex: 0xE9D9B0), Color(hex: 0xC9B38A), Color(hex: 0xB9C7D4), Color(hex: 0x9A6A55), Color(hex: 0x6F74B8),
                       Color(hex: 0xF6DDB0), Color(hex: 0xFFF1F6), Color(hex: 0xEFE6FA)]
    static let tree = [Color(hex: 0x3F9A4B), Color(hex: 0x4FA36B), Color(hex: 0x6FA9A0), Color(hex: 0x8A5A3C), Color(hex: 0x23265A),
                       Color(hex: 0xB5522B), Color(hex: 0xE0559A), Color(hex: 0x7A5BB5)]
    /// The newer looks also wash the sky behind the land and scatter little things over it: leaves, sprinkles, flowers.
    static let sky: [Color?] = [nil, nil, nil, nil, nil, Color(hex: 0xFBE3C4), Color(hex: 0xFFE3EF), Color(hex: 0xEDE3FA)]
    static let sprinkle: [Color?] = [nil, nil, nil, nil, nil, Color(hex: 0xD9682B), Color(hex: 0x5FC4E0), Color(hex: 0x9B7BD6)]
    /// Every look in the order it is earned, for the garage.
    static var byWords: [Int] { names.indices.sorted { VehicleRules.wordsForLook($0) < VehicleRules.wordsForLook($1) } }
    static func lightText(_ look: Int) -> Bool { look == 4 }
}

/// How far round the colour wheel each paint turns a vehicle. Paint 0 is the vehicle's own colours.
func paintTurn(_ paint: Int) -> Angle { .degrees(Double(paint) * 55) }

/// The child's friend on the map: on foot, or riding the vehicle they chose.
struct VehicleRider: View {
    let avatar: Avatar
    let item: String?
    let vehicle: String?
    let paint: Int
    let size: CGFloat
    var left = false

    var body: some View {
        if let v = vehicle {
            // The pictures face right, apart from the helicopter.
            let flip = left != (v == "v_helicopter")
            // The friend sits where the driver would: at the window, on the saddle, or standing on the board.
            let seat = VehicleSeats.seat(v)
            let x = flip ? 1 - seat.x : seat.x
            ZStack(alignment: .topLeading) {
                Art(name: v).hueRotation(paintTurn(paint)).scaleEffect(x: flip ? -1 : 1, y: 1)
                    .frame(width: size, height: size).offset(y: size * 0.3)
                    .shadow(color: Theme.shadow, radius: 4, y: 3)
                AvatarBubble(avatar: avatar, size: size * seat.size, item: item)
                    .position(x: size * x, y: size * (0.3 + seat.y))
            }
            .frame(width: size, height: size * 1.3, alignment: .topLeading)
        } else {
            AvatarBubble(avatar: avatar, size: size * 0.62, item: item)
        }
    }
}

/// Where the child sees every vehicle they have earned, picks the one to ride, and later paints it and changes the map.
struct GarageView: View {
    @EnvironmentObject var app: AppState
    let profile: Profile
    let done: () -> Void

    var body: some View {
        let _ = app.version
        let words = app.totalWords(profile.id)
        let open = VehicleRules.unlocked(words)
        let chosen = app.vehicle(profile.id)
        let paint = app.paint(profile.id), style = app.mapStyle(profile.id)
        let paints = VehicleRules.paintsUnlocked(words), looks = VehicleRules.mapLooks(words)
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Image(systemName: "car.fill").font(.system(size: 26, weight: .heavy)).foregroundColor(Theme.sky)
                Text("My garage").font(.brand(30, .black)).foregroundColor(Theme.ink)
                Spacer()
                Button { done() } label: { Text("Done").font(.brand(18, .black)).foregroundColor(.white).padding(.horizontal, 22).frame(minHeight: 48) }
                    .buttonStyle(ChunkyButtonStyle(color: Theme.brand, dark: Theme.brandDark, radius: 18, depth: 4))
            }
            Text(nextLine(words, open)).font(.brand(17, .bold)).foregroundColor(Theme.inkSoft)
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 104), spacing: 12)], spacing: 12) {
                        tile(name: "Walk", on: chosen == nil, locked: false, label: nil) {
                            AvatarBubble(avatar: app.avatar(profile.avatarId), size: 58, item: nil)
                        } pick: { app.setVehicle(profile.id, nil) }
                        ForEach(Array(VehicleRules.ids.enumerated()), id: \.element) { i, v in
                            let locked = i >= open
                            tile(name: VehicleRules.names[i], on: chosen == v, locked: locked,
                                 label: locked ? "\((i + 1) * VehicleRules.wordsEach) words" : nil) {
                                Art(name: v).hueRotation(paintTurn(locked ? 0 : paint)).saturation(locked ? 0 : 1).opacity(locked ? 0.45 : 1)
                            } pick: { app.setVehicle(profile.id, v) }
                        }
                    }
                    if paints > 0 {
                        Text("Paint").font(.brand(20, .black)).foregroundColor(Theme.ink)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 10) {
                                ForEach(0...paints, id: \.self) { p in
                                    Button { app.voice.effect(.tap); app.setPaint(profile.id, p) } label: {
                                        Art(name: chosen ?? VehicleRules.ids[VehicleRules.ids.count - 1]).hueRotation(paintTurn(p))
                                            .frame(width: 64, height: 64).padding(6)
                                            .background(RoundedRectangle(cornerRadius: 18).fill(Color.white))
                                            .overlay(RoundedRectangle(cornerRadius: 18).stroke(p == paint ? Theme.sun : Theme.line, lineWidth: p == paint ? 5 : 2))
                                    }
                                    .buttonStyle(SquishStyle())
                                    .accessibilityLabel(p == 0 ? "First colours" : "Paint \(p)")
                                }
                            }
                            .padding(4)
                        }
                    }
                    // Map looks: the ones earned to choose from, and the ones still to come, greyed with the words they need.
                    Text("Map").font(.brand(20, .black)).foregroundColor(Theme.ink)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(alignment: .top, spacing: 10) {
                            ForEach(MapStyle.byWords, id: \.self) { s in
                                let locked = !looks.contains(s)
                                VStack(spacing: 2) {
                                    Button { app.voice.effect(.tap); app.setMapStyle(profile.id, s) } label: {
                                        ZStack {
                                            (MapStyle.sky[s] ?? MapStyle.ground[s])
                                            if MapStyle.sky[s] != nil {
                                                VStack { Spacer(); MapStyle.ground[s].frame(height: 26) }
                                            }
                                            Text(MapStyle.names[s]).font(.brand(15, .black)).foregroundColor(MapStyle.lightText(s) ? .white : Theme.ink)
                                            if locked {
                                                VStack { HStack { Spacer()
                                                    Image(systemName: "lock.fill").font(.system(size: 11, weight: .heavy)).foregroundColor(.white)
                                                        .padding(5).background(Circle().fill(Theme.inkSoft))
                                                }; Spacer() }.padding(4)
                                            }
                                        }
                                        .frame(width: 96, height: 60)
                                        .clipShape(RoundedRectangle(cornerRadius: 18))
                                        .overlay(RoundedRectangle(cornerRadius: 18).stroke(s == style ? Theme.sun : Theme.line, lineWidth: s == style ? 5 : 2))
                                        .opacity(locked ? 0.5 : 1)
                                    }
                                    .buttonStyle(SquishStyle())
                                    .disabled(locked)
                                    .accessibilityLabel(locked ? "\(MapStyle.names[s]) map, locked" : "\(MapStyle.names[s]) map")
                                    if locked {
                                        Text("\(VehicleRules.wordsForLook(s)) words").font(.brand(12, .bold)).foregroundColor(Theme.inkSoft)
                                    }
                                }
                            }
                        }
                        .padding(4)
                    }
                }
                .padding(.bottom, 12)
            }
        }
        .padding(18)
        .background(Theme.cream.ignoresSafeArea())
    }

    private func nextLine(_ words: Int, _ open: Int) -> String {
        guard let n = VehicleRules.wordsToNext(words) else { return "You have collected everything. Wow!" }
        // The next reward may be a vehicle or a new map look (at 500, 900 and 1300 words).
        let what = VehicleRules.lookWords.contains(words + n) ? "a new map look"
            : open < VehicleRules.ids.count ? "your " + VehicleRules.names[open].lowercased() : "your next surprise"
        return "You have said \(words) words. \(n) more until \(what)."
    }

    private func tile<V: View>(name: String, on: Bool, locked: Bool, label: String?, @ViewBuilder art: () -> V, pick: @escaping () -> Void) -> some View {
        Button { app.voice.effect(.tap); pick() } label: {
            VStack(spacing: 4) {
                ZStack(alignment: .topTrailing) {
                    art().frame(width: 72, height: 72)
                    if locked {
                        Image(systemName: "lock.fill").font(.system(size: 13, weight: .heavy)).foregroundColor(.white)
                            .padding(6).background(Circle().fill(Theme.inkSoft))
                    }
                }
                Text(name).font(.brand(14, .black)).foregroundColor(Theme.ink).lineLimit(1).minimumScaleFactor(0.6)
                if let label { Text(label).font(.brand(12, .bold)).foregroundColor(Theme.inkSoft).lineLimit(1).minimumScaleFactor(0.6) }
            }
            .padding(8).frame(maxWidth: .infinity, minHeight: 124)
            .background(RoundedRectangle(cornerRadius: 22, style: .continuous).fill(Color.white))
            .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).stroke(on ? Theme.sun : Theme.line, lineWidth: on ? 5 : 2))
        }
        .buttonStyle(SquishStyle())
        .disabled(locked)
        .accessibilityLabel(locked ? "\(name), locked" : name)
    }
}

/// Shown on the map when the child has earned a vehicle they have not seen yet.
struct NewVehicleCard: View {
    let vehicle: Int
    let calm: Bool
    let done: () -> Void
    @State private var big = false

    var body: some View {
        // Smaller on a phone held sideways, so the whole card fits.
        let side: CGFloat = UIScreen.main.bounds.height < 480 ? 96 : 170
        ZStack {
            Color.black.opacity(0.35).ignoresSafeArea()
            VStack(spacing: 10) {
                Text("A new vehicle!").font(.brand(30, .black)).foregroundColor(Theme.ink)
                Art(name: VehicleRules.ids[vehicle]).frame(width: side, height: side)
                    .scaleEffect(big || calm ? 1 : 0.4)
                Text(VehicleRules.names[vehicle]).font(.brand(24, .black)).foregroundColor(Theme.sky)
                Button { done() } label: { Text("Let's go!").font(.brand(22, .black)).foregroundColor(Theme.ink).padding(.horizontal, 34).frame(minHeight: 60) }
                    .buttonStyle(ChunkyButtonStyle())
            }
            .padding(26).card(radius: 34).padding(24)
        }
        .onAppear { withAnimation(.spring(response: 0.5, dampingFraction: 0.55)) { big = true } }
    }
}

/// Shown on the map when the child has earned a new map look (at 500, 900 and 1300 words).
struct NewMapLookCard: View {
    let look: Int
    let calm: Bool
    let done: () -> Void
    @State private var big = false

    var body: some View {
        let short = UIScreen.main.bounds.height < 480
        ZStack {
            Color.black.opacity(0.35).ignoresSafeArea()
            VStack(spacing: 10) {
                Text("A new map!").font(.brand(30, .black)).foregroundColor(Theme.ink)
                MapLookPicture(look: look).frame(width: short ? 150 : 220, height: short ? 84 : 124)
                    .scaleEffect(big || calm ? 1 : 0.4)
                Text(MapStyle.names[look]).font(.brand(24, .black)).foregroundColor(Theme.sky)
                Button { done() } label: { Text("Let's see!").font(.brand(22, .black)).foregroundColor(Theme.ink).padding(.horizontal, 34).frame(minHeight: 60) }
                    .buttonStyle(ChunkyButtonStyle())
            }
            .padding(26).card(radius: 34).padding(24)
        }
        .onAppear { withAnimation(.spring(response: 0.5, dampingFraction: 0.55)) { big = true } }
    }
}

/// A little picture of a map look: its sky, a hill, the road and a tree, with leaves, sprinkles or flowers on the newer ones.
struct MapLookPicture: View {
    let look: Int

    var body: some View {
        Canvas { ctx, size in
            let w = size.width, h = size.height
            ctx.fill(Path(CGRect(origin: .zero, size: size)), with: .color(MapStyle.sky[look] ?? Color(hex: 0xBFE6FF)))
            ctx.fill(Path(ellipseIn: CGRect(x: -w * 0.2, y: h * 0.45, width: w * 1.4, height: h)), with: .color(MapStyle.ground[look]))
            var road = Path()
            road.move(to: CGPoint(x: 0, y: h * 0.9))
            road.addCurve(to: CGPoint(x: w, y: h * 0.7), control1: CGPoint(x: w * 0.3, y: h * 0.6), control2: CGPoint(x: w * 0.6, y: h))
            ctx.stroke(road, with: .color(MapStyle.road[look]), style: StrokeStyle(lineWidth: h * 0.1, lineCap: .round))
            ctx.fill(Path(CGRect(x: w * 0.74, y: h * 0.42, width: w * 0.03, height: h * 0.16)), with: .color(Color(hex: 0x8A5A3C)))
            let r = h * 0.12
            ctx.fill(Path(ellipseIn: CGRect(x: w * 0.755 - r, y: h * 0.4 - r, width: r * 2, height: r * 2)), with: .color(MapStyle.tree[look]))
            if let c = MapStyle.sprinkle[look] {
                let d = h * 0.025
                for k in 0..<14 {
                    let x = (Double(k) * 0.618 + 0.1).truncatingRemainder(dividingBy: 1) * w
                    let y = (Double(k) * 0.382 + 0.05).truncatingRemainder(dividingBy: 0.6) * h
                    ctx.fill(Path(ellipseIn: CGRect(x: x - d, y: y - d, width: d * 2, height: d * 2)), with: .color(c))
                }
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
        .accessibilityLabel("\(MapStyle.names[look]) map")
    }
}
