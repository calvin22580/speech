import SwiftUI
import SpeechCore

// Something that grows (Update Brief 4, 2.5). The garden is the last stop on the map's road. A new plant grows for every
// 50 words and the garden friend gets bigger and gains things to wear. Nothing here ever shrinks, wilts or looks sad.
// Mirrors GardenScreen.kt.

/// What the map needs to draw the garden's place: whose friend it is and how far the garden has grown.
struct GardenLook: Equatable {
    let friend: String
    let level: Int
}

/// The garden friend at `size`, wearing what the garden has brought it. It bobs gently unless `calm`.
struct GardenFriend: View {
    let friend: String
    let level: Int
    let size: CGFloat
    var calm = false
    @State private var up = false

    var body: some View {
        ZStack(alignment: .topLeading) {
            Art(name: "garden_" + friend).frame(width: size, height: size)
            ForEach(Garden.wearing(level), id: \.self) { item in
                let spot = AvatarFit.spot(avatarId: friend, item: item)
                Art(name: "item_" + item).frame(width: size * spot.width, height: size * spot.width)
                    .rotationEffect(.degrees(spot.tilt))
                    .position(x: size * spot.x, y: size * spot.y)
            }
        }
        .frame(width: size, height: size)
        .offset(y: calm ? 0 : (up ? -size * 0.015 : size * 0.015))
        .onAppear {
            guard !calm else { return }
            withAnimation(.easeInOut(duration: 1.2).repeatForever(autoreverses: true)) { up = true }
        }
        .accessibilityHidden(true)
    }
}

/// One plant in the bed. A plant that has just grown pops up from the ground, unless calm mode is on.
private struct GardenPlant: View {
    let name: String
    let grows: Bool
    let delay: Double
    @State private var shown = false

    var body: some View {
        Art(name: name).frame(width: 64, height: 64)
            .scaleEffect(grows && !shown ? 0.01 : 1, anchor: .bottom)
            .padding(4)
            .onAppear {
                guard grows else { return }
                withAnimation(.spring(response: 0.5, dampingFraction: 0.45).delay(delay)) { shown = true }
            }
    }
}

struct GardenScreen: View {
    @EnvironmentObject var app: AppState
    let profileId: String
    @State private var level = 0
    @State private var fresh = 0
    @State private var ready = false

    var body: some View {
        if let profile = app.repo.profile(profileId) {
            garden(profile)
        } else {
            Color.clear.onAppear { app.home() }
        }
    }

    @ViewBuilder private func garden(_ profile: Profile) -> some View {
        let calm = app.calm(profile)
        let friend = Garden.friend(profile.avatarId)
        ZStack {
            WorldBackground(world: 0, dim: 0.12)
            if ready {
                Upright { upright in
                    let arrange = upright ? AnyLayout(VStackLayout(spacing: 10)) : AnyLayout(HStackLayout(spacing: 12))
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 12) {
                            RoundButton(symbol: "house.fill", label: "Back to the map", size: 64) { app.back() }
                            Text(Garden.name).font(.brand(26, .black)).foregroundColor(Theme.ink)
                        }
                        arrange {
                            friendPart(friend, calm: calm)
                                .frame(maxWidth: upright ? .infinity : nil, maxHeight: upright ? nil : .infinity)
                                .frame(width: upright ? nil : 260)
                                .frame(height: upright ? 230 : nil)
                            bed(calm: calm)
                        }
                    }
                    .padding(12)
                }
            }
        }
        .onAppear {
            level = app.gardenLevel(profileId)
            fresh = Garden.newSince(app.repo.setting(Garden.seenKey(profileId)).flatMap { Int($0) }, level)
            ready = true
            app.applyVolumes(profile)
            app.repo.setSetting(Garden.seenKey(profileId), String(level))
            app.voice.speak(level == 0 ? Garden.empty : fresh > 0 ? Garden.grown : Garden.look)
        }
    }

    private func friendPart(_ friend: String, calm: Bool) -> some View {
        GeometryReader { g in
            let most = max(60, min(g.size.width, g.size.height - 40))
            VStack(spacing: 6) {
                ZStack(alignment: .bottom) {
                    Color.clear
                    GardenFriend(friend: friend, level: level, size: most * Garden.scale(level), calm: calm)
                }
                .frame(width: most, height: most)
                Text(level == 1 ? "1 plant" : "\(level) plants").font(.brand(20, .bold)).foregroundColor(Theme.ink)
            }
            .frame(width: g.size.width, height: g.size.height)
        }
        .padding(12)
        .panel()
    }

    private func bed(calm: Bool) -> some View {
        ZStack {
            RoundedRectangle(cornerRadius: 28).fill(Color(hex: 0x9BD67E).opacity(0.92))
            if level == 0 {
                VStack(spacing: 8) {
                    Art(name: Garden.seed).frame(width: 96, height: 96)
                    Text(Garden.empty).font(.brand(20, .bold)).foregroundColor(Theme.ink).multilineTextAlignment(.center)
                        .padding(.horizontal, 16).padding(.vertical, 6).background(Capsule().fill(Color.white.opacity(0.9)))
                }
                .padding(12)
            } else {
                // Newest first, so the plants that have just grown are in view.
                let plants = Array(Garden.plantList(level).enumerated().reversed())
                ScrollView {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 72), spacing: 0)], spacing: 0) {
                        ForEach(plants, id: \.offset) { i, name in
                            GardenPlant(name: name, grows: !calm && i >= level - fresh, delay: 0.35 + Double(min(level - 1 - i, 8)) * 0.16)
                        }
                    }
                    .padding(10)
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("Your garden: \(level) plants")
            }
        }
    }
}
