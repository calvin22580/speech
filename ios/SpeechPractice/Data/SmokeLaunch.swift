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
        // ...and not a coaching card opening by itself ("coach" opens one on purpose).
        for s in pack.sounds { repo.setSetting(SettingKey.coachShown(s.id), "1") }
        unlockAdult()
        // Screenshots should show the map, not the "new vehicle" card ("newvehicle" shows the card on purpose).
        repo.setSetting("vehseen_" + demo.id, name == "newvehicle" ? "0" : "11")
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
        case "hub-car":
            bonusWords = 1000
            stack = [who, hub]
        case "listen": stack = [who, hub, .play(demo.id, "balloon", false)]
        case "listen-pairs": stack = [who, hub, .play(demo.id, "pairs", false)]
        case "scored": stack = [who, adult, detail, .play(demo.id, "ladder", true)]
        case "coach": coachOnOpen = target?.soundId ?? "k"; stack = [who, adult, detail, .play(demo.id, "ladder", true)]
        case "coachlist": stack = [who, adult, .deviceSettings, .coachingCards]
        case "away": stack = [who, adult, .away(demo.id)]
        case "summary": stack = [who, adult, detail, .progress(demo.id), .weeklySummary(demo.id, nil)]
        case "session":
            // A saved session so the screenshot shows the saved list and the one-tap button on the home screen.
            if repo.savedSessions().isEmpty { repo.saveSavedSession(SavedSession(id: repo.newId(), name: "Tuesday Group A", childIds: [demo.id], gameId: "ladder")) }
            stack = [who, adult, .sessionPlanner]
        case "together": setParty([AppState.grownUp], for: demo.id); stack = [who, hub, .play(demo.id, "monster", false)]
        case let n where n.hasPrefix("game-"): stack = [who, hub, .play(demo.id, String(n.dropFirst(5)), false)]
        case "stickers": stack = [who, hub, .stickers(demo.id)]
        case "adult": stack = [who, adult]
        case "profile": stack = [who, adult, detail]
        case "target": stack = [who, adult, detail, .targetEditor(demo.id, target?.id)]
        case "progress": stack = [who, adult, detail, .progress(demo.id)]
        case "words": stack = [who, adult, detail, .customWords(demo.id)]
        case "check": stack = [who, adult, detail, .progress(demo.id)] + (target.map { [Screen.checkWords(demo.id, $0.id)] } ?? [])
        case "setupcode": fillSetupDraft(demo); stack = [who, adult, .deviceSettings, .setupCodeCreate]
        case "setupshow": fillSetupDraft(demo); stack = [who, adult, .deviceSettings, .setupCodeCreate, .setupCodeShow]
        case "scan": stack = [who, adult, detail, .setupCodeScan(demo.id)]
        case "group": stack = [who, adult, .groupOverview]
        case "plans": showPlansOnOpen = true; stack = [who, adult, .deviceSettings]
        case "settings": stack = [who, adult, .deviceSettings]
        case "about": stack = [who, adult, .about]
        case "bulk": stack = [who, adult, .bulkAdd]
        default: stack = [who]
        }
        resetTo(stack)
    }

    /// A setup code draft like a therapist's: the demo child's sounds, a note, a name and a review date.
    private func fillSetupDraft(_ demo: Profile) {
        resetSetupDraft(from: demo)
        repo.setSetting(DraftKey.note, "Practise 5 minutes after school, then choose a sticker together.")
        repo.setSetting(DraftKey.name, "Sam")
        repo.setSetting(DraftKey.review, Dates.addDays(today(), 42))
    }
}
#endif
