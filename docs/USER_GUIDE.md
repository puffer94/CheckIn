# CheckIn user guide

CheckIn reminds you to check in and out of work and keeps your times on your phone.
It does **not** register anything with your employer: always use the reader at work as well.

The pictures come from a simulated workday on an Android emulator, with made-up times and an
example workplace. Times follow the schedule from 28 December 2026.

- [First setup](#first-setup)
- [Check in](#check-in)
- [During your shift](#during-your-shift)
- [Check out](#check-out)
- [Notifications](#notifications)
- [Change your reminders](#change-your-reminders)
- [Days off and history](#days-off-and-history)
- [Work badge (optional)](#work-badge-optional)
- [Workplace arrival (optional)](#workplace-arrival-optional)
- [Questions and problems](#questions-and-problems)

## First setup

1. Install the APK from the [releases page](https://github.com/puffer94/CheckIn/releases).
   Updating over an older version keeps your history. Don't uninstall first: that deletes it.
2. Open CheckIn and allow notifications.
3. If a warning card appears on the home screen, follow it. Setting the battery use to
   *Unrestricted* helps reminders arrive on time.

The badge and workplace features are optional, and appear in versions after 1.1.

## Check in

<img src="images/check-in.png" width="270" alt="Home screen before check-in, with a countdown and the Check in now button">

- **Check in now** records the current time.
- **Other time** records a time earlier today, if you forgot to tap.
- **Day off** stops today's reminders.

The ring counts down to 10:00. You can check in from 6:50, but the shift counts from 7:00.
After 10:00 you can still record your time.

## During your shift

<img src="images/on-shift.png" width="270" alt="Home screen during a shift, showing the time left and the checkout time">

You see when you checked in, when to check out, and the latest checkout.
Made a mistake? Use **Change check-in** or **Undo check-in**.

## Check out

<img src="images/check-out.png" width="270" alt="Home screen shortly before checkout, with the Check out now button">

The card turns amber about 30 minutes before your checkout time. Tap **Check out now**, or
**Checked out at another time** to enter it yourself.

## Notifications

<img src="images/notifications.png" width="360" alt="An arrival reminder above the check-in countdown notification">

- **Time to check in** stays until you check in and returns if you swipe it away.
  **Not working today** marks a day off. A similar one appears before checkout.
- **Near work?** appears only if you set up [workplace arrival](#workplace-arrival-optional).

The look varies with your Android version.

## Change your reminders

<img src="images/reminders.png" width="270" alt="Reminders screen with a switch for each reminder time">

Tap the bell at the top of the home screen. Switch reminders on or off, remove them with ✕, or
add your own. At least one check-in and one checkout reminder must stay on.
**Reset to default** brings back the original times.

## Days off and history

<img src="images/days-off-history.png" width="360" alt="Days off card with one planned day, and a history of recent shifts">

Scroll down on the home screen. **Add days off** picks one day or a range, and ✕ removes it.
**History** shows your recent days and the hours worked.

## Work badge (optional)

Tap your NFC badge on your phone to check in. Your phone needs NFC. There are no pictures of
this part, because the emulator has no NFC reader.

> **CheckIn never writes to your badge.** It only reads the badge's ID. Pairing, testing and
> forgetting a badge change only what is saved on your phone, so the badge stays as it was.

**Pair your badge**

1. On the home screen, scroll to **Work badge**. If you see **Turn on NFC**, do that first.
2. Tap **Pair badge** and hold the badge against the back of the phone.
3. When it says the badge was detected, **move the badge away**.
4. Tap **Scan again** and hold the same badge there once more.
5. The app goes into test mode. Tap the badge to see "Match. No time recorded."
6. Take the badge away, then tap **End test**.

**Check in with it:** open CheckIn on the home screen and hold the badge to the phone.
You'll see "Checked in at" and the time.

- It only checks in. It never checks out or changes a time you already have.
- It does nothing on weekends, days off, or before check-in opens.
- Taps are ignored while the map or another dialog is open.
- Keep the badge away from the phone when you open the app, for example out of the phone case,
  so it can't be read by accident.
- **Test badge** compares a badge without recording. **Forget badge** removes the pairing.

## Workplace arrival (optional)

Get one reminder per workday when you are within 150 m of work, between 6:50 and noon.
It never records a time for you.

1. Under **Workplace arrival**, tap **Pick on map**. The first time, read the notice and tap
   **Open map**.

   <img src="images/map-notice.png" width="270" alt="Notice explaining what the map and address search share">

2. Search for an address or move the map, tap your workplace, then tap **Save pin**.
   The circle shows the 150 m area.

   <img src="images/map-pin.png" width="270" alt="Map with a pin and a circle showing the reminder area">

3. Allow what the app asks for: notifications, *precise* location, and location
   **all the time**. Without that, Android can't notice your arrival while the app is closed.

4. **Workplace saved** without "Arrival reminders paused" means it is ready.

   <img src="images/workplace-saved.png" width="360" alt="Workplace arrival card showing Workplace saved">

You can also stand at work and tap **Use current location**.

Android may notice your arrival up to about 30 minutes late, so keep your normal reminders on.
**Forget workplace** stops the reminders and deletes the place and its saved map images.

## Questions and problems

**Can this damage or change my badge?**
No. The app only reads the badge's ID. It never writes to the badge or opens its contents, and
uninstalling the app doesn't affect it. Your phone keeps a protected fingerprint of the ID, not
the ID itself.

**The badge can't be paired.**
Some badges use a new ID each time, and some phones can't read every type. Use **Check in now**.

**"Different badge" appears for my own badge.**
Tap **Forget badge** and pair it again.

**"Arrival reminders paused" appears.**
Tap the button below it. It opens the setting that is missing.

**Reminders are late or missing.**
See [Making sure reminders arrive](../README.md#making-sure-reminders-arrive).

**Where is my data?**
Your times are on your phone and may be included in your Android backup. Your workplace and badge
are left out of backups. The map contacts OpenStreetMap, and address searches use your phone's
address lookup service, usually Google.

---

Map images © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright).
