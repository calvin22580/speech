import Foundation

/// A world that changes (Update Brief 4, 2.4). The map follows the seasons by the device's date: winter brings snow on
/// the garden hills, frozen edges round the islands and extra stars in space; spring, summer and autumn have their own
/// touches; December is the Christmas version of winter. Each season also dots a few pictures about the map. The
/// grown-up can switch this off (AdultSettings.seasonalDecorations); the map then looks as it always did.
///
/// Each week a visitor appears somewhere on the map, taking turns from content/world.json. Tapping it makes it hop and
/// the bird says hello to it. Everything is in the app, so it all works offline. Mirrors World.kt.
public enum World {
    public static let winter = "winter"
    public static let spring = "spring"
    public static let summer = "summer"
    public static let autumn = "autumn"
    public static let christmasId = "christmas"

    /// How a visitor is drawn: as it is, swimming, in a little pond, in a rubber ring, or in a space bubble.
    public static let plain = "plain"
    public static let swim = "swim"
    public static let pond = "pond"
    public static let ring = "ring"
    public static let bubble = "bubble"

    /// Map pictures for each season and theme: as many as there is room for, up to these.
    public static let seasonPictures = 3
    public static let themePictures = 6

    private static func month(_ day: String) -> Int {
        let parts = day.split(separator: "-")
        return parts.count > 1 ? Int(parts[1]) ?? 1 : 1
    }

    /// The season for a day ("2026-12-08"), by month as in the UK: winter is December to February, spring March to May, and so on.
    public static func season(_ day: String) -> String {
        switch month(day) {
        case 12, 1, 2: return winter
        case 3, 4, 5: return spring
        case 6, 7, 8: return summer
        default: return autumn
        }
    }

    /// December: winter with Christmas pictures.
    public static func christmas(_ day: String) -> Bool { month(day) == 12 }

    /// What the map shows for the season. `land` pictures are for the garden and water worlds, `space` for the space world.
    public struct Look: Equatable, Sendable {
        public let season: String
        public let christmas: Bool
        public let land: [String]
        public let space: [String]
        public func pictures(_ world: Int) -> [String] { world % 3 == 2 ? space : land }
    }

    /// The season's look for `day`, or nil when seasonal decorations are switched off.
    public static func look(_ pack: ContentPack, day: String, on: Bool) -> Look? {
        guard on else { return nil }
        let s = season(day)
        let xmas = christmas(day)
        let pictures = pack.world?.seasons[xmas ? christmasId : s]
        return Look(season: s, christmas: xmas, land: pictures?.land ?? [], space: pictures?.space ?? [])
    }

    /// The week a day falls in, counting weeks that start on a Monday.
    public static func week(_ day: String) -> Int64 { floorDiv(Dates.dayNumber(day) + 3, 7) }

    /// This week's visitor: they take turns, a new one each Monday, the same for every child. A visitor that is the child's
    /// own friend (`avatarId`) lets the next one come instead.
    public static func visitor(_ pack: ContentPack, day: String, avatarId: String?) -> VisitorDef? {
        let all = pack.world?.visitors ?? []
        guard !all.isEmpty else { return nil }
        let i = Int(floorMod(week(day), Int64(all.count)))
        return all[i].id == avatarId && all.count > 1 ? all[(i + 1) % all.count] : all[i]
    }

    /// How `v` is drawn in a world (0 garden, 1 water, 2 space), so it always looks at home.
    public static func dress(_ v: VisitorDef, world: Int) -> String {
        switch world % 3 {
        case 0: return v.home == "water" ? pond : plain
        case 1: return v.home == "water" ? swim : ring
        default: return v.home == "space" ? plain : bubble
        }
    }

    /// A picture placed on the map, at its centre.
    public struct Placed: Equatable, Sendable {
        public let name: String
        public let x: Double
        public let y: Double
    }

    /// Where the map's extras go: the visitor's spot (nil with no visitor) and the theme and season pictures.
    public struct Scenery: Sendable {
        public let visitor: (Double, Double)?
        public let pictures: [Placed]
    }

    /// Spots for the visitor, the favourite theme's pictures and the season's pictures, clear of the places and the road
    /// (see MapDecor.spots). The visitor always comes first. When room is short, as on a phone held sideways, the theme
    /// and the season take turns for what is left, so both still show.
    public static func scenery(w: Double, h: Double, places: [(Double, Double)], d: Double, size: Double,
                               visitor: Bool, theme: [String], season: [String]) -> Scenery {
        let themed = theme.isEmpty ? [] : (0..<themePictures).map { theme[$0 % theme.count] }
        let seasonal = Array(season.prefix(seasonPictures))
        var order: [String] = []
        for k in 0..<max(themed.count, seasonal.count) {
            if k < themed.count { order.append(themed[k]) }
            if k < seasonal.count { order.append(seasonal[k]) }
        }
        let spots = MapDecor.spots(w: w, h: h, places: places, d: d, size: size, count: order.count + (visitor ? 1 : 0))
        let own: (Double, Double)? = visitor ? (spots.first ?? (size / 2, h - size / 2)) : nil
        let rest = visitor ? Array(spots.dropFirst()) : spots
        return Scenery(visitor: own, pictures: zip(rest, order).map { Placed(name: $1, x: $0.0, y: $0.1) })
    }
}
