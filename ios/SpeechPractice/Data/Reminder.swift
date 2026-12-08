import Foundation
import SpeechCore
import UserNotifications

/// The grown-up's practice reminder (Update Brief 4, 2.11): off by default, at the time and on the days chosen in
/// Settings, with friendly wording ("Time for a quick 3-minute practice with Alfie?"). It is made on the device (nothing
/// is sent from anywhere) and is skipped on a day when the practice has already happened. Notifications can't run code
/// when they show, so the next four weeks are lined up as single notifications, and lined up again each time the app
/// opens or goes to the background, leaving today out once the practice is done.
enum Reminder {
    /// The one repeating reminder used before this update. Removed when the new ones are lined up.
    static let oldId = "daily-practice"
    static let prefix = "practice-reminder-"
    static let ahead = 28

    /// Saves the time and days (nil minutes: off), and drops the hour-only setting from before this update.
    static func save(_ repo: Repo, minutes: Int?, days: Set<Int>) {
        let m = AdultSettings(reminderMinutes: minutes, reminderDays: days).toMap()
        repo.setSetting(AdultSettings.reminderTimeKey, m[AdultSettings.reminderTimeKey] ?? nil)
        repo.setSetting(AdultSettings.reminderDaysKey, m[AdultSettings.reminderDaysKey] ?? nil)
        repo.setSetting(AdultSettings.legacyReminderHourKey, nil)
    }

    /// Asks for permission to show notifications. Only called when the grown-up switches the reminder on.
    static func ask(done: @escaping (Bool) -> Void) {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { ok, _ in DispatchQueue.main.async { done(ok) } }
    }

    /// Lines up the coming reminders from the saved settings, or clears them when the reminder is off. Never asks for
    /// permission: without it, nothing is lined up.
    static func reschedule(_ app: AppState) {
        let s = app.repo.adultSettings()
        let profiles = app.repo.profiles()
        let named = Reminders.named(profiles, lockedProfileId: app.lockedProfileId)
        let since = app.startOfTodayMs()
        let practised = Set(profiles.filter { app.repo.trialsSince($0.id, since) > 0 }.map(\.id))
        let now = Calendar.current.dateComponents([.hour, .minute], from: Date())
        let days = Reminders.upcoming(s, today: app.today(), nowMinutes: (now.hour ?? 0) * 60 + (now.minute ?? 0),
                                      skipToday: Reminders.alreadyPractised(named.map(\.id), practised), count: ahead)
        let minutes = s.reminderMinutes
        let body = Reminders.message(named.map(\.nickname))
        let center = UNUserNotificationCenter.current()
        center.getPendingNotificationRequests { pending in
            center.removePendingNotificationRequests(withIdentifiers: pending.map(\.identifier).filter { $0 == Reminder.oldId || $0.hasPrefix(Reminder.prefix) })
            guard let minutes, !days.isEmpty else { return }
            center.getNotificationSettings { settings in
                guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else { return }
                for day in days {
                    let p = day.split(separator: "-").compactMap { Int($0) }
                    guard p.count == 3 else { continue }
                    let content = UNMutableNotificationContent()
                    content.title = Reminders.title
                    content.body = body
                    var at = DateComponents()
                    at.year = p[0]; at.month = p[1]; at.day = p[2]
                    at.hour = minutes / 60; at.minute = minutes % 60
                    center.add(UNNotificationRequest(identifier: Reminder.prefix + day, content: content, trigger: UNCalendarNotificationTrigger(dateMatching: at, repeats: false)))
                }
            }
        }
    }
}
