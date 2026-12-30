# CheckIn

CheckIn reminds you to check in and out of work Monday to Friday. Record your start
time to see when your shift ends and how long you have left. If you swipe away a
pending reminder, it returns silently.

## Download

**[Download CheckIn v1.2 for Android](https://github.com/puffer94/CheckIn/releases/download/v1.2/CheckIn-v1.2.apk)** · Android 8.0 or newer · [All releases](https://github.com/puffer94/CheckIn/releases)

Open the APK on your phone and allow *Install unknown apps* if prompted.
If you installed an earlier version from GitHub, choose **Update** to keep your history.
For a first install, follow [Making sure reminders arrive](#making-sure-reminders-arrive).

**New to the app?** The [user guide](docs/USER_GUIDE.md) shows each step with pictures.

## What's new in [v1.2](https://github.com/puffer94/CheckIn/releases/tag/v1.2)

- **Work badge (optional).** Tap your NFC badge on your phone to check in, and again when your shift
  ends to check out. The app only reads the badge and never writes to it.
- **Workplace arrival (optional).** Pick your workplace on a map and get one reminder when you arrive.
- **Leaving early.** The app asks first, and you can mark that you had permission.
- **Leave and return.** Note time away, such as moving from home to the office. Your checkout time
  stays the same.

**Coming in 1.3:** the last reminders ring like an alarm clock, and there is a single checkout button
during your shift. The rest of this page already describes 1.3.

## What it does

### Check-in

| | Until Fri 25 Dec 2026 | From Mon 28 Dec 2026 |
|---|---|---|
| Earliest check-in | 6:45 | 6:50 |
| Check-in window | 7:00 – 10:00 | 7:00 – 10:00 |
| Shift length | 9h 36m | 9h 12m |
| Latest checkout | 15 min after checkout time | 10 min after checkout time |

- By default reminders ring at **7:00, 8:00, 8:30, 9:00, 9:30, 9:45 and 9:55**
  (you can change them, see [Your reminder times](#your-reminder-times)).
- Checking in before 7:00 is allowed from the earliest check-in time, but the shift is
  **counted from 7:00**. Before that the check-in button is disabled.
- The notification counts down to 10:00. After 10:00 it stays up ("You haven't checked in")
  and you can still register your time.

### Checkout

- Checkout time = check-in time (or 7:00, if earlier) + the shift length for that date.
  Example: check in at 8:00 on 28 Dec → checkout 17:12, latest 17:22.
- By default reminders ring **30, 15 and 5 minutes before** checkout, **at** checkout time
  and **5 minutes after**.
- After the checkout time the notification counts down to the latest checkout; past that it
  shows "Past latest checkout". It disappears once you register your checkout.
- **Leaving early**: a checkout before your checkout time asks first, and lets you mark that you had
  permission. The history then shows "Early, with permission".
- **Leave and return**: note when you leave and come back, for example to move between home and the
  office. The shift stays open, so the checkout time and reminders don't change.

### Days off

- **Not working today**: a button on the check-in notification and in the app. No more reminders
  that day; "I'm working today after all" undoes it.
- **Add days off…**: pick a date range for a vacation or permit. Weekends in the range are left
  out; consecutive days show as one line, and Remove brings the reminders back.
- Checking in on a day off cancels it and checkout reminders run as usual.

### Your reminder times

The bell button next to the title opens the **Reminders** screen:

- Switch any reminder on or off, remove it, or add your own. Check-in reminders can be any
  time from 7:00 to 10:00; checkout reminders from 60 minutes before to 30 minutes after the
  checkout time.
- The checkout notification goes up at your earliest checkout reminder (30 minutes before at
  the latest), so adding "45 min before" starts it 45 minutes early.
- At least one check-in and one checkout reminder must stay on.
- **Reset to default** brings back the original 12 reminders listed above.
- Changes apply straight away, including to a notification that's already showing.

### In the app

- A large card with a progress ring around the countdown for the current step, in the same
  status colours as the notification (indigo, green, amber, red), the key times, and buttons
  to check in/out now or at another time, change or undo a check-in.
- Indigo brand colours in light and dark mode.
- Next reminder time, a history of recent days (with hours worked), and a warning card if
  notifications, exact alarms or battery settings could stop reminders.
- The ⓘ button next to the title shows the schedule rules.

### Work badge and workplace arrival (optional)

Both are off until you set them up, and reminders work without them.

- **Work badge.** Pair an NFC badge with two scans, then tap it on the home screen to check in.
  Tap it again when your shift ends to check out, just like the button. In the 30 minutes before that
  the app asks first. Other taps change nothing, and it never checks in on weekends or days off.
  Taps are ignored while a dialog or the map is open. You still need to use the reader at work.
  **CheckIn never writes to your badge.** It only reads the badge's ID, not its contents.
- **Workplace arrival.** Save your workplace and get one reminder per workday when you are within
  150 m, from when check-in opens until noon. It never records a time. Android may notice an
  arrival up to about 30 minutes late.

**Privacy.** Your workplace and a protected fingerprint of the badge ID stay on the phone and are
left out of backups. Arrival reminders need precise location *all the time*; no route is kept.
The map loads from OpenStreetMap, which sees your IP address and the area you view. Address
searches go to the phone's address lookup service, usually Google. **Forget workplace** also
deletes the saved map images.

### Notifications

- One notification at a time, re-posted silently if swiped away and kept by "Clear all".
- On **Android 16+** it is a Live Update: a status-bar chip ("Check in" / "Check out") and a
  segmented progress bar with a dot per reminder: indigo → amber from 9:00 → red from 9:45 for
  check-in; green → amber for the last 30 min → red during the tolerance for checkout.
  Older Android shows a plain progress bar.
- Each reminder is set to **Alarm** or **Notification** on the Reminders screen. By default the
  early ones are notifications, and those from 9:45 and from 5 minutes before checkout are alarms.
  - *Alarm* plays the phone's alarm sound, or one you pick, at alarm volume with vibration, even on
    vibrate or silent, and opens over the lock screen. It rings until you press Stop, open CheckIn
    or check in or out, and stops by itself after 1 minute. During a call it only vibrates.
  - *Notification* sounds once (channel *Reminders*) and follows the phone's sound mode.
- Refreshes in between are silent (channel *Pending check-in/out*).

## How it works

All the rules live in one pure-Kotlin file, so they are easy to change and unit-test.

| File | Role |
|---|---|
| `Schedule.kt` | The rules: windows, default reminder times, shift lengths, tolerances, the date they change. Computes the current **phase** of the day and the **next reminder**. No Android code. |
| `Store.kt` | One SharedPreferences entry per day, keyed by date: check-in time, checkout time, day off or early permission, and time away. |
| `Reminders.kt` | Refresh: works out the phase, shows/clears the notification, schedules the next alarm. Also the receivers for alarms, swipes, the day-off action, reboots and clock changes. |
| `Alarm.kt` | Rings a reminder like the alarm clock: the service that plays it and the screen with Stop. |
| `Notifications.kt` | Builds the countdown notifications (Live Update / progress style). |
| `ReminderSettings.kt` | The reminder times the user picked (SharedPreferences); nothing saved means the defaults. |
| `WorkplaceCard.kt`, `Badge.kt` | NFC badge pairing, test mode and check-in; the badge and arrival rules. |
| `Arrival.kt` | Workplace monitoring, the arrival check and its reminder. |
| `WorkplaceMap.kt` | The map for picking the workplace, address search and the tile cache. |
| `MainActivity.kt` | The main screen's state and actions. |
| `HomeUi.kt` | The main screen's parts: header, progress-ring card, days off, history, warnings. |
| `Ui.kt` | Shared building blocks: section cards, status pill, progress ring. |
| `ui/theme/` | Brand colours (light and dark), status colours, typography and shapes. |
| `RemindersScreen.kt` | The Reminders screen: switch, add, remove, reset. |
| `Format.kt` | Time and duration formatting. |

**Phases** of a day: `Off` (weekend), `DayOff`, `BeforeWindow`, `AwaitingCheckIn`,
`Working`, `CheckOutDue` (from the earliest checkout reminder, 30 min before by default,
until you check out), `Done`.

**One alarm at a time.** After every change (reminder fired, check-in, app opened, reboot,
clock change) the app recomputes the phase and sets a single exact alarm-clock alarm for the
next reminder; that alarm does the same when it fires. Alarm-clock alarms go off on time
even in Doze. A second, non-waking alarm refreshes the progress bar every 5 minutes, only
while the screen is on.

For an audit of battery use, background activity, location and data, see
[Battery, background activity, location and data](docs/BATTERY_AND_DATA.md).

**Edge cases handled**

- A forgotten checkout is dropped when the next day's check-in opens.
- An alarm that arrives early because the clock was moved back is ignored.
- Reminders return after any length of vacation (the next reminder is searched up to a year ahead).
- Registered times are whole minutes, so reminders land on the minute shown.

### Changing the schedule

Reminder times are set in the app. For the rest, edit the constants at the top of
`object Schedule` in `Schedule.kt` (`WINDOW_START`/`WINDOW_END`, `OLD_SHIFT`/`NEW_SHIFT`,
`NEW_SHIFT_FROM`, `OLD_TOLERANCE`/`NEW_TOLERANCE`; `CHECK_IN_REMINDERS` and
`CHECK_OUT_REMINDERS` are the defaults Reset brings back), then add or update a test in
`app/src/test/.../ScheduleTest.kt`.

## Build and install

Requirements: Android Studio (its bundled JDK) and the Android SDK. Android 8.0+ phone.

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew testDebugUnitTest assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. With USB debugging on:

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\debug\app-debug.apk
```

Or copy the APK to the phone and open it (allow *Install unknown apps*). Reinstalling over an
existing copy keeps your history, as long as the APK is built on the same PC (same debug key).

## Making sure reminders arrive

1. Allow notifications when asked, and keep the *Alarm* and *Reminders* categories on.
2. **Settings → Apps → CheckIn → Battery → Unrestricted.** On Samsung also remove it from
   sleeping apps; on Xiaomi turn on Autostart and lock it in recents.
3. Android 12 only: allow *Alarms & reminders* for CheckIn.
4. Keep the phone's **alarm volume** up, and allow **alarms** in Do Not Disturb if you use it.
   Reminders set to *Notification* need CheckIn as an exception there.
   Then lock the phone and try **Test the alarm** on the Reminders screen.
5. Don't *Force stop* the app: that cancels its alarms until you open it again.

A pending reminder shows as the alarm-clock icon in the status bar.

## License

[MIT](LICENSE): free to use, copy, change and share.
