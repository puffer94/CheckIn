# Battery, background activity, location and data

What CheckIn does when you aren't looking at it, with the evidence for each claim, so the app can be audited.

- **Version checked:** v1.2, commit `801146e`, on 29 December 2026. Code links point to that exact commit. Check this page again when alarms, location, the map, permissions or libraries change.
- **Changed in v1.3:** reminders can ring like an alarm clock, which adds a service and five permissions. See [Reminders that ring](#reminders-that-ring-from-v13).
- **Changed in v1.4:** no new permissions. Phone backups now need encryption, see [Data outside the app](#mobile-data-and-network). The alarm rings until you press **Stop** or check in or out.
- **Measured on an emulator, not on a phone.** [Measurements for v1.4](#measurements-for-v14) has the results. The rest comes from reading the code, the released APK and Android's documentation. [Measure it yourself](#measure-it-on-a-phone) shows how to get figures for a real phone.

Each claim is marked with where it comes from:

| Mark | Meaning |
|---|---|
| **Code** | Read in CheckIn's source or its v1.2 APK. |
| **Android** | Google's or Samsung's documentation, or Android 16's public source code. A phone maker can change this behaviour. |
| **Estimate** | A conclusion or a guess. Not tested. |

## Summary

- CheckIn has no background service and doesn't stay running. Android wakes it briefly for a reminder or another event.
- Reminders keep working after you swipe the app away. **Force stop** ends them until you open the app again.
- With no workplace saved, there are no background location checks. With one saved, Android checks about every 30 minutes, day and night.
- CheckIn's own code goes online only for the workplace map and its address search.
- Battery and data use should be low: see the [measurements](#measurements-for-v14). Battery use on a real phone hasn't been measured yet.

## Measurements for v1.4

Android 17 emulator, 30 December 2026, with simulated clock times, badge taps and positions.

| What | Result |
|---|---|
| Running in the background while waiting for a check-in | Nothing: no service, no wake lock, no sensors, no location |
| Planned wake-ups | 1, for the next reminder. While a reminder is showing, 1 more that waits until the screen is on |
| While an alarm rings | 1 service and 1 wake lock. Both end with **Stop**, or by themselves after 60 seconds |
| Alarms on time | All default alarms rang within a second of their time: on silent, on vibrate, in Do Not Disturb with alarms allowed, and with battery saver on |
| Location, with nothing saved | No requests |
| Location, with a workplace saved | One 150 m area watched by Android. It is removed with **Forget workplace** |
| Mobile data without the map | 0 bytes |
| Opening the map | About 0.9 MB the first time, 0 bytes when opened again at the same place |
| Memory | Steady at 70–77 MB after 24 alarms, 40 rotations and 24 visits to Reminders. About 91 MB once the map has been open, and no more after opening it 17 times. Closed screens are released |
| Backup | Refused without encryption. With encryption, only the times and reminder settings are included, and restoring them works |

## Background activity

| Claim | Source | Evidence |
|---|---|---|
| The app has no services, so nothing of its own runs continuously in the background. | Code | The v1.2 APK's manifest lists no service. Source: [manifest 22–60](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/AndroidManifest.xml#L22-L60) |
| It doesn't request the wake lock permission (`WAKE_LOCK`), which apps need to keep the phone awake themselves. | Code | [manifest 5–20](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/AndroidManifest.xml#L5-L20) |
| Four events from the phone can start it: a restart, an app update, a clock change and a time zone change. | Code | [manifest 50–59](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/AndroidManifest.xml#L50-L59) |
| Its own alarms, an arrival alert, swiping away the countdown and "Not working today" can also start it. | Code | [`Reminders.kt` 95–112](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Reminders.kt#L95-L112), [`Arrival.kt` 151–187](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L151-L187) |
| Android draws the live countdown. The app doesn't run every second for it. | Code | [`Notifications.kt` 248–252](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Notifications.kt#L248-L252) |
| While a countdown is showing, the app updates its progress bar about every 5 minutes, using an alarm that doesn't wake a sleeping phone. | Code | [`Reminders.kt` 46–58](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Reminders.kt#L46-L58) |
| The on-screen clock updates every second, but only as part of the open screen. | Code | [`MainActivity.kt` 165–170](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/MainActivity.kt#L165-L170) |
| Badge (NFC) scanning starts when the app comes to the front and stops when it leaves. | Code | [`WorkplaceCard.kt` 152–183](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/WorkplaceCard.kt#L152-L183) |

## How reminders ring

| Claim | Source | Evidence |
|---|---|---|
| Only one reminder alarm is set at a time. When it fires, the app shows the reminder and sets the next one. | Code | [`Reminders.kt` 30–44](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Reminders.kt#L30-L44), [`Reminders.kt` 64–86](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Reminders.kt#L64-L86) |
| With the default times there are at most 12 reminders per workday: 7 for check-in and 5 for checkout. You can change them in the app. | Code | [`Schedule.kt` 107–115](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Schedule.kt#L107-L115), [`Schedule.kt` 136](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Schedule.kt#L136) |
| It is set as an alarm-clock alarm, which still fires on time while the phone is in deep sleep (Doze). | Code, Android | [`Reminders.kt` 77–82](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Reminders.kt#L77-L82), [Doze guide](https://developer.android.com/training/monitoring-device-state/doze-standby) |
| If exact alarms aren't allowed, it uses a less precise alarm that may ring late. | Code, Android | [`Reminders.kt` 83–85](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Reminders.kt#L83-L85), [Doze guide](https://developer.android.com/training/monitoring-device-state/doze-standby) |
| After a restart, an app update or a clock change, the app sets the alarm again. After a restart this normally happens once the phone is unlocked. | Code, Android | [`Reminders.kt` 115–124](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Reminders.kt#L115-L124) |

## Reminders that ring (from v1.3)

Version 1.3 can ring a reminder like an alarm clock. By default that is 9:45, 9:55, 5 minutes before checkout, the checkout time and 5 minutes after. These points come from the code in [`Alarm.kt`](../app/src/main/java/com/example/check_in/Alarm.kt) and [`AlarmScreen.kt`](../app/src/main/java/com/example/check_in/AlarmScreen.kt), unless marked otherwise.

- A service plays the sound, but only while an alarm rings. It ends when you press **Stop** or check in or out, and by itself after 1 minute. The rest of the time nothing runs in the background, as before.
- While it rings, the app keeps the phone awake, for at most 65 seconds.
- It uses the alarm sound and vibration at alarm volume, and turns the screen on. With the default times that is at most 5 alarms per workday, so the effect on the battery should be small (estimate).
- The sound is played from the phone. Nothing is downloaded or sent.

| New permission | Used for |
|---|---|
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` | Playing the alarm while the app is closed |
| `USE_FULL_SCREEN_INTENT` | Showing the alarm over the lock screen |
| `VIBRATE` | Vibrating while it rings |
| `WAKE_LOCK` | Keeping the phone awake while it rings |

## Closing the app

| | Swipe away from recent apps | Force stop ("Forzar cierre") |
|---|---|---|
| Screen, its clock and badge scanning | Stop | Stop |
| Reminders | Keep working | Stop until you open the app |
| Arrival alerts | Keep working | Stop until you open the app |
| After a phone restart | Reminders and arrival alerts are set again | Nothing until you open the app |

- **Android:** the alarm and the arrival area are held by the system, not by the open app, so swiping the app away doesn't remove them. Some phone makers are stricter.
- **Android:** a force-stopped app stays stopped until you use it again, and Android 15 and newer also cancel its pending intents, which alarms and arrival alerts depend on ([Android 15 changes](https://developer.android.com/about/versions/15/behavior-changes-all)).
- **Code:** opening the app sets the reminder again ([`MainActivity.kt` 126–131](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/MainActivity.kt#L126-L131)). It also restores arrival alerts if a workplace is saved and location is allowed all the time ([`Arrival.kt` 281–283](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L281-L283)).

## Battery setting

| Setting | What to expect | Source |
|---|---|---|
| Unrestricted ("No restringido") | Optional: reminders also rang on time without it on the emulator, but it helps on phones that put apps to sleep. It allows background use but doesn't cause any. Android doesn't limit how often the app's alarms run. | Android: [power limits](https://developer.android.com/topic/performance/power/power-details) |
| Optimized ("Optimizado") | Reminders should still ring on time. Progress updates and arrival checks may be late. Samsung can also put unused apps to sleep, which might stop reminders. | Android: [Doze guide](https://developer.android.com/training/monitoring-device-state/doze-standby), [power limits](https://developer.android.com/topic/performance/power/power-details), [Samsung: sleeping apps](https://www.samsung.com/us/support/answer/ANS00088422/). The effect on CheckIn is an estimate. |
| Restricted ("Restringida") | Avoid it. Android restricts the app's background work, so reminders may be late or missing. | Android: [power limits](https://developer.android.com/topic/performance/power/power-details). The effect on CheckIn is an estimate. |

Switching from Unrestricted to Optimized would probably save very little, because Android itself makes the regular location checks (estimate).

## Location

| Claim | Source | Evidence |
|---|---|---|
| With no workplace saved, there are no background location checks. | Code | [`Arrival.kt` 65–68](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L65-L68), [`Arrival.kt` 158–159](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L158-L159) |
| Without a saved workplace, the app asks for your location only when you tap "Save current location as work". | Code | [`Arrival.kt` 284–295](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L284-L295), [`Arrival.kt` 329](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L329) |
| With a workplace saved, the app asks Android to watch a 150 m area with no end date. This covers nights, weekends and days off too. | Code | [`Arrival.kt` 29](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L29), [`Arrival.kt` 64–75](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L64-L75) |
| Android 16's standard code then checks about every 30 minutes, or less often when you are very far away (up to 2 hours). | Android | [interval](https://github.com/aosp-mirror/platform_frameworks_base/blob/99b01a65cc4c104933788b3143285ab6bae65827/services/core/java/com/android/server/location/geofence/GeofenceManager.java#L487-L501), [30-minute default](https://github.com/aosp-mirror/platform_frameworks_base/blob/99b01a65cc4c104933788b3143285ab6bae65827/services/core/java/com/android/server/location/injector/SystemSettingsHelper.java#L72-L73) |
| Those checks ask for balanced power use, not high accuracy. Wi-Fi or mobile networks may be enough, but GPS can still be used. | Android | [default quality](https://github.com/aosp-mirror/platform_frameworks_base/blob/99b01a65cc4c104933788b3143285ab6bae65827/location/java/android/location/LocationRequest.java#L934-L940), [request](https://github.com/aosp-mirror/platform_frameworks_base/blob/99b01a65cc4c104933788b3143285ab6bae65827/services/core/java/com/android/server/location/geofence/GeofenceManager.java#L497-L501) |
| Android marks these checks as hidden from its usual app location-usage records, so the phone's privacy history may not show them. | Android | [request](https://github.com/aosp-mirror/platform_frameworks_base/blob/99b01a65cc4c104933788b3143285ab6bae65827/services/core/java/com/android/server/location/geofence/GeofenceManager.java#L499), [meaning](https://github.com/aosp-mirror/platform_frameworks_base/blob/99b01a65cc4c104933788b3143285ab6bae65827/location/java/android/location/LocationRequest.java#L1115-L1127). The effect on the privacy history is an estimate. |
| When Android reports an arrival, the app looks for an accurate position for up to 20 seconds, once check-in has opened. If it can't confirm, it tries again about every 10 minutes until noon. | Code | [`Arrival.kt` 151–187](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L151-L187), [`Badge.kt` 34–49](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Badge.kt#L34-L49) |
| These extra checks end after an alert or a check-in (with at most one more brief wake-up), or when Android reports that you left the area. They never run on weekends or days off. | Code | [`Arrival.kt` 151–166](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L151-L166), [`Badge.kt` 36–49](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Badge.kt#L36-L49) |
| "Forget workplace" removes the saved place and stops all of these checks. Reminders keep working. | Code | [`Arrival.kt` 57–62](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L57-L62), [`Arrival.kt` 332–345](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L332-L345) |
| The app stores one workplace, not a history of where you have been. | Code | [`Arrival.kt` 243–257](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Arrival.kt#L243-L257) |

## Mobile data and network

| Claim | Source | Evidence |
|---|---|---|
| Reminders, check-ins, history and badge scanning work offline. Records are kept on the phone. | Code | [`Store.kt` 9–44](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/Store.kt#L9-L44) |
| The app can go online: it has the `INTERNET` permission. | Code | [manifest 7–8](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/AndroidManifest.xml#L7-L8) |
| The workplace map downloads images from `tile.openstreetmap.org`. OpenStreetMap sees your IP address and the area you view. | Code | [`WorkplaceMap.kt` 76–86](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/WorkplaceMap.kt#L76-L86) |
| Address search uses the phone's address service, usually Google, and only when you search. | Code, Android | [`WorkplaceMap.kt` 128–149](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/WorkplaceMap.kt#L128-L149) |
| Map images are saved on the phone, so viewing the same area again can use less data. "Forget workplace" deletes them. | Code | [`WorkplaceMap.kt` 40–62](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/src/main/java/com/example/check_in/WorkplaceMap.kt#L40-L62) |
| There are no ads, analytics or syncing in the app's code, and none of its declared libraries is for those. | Code | [`build.gradle.kts`](https://github.com/puffer94/CheckIn/blob/801146eda58eeb8eaf683c0ff1be681b08f7289a/app/build.gradle.kts) |
| Using the map normally takes a few MB at most. | Estimate | Not measured. It depends on how much you pan and zoom. |

Data can also be used outside CheckIn's own code:

- **Location:** Android may use a little data to find your position. It normally counts under Google or the system (estimate).
- **Backup:** from v1.4, Android's phone backup includes your times and reminders only if it is encrypted with your screen lock. Moving directly to a new phone copies them too. The workplace and badge data are never included (code: [`backup_rules.xml`](../app/src/main/res/xml/backup_rules.xml), [`data_extraction_rules.xml`](../app/src/main/res/xml/data_extraction_rules.xml)).
- **Emoji font:** a standard Android library in the APK (`EmojiCompatInitializer`) may ask Google Play services for an emoji font (estimate).

## Permissions in the v1.2 APK

Read from `CheckIn-v1.2.apk` on the [v1.2 release](https://github.com/puffer94/CheckIn/releases/tag/v1.2). SHA-256: `fabd5cb2947b45b9d88bfc7af8c7fd0c8bc95117cb99375f23fa27d0f2c9c09e`.

| Permission | Used for |
|---|---|
| `NFC` | Reading the work badge |
| `INTERNET`, `ACCESS_NETWORK_STATE` | The workplace map |
| `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`, `ACCESS_BACKGROUND_LOCATION` | Saving the current location as work, and arrival alerts |
| `POST_NOTIFICATIONS`, `POST_PROMOTED_NOTIFICATIONS` | Reminders and the live countdown |
| `RECEIVE_BOOT_COMPLETED` | Setting reminders again after a restart |
| `USE_EXACT_ALARM`, `SCHEDULE_EXACT_ALARM` (Android 12 and 12L only) | Reminders that ring on time |
| `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | Added by a library to protect the app's internal messages. It gives no access to your data. |

## Measure it on a phone

The simplest way is to use the phone normally for a full workday, then look up CheckIn in **Settings → Battery** and its mobile data in the app's info screen. Try one day with a workplace saved and one without to see what arrival alerts cost.

With USB debugging on and `adb` installed, these commands show more. They haven't been run against CheckIn yet, and the output varies by phone:

```
adb shell dumpsys alarm
adb shell dumpsys location
adb shell dumpsys batterystats com.example.check_in
adb shell dumpsys netstats detail
```

Search the first two for `com.example.check_in` to see the pending reminder and the watched workplace area. That output can include your workplace's coordinates, so don't share it publicly.

| Still to measure | Result |
|---|---|
| Battery used in a workday, with a workplace saved | Not measured |
| Battery used in a workday, with no workplace saved | Not measured |
| Mobile data used in a month | Not measured |
| Reminders on time with the setting on Optimized | Not tested |
| Time between location checks on the owner's Samsung phone | Not measured |
