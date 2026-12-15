import Shared
import SwiftUI
import UserNotifications

/** The one screen, laid out like the Android app's. */
struct ContentView: View {
    @EnvironmentObject private var model: AppModel
    @State private var showingInfo = false
    @State private var picking: TimePick?
    @State private var pickingDaysOff = false
    @State private var notificationsAllowed = true
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        // Redraw every second for the countdown; model.version redraws after each change.
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let _ = model.version
            let now = Int64(context.date.timeIntervalSince1970)
            let status = model.tracker.status(now: now)
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    header(now: now)
                    StatusCard(status: status, now: now, picking: $picking)
                    Text(status.nextReminder.map { "Next reminder: \($0.date.shortDay) at \($0.date.time)" }
                        ?? "No reminders scheduled")
                        .font(.subheadline)
                    if !notificationsAllowed { NotificationsWarning() }
                    DaysOffCard(ranges: model.tracker.upcomingDaysOff(now: now), adding: $pickingDaysOff)
                    let history = model.tracker.history(now: now, limit: 14)
                    if !history.isEmpty { HistoryCard(rows: history) }
                }
                .padding(20)
            }
        }
        .sheet(isPresented: $showingInfo) { InfoSheet() }
        .sheet(item: $picking) { TimePickerSheet(pick: $0) }
        .sheet(isPresented: $pickingDaysOff) { DaysOffSheet() }
        .alert(model.message ?? "", isPresented: Binding(
            get: { model.message != nil },
            set: { if !$0 { model.message = nil } }
        )) { Button("OK") {} }
        .task(id: scenePhase) {
            let settings = await UNUserNotificationCenter.current().notificationSettings()
            notificationsAllowed = settings.authorizationStatus != .denied
        }
    }

    private func header(now: Int64) -> some View {
        HStack {
            VStack(alignment: .leading) {
                Text("CheckIn").font(.largeTitle.bold())
                Text(now.date.day).font(.body)
            }
            Spacer()
            Button { showingInfo = true } label: {
                Image(systemName: "info.circle").font(.title2)
            }
            .accessibilityLabel("Schedule information")
        }
    }
}

/** Which time is being picked in the sheet. */
enum TimePick: Identifiable {
    case checkIn(initial: Date)
    case checkOut

    var id: String {
        switch self {
        case .checkIn: "in"
        case .checkOut: "out"
        }
    }
}

private struct StatusCard: View {
    @EnvironmentObject private var model: AppModel
    let status: Status
    let now: Int64
    @Binding var picking: TimePick?

    private var urgent: Bool { status.kind == .awaitingCheckIn || status.kind == .checkOutDue }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            content
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(20)
        .background(urgent ? Color.accentColor.opacity(0.15) : Color(.secondarySystemBackground),
                    in: RoundedRectangle(cornerRadius: 16))
        .buttonStyle(.borderless)
    }

    @ViewBuilder private var content: some View {
        switch status.kind {
        case .off:
            Heading("No work today")
            Text("Reminders run Monday to Friday.")
            Button("Check in anyway") { model.checkInNow() }

        case .dayOff:
            Heading("Day off")
            Text("No check-in or checkout reminders today.")
            Button("I'm working today after all") { model.setTodayOff(false) }

        case .beforeWindow:
            if now < status.earliestCheckIn {
                Heading("Check-in opens at \(status.earliestCheckIn.date.time)")
                Countdown(seconds: status.earliestCheckIn - now)
                Text("Reminders start at \(status.windowStart.date.time)")
                WideButton("Check in early", prominent: false) {}.disabled(true)
            } else {
                Heading("Check-in is open")
                Countdown(seconds: status.windowEnd - now)
                Text("Reminders start at \(status.windowStart.date.time)")
                WideButton("Check in now") { model.checkInNow() }
            }
            Button("Not working today") { model.setTodayOff(true) }

        case .awaitingCheckIn:
            let left = status.windowEnd - now
            if left >= 0 {
                Heading("Time left to check in")
                Countdown(seconds: left)
                Text("Check-in closes at \(status.windowEnd.date.time)")
            } else {
                Heading("Check-in window closed")
                Countdown(seconds: left, late: true)
                Text("Closed at \(status.windowEnd.date.time). You can still register your time.")
            }
            WideButton("Check in now") { model.checkInNow() }
            WideButton("I checked in at another time…", prominent: false) { picking = .checkIn(initial: Date()) }
            Button("Not working today") { model.setTodayOff(true) }

        case .working, .checkOutDue:
            let checkIn = status.checkIn!.int64Value
            let due = status.due!.int64Value
            let latest = status.latest!.int64Value
            if now < due {
                Heading("Time left in shift")
                Countdown(seconds: due - now)
            } else if now < latest {
                Heading("Check out now")
                Countdown(seconds: latest - now)
            } else {
                Heading("Past latest checkout")
                Countdown(seconds: latest - now, late: true)
            }
            Text("Checked in at \(checkIn.date.time) · Check out at \(due.date.time)")
            if let start = status.shiftStart?.int64Value, start != checkIn {
                Text("Shift counted from \(start.date.time)")
            }
            Text("Latest checkout \(latest.date.time)")
            if status.kind == .checkOutDue {
                WideButton("Check out now") { model.checkOutNow() }
            } else {
                WideButton("Check out early", prominent: false) { model.checkOutNow() }
            }
            WideButton("I checked out at another time…", prominent: false) { picking = .checkOut }
            HStack(spacing: 20) {
                Button("Change check-in time") { picking = .checkIn(initial: checkIn.date) }
                Button("Undo check-in") { model.undoCheckIn() }
            }

        default: // .done
            Heading("Done for today")
            if let checkIn = status.checkIn, let checkOut = status.checkOut {
                Text("Checked in \(checkIn.date.time) · Checked out \(checkOut.date.time)")
            }
            if let worked = status.workedMinutes {
                Text("Worked \(formatHours(minutes: worked.int64Value))")
            }
        }
    }
}

private struct Heading: View {
    let text: String
    init(_ text: String) { self.text = text }
    var body: some View { Text(text).font(.title2.weight(.semibold)) }
}

private struct Countdown: View {
    let seconds: Int64
    var late = false
    var body: some View {
        Text((late ? "+" : "") + formatCountdown(seconds: seconds))
            .font(.system(size: 44, weight: .regular, design: .monospaced))
            .foregroundStyle(late ? Color.red : Color.primary)
    }
}

private struct WideButton: View {
    let title: String
    var prominent = true
    let action: () -> Void

    init(_ title: String, prominent: Bool = true, action: @escaping () -> Void) {
        self.title = title
        self.prominent = prominent
        self.action = action
    }

    var body: some View {
        if prominent {
            Button(action: action) { Text(title).frame(maxWidth: .infinity) }
                .buttonStyle(.borderedProminent).controlSize(.large)
        } else {
            Button(action: action) { Text(title).frame(maxWidth: .infinity) }
                .buttonStyle(.bordered).controlSize(.large)
        }
    }
}

private struct NotificationsWarning: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("Reminders may not arrive").fontWeight(.semibold)
            Text("Notifications are turned off for CheckIn.")
            Button("Turn on notifications") {
                if let url = URL(string: UIApplication.openNotificationSettingsURLString) {
                    UIApplication.shared.open(url)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(Color.red.opacity(0.15), in: RoundedRectangle(cornerRadius: 16))
    }
}

/** Upcoming days off, consecutive workdays shown as one range (a vacation is one line). */
private struct DaysOffCard: View {
    @EnvironmentObject private var model: AppModel
    let ranges: [DaysOffRange]
    @Binding var adding: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Days off").fontWeight(.semibold)
            if ranges.isEmpty {
                Text("Vacation or a permit? Add the days and you won't get reminders on them.")
            }
            ForEach(ranges, id: \.self) { range in
                HStack {
                    let first = range.first.date.shortDay
                    Text(range.dates.count == 1 ? first
                         : "\(first) – \(range.last.date.shortDay) (\(range.dates.count) days)")
                    Spacer()
                    Button("Remove") { model.removeDaysOff(range.dates) }.buttonStyle(.borderless)
                }
            }
            WideButton("Add days off…", prominent: false) { adding = true }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 16))
    }
}

private struct HistoryCard: View {
    let rows: [HistoryRow]

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("History").fontWeight(.semibold)
            ForEach(Array(rows.enumerated()), id: \.offset) { index, r in
                if index > 0 { Divider() }
                HStack {
                    Text(r.day.date.shortDay)
                    Spacer()
                    Text(line(r))
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 16))
    }

    private func line(_ r: HistoryRow) -> String {
        if r.dayOff { return "Day off" }
        let times = "\(r.checkIn?.date.time ?? "—") → \(r.checkOut?.date.time ?? "—")"
        guard let worked = r.workedMinutes else { return times }
        return "\(times)  (\(formatHours(minutes: worked.int64Value)))"
    }
}

private struct TimePickerSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let pick: TimePick
    @State private var time: Date

    init(pick: TimePick) {
        self.pick = pick
        if case .checkIn(let initial) = pick { _time = State(initialValue: initial) }
        else { _time = State(initialValue: Date()) }
    }

    private var title: String {
        if case .checkIn = pick { return "Check-in time" }
        return "Checkout time"
    }

    var body: some View {
        NavigationStack {
            DatePicker("Time", selection: $time, displayedComponents: .hourAndMinute)
                .datePickerStyle(.wheel)
                .labelsHidden()
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Save") {
                            dismiss()
                            if case .checkIn = pick { model.checkIn(at: time) } else { model.checkOut(at: time) }
                        }
                    }
                }
        }
        .presentationDetents([.medium])
    }
}

private struct DaysOffSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var start = Calendar.current.startOfDay(for: Date())
    @State private var end = Calendar.current.startOfDay(for: Date())

    var body: some View {
        NavigationStack {
            Form {
                DatePicker("From", selection: $start, in: Calendar.current.startOfDay(for: Date())...,
                           displayedComponents: .date)
                DatePicker("To", selection: $end, in: start..., displayedComponents: .date)
                Text("Weekends in the range are left out, and so are days you already checked in.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            .navigationTitle("Pick your days off")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        dismiss()
                        model.addDaysOff(from: start, to: end)
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/** The rules the reminders follow, behind the ⓘ button next to the title. */
private struct InfoSheet: View {
    @EnvironmentObject private var model: AppModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List(model.tracker.scheduleInfo(now: AppModel.now), id: \.title) { section in
                Section(section.title) {
                    ForEach(section.lines, id: \.self) { Text($0) }
                }
            }
            .navigationTitle("Schedule (Mon–Fri)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("OK") { dismiss() } }
            }
        }
    }
}
