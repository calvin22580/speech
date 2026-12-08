import SwiftUI
import SpeechCore

// Listen first (Update Brief 4, 2.8): before a talking game, for a target with "Listen first" on, the bird says 10 to 15
// words with the sound while their pictures float slowly past. The child just listens: nothing is scored, recorded or
// rewarded, and there is nothing to tap. A grown-up can skip it. Mirrors ListenFirstScreen.kt.

private let introMs: Int64 = 2200
private let outroMs: Int64 = 1800

/// Full screen, before the game starts. The game waits underneath until the words are done or skipped.
struct ListenFirstOverlay: View {
    @EnvironmentObject var app: AppState
    let words: [PackItem]
    let calm: Bool
    let onDone: () -> Void
    /// Which word is being said: -1 before the first, words.count once they are all said.
    @State private var index = -1
    @State private var start = Date()
    @State private var task: Task<Void, Never>?

    var body: some View {
        GeometryReader { geo in
            let upright = geo.size.height > geo.size.width
            let pic = upright ? min(geo.size.width * 0.5, geo.size.height * 0.3, 240) : min(geo.size.height * 0.42, geo.size.width * 0.26, 240)
            ZStack {
                // The pictures: in Calm mode only the word being said, still; otherwise a slow parade from right to left,
                // each reaching the middle as it is said.
                TimelineView(.animation(minimumInterval: nil, paused: calm)) { tl in
                    let clock = calm ? 0 : tl.date.timeIntervalSince(start) * 1000 / Double(ListenFirst.wordMs) - Double(introMs) / Double(ListenFirst.wordMs)
                    parade(clock: clock, pic: pic, width: geo.size.width)
                        .frame(width: geo.size.width, height: geo.size.height)
                }
                .accessibilityHidden(true)
                VStack(spacing: 2) {
                    Text("Listen first").font(.brand(30, .black)).foregroundColor(Theme.ink)
                    Text("Just listen").font(.brand(18, .bold)).foregroundColor(Theme.inkSoft)
                    Spacer()
                }
                .padding(.top, 14)
                VStack {
                    HStack {
                        Spacer()
                        Button("Skip (grown-ups)") { skip() }.buttonStyle(.bordered).font(.scaled(16)).frame(minHeight: 48)
                    }
                    Spacer()
                    HStack {
                        Pip(pose: .listen, size: upright ? 96 : 110, calm: calm)
                        Spacer()
                    }
                }
                .padding(12)
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .background(Theme.cream.ignoresSafeArea())
        .contentShape(Rectangle())
        .onTapGesture {} // the game underneath waits
        .onAppear(perform: begin)
        .onDisappear { task?.cancel() }
    }

    private func parade(clock: Double, pic: CGFloat, width: CGFloat) -> some View {
        let gap = pic * 1.35
        return ZStack {
            ForEach(Array(words.enumerated()), id: \.offset) { i, item in
                let ahead = Double(i) - clock
                let seen = calm ? i == index : abs(CGFloat(ahead)) * gap < width / 2 + pic
                if seen {
                    VStack(spacing: 8) {
                        PictureCard(ref: item.image, size: pic)
                        Text(item.text).font(.brand(26, .black)).foregroundColor(Theme.ink)
                    }
                    .scaleEffect(i == index ? 1 : 0.78)
                    .opacity(i == index ? 1 : 0.7)
                    .animation(.easeInOut(duration: calm ? 0.6 : 0.4), value: index)
                    .offset(x: calm ? 0 : gap * CGFloat(ahead), y: (calm ? 0 : 8 * CGFloat(sin((clock + Double(i)) * 1.6))) - pic * 0.08)
                }
            }
        }
    }

    private func begin() {
        guard task == nil else { return }
        start = Date()
        task = Task { @MainActor in
            app.voice.speak(ListenFirst.intro)
            try? await Task.sleep(nanoseconds: UInt64(introMs) * 1_000_000)
            for i in words.indices {
                if Task.isCancelled { return }
                index = i
                app.voice.speak(words[i].text)
                try? await Task.sleep(nanoseconds: UInt64(ListenFirst.wordMs) * 1_000_000)
            }
            if Task.isCancelled { return }
            index = words.count
            app.voice.speak(ListenFirst.outro)
            try? await Task.sleep(nanoseconds: UInt64(outroMs) * 1_000_000)
            if !Task.isCancelled { onDone() }
        }
    }

    private func skip() {
        task?.cancel()
        app.voice.stop()
        onDone()
    }
}
