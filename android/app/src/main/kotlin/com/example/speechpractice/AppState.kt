package com.example.speechpractice

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.speechpractice.audio.Voice
import com.example.speechpractice.core.*
import com.example.speechpractice.core.Result
import com.example.speechpractice.core.Target
import com.example.speechpractice.data.Db
import com.example.speechpractice.data.Repo
import com.example.speechpractice.data.SETUP_DRAFT_ID
import com.example.speechpractice.data.Settings
import java.security.MessageDigest
import java.util.TimeZone
import com.example.speechpractice.screens.countUsage
import com.example.speechpractice.screens.usageFeature

/** Every screen the app can show. Child screens are landscape; adult screens rotate freely (UX-04). */
sealed interface Screen {
    val child: Boolean get() = true
    data object Welcome : Screen { override val child = false }
    data object WhoIsPlaying : Screen
    data class Hub(val profileId: String) : Screen
    data class Play(val profileId: String, val gameId: String, val scored: Boolean) : Screen
    data class Reward(val profileId: String, val result: GameFinish) : Screen
    data class Stickers(val profileId: String) : Screen
    /** The child's garden that grows as they practise (Update Brief 4, 2.5). */
    data class Garden(val profileId: String) : Screen
    data object AdultHome : Screen { override val child = false }
    data class ProfileDetail(val profileId: String) : Screen { override val child = false }
    data class TargetEditor(val profileId: String, val targetId: String?) : Screen { override val child = false }
    data class Progress(val profileId: String) : Screen { override val child = false }
    data object BulkAdd : Screen { override val child = false }
    data object GroupOverview : Screen { override val child = false }
    /** Group impact report for SENCos and head teachers: a group, a date range, PDF and spreadsheet. */
    data object ImpactReport : Screen { override val child = false }
    /** Export one child or a group to a password-locked file for another device ([profileId] picked first, if given). */
    data class ProfileExport(val profileId: String?) : Screen { override val child = false }
    /** Open a profile file from another device and add, merge or copy its children. */
    data object ProfileImport : Screen { override val child = false }
    data object DeviceSettings : Screen { override val child = false }
    /** Update Brief 4, 3.6: the anonymous usage counts for a week (a Monday), or last week when null. */
    data class Usage(val weekStart: String?) : Screen { override val child = false }
    data object Feedback : Screen { override val child = false }
    data object About : Screen { override val child = false }
    data class CustomWords(val profileId: String) : Screen { override val child = false }
    /** The new words check for one target, run and scored by an adult. */
    data class CheckWords(val profileId: String, val targetId: String) : Screen { override val child = false }
    /** "For therapists and teachers": make a setup code. */
    data object SetupCodeCreate : Screen { override val child = false }
    /** The finished setup code: QR code, code to type, homework card. */
    data object SetupCodeShow : Screen { override val child = false }
    /** Scan or type a code. With a child: a setup code for them. Without: a progress summary to look at. */
    data class SetupCodeScan(val profileId: String?) : Screen { override val child = false }
    /** Settings, Help for adults: the coaching card for each sound. */
    data object CoachingCards : Screen { override val child = false }
    /** "Start a session": pick up to four children and a game, then straight into it. */
    data object SessionPlanner : Screen { override val child = false }
    /** Practice away from the screen for one child: word hunts, routine cards, the fridge sheet and "Log it". */
    data class Away(val profileId: String) : Screen { override val child = false }
    /** The weekly summary for parents: the 7 days ending [toDay], or ending today when null. */
    data class WeeklySummary(val profileId: String, val toDay: String?) : Screen { override val child = false }
    /** All of one child's certificates (vehicles, caterpillars, sounds marked as achieved). */
    data class Certificates(val profileId: String) : Screen { override val child = false }
    /** One certificate, to print or share. [certId] is a Certificates.Certificate id. */
    data class Certificate(val profileId: String, val certId: String) : Screen { override val child = false }
    /** "Getting started" after adding a child, when the "No therapist yet" path is on: the question, then the guide. [answer] true = Yes, false = Not yet. */
    data class GettingStarted(val profileId: String, val answer: Boolean? = null) : Screen { override val child = false }
}

/** What a finished or quit game hands the reward screen. */
data class GameFinish(
    val sessionId: String,
    val gameId: String,
    val trials: Int,
    val finished: Boolean,
    val scored: Boolean,
    val summary: Map<String, Stats.Counts>,
    val sticker: String?,
    val goalSticker: String?,
    val newWorld: Boolean,
    val goalReachedToday: Boolean,
    /** Pictures of the words said in the game, for "Look at all the words you said!". */
    val words: List<String> = emptyList(),
)

/** A grown-up joining in, in the list of extra players. */
const val GROWN_UP = "grownup"
const val MAX_PLAYERS = 4

/** Device settings that hold the therapist's note, name and review date while a setup code is being made. */
const val DRAFT_NOTE = "setup_draft_note"
const val DRAFT_NAME = "setup_draft_name"
const val DRAFT_REVIEW = "setup_draft_review"

class AppState(context: Context) {
    private val ctx = context.applicationContext
    val pack: ContentPack = ContentPack.load(context.assets.open("content-pack.en-GB.json").bufferedReader().use { it.readText() })
    val flags = FeatureFlags(allowDraftContent = !pack.release)
    val repo = Repo(Db(context))
    val engine = PracticeEngine(pack, flags)
    val rewards = RewardRules(pack)
    val voice = Voice(context)
    val appVersion: String = BuildConfig.VERSION_NAME
    val gate = AdultGate()

    private val stack = mutableStateListOf<Screen>()
    val screen: Screen get() = stack.lastOrNull() ?: Screen.WhoIsPlaying

    /** Bumped whenever data changes so screens reload. */
    var version by mutableIntStateOf(0); private set

    // ADL-04: the adult area locks after 5 minutes without input or when the app goes to the background.
    var adultUnlocked by mutableStateOf(false); private set
    private var lastAdultInput = 0L

    init {
        repo.recordContentPack(pack)
        com.example.speechpractice.ui.AdultLanguage.apply(pack, repo)
        stack.add(if (repo.setting(Settings.SETUP_DONE) == null) Screen.Welcome else Screen.WhoIsPlaying)
    }

    fun changed() { version++ }

    fun go(s: Screen) {
        // Update Brief 4, 3.6: anonymous on-device count of the features opened. Nothing is sent.
        usageFeature(s)?.let { countUsage(it) }
        stack.add(s)
    }
    fun replace(s: Screen) { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex); stack.add(s) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun home() { stack.clear(); stack.add(Screen.WhoIsPlaying) }
    fun resetTo(vararg s: Screen) { stack.clear(); stack.addAll(s) }

    fun unlockAdult() { adultUnlocked = true; lastAdultInput = System.currentTimeMillis() }
    fun adultInput() { lastAdultInput = System.currentTimeMillis() }

    /** Called on a timer and when the app goes to the background. */
    fun checkAdultLock(background: Boolean = false) {
        if (!adultUnlocked) return
        if (background || System.currentTimeMillis() - lastAdultInput > 5 * 60_000) {
            adultUnlocked = false
            if (!screen.child && repo.setting(Settings.SETUP_DONE) != null) home()
        }
    }

    fun lockAdult() { adultUnlocked = false }

    // ---- playing together
    private var partyOwner = ""
    private var partyOthers: List<String> = emptyList()

    /** Who else is taking turns with this child: other children's ids, or [GROWN_UP]. Kept until another child is chosen. */
    fun party(profileId: String): List<String> = if (partyOwner == profileId) partyOthers else emptyList()
    fun setParty(others: List<String>, profileId: String) { partyOwner = profileId; partyOthers = others.take(MAX_PLAYERS - 1) }

    // ---- device settings helpers
    var barOnLeft: Boolean
        get() = repo.setting(Settings.BAR_SIDE) == "left"
        set(v) { repo.setSetting(Settings.BAR_SIDE, if (v) "left" else "right"); changed() }

    val adultsSwitch get() = repo.setting(Settings.SWITCHING) == "adults"
    val lockedProfileId get() = repo.setting(Settings.LOCKED_PROFILE)
    val hasPin get() = repo.setting(Settings.PIN) != null

    fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(("speech-practice:" + s).toByteArray()).joinToString("") { "%02x".format(it) }
    fun checkPin(pin: String) = repo.setting(Settings.PIN) == hash(pin)
    fun checkRecovery(code: String) = repo.setting(Settings.PIN_RECOVERY) == hash(code.trim().uppercase())

    /** ADL-05: sets a PIN and returns the one-time recovery code to show the adult. */
    fun setPin(pin: String): String {
        val code = (1..8).map { "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".random() }.joinToString("")
        repo.setSetting(Settings.PIN, hash(pin))
        repo.setSetting(Settings.PIN_RECOVERY, hash(code))
        changed()
        return code.chunked(4).joinToString("-")
    }

    fun clearPin() { repo.setSetting(Settings.PIN, null); repo.setSetting(Settings.PIN_RECOVERY, null); changed() }

    fun tzOffsetMin(now: Long = System.currentTimeMillis()) = TimeZone.getDefault().getOffset(now) / 60_000

    fun today(now: Long = System.currentTimeMillis()) = Dates.localDay(now, tzOffsetMin(now))

    fun startOfTodayMs(now: Long = System.currentTimeMillis()): Long {
        val off = tzOffsetMin(now) * 60_000L
        return Math.floorDiv(now + off, 86_400_000L) * 86_400_000L - off
    }

    /** SET-06 / UX-08: calm mode is on when the profile asks for it or the device reduces motion. */
    fun calm(p: Profile?) = (p?.settings?.calmMode ?: false) ||
        android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    /** The child's volumes. Calm mode halves the sound effects and leaves the voice as it is (Update Brief 4, 2.9). */
    fun applyVolumes(p: Profile) { voice.voiceVolume = CalmMode.voiceVolume(p.settings); voice.effectsVolume = CalmMode.effectsVolume(p.settings) }

    /** Calm mode's softer colours for a child screen: on when that child's Calm mode setting is on. */
    fun softColours(screen: Screen): Boolean {
        val id = when (screen) { is Screen.Hub -> screen.profileId; is Screen.Play -> screen.profileId; is Screen.Reward -> screen.profileId; is Screen.Stickers -> screen.profileId; is Screen.Garden -> screen.profileId; else -> null }
        return id != null && repo.profile(id)?.settings?.calmMode == true
    }

    fun avatar(id: String) = pack.avatarById[id] ?: pack.avatars.first()

    /**
     * The garden's level (Update Brief 4, 2.5): one plant per 50 words, never below the highest reached. A higher level
     * is saved on the profile so the garden can never go backwards.
     */
    fun gardenLevel(profileId: String): Int {
        val p = repo.profile(profileId) ?: return 0
        val level = com.example.speechpractice.core.Garden.level(totalWords(profileId), p.growthLevel)
        if (level > p.growthLevel) repo.saveProfile(p.copy(growthLevel = level))
        return level
    }

    /** Marks the child as here today (and grows the garden). True when they are back after a week or more away. */
    fun arrive(profileId: String): Boolean {
        gardenLevel(profileId)
        val p = repo.profile(profileId) ?: return false
        val today = today()
        val back = com.example.speechpractice.core.Garden.welcomeBack(p.lastActiveDay ?: repo.lastPracticeDay(profileId), today)
        if (p.lastActiveDay != today) repo.saveProfile(p.copy(lastActiveDay = today))
        return back
    }

    // ---- setup codes (Update Brief 4, 1.1; they replace the older home programme codes, which are still read)
    fun weeklyAim(profileId: String): Int? = repo.setting("aim_days_$profileId")?.toIntOrNull()
    fun programmeNote(profileId: String): String? = repo.setting("plan_note_$profileId")

    /** The note that came with a child's setup code, who wrote it and the review date. */
    data class TherapistNote(val text: String, val by: String?, val reviewDate: String?)

    fun therapistNote(profileId: String): TherapistNote? =
        programmeNote(profileId)?.let { TherapistNote(it, repo.setting("plan_by_$profileId"), repo.setting("plan_review_$profileId")) }

    /** The note shows on the grown-ups' home screen until it is dismissed (a new code brings it back). */
    fun therapistNoteOnHome(profileId: String): TherapistNote? = if (repo.setting("plan_note_hidden_$profileId") != null) null else therapistNote(profileId)
    fun dismissTherapistNote(profileId: String) { repo.setSetting("plan_note_hidden_$profileId", "1"); changed() }

    /** The hidden profile a therapist's setup code is built in, made the first time it is needed. Never listed as a child. */
    fun setupDraft(): Profile = repo.profile(SETUP_DRAFT_ID) ?: run {
        val now = System.currentTimeMillis()
        Profile(SETUP_DRAFT_ID, "the child", pack.avatars.first().id, null, null, createdAt = now, updatedAt = now).also { repo.saveProfile(it) }
    }

    fun setupDraftCode(): SetupCode {
        val d = setupDraft()
        return Codes.setupFrom(
            repo.targets(d.id), d.settings, ListeningPlan.decode(repo.setting(ListeningRules.planKey(d.id))),
            repo.setting(DRAFT_NOTE).orEmpty(), repo.setting(DRAFT_NAME).orEmpty(), repo.setting(DRAFT_REVIEW),
        )
    }

    /** Empties the draft. [from] fills it with a child's current sounds and settings instead ("Make a code from these sounds"). */
    fun resetSetupDraft(from: Profile? = null) {
        val d = setupDraft()
        repo.clearSetupDraftTargets()
        val now = System.currentTimeMillis()
        for (t in from?.let { repo.targets(it.id).filter { t -> t.active } }.orEmpty()) {
            repo.saveTarget(t.copy(id = repo.newId(), profileId = d.id, hiddenItemIds = emptySet(), startedAt = now, endedAt = null))
        }
        val s = from?.settings ?: ProfileSettings()
        repo.saveProfile(d.copy(settings = d.settings.copy(trialsPerGame = s.trialsPerGame, repetitions = s.repetitions, dailyGoal = s.dailyGoal, scoringButtons = s.scoringButtons)))
        repo.setSetting(ListeningRules.planKey(d.id), from?.let { repo.setting(ListeningRules.planKey(it.id)) })
        for (k in listOf(DRAFT_NOTE, DRAFT_NAME, DRAFT_REVIEW)) repo.setSetting(k, null)
        changed()
    }

    /**
     * Makes a setup code this child's plan (see [SetupApply]): the code's sounds become their current sounds, the
     * others are switched off, nothing is deleted, and the change goes into their history.
     */
    fun applySetupCode(code: SetupCode, profile: Profile): SetupApply.Plan {
        val now = System.currentTimeMillis()
        val listening = ListeningPlan.decode(repo.setting(ListeningRules.planKey(profile.id)))
        val plan = SetupApply.plan(pack, code, profile.id, repo.targets(profile.id), profile.settings, listening, now) { repo.newId() }
        if (plan.active.isEmpty() && plan.listening == null) return plan
        for (t in plan.save) repo.saveTarget(t)
        repo.saveProfile(profile.copy(settings = plan.settings))
        plan.listening?.let { repo.setSetting(ListeningRules.planKey(profile.id), it.encode()) }
        code.daysPerWeek?.let { repo.setSetting("aim_days_" + profile.id, it.toString()) }
        repo.setSetting("plan_note_" + profile.id, code.note.trim().ifEmpty { null })
        repo.setSetting("plan_by_" + profile.id, code.therapistName.trim().ifEmpty { null })
        repo.setSetting("plan_review_" + profile.id, code.reviewDate)
        repo.setSetting("plan_note_hidden_" + profile.id, null)
        repo.addHistory(TargetHistoryEntry(repo.newId(), profile.id, null, "Targets updated from setup code", HistoryOrigin.SETUP_CODE, now, tzOffsetMin(now)))
        changed()
        return plan
    }

    /**
     * "Ready for the next step?": the grown-up pressed the move button and confirmed. The sound starts again as a new
     * target at the next level (like changing the level by hand), so the old level's scores stay as they were, and the
     * change is kept in the child's target history.
     */
    fun moveToNextLevel(profile: Profile, hint: NextStep.Hint) {
        val t = repo.targets(profile.id).firstOrNull { it.id == hint.target.id && it.active } ?: return
        val now = System.currentTimeMillis()
        val moved = repo.replaceTarget(t, t.soundId, t.position, hint.next)
        repo.addHistory(TargetHistoryEntry(repo.newId(), profile.id, moved.id, NextStep.historyText(pack, t, hint.next), HistoryOrigin.MANUAL, now, tzOffsetMin(now)))
        changed()
    }

    // ---- the child's map
    /** Rockets the child has finished building, newest last, each as ten colour numbers. The map shows the last few. */
    fun parkedRockets(profileId: String): List<List<Int>> =
        (repo.setting("rockets_$profileId") ?: "").split(";").map { r -> r.split(",").mapNotNull { it.toIntOrNull() } }.filter { it.isNotEmpty() }
    fun parkRocket(profileId: String, colours: List<Int>) {
        val all = (parkedRockets(profileId) + listOf(colours)).takeLast(4)
        repo.setSetting("rockets_$profileId", all.joinToString(";") { it.joinToString(",") })
    }
    /** Where the child's friend is standing on the map: the game they last walked to. */
    fun mapPlace(profileId: String): String? = repo.setting("place_$profileId")
    fun setMapPlace(profileId: String, gameId: String) = repo.setSetting("place_$profileId", gameId)

    // ---- vehicles (a new one for every 200 words said)
    /** Set by the smoke test so the garage can be photographed with everything collected. */
    var bonusWords = 0
    var showGarageOnOpen = false
    /** Set by the smoke test to photograph the map in another season and world (Update Brief 4, 2.4). */
    var seasonDay: String? = null
    var mapWorld: Int? = null
    /** Every word the child has ever practised. */
    fun totalWords(profileId: String): Int = repo.trialsSince(profileId, 0) + bonusWords
    /** The vehicle the child rides on the map: the one they chose, else their newest. Null means on foot. */
    fun vehicle(profileId: String): String? {
        val open = com.example.speechpractice.core.VehicleRules.unlocked(totalWords(profileId))
        if (open <= 0) return null
        val chosen = repo.setting("vehicle_$profileId")
        if (chosen == "walk") return null
        val ids = com.example.speechpractice.core.VehicleRules.ids
        val i = ids.indexOf(chosen)
        return if (i in 0 until open) chosen else ids[open - 1]
    }
    fun setVehicle(profileId: String, id: String?) { repo.setSetting("vehicle_$profileId", id ?: "walk"); changed() }
    fun paint(profileId: String): Int =
        (repo.setting("paint_$profileId")?.toIntOrNull() ?: 0).coerceIn(0, com.example.speechpractice.core.VehicleRules.paintsUnlocked(totalWords(profileId)))
    fun setPaint(profileId: String, paint: Int) { repo.setSetting("paint_$profileId", paint.toString()); changed() }
    /** The map look the child chose, if they have earned it (see [com.example.speechpractice.core.VehicleRules.mapLooks]); else the everyday look. */
    fun mapStyle(profileId: String): Int {
        val chosen = repo.setting("mapstyle_$profileId")?.toIntOrNull() ?: 0
        return if (chosen in com.example.speechpractice.core.VehicleRules.mapLooks(totalWords(profileId))) chosen else 0
    }
    fun setMapStyle(profileId: String, style: Int) { repo.setSetting("mapstyle_$profileId", style.toString()); changed() }
    /** The newest map look earned at 500, 900 or 1300 words that the child has not been shown yet, if any. */
    fun newMapLook(profileId: String): Int? {
        val rules = com.example.speechpractice.core.VehicleRules
        val earned = rules.lookWords.count { totalWords(profileId) >= it }
        val seen = repo.setting("lookseen_$profileId")?.toIntOrNull() ?: 0
        return if (earned > seen) rules.FIRST_EARLY_LOOK + earned - 1 else null
    }
    /** Showing a new map look also puts it on the map. */
    fun sawMapLook(profileId: String, look: Int) {
        repo.setSetting("lookseen_$profileId", (look - com.example.speechpractice.core.VehicleRules.FIRST_EARLY_LOOK + 1).toString())
        repo.setSetting("mapstyle_$profileId", look.toString())
        changed()
    }
    /** The newest vehicle the child has earned but not been shown yet, if any. */
    fun newVehicle(profileId: String): Int? {
        val open = com.example.speechpractice.core.VehicleRules.unlocked(totalWords(profileId))
        val seen = repo.setting("vehseen_$profileId")?.toIntOrNull() ?: 0
        return if (open > seen) open - 1 else null
    }
    /** Showing a new vehicle also puts the child on it. */
    fun sawVehicle(profileId: String, index: Int) {
        repo.setSetting("vehseen_$profileId", (index + 1).toString())
        repo.setSetting("vehicle_$profileId", com.example.speechpractice.core.VehicleRules.ids[index])
        changed()
    }

    /** Set by the smoke test so the plans page can be photographed without the store. */
    var showPlansOnOpen = false

    /** Set by the smoke test so a coaching card can be photographed: the sound whose card opens straight away. */
    /** Smoke test only: the first word of the game opens with "Did that sound right?" showing, for its screenshot. */
    var selfCheckOnOpen = false
    var coachOnOpen: String? = null

    /** Called by the store whenever it has checked what is owned. */
    fun setStorePlan(plan: Plan) {
        val before = repo.entitlements()
        repo.setStoreEntitlement(if (plan == Plan.FREE) null else Plans.entitlementType(plan))
        if (repo.entitlements() != before) changed()
    }

    fun entitlements() = Entitlements(flags, repo.entitlements())
}
