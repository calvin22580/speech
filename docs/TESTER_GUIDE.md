# Tester guide

Thank you for testing Speech Practice. This is an early internal version. It should take 20–30 minutes to go through the main checks below, and you can come back to it over a few days.

## What the app is

A set of short games for children aged 4–8 to practise speech sounds that an adult has chosen, usually on a speech and language therapist's advice. The child says each word out loud and taps to move on. An adult can score words in a "scored session". Nothing is sent off the device.

## What's not finished (please don't report these)

- **Pictures are emoji** and **spoken words use the device's built-in voice**. Recorded audio and proper artwork come later.
- **The word list is a draft** that a therapist hasn't checked yet. The grown-ups' area says so. Do tell us about words that seem odd for young children, but don't worry about IPA or exact choices.
- **No purchases.** Everything is unlocked.
- **No music**, even though there is a Music volume setting.
- **Placeholder name, icon and support contact.**

## Installing

**Android**: you'll get a link to the APK file (or to Google Play internal testing once that's set up). Open it on the phone and allow installing from that source when asked.

**iPhone and iPad**: you'll get a TestFlight invitation by email once the Apple developer account is set up. Install the free TestFlight app, then tap the link in the invitation.

## First run (5 minutes)

1. Open the app. Tap **Set up**, answer the grown-up question, read the privacy screen, and add a child: a first name, a picture, an age, and one sound (for example "s" at the start of words).
2. Optionally set a PIN. Write down the recovery code it shows.
3. You land on **Who's playing?** Tap the child's picture.

## Try as a child (10 minutes)

Hand the device to a child if you can, or play as one. The child area is landscape.

- Play each of the six games once: Ladder Climb, Balloon Pop, Feed the Monster, Treasure Dig, Rocket Builder and Pairs.
- Check that you understand what to do from the spoken instructions and the "?" help, without reading.
- Finish a game and look at the reward screen, then the sticker book (from the hub).
- Try pausing a game, and leaving a game part way through.

## Try as a grown-up (10 minutes)

Tap **Grown-ups** (top corner) and answer the question.

- **Demo data:** go to **Settings**, scroll to **Testing**, and tap **Add a demo child**. This creates a child called Demo with four weeks of made-up practice, and opens their progress. Check the charts, the "ready for review" note, words to watch, and session notes.
- **Exports:** on the progress screen, make a **PDF report**, a **spreadsheet (CSV)**, and try **Print**. Open the files and check they look right and the child's name follows the "name on the report" choice.
- **Sounds:** open a child, add a second sound, change its level and "how the word is given", hide a word in the word preview, and turn a sound off and on.
- **Scored session:** on a child's page, tap **Scored session**, pick a game, and use the Correct / With help / Not yet buttons. Try **Undo**. Then check the session appears in Progress.
- **Settings to try:** words per game, say each word (repetitions), show the written word, calm mode, scoring buttons on the left or right, only adults can switch player.
- **Classroom use:** add several children at once, give them a group, and look at **Group overview**.
- **Lock:** leave the grown-ups' area alone for 5 minutes, or switch apps. It should lock again.

## Accessibility (if you can)

- Turn the device's text size up and check the grown-ups' area is still usable.
- Turn on VoiceOver (iPhone) or TalkBack (Android) and try a game and the grown-ups' area.
- Turn on Reduce Motion (or the app's Calm mode) and check games move less.
- Try a tablet as well as a phone, in both orientations for the grown-ups' area.

## Reporting problems

For each problem, please note:

1. The device and system version (for example "iPhone 13, iOS 18.2" or "Pixel 7, Android 15").
2. What you did, step by step.
3. What happened, and what you expected.
4. A screenshot or screen recording if you can.

Send reports to the person who invited you. Feedback about whether it's fun, clear and the right pace for a child is just as useful as bug reports.

**Crashes** are collected automatically by TestFlight (iPhone and iPad) and the Google Play Console (Android) once the app is distributed that way. The app itself contains no crash-reporting or tracking code. With TestFlight you can also take a screenshot in the app and choose **Share Beta Feedback** to send it with a comment.

## Resetting

To start again, go to **Grown-ups → Settings → Delete all data**, or delete and reinstall the app.

---

## For the person running the test

- Install the APK from the latest green **Android** run on GitHub (Actions → Android → Artifacts → `speech-practice-debug-apk`), or share that file with testers.
- Every run also saves **screenshots of every screen** on phone and tablet sizes (`android-screenshots-phone`, `android-screenshots-tablet`, `ios-screenshots-iPhone`, `ios-screenshots-iPad`), which are useful for reviewing layouts without a device.
- TestFlight and Play internal testing need the Apple and Google developer accounts, the final app ids and signing, as described in [build and release](BUILD_AND_RELEASE.md). Crash reports appear in App Store Connect (TestFlight → Crashes) and Play Console (Quality → Android vitals → Crashes and ANRs).
