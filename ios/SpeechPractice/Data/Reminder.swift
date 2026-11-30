import Foundation
import UserNotifications

/// The optional daily practice reminder: one quiet notification for the grown-up at the time they chose. It is made on
/// the device (nothing is sent from anywhere) and never names a child.
enum Reminder {
    static let id = "daily-practice"
    static let hours: [(Int, String)] = [(8, "Morning (8:00)"), (16, "After school (4:00)"), (18, "Evening (6:00)")]

    static func hour(_ repo: Repo) -> Int? { repo.setting(SettingKey.reminderHour).flatMap { Int($0) } }

    /// Sets, moves or (with nil) cancels the reminder. Calls back with false if notifications are not allowed.
    static func set(hour: Int?, done: @escaping (Bool) -> Void) {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [id])
        guard let hour else { done(true); return }
        center.requestAuthorization(options: [.alert, .sound]) { ok, _ in
            guard ok else { DispatchQueue.main.async { done(false) }; return }
            let content = UNMutableNotificationContent()
            content.title = "Speech practice"
            content.body = "A few minutes of practice today? Pip is ready when you are."
            var at = DateComponents()
            at.hour = hour
            at.minute = 0
            let request = UNNotificationRequest(identifier: id, content: content, trigger: UNCalendarNotificationTrigger(dateMatching: at, repeats: true))
            center.add(request) { error in DispatchQueue.main.async { done(error == nil) } }
        }
    }
}
