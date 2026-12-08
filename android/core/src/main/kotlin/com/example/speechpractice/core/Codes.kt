package com.example.speechpractice.core

/**
 * Codes that travel between devices as a QR code or as text to type in (Update Brief 4, 1.1). Everything is packed into
 * bits, written in Crockford base32 (digits and capital letters without I, L, O and U, so a code is easy to read out and
 * type) and checked with a CRC, so a mistyped code is refused rather than misread. Kept in step with
 * ios/SpeechCore/Codes.swift: the same bits, so a code made on one app reads the same on the other.
 *
 * - `SP2-…` a therapist's setup code ([SetupCode] version 2).
 * - `SPR-…` a progress summary for the therapist ([ProgressSummary]).
 * - `SP1-…` the older home programme code ([HomeProgramme]), still read.
 */
object Codes {
    const val SETUP_PREFIX = "SP2"
    const val SUMMARY_PREFIX = "SPR"
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    /** Sounds by number. Append only, so a code made today reads the same in every later version. Others are spelled out. */
    val SOUNDS = listOf("k", "g", "t", "d", "f", "v", "s", "z", "sh", "ch", "j", "l", "r", "th", "dh", "p", "b", "m", "n", "ng", "h", "w", "y", "zh", "sclusters")
    private const val ESCAPE = 31
    private val EPOCH = Dates.dayNumber("2020-01-01")
    private val DAY = Regex("""\d{4}-\d{2}-\d{2}""")

    /** What a scanned or typed code turned out to be. */
    sealed interface Read {
        data class Setup(val code: SetupCode) : Read
        data class Summary(val summary: ProgressSummary) : Read
    }

    /** Reads any code, however it was pasted (spaces, dashes, line breaks, small letters, words around it). Null if none. */
    fun read(text: String): Read? {
        payload(text, SETUP_PREFIX)?.let { b -> decodeSetup(b)?.let { return Read.Setup(it) } }
        payload(text, SUMMARY_PREFIX)?.let { b -> decodeSummary(b)?.let { return Read.Summary(it) } }
        HomeProgramme.decode(text)?.let { return Read.Setup(SetupCode.fromHomeProgramme(it)) }
        return null
    }

    /** A child's (or the therapist's draft's) active sounds and settings as a setup code. Hidden words stay on the device. */
    fun setupFrom(
        targets: List<Target>, settings: ProfileSettings, listening: ListeningPlan?, note: String = "", therapistName: String = "", reviewDate: String? = null,
    ) = SetupCode(
        targets = targets.filter { it.active }.take(Target.MAX_ACTIVE).map {
            SetupTarget(it.soundId, it.position, it.level, it.promptMode, it.syllables, it.excludedSounds, it.carrierStemId, it.weight, it.listenFirst)
        },
        listening = listening?.takeIf { it.ready }?.let { SetupListening(it.sounds, it.places, it.choices) },
        trialsPerGame = settings.trialsPerGame, repetitions = settings.repetitions, dailyGoal = settings.dailyGoal, scoringButtons = settings.scoringButtons,
        note = note.trim().take(SetupCode.MAX_NOTE), therapistName = therapistName.trim().take(SetupCode.MAX_NAME), reviewDate = reviewDate?.takeIf { DAY.matches(it) },
    )

    // ---- setup code (version 2)

    fun encodeSetup(c: SetupCode): String {
        val w = BitWriter()
        w.bits(2, 4)
        w.bits((c.trialsPerGame.coerceIn(10, 50) - 10) / 5, 4)
        w.bits(c.repetitions.coerceIn(1, 5) - 1, 3)
        w.bits(c.dailyGoal.coerceIn(20, 200), 8)
        w.flag(c.scoringButtons == ScoringMode.TWO)
        w.bits(c.daysPerWeek?.coerceIn(1, 7) ?: 0, 3)
        val targets = c.targets.take(Target.MAX_ACTIVE)
        w.bits(targets.size, 3)
        for (t in targets) {
            sound(w, t.soundId)
            w.bits(t.position.ordinal, 2)
            w.bits(t.level.ordinal, 3)
            w.flag(t.mode == PromptMode.SAY_IT_YOURSELF)
            w.bits(t.syllables.filter { it in 1..4 }.fold(0) { m, s -> m or (1 shl (s - 1)) }, 4)
            val excluded = t.excludedSounds.sorted().take(15)
            w.bits(excluded.size, 4)
            excluded.forEach { sound(w, it) }
            w.flag(t.carrierStemId != null)
            t.carrierStemId?.let { str(w, it, 4) }
            w.flag(t.weight >= 2)
            w.flag(t.listenFirst)
        }
        val l = c.listening
        w.flag(l != null)
        if (l != null) {
            val sounds = l.sounds.take(ListeningRules.MAX_SOUNDS)
            w.bits(sounds.size, 3)
            sounds.forEach { sound(w, it) }
            w.bits(ListeningRules.places.foldIndexed(0) { i, m, p -> if (p in l.places) m or (1 shl i) else m }, 4)
            w.bits(l.choices.coerceIn(2, 5), 3)
        }
        val review = c.reviewDate?.takeIf { DAY.matches(it) }?.let { (Dates.dayNumber(it) - EPOCH).coerceIn(0, 65535).toInt() }
        w.flag(review != null)
        review?.let { w.bits(it, 16) }
        str(w, c.therapistName.trim(), 6)
        str(w, c.note.trim(), 10)
        return text(SETUP_PREFIX, w.bytes())
    }

    fun decodeSetup(bytes: ByteArray): SetupCode? = try {
        val r = BitReader(bytes)
        if (r.bits(4) != 2) throw IllegalArgumentException("not version 2")
        val trials = 10 + 5 * r.bits(4)
        val reps = r.bits(3) + 1
        val goal = r.bits(8)
        val two = r.flag()
        val days = r.bits(3)
        val targets = ArrayList<SetupTarget>()
        repeat(r.bits(3)) {
            val sound = sound(r)
            val pos = Position.entries.getOrNull(r.bits(2))
            val level = Level.entries.getOrNull(r.bits(3))
            val mode = if (r.flag()) PromptMode.SAY_IT_YOURSELF else PromptMode.LISTEN_AND_COPY
            val mask = r.bits(4)
            val excluded = List(r.bits(4)) { sound(r) }.toSet()
            val stem = if (r.flag()) str(r, 4) else null
            val weight = if (r.flag()) 2 else 1
            val listenFirst = r.flag()
            if (pos != null && level != null) {
                targets += SetupTarget(sound, pos, level, mode, (1..4).filter { mask and (1 shl (it - 1)) != 0 }.toSet(), excluded, stem, weight, listenFirst)
            }
        }
        val listening = if (r.flag()) {
            val sounds = List(r.bits(3)) { sound(r) }
            val mask = r.bits(4)
            val places = ListeningRules.places.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.toSet().ifEmpty { setOf("initial") }
            SetupListening(sounds, places, r.bits(3).coerceIn(2, 5)).takeIf { sounds.size >= ListeningRules.MIN_SOUNDS }
        } else null
        val review = if (r.flag()) Dates.civil(EPOCH + r.bits(16)) else null
        val name = str(r, 6)
        val note = str(r, 10)
        // Anything after this was added by a newer version of the app and is left out.
        if (targets.isEmpty() && listening == null) null
        else {
            val s = ProfileSettings(trialsPerGame = trials, repetitions = reps, dailyGoal = goal).clamped()
            SetupCode(
                v = 2, targets = targets, listening = listening, trialsPerGame = s.trialsPerGame, repetitions = s.repetitions,
                dailyGoal = s.dailyGoal, scoringButtons = if (two) ScoringMode.TWO else ScoringMode.THREE, daysPerWeek = days.takeIf { it in 1..7 },
                note = note, therapistName = name, reviewDate = review,
            )
        }
    } catch (e: IllegalArgumentException) {
        null
    }

    // ---- progress summary

    fun encodeSummary(s: ProgressSummary): String {
        val w = BitWriter()
        w.bits(1, 4)
        w.bits(day(s.fromDay), 16)
        w.bits(day(s.toDay), 16)
        val rows = s.rows.take(15)
        w.bits(rows.size, 4)
        for (row in rows) {
            sound(w, row.soundId)
            w.bits(row.position.ordinal, 2)
            w.bits(row.level.ordinal, 3)
            for (n in listOf(row.trials, row.scored, row.correct, row.withHelp, row.notYet)) w.bits(n.coerceIn(0, 16383), 14)
            w.bits(row.sessions.coerceIn(0, 1023), 10)
            w.bits(row.days.coerceIn(0, 511), 9)
            val c = row.check
            w.flag(c != null)
            if (c != null) {
                w.bits(day(c.day), 16)
                w.bits(c.correct.coerceIn(0, 15), 4)
                w.bits(c.scored.coerceIn(0, 15), 4)
            }
        }
        return text(SUMMARY_PREFIX, w.bytes())
    }

    fun decodeSummary(bytes: ByteArray): ProgressSummary? = try {
        val r = BitReader(bytes)
        if (r.bits(4) != 1) throw IllegalArgumentException("not version 1")
        val from = Dates.civil(EPOCH + r.bits(16))
        val to = Dates.civil(EPOCH + r.bits(16))
        val rows = List(r.bits(4)) {
            val sound = sound(r)
            val pos = Position.entries.getOrNull(r.bits(2)) ?: throw IllegalArgumentException("position")
            val level = Level.entries.getOrNull(r.bits(3)) ?: throw IllegalArgumentException("level")
            val n = List(5) { r.bits(14) }
            val sessions = r.bits(10)
            val days = r.bits(9)
            val check = if (r.flag()) ProgressSummary.CheckLine(Dates.civil(EPOCH + r.bits(16)), r.bits(4), r.bits(4)) else null
            ProgressSummary.Row(sound, pos, level, n[0], n[1], n[2], n[3], n[4], sessions, days, check)
        }
        ProgressSummary(from, to, rows)
    } catch (e: IllegalArgumentException) {
        null
    }

    // ---- text form

    /** "SP2-ABCD-EFGH-…": the payload, its CRC, in base32, in groups of four. */
    private fun text(prefix: String, payload: ByteArray): String {
        val crc = crc16(payload)
        val all = payload + byteArrayOf((crc shr 8).toByte(), crc.toByte())
        return prefix + "-" + base32(all).chunked(4).joinToString("-")
    }

    /** The checked payload after [prefix], or null when there is no such code or its check fails. */
    fun payload(text: String, prefix: String): ByteArray? {
        val up = text.uppercase().map { if (it.isWhitespace()) ' ' else it }.joinToString("")
        var start = up.indexOf(prefix)
        while (start >= 0) {
            // The code runs on while it is letters, digits, dashes or spaces; words after a space are dropped one by one until the check passes.
            var end = start + prefix.length
            while (end < up.length && (up[end].isLetterOrDigit() || up[end] == '-' || up[end] == ' ')) end++
            var run = up.substring(start + prefix.length, end).trim()
            while (true) {
                checked(run)?.let { return it }
                val cut = run.lastIndexOf(' ')
                if (cut < 0) break
                run = run.substring(0, cut).trim()
            }
            start = up.indexOf(prefix, start + 1)
        }
        return null
    }

    private fun checked(run: String): ByteArray? {
        val chars = run.filter { it != '-' && it != ' ' }.map { when (it) { 'O' -> '0'; 'I', 'L' -> '1'; else -> it } }
        if (chars.isEmpty() || chars.any { ALPHABET.indexOf(it) < 0 }) return null
        val bytes = unbase32(chars.joinToString(""))
        if (bytes.size < 3) return null
        val payload = bytes.copyOfRange(0, bytes.size - 2)
        val crc = ((bytes[bytes.size - 2].toInt() and 0xFF) shl 8) or (bytes[bytes.size - 1].toInt() and 0xFF)
        return if (crc16(payload) == crc) payload else null
    }

    fun base32(bytes: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0; var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF); bits += 8
            while (bits >= 5) { sb.append(ALPHABET[(buffer shr (bits - 5)) and 31]); bits -= 5 }
            buffer = buffer and ((1 shl bits) - 1)
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    private fun unbase32(s: String): ByteArray {
        val out = ArrayList<Byte>()
        var buffer = 0; var bits = 0
        for (ch in s) {
            buffer = (buffer shl 5) or ALPHABET.indexOf(ch); bits += 5
            if (bits >= 8) { out.add(((buffer shr (bits - 8)) and 0xFF).toByte()); bits -= 8 }
            buffer = buffer and ((1 shl bits) - 1)
        }
        return out.toByteArray()
    }

    /** CRC-16/CCITT-FALSE. */
    fun crc16(bytes: ByteArray): Int {
        var crc = 0xFFFF
        for (b in bytes) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) { crc = if (crc and 0x8000 != 0) ((crc shl 1) xor 0x1021) and 0xFFFF else (crc shl 1) and 0xFFFF }
        }
        return crc
    }

    // ---- pieces

    private fun day(s: String) = if (DAY.matches(s)) (Dates.dayNumber(s) - EPOCH).coerceIn(0, 65535).toInt() else 0

    private fun sound(w: BitWriter, id: String) {
        val i = SOUNDS.indexOf(id)
        if (i in 0 until ESCAPE) w.bits(i, 5) else { w.bits(ESCAPE, 5); str(w, id, 4) }
    }

    /** A sound number this version doesn't know (added later) reads as "?n", which no pack has, so it is left out when applied. */
    private fun sound(r: BitReader): String {
        val i = r.bits(5)
        return if (i == ESCAPE) str(r, 4) else SOUNDS.getOrNull(i) ?: "?$i"
    }

    /** UTF-8 text with its length in bytes first; cut at a character boundary if it is too long. */
    private fun str(w: BitWriter, s: String, lengthBits: Int) {
        var bytes = s.toByteArray(Charsets.UTF_8)
        val max = (1 shl lengthBits) - 1
        if (bytes.size > max) {
            var cut = max
            while (cut > 0 && (bytes[cut].toInt() and 0xC0) == 0x80) cut--
            bytes = bytes.copyOfRange(0, cut)
        }
        w.bits(bytes.size, lengthBits)
        for (b in bytes) w.bits(b.toInt() and 0xFF, 8)
    }

    private fun str(r: BitReader, lengthBits: Int): String {
        val n = r.bits(lengthBits)
        return String(ByteArray(n) { r.bits(8).toByte() }, Charsets.UTF_8)
    }

    private class BitWriter {
        private val out = ArrayList<Byte>()
        private var cur = 0
        private var n = 0
        fun bits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                cur = (cur shl 1) or ((value ushr i) and 1); n++
                if (n == 8) { out.add(cur.toByte()); cur = 0; n = 0 }
            }
        }
        fun flag(b: Boolean) = bits(if (b) 1 else 0, 1)
        fun bytes(): ByteArray { while (n != 0) bits(0, 1); return out.toByteArray() }
    }

    private class BitReader(private val data: ByteArray) {
        private var pos = 0
        fun bits(count: Int): Int {
            var v = 0
            repeat(count) {
                if (pos >= data.size * 8) throw IllegalArgumentException("code too short")
                v = (v shl 1) or ((data[pos / 8].toInt() shr (7 - pos % 8)) and 1); pos++
            }
            return v
        }
        fun flag() = bits(1) == 1
    }
}

/**
 * A summary of a child's practice for the therapist, small enough for a QR code on the report (Update Brief 4, 1.1).
 * It carries figures only: no name, no words, no notes.
 */
data class ProgressSummary(val fromDay: String, val toDay: String, val rows: List<Row>) {
    data class Row(
        val soundId: String, val position: Position, val level: Level,
        val trials: Int, val scored: Int, val correct: Int, val withHelp: Int, val notYet: Int,
        val sessions: Int, val days: Int, val check: CheckLine?,
    ) {
        val counts get() = Stats.Counts(trials, correct, withHelp, notYet, 0, trials - scored)
    }

    /** The latest new words check in the period. */
    data class CheckLine(val day: String, val correct: Int, val scored: Int)

    /** One line for each target, each figure on its own line under it (readable on a phone). */
    fun lines(pack: ContentPack): List<String> {
        val out = ArrayList<String>()
        out += "Practice from $fromDay to $toDay"
        if (rows.isEmpty()) out += "No practice in this period."
        for (r in rows) {
            val c = r.counts
            out += ""
            out += ReportHtml.targetLabel(pack, Target("", "", r.soundId, r.position, r.level, startedAt = 0))
            out += "${r.trials} words practised, ${r.scored} scored, in ${r.sessions} sessions on ${r.days} days"
            if (r.scored > 0) {
                out += "Correct: ${Stats.whole(c.pctCorrect())}"
                out += "With help: ${Stats.whole(c.pctWithHelp())}"
                out += "Not yet: ${Stats.whole(c.pctNotYet())}"
            }
            r.check?.let { out += "New words check (${it.day}): ${it.correct} of ${it.scored} correct" }
        }
        return out
    }

    companion object {
        /** Figures for each talking target with practice or a check in the period, in the order given. */
        fun build(targets: List<Target>, trials: List<Trial>, checks: List<NewWordsCheckResult>, fromDay: String, toDay: String): ProgressSummary {
            val inRange = trials.filter { it.localDay in fromDay..toDay && it.source != TrialSource.NEW_WORDS_CHECK }
            val checkRuns = NewWordsCheck.runs(checks.filter { it.localDay in fromDay..toDay })
            val rows = targets.filter { !ListeningRules.isListening(it.id) }.mapNotNull { t ->
                val tt = inRange.filter { it.targetId == t.id }
                val run = checkRuns.lastOrNull { it.targetId == t.id }
                if (tt.isEmpty() && run == null) return@mapNotNull null
                val c = Stats.counts(tt)
                ProgressSummary.Row(
                    t.soundId, t.position, t.level, c.total, c.scored, c.correct, c.withHelp, c.notYet, Stats.sessions(tt), Stats.practiceDays(tt),
                    run?.let { CheckLine(it.day, it.counts.correct, it.counts.scored) },
                )
            }
            return ProgressSummary(fromDay, toDay, rows)
        }
    }
}

/**
 * Applying a setup code to a child (Update Brief 4, 1.1). The code's sounds become the child's current sounds; nothing
 * is ever deleted. A sound the child already has at the same position and level carries on (with its history and its
 * hidden words); any other current sound is switched off and keeps its history; new ones start today.
 */
object SetupApply {
    data class Plan(
        /** Target rows to write: switched off, carried on or new. Every other target is left exactly as it is. */
        val save: List<Target>,
        /** Sounds in the code that this version of the app can't use (added in a later version). */
        val skipped: List<SetupTarget>,
        val settings: ProfileSettings,
        /** The new listening choices, or null to leave the child's as they are (the code has none). */
        val listening: ListeningPlan?,
    ) {
        val active get() = save.filter { it.active }
    }

    fun usable(pack: ContentPack, t: SetupTarget): Boolean {
        val s = pack.soundById[t.soundId] ?: return false
        if (!s.targetable) return false
        return if (s.cluster) t.position == Position.INITIAL && t.level != Level.ISOLATION else t.position in s.positionList
    }

    fun plan(
        pack: ContentPack, code: SetupCode, profileId: String, existing: List<Target>, settings: ProfileSettings, listening: ListeningPlan,
        now: Long, newId: () -> String,
    ): Plan {
        val wanted = code.targets.filter { usable(pack, it) }.distinctBy { it.soundId to it.position }.take(Target.MAX_ACTIVE)
        val used = HashSet<String>()
        val save = ArrayList<Target>()
        for (w in wanted) {
            val match = existing
                .filter { it.soundId == w.soundId && it.position == w.position && it.level == w.level && it.id !in used }
                .maxWithOrNull(compareBy<Target>({ it.active }, { it.startedAt }))
            val base = match ?: Target(newId(), profileId, w.soundId, w.position, w.level, startedAt = now)
            used += base.id
            save += base.copy(
                promptMode = w.mode, syllables = w.syllables, excludedSounds = w.excludedSounds, carrierStemId = w.carrierStemId,
                weight = w.weight.coerceIn(1, 2), listenFirst = w.listenFirst, active = true, endedAt = null, status = TargetStatus.ACTIVE,
            )
        }
        for (t in existing) if (t.active && t.id !in used) save += t.copy(active = false, endedAt = now)
        // Older home programme codes (version 1) don't carry a daily goal or scoring buttons, so those stay as they are.
        val s = settings.copy(
            trialsPerGame = code.trialsPerGame, repetitions = code.repetitions,
            dailyGoal = if (code.v >= 2) code.dailyGoal else settings.dailyGoal,
            scoringButtons = if (code.v >= 2) code.scoringButtons else settings.scoringButtons,
        ).clamped()
        val l = code.listening?.let { c ->
            val sounds = c.sounds.filter { pack.soundById[it]?.let { d -> d.targetable && !d.cluster } == true }.distinct().take(ListeningRules.MAX_SOUNDS)
            ListeningPlan(sounds, c.places.filter { it in ListeningRules.places }.toSet().ifEmpty { setOf("initial") }, c.choices.coerceIn(2, 5), listening.save)
                .takeIf { it.ready }
        }
        return Plan(save, code.targets.filter { !usable(pack, it) }, s, l)
    }
}

/** QR codes drawn for a PDF. The app makes the pattern (ZXing on Android, Core Image on iOS); this draws it. */
object Qr {
    /** Black squares on white with a four-square quiet margin, [sizeMm] wide. */
    fun svg(modules: List<BooleanArray>, sizeMm: Int): String {
        val n = modules.size
        val q = 4
        val total = n + 2 * q
        val d = StringBuilder()
        for (y in 0 until n) for (x in 0 until n) if (modules[y].getOrElse(x) { false }) d.append("M${x + q} ${y + q}h1v1h-1z")
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 $total $total\" width=\"${sizeMm}mm\" height=\"${sizeMm}mm\" shape-rendering=\"crispEdges\">" +
            "<rect width=\"$total\" height=\"$total\" fill=\"#fff\"/><path fill=\"#000\" d=\"$d\"/></svg>"
    }
}

/** Plain-English descriptions of a setup code, for the summary shown before it is applied and for the homework card. */
object SetupText {
    fun sound(pack: ContentPack, id: String) = pack.soundById[id]?.let { "/${it.ipa}/" } ?: id

    fun place(pos: Position) = when (pos) {
        Position.INITIAL -> "at the start of words"
        Position.MEDIAL -> "in the middle of words"
        Position.FINAL -> "at the end of words"
    }

    fun mode(m: PromptMode) = when (m) { PromptMode.LISTEN_AND_COPY -> "listen and copy"; PromptMode.SAY_IT_YOURSELF -> "say it yourself" }

    fun lengths(s: Set<Int>): String {
        val l = s.filter { it in 1..4 }.sorted()
        if (l.isEmpty()) return "word lengths to suit the child's age"
        val contiguous = l.last() - l.first() == l.size - 1
        val top = if (l.last() == 4) "4 or more" else "${l.last()}"
        return when {
            l.size == 1 -> if (l[0] == 4) "4 or more syllables" else if (l[0] == 1) "1 syllable" else "${l[0]} syllables"
            contiguous -> "${l.first()}–$top syllables".replace("–4 or more", " or more")
            else -> l.joinToString(", ") { if (it == 4) "4 or more" else "$it" } + " syllables"
        }
    }

    /** "/k/ at the start of words, single words, 1–2 syllables, listen and copy, …". Unknown sounds say so. */
    fun target(pack: ContentPack, t: SetupTarget): String {
        val s = pack.soundById[t.soundId] ?: return "A sound this version of the app doesn't have (${t.soundId}). Update the app to use it."
        val parts = mutableListOf(if (s.cluster) "/${s.ipa}/" else "/${s.ipa}/ ${place(t.position)}", ReportHtml.levelName(t.level))
        if (t.level != Level.ISOLATION) parts += lengths(t.syllables)
        parts += mode(t.mode)
        if (t.excludedSounds.isNotEmpty()) parts += "leaving out words with " + t.excludedSounds.sorted().joinToString(", ") { sound(pack, it) }
        if (t.level == Level.CARRIER) parts += t.carrierStemId?.let { id -> pack.carrierStems.firstOrNull { it.id == id }?.let { "the same phrase every time (\"${it.text}\")" } } ?: "mixed phrases"
        if (t.weight >= 2) parts += "extra practice"
        if (t.listenFirst) parts += "listen first"
        return parts.joinToString(", ")
    }

    fun listening(pack: ContentPack, l: SetupListening): String =
        "Listening: " + l.sounds.joinToString(", ") { sound(pack, it) } + ", " +
            ListeningRules.places.filter { it in l.places }.joinToString(", ") { ListeningRules.placeName(it).lowercase() } + ", ${l.choices} choices"

    fun settings(c: SetupCode): String = listOf(
        "${c.trialsPerGame} words per game",
        if (c.repetitions == 1) "say each word once" else "say each word ${c.repetitions} times",
        "daily goal of ${c.dailyGoal} words",
        if (c.scoringButtons == ScoringMode.THREE) "Correct / With help / Not yet buttons" else "Correct / Not yet buttons",
    ).joinToString(", ") + (c.daysPerWeek?.let { ", $it days a week" } ?: "")

    /** Every line of the summary, in order. */
    fun lines(pack: ContentPack, c: SetupCode): List<String> =
        c.targets.map { target(pack, it) } + listOfNotNull(c.listening?.let { listening(pack, it) }) + settings(c)

    private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    /** "2026-12-07" → "7 Dec 2026". */
    fun date(day: String): String {
        val p = day.split("-").mapNotNull { it.toIntOrNull() }
        if (p.size != 3 || p[1] !in 1..12) return day
        return "${p[2]} ${MONTHS[p[1] - 1]} ${p[0]}"
    }

    /** One example word on the homework card: its picture (a data: URL) or, without one, its emoji. */
    data class CardWord(val text: String, val imageSrc: String?, val emoji: String)

    private fun h(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** The printable A4 "homework card": the QR code, the code to type, the sounds in plain English with example pictures, and the note. */
    fun homeworkCard(appName: String, pack: ContentPack, c: SetupCode, codeText: String, qrSvg: String, examples: List<List<CardWord>>): String {
        val sb = StringBuilder()
        sb.append(
            """<!doctype html><html><head><meta charset="utf-8"><style>
            @page { size: A4; margin: 14mm; }
            body { font-family: -apple-system, Roboto, Helvetica, Arial, sans-serif; font-size: 12pt; color: #000; }
            h1 { font-size: 22pt; margin: 0 0 6pt; } h2 { font-size: 15pt; margin: 14pt 0 4pt; }
            .top { width: 100%; border-collapse: collapse; } .top td { vertical-align: top; padding: 0; }
            .qr { width: 64mm; text-align: center; } .code { font-family: Menlo, "Roboto Mono", monospace; font-size: 9.5pt; word-break: break-all; margin-top: 3pt; }
            .target { border: 1.5px solid #000; border-radius: 6pt; padding: 8pt 10pt; margin: 8pt 0; page-break-inside: avoid; }
            .word { display: inline-block; width: 30mm; text-align: center; margin: 6pt 4pt 0 0; vertical-align: top; font-size: 11pt; }
            .word img { width: 26mm; height: 26mm; object-fit: contain; } .emoji { font-size: 44pt; height: 26mm; line-height: 26mm; }
            .note { border: 1.5px dashed #000; border-radius: 6pt; padding: 8pt 10pt; margin-top: 12pt; font-size: 13pt; page-break-inside: avoid; }
            .foot { font-size: 9.5pt; margin-top: 16pt; border-top: 1px solid #000; padding-top: 4pt; }
            </style></head><body>""",
        )
        sb.append("<table class=top><tr><td><h1>Speech practice homework card</h1>")
        sb.append("<p>To set up practice in ${h(appName)}, open the grown-ups' area, choose your child, then <b>Scan or type a setup code</b>, and scan this QR code. If the camera can't be used, type the code under it instead.</p>")
        if (c.therapistName.isNotBlank()) sb.append("<p><b>From:</b> ${h(c.therapistName)}</p>")
        c.reviewDate?.let { sb.append("<p><b>Review date:</b> ${h(date(it))}</p>") }
        sb.append("</td><td class=qr>$qrSvg<div class=code>${h(codeText)}</div></td></tr></table>")
        sb.append("<h2>What to practise</h2>")
        c.targets.forEachIndexed { i, t ->
            sb.append("<div class=target><b>${h(target(pack, t).replaceFirstChar { it.uppercase() })}</b>")
            val words = examples.getOrNull(i).orEmpty()
            if (words.isNotEmpty()) {
                sb.append("<div>")
                for (w in words) {
                    sb.append("<div class=word>")
                    if (w.imageSrc != null) sb.append("<img src=\"${h(w.imageSrc)}\" alt=\"\">") else sb.append("<div class=emoji>${h(w.emoji)}</div>")
                    sb.append("<div>${h(w.text)}</div></div>")
                }
                sb.append("</div>")
            }
            sb.append("</div>")
        }
        c.listening?.let { sb.append("<div class=target><b>${h(listening(pack, it))}</b></div>") }
        sb.append("<p><b>Settings:</b> ${h(settings(c).replaceFirstChar { it.uppercase() })}.</p>")
        if (c.note.isNotBlank()) {
            val from = c.therapistName.trim().ifEmpty { "your therapist" }
            sb.append("<div class=note><b>A note from ${h(from)}:</b><br>${h(c.note).replace("\n", "<br>")}</div>")
        }
        sb.append("<div class=foot>This card holds no name or personal details. ${h(appName)} is a practice tool. It does not assess or diagnose speech.</div></body></html>")
        return sb.toString()
    }
}
