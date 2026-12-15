import Foundation
import Shared
import UserNotifications

/**
 * iOS can't keep a notification on screen until the user acts, the way the Android app does.
 * Instead every reminder time is scheduled ahead as its own local notification, plus a few
 * repeats after a window's last reminder (the shared Tracker.plan decides which). They are all
 * replaced whenever the app opens or a time is registered, so registering stops the rest.
 */
enum Notifier {
    /** iOS keeps at most 64 pending notifications per app; leave some room. */
    static let maxPending = 60

    static let checkInCategory = "CHECK_IN"
    static let dayOffAction = "DAY_OFF"

    static func registerCategories() {
        let dayOff = UNNotificationAction(identifier: dayOffAction, title: "Not working today", options: [])
        UNUserNotificationCenter.current().setNotificationCategories([
            UNNotificationCategory(identifier: checkInCategory, actions: [dayOff], intentIdentifiers: []),
        ])
    }

    static func reschedule(_ plan: Plan) {
        let center = UNUserNotificationCenter.current()
        center.removeAllPendingNotificationRequests()
        // Reminders already shown are out of date now (checked in, day off, a new day).
        center.removeAllDeliveredNotifications()

        let reminders = plan.reminders
        for (index, r) in reminders.enumerated() {
            let content = UNMutableNotificationContent()
            let (title, body) = text(for: r)
            content.title = title
            content.body = body
            if plan.truncated && index == reminders.count - 1 {
                content.body += "\nOpen CheckIn to schedule the next reminders."
            }
            content.sound = .default
            content.threadIdentifier = "\(r.kind.name)-\(r.date)"
            content.userInfo = ["date": r.date]
            if r.kind == .checkIn { content.categoryIdentifier = checkInCategory }

            let parts = Calendar.current.dateComponents(
                [.year, .month, .day, .hour, .minute, .second], from: r.at.date)
            let trigger = UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)
            center.add(UNNotificationRequest(identifier: r.identifier, content: content, trigger: trigger))
        }
    }

    /** The same wording as the Android notifications. */
    private static func text(for r: PlannedReminder) -> (String, String) {
        let at = r.at
        if r.kind == .checkIn {
            let closes = r.deadline!.date.time
            if r.isNag {
                return ("You haven't checked in", "Check-in closed at \(closes). Open CheckIn to register your time.")
            }
            if let next = r.nextAt {
                return ("Time to check in", "Closes at \(closes) · next reminder \(next.date.time)")
            }
            return ("Time to check in", "Closes at \(closes) · last reminder")
        }
        let due = r.due!.int64Value
        let latest = r.latest!.int64Value
        if at < due {
            if let next = r.nextAt, next.int64Value <= due {
                return ("Check out at \(due.date.time)", "Latest \(latest.date.time) · next reminder \(next.date.time)")
            }
            return ("Check out at \(due.date.time)", "Latest checkout \(latest.date.time)")
        }
        if at < latest {
            return ("Check out now", "Latest checkout \(latest.date.time). Open CheckIn to register.")
        }
        return ("Past latest checkout", "The latest checkout was \(latest.date.time). Open CheckIn to register your checkout.")
    }
}
