package com.example.speechpractice.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Update Brief 4, 3.2: handover notes. Kept in step with ios/SpeechCore/Tests/SpeechCoreTests/HandoverTests.swift.
class HandoverTest {
    // 7 Dec 2026, 21:00 UTC; the UK is on GMT then.
    private val at = 1_796_677_200_000L

    private fun note(id: String, text: String, author: String = "Mum", at: Long = this.at, archived: Long? = null) =
        HandoverNote(id, "p1", text, author, at, 0, archived)

    @Test fun aNoteIsTrimmedAndNeedsText() {
        assertNull(Handover.newNote("n", "p1", "   ", "Mum", at, 0))
        val n = assertNotNull(Handover.newNote("n", "p1", "  He needs the mirror cue for /f/  ", "  Miss Khan ", at, 60))
        assertEquals("He needs the mirror cue for /f/", n.text)
        assertEquals("Miss Khan", n.author)
        assertEquals(60, n.tzOffsetMin)
        assertNull(n.archivedAt)
        assertEquals(HandoverNote.MAX_TEXT, Handover.newNote("n", "p1", "a".repeat(400), "", at, 0)!!.text.length)
        assertEquals(Handover.MAX_AUTHOR, Handover.newNote("n", "p1", "x", "b".repeat(80), at, 0)!!.author.length)
    }

    @Test fun notesAreDatedAndSigned() {
        assertEquals("M", Handover.initial("mum"))
        assertEquals("K", Handover.initial(" (Kim)"))
        assertEquals("", Handover.initial("  "))
        assertEquals("Mum · 7 Dec 2026", Handover.signature(note("a", "x")))
        assertEquals("A grown-up · 7 Dec 2026", Handover.signature(note("a", "x", author = " ")))
        assertEquals("Note for the next adult from Mum: “Use the mirror”", Handover.historyLine(note("a", "Use the mirror")))
        assertEquals("Note for the next adult: “Use the mirror”", Handover.historyLine(note("a", "Use the mirror", author = "")))
        assertNull(Handover.takenDown(note("a", "x"), 0))
        assertEquals("Taken down 9 Dec 2026", Handover.takenDown(note("a", "x", archived = at + 2 * 86_400_000L), 0))
    }

    @Test fun theSessionCardShowsPinnedNotesForEachChildWhenScored() {
        val alfie = listOf(note("old", "Older", at = at - 1000), note("new", "Newer"), note("gone", "Taken down", archived = at))
        val bea = listOf(note("b", "Bea's note"))
        val children = listOf("Alfie" to alfie, "Cara" to emptyList(), "Bea" to bea)
        val groups = Handover.forSession(true, children)
        assertEquals(listOf("Alfie", "Bea"), groups.map { it.name })
        assertEquals(listOf("new", "old"), groups[0].notes.map { it.id })
        // Not on a session without the adult scoring screen, and nothing when nobody has a note.
        assertTrue(Handover.forSession(false, children).isEmpty())
        assertTrue(Handover.forSession(true, listOf("Cara" to emptyList())).isEmpty())
    }
}
