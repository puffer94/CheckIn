import SwiftUI
import UserNotifications

@main
struct CheckInApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @Environment(\.scenePhase) private var scenePhase
    @StateObject private var model = AppModel.shared

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(model)
        }
        .onChange(of: scenePhase) { _, phase in
            // Opening the app plans the next batch of reminders (iOS keeps at most 64 pending).
            if phase == .active { model.refresh() }
        }
    }
}

/** Receives notification taps and the "Not working today" button. */
final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        let center = UNUserNotificationCenter.current()
        center.delegate = self
        Notifier.registerCategories()
        center.requestAuthorization(options: [.alert, .sound, .badge]) { _, _ in
            Task { @MainActor in AppModel.shared.refresh() }
        }
        return true
    }

    /** Show reminders as banners with sound even while the app is open. */
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        [.banner, .list, .sound]
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse
    ) async {
        guard response.actionIdentifier == Notifier.dayOffAction,
              let date = response.notification.request.content.userInfo["date"] as? String else { return }
        await MainActor.run { AppModel.shared.setDayOff(date: date, off: true) }
    }
}
