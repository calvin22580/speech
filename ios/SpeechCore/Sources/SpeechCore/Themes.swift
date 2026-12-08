import Foundation

/// Favourite themes (Update Brief 4, 2.6). A grown-up picks one on the child's profile page (dinosaurs, football,
/// unicorns, vehicles, animals or space). The theme:
/// - offers that theme's dress-up items, first in the row, alongside the everyday ones;
/// - shows the theme's pictures on the map;
/// - puts words that fit the theme first when a game draws words. It only changes the order: the words still come from
///   the child's own sounds, positions and left-out sounds, so a theme never adds a word those would not allow.
/// Mirrors Themes.kt.
public enum Themes {
    /// The themes in the brief, in the order the picker shows them.
    public static let ids = ["dinosaurs", "football", "unicorns", "vehicles", "animals", "space"]

    /// The pack's themes in picker order.
    public static func all(_ pack: ContentPack) -> [ThemeDef] {
        pack.themes.enumerated().sorted { a, b in
            let i = ids.firstIndex(of: a.element.id) ?? ids.count, j = ids.firstIndex(of: b.element.id) ?? ids.count
            return i != j ? i < j : a.offset < b.offset
        }.map(\.element)
    }

    public static func byId(_ pack: ContentPack, _ id: String?) -> ThemeDef? {
        guard let id else { return nil }
        return pack.themes.first { $0.id == id }
    }

    /// The theme's name for grown-ups, or "None".
    public static func name(_ pack: ContentPack, _ id: String?) -> String { byId(pack, id)?.name ?? "None" }

    /// The picker picture: the theme's first decoration.
    public static func picture(_ theme: ThemeDef) -> String? { theme.decorations.first }

    /// Ids of the pack's words that fit the theme. Used only to order words, never to add them.
    public static func itemIds(_ pack: ContentPack, _ id: String?) -> Set<String> {
        guard let t = byId(pack, id) else { return [] }
        return Set(pack.items.filter { t.match.matches($0) }.map(\.id))
    }

    /// Pictures for the map, or none without a theme.
    public static func decorations(_ pack: ContentPack, _ id: String?) -> [String] { byId(pack, id)?.decorations ?? [] }

    /// The dress-up row: the item being worn if it belongs to another theme (so it can still be seen and taken off),
    /// then this theme's unlocked items, then the everyday ones. Items of other themes are not offered.
    public static func dressUp(_ pack: ContentPack, stars: Int, theme: String?, wearing: String?) -> [AvatarItem] {
        let open = pack.avatarItems.filter { stars >= $0.stars }
        let mine = theme == nil ? [] : open.filter { $0.theme == theme }
        let everyday = open.filter { $0.theme == nil }
        let worn = open.filter { $0.emoji == wearing && !mine.contains($0) && !everyday.contains($0) }
        return worn + mine + everyday
    }

    /// Orders a deck so the theme's words come first; each part keeps its own shuffle.
    public static func favouritesFirst<T>(_ items: [T], _ isFavourite: (T) -> Bool) -> [T] {
        items.filter(isFavourite) + items.filter { !isFavourite($0) }
    }
}

/// Where scenery goes on the map (the favourite theme's pictures now; later seasonal pictures and visitors): spots on the
/// land clear of the game places and of the road between them. All numbers are in the map's own units (points).
/// Mirrors MapDecor in Themes.kt.
public enum MapDecor {
    /// Up to `count` spots on land `w` x `h` for pictures `size` across. `places` are the game places in road order and
    /// `d` is a place's size. Spots keep `size` clear of the land's edge, away from each place, off the road and apart
    /// from each other. The same map always gives the same spots.
    public static func spots(w: Double, h: Double, places: [(Double, Double)], d: Double, size: Double, count: Int) -> [(Double, Double)] {
        if count <= 0 || w <= size || h <= size { return [] }
        // The road: in from the left edge, through every place in turn, out to the right edge.
        var road: [(Double, Double)] = []
        if let f = places.first { road.append((0, f.1)) }
        road += places
        if let l = places.last { road.append((w, l.1)) }
        var out: [(Double, Double)] = []
        let half = size / 2
        for k in 0..<400 {
            // Float arithmetic, as on Android, so both apps pick the same spots.
            let fx = Double((Float(k) * Float(0.618034) + Float(0.11)).truncatingRemainder(dividingBy: 1))
            let fy = Double((Float(k) * Float(0.381966) + Float(0.37)).truncatingRemainder(dividingBy: 1))
            let x = half + fx * (w - size)
            let y = half + fy * (h - size)
            if places.contains(where: { hypot($0.0 - x, $0.1 - y) < d * 0.62 + half }) { continue }
            if road.count > 1, (0..<(road.count - 1)).contains(where: { toSegment(x, y, road[$0], road[$0 + 1]) < d * 0.22 + half }) { continue }
            if out.contains(where: { hypot($0.0 - x, $0.1 - y) < size * 1.6 }) { continue }
            out.append((x, y))
            if out.count == count { break }
        }
        return out
    }

    private static func toSegment(_ x: Double, _ y: Double, _ a: (Double, Double), _ b: (Double, Double)) -> Double {
        let dx = b.0 - a.0, dy = b.1 - a.1
        let len = dx * dx + dy * dy
        let t = len == 0 ? 0 : min(max(((x - a.0) * dx + (y - a.1) * dy) / len, 0), 1)
        return hypot(x - (a.0 + t * dx), y - (a.1 + t * dy))
    }
}
