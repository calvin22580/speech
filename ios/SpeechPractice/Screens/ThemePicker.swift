import SwiftUI
import SpeechCore

/// The theme picker on the child's profile page (Update Brief 4, 2.6), behind the grown-up gate. Big picture tiles, so a
/// child can choose with the grown-up. Saved at once; changing it never touches progress, stickers or what is worn.
/// Mirrors ThemePicker.kt.
struct ThemePicker: View {
    @EnvironmentObject var app: AppState
    let profile: Profile

    var body: some View {
        let themes = Themes.all(app.pack)
        if !themes.isEmpty {
            SectionTitle("Favourite theme")
            HelpText(trf("{name} can choose with you. The theme adds its own dress-up items and pictures on the map, and words that fit the theme come up first in games. It never adds words outside the sounds you chose.", ("name", profile.nickname)))
            Flow(spacing: 8) {
                ThemeTile(name: "None", picture: nil, chosen: profile.theme == nil) { pick(nil) }
                ForEach(themes, id: \.id) { t in
                    ThemeTile(name: t.name, picture: Themes.picture(t), chosen: profile.theme == t.id) { pick(t.id) }
                }
            }
        }
    }

    private func pick(_ id: String?) {
        guard id != profile.theme else { return }
        var p = profile
        p.theme = id
        app.repo.saveProfile(p)
        app.changed()
    }
}

private struct ThemeTile: View {
    let name: String
    let picture: String?
    let chosen: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                ZStack {
                    if let picture { Art(name: picture) } else {
                        Image(systemName: "xmark").font(.system(size: 26, weight: .bold)).foregroundColor(Palette.muted)
                    }
                }
                .frame(width: 64, height: 64)
                Text(name).font(.scaled(15, weight: chosen ? .bold : .medium)).foregroundColor(Palette.ink).lineLimit(1).minimumScaleFactor(0.8)
            }
            .padding(.vertical, 8)
            .frame(width: 96)
            .background(RoundedRectangle(cornerRadius: 20).fill(chosen ? Palette.accent.opacity(0.25) : Color.white))
            .overlay(RoundedRectangle(cornerRadius: 20).stroke(chosen ? Palette.primary : Theme.line, lineWidth: chosen ? 4 : 1))
            .contentShape(RoundedRectangle(cornerRadius: 20))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(name)
        .accessibilityAddTraits(chosen ? .isSelected : [])
    }
}
