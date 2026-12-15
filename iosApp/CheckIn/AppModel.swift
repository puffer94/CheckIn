import Foundation
import Shared

/**
 * Holds the records and talks to the shared Kotlin rules (the Tracker). Records are saved in
 * UserDefaults as one "checkIn|checkOut|off" string per date, the same format as the Android app.
 */
@MainActor
final class AppModel: ObservableObject {
    static let shared = AppModel()

    private static let recordsKey = "records"
    let tracker: Tracker

    /** Bumped after every change so the screen redraws. */
    @Published private(set) var version = 0
    /** A validation message to show, such as "That time hasn't happened yet". */
    @Published var message: String?

    private init() {
        let saved = UserDefaults.standard.dictionary(forKey: Self.recordsKey) as? [String: String] ?? [:]
        tracker = Tracker(records: saved)
    }

    static var now: Int64 { Int64(Date().timeIntervalSince1970) }

    /** Runs an action that returns an error message, or nil when it worked. */
    func perform(_ action: (Tracker, Int64) -> String?) {
        if let error = action(tracker, Self.now) {
            message = error
        } else {
            changed()
        }
    }

    func checkInNow() { perform { $0.checkInNow(now: $1) } }
    func checkOutNow() { perform { $0.checkOutNow(now: $1) } }

    func checkIn(at time: Date) {
        let c = Calendar.current.dateComponents([.hour, .minute], from: time)
        perform { $0.checkInAtTimeOfDay(hour: Int32(c.hour!), minute: Int32(c.minute!), now: $1) }
    }

    func checkOut(at time: Date) {
        let c = Calendar.current.dateComponents([.hour, .minute], from: time)
        perform { $0.checkOutAtTimeOfDay(hour: Int32(c.hour!), minute: Int32(c.minute!), now: $1) }
    }

    func undoCheckIn() {
        tracker.undoCheckIn(now: Self.now)
        changed()
    }

    func setTodayOff(_ off: Bool) {
        tracker.setTodayOff(now: Self.now, off: off)
        changed()
    }

    func setDayOff(date: String, off: Bool) {
        tracker.setDayOff(date: date, off: off)
        changed()
    }

    func addDaysOff(from start: Date, to end: Date) {
        let count = tracker.addDaysOff(start: Self.dateString(start), end: Self.dateString(max(start, end)))
        changed()
        message = count == 1 ? "1 day off added" : "\(count) days off added"
    }

    func removeDaysOff(_ dates: [String]) {
        tracker.removeDaysOff(dates: dates)
        changed()
    }

    /** Saves, redraws and plans the notifications again. */
    func changed() {
        UserDefaults.standard.set(tracker.records, forKey: Self.recordsKey)
        refresh()
    }

    func refresh() {
        version += 1
        Notifier.reschedule(tracker.plan(now: Self.now, limit: Int32(Notifier.maxPending)))
    }

    static func dateString(_ date: Date) -> String {
        let c = Calendar.current.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04ld-%02ld-%02ld", c.year!, c.month!, c.day!)
    }
}

extension Int64 {
    var date: Date { Date(timeIntervalSince1970: TimeInterval(self)) }
}

extension KotlinLong {
    var date: Date { int64Value.date }
}

extension Date {
    var time: String { formatted(date: .omitted, time: .shortened) }
    var day: String { formatted(.dateTime.weekday(.wide).day().month(.wide)) }
    var shortDay: String { formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated)) }
}

/** 9h 36m */
func formatHours(minutes: Int64) -> String { "\(minutes / 60)h \(minutes % 60)m" }

/** 1:05:09, ignoring sign. */
func formatCountdown(seconds: Int64) -> String {
    let s = abs(seconds)
    return String(format: "%lld:%02lld:%02lld", s / 3600, s / 60 % 60, s % 60)
}
