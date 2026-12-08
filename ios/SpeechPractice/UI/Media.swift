import SwiftUI
import UIKit

/// Pictures and recordings shipped in the app bundle under `media/` (copied from content/assets at build time).
/// A picture is named either "img:<file>" (word pictures, set by the content build) or by the emoji it replaces
/// (avatars, stickers, wearable items: art.json maps emoji to a file). Anything else is drawn as the text itself.
///
/// Pictures are kept decoded, so a picture is unpacked once rather than every time it is drawn, and a board that is dealt
/// all at once (Pairs, Treasure Dig, Hide and Seek) is decoded in the background as soon as it is drawn.
final class Media {
    static let shared = Media()
    private let root: URL?
    private let art: [String: String]
    private let cache = NSCache<NSString, UIImage>()
    private let loader = DispatchQueue(label: "pictures", qos: .userInitiated)

    private init() {
        root = Bundle.main.resourceURL?.appendingPathComponent("media")
        if let url = root?.appendingPathComponent("art.json"), let data = try? Data(contentsOf: url),
           let map = try? JSONDecoder().decode([String: String].self, from: data) {
            art = map
        } else {
            art = [:]
        }
        cache.totalCostLimit = 96 * 1024 * 1024 // about 90 decoded word pictures
    }

    func url(_ folder: String, _ file: String) -> URL? {
        guard let u = root?.appendingPathComponent(folder).appendingPathComponent(file), FileManager.default.fileExists(atPath: u.path) else { return nil }
        return u
    }

    /// The file name (without extension) for a picture reference, or nil if it should be drawn as text.
    func assetName(_ ref: String) -> String? {
        if ref.hasPrefix("img:") { return String(ref.dropFirst(4)) }
        return art[ref]
    }

    func image(named name: String) -> UIImage? {
        if let hit = cache.object(forKey: name as NSString) { return hit }
        guard let u = url("images", name + ".webp"), let file = UIImage(contentsOfFile: u.path) else { return nil }
        let img = file.preparingForDisplay() ?? file
        cache.setObject(img, forKey: name as NSString, cost: Media.bytes(img))
        return img
    }

    func image(ref: String) -> UIImage? { assetName(ref).flatMap(image(named:)) }

    /// The picture file itself (WebP), for a printed page such as the homework card.
    func imageData(named name: String) -> Data? { url("images", name + ".webp").flatMap { try? Data(contentsOf: $0) } }

    /// Decodes these pictures in the background so they are ready before they are drawn.
    func preload(_ refs: [String]) {
        let names = refs.compactMap(assetName).filter { cache.object(forKey: $0 as NSString) == nil }
        guard !names.isEmpty else { return }
        loader.async { for n in names { _ = self.image(named: n) } }
    }

    private static func bytes(_ img: UIImage) -> Int {
        Int(img.size.width * img.scale) * Int(img.size.height * img.scale) * 4
    }
}

/// Draws a picture reference at a square size: the illustration when there is one, otherwise the emoji or text.
struct Picture: View {
    let ref: String
    let size: CGFloat
    init(_ ref: String, size: CGFloat) { self.ref = ref; self.size = size }
    var body: some View {
        if let img = Media.shared.image(ref: ref) {
            Image(uiImage: img).resizable().interpolation(.high).scaledToFit().frame(width: size, height: size)
        } else {
            Text(ref.hasPrefix("img:") ? "" : ref).font(.system(size: size * 0.72)).minimumScaleFactor(0.3).lineLimit(1).frame(width: size, height: size)
        }
    }
}

/// A named illustration from the bundle (game art, mascot, backgrounds). Draws nothing if it is missing.
struct Art: View {
    let name: String
    var body: some View {
        if let img = Media.shared.image(named: name) {
            // Decoration: VoiceOver skips it. A button with a picture carries its own name.
            Image(uiImage: img).resizable().interpolation(.high).scaledToFit().accessibilityHidden(true)
        } else {
            Color.clear
        }
    }
}

/// A word picture on its white card, the way children see every practice word.
struct PictureCard: View {
    let ref: String
    let size: CGFloat
    var body: some View {
        Picture(ref, size: size * 0.86)
            .frame(width: size, height: size)
            .background(RoundedRectangle(cornerRadius: size * 0.2, style: .continuous).fill(Color.white))
            .overlay(RoundedRectangle(cornerRadius: size * 0.2, style: .continuous).stroke(Theme.line, lineWidth: 1))
            .shadow(color: Theme.shadow, radius: size * 0.05, y: size * 0.03)
    }
}

/// A sticker with a white die-cut edge.
struct StickerView: View {
    let ref: String
    let size: CGFloat
    var body: some View {
        if Media.shared.assetName(ref) != nil {
            Picture(ref, size: size * 0.82)
                .frame(width: size, height: size)
                .background(Circle().fill(Color.white))
                .clipShape(Circle())
                .overlay(Circle().stroke(Color.white, lineWidth: size * 0.06))
                .shadow(color: Theme.shadow, radius: 3, y: 2)
        } else {
            Picture(ref, size: size)
        }
    }
}
