import Foundation

/// Interface strings and spoken lines (en-GB), kept in one place for translation (TEC-12).
/// Lines in the first group are read aloud to the child (UX-01) and should be recorded by the voice actor (spec 9.4).
enum S {
    static let whoIsPlaying = "Who's playing? Tap your picture."
    static let hubHello = "Hello %@! Pick a game."
    static let noTargets = "Ask your grown-up to choose your sounds."
    static let letsPlay = "Let's play!"
    static let sayIt = "Say it!"
    static let greatTrying = "Great trying!"
    static let goalReached = "Wow! You did lots of practice today. Time for a break!"
    static let grownUpCanSee = "Your grown-up can see how many words you've practised."
    static let sticker = "You got a sticker!"
    static let newWorld = "A new world is open on your map!"
    static let privacy = "Everything stays on this device. Nothing about your child is sent anywhere. There are no adverts and no tracking."
    static let intendedPurpose = "Speech Practice is a practice game that helps children aged 4–8 practise speech sounds chosen by an adult, usually following advice from a speech and language therapist. It does not assess, diagnose or treat speech difficulties, does not judge pronunciation automatically, and does not replace therapy."
    static let exportReminder = "Reports contain a child's information. Share them only with people who need them."
    static let positionHelp = "Word position: where the sound is in the word – start, middle or end."
    static let draftContent = "Development build: the word list is a draft that has not yet been checked by a speech and language therapist."
    static let praise = ["Great trying!", "Well done!", "Brilliant!", "Nice one!", "Super!", "Fantastic!"]
    static let rules: [String: String] = [
        "ladder": "Say the word, then roll the dice and climb to the top.",
        "balloon": "Tap a balloon, say the word, and pop it!",
        "monster": "Say the word, then feed it to the monster.",
        "dig": "Tap a sand hill to dig up a picture, say it, and find the treasure.",
        "rocket": "Every word you say adds a piece to the rocket.",
        "pairs": "Turn over two cards and say both words.",
    ]
    static func hello(_ name: String) -> String { String(format: hubHello, name) }
}
