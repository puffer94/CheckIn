# CheckIn user guide

CheckIn reminds you to check in and out of work, and keeps your times on your phone.
It does **not** register anything with your employer: always use the reader at work as well.

This guide is for version 1.4. The pictures come from a simulated workday with made-up times.

- [First setup](#first-setup)
- [Check in](#check-in)
- [During your shift](#during-your-shift)
- [Check out](#check-out)
- [Reminders and alarms](#reminders-and-alarms)
- [Days off and history](#days-off-and-history)
- [Optional extras](#optional-extras)
- [What CheckIn asks for, and why](#what-checkin-asks-for-and-why)
- [Your data](#your-data)
- [Questions and problems](#questions-and-problems)

## First setup

1. Install the APK from the [releases page](https://github.com/puffer94/CheckIn/releases).
   If you already have CheckIn, choose **Update**. Don't uninstall it first: that deletes your history.
2. Open CheckIn, tap **Continue** and allow notifications. They are the reminders.
3. If CheckIn offers **Show it on the lock screen**, turn it on. You can then see and stop the alarm
   without unlocking your phone.
4. Tap the bell at the top, then **Test the alarm**, and lock your phone. It rings after 10 seconds.

That's all. Everything else is optional.

## Check in

<img src="images/check-in.png" width="270" alt="Home screen before check-in, with a countdown and the Check in now button">

- **Check in now** records the current time.
- **Other time** records a time earlier today, if you forgot to tap.
- **Day off** stops today's reminders.

You can check in from 6:50 AM, but the shift counts from 7:00 AM. After 10:00 AM you can still record
your time.

## During your shift

<img src="images/on-shift.png" width="270" alt="Home screen during a shift, showing the time left and the checkout time">

You see when you checked in, when to check out, and the latest checkout.

- **Change check-in** corrects the time. **Undo check-in** removes it, after asking.
- **Leave and return** notes time away, for example when you move between home and the office.

### Leave and return

<img src="images/leave-return.png" width="270" alt="Home screen while away, with the I'm back button">

Tap **Leave and return** when you go, and **I'm back** when you start again. Your checkout time and
reminders stay the same, and the time away isn't taken off your hours. Both times appear in your history.

Tapped it by mistake? Tap **I'm back** within a minute and nothing is noted.

## Check out

<img src="images/check-out.png" width="270" alt="Home screen shortly before checkout, with the Check out now button">

- **Check out now** records the current time. If you checked in at 7:00 AM, your checkout time is
  4:12 PM and the latest is 4:22 PM.
- **Checked out at another time** lets you enter the time yourself.

A checkout can't be undone in the app, so CheckIn asks first if it's before your checkout time.

### Leaving early

<img src="images/leave-early.png" width="270" alt="Early checkout question with the permission box ticked">

Tap **Check out early**. If your manager agreed, tick **I have permission to leave early**, then tap
**Check out**. Your history shows "Early, with permission". This is only a note for you: the app doesn't
tell your employer.

### Forgot to check out?

Until 6:50 AM the next morning, tap **Checked out at another time**. After that, scroll down to
**History** and tap **Add checkout** next to that day.

## Reminders and alarms

There are two kinds of reminder:

| | When, by default | What it does |
|---|---|---|
| **Notification** | 7:00, 8:00, 8:30, 9:00 and 9:30 AM, and 30 and 15 minutes before checkout | Sounds once, like a message. Quiet when your phone is on silent. |
| **Alarm** | 9:45 and 9:55 AM, and 5 minutes before checkout, at your checkout time and 5 minutes after | Rings for up to a minute until you stop it, even on silent. |

<img src="images/notifications.png" width="360" alt="The check-in reminder, with the buttons Check in now and Not working today">

<img src="images/alarm.png" width="270" alt="Dark alarm screen at 9:45, with a Check in now button and a large Stop button">

- **Check in now** or **Check out now** opens CheckIn and records the time. It appears on both kinds as
  soon as there is something to do.
- **Stop** silences an alarm. Unlocking your phone doesn't.
- The reminder stays on your phone until you have checked in or out.
- **Not working today** marks a day off.

### Change your reminders

<img src="images/reminders.png" width="270" alt="Reminders screen explaining the two kinds of reminder, with a button and a switch for each time">

Tap the bell at the top of the home screen.

- Tap the button under a reminder to switch between **Notification** and **Alarm**.
- Turn a reminder off with its switch, remove it with ✕, or add your own. At least one check-in and one
  checkout reminder must stay on.
- **Alarm sound** picks another sound, and **Test the alarm** lets you hear it.
- **Reset to default** brings back the original times.

## Days off and history

<img src="images/days-off-history.png" width="360" alt="Days off card with one planned day, and a history with hours, notes and an Add checkout button">

Scroll down on the home screen.

- **Add days off** picks one day or a range, and ✕ removes it. There are no reminders on those days.
- **History** shows your recent days, the hours worked and any notes.

## Optional extras

CheckIn works fine without these. To use one, scroll down to **Optional extras** and tap **Set up**.

### Work badge

Tap your NFC badge on your phone to check in and out. Your phone needs NFC.

> **CheckIn never writes to your badge.** It only reads the badge's ID. Pairing, testing and forgetting
> a badge change only what is saved on your phone.

**Pair your badge**

1. Tap **Pair badge** and hold the badge against the back of the phone.
2. When it says the badge was detected, **move the badge away**.
3. Tap **Scan again** and hold the same badge there once more.
4. The app goes into test mode. Tap the badge to see "Match. No time recorded."
5. Take the badge away, then tap **End test**.

**Use it**

<img src="images/badge-checkout.png" width="270" alt="Home screen after a badge tap, with the message Checked out at 4:13 PM">

Open CheckIn and hold the badge to the phone.

- In the morning it checks you in. From your checkout time it checks you out.
- In the 30 minutes before your checkout time it asks first, because you would be leaving early.
- At any other moment a tap changes nothing. It never checks you in on weekends, on days off, or before
  check-in opens.
- A badge that is already against the phone when the app opens, for example in the phone case, isn't
  used. Move it away, then tap again.

### Arrival reminder

Get one reminder per workday when you come within 150 m of work, between 6:50 AM and noon. It never
records a time for you.

1. Tap **Pick on map**. The first time, read the notice and tap **Open map**.

   <img src="images/map-notice.png" width="270" alt="Notice explaining what the map and address search share">

2. Search for an address or move the map, tap your workplace, then tap **Save pin**.

   <img src="images/map-pin.png" width="270" alt="Map with a pin and a circle showing the reminder area">

3. Allow *precise* location **all the time**. Without that, Android can't notice your arrival while the
   app is closed.
4. **Workplace saved** means it is ready.

   <img src="images/workplace-saved.png" width="360" alt="Optional extras with the work badge and the arrival reminder, showing Workplace saved">

You can also stand at work and tap **Use current location**. Android may notice your arrival up to about
30 minutes late, so keep your normal reminders on. **Forget workplace** stops this reminder and deletes
the place and its saved map images.

## What CheckIn asks for, and why

| | Needed? | Why |
|---|---|---|
| Notifications | **Needed** | They are the reminders. |
| Alarms | **Needed** | So reminders come at the exact minute. Only Android 12 makes you allow this yourself. |
| Lock screen | Recommended | So you can see and stop the alarm while your phone is locked. |
| Battery: Unrestricted | Optional | Reminders normally come on time without it. It only helps on phones that put apps to sleep. |
| Location, all the time | Only for the arrival reminder | To notice that you arrived, even when CheckIn is closed. |
| NFC | Only for the work badge | To read the badge's ID. |
| Internet | Only for the map | To show the map where you pick your workplace. |

If you choose **Not now** for something optional, CheckIn doesn't bring it up again. It only keeps a message
on the home screen when notifications or alarms are turned off, because it can't remind you without them.

You can read this in the app too: tap ⓘ at the top of the home screen.

## Your data

- Your times, reminders, workplace and badge are stored on your phone. There is no account, and there are
  no ads or tracking.
- Android's phone backup includes your times and reminders only if it is encrypted with your screen lock.
  Your workplace and badge are never backed up.
- CheckIn goes online only for the map. OpenStreetMap then sees your IP address and the area you view.
  Address searches go to your phone's address lookup service, usually Google.
- Uninstalling CheckIn deletes everything it saved on your phone.

## Questions and problems

**I hear the alarm, but see nothing on my lock screen.**
Your phone is blocking the alarm screen. Tap the bell, then **Test the alarm**. If it's blocked, CheckIn
offers to turn it on.

**Reminders are late or missing.**
See [Making sure reminders arrive](../README.md#making-sure-reminders-arrive).

**The badge can't be paired.**
Some badges use a new ID each time, and some phones can't read every type. Use **Check in now**.

**"Different badge" appears for my own badge.**
Tap **Forget badge** and pair it again.

**Can this damage or change my badge?**
No. CheckIn only reads the badge's ID. Your phone keeps a protected fingerprint of it, not the ID itself.

**"Arrival reminders paused" appears.**
Tap the button below it. It opens the setting that is missing.

---

Map images © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright).
