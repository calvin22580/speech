package com.example.speechpractice.core

import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Practice away from the screen (Update Brief 4, 2.2): word hunts by room, routine cards with sentences for the grown-up
 * to say, a fridge sheet to print, and "Log it" afterwards. Everything is built from the child's own word list, using the
 * rooms and routines in content/away_activities.json. Kept in step with ios/SpeechCore/Away.swift.
 *
 * Logged practice is stored as trials with the source "away from screen" and the game [GAME_ID]. They count towards the
 * daily goal, vehicles and stars, and show as "Away from the screen" in reports, kept apart from in-app practice accuracy.
 */
object AwayFromScreen {
    const val GAME_ID = "away"
    const val NAME = "Away from the screen"
    const val HUNT_SIZE = 5
    const val MIN_HUNT = 2
    const val ROUTINE_WORDS = 4
    const val FRIDGE_MAX = 12
    const val MAX_LOG_WORDS = 200
    val PLACES = listOf("{word}", "{a word}", "{A word}")
    val DAYS = listOf("M", "T", "W", "T", "F", "S", "S")

    /** Targets these activities use: the child's current talking targets with words (not single sounds or listening). */
    fun usableTargets(targets: List<Target>) =
        targets.filter { it.active && it.status == TargetStatus.ACTIVE && it.level != Level.ISOLATION && !ListeningRules.isListening(it.id) }

    /** “k”, voiced “th”, s-clusters (sp, st, sn…): the sound as the grown-up reads it. */
    fun soundName(pack: ContentPack, soundId: String) = pack.soundById[soundId]?.label?.substringBefore(" as in ")?.trim() ?: soundId

    data class WordHunt(val target: Target, val room: AwayRoom, val ideas: List<PackItem>) {
        val count get() = minOf(HUNT_SIZE, ideas.size)
    }

    /** "Find 5 things in the kitchen that start with “k”." */
    fun huntText(pack: ContentPack, h: WordHunt): String {
        // Whole sentences go through AdultText so a translator can reorder them; the sound stays as written.
        val one = h.count == 1
        val template = when (h.target.position) {
            Position.INITIAL -> if (one) "Find {count} thing in the {room} that start with {sound}." else "Find {count} things in the {room} that start with {sound}."
            Position.MEDIAL -> if (one) "Find {count} thing in the {room} that have {sound} in the middle." else "Find {count} things in the {room} that have {sound} in the middle."
            Position.FINAL -> if (one) "Find {count} thing in the {room} that end with {sound}." else "Find {count} things in the {room} that end with {sound}."
        }
        return AdultText.f(template, "count" to h.count, "room" to AdultText.t(h.room.name), "sound" to soundName(pack, h.target.soundId))
    }

    /** One hunt for each target and room with at least [MIN_HUNT] of the child's words to find. */
    fun wordHunts(pack: ContentPack, targets: List<Target>, words: (Target) -> List<PackItem>, random: Random): List<WordHunt> {
        val rooms = pack.away?.rooms ?: return emptyList()
        return usableTargets(targets).flatMap { t ->
            val pool = words(t)
            rooms.mapNotNull { r -> pool.filter(r.match::matches).shuffled(random).take(HUNT_SIZE).takeIf { it.size >= MIN_HUNT }?.let { WordHunt(t, r, it) } }
        }
    }

    data class RoutineCard(val routine: AwayRoutine, val words: List<PackItem>, val sentences: List<String>)

    /**
     * A card for each routine: up to [ROUTINE_WORDS] of the child's words, those that suit the routine first, and its
     * sentences each said with a different word.
     */
    fun routineCards(pack: ContentPack, targets: List<Target>, words: (Target) -> List<PackItem>, random: Random): List<RoutineCard> {
        val routines = pack.away?.routines ?: return emptyList()
        val pool = usableTargets(targets).flatMap(words).distinctBy { it.id }
        if (pool.isEmpty()) return emptyList()
        return routines.map { r ->
            val fit = pool.filter(r.match::matches).shuffled(random)
            val chosen = (fit + (pool - fit.toSet()).shuffled(random)).take(ROUTINE_WORDS)
            RoutineCard(r, chosen, r.sentences.mapIndexed { i, s -> say(s, chosen[i % chosen.size]) })
        }
    }

    /** A sentence with the word in it: {word} → cake, {a word} → a cake (an apple, some peas), {A word} → A cake. */
    fun say(template: String, item: PackItem): String {
        val a = when (item.article) { "a", "an", "some" -> "${item.article} ${item.text}"; else -> item.text }
        return template.replace("{A word}", a.replaceFirstChar { it.uppercase() }).replace("{a word}", a).replace("{word}", item.text)
    }

    /** This week's words for the fridge sheet: taken in turn from each target, at most [FRIDGE_MAX], no repeats. */
    fun fridgeWords(targets: List<Target>, words: (Target) -> List<PackItem>, random: Random): List<PackItem> {
        val lists = usableTargets(targets).map { words(it).shuffled(random) }
        val out = LinkedHashMap<String, PackItem>()
        var i = 0
        while (out.size < FRIDGE_MAX && lists.any { i < it.size }) {
            for (l in lists) if (i < l.size && out.size < FRIDGE_MAX) out.putIfAbsent(l[i].id, l[i])
            i++
        }
        return out.values.toList()
    }

    /**
     * The A4 fridge sheet: each word with its picture and a tick box for each day. [colour] false gives the black and
     * white sheet, with outline pictures to colour in ([picture] supplies a data: URL for each word, or null for none).
     */
    fun fridgeHtml(
        appName: String, child: String, pack: ContentPack, targets: List<Target>, words: List<PackItem>, colour: Boolean, weekOf: String,
        picture: (PackItem) -> String?,
    ): String {
        val accent = if (colour) "#157A52" else "#000"
        val sb = StringBuilder()
        sb.append(
            """<!doctype html><html><head><meta charset="utf-8"><style>
            @page { size: A4; margin: 10mm; }
            body { font-family: -apple-system, Roboto, Helvetica, Arial, sans-serif; font-size: 12pt; color: #000; margin: 0; }
            h1 { font-size: 24pt; margin: 0 0 2pt; color: $accent; } .meta { margin: 0 0 8pt; font-size: 11pt; }
            table.grid { width: 100%; border-collapse: separate; border-spacing: 4mm; table-layout: fixed; }
            td.cell { border: ${if (colour) "2px solid $accent" else "1.5px solid #000"}; border-radius: 10pt; padding: 3mm; text-align: center; vertical-align: top; page-break-inside: avoid; }
            td.cell img { width: 26mm; height: 26mm; object-fit: contain; } .emoji { font-size: 48pt; height: 26mm; line-height: 26mm; ${if (colour) "" else "filter: grayscale(1);"} }
            .word { font-size: 15pt; font-weight: bold; margin: 1.5mm 0; }
            .days { width: 100%; border-collapse: collapse; } .days td { text-align: center; font-size: 8.5pt; padding: 0; }
            .box { display: inline-block; width: 6mm; height: 6mm; border: 1.2px solid #000; border-radius: 1.5mm; margin-top: 1mm; }
            .foot { font-size: 9pt; margin-top: 4mm; border-top: 1px solid #000; padding-top: 2mm; }
            </style></head><body>""",
        )
        sb.append("<h1>${h(child)}'s words this week</h1>")
        sb.append("<p class=meta>Week starting ${h(SetupText.date(weekOf))} · ${h(usableTargets(targets).joinToString("; ") { ReportHtml.targetLabel(pack, it) })}</p>")
        sb.append("<p class=meta>Say each word together. Tick a box on each day you practise it.${if (colour) "" else " Then colour in the pictures!"}</p>")
        val cols = if (words.size <= 4) 2 else 3
        sb.append("<table class=grid>")
        for (row in words.chunked(cols)) {
            sb.append("<tr>")
            for (w in row) {
                sb.append("<td class=cell>")
                val src = picture(w)
                if (src != null) sb.append("<img src=\"${h(src)}\" alt=\"\">") else sb.append("<div class=emoji>${h(if (w.image.startsWith("img:")) "" else w.image)}</div>")
                sb.append("<div class=word>${h(w.text)}</div><table class=days><tr>")
                for (d in DAYS) sb.append("<td>$d<br><span class=box></span></td>")
                sb.append("</tr></table></td>")
            }
            repeat(cols - row.size) { sb.append("<td></td>") }
            sb.append("</tr>")
        }
        sb.append("</table><div class=foot>${h(appName)} · Practice sheet. This is a practice tool, not an assessment.</div></body></html>")
        return sb.toString()
    }

    /** What the grown-up enters after an activity: words practised, and how many were Correct, With help and Not yet. */
    data class Log(val words: Int, val correct: Int = 0, val withHelp: Int = 0, val notYet: Int = 0) {
        val scored get() = correct + withHelp + notYet
        val valid get() = words in 1..MAX_LOG_WORDS && correct >= 0 && withHelp >= 0 && notYet >= 0 && scored <= words
    }

    /** The session a log is saved under, so reports can show each activity once. */
    fun session(id: String, profileId: String, now: Long, log: Log, scoring: ScoringMode, appVersion: String, contentVersion: String) =
        Session(id, GAME_ID, GAME_ID, now, now, "finished", log.scored > 0, scoring, appVersion = appVersion, contentVersion = contentVersion, players = listOf(profileId))

    /** One trial per word practised: the totals entered first (Correct, With help, Not yet), the rest unscored. */
    fun trials(log: Log, activity: String, target: Target, sessionId: String, now: Long, tzOffsetMin: Int, newId: () -> String): List<Trial> {
        if (!log.valid) return emptyList()
        val results = List(log.correct) { Result.CORRECT } + List(log.withHelp) { Result.WITH_HELP } + List(log.notYet) { Result.NOT_YET } +
            List(log.words - log.scored) { Result.UNSCORED }
        return results.mapIndexed { i, r ->
            Trial(
                newId(), sessionId, target.profileId, target.id, null, null, activity, target.soundId, target.position, target.level, target.promptMode, false,
                result = r, completedBy = CompletedBy.ADULT_SCORE, presentedAt = now + i, completedAt = now + i, tzOffsetMin = tzOffsetMin,
                gameId = GAME_ID, source = TrialSource.AWAY_FROM_SCREEN,
            )
        }
    }

    /** One logged activity, for reports and the Progress page. */
    data class Logged(val day: String, val activity: String, val targetId: String, val soundId: String, val position: Position, val level: Level, val counts: Stats.Counts)

    /** Logged activities, newest first. Only away from the screen trials are used. */
    fun logs(trials: List<Trial>): List<Logged> = trials.filter { it.source == TrialSource.AWAY_FROM_SCREEN }.groupBy { it.sessionId }.values
        .map { ts -> val f = ts.first(); Logged(f.localDay, f.itemText, f.targetId, f.soundId, f.position, f.level, Stats.counts(ts)) to f.completedAt }
        .sortedByDescending { it.second }.map { it.first }

    private fun h(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}

/**
 * Turns a coloured picture into black outlines on white for the colour-in fridge sheet: a light blur, then the strongest
 * edge in any colour channel (Sobel), shaded so lines stay smooth. Pixels are 0xAARRGGBB. Kept in step with Away.swift.
 */
object Outline {
    private const val LOW = 40.0
    private const val HIGH = 120.0

    fun trace(argb: IntArray, w: Int, h: Int): IntArray {
        require(argb.size == w * h && w > 0 && h > 0)
        // Over white, then a 3×3 blur, channel by channel.
        val ch = Array(3) { DoubleArray(w * h) }
        for (i in argb.indices) {
            val p = argb[i]
            val a = (p ushr 24 and 0xFF) / 255.0
            for (c in 0..2) ch[c][i] = ((p shr (16 - 8 * c)) and 0xFF) * a + 255 * (1 - a)
        }
        fun at(src: DoubleArray, x: Int, y: Int) = src[y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)]
        val blur = Array(3) { c ->
            DoubleArray(w * h) { i ->
                val x = i % w; val y = i / w
                var s = 0.0
                for (dy in -1..1) for (dx in -1..1) s += at(ch[c], x + dx, y + dy)
                s / 9
            }
        }
        return IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            var g = 0.0
            for (c in 0..2) {
                val b = blur[c]
                val gx = (at(b, x + 1, y - 1) + 2 * at(b, x + 1, y) + at(b, x + 1, y + 1)) - (at(b, x - 1, y - 1) + 2 * at(b, x - 1, y) + at(b, x - 1, y + 1))
                val gy = (at(b, x - 1, y + 1) + 2 * at(b, x, y + 1) + at(b, x + 1, y + 1)) - (at(b, x - 1, y - 1) + 2 * at(b, x, y - 1) + at(b, x + 1, y - 1))
                g = maxOf(g, sqrt(gx * gx + gy * gy))
            }
            val v = (255 - (g - LOW) * 255 / (HIGH - LOW)).coerceIn(0.0, 255.0).toInt()
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
    }
}
