package com.example.speechpractice.core

/**
 * Milestone certificates and "Mark this sound as achieved" (Update Brief 4, 2.10). A printable A4 certificate for each
 * vehicle unlocked, each caterpillar finished, and each sound a grown-up marks as achieved. A certificate shows the
 * child's first name, their character and the achievement, and nothing else about the child. Kept in step with
 * ios/SpeechCore/Certificates.swift.
 */
object Certificates {
    enum class Kind { ACHIEVED, VEHICLE, CATERPILLAR }

    data class Certificate(
        /** "ach:<target id>", "veh:<vehicle number>" or "cat:<session id>": the same certificate keeps the same id. */
        val id: String,
        val kind: Kind,
        /** The day it was earned, yyyy-mm-dd. */
        val day: String,
        /** The sound ("/k/ at the start of words") or the vehicle's name. Unused for a caterpillar. */
        val name: String,
        /** Words practised (vehicle) or caterpillar parts. */
        val count: Int,
        /** The achievement's picture: a vehicle picture, or an emoji. */
        val picture: String,
        /** A caterpillar grown with other players. */
        val together: Boolean = false,
    ) {
        /** Drawn when there is no picture file: vehicles have their own drawings, so a car stands in for them. */
        val emoji get() = if (kind == Kind.VEHICLE) "🚗" else picture

        /** The line in the list of certificates. */
        val label
            get() = when (kind) {
                Kind.ACHIEVED -> "Achieved: $name"
                Kind.VEHICLE -> "$name ($count words)"
                Kind.CATERPILLAR -> if (together) "Caterpillar, $count words said" else "Caterpillar, $count parts long"
            }

        /** The achievement, as written on the certificate. */
        fun sentence(first: String) = when (kind) {
            Kind.ACHIEVED -> "$first has achieved $name."
            Kind.VEHICLE -> "$first has practised $count words and unlocked the ${name.lowercase()}."
            Kind.CATERPILLAR -> if (together) "$first helped grow a caterpillar, saying $count words." else "$first grew a caterpillar $count parts long."
        }
    }

    const val HEADING = "Certificate"
    const val ACHIEVED_PICTURE = "🏆"
    const val CATERPILLAR_PICTURE = "🐛"
    private val MONTHS = listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December")

    /** "7 December 2026". */
    fun longDate(day: String): String {
        val p = day.split("-").mapNotNull { it.toIntOrNull() }
        if (p.size != 3 || p[1] !in 1..12) return day
        return "${p[2]} ${MONTHS[p[1] - 1]} ${p[0]}"
    }

    /** Sounds marked as achieved. [tzOffsetMin] is the device's, as the achieved time is kept without one. */
    fun achieved(pack: ContentPack, targets: List<Target>, tzOffsetMin: Int): List<Certificate> =
        targets.filter { it.status == TargetStatus.ACHIEVED && it.achievedAt != null }.map { t ->
            Certificate("ach:${t.id}", Kind.ACHIEVED, Dates.localDay(t.achievedAt!!, tzOffsetMin), WeeklySummary.targetName(pack, t), 0, ACHIEVED_PICTURE)
        }

    /** One for each vehicle, on the day the child said the word that unlocked it. [trials] are all of the child's words, away from the screen included. */
    fun vehicles(trials: List<Trial>): List<Certificate> {
        val words = trials.sortedBy { it.completedAt }
        val n = VehicleRules.unlocked(words.size)
        return (0 until n).map { i ->
            val count = (i + 1) * VehicleRules.WORDS_EACH
            Certificate("veh:${i + 1}", Kind.VEHICLE, words[count - 1].localDay, VehicleRules.names[i], count, VehicleRules.ids[i])
        }
    }

    /** One for each caterpillar the child finished (gave it its tail). The length is the words said in that game. */
    fun caterpillars(sessions: List<Session>, trials: List<Trial>): List<Certificate> {
        val bySession = trials.filter { !it.isRetry }.groupBy { it.sessionId }
        return sessions.filter { it.gameId == "caterpillar" && it.endReason == "finished" }.mapNotNull { s ->
            val said = bySession[s.id].orEmpty()
            if (said.isEmpty()) null
            else Certificate("cat:${s.id}", Kind.CATERPILLAR, said.maxBy { it.completedAt }.localDay, "", said.size, CATERPILLAR_PICTURE, together = s.players.size > 1)
        }
    }

    /** Everything the child has earned, newest first. */
    fun all(pack: ContentPack, targets: List<Target>, sessions: List<Session>, trials: List<Trial>, away: List<Trial>, tzOffsetMin: Int): List<Certificate> =
        (achieved(pack, targets, tzOffsetMin) + vehicles(trials + away) + caterpillars(sessions, trials))
            .sortedWith(compareByDescending<Certificate> { it.day }.thenBy { it.kind.ordinal }.thenByDescending { it.count })

    // ---- mark as achieved

    /** The sound moves to the Achieved list: it stops coming up in games, and all of its practice stays. */
    fun markAchieved(t: Target, now: Long) = t.copy(status = TargetStatus.ACHIEVED, achievedAt = now, active = false, endedAt = now)

    /** Back from the Achieved list to practise again. */
    fun practiseAgain(t: Target) = t.copy(status = TargetStatus.ACTIVE, achievedAt = null, active = true, endedAt = null)

    fun achievedHistory(pack: ContentPack, t: Target) = "${WeeklySummary.targetName(pack, t)}: marked as achieved"
    fun practiseAgainHistory(pack: ContentPack, t: Target) = "${WeeklySummary.targetName(pack, t)}: moved back from Achieved to practise again"

    private fun h(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** A picture for the certificate: a data: URL drawn as an image, or an emoji drawn as text. */
    private fun img(ref: String?, fallback: String, cls: String) =
        if (ref != null && ref.startsWith("data:")) "<img class=$cls src=\"$ref\">" else "<div class='$cls emoji'>${h(fallback)}</div>"

    /**
     * One A4 page, landscape. [character] and [prize] are data: URLs when the platform has the drawing, otherwise the
     * emojis are used. Only the first name is used.
     */
    fun html(appName: String, nickname: String, c: Certificate, character: String?, characterEmoji: String, prize: String?): String {
        val first = WeeklySummary.firstName(nickname)
        return """<!doctype html><html><head><meta charset="utf-8"><style>
            @page { size: A4 landscape; margin: 10mm; }
            html, body { margin: 0; height: 100%; }
            body { font-family: -apple-system, Roboto, Helvetica, Arial, sans-serif; color: #1d2b24; }
            .frame { box-sizing: border-box; height: 180mm; overflow: hidden; page-break-inside: avoid; border: 3mm solid #1F9D6B; border-radius: 8mm; padding: 6mm; }
            .inner { box-sizing: border-box; height: 100%; border: 0.8mm solid #FFB627; border-radius: 5mm; text-align: center; padding: 8mm 14mm; display: flex; flex-direction: column; justify-content: center; }
            .heading { font-size: 18pt; letter-spacing: 6pt; text-transform: uppercase; color: #157A52; font-weight: 800; margin: 0; }
            .name { font-size: 40pt; font-weight: 800; margin: 4mm 0 2mm; }
            .pics { margin: 4mm 0; }
            .char, .prize { display: inline-block; vertical-align: middle; margin: 0 8mm; }
            img.char { width: 52mm; height: 52mm; border-radius: 50%; border: 1.5mm solid #1F9D6B; background: #fff; object-fit: contain; }
            img.prize { width: 60mm; height: 52mm; object-fit: contain; }
            .emoji { font-size: 96pt; line-height: 52mm; }
            .what { font-size: 24pt; font-weight: 700; margin: 4mm 0 2mm; }
            .date { font-size: 14pt; color: #555; margin: 2mm 0; }
            .app { font-size: 10pt; color: #777; margin-top: 4mm; }
            </style></head><body><div class=frame><div class=inner>
            <p class=heading>${h(HEADING)}</p>
            <p class=name>Well done, ${h(first)}!</p>
            <div class=pics>${img(character, characterEmoji, "char")}${img(prize, c.emoji, "prize")}</div>
            <p class=what>${h(c.sentence(first))}</p>
            <p class=date>${h(longDate(c.day))}</p>
            <p class=app>${h(appName)}</p>
            </div></div></body></html>""".trimIndent()
    }
}
