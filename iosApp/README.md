# CheckIn for iPhone

The iPhone app has the same rules as the Android app: they live in one place, the Kotlin
module [`shared/`](../shared), which Xcode builds into `Shared.framework`. The screen and the
notifications are native iOS (SwiftUI and local notifications), in [`CheckIn/`](CheckIn).

You need a Mac with Xcode, an iPhone on iOS 17 or newer, a cable, and an Apple ID. A free
Apple ID is enough; see [Free or paid Apple account](#free-or-paid-apple-account) for the difference.

## Install it on your iPhone

### 1. Install the tools on the Mac (once)

1. **Xcode**: install it from the Mac App Store and open it once so it can finish setting up
   (accept the licence; when it asks which platforms to add, iOS is the one you need).
2. **Java** (Xcode uses it to build the shared Kotlin code): download the macOS **.pkg**
   installer of **Temurin 21 or 25** from <https://adoptium.net/temurin/releases/>
   (choose *macOS* and *aarch64* for an Apple-silicon MacBook Air, *x64* for an Intel one)
   and run it. Check it worked: open **Terminal** and run `java -version`.

### 2. Get the code

In Terminal:

```sh
git clone https://github.com/puffer94/CheckIn.git
cd CheckIn
```

(If macOS offers to install the command line developer tools for `git`, accept.)
Until the iPhone version is merged into `main`, also run `git checkout claude/project-thread-xcch9l`.
Later, `git pull` gets updates.

### 3. Open the project and sign it with your Apple ID

1. In Finder, open `CheckIn/iosApp/CheckIn.xcodeproj` (double-click). Xcode opens it.
2. **Xcode ▸ Settings… ▸ Accounts**, click **+**, choose **Apple ID** and sign in.
3. In the left sidebar click the blue **CheckIn** project, then the **CheckIn** target under
   *Targets*, then the **Signing & Capabilities** tab.
4. Leave **Automatically manage signing** ticked and pick your **Team**: with a free account
   it is *"Your Name (Personal Team)"*.
5. If Xcode says the bundle identifier isn't available, change **Bundle Identifier**
   (`io.github.puffer94.checkin`) to something only you use, such as `io.github.puffer94.checkin2`.

### 4. Prepare the iPhone (once)

1. Connect the iPhone to the Mac with the cable, unlock it and tap **Trust** when it asks
   about this computer.
2. Turn on **Developer Mode**: on the iPhone, **Settings ▸ Privacy & Security ▸ Developer Mode**,
   switch it on and let the phone restart, then confirm **Turn On**. (The switch only appears
   after the iPhone has been connected to Xcode once; if it isn't there, do step 5 first and
   come back.)

### 5. Build and run

1. At the top of the Xcode window, click the device menu (next to *CheckIn*) and choose your
   iPhone.
2. Press **Run** (the ▶ button, or **⌘R**).
   The **first build takes several minutes**: the *Build shared Kotlin framework* step
   downloads Gradle, a Java runtime and the Kotlin/Native compiler (several hundred MB, once).
   Later builds take seconds.
3. The first time, the iPhone refuses to open the app as an **untrusted developer**. On the iPhone:
   **Settings ▸ General ▸ VPN & Device Management**, tap your Apple ID under *Developer App*,
   then **Trust**. Press **Run** in Xcode again.
4. When CheckIn opens, **allow notifications**. That's all; the cable can come out.

After the first time, Xcode can also install over Wi-Fi when the iPhone and Mac are on the
same network (**Window ▸ Devices and Simulators**, select the iPhone, tick *Connect via network*).

## Free or paid Apple account

| | Free Apple ID | Apple Developer Program (99 USD a year) |
|---|---|---|
| Install from Xcode | Yes | Yes |
| The app keeps opening for | **7 days**, then it won't launch until you press **Run** in Xcode again (your records are kept) | 1 year |
| Other | Up to 3 apps installed this way | Can use TestFlight to install without the Mac |

With a free account, plug in (or use Wi-Fi) once a week and press **Run** to renew it.

## How reminders work on iPhone

iOS doesn't let an app keep a notification pinned on screen that comes back when swiped away,
the way the Android app does. So the iPhone app:

- schedules **every reminder time ahead** as its own notification: 7:00, 8:00, 8:30, 9:00, 9:30,
  9:45 and 9:55, and once you check in 30, 15 and 5 minutes before checkout, at checkout and
  5 minutes after;
- if you still haven't registered after a window's last reminder, **reminds you again every
  10 minutes, 3 times** (10:05, 10:15, 10:25 for check-in);
- **cancels the rest** as soon as you register a time, mark a day off, or tap
  **Not working today** on a check-in notification;
- shows the same countdown, buttons, days off and history in the app.

iOS keeps at most 64 scheduled notifications per app, so the app schedules about a week ahead
each time you open it (which you do every day to check in). If you don't open it for a week,
the last notification says so.

Tips: in **Settings ▸ Notifications ▸ CheckIn** keep *Sounds* and *Banners* on, and if you use
a Focus mode at work, add CheckIn to its allowed apps.

Records stay on each phone; the iPhone and Android apps don't sync.

## Troubleshooting

- **"No Java found"** in the build log: install the JDK from step 1, quit and reopen Xcode.
- **"No such module 'Shared'"** or a failed *Build shared Kotlin framework* step: open the
  **Report navigator** (the last icon in the left sidebar), select the failed build and expand
  that step to read Gradle's error. The first build needs an internet connection.
- **Signing errors**: check the Team in step 3 and try another bundle identifier.
- **The app stopped opening after a week**: that's the free account limit; press Run again.

## For development

- Rules and their tests: `shared/src/commonMain` and `shared/src/commonTest`.
  `./gradlew :shared:jvmTest` runs the tests on any computer (also on Windows: `gradlew.bat`);
  `./gradlew -PiosOnly :shared:allTests` on a Mac also runs them on the iOS simulator.
- `-PiosOnly` leaves out the Android app, so a Mac without the Android SDK can build.
- `Tracker` (in `shared`) is what the Swift code talks to: it takes and returns plain values
  (seconds since 1970, `"2026-12-15"` date strings) and makes every decision, including which
  notifications to schedule (`Tracker.plan`).
