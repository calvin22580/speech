package com.example.speechpractice.core

import kotlin.random.Random

/**
 * The weekly summary for parents (Update Brief 4, 1.4): a plain-English page about one child's week, separate from the
 * detailed report. Words and days practised, each sound's accuracy against the week before, the latest new words check,
 * rewards earned, and one idea to try away from the screen. Positive, factual wording only: a drop in accuracy is never
 * called out. Kept in step with ios/SpeechCore/WeeklySummary.swift.
 */
object WeeklySummary {
    const val DOWN_NOTE = "Accuracy varies from week to week; keep practising."
    const val FOOT = "Figures come from practice in the app, scored by a grown-up. This is a practice tool, not an assessment."
    val DAY_NAMES = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

    /** 0 = Monday … 6 = Sunday. 1970-01-01 was a Thursday. */
    fun weekday(day: String) = Math.floorMod(Dates.dayNumber(day) + 3, 7).toInt()

    /** The last day of the week the home screen shows: the latest [summaryDay] (0 = Monday … 6 = Sunday) on or before [today]. */
    fun periodEnd(today: String, summaryDay: Int): String = Dates.addDays(today, -Math.floorMod(weekday(today) - summaryDay.coerceIn(0, 6), 7))

    /** Setting that remembers the last week whose summary was opened or put away on the home screen. */
    fun seenKey(profileId: String) = "summary_seen:$profileId"

    /**
     * The week (its last day) to offer on the home screen, or null. A summary appears on the chosen day and stays until
     * it is opened or put away, until the next one replaces it. Only for a child who had practised by then.
     */
    fun due(today: String, summaryDay: Int, seen: String?, firstPractice: String?): String? {
        val end = periodEnd(today, summaryDay)
        return end.takeIf { seen != end && firstPractice != null && firstPractice <= end }
    }

    /** The name on the summary and its file: the first name only. */
    fun firstName(nickname: String) = nickname.trim().split(Regex("\\s+")).firstOrNull()?.takeIf { it.isNotEmpty() } ?: AdultText.t("Your child")

    /** "/k/ at the start of words", or "/sp/" for a cluster. */
    fun targetName(pack: ContentPack, t: Target): String {
        val s = pack.soundById[t.soundId]
        return if (s?.cluster == true) SetupText.sound(pack, t.soundId) else "${SetupText.sound(pack, t.soundId)} ${SetupText.place(t.position)}"
    }

    data class TargetLine(val name: String, val lastWeek: Stats.Counts, val thisWeek: Stats.Counts) {
        val last get() = lastWeek.pctCorrect()?.let { Stats.whole(it) }
        val now get() = thisWeek.pctCorrect()?.let { Stats.whole(it) }
        /** True only when both weeks were scored and this week's whole-number figure is lower. */
        val down get() = lastWeek.scored > 0 && thisWeek.scored > 0 && Stats.whole(thisWeek.pctCorrect()).dropLast(1).toInt() < Stats.whole(lastWeek.pctCorrect()).dropLast(1).toInt()
    }

    data class CheckLine(val name: String, val day: String, val counts: Stats.Counts)

    data class Rewards(val stars: Int, val vehicles: List<String>, val stickers: Int, val items: List<AvatarItem>) {
        val any get() = stars > 0 || vehicles.isNotEmpty() || stickers > 0 || items.isNotEmpty()
    }

    data class Summary(
        val child: String, val fromDay: String, val toDay: String, val words: Int, val days: Int,
        val targets: List<TargetLine>, val check: CheckLine?, val rewards: Rewards, val idea: String?,
    )

    /**
     * The summary of the 7 days ending [toDay]. [trials] are all the child's practice trials, in the app and away from the
     * screen; [finishedGames] has one local day for each finished game (for stickers); [starsNow] is the child's star
     * count today, used to work out which dress-up items were opened that week ([theme] adds the favourite theme's items).
     */
    fun build(
        pack: ContentPack, nickname: String, targets: List<Target>, trials: List<Trial>, checks: List<NewWordsCheckResult>,
        finishedGames: List<String>, goalDays: Set<String>, starsNow: Int, toDay: String, idea: String?, theme: String? = null,
    ): Summary {
        val from = Dates.addDays(toDay, -6)
        val lastFrom = Dates.addDays(toDay, -13)
        val lastTo = Dates.addDays(toDay, -7)
        val practice = trials.filter { it.source != TrialSource.NEW_WORDS_CHECK }
        val week = practice.filter { it.localDay in from..toDay }
        // Accuracy uses in-app practice only, like the reports.
        val inApp = practice.filter { it.source == TrialSource.GAME }
        val lines = targets.filter { it.active && it.status == TargetStatus.ACTIVE && !ListeningRules.isListening(it.id) }.mapNotNull { t ->
            val mine = inApp.filter { it.targetId == t.id }
            val last = Stats.counts(mine.filter { it.localDay in lastFrom..lastTo })
            val now = Stats.counts(mine.filter { it.localDay in from..toDay })
            if (last.scored == 0 && now.scored == 0) null else TargetLine(targetName(pack, t), last, now)
        }
        val byId = targets.associateBy { it.id }
        val check = NewWordsCheck.runs(checks.filter { it.localDay <= toDay }).lastOrNull()?.let { r ->
            val first = r.words.first()
            val name = byId[r.targetId]?.let { targetName(pack, it) }
                ?: targetName(pack, Target("", "", first.soundId, first.position, Level.WORDS, startedAt = 0))
            CheckLine(name, r.day, r.counts)
        }
        val checksInWeek = checks.count { it.localDay in from..toDay }
        val starsAfter = practice.count { it.localDay > toDay } + checks.count { it.localDay > toDay }
        val starsEnd = (starsNow - starsAfter).coerceAtLeast(0)
        val starsWeek = week.size + checksInWeek
        val starsStart = (starsEnd - starsWeek).coerceAtLeast(0)
        val wordsBefore = practice.count { it.localDay < from }
        val vehicles = (VehicleRules.unlocked(wordsBefore) until VehicleRules.unlocked(wordsBefore + week.size)).map { VehicleRules.names[it] }
        val gameStickers = finishedGames.filter { it in from..toDay }.groupingBy { it }.eachCount().values.sumOf { minOf(it, RewardRules.STICKERS_PER_DAY) }
        val stickers = gameStickers + goalDays.count { it in from..toDay }
        // Dress-up items the child can actually wear: the everyday ones and their favourite theme's (Update Brief 4, 2.6).
        val items = pack.avatarItems.filter { it.stars in (starsStart + 1)..starsEnd && (it.theme == null || it.theme == theme) }
        return Summary(
            firstName(nickname), from, toDay, week.size, Stats.practiceDays(week), lines, check,
            Rewards(starsWeek, vehicles, stickers, items), idea,
        )
    }

    /** One idea to try away from the screen: a word hunt if there is one, otherwise a routine card's first sentence. */
    fun idea(pack: ContentPack, targets: List<Target>, words: (Target) -> List<PackItem>, random: Random): String? {
        AwayFromScreen.wordHunts(pack, targets, words, random).randomOrNull(random)?.let { return AwayFromScreen.huntText(pack, it) }
        val card = AwayFromScreen.routineCards(pack, targets, words, random).randomOrNull(random) ?: return null
        return AdultText.f("{routine}: try saying “{sentence}”", "routine" to AdultText.t(card.routine.name), "sentence" to card.sentences.first())
    }

    enum class Style { TITLE, DATES, BIG, HEADING, LABEL, TEXT, NOTE }

    data class Line(val style: Style, val text: String)

    /** "1 Dec to 7 Dec 2026", or "29 Dec 2025 to 4 Jan 2026" across a new year. */
    fun dates(from: String, to: String): String {
        val f = SetupText.date(from)
        val sameYear = from.take(4) == to.take(4)
        return AdultText.f("{from} to {to}", "from" to (if (sameYear) f.substringBeforeLast(" ") else f), "to" to SetupText.date(to))
    }

    /** "{n} word practised" or "{n} words practised", translated. Translations use wording that suits any number. */
    private fun count(n: Int, one: String, many: String) = AdultText.f(if (n == 1) one else many, "n" to n)

    /** Everything on the summary, in order, for the screen, the picture and the PDF. */
    fun lines(s: Summary): List<Line> {
        val out = ArrayList<Line>()
        out += Line(Style.TITLE, AdultText.f("{child}'s week", "child" to s.child))
        out += Line(Style.DATES, dates(s.fromDay, s.toDay))
        if (s.words == 0) {
            out += Line(Style.TEXT, AdultText.t("No practice this week. A few minutes together, whenever suits you, is a great start."))
        } else {
            out += Line(Style.BIG, count(s.words, "{n} word practised", "{n} words practised"))
            out += Line(Style.BIG, count(s.days, "{n} day of practice", "{n} days of practice"))
        }
        if (s.targets.isNotEmpty()) {
            out += Line(Style.HEADING, AdultText.t("Accuracy (% Correct)"))
            for (t in s.targets) {
                out += Line(Style.LABEL, t.name)
                out += Line(
                    Style.TEXT,
                    when {
                        t.last != null && t.now != null -> AdultText.f("Last week {last} → this week {now}", "last" to t.last, "now" to t.now)
                        t.now != null -> AdultText.f("This week {now}", "now" to t.now)
                        else -> AdultText.f("Last week {last}. No scored practice this week.", "last" to t.last)
                    },
                )
                if (t.down) out += Line(Style.NOTE, AdultText.t(DOWN_NOTE))
            }
        }
        s.check?.let { c ->
            out += Line(Style.HEADING, AdultText.t("New words check"))
            out += Line(Style.LABEL, c.name)
            out += Line(Style.TEXT, AdultText.f("{date}: {correct} of {scored} words Correct ({percent})", "date" to SetupText.date(c.day), "correct" to c.counts.correct, "scored" to c.counts.scored, "percent" to Stats.whole(c.counts.pctCorrect())))
        }
        out += Line(Style.HEADING, AdultText.t("Rewards this week"))
        if (!s.rewards.any) out += Line(Style.TEXT, AdultText.f("Stars, stickers and vehicles appear here as {child} practises.", "child" to s.child))
        if (s.rewards.stars > 0) out += Line(Style.TEXT, "⭐ " + count(s.rewards.stars, "{n} star", "{n} stars"))
        if (s.rewards.stickers > 0) out += Line(Style.TEXT, "🌟 " + count(s.rewards.stickers, "{n} sticker", "{n} stickers"))
        for (v in s.rewards.vehicles) out += Line(Style.TEXT, "🚗 " + AdultText.f("New vehicle: {name}", "name" to v))
        if (s.rewards.items.isNotEmpty()) out += Line(Style.TEXT, AdultText.t("New dress-up items:") + " " + s.rewards.items.joinToString(" ") { it.emoji })
        s.idea?.let {
            out += Line(Style.HEADING, AdultText.t("Try this week, away from the screen"))
            out += Line(Style.TEXT, it)
        }
        out += Line(Style.NOTE, AdultText.t(FOOT))
        return out
    }

    private fun h(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** The summary as a one-page PDF, in large friendly text. */
    fun html(appName: String, lines: List<Line>): String {
        val sb = StringBuilder(
            """<!doctype html><html${if (AdultText.rtl) " dir=\"rtl\"" else ""}><head><meta charset="utf-8"><style>
            @page { size: A4; margin: 16mm; }
            body { font-family: -apple-system, Roboto, Helvetica, Arial, sans-serif; color: #1d2b24; font-size: 15pt; }
            .title { font-size: 30pt; font-weight: 800; color: #157A52; margin: 0; } .dates { font-size: 14pt; color: #555; margin: 2pt 0 12pt; }
            .big { font-size: 22pt; font-weight: 700; margin: 4pt 0; } .heading { font-size: 17pt; font-weight: 800; margin: 16pt 0 4pt; border-bottom: 2px solid #157A52; }
            .label { font-weight: 700; margin: 8pt 0 0; } .text { margin: 2pt 0; } .note { font-size: 12pt; color: #555; margin: 3pt 0; }
            .app { font-size: 10pt; color: #777; margin-top: 18pt; }
            </style></head><body>""",
        )
        for (l in lines) sb.append("<p class=${l.style.name.lowercase()}>${h(l.text)}</p>")
        sb.append("<p class=app>${h(appName)}</p></body></html>")
        return sb.toString()
    }
}
