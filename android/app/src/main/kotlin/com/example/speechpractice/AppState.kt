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
import com.example.speechpractice.data.Settings
import java.security.MessageDigest
import java.util.TimeZone

/** Every screen the app can show. Child screens are landscape; adult screens rotate freely (UX-04). */
sealed interface Screen {
    val child: Boolean get() = true
    data object Welcome : Screen { override val child = false }
    data object WhoIsPlaying : Screen
    data class Hub(val profileId: String) : Screen
    data class Play(val profileId: String, val gameId: String, val scored: Boolean) : Screen
    data class Reward(val profileId: String, val result: GameFinish) : Screen
    data class Stickers(val profileId: String) : Screen
    data object AdultHome : Screen { override val child = false }
    data class ProfileDetail(val profileId: String) : Screen { override val child = false }
    data class TargetEditor(val profileId: String, val targetId: String?) : Screen { override val child = false }
    data class Progress(val profileId: String) : Screen { override val child = false }
    data object BulkAdd : Screen { override val child = false }
    data object GroupOverview : Screen { override val child = false }
    data object DeviceSettings : Screen { override val child = false }
    data object About : Screen { override val child = false }
    data class CustomWords(val profileId: String) : Screen { override val child = false }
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
        stack.add(if (repo.setting(Settings.SETUP_DONE) == null) Screen.Welcome else Screen.WhoIsPlaying)
    }

    fun changed() { version++ }

    fun go(s: Screen) { stack.add(s) }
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

    fun applyVolumes(p: Profile) { voice.voiceVolume = p.settings.voiceVolume; voice.effectsVolume = p.settings.effectsVolume }

    fun avatar(id: String) = pack.avatarById[id] ?: pack.avatars.first()

    // ---- home programme (the therapist's plan for practice at home, sent as a short code)
    fun weeklyAim(profileId: String): Int? = repo.setting("aim_days_$profileId")?.toIntOrNull()
    fun programmeNote(profileId: String): String? = repo.setting("plan_note_$profileId")

    /** The child's current sounds and settings as a programme to send home. */
    fun programmeFor(profile: Profile, daysPerWeek: Int, note: String) = HomeProgramme(
        repo.targets(profile.id).filter { it.active }.map { ProgrammeTarget(it.soundId, it.position, it.level, it.promptMode) },
        daysPerWeek, profile.settings.trialsPerGame, profile.settings.repetitions, note,
    )

    /**
     * Makes a received programme this child's current plan. Sounds already there are kept and updated, others are
     * switched off (never deleted, so history stays). Returns how many sounds were set.
     */
    fun applyProgramme(plan: HomeProgramme, profile: Profile): Int {
        val wanted = plan.targets.filter { pack.soundById[it.soundId]?.targetable == true }
        if (wanted.isEmpty()) return 0
        val existing = repo.targets(profile.id)
        for (t in existing) if (t.active && wanted.none { it.soundId == t.soundId && it.position == t.position }) repo.setTargetActive(t, false)
        for (w in wanted) {
            val t = existing.firstOrNull { it.soundId == w.soundId && it.position == w.position }
            if (t != null) repo.saveTarget(t.copy(level = w.level, promptMode = w.mode, active = true, endedAt = null))
            else repo.newTarget(profile.id, w.soundId, w.position, w.level, w.mode)
        }
        repo.saveProfile(profile.copy(settings = profile.settings.copy(trialsPerGame = plan.trialsPerGame, repetitions = plan.repetitions)))
        repo.setSetting("aim_days_" + profile.id, plan.daysPerWeek.toString())
        repo.setSetting("plan_note_" + profile.id, plan.note.ifEmpty { null })
        changed()
        return wanted.size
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

    /** Called by the store whenever it has checked what is owned. */
    fun setStorePlan(plan: Plan) {
        val before = repo.entitlements()
        repo.setStoreEntitlement(if (plan == Plan.FREE) null else Plans.entitlementType(plan))
        if (repo.entitlements() != before) changed()
    }

    fun entitlements() = Entitlements(flags, repo.entitlements())
}
