package com.example.speechpractice.data

import com.example.speechpractice.AppState
import com.example.speechpractice.BuildConfig
import com.example.speechpractice.Screen
import com.example.speechpractice.core.DemoData
import com.example.speechpractice.core.Games

/**
 * Debug builds only: opens one screen straight away, with a demo child, so the smoke test on CI can launch every
 * screen and take a screenshot (`adb shell am start ... --es smoke progress`). Release builds ignore it.
 */
fun AppState.openForSmokeTest(name: String) {
    if (!BuildConfig.DEBUG) return
    repo.setSetting(Settings.SETUP_DONE, "1")
    val demo = repo.profiles().firstOrNull { it.nickname == DemoData.NICKNAME } ?: addDemoChild()
    val target = repo.targets(demo.id).firstOrNull()
    // Screenshots should show the games themselves, not the first-time "how to play" card.
    for (g in Games.names.keys) repo.setSetting(Settings.seenGame(demo.id, g), "1")
    // ...and not a coaching card opening by itself ("coach" opens one on purpose).
    for (s in pack.sounds) repo.setSetting(Settings.coachShown(s.id), "1")
    unlockAdult()
    bonusWords = 0
    // Screenshots should show the map, not the "new vehicle" card ("newvehicle" shows the card on purpose).
    repo.setSetting("vehseen_${demo.id}", if (name == "newvehicle") "0" else "11")
    // "listen" and "listen-pairs" show the listening games; every other screen shows the talking ones.
    repo.setSetting(com.example.speechpractice.core.ListeningRules.planKey(demo.id), com.example.speechpractice.core.ListeningPlan(listOf("k", "t", "s"), setOf("initial"), 3, true).encode())
    for (g in listOf("balloon", "pairs")) repo.setSetting(com.example.speechpractice.core.ListeningRules.modeKey(demo.id, g), if (name.startsWith("listen")) "listen" else "talk")
    val who = Screen.WhoIsPlaying
    val hub = Screen.Hub(demo.id)
    val adult = Screen.AdultHome
    val detail = Screen.ProfileDetail(demo.id)
    val stack: List<Screen> = when {
        name == "hub" || name == "newvehicle" -> listOf(who, hub)
        name == "garage" -> {
            bonusWords = 3000
            showGarageOnOpen = true
            listOf(who, hub)
        }
        name == "hub-car" -> { bonusWords = 1000; listOf(who, hub) }
        name == "listen" -> listOf(who, hub, Screen.Play(demo.id, "balloon", scored = false))
        name == "listen-pairs" -> listOf(who, hub, Screen.Play(demo.id, "pairs", scored = false))
        name == "scored" -> listOf(who, adult, detail, Screen.Play(demo.id, "ladder", scored = true))
        name == "coach" -> { coachOnOpen = target?.soundId ?: "k"; listOf(who, adult, detail, Screen.Play(demo.id, "ladder", scored = true)) }
        name == "coachlist" -> listOf(who, adult, Screen.DeviceSettings, Screen.CoachingCards)
        name == "away" -> listOf(who, adult, Screen.Away(demo.id))
        name == "summary" -> listOf(who, adult, detail, Screen.Progress(demo.id), Screen.WeeklySummary(demo.id, null))
        name == "session" -> {
            // A saved session so the screenshot shows the saved list and the one-tap button on the home screen.
            if (repo.savedSessions().isEmpty()) repo.saveSavedSession(com.example.speechpractice.core.SavedSession(repo.newId(), "Tuesday Group A", listOf(demo.id), "ladder"))
            listOf(who, adult, Screen.SessionPlanner)
        }
        name == "together" -> { setParty(listOf(com.example.speechpractice.GROWN_UP), demo.id); listOf(who, hub, Screen.Play(demo.id, "monster", scored = false)) }
        name.startsWith("game-") -> listOf(who, hub, Screen.Play(demo.id, name.removePrefix("game-"), scored = false))
        name == "stickers" -> listOf(who, hub, Screen.Stickers(demo.id))
        name == "adult" -> listOf(who, adult)
        name == "profile" -> listOf(who, adult, detail)
        name == "target" -> listOf(who, adult, detail, Screen.TargetEditor(demo.id, target?.id))
        name == "progress" -> listOf(who, adult, detail, Screen.Progress(demo.id))
        name == "words" -> listOf(who, adult, detail, Screen.CustomWords(demo.id))
        name == "check" -> listOfNotNull(who, adult, detail, Screen.Progress(demo.id), target?.let { Screen.CheckWords(demo.id, it.id) })
        name == "setupcode" -> { fillSetupDraft(demo); listOf(who, adult, Screen.DeviceSettings, Screen.SetupCodeCreate) }
        name == "setupshow" -> { fillSetupDraft(demo); listOf(who, adult, Screen.DeviceSettings, Screen.SetupCodeCreate, Screen.SetupCodeShow) }
        name == "scan" -> listOf(who, adult, detail, Screen.SetupCodeScan(demo.id))
        name == "group" -> listOf(who, adult, Screen.GroupOverview)
        name == "plans" -> { showPlansOnOpen = true; listOf(who, adult, Screen.DeviceSettings) }
        name == "settings" -> listOf(who, adult, Screen.DeviceSettings)
        name == "about" -> listOf(who, adult, Screen.About)
        name == "bulk" -> listOf(who, adult, Screen.BulkAdd)
        else -> listOf(who)
    }
    resetTo(*stack.toTypedArray())
}

/** A setup code draft like a therapist's: the demo child's sounds, a note, a name and a review date. */
private fun AppState.fillSetupDraft(demo: com.example.speechpractice.core.Profile) {
    resetSetupDraft(from = demo)
    repo.setSetting(com.example.speechpractice.DRAFT_NOTE, "Practise 5 minutes after school, then choose a sticker together.")
    repo.setSetting(com.example.speechpractice.DRAFT_NAME, "Sam")
    repo.setSetting(com.example.speechpractice.DRAFT_REVIEW, com.example.speechpractice.core.Dates.addDays(today(), 42))
}
