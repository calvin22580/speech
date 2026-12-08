import SpeechCore
import SwiftUI

// The "First, then" board (Update Brief 4, 2.9), switched on per child: before a game it shows the game first and then
// the reward ("First: Rocket Builder, Then: sticker"), and the reward screen shows both parts ticked. The reward pictured
// is the real sticker the game will give, or stars once today's stickers are used up, so it is never a surprise.
// Kept in step with the Android FirstThenBoard.kt.

/// Full screen, before the game starts. The game waits underneath until "Let's go!".
struct FirstThenBoard: View {
    @EnvironmentObject var app: AppState
    let gameId: String
    let profile: Profile
    let onGo: () -> Void
    @State private var sticker: String?
    @State private var ready = false

    var body: some View {
        let prize: FirstThen.Prize = sticker != nil ? .sticker : .stars
        let game = Games.names[gameId] ?? "the game"
        GeometryReader { geo in
            let upright = geo.size.height > geo.size.width
            let pic = upright ? min(geo.size.width * 0.42, geo.size.height * 0.2, 190) : min(geo.size.height * 0.36, geo.size.width * 0.22, 190)
            VStack(spacing: upright ? 20 : 12) {
                if ready {
                    FirstThenParts(gameId: gameId, game: game, sticker: sticker, prize: prize, firstDone: false, thenDone: false, pic: pic, stacked: upright)
                }
                BigButton("Let's go!", "sf:play.fill", color: Theme.brand, height: 64) { onGo() }
            }
            .padding(12)
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .background(Theme.cream.ignoresSafeArea())
        .contentShape(Rectangle())
        .onTapGesture {} // the game underneath waits
        .onAppear {
            sticker = FirstThen.nextSticker(app.pack, app.repo.rewards(profile.id), today: app.today())
            ready = true
            app.voice.speak(FirstThen.spoken(game, sticker != nil ? .sticker : .stars))
        }
    }
}

/// The two parts side by side (or one above the other when upright), each with a tick once done.
struct FirstThenParts: View {
    let gameId: String
    let game: String
    let sticker: String?
    let prize: FirstThen.Prize
    let firstDone: Bool
    let thenDone: Bool
    let pic: CGFloat
    let stacked: Bool
    var compact = false

    var body: some View {
        let layout = stacked ? AnyLayout(VStackLayout(spacing: 6)) : AnyLayout(HStackLayout(spacing: compact ? 6 : 14))
        layout {
            FirstThenPart(heading: FirstThen.first, label: game, done: firstDone, pic: pic, compact: compact) {
                Art(name: "game_" + gameId).frame(width: pic, height: pic).clipShape(RoundedRectangle(cornerRadius: pic * 0.18, style: .continuous))
            }
            Image(systemName: stacked ? "arrow.down" : "arrow.right").font(.system(size: compact ? 18 : 34, weight: .heavy)).foregroundColor(Theme.inkSoft)
            FirstThenPart(heading: FirstThen.then, label: FirstThen.name(prize), done: thenDone, pic: pic, compact: compact) {
                if let sticker { StickerView(ref: sticker, size: pic) } else { Star(size: pic) }
            }
        }
    }
}

private struct FirstThenPart<Picture: View>: View {
    let heading: String
    let label: String
    let done: Bool
    let pic: CGFloat
    let compact: Bool
    @ViewBuilder let picture: () -> Picture

    var body: some View {
        VStack(spacing: compact ? 2 : 6) {
            Text(heading).font(.brand(compact ? 14 : 24, .black)).foregroundColor(Theme.ink)
            picture()
                .overlay(alignment: .topTrailing) {
                    if done { FirstThenTick(size: compact ? 24 : 40).offset(x: compact ? 6 : 10, y: compact ? -6 : -10) }
                }
            if !compact {
                Text(label).font(.brand(19, .bold)).foregroundColor(Theme.inkSoft).multilineTextAlignment(.center).lineLimit(2).frame(maxWidth: pic + 24)
            }
        }
        .padding(.horizontal, compact ? 8 : 16).padding(.vertical, compact ? 4 : 10)
        .card(radius: compact ? 16 : 26)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(heading): \(label)" + (done ? ", done" : ""))
    }
}

private struct FirstThenTick: View {
    let size: CGFloat
    var body: some View {
        Image(systemName: "checkmark").font(.system(size: size * 0.5, weight: .black)).foregroundColor(.white)
            .frame(width: size, height: size)
            .background(Circle().fill(Theme.brand))
            .overlay(Circle().stroke(Color.white, lineWidth: size * 0.075))
    }
}

/// On the reward screen: a small board in the corner with both parts ticked.
struct FirstThenDone: View {
    let gameId: String
    let sticker: String?
    let thenDone: Bool
    var body: some View {
        FirstThenParts(gameId: gameId, game: Games.names[gameId] ?? "the game", sticker: sticker, prize: FirstThen.got(sticker),
                       firstDone: true, thenDone: thenDone, pic: 44, stacked: false, compact: true)
            .padding(6).panel(radius: 18)
    }
}
