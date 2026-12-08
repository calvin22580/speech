#if DEBUG
import Foundation
import SpeechCore

extension AppState {
    /// Debug builds only: opens one screen straight away, with a demo child, so the smoke test on CI can launch every
    /// screen and take a screenshot (`xcrun simctl launch <device> <bundle id> -smoke progress`).
    func openForSmokeTest(_ name: String) {
        repo.setSetting(SettingKey.setupDone, "1")
        // Store screenshots can give the demo child a friendlier name and drop the test notes ("-smokeName Mia").
        let wanted = UserDefaults.standard.string(forKey: "smokeName")
        var demo = repo.profiles().first { $0.nickname == DemoData.nickname || $0.nickname == wanted } ?? addDemoChild()
        if let wanted, demo.nickname != wanted {
            demo.nickname = wanted
            demo.notes = ""
            demo.group = nil
            repo.saveProfile(demo)
        }
        let target = repo.targets(demo.id).first
        // Screenshots should show the games themselves, not the first-time "how to play" card.
        for g in Games.ids { repo.setSetting(SettingKey.seenGame(demo.id, g), "1") }
        unlockAdult()
        // Screenshots should show the map, not the "new vehicle" card ("newvehicle" shows the card on purpose).
        repo.setSetting("vehseen_" + demo.id, name == "newvehicle" ? "0" : "11")
        // The same for the map looks earned at 500, 900 and 1300 words ("newlook" shows the card).
        repo.setSetting("lookseen_" + demo.id, name == "newlook" ? "0" : "3")
        // "listen" and "listen-pairs" show the listening games; every other screen shows the talking ones.
        repo.setSetting(ListeningRules.planKey(demo.id), ListeningPlan(sounds: ["k", "t", "s"], places: ["initial"], choices: 3, save: true).encode())
        for g in ["balloon", "pairs"] { repo.setSetting(ListeningRules.modeKey(demo.id, g), name.hasPrefix("listen") ? "listen" : "talk") }
        let who = Screen.whoIsPlaying, hub = Screen.hub(demo.id), adult = Screen.adultHome, detail = Screen.profileDetail(demo.id)
        let stack: [Screen]
        switch name {
        case "hub", "newvehicle": stack = [who, hub]
        case "garage":
            bonusWords = 3000
            showGarageOnOpen = true
            stack = [who, hub]
        case "hub-car", "newlook":
            bonusWords = 1000
            stack = [who, hub]
        case "listen": stack = [who, hub, .play(demo.id, "balloon", false)]
        case "listen-pairs": stack = [who, hub, .play(demo.id, "pairs", false)]
        case "listen-scored": stack = [who, adult, detail, .play(demo.id, "balloon", true)]
        case "scored": stack = [who, adult, detail, .play(demo.id, "ladder", true)]
        case "together": setParty([AppState.grownUp], for: demo.id); stack = [who, hub, .play(demo.id, "monster", false)]
        case let n where n.hasPrefix("game-"): stack = [who, hub, .play(demo.id, String(n.dropFirst(5)), false)]
        case "stickers": stack = [who, hub, .stickers(demo.id)]
        case "adult": stack = [who, adult]
        case "profile": stack = [who, adult, detail]
        case "target": stack = [who, adult, detail, .targetEditor(demo.id, target?.id)]
        case "progress": stack = [who, adult, detail, .progress(demo.id)]
        case "words": stack = [who, adult, detail, .customWords(demo.id)]
        case "group": stack = [who, adult, .groupOverview]
        case "plans": showPlansOnOpen = true; stack = [who, adult, .deviceSettings]
        case "settings": stack = [who, adult, .deviceSettings]
        case "about": stack = [who, adult, .about]
        case "bulk": stack = [who, adult, .bulkAdd]
        default: stack = [who]
        }
        resetTo(stack)
    }
}
#endif
