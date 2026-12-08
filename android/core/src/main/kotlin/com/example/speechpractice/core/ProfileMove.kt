package com.example.speechpractice.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Moving children to another device (Update Brief 4, 3.3). One child, several or a whole group go into a single file
 * locked with a password the adult chooses: their profile, targets and target history, sessions and trials, new words
 * checks, handover notes, custom words and rewards. The file works between iPhone, iPad and Android.
 *
 * The file: "SPMOVE", format 1, PBKDF2-HMAC-SHA256 iterations (4 bytes), salt (16), nonce (12), then AES-256-GCM of the
 * compressed (raw deflate) JSON, with the header as authenticated data. The JSON holds rows of the database tables as
 * columns and values, so both apps read and write them the same way.
 *
 * Nothing is ever deleted on the receiving device: rows are only added, and on a merge the older targets are ended
 * (kept, with their data) rather than replaced.
 */
/** One database row in a profile file: column name to value (String, Long, Double or null). */
typealias MoveRow = Map<String, Any?>

/** Rows by table name. */
typealias MoveTables = Map<String, List<MoveRow>>

object ProfileMove {
    const val EXTENSION = "speechprofile"
    const val MIN_PASSWORD = 6
    const val ITERATIONS = 310_000
    const val FORMAT = 1
    private val MAGIC = "SPMOVE".toByteArray(Charsets.US_ASCII)
    private const val HEADER = 6 + 1 + 4 + 16 + 12
    /** A file asking for more than this is not one of ours (and would take minutes to open). */
    private const val MAX_ITERATIONS = 5_000_000

    /** The tables that hold a child's records, in the order they are added. */
    val TABLES = listOf(
        "profiles", "targets", "target_history", "custom_items", "sessions", "session_players", "trials",
        "new_words_checks", "handover_notes", "reward_state",
    )

    /** Which columns hold ids, and what kind of record each points to (for "Keep as a copy", which gives new ids). */
    val IDS: Map<String, Map<String, String>> = mapOf(
        "profiles" to mapOf("id" to "profile"),
        "targets" to mapOf("id" to "target", "profile_id" to "profile"),
        "target_history" to mapOf("id" to "history", "profile_id" to "profile", "target_id" to "target"),
        "custom_items" to mapOf("id" to "custom", "profile_id" to "profile"),
        "sessions" to mapOf("id" to "session"),
        "session_players" to mapOf("session_id" to "session", "profile_id" to "profile"),
        "trials" to mapOf("id" to "trial", "session_id" to "session", "profile_id" to "profile", "target_id" to "target", "custom_item_id" to "custom"),
        "new_words_checks" to mapOf("id" to "check", "profile_id" to "profile", "target_id" to "target"),
        "handover_notes" to mapOf("id" to "note", "profile_id" to "profile"),
        "reward_state" to mapOf("profile_id" to "profile"),
    )

    class NotAFile : Exception("This isn't a Speech Practice profile file.")
    class WrongPassword : Exception("The password doesn't match this file.")
    class TooNew : Exception("This file was made by a newer version of the app. Update the app, then try again.")

    /** What a file holds. [tables] maps a table name to its rows (column name to value: String, Long, Double or null). */
    class Bundle(val createdAt: Long, val appVersion: String, val tables: MoveTables) {
        val children: List<MoveRow> get() = tables["profiles"].orEmpty()
        fun names(): List<String> = children.map { it["nickname"] as? String ?: "" }
    }

    // ---------------------------------------------------------------- password and file name

    /** Why a password can't be used, or null when it is fine. */
    fun passwordProblem(password: String, confirm: String): String? = when {
        password.length < MIN_PASSWORD -> "Use at least $MIN_PASSWORD letters or numbers."
        password != confirm -> "The two passwords are different."
        else -> null
    }

    /** "Alfie-8-Dec-2026.speechprofile", "Year-1-Robins-8-Dec-2026.speechprofile" or "3-children-…". */
    fun fileName(names: List<String>, group: String?, today: String): String {
        val who = when {
            group != null -> group
            names.size == 1 -> names[0]
            else -> "${names.size} children"
        }
        val safe = who.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').ifEmpty { "children" }
        return "$safe-${SetupText.date(today).replace(' ', '-')}.$EXTENSION"
    }

    // ---------------------------------------------------------------- JSON

    fun toJson(b: Bundle): String {
        val tables = LinkedHashMap<String, Any?>()
        for (t in TABLES) {
            val rows = b.tables[t].orEmpty()
            val columns = rows.flatMap { it.keys }.distinct()
            tables[t] = mapOf("columns" to columns, "rows" to rows.map { r -> columns.map { r[it] } })
        }
        return MiniJson.write(
            mapOf(
                "type" to "speech-practice-profiles", "format" to FORMAT, "createdAt" to b.createdAt, "appVersion" to b.appVersion,
                "recordings" to false, "tables" to tables,
            ),
        )
    }

    @Suppress("UNCHECKED_CAST")
    fun fromJson(text: String): Bundle {
        val m = try { MiniJson.parse(text) as Map<String, Any?> } catch (e: Exception) { throw NotAFile() }
        if (m["type"] != "speech-practice-profiles") throw NotAFile()
        if (((m["format"] as? Number)?.toInt() ?: 0) > FORMAT) throw TooNew()
        val tables = m["tables"] as? Map<String, Any?> ?: throw NotAFile()
        val out = LinkedHashMap<String, List<MoveRow>>()
        for (t in TABLES) {
            val tm = tables[t] as? Map<String, Any?> ?: continue
            val columns = (tm["columns"] as? List<Any?>)?.map { it as String } ?: throw NotAFile()
            out[t] = (tm["rows"] as? List<Any?> ?: throw NotAFile()).map { r ->
                val values = r as? List<Any?> ?: throw NotAFile()
                if (values.size != columns.size) throw NotAFile()
                columns.zip(values).toMap()
            }
        }
        return Bundle((m["createdAt"] as? Number)?.toLong() ?: 0L, m["appVersion"] as? String ?: "", out)
    }

    // ---------------------------------------------------------------- the locked file

    private val random = SecureRandom()
    fun randomBytes(n: Int) = ByteArray(n).also { random.nextBytes(it) }

    private fun key(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    /** Locks [json] with [password]. Salt and nonce are random unless given (tests). */
    fun seal(json: String, password: String, iterations: Int = ITERATIONS, salt: ByteArray = randomBytes(16), nonce: ByteArray = randomBytes(12)): ByteArray {
        require(salt.size == 16 && nonce.size == 12)
        val header = ByteBuffer.allocate(HEADER).put(MAGIC).put(FORMAT.toByte()).putInt(iterations).put(salt).put(nonce).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, nonce))
        cipher.updateAAD(header)
        return header + cipher.doFinal(deflate(json.toByteArray(Charsets.UTF_8)))
    }

    /** Unlocks a file made by [seal]: the JSON inside. */
    fun open(data: ByteArray, password: String): String {
        if (data.size < HEADER + 16 || !data.copyOfRange(0, 6).contentEquals(MAGIC)) throw NotAFile()
        val b = ByteBuffer.wrap(data)
        b.position(6)
        if (b.get().toInt() > FORMAT) throw TooNew()
        val iterations = b.int
        if (iterations < 1 || iterations > MAX_ITERATIONS) throw NotAFile()
        val salt = ByteArray(16).also { b.get(it) }
        val nonce = ByteArray(12).also { b.get(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, nonce))
        cipher.updateAAD(data, 0, HEADER)
        val plain = try { cipher.doFinal(data, HEADER, data.size - HEADER) } catch (e: AEADBadTagException) { throw WrongPassword() }
        return try { String(inflate(plain), Charsets.UTF_8) } catch (e: Exception) { throw NotAFile() }
    }

    /** Raw deflate (no zlib header), which Apple's Compression framework reads and writes too. */
    fun deflate(bytes: ByteArray): ByteArray {
        val d = Deflater(Deflater.BEST_COMPRESSION, true)
        d.setInput(bytes)
        d.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (!d.finished()) out.write(buf, 0, d.deflate(buf))
        d.end()
        return out.toByteArray()
    }

    fun inflate(bytes: ByteArray): ByteArray {
        val i = Inflater(true)
        i.setInput(bytes + 0) // the extra byte the "nowrap" mode may ask for
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (!i.finished()) {
            val n = i.inflate(buf)
            if (n == 0 && (i.needsInput() || i.needsDictionary())) break
            out.write(buf, 0, n)
        }
        val done = i.finished()
        i.end()
        if (!done) throw NotAFile()
        return out.toByteArray()
    }

    // ---------------------------------------------------------------- one child's records

    /**
     * The rows that belong to one child in a file: their own records, the games they played (with only their own seats)
     * and any shared custom words their trials used.
     */
    fun childRows(b: Bundle, profileId: String): MoveTables {
        fun own(t: String) = b.tables[t].orEmpty().filter { it["profile_id"] == profileId }
        val trials = own("trials")
        val seats = own("session_players")
        val sessionIds = (trials.map { it["session_id"] } + seats.map { it["session_id"] }).toSet()
        val customIds = trials.mapNotNull { it["custom_item_id"] }.toSet()
        return linkedMapOf(
            "profiles" to b.tables["profiles"].orEmpty().filter { it["id"] == profileId },
            "targets" to own("targets"),
            "target_history" to own("target_history"),
            "custom_items" to b.tables["custom_items"].orEmpty().filter { it["profile_id"] == profileId || it["id"] in customIds },
            "sessions" to b.tables["sessions"].orEmpty().filter { it["id"] in sessionIds },
            "session_players" to seats,
            "trials" to trials,
            "new_words_checks" to own("new_words_checks"),
            "handover_notes" to own("handover_notes"),
            "reward_state" to own("reward_state"),
        )
    }

    /** "Keep as a copy": every record gets a new id (so nothing clashes with the child already here) and a new name. */
    fun asCopy(rows: MoveTables, nickname: String, newId: () -> String): MoveTables {
        val ids = HashMap<Pair<String, Any>, String>()
        fun swap(kind: String, v: Any?): Any? = if (v == null) null else ids.getOrPut(kind to v) { newId() }
        return rows.mapValues { (table, list) ->
            val cols = IDS[table].orEmpty()
            list.map { r ->
                val m = LinkedHashMap(r)
                for ((c, kind) in cols) if (c in m) m[c] = swap(kind, m[c])
                if (table == "profiles") m["nickname"] = copyName(nickname)
                m
            }
        }
    }

    fun copyName(nickname: String) = nickname.trim().take(Profile.MAX_NICKNAME - 7).trim() + " (copy)"

    /** For a merge into a child here with a different id: the file's records are moved over to [localId]. */
    fun retarget(rows: MoveTables, localId: String): MoveTables {
        val from = rows["profiles"]?.firstOrNull()?.get("id") ?: return rows
        if (from == localId) return rows
        return rows.mapValues { (table, list) ->
            list.map { r ->
                val m = LinkedHashMap(r)
                if (m["profile_id"] == from) m["profile_id"] = localId
                if (table == "profiles" && m["id"] == from) m["id"] = localId
                m
            }
        }
    }

    /**
     * True when the file's targets were set more recently than the targets already here ("keep the newest targets"):
     * the latest time a target was started, ended or marked as achieved, on each side.
     */
    fun incomingTargetsNewer(local: List<Target>, incoming: List<MoveRow>): Boolean {
        val mine = local.maxOfOrNull { maxOf(it.startedAt, it.endedAt ?: 0L, it.achievedAt ?: 0L) } ?: return true
        val theirs = incoming.maxOfOrNull { r -> listOf("started_at", "ended_at", "achieved_at").maxOf { (r[it] as? Number)?.toLong() ?: 0L } } ?: return false
        return theirs > mine
    }

    /**
     * Rewards travel in their own plain form (the two apps store them a little differently): a "reward_state" row whose
     * data is this JSON.
     */
    fun rewardRow(r: RewardState, updatedAt: Long): MoveRow = linkedMapOf(
        "profile_id" to r.profileId,
        "data" to MiniJson.write(
            linkedMapOf(
                "stars" to r.stars, "stickers" to r.stickers, "completedGames" to r.completedGames, "currentWorld" to r.currentWorld,
                "equippedItem" to r.equippedItem, "goalDays" to r.goalDays.sorted(),
                "placements" to r.placements.map { linkedMapOf("sticker" to it.sticker, "x" to it.x.toDouble(), "y" to it.y.toDouble(), "page" to it.page) },
                "stickerDay" to r.stickerDay, "stickersToday" to r.stickersToday,
            ),
        ),
        "updated_at" to updatedAt,
    )

    /** The rewards in a "reward_state" row from a file, for [profileId]. Anything missing or unreadable counts as none. */
    @Suppress("UNCHECKED_CAST")
    fun rewardsFrom(row: MoveRow, profileId: String): RewardState {
        val m = try { MiniJson.parse(row["data"] as? String ?: "{}") as? Map<String, Any?> } catch (e: Exception) { null } ?: emptyMap()
        fun n(k: String) = (m[k] as? Number)?.toInt() ?: 0
        fun strs(k: String) = (m[k] as? List<Any?>)?.mapNotNull { it as? String } ?: emptyList()
        return RewardState(
            profileId = profileId, stars = n("stars"), stickers = strs("stickers"), completedGames = n("completedGames"),
            currentWorld = n("currentWorld"), equippedItem = m["equippedItem"] as? String, goalDays = strs("goalDays").toSet(),
            placements = (m["placements"] as? List<Any?>).orEmpty().mapNotNull { p ->
                val pm = p as? Map<String, Any?> ?: return@mapNotNull null
                val sticker = pm["sticker"] as? String ?: return@mapNotNull null
                StickerPlacement(sticker, (pm["x"] as? Number)?.toFloat() ?: 0.5f, (pm["y"] as? Number)?.toFloat() ?: 0.5f, (pm["page"] as? Number)?.toInt() ?: 0)
            },
            stickerDay = m["stickerDay"] as? String, stickersToday = n("stickersToday"),
        )
    }

    /**
     * Rewards after a merge. Rewards are for effort and never go down: the fuller sticker book is kept whole (its
     * stickers and where they are placed), with the higher star and game counts and every goal day from both.
     */
    fun mergeRewards(local: RewardState, incoming: RewardState): RewardState {
        val keep = if (incoming.stars > local.stars || (incoming.stars == local.stars && incoming.stickers.size > local.stickers.size)) incoming else local
        return keep.copy(
            profileId = local.profileId,
            stars = maxOf(local.stars, incoming.stars),
            completedGames = maxOf(local.completedGames, incoming.completedGames),
            currentWorld = local.currentWorld,
            equippedItem = local.equippedItem ?: incoming.equippedItem,
            goalDays = local.goalDays + incoming.goalDays,
            stickerDay = local.stickerDay,
            stickersToday = local.stickersToday,
        )
    }

    /** Which child here a child in the file is: the same child moved before (same id), or one with the same name. */
    fun match(child: MoveRow, here: List<Profile>): Profile? {
        val id = child["id"] as? String
        here.firstOrNull { it.id == id }?.let { return it }
        val name = (child["nickname"] as? String)?.trim()?.lowercase() ?: return null
        return here.firstOrNull { it.archivedAt == null && it.nickname.trim().lowercase() == name }
    }

    /** History lines added to the child's records on the receiving device. */
    fun historyLine(merged: Boolean, copy: Boolean) = when {
        merged -> "Progress merged from another device"
        copy -> "Copied from another device"
        else -> "Moved from another device"
    }

    /** What the file holds, for the screen before importing: "2 children: Alfie and Maya. Made on 8 Dec 2026." */
    fun describe(b: Bundle, tzOffsetMin: Int): String {
        val names = b.names()
        val who = when (names.size) {
            0 -> "No children"
            1 -> "1 child: ${names[0]}"
            else -> "${names.size} children: " + names.dropLast(1).joinToString(", ") + " and " + names.last()
        }
        val words = b.tables["trials"].orEmpty().size
        return "$who. $words words practised" + if (b.createdAt > 0) ". Made on ${SetupText.date(Dates.localDay(b.createdAt, tzOffsetMin))}." else "."
    }
}
