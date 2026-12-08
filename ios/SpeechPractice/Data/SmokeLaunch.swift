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
        // The same for the map looks earned at 500, 900 and 1300 words ("newlook" shows the card).
        repo.setSetting("lookseen_" + demo.id, name == "newlook" ? "0" : "3")
        // "listen" and "listen-pairs" show the listening games; every other screen shows the talking ones.
        repo.setSetting(ListeningRules.planKey(demo.id), ListeningPlan(sounds: ["k", "t", "s"], places: ["initial"], choices: 3, save: true).encode())
        for g in ["balloon", "pairs"] { repo.setSetting(ListeningRules.modeKey(demo.id, g), name.hasPrefix("listen") ? "listen" : "talk") }
        // "firstthen" switches on calm mode and the "First, then" board; every other screen shows them off (the data stays
        // between screens, and the smoke test runs more than once). Likewise the reminder is only on for "reminder".
        let calmShot = name == "firstthen"
        if var now = repo.profile(demo.id), now.settings.calmMode != calmShot || now.settings.firstThen != calmShot {
            now.settings.calmMode = calmShot
            now.settings.firstThen = calmShot
            repo.saveProfile(now)
        }
        // "theme" and "themedress" show a favourite theme (map pictures, dress-up items); every other screen shows none.
        let themeShot: String? = name == "theme" ? "dinosaurs" : name == "themedress" ? "football" : nil
        if var now = repo.profile(demo.id), now.theme != themeShot {
            now.theme = themeShot
            repo.saveProfile(now)
        }
        if name != "reminder" { Reminder.save(repo, minutes: nil, days: AdultSettings.allDays) }
        // "handover" and "handovergame" pin a note for the next adult (profile page, start of a scored game); every other
        // screen has it taken down, so it doesn't cover the other game screenshots.
        let pinNote = name == "handover" || name == "handovergame"
        let smokeNote = repo.handoverNotes(demo.id, includeArchived: true).first { $0.id == "smoke-handover" }
        if pinNote && (smokeNote == nil || smokeNote?.archivedAt != nil) {
            let now = Dates.nowMs()
            repo.saveHandoverNote(HandoverNote(id: "smoke-handover", profileId: demo.id, text: "Use the mirror cue for /f/. A short break after school helps.",
                                               author: "Miss Khan", at: now, tzOffsetMin: tzOffsetMin(ms: now)))
        } else if !pinNote, var n = smokeNote, n.archivedAt == nil {
            n.archivedAt = Dates.nowMs()
            repo.saveHandoverNote(n)
        }
        // "listenfirst" switches listen first on for the first sound and opens a game; every other screen has it off.
        for (i, t) in repo.targets(demo.id).enumerated() where t.listenFirst != (name == "listenfirst" && i == 0) {
            var changed = t
            changed.listenFirst = name == "listenfirst" && i == 0
            repo.saveTarget(changed)
        }
        repo.setSetting(ListenFirst.heardKey(demo.id), nil)
        // "season-*" show the map in another season ("season-water" and "season-space": winter in those worlds).
        switch name {
        case "season-spring": seasonDay = "2027-04-15"
        case "season-summer": seasonDay = "2027-07-15"
        case "season-autumn": seasonDay = "2027-10-15"
        case "season-winter", "season-water", "season-space": seasonDay = "2027-01-15"
        default: seasonDay = nil
        }
        mapWorld = name == "season-water" ? 1 : name == "season-space" ? 2 : nil
        // "language" shows the grown-ups' screens in the Polish draft and "language-rtl" in the Arabic draft (mirrored);
        // every other screen is in English.
        let language: String? = name == "language" ? "pl" : name == "language-rtl" ? "ar" : nil
        repo.setSetting(AdultText.setting, language)
        repo.setSetting(AdultText.draftsSetting, language == nil ? nil : "on")
        applyAdultLanguage()
        // "usage" shows the anonymous usage counts with sharing switched on; every other screen has sharing off (the default),
        // so the weekly "send the counts" card doesn't appear on the grown-ups' home screen.
        repo.setSetting(Usage.shareSetting, name == "usage" ? "on" : nil)
        // "notherapist" switches on the "No therapist yet" path, which ships switched off, and shows its guide.
        repo.setSetting(NoTherapist.trySetting, name == "notherapist" ? "on" : nil)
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
        case "coach": coachOnOpen = target?.soundId ?? "k"; stack = [who, adult, detail, .play(demo.id, "ladder", true)]
        case "selfcheck": selfCheckOnOpen = true; stack = [who, adult, detail, .play(demo.id, "ladder", true)]
        case "coachlist": stack = [who, adult, .deviceSettings, .coachingCards]
        case "away": stack = [who, adult, .away(demo.id)]
        case "summary": stack = [who, adult, detail, .progress(demo.id), .weeklySummary(demo.id, nil)]
        case "language": stack = [who, adult, .deviceSettings]
        case "usage": stack = [who, adult, .deviceSettings, .usage(nil)]
        case "feedback": stack = [who, adult, .feedback]
        case "notherapist": stack = [who, adult, detail, .gettingStarted(demo.id, false)]
        case "language-rtl": stack = [who, adult, detail, .progress(demo.id), .weeklySummary(demo.id, nil)]
        case "nextstep": addReadySessions(demo, target); stack = [who, adult]
        case "reminder":
            // Reminder switched on (weekdays, 4:30 pm) so the screenshot shows the time and day choices.
            Reminder.save(repo, minutes: Reminders.defaultMinutes, days: Reminders.weekdays)
            stack = [who, adult, .deviceSettings]
        case "firstthen": stack = [who, hub, .play(demo.id, "rocket", false)]
        case "certificates": addAchievedSound(demo); stack = [who, adult, detail, .certificates(demo.id)]
        case "certificate": stack = [who, adult, detail, .certificates(demo.id), .certificate(demo.id, "ach:" + addAchievedSound(demo))]
        case "session":
            // A saved session so the screenshot shows the saved list and the one-tap button on the home screen.
            if repo.savedSessions().isEmpty { repo.saveSavedSession(SavedSession(id: repo.newId(), name: "Tuesday Group A", childIds: [demo.id], gameId: "ladder")) }
            stack = [who, adult, .sessionPlanner]
        case "together": setParty([AppState.grownUp], for: demo.id); stack = [who, hub, .play(demo.id, "monster", false)]
        case let n where n.hasPrefix("game-"): stack = [who, hub, .play(demo.id, String(n.dropFirst(5)), false)]
        case "stickers": stack = [who, hub, .stickers(demo.id)]
        case "garden":
            // Every plant already seen, so the screenshot is not caught halfway through a plant growing in.
            repo.setSetting(Garden.seenKey(demo.id), "999999")
            stack = [who, hub, .garden(demo.id)]
        case "welcomeback":
            // Last here ten days ago, so the map opens with the "welcome back".
            if var now = repo.profile(demo.id) { now.lastActiveDay = Dates.addDays(today(), -10); repo.saveProfile(now) }
            stack = [who, hub]
        case let n where n.hasPrefix("season-"): stack = [who, hub]
        case "listenfirst": stack = [who, hub, .play(demo.id, "ladder", false)]
        case "theme": stack = [who, hub]
        case "themedress": stack = [who, hub, .stickers(demo.id)]
        case "adult": stack = [who, adult]
        case "profile": stack = [who, adult, detail]
        case "handover": stack = [who, adult, detail]
        case "handovergame": stack = [who, adult, detail, .play(demo.id, "ladder", true)]
        case "target": stack = [who, adult, detail, .targetEditor(demo.id, target?.id)]
        case "progress": stack = [who, adult, detail, .progress(demo.id)]
        case "words": stack = [who, adult, detail, .customWords(demo.id)]
        case "check": stack = [who, adult, detail, .progress(demo.id)] + (target.map { [Screen.checkWords(demo.id, $0.id)] } ?? [])
        case "setupcode": fillSetupDraft(demo); stack = [who, adult, .deviceSettings, .setupCodeCreate]
        case "setupshow": fillSetupDraft(demo); stack = [who, adult, .deviceSettings, .setupCodeCreate, .setupCodeShow]
        case "scan": stack = [who, adult, detail, .setupCodeScan(demo.id)]
        case "group": stack = [who, adult, .groupOverview]
        case "impact": stack = [who, adult, .impactReport]
        case "moveout": stack = [who, adult, .deviceSettings, .profileExport(demo.id)]
        case "movein": stack = [who, adult, .deviceSettings, .profileImport]
        case "plans": showPlansOnOpen = true; stack = [who, adult, .deviceSettings]
        case "settings": stack = [who, adult, .deviceSettings]
        case "about": stack = [who, adult, .about]
        case "bulk": stack = [who, adult, .bulkAdd]
        default: stack = [who]
        }
        resetTo(stack)
    }

    /// "certificates": a second sound for the demo child, marked as achieved, so the Achieved list and its certificate show.
    /// The demo child's first sound is left as it is for the other screens. Returns the achieved sound's id.
    @discardableResult
    private func addAchievedSound(_ demo: Profile) -> String {
        let targets = repo.targets(demo.id)
        if let done = targets.first(where: { $0.status == .achieved }) { return done.id }
        let sound = ["s", "t", "f", "m"].first { s in !targets.contains { $0.soundId == s } } ?? "m"
        let now = Dates.nowMs()
        var t = Target(id: repo.newId(), profileId: demo.id, soundId: sound, position: .initial, level: .words, promptMode: .listenAndCopy, startedAt: now - 30 * 86_400_000)
        t.active = false
        repo.saveTarget(t)
        return String(markAchieved(demo.id, t).dropFirst(4))
    }

    /// "nextstep": good scored sessions for the demo child's first sound, so the "Ready for the next step?" card shows.
    private func addReadySessions(_ demo: Profile, _ target: Target?) {
        guard let t = target else { return }
        for k in [NextStep.notYetKey(t.id), NextStep.laterKey(t.id), AdultSettings.nextStepKey] { repo.setSetting(k, nil) }
        let rule = NextStep.rule(pack, stored: nil)
        if NextStep.met(t, repo.trials(demo.id), rule) { return }
        var words = engine.itemsFor(t, ageBand: demo.ageBand).map(\.text)
        if words.isEmpty { words = ["word"] }
        let start = Dates.nowMs() - 3 * 3_600_000
        let tz = tzOffsetMin(ms: start)
        var sessions: [Session] = []
        var trials: [Trial] = []
        for n in 0..<rule.sessions {
            let at = start + Int64(n) * 900_000
            let sid = repo.newId()
            sessions.append(Session(id: sid, gameId: "ladder", themeId: "ladder", startedAt: at, endedAt: at + 600_000, endReason: "finished", scored: true,
                                    scoringMode: .three, appVersion: appVersion, contentVersion: pack.version, players: [demo.id]))
            for i in 0..<rule.minTrials {
                let when = at + Int64(i) * 10_000
                trials.append(Trial(id: repo.newId(), sessionId: sid, profileId: demo.id, targetId: t.id, itemId: nil, customItemId: nil, itemText: words[i % words.count],
                                    soundId: t.soundId, position: t.position, level: t.level, promptMode: t.promptMode, modelPlayed: true, result: .correct,
                                    completedBy: .adultScore, presentedAt: when, completedAt: when, tzOffsetMin: tz, gameId: "ladder"))
            }
        }
        repo.importHistory(sessions, trials)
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
