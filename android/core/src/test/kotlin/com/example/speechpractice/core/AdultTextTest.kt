package com.example.speechpractice.core

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// Update Brief 4, 3.4: grown-ups' screens in other languages. Kept in step with ios/SpeechCore/Tests/AdultTextTests.swift.

private val langPack: ContentPack by lazy { ContentPack.load(File(System.getProperty("contentPack")).readText()) }

class AdultTextTest {
    private val test = AdultText.Language(
        "xx", "Testish", "Test", rtl = true,
        strings = mapOf("Settings" to "Réglages", "Ideas for {name}" to "Idées : {name}", "Blank" to "  "),
    )

    @AfterTest fun english() = AdultText.use(null)

    @Test fun englishIsTheFallback() {
        assertEquals("Settings", AdultText.t("Settings"))
        assertEquals("Ideas for Alfie", AdultText.f("Ideas for {name}", "name" to "Alfie"))
        AdultText.use(test)
        assertEquals("Réglages", AdultText.t("Settings"))
        assertEquals("Idées : Alfie", AdultText.f("Ideas for {name}", "name" to "Alfie"))
        assertEquals("Not translated", AdultText.t("Not translated"))
        assertEquals("Blank", AdultText.t("Blank"), "a blank cell shows the English")
        assertTrue(AdultText.rtl)
        AdultText.use(null)
        assertEquals("Settings", AdultText.t("Settings"))
        assertFalse(AdultText.rtl)
    }

    @Test fun draftsAreHiddenUntilSwitchedOn() {
        val checked = test.copy(code = "yy", reviewed = true)
        assertEquals(listOf("en", "yy"), AdultText.offered(listOf(test, checked), drafts = false).map { it.code })
        assertEquals(listOf("en", "xx", "yy"), AdultText.offered(listOf(test, checked), drafts = true).map { it.code })
        // A draft picked earlier falls back to English once drafts are switched off.
        assertEquals("en", AdultText.pick(listOf(test), "xx", drafts = false).code)
        assertEquals("xx", AdultText.pick(listOf(test), "xx", drafts = true).code)
        assertEquals("en", AdultText.pick(listOf(test), null, drafts = true).code)
        assertEquals("Testish (Test, needs native speaker review)", AdultText.label(test))
        assertEquals("Testish (Test)", AdultText.label(checked))
        assertEquals("English", AdultText.label(AdultText.ENGLISH))
        assertEquals(50, AdultText.coverage(test, listOf("Settings", "Blank")))
    }

    @Test fun theSixLanguagesShipAsDrafts() {
        val all = langPack.adultLanguages
        assertEquals(listOf("pl", "ur", "pa", "ro", "ar", "bn"), all.map { it.code })
        assertEquals(setOf("ur", "ar"), all.filter { it.rtl }.map { it.code }.toSet())
        assertTrue(all.none { it.reviewed }, "machine translations stay drafts until a native speaker checks them")
        assertEquals(listOf("en"), AdultText.offered(all, drafts = false).map { it.code })
        val placeholder = Regex("\\{[A-Za-z_][A-Za-z0-9_]*\\}")
        for (l in all) for ((en, tr) in l.strings) {
            assertEquals(placeholder.findAll(en).map { it.value }.sorted().toList(), placeholder.findAll(tr).map { it.value }.sorted().toList(), "${l.code}: $en")
        }
    }

    @Test fun weeklySummaryFollowsTheLanguageButChildrensWordsStayEnglish() {
        val s = WeeklySummary.Summary("Alfie", "2026-11-30", "2026-12-06", 12, 1, emptyList(), null, WeeklySummary.Rewards(0, emptyList(), 0, emptyList()),
            "Bath time: try saying “Splash! There's a duck!”")
        val english = WeeklySummary.lines(s).map { it.text }
        assertEquals("Alfie's week", english[0])
        assertEquals("12 words practised", english[2])
        assertEquals("1 day of practice", english[3])
        AdultText.use(langPack.adultLanguages.first { it.code == "pl" })
        val polish = WeeklySummary.lines(s).map { it.text }
        assertEquals("Tydzień: Alfie", polish[0])
        assertEquals("Ćwiczone słowa: 12", polish[2])
        assertTrue(s.idea!! in polish, "the idea is built beforehand and shown as built")
        assertTrue(WeeklySummary.html("App", WeeklySummary.lines(s)).startsWith("<!doctype html><html><head>"), "Polish is left to right")
        AdultText.use(langPack.adultLanguages.first { it.code == "ar" })
        assertTrue(WeeklySummary.html("App", WeeklySummary.lines(s)).startsWith("<!doctype html><html dir=\"rtl\"><head>"))
        AdultText.use(null)
        assertEquals(english, WeeklySummary.lines(s).map { it.text }, "English is unchanged")
    }

    @Test fun reminderAndWordHuntFollowTheLanguage() {
        assertEquals("Time for a quick 3-minute practice with Alfie and Bea?", Reminders.message(listOf("Alfie", "Bea")))
        AdultText.use(langPack.adultLanguages.first { it.code == "pl" })
        assertEquals("Czas na szybkie, 3-minutowe ćwiczenie: Alfie i Bea?", Reminders.message(listOf("Alfie", "Bea")))
        val kitchen = langPack.away!!.rooms.first { it.id == "kitchen" }
        val words = langPack.items.filter { it.text in setOf("cup", "cake", "cooker") }
        val hunt = AwayFromScreen.WordHunt(Target("t", "p1", "k", Position.INITIAL, Level.WORDS, startedAt = 0), kitchen, words)
        val text = AwayFromScreen.huntText(langPack, hunt)
        assertTrue(text.startsWith("Miejsce: kuchnia. Znajdź tyle rzeczy, które zaczynają się na "), text)
        AdultText.use(null)
        assertTrue(AwayFromScreen.huntText(langPack, hunt).startsWith("Find ${hunt.count} things in the kitchen that start with "))
    }
}
