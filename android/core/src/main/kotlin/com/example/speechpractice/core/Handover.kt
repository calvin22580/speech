package com.example.speechpractice.core

/**
 * Handover notes (Update Brief 4, 3.2): a pinned "Notes for the next adult" box on each child's profile, shown at the start
 * of every scored session with that child until dismissed for that session. Taking a note down archives it, so every note
 * stays in the child's history, dated and signed.
 */
object Handover {
    /** The longest name an adult can sign a note with. */
    const val MAX_AUTHOR = 40

    /** Quick names to sign with; the adult can type any name instead. */
    val suggestions = listOf("Mum", "Dad", "Teacher", "Teaching assistant", "Therapist", "Grandparent")

    /** Setting: the name last used on this device, filled in for the next note. */
    const val AUTHOR_KEY = "handover_author"

    /** A new note, trimmed to fit, or null when there is no text. */
    fun newNote(id: String, profileId: String, text: String, author: String, at: Long, tzOffsetMin: Int): HandoverNote? {
        val t = text.trim().take(HandoverNote.MAX_TEXT)
        if (t.isEmpty()) return null
        return HandoverNote(id, profileId, t, author.trim().take(MAX_AUTHOR), at, tzOffsetMin)
    }

    /** The note's "icon": the first letter of the name it is signed with, or "" for an unsigned note. */
    fun initial(author: String): String = author.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: ""

    /** Who wrote it and when: "Mum · 7 Dec 2026". An unsigned note is "A grown-up". */
    fun signature(n: HandoverNote): String = "${n.author.trim().ifEmpty { "A grown-up" }} · ${SetupText.date(Dates.localDay(n.at, n.tzOffsetMin))}"

    /** The note's line in the child's history: "Note for the next adult from Mum: …". */
    fun historyLine(n: HandoverNote): String =
        "Note for the next adult" + (if (n.author.isBlank()) "" else " from ${n.author.trim()}") + ": “${n.text}”"

    /** When a note was taken down, for the history: "Taken down 9 Dec 2026", or null while it is still pinned. */
    fun takenDown(n: HandoverNote, tzOffsetMin: Int): String? = n.archivedAt?.let { "Taken down " + SetupText.date(Dates.localDay(it, tzOffsetMin)) }

    /** One child's pinned notes, for the card at the start of a session. */
    data class Group(val name: String, val notes: List<HandoverNote>)

    /**
     * The card at the start of a session: pinned notes for each child playing, in seat order, newest first. Only in a
     * scored session, where the adult scoring screen is shown; empty when nobody has a note.
     */
    fun forSession(scored: Boolean, children: List<Pair<String, List<HandoverNote>>>): List<Group> =
        if (!scored) emptyList()
        else children.map { (name, notes) -> Group(name, notes.filter { it.archivedAt == null }.sortedByDescending { it.at }) }.filter { it.notes.isNotEmpty() }
}
