package com.example.speechpractice.core

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 3.3: moving profiles. Kept in step with ios/SpeechCore/Tests/SpeechCoreTests/ProfileMoveTests.swift.

/** Made with Python (hashlib PBKDF2, zlib raw deflate, cryptography AES-GCM), so both apps are checked against a third. */
internal const val MOVE_REFERENCE =
    "U1BNT1ZFAQAAA+gAAQIDBAUGBwgJCgsMDQ4PZGVmZ2hpamtsbW5vWuCCPDfZCfoeLsm76o5HJTelOwyog4APvnJZ+RuCP0/VkDOpoTY2z7d5JgDTnll3QTi0z2ngjhElwOr3" +
        "KHCMnQpO+djQ4QK3Y60xI9qLanVbMiszp5+4uvFS2ZMBt1jKyTnve+UDB64YiANRMx7fsZTHI1o2cvBflk5eav6wxfHMeMlU6C7XCVqEMgdQe9HW3gQ/mYei7R9fHXZfGXO78a8KRQ=="
internal const val MOVE_REFERENCE_JSON =
    "{\"type\":\"speech-practice-profiles\",\"format\":1,\"createdAt\":1765152000000,\"appVersion\":\"test\",\"recordings\":false," +
        "\"tables\":{\"profiles\":{\"columns\":[\"id\",\"nickname\"],\"rows\":[[\"p1\",\"Zoë\"]]}}}"

private fun bundle(): ProfileMove.Bundle {
    val tables = linkedMapOf<String, List<MoveRow>>(
        "profiles" to listOf(
            mapOf("id" to "a", "nickname" to "Alfie", "grp" to "Robins", "growth_level" to 2L, "archived_at" to null),
            mapOf("id" to "b", "nickname" to "Maya", "grp" to "Robins", "growth_level" to 0L, "archived_at" to null),
        ),
        "targets" to listOf(
            mapOf("id" to "ta", "profile_id" to "a", "sound_id" to "k", "started_at" to 100L, "ended_at" to null, "achieved_at" to null),
            mapOf("id" to "tb", "profile_id" to "b", "sound_id" to "s", "started_at" to 100L, "ended_at" to null, "achieved_at" to null),
        ),
        "custom_items" to listOf(
            mapOf("id" to "c-shared", "profile_id" to null, "text" to "kite"),
            mapOf("id" to "c-b", "profile_id" to "b", "text" to "sun"),
        ),
        "sessions" to listOf(mapOf("id" to "s1", "game_id" to "ladder"), mapOf("id" to "s2", "game_id" to "pairs")),
        "session_players" to listOf(
            mapOf("session_id" to "s1", "seat" to 0L, "profile_id" to "a"),
            mapOf("session_id" to "s1", "seat" to 1L, "profile_id" to "b"),
            mapOf("session_id" to "s2", "seat" to 0L, "profile_id" to "b"),
        ),
        "trials" to listOf(
            mapOf("id" to "r1", "session_id" to "s1", "profile_id" to "a", "target_id" to "ta", "custom_item_id" to "c-shared"),
            mapOf("id" to "r2", "session_id" to "s1", "profile_id" to "b", "target_id" to "tb", "custom_item_id" to null),
            mapOf("id" to "r3", "session_id" to "s2", "profile_id" to "b", "target_id" to "tb", "custom_item_id" to null),
        ),
        "new_words_checks" to listOf(mapOf("id" to "n1", "profile_id" to "a", "target_id" to "ta")),
        "target_history" to listOf(mapOf("id" to "h1", "profile_id" to "a", "target_id" to "ta", "description" to "Targets updated")),
        "handover_notes" to listOf(mapOf("id" to "o1", "profile_id" to "a", "text" to "Mirror cue for /k/ – “café”")),
        "reward_state" to listOf(mapOf("profile_id" to "a", "data" to "{\"stars\":5}", "updated_at" to 1L)),
    )
    return ProfileMove.Bundle(1_765_152_000_000L, "1.0.0 (9)", tables)
}

private fun profile(id: String, name: String, archived: Long? = null) = Profile(id, name, "fox", createdAt = 0, updatedAt = 0, archivedAt = archived)

class ProfileMoveTest {
    @Test
    fun opensAFileMadeElsewhere() {
        val data = Base64.getDecoder().decode(MOVE_REFERENCE)
        assertEquals(MOVE_REFERENCE_JSON, ProfileMove.open(data, "café-123"))
        assertFailsWith<ProfileMove.WrongPassword> { ProfileMove.open(data, "cafe-123") }
        val b = ProfileMove.fromJson(ProfileMove.open(data, "café-123"))
        assertEquals(listOf("Zoë"), b.names())
    }

    @Test
    fun lockAndUnlock() {
        val json = ProfileMove.toJson(bundle())
        val data = ProfileMove.seal(json, "secret1", iterations = 1000)
        assertEquals(json, ProfileMove.open(data, "secret1"))
        assertFailsWith<ProfileMove.WrongPassword> { ProfileMove.open(data, "secret2") }
        // Any change to the file, header included, is caught.
        for (i in listOf(8, 20, data.size - 1)) {
            val bad = data.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertFailsWith<ProfileMove.WrongPassword> { ProfileMove.open(bad, "secret1") }
        }
        assertFailsWith<ProfileMove.NotAFile> { ProfileMove.open("hello, this is a text file with nothing in it at all".toByteArray(), "secret1") }
        assertFailsWith<ProfileMove.NotAFile> { ProfileMove.open(ByteArray(10), "secret1") }
        // A newer format is refused with a helpful message.
        assertFailsWith<ProfileMove.TooNew> { ProfileMove.open(data.copyOf().also { it[6] = 2 }, "secret1") }
        // The same contents locked twice look different (random salt and nonce).
        assertNotEquals(data.toList(), ProfileMove.seal(json, "secret1", iterations = 1000).toList())
    }

    @Test
    fun jsonKeepsEveryValue() {
        val b = bundle()
        val back = ProfileMove.fromJson(ProfileMove.toJson(b))
        assertEquals(b.createdAt, back.createdAt)
        assertEquals("1.0.0 (9)", back.appVersion)
        for (t in ProfileMove.TABLES) assertEquals(b.tables[t].orEmpty(), back.tables[t].orEmpty(), t)
        assertEquals(listOf("Alfie", "Maya"), back.names())
        assertFailsWith<ProfileMove.NotAFile> { ProfileMove.fromJson("{\"type\":\"something else\"}") }
        assertFailsWith<ProfileMove.NotAFile> { ProfileMove.fromJson("not json") }
        assertFailsWith<ProfileMove.TooNew> { ProfileMove.fromJson("{\"type\":\"speech-practice-profiles\",\"format\":2,\"tables\":{}}") }
    }

    @Test
    fun oneChildsRecords() {
        val a = ProfileMove.childRows(bundle(), "a")
        assertEquals(listOf("a"), a["profiles"]!!.map { it["id"] })
        assertEquals(listOf("r1"), a["trials"]!!.map { it["id"] })
        // The shared game comes along, with only Alfie's seat; Maya's own game does not.
        assertEquals(listOf("s1"), a["sessions"]!!.map { it["id"] })
        assertEquals(listOf(0L), a["session_players"]!!.map { it["seat"] })
        // A shared custom word Alfie used comes along; Maya's own word does not.
        assertEquals(listOf("c-shared"), a["custom_items"]!!.map { it["id"] })
        assertEquals(1, a["handover_notes"]!!.size)
        assertEquals(1, a["reward_state"]!!.size)
        val b = ProfileMove.childRows(bundle(), "b")
        assertEquals(listOf("s1", "s2"), b["sessions"]!!.map { it["id"] })
        assertEquals(listOf("c-b"), b["custom_items"]!!.map { it["id"] })
        assertTrue(b["handover_notes"]!!.isEmpty())
    }

    @Test
    fun aCopyGetsNewIdsThatStillFitTogether() {
        var n = 0
        val copy = ProfileMove.asCopy(ProfileMove.childRows(bundle(), "a"), "Alfie") { "new${n++}" }
        val p = copy["profiles"]!!.single()
        assertEquals("Alfie (copy)", p["nickname"])
        val pid = p["id"]
        assertNotEquals("a", pid)
        val target = copy["targets"]!!.single()
        assertEquals(pid, target["profile_id"])
        val trial = copy["trials"]!!.single()
        assertNotEquals("r1", trial["id"])
        assertEquals(pid, trial["profile_id"])
        assertEquals(target["id"], trial["target_id"])
        assertEquals(copy["sessions"]!!.single()["id"], trial["session_id"])
        assertEquals(trial["session_id"], copy["session_players"]!!.single()["session_id"])
        assertEquals(copy["custom_items"]!!.single()["id"], trial["custom_item_id"])
        assertEquals(target["id"], copy["new_words_checks"]!!.single()["target_id"])
        assertEquals(target["id"], copy["target_history"]!!.single()["target_id"])
        assertEquals(pid, copy["reward_state"]!!.single()["profile_id"])
        // Everything else is kept as it was.
        assertEquals("Mirror cue for /k/ – “café”", copy["handover_notes"]!!.single()["text"])
        assertEquals("Long name her (copy)", ProfileMove.copyName("Long name here"))
        assertTrue(ProfileMove.copyName("Abcdefghijklmnopqrst").length <= Profile.MAX_NICKNAME)
    }

    @Test
    fun mergingMovesRecordsToTheChildHere() {
        val rows = ProfileMove.retarget(ProfileMove.childRows(bundle(), "a"), "here")
        assertEquals("here", rows["profiles"]!!.single()["id"])
        assertEquals("here", rows["trials"]!!.single()["profile_id"])
        assertEquals("here", rows["session_players"]!!.single()["profile_id"])
        assertEquals("r1", rows["trials"]!!.single()["id"])
    }

    @Test
    fun newestTargetsWin() {
        val local = listOf(Target("t", "a", "k", Position.INITIAL, Level.WORDS, startedAt = 500))
        assertTrue(ProfileMove.incomingTargetsNewer(local, listOf(mapOf("started_at" to 600L))))
        assertFalse(ProfileMove.incomingTargetsNewer(local, listOf(mapOf("started_at" to 400L, "ended_at" to null))))
        assertTrue(ProfileMove.incomingTargetsNewer(local, listOf(mapOf("started_at" to 400L, "achieved_at" to 700L))))
        assertFalse(ProfileMove.incomingTargetsNewer(local, emptyList()))
        assertTrue(ProfileMove.incomingTargetsNewer(emptyList(), listOf(mapOf("started_at" to 1L))))
    }

    @Test
    fun rewardsNeverGoDown() {
        val here = RewardState("a", stars = 40, stickers = listOf("x", "y"), completedGames = 9, currentWorld = 1, goalDays = setOf("2026-12-01"), equippedItem = "hat")
        val file = RewardState("old", stars = 55, stickers = listOf("x", "y", "z"), completedGames = 7, goalDays = setOf("2026-12-02"))
        val m = ProfileMove.mergeRewards(here, file)
        assertEquals("a", m.profileId)
        assertEquals(55, m.stars)
        assertEquals(listOf("x", "y", "z"), m.stickers)
        assertEquals(9, m.completedGames)
        assertEquals(1, m.currentWorld)
        assertEquals("hat", m.equippedItem)
        assertEquals(setOf("2026-12-01", "2026-12-02"), m.goalDays)
        val back = ProfileMove.mergeRewards(file.copy(profileId = "a"), here)
        assertEquals(55, back.stars)
        assertEquals(listOf("x", "y", "z"), back.stickers)
    }

    @Test
    fun rewardsTravelInTheirOwnForm() {
        val r = RewardState(
            "a", stars = 12, stickers = listOf("s1", "s2"), completedGames = 3, currentWorld = 1, equippedItem = "hat",
            goalDays = setOf("2026-12-02", "2026-12-01"), placements = listOf(StickerPlacement("s1", 0.25f, 0.5f, 1)), stickerDay = "2026-12-02", stickersToday = 2,
        )
        val row = ProfileMove.rewardRow(r, 99L)
        assertEquals("a", row["profile_id"])
        assertEquals(99L, row["updated_at"])
        assertEquals(
            "{\"stars\":12,\"stickers\":[\"s1\",\"s2\"],\"completedGames\":3,\"currentWorld\":1,\"equippedItem\":\"hat\",\"goalDays\":[\"2026-12-01\",\"2026-12-02\"]," +
                "\"placements\":[{\"sticker\":\"s1\",\"x\":0.25,\"y\":0.5,\"page\":1}],\"stickerDay\":\"2026-12-02\",\"stickersToday\":2}",
            row["data"],
        )
        assertEquals(r.copy(profileId = "b"), ProfileMove.rewardsFrom(row, "b"))
        // Written by the other app, or partly missing: still read.
        val other = mapOf("data" to "{\"stars\":4,\"placements\":[{\"sticker\":\"x\",\"x\":1,\"y\":0,\"page\":0},{\"s\":\"old\"}]}")
        val o = ProfileMove.rewardsFrom(other, "c")
        assertEquals(4, o.stars)
        assertEquals(listOf(StickerPlacement("x", 1f, 0f, 0)), o.placements)
        assertEquals(RewardState("d"), ProfileMove.rewardsFrom(mapOf("data" to "not json"), "d"))
    }

    @Test
    fun findsTheSameChild() {
        val here = listOf(profile("x", "Sam"), profile("a", "Alfred"), profile("y", "maya ", archived = 5))
        assertEquals("a", ProfileMove.match(mapOf("id" to "a", "nickname" to "Alfie"), here)?.id)
        assertEquals("x", ProfileMove.match(mapOf("id" to "q", "nickname" to " SAM"), here)?.id)
        assertNull(ProfileMove.match(mapOf("id" to "q", "nickname" to "Maya"), here))
        assertNull(ProfileMove.match(mapOf("id" to "q", "nickname" to "Zoe"), here))
    }

    @Test
    fun wordsAndNames() {
        assertEquals("Use at least 6 letters or numbers.", ProfileMove.passwordProblem("abc", "abc"))
        assertEquals("The two passwords are different.", ProfileMove.passwordProblem("abcdef", "abcdeg"))
        assertNull(ProfileMove.passwordProblem("abcdef", "abcdef"))
        assertEquals("Alfie-8-Dec-2026.speechprofile", ProfileMove.fileName(listOf("Alfie"), null, "2026-12-08"))
        assertEquals("Year-1-Robins-8-Dec-2026.speechprofile", ProfileMove.fileName(listOf("A", "B"), "Year 1 Robins", "2026-12-08"))
        assertEquals("2-children-8-Dec-2026.speechprofile", ProfileMove.fileName(listOf("A", "B"), null, "2026-12-08"))
        assertEquals("2 children: Alfie and Maya. 3 words practised. Made on 8 Dec 2025.", ProfileMove.describe(bundle(), 0))
        assertEquals("Moved from another device", ProfileMove.historyLine(merged = false, copy = false))
    }
}
