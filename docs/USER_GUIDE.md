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

The badge and workplace features are optional. This guide is for version 1.3 or newer.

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
Made a mistake checking in? Use **Change check-in** or **Undo check-in**.

### Moving between home and the office

Tap **Leave and return** when you go, and **I'm back** when you start again. Both times appear in
your history. Your checkout time stays the same: check in at 7:00, move at 11:00, and it is still
16:12. Reminders continue as normal, and the time away isn't taken off your hours.

Tapped it by mistake? Tap **I'm back** within a minute and nothing is noted. If your work
needs it, use the reader or your work computer as well.

<img src="images/leave-return.png" width="270" alt="Home screen while away, with the I'm back button">

## Check out

<img src="images/check-out.png" width="270" alt="Home screen shortly before checkout, with the Check out now button">

The card turns amber about 30 minutes before your checkout time. Tap **Check out now**, or
**Checked out at another time** to enter it yourself. If it's before your checkout time, the app
asks first.

A checkout can't be undone in the app.

Forgot to check out? Until check-in opens at 6:50 the next morning, use **Checked out at another time**
to enter when you left. **Check out now** asks first then, because it would record the current time.

### Leaving early

Tap **Check out early** when you leave. The app asks first. If you forget, enter the time later with
**Checked out at another time**, which appears about 30 minutes before your checkout time. If your
manager agreed, tick **I have permission to leave early**, then tap **Check out**. Your history shows
"Early, with permission". This is only a note for you: the app doesn't tell your employer.

<img src="images/leave-early.png" width="270" alt="Early checkout question with the permission box ticked">

## Notifications

<img src="images/notifications.png" width="360" alt="An arrival reminder above the check-in countdown notification">

- **Time to check in** stays until you check in and returns if you swipe it away.
  **Not working today** marks a day off. A similar one appears before checkout.
- **Near work?** appears only if you set up [workplace arrival](#workplace-arrival-optional).

The look varies with your Android version.

### Reminders that ring

<img src="images/alarm.png" width="270" alt="Alarm screen at 9:45 with a large Stop button and an Open CheckIn button">

Early reminders are normal notifications. From 9:45, and from 5 minutes before checkout, CheckIn
rings like an alarm clock: at alarm volume, even on vibrate or silent, and over the lock screen.

Press **Stop**, open CheckIn, or check in or out to silence it. It stops by itself after 1 minute.
While you are using the phone, it shows a banner with **Stop** instead.

## Change your reminders

<img src="images/reminders.png" width="270" alt="Reminders screen with the alarm settings, and an alarm or notification button and a switch for each reminder">

Tap the bell at the top of the home screen. Switch reminders on or off, remove them with ✕, or
add your own. At least one check-in and one checkout reminder must stay on.
**Reset to default** brings back the original times.

Tap the **Alarm** or **Notification** button under a reminder to switch between them. A notification
follows your phone's sound mode. **Sound** picks any alarm sound on your phone. **Test the alarm**
rings after 10 seconds, so you can lock the phone and check it.

## Days off and history

<img src="images/days-off-history.png" width="360" alt="Days off card with one planned day, and a history of recent shifts">

Scroll down on the home screen. **Add days off** picks one day or a range, and ✕ removes it.
**History** shows your recent days and the hours worked.

## Work badge (optional)

Tap your NFC badge on your phone to check in. Your phone needs NFC. The picture below
uses a simulated tap, because the emulator has no NFC reader.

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

**Check out with it:** tap the badge again when your shift ends. It works like **Check out now** and
saves straight away. If you checked in at 7:00, that is from 16:12, and 16:22 at the latest.

In the 30 minutes before your checkout time the app asks first, because you would be leaving early.
To leave earlier than that, use **Check out early**.

<img src="images/badge-checkout.png" width="270" alt="Home screen after a badge tap, with the message Checked out at 4:13 PM">

- Extra taps during your shift change nothing. The app shows your checkout time.
- It never checks you in on weekends, days off, or before check-in opens.
- Taps are ignored while the map or another dialog is open.
- A badge that is already against the phone when the app opens, for example in the phone case, is
  not used. Move it away, then tap again. Moving it around in the case could still count as a tap,
  so it's best kept elsewhere.
- After checkout, more taps change nothing.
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
