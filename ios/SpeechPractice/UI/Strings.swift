import Foundation

/// Interface strings and spoken lines (en-GB), kept in one place for translation (TEC-12).
/// Lines in the first group are read aloud to the child (UX-01) and should be recorded by the voice actor (spec 9.4).
enum S {
    /// Web pages kept in this project's docs folder. Change both here and in the store listings if they move.
    static let privacyUrl = "https://calvin22580.github.io/speech/privacy.html"
    static let termsUrl = "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/"
    /// Where "Send to the developer" and "Send feedback" go: the adult's email app opens with it filled in. With no
    /// email app (or an empty address) the share sheet opens instead. Change it here and in Strings.kt.
    static let developerEmail = "support@steadylamp.com"
    static let whoIsPlaying = "Who's playing? Tap your picture."
    static let hubHello = "Hello %@! Pick a game."
    static let noTargets = "Ask your grown-up to choose your sounds."
    static let letsPlay = "Let's play!"
    static let sayIt = "Say it!"
    static let greatTrying = "Great trying!"
    /// Said when a child passes another fifty words in a day (the recorded voice cannot say names, so the name is on screen).
    static let fifties = ["fifty", "one hundred", "one hundred and fifty", "two hundred", "two hundred and fifty", "three hundred", "three hundred and fifty", "four hundred", "four hundred and fifty", "five hundred"]
    static func wordsTodaySpoken(_ n: Int) -> String {
        let i = min(max(n / 50, 1), fifties.count) - 1
        return "You have practised \(fifties[i]) words today!"
    }
    static func wordsToday(_ name: String, _ n: Int) -> String { "\(name), you have practised \(n) words today!" }
    static let grownUpCanSee = "Your grown-up can see how many words you've practised."
    static let askGrownUp = "Ask a grown-up to help."
    static let allTheWords = "Look at all the words you said!"
    static let sticker = "You got a sticker!"
    static let newWorld = "A new world is open on your map!"
    static let privacy = "Everything stays on this device. Nothing about your child is sent anywhere. There are no adverts and no tracking. The microphone is used only if you switch on a setting that needs it, and what it hears is never saved or sent."
    static let intendedPurpose = "Speech Practice is a practice game that helps children aged 4–8 practise speech sounds chosen by an adult, usually following advice from a speech and language therapist. It does not assess, diagnose or treat speech difficulties, does not judge pronunciation automatically, and does not replace therapy."
    static let exportReminder = "Reports contain a child's information. Share them only with people who need them."
    static let positionHelp = "Word position: where the sound is in the word – start, middle or end."
    static let draftContent = "Development build: the word list is a draft that has not yet been checked by a speech and language therapist."
    static let praise = ["Great trying!", "Well done!", "Brilliant!", "Nice one!", "Super!", "Fantastic!"]
    static let rules: [String: String] = [
        "ladder": "Say the word, roll the dice, then tap the next square to hop up the board.",
        "balloon": "Catch a balloon, say the word, and pop it!",
        "monster": "Pick a card, say the word, then feed it to the monster.",
        "dig": "Tap a sand hill to dig and say the word. Three diamonds in a line wins a bonus!",
        "rocket": "Say the word, then choose the next piece. Finish your rocket to fly to a new planet!",
        "pairs": "Turn over two cards and say both words. Find all the pairs!",
        "hide": "Your friend is hiding behind a picture. Tap one, say the word, and look!",
        "caterpillar": "Say the word, then choose the next part of your caterpillar. How long can it grow?",
        "sentences": "Pick a word from each box to make a silly sentence. Say your words as you go!",
        "box": "Something is hiding in the box! Pick a picture, say it, and open the box to see.",
        "busy": "Pictures are hiding all around. Find one, tap it and say what you found!",
        "describe": "Peek at your secret picture and tell your partner about it, without saying its name. Can they find it?",
        "tower": "Listen for the sound, then say the word in bigger and bigger ways. Every one adds a floor to your tower!",
    ]
    static func hello(_ name: String) -> String { String(format: hubHello, name) }
}
