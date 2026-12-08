# Store readiness

What each store asks for before the app can go on sale, the answer to give, and whether it is done. Written 1 December 2026.

## Still needed from Calvin

| Item | Why |
|---|---|
| A support email address | Goes in the privacy policy, terms, the About screen and both store listings. Replace `SUPPORT_EMAIL` in `docs/privacy.html` and `docs/terms.html`. |
| The privacy and terms pages on the web | Both stores need a public link. The pages are `docs/privacy.html` and `docs/terms.html`. Simplest: once this work is on the main branch, switch on GitHub Pages for the `docs` folder (repository Settings, Pages). The app already links to `https://calvin22580.github.io/speech/privacy.html`. If you would rather use your own website, change the two addresses in `Strings` on both platforms. |
| The two subscriptions created in each store | See "Purchases" below. Until they exist the app keeps everything unlocked. |
| Confirm prices | Family £39.99 a year, Therapist £79.99 a year, 7 days free. |

## Purchases

Create one subscription group called "Speech Practice plans" with two yearly auto-renewing subscriptions. Therapist is the higher level, Family the lower, so people can move up.

| Product id (same on both stores) | Name | Price | Introductory offer |
|---|---|---|---|
| `uk.speechpractice.app.family.yearly` | Family | £39.99 a year | 1 week free, new subscribers |
| `uk.speechpractice.app.therapist.yearly` | Therapist | £79.99 a year | 1 week free, new subscribers |

When both exist and a test purchase works in TestFlight, switch on `enforceTrial` in `FeatureFlags` (both cores) and upload a new build. Apple reviews the first subscriptions together with an app version, so they must be attached to the version sent for review.

## Apple App Store

| Question | Answer | Status |
|---|---|---|
| Category | Education, and tick "Made for Kids" with age band 5 and under (covers ages 4 to 7 best; 6 to 8 is the alternative) | To set |
| Age rating questionnaire | No to everything. Result 4+ | To set |
| App Privacy ("nutrition label") | Data Not Collected | To set |
| Privacy policy link | `https://calvin22580.github.io/speech/privacy.html` | Page drafted, needs hosting |
| Kids category: no third-party analytics or adverts | True. The only outside code is Apple's own StoreKit | Done |
| Kids category: links out and purchases behind a parental gate | True. Purchases, the privacy link and settings are all in the grown-ups' area behind the gate | Done |
| Microphone purpose text | "Only used if a grown-up switches on voice features. Sound stays on this device and is never saved or sent." | Done (in the app) |
| Camera purpose text | "Only used when a grown-up taps Scan a setup code. The camera reads the code a therapist gives you. No pictures are taken, saved or sent anywhere." | Done (in the app) |
| Notifications | Optional daily reminder, switched on by a grown-up, no marketing | Done |
| Export compliance | No encryption beyond Apple's own. Answer "None of the algorithms mentioned" | To set at upload |
| Screenshots | iPhone 6.9 inch and iPad 13 inch, landscape | Being prepared |
| App preview video | Optional. 15 to 30 seconds, landscape, recorded from the simulator | To do |
| Subscription wording on the plans page | Price, length, free week, renewal and cancel wording, plus privacy and terms links, are on the page | Done |

## Google Play

| Question | Answer | Status |
|---|---|---|
| Target audience | Ages 5 and under, and 6 to 8 | To set (other thread owns Play setup) |
| Families policy | Complies: no adverts, no analytics, no accounts, no links out of the child area | Done in the app |
| Data safety form | No data collected, no data shared. Data is not encrypted in transit because nothing is sent | To set |
| Permissions declared | Microphone (optional voice features), camera (optional, only to scan a therapist's setup code; not required, so devices without a camera can still install), notifications (optional reminder), run at start-up (to keep the reminder after a restart), billing | Done in the app |
| Content rating questionnaire | Education. No to everything. Result: Everyone / PEGI 3 | To set |
| Privacy policy link | Same page as Apple | Needs hosting |
| Teacher Approved programme | Apply after launch | Later |

## Children's privacy checks

| Rule | How the app meets it |
|---|---|
| UK Age Appropriate Design Code: collect the minimum | Nothing is collected. Everything stays on the device |
| No nudging or pressure | No streak the child can lose, no timers pushing longer play, sessions end by themselves. The practice-days summary is only in the grown-ups' area |
| Profiling and location off | Neither exists in the app |
| Parental controls made clear | The grown-ups' gate and optional PIN are explained during setup |
| UK and EU GDPR | No personal data leaves the device, so there is no processing by us and nothing to request or delete beyond the in-app "Delete all data" |
| United States COPPA | No personal information is collected from children, including voice: microphone sound is used on the device only for the moment and then discarded. The camera only reads a setup code and keeps no pictures |
| Apple Kids category and Google Families | See the tables above |

## Listing text (draft)

**Name:** Speech Practice for Kids

**Subtitle (30 characters):** Speech sound games for ages 4+

**Short description (Play, 80 characters):** Joyful speech sound practice for young children, made with therapists in mind.

**Description:**

Speech Practice for Kids turns speech sound homework into short, happy games. Choose the sounds your child is working on and Pip the parrot does the rest: every word is drawn clearly and spoken in a warm British voice, and each go earns stars, stickers and a step along the map.

Made for parents, carers and speech and language therapists.

- Over 400 illustrated words covering the sounds children most often practise, at the start, middle and end of words
- Words, phrases and sentences, so practice can grow with your child
- Six gentle games, including Ladder Climb, Balloon Pop and Feed the Monster
- Play together: up to four take turns, and a grown-up can join in as a model
- Optional listen-back, so children can hear their own try
- Progress charts and a clear note to share with your therapist
- For therapists: unlimited children, groups, scored sessions and exports

Private by design. No adverts, no tracking, no accounts. Everything stays on your device and the app works without the internet.

Try everything free for 7 days. The free version keeps one child, two games and two sounds for as long as you like.

This app supports practice. It does not assess or diagnose, and it does not replace advice from a speech and language therapist.

**Keywords (Apple, 100 characters):** speech therapy,articulation,speech sounds,SLT,SLP,phonics,toddler,pronunciation,kids,language
