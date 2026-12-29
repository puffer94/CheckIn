# Review handoff for Claude

Please review `feature/badge-and-workplace` against `main` at `26cc068`.
The feature commits are `a41a23b` (badge and arrival) and `8ae6cba` (map).
Start with `git diff 26cc068...HEAD -- app`. Report findings in severity order
with file and line, reproduction steps, user impact, and suggested fixes.
Separate confirmed defects from questions that require a device. Leave merging
and publishing to the owner.

## Intended behaviour

- Pair one NFC badge with two separate scans. On the home screen, a matching
  tap records a local check-in. Other badges, repeat taps, test scans, days off
  and weekends must leave records untouched. From the checkout time a tap
  checks out exactly like the button. In the 30 minutes before, and the day
  after a forgotten checkout, both ask first.
- The employee still has to use the workplace terminal. CheckIn only compares
  a salted fingerprint of the Android tag ID. It does not read badge contents.
  IDs can be absent, random or shared. This is a convenience feature and cannot
  prove badge ownership.
- Workplace monitoring is optional and independent of NFC. Save the current
  position or pick a pin remotely. Entering the area should remind the user
  to check in at both the terminal and in the app. Location must never write
  attendance. Keep scheduled reminders working without either feature.
- Pilot defaults are a 150 m radius and one arrival alert per weekday from
  when check-in opens (06:50) to noon exclusive, skipping days off and existing check-ins.
  These are initial choices for feedback. Entering earlier and staying inside
  is checked again when the window opens.

## Review priorities

Source files below are under `app/src/main/java/com/example/check_in/`.

1. **Accidental check-ins** — Inspect reader lifecycle and callbacks in
   `WorkplaceCard.kt`. Try leaving the badge against the phone when ending
   test mode, rotating, navigating away, opening the map or returning from
   settings. Verify two independent taps for pairing. Compare `Badge.kt`
   with manual check-in rules in `MainActivity.kt` and `Schedule.kt`,
   including late check-ins and yesterday's open shift.
2. **Arrival reliability** — Trace `Arrival.kt` and `Reminders.kt` across
   permission denial or revocation, reboot, app update, duplicate entries,
   and moving or forgetting a pin. Check whether an old area remains active
   if registration fails. Confirm the UI reports failure and offers recovery.
3. **Map and privacy** — Check `WorkplaceMap.kt` for stale search results,
   rotation, offline handling, and a pin differing from what gets saved.
   Map tiles come from OpenStreetMap via osmdroid 6.1.20. Address search uses
   Android Geocoder when available. Review network disclosure, attribution,
   caching, and backup exclusions for `workplace.xml` in both backup XML files.
4. **Build scope** — The pilot build uses a separate app ID and label. Feature
   code and permissions live in the main source set and will also ship in a
   release built from this branch. Check release optimisation before merging.

## Reproduce and verify

From the repository root in PowerShell, or select **pilot** in Android Studio.

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat testDebugUnitTest assemblePilot
```

The APK is `app/build/outputs/apk/pilot/app-pilot.apk`. Install **CheckIn Pilot**
alongside v1.1. Its records and settings are separate. Both apps can send
scheduled reminders if notifications are enabled.

**Previously verified** — Pilot built and 18 unit tests passed, including
three in `BadgeTest.kt`. On the emulator, address search, placing a pin,
saving without permissions, reopening the saved area and forgetting it worked.
The emulator had no NFC reader.

**Still needed** — On a physical phone, pair the owner's badge, compare a
second badge in test mode, then verify a single intended check-in and repeat
tap protection. Test real arrival with the screen locked, including after a
reboot. Verify no duplicate alert on re-entry and no alert after forgetting
the workplace. Release build and device behaviour remain unverified here.
Keep badge IDs and real workplace coordinates out of logs and review notes.
