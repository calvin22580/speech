package com.example.speechpractice.ui

/**
 * Interface strings and spoken lines (en-GB). Kept in one place so a translator or a second
 * locale (TEC-12) only touches this file. Lines marked "spoken" are read aloud to the child
 * (UX-01) and should be recorded by the voice actor (spec 9.4).
 */
object S {
    /** Web pages kept in this project's docs folder. Change both here and in the store listings if they move. */
    const val privacyUrl = "https://calvin22580.github.io/speech/privacy.html"
    const val termsUrl = "https://calvin22580.github.io/speech/terms.html"
    /**
     * Where "Send feedback" and the anonymous usage counts are addressed (Update Brief 4, 3.6). The adult's email app opens
     * with it filled in; with no email app (or an empty address) the share sheet opens instead. Change it here and in
     * Strings.swift.
     */
    const val developerEmail = "support@steadylamp.com"
    // Spoken to the child
    const val whoIsPlaying = "Who's playing? Tap your picture."
    const val hubHello = "Hello %s! Pick a game."
    const val noTargets = "Ask your grown-up to choose your sounds."
    const val letsPlay = "Let's play!"
    const val sayIt = "Say it!"
    const val greatTrying = "Great trying!"
    /** Said when a child passes another fifty words in a day (the recorded voice cannot say names, so the name is on screen). */
    val fifties = listOf("fifty", "one hundred", "one hundred and fifty", "two hundred", "two hundred and fifty", "three hundred", "three hundred and fifty", "four hundred", "four hundred and fifty", "five hundred")
    fun wordsTodaySpoken(n: Int): String = "You have practised ${fifties[(n / 50).coerceIn(1, fifties.size) - 1]} words today!"
    fun wordsToday(name: String, n: Int): String = "$name, you have practised $n words today!"
    const val grownUpCanSee = "Your grown-up can see how many words you've practised."
    const val askGrownUp = "Ask a grown-up to help."
    const val allTheWords = "Look at all the words you said!"
    const val sticker = "You got a sticker!"
    const val newWorld = "A new world is open on your map!"
    val praise = listOf("Great trying!", "Well done!", "Brilliant!", "Nice one!", "Super!", "Fantastic!")

    // Game rules: one spoken sentence each (GAM-05)
    val rules = mapOf(
        "ladder" to "Say the word, roll the dice, then tap the next square to hop up the board.",
        "balloon" to "Catch a balloon, say the word, and pop it!",
        "monster" to "Pick a card, say the word, then feed it to the monster.",
        "dig" to "Tap a sand hill to dig and say the word. Three diamonds in a line wins a bonus!",
        "rocket" to "Say the word, then choose the next piece. Finish your rocket to fly to a new planet!",
        "pairs" to "Turn over two cards and say both words. Find all the pairs!",
        "hide" to "Your friend is hiding behind a picture. Tap one, say the word, and look!",
        "caterpillar" to "Say the word, then choose the next part of your caterpillar. How long can it grow?",
        "sentences" to "Pick a word from each box to make a silly sentence. Say your words as you go!",
        "box" to "Something is hiding in the box! Pick a picture, say it, and open the box to see.",
        "busy" to "Pictures are hiding all around. Find one, tap it and say what you found!",
        "describe" to "Peek at your secret picture and tell your partner about it, without saying its name. Can they find it?",
        "tower" to "Listen for the sound, then say the word in bigger and bigger ways. Every one adds a floor to your tower!",
    )

    // Adult area
    const val privacy = "Everything stays on this device. Nothing about your child is sent anywhere. There are no adverts and no tracking. The microphone is used only if you switch on a setting that needs it, and what it hears is never saved or sent."
    const val intendedPurpose = "Speech Practice is a practice game that helps children aged 4–8 practise speech sounds chosen by an adult, usually following advice from a speech and language therapist. It does not assess, diagnose or treat speech difficulties, does not judge pronunciation automatically, and does not replace therapy."
    const val exportReminder = "Reports contain a child's information. Share them only with people who need them."
    const val positionHelp = "Word position: where the sound is in the word – start, middle or end."
    const val draftContent = "Development build: the word list is a draft that has not yet been checked by a speech and language therapist."
}
