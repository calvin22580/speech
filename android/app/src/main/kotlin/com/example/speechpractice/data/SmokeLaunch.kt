package com.example.speechpractice.data

import com.example.speechpractice.AppState
import com.example.speechpractice.BuildConfig
import com.example.speechpractice.Screen
import com.example.speechpractice.core.AdultSettings
import com.example.speechpractice.core.CompletedBy
import com.example.speechpractice.core.DemoData
import com.example.speechpractice.core.Games
import com.example.speechpractice.core.NextStep
import com.example.speechpractice.core.Result
import com.example.speechpractice.core.ScoringMode
import com.example.speechpractice.core.Session
import com.example.speechpractice.core.Trial
import com.example.speechpractice.screens.markAchieved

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
    // "season-*" show the map in another season ("season-water" and "season-space": winter in those worlds).
    seasonDay = when (name) {
        "season-spring" -> "2027-04-15"; "season-summer" -> "2027-07-15"; "season-autumn" -> "2027-10-15"
        "season-winter", "season-water", "season-space" -> "2027-01-15"; else -> null
    }
    mapWorld = when (name) { "season-water" -> 1; "season-space" -> 2; else -> null }
    // "listenfirst" switches listen first on for the first sound and opens a game; every other screen has it off.
    repo.targets(demo.id).forEachIndexed { i, t ->
        val on = name == "listenfirst" && i == 0
        if (t.listenFirst != on) repo.saveTarget(t.copy(listenFirst = on))
    }
    repo.setSetting(com.example.speechpractice.core.ListenFirst.heardKey(demo.id), null)
    // Screenshots should show the map, not the "new vehicle" card ("newvehicle" shows the card on purpose).
    repo.setSetting("vehseen_${demo.id}", if (name == "newvehicle") "0" else "11")
    // The same for the map looks earned at 500, 900 and 1300 words ("newlook" shows the card).
    repo.setSetting("lookseen_${demo.id}", if (name == "newlook") "0" else "3")
    // "listen" and "listen-pairs" show the listening games; every other screen shows the talking ones.
    repo.setSetting(com.example.speechpractice.core.ListeningRules.planKey(demo.id), com.example.speechpractice.core.ListeningPlan(listOf("k", "t", "s"), setOf("initial"), 3, true).encode())
    for (g in listOf("balloon", "pairs")) repo.setSetting(com.example.speechpractice.core.ListeningRules.modeKey(demo.id, g), if (name.startsWith("listen")) "listen" else "talk")
    // "firstthen" switches on calm mode and the "First, then" board; every other screen shows them off (the data stays
    // between screens, and the smoke test runs more than once). Likewise the reminder is only on for "reminder".
    val calmShot = name == "firstthen"
    val demoNow = repo.profile(demo.id) ?: demo
    if (demoNow.settings.calmMode != calmShot || demoNow.settings.firstThen != calmShot) {
        repo.saveProfile(demoNow.copy(settings = demoNow.settings.copy(calmMode = calmShot, firstThen = calmShot)))
    }
    // "theme" and "themedress" show a favourite theme (map pictures, dress-up items); every other screen shows none.
    val themeShot = when (name) { "theme" -> "dinosaurs"; "themedress" -> "football"; else -> null }
    val demoTheme = repo.profile(demo.id) ?: demo
    if (demoTheme.theme != themeShot) repo.saveProfile(demoTheme.copy(theme = themeShot))
    if (name != "reminder") Reminder.save(repo, null, com.example.speechpractice.core.AdultSettings.ALL_DAYS)
    // "language" shows the grown-ups' screens in the Polish draft and "language-rtl" in the Arabic draft (mirrored);
    // every other screen is in English.
    val language = when (name) { "language" -> "pl"; "language-rtl" -> "ar"; else -> null }
    repo.setSetting(com.example.speechpractice.core.AdultText.SETTING, language)
    repo.setSetting(com.example.speechpractice.core.AdultText.DRAFTS_SETTING, language?.let { "on" })
    com.example.speechpractice.ui.AdultLanguage.apply(pack, repo)
    // "usage" shows the anonymous usage counts with sharing switched on; every other screen has sharing off (the default),
    // so the weekly "send the counts" card doesn't appear on the grown-ups' home screen.
    repo.setSetting(com.example.speechpractice.core.Usage.SHARE_SETTING, if (name == "usage") "on" else null)
    // "notherapist" switches on the "No therapist yet" path, which ships switched off, and shows its guide.
    repo.setSetting(com.example.speechpractice.core.NoTherapist.TRY_SETTING, if (name == "notherapist") "on" else null)
    // "handover" and "handovergame" pin a note for the next adult (profile page, start of a scored game); every other
    // screen has it taken down, so it doesn't cover the other game screenshots.
    val pinNote = name == "handover" || name == "handovergame"
    val smokeNote = repo.handoverNotes(demo.id, includeArchived = true).firstOrNull { it.id == "smoke-handover" }
    if (pinNote && (smokeNote == null || smokeNote.archivedAt != null)) {
        val now = System.currentTimeMillis()
        repo.saveHandoverNote(com.example.speechpractice.core.HandoverNote("smoke-handover", demo.id, "Use the mirror cue for /f/. A short break after school helps.", "Miss Khan", now, tzOffsetMin(now)))
    } else if (!pinNote && smokeNote != null && smokeNote.archivedAt == null) repo.saveHandoverNote(smokeNote.copy(archivedAt = System.currentTimeMillis()))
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
        name == "newlook" -> { bonusWords = 1000; listOf(who, hub) }
        name == "listen" -> listOf(who, hub, Screen.Play(demo.id, "balloon", scored = false))
        name == "listen-pairs" -> listOf(who, hub, Screen.Play(demo.id, "pairs", scored = false))
        name == "listen-scored" -> listOf(who, adult, detail, Screen.Play(demo.id, "balloon", scored = true))
        name == "scored" -> listOf(who, adult, detail, Screen.Play(demo.id, "ladder", scored = true))
        name == "coach" -> { coachOnOpen = target?.soundId ?: "k"; listOf(who, adult, detail, Screen.Play(demo.id, "ladder", scored = true)) }
        name == "selfcheck" -> { selfCheckOnOpen = true; listOf(who, adult, detail, Screen.Play(demo.id, "ladder", scored = true)) }
        name == "coachlist" -> listOf(who, adult, Screen.DeviceSettings, Screen.CoachingCards)
        name == "away" -> listOf(who, adult, Screen.Away(demo.id))
        name == "summary" -> listOf(who, adult, detail, Screen.Progress(demo.id), Screen.WeeklySummary(demo.id, null))
        name == "language" -> listOf(who, adult, Screen.DeviceSettings)
        name == "usage" -> listOf(who, adult, Screen.DeviceSettings, Screen.Usage(null))
        name == "feedback" -> listOf(who, adult, Screen.Feedback)
        name == "notherapist" -> listOf(who, adult, detail, Screen.GettingStarted(demo.id, answer = false))
        name == "language-rtl" -> listOf(who, adult, detail, Screen.Progress(demo.id), Screen.WeeklySummary(demo.id, null))
        name == "nextstep" -> { addReadySessions(demo, target); listOf(who, adult) }
        name == "reminder" -> {
            // Reminder switched on (weekdays, 4:30 pm) so the screenshot shows the time and day choices.
            Reminder.save(repo, com.example.speechpractice.core.Reminders.DEFAULT_MINUTES, com.example.speechpractice.core.Reminders.WEEKDAYS)
            listOf(who, adult, Screen.DeviceSettings)
        }
        name == "firstthen" -> listOf(who, hub, Screen.Play(demo.id, "rocket", scored = false))
        name == "certificates" -> { addAchievedSound(demo); listOf(who, adult, detail, Screen.Certificates(demo.id)) }
        name == "certificate" -> listOf(who, adult, detail, Screen.Certificates(demo.id), Screen.Certificate(demo.id, "ach:" + addAchievedSound(demo)))
        name == "session" -> {
            // A saved session so the screenshot shows the saved list and the one-tap button on the home screen.
            if (repo.savedSessions().isEmpty()) repo.saveSavedSession(com.example.speechpractice.core.SavedSession(repo.newId(), "Tuesday Group A", listOf(demo.id), "ladder"))
            listOf(who, adult, Screen.SessionPlanner)
        }
        name == "together" -> { setParty(listOf(com.example.speechpractice.GROWN_UP), demo.id); listOf(who, hub, Screen.Play(demo.id, "monster", scored = false)) }
        name.startsWith("game-") -> listOf(who, hub, Screen.Play(demo.id, name.removePrefix("game-"), scored = false))
        name == "stickers" -> listOf(who, hub, Screen.Stickers(demo.id))
        name == "garden" -> {
            // Every plant already seen, so the screenshot is not caught halfway through a plant growing in.
            repo.setSetting(com.example.speechpractice.core.Garden.seenKey(demo.id), "999999")
            listOf(who, hub, Screen.Garden(demo.id))
        }
        name == "welcomeback" -> {
            // Last here ten days ago, so the map opens with the "welcome back".
            repo.profile(demo.id)?.let { repo.saveProfile(it.copy(lastActiveDay = com.example.speechpractice.core.Dates.addDays(today(), -10))) }
            listOf(who, hub)
        }
        name.startsWith("season-") -> listOf(who, hub)
        name == "listenfirst" -> listOf(who, hub, Screen.Play(demo.id, "ladder", scored = false))
        name == "theme" -> listOf(who, hub)
        name == "themedress" -> listOf(who, hub, Screen.Stickers(demo.id))
        name == "adult" -> listOf(who, adult)
        name == "profile" -> listOf(who, adult, detail)
        name == "handover" -> listOf(who, adult, detail)
        name == "handovergame" -> listOf(who, adult, detail, Screen.Play(demo.id, "ladder", scored = true))
        name == "target" -> listOf(who, adult, detail, Screen.TargetEditor(demo.id, target?.id))
        name == "progress" -> listOf(who, adult, detail, Screen.Progress(demo.id))
        name == "words" -> listOf(who, adult, detail, Screen.CustomWords(demo.id))
        name == "check" -> listOfNotNull(who, adult, detail, Screen.Progress(demo.id), target?.let { Screen.CheckWords(demo.id, it.id) })
        name == "setupcode" -> { fillSetupDraft(demo); listOf(who, adult, Screen.DeviceSettings, Screen.SetupCodeCreate) }
        name == "setupshow" -> { fillSetupDraft(demo); listOf(who, adult, Screen.DeviceSettings, Screen.SetupCodeCreate, Screen.SetupCodeShow) }
        name == "scan" -> listOf(who, adult, detail, Screen.SetupCodeScan(demo.id))
        name == "group" -> listOf(who, adult, Screen.GroupOverview)
        name == "impact" -> listOf(who, adult, Screen.ImpactReport)
        name == "moveout" -> listOf(who, adult, Screen.DeviceSettings, Screen.ProfileExport(demo.id))
        name == "movein" -> listOf(who, adult, Screen.DeviceSettings, Screen.ProfileImport)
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

/** "nextstep": good scored sessions for the demo child's first sound, so the "Ready for the next step?" card shows. */
private fun AppState.addReadySessions(demo: com.example.speechpractice.core.Profile, target: com.example.speechpractice.core.Target?) {
    val t = target ?: return
    for (k in listOf(NextStep.notYetKey(t.id), NextStep.laterKey(t.id), AdultSettings.NEXT_STEP)) repo.setSetting(k, null)
    val rule = NextStep.rule(pack, null)
    if (NextStep.met(t, repo.trials(demo.id), rule)) return
    val words = engine.itemsFor(t, demo.ageBand).map { it.text }.ifEmpty { listOf("word") }
    val start = System.currentTimeMillis() - 3 * 3_600_000L
    val tz = tzOffsetMin(start)
    val sessions = mutableListOf<Session>()
    val trials = mutableListOf<Trial>()
    repeat(rule.sessions) { n ->
        val at = start + n * 900_000L
        val sid = repo.newId()
        sessions += Session(sid, "ladder", "ladder", at, at + 600_000L, "finished", true, ScoringMode.THREE, appVersion = appVersion, contentVersion = pack.version, players = listOf(demo.id))
        repeat(rule.minTrials) { i ->
            trials += Trial(
                repo.newId(), sid, demo.id, t.id, null, null, words[i % words.size], t.soundId, t.position, t.level, t.promptMode, true,
                result = Result.CORRECT, completedBy = CompletedBy.ADULT_SCORE, presentedAt = at + i * 10_000L, completedAt = at + i * 10_000L,
                tzOffsetMin = tz, gameId = "ladder",
            )
        }
    }
    repo.importHistory(sessions, trials)
}

/**
 * "certificates": a second sound for the demo child, marked as achieved, so the Achieved list and its certificate show.
 * The demo child's first sound is left as it is for the other screens. Returns the achieved sound's id.
 */
private fun AppState.addAchievedSound(demo: com.example.speechpractice.core.Profile): String {
    val targets = repo.targets(demo.id)
    targets.firstOrNull { it.status == com.example.speechpractice.core.TargetStatus.ACHIEVED }?.let { return it.id }
    val sound = listOf("s", "t", "f", "m").first { s -> targets.none { it.soundId == s } }
    val now = System.currentTimeMillis()
    val t = com.example.speechpractice.core.Target(
        repo.newId(), demo.id, sound, com.example.speechpractice.core.Position.INITIAL, com.example.speechpractice.core.Level.WORDS,
        com.example.speechpractice.core.PromptMode.LISTEN_AND_COPY, startedAt = now - 30L * 86_400_000L, active = false,
    )
    repo.saveTarget(t)
    return markAchieved(demo.id, t).removePrefix("ach:")
}
