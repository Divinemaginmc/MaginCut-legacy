# Planner engine: reminders, alarms, goals, timers (draft)

**Status: plan only, nothing built yet.**

**Owner decisions (3 Dec):**
- **Morning briefing is ON by default at 7:30.** The time can be changed or the briefing turned off in Settings.
- **Home-screen widget: yes** (today's next reminders and a running timer).
- **Ship the reliability fixes early:** real alarms, no re-ringing after a restart, Done/Snooze from the notification, and timers that survive the app closing. These go in the first release (v-2:2) with the chat privacy fix and the memes.
Planner is engine 10 of 16 (`docs/ENGINES.md`). It covers 6 files and about 2,100 lines today, plus the reminder and timer parts of `RecallViewModel`.

## What I found in the code (important)
| Area | Today | Problem |
|---|---|---|
| **Reminders** | A loop inside the app checks every **10 seconds** for due memories (`RecallViewModel.startReminderMonitor`) | **Reminders only fire while the app is open.** There's no `AlarmManager`, no alarm receiver and no reboot handling. If the app is closed or Android kills it, **reminders never ring**. |
| **Repeated notifications** | The "already notified" list is kept only in memory (`notifiedReminderIds`) | Every time the app restarts, **every overdue reminder notifies and rings again**. |
| **Timer** | The countdown ticks inside the app every second (`runTimerTicker`) | If the app is closed or killed, **the timer stops silently** and never rings. |
| **Snooze** | `snoozedUntilMillis` on the memory | Snooze only works from inside the app, not from the notification. |
| **Repeating reminders** | None | No "every day at 7", "weekdays" or "every Monday". |
| **Goals and streaks** | `DailyGoalComponents`, `DailyConsistencyCard` (UI-side logic) | Works, but the logic lives in the UI and doesn't sync. |

## The design
```
Planner  (engine, managed by Absolution)
├─ Scheduler    real Android alarms · fire with the app closed · survive reboots/time-zone changes
├─ Reminders    one-time · repeating · natural language ("tomorrow 7am") · snooze from notification
├─ Alarms       loud alarm mode (full-screen) · sounds · vibration · gentle wake-up
├─ Timers       run with the app closed · live countdown in the notification · multiple timers
├─ Timeline     Today · Upcoming · Overdue · calendar strip · drag to reschedule
├─ Goals        daily goals · streaks · streak freeze · weekly review
├─ Briefing     morning briefing (+ a Mentor line from MAGIN-X)
├─ Quiet hours  respects Do Not Disturb · bedtime
└─ Widgets      home-screen widget: today's reminders + timer
```

### 1. Scheduler: alarms that really fire
- Each reminder becomes a **real Android alarm** (`AlarmManager`), so it rings **even when the app is closed**, as alarm and calendar apps do.
- **Survives restarts:**
  - After a phone reboot, a time-zone change or an app update, all future reminders are scheduled again (boot and time-change receivers).
- **Exact timing:**
  - It uses Android's exact-alarm permission. Android 14+ asks the user once, with a one-screen explanation ("so your reminders ring on time").
  - If the user says no, reminders still fire within a few minutes (inexact alarms) and the app shows a small hint.
- **No repeats after restarts:** fired, done and snoozed states are stored in the database, so a reminder rings once and never again on restart.
- **One alarm per reminder, even across phones:**
  - The reminder time lives on the memory (Memory engine). Planner schedules it on every signed-in phone.
  - Marking it done or snoozing on one phone syncs, and the other phones cancel theirs.

### 2. Reminders
- **Kinds:** one-time, plus **repeating** (daily, weekdays, weekly on chosen days, monthly, every N hours or days).
- **Natural language through MAGIN-X:** "remind me tomorrow at 7", "every Monday gym", "in 20 minutes call mom". It's parsed into a reminder you confirm. It works in the MAGIN-X chat too.
- **Notification buttons:** **Done** · **Snooze** (10 min / 1 h / tomorrow morning) · **Open**. No need to open the app.
- **Overdue:** shown at the top of the Timeline with a gentle badge. It never re-rings by itself.

### 3. Alarms (loud mode)
- **Two levels per reminder:**
  - **Notification**, the default: a sound plus a banner.
  - **Alarm:** a full-screen ringing screen, even on the lock screen, with big Stop and Snooze buttons.
  - Android 14+ needs permission for full-screen alarms. The app asks only when the user picks Alarm.
- **Sounds:** the existing alarm sounds (`AlarmSoundPlayer`), vibration patterns, and an optional gentle volume ramp.
- **Ringing time:** stops by itself after 5 minutes and notes it as missed.

### 4. Timers
- **Keeps running with the app closed:**
  - The timer stores its *end time*, not a ticking counter. It schedules an alarm for the end and shows a **live countdown in the notification** (the system's built-in countdown, so it's battery-free).
- **Notification buttons:** Pause · +5 min · Stop.
- **Several timers at once,** each with a name ("pasta", "focus").
- **Focus mode (optional):** a 25/5 Pomodoro cycle with a streak count.

### 5. Timeline
- **Today · Upcoming · Overdue · Done**, plus a scrollable calendar strip.
- **Gestures:** drag a reminder to another day to reschedule; swipe for done or snooze.
- **Built from AbsoluteMagin Kit Blocks**, so the owner can restyle it in the Director.

### 6. Goals and streaks
- **Kept:** daily goals and the consistency card.
- **Upgraded:**
  - Streaks sync to the cloud.
  - **Streak freeze:** one missed day a week doesn't break the streak.
  - **Weekly review** on Sunday ("you finished 12 of 15, best day Wednesday").
- **XP:** finishing goals gives XP in the Arcade & Social engine (ranks like 🥷 SHINOBI).

### 7. Morning briefing
- A daily notification, **on by default at 7:30** (changeable or off in Settings):
  - today's reminders and goals;
  - "you saved this a year ago";
  - **one Absurd Mentor line** from MAGIN-X ("To avoid a bad day, wake up at night 🌙").
- It reuses today's `ProactiveBriefingCard`.

### 8. Quiet hours
- **Bedtime window:** a window when only Alarm-level reminders can ring. Everything else waits until the window ends.
- **Do Not Disturb:** respects the phone's setting. Notification-level reminders stay silent, and alarms follow the system's alarm rules.

### 9. Home-screen widget (owner: yes)
- Today's next 3 reminders and a running timer, with tap to open and a ✓ button to mark done.

## Files
| Part | Today | Becomes |
|---|---|---|
| Scheduler (new) | — (a 10-second loop in `RecallViewModel`) | `planner/schedule/*`: alarm scheduler, boot and time-change receivers, notification actions |
| Reminders | `ui/components/ReminderPickerDialog.kt`, the reminder fields on `MemoryItem` | `planner/reminders/*` (repeat rules, natural-language parsing through MAGIN-X skills) |
| Alarms | `util/AlarmSoundPlayer.kt`, `util/NotificationHelper.kt` | `planner/alarm/*` (full-screen alarm activity, sounds) on Core Device notifications |
| Timers | `ui/components/TaskTimerComponents.kt`, `RecallViewModel.runTimerTicker` | `planner/timers/*` (end-time timers, notification countdown) |
| Timeline | `ui/screens/RemindersTimelineScreen.kt` | Blocks built with the AbsoluteMagin Kit |
| Goals | `ui/components/DailyGoalComponents.kt`, `DailyConsistencyCard.kt` | `planner/goals/*` + Blocks |
| Briefing | `ui/components/ProactiveBriefingCard.kt` | `planner/briefing/*` (text from MAGIN-X skills) |

## Order
1. **Real alarms + no repeat-on-restart + snooze/done from notifications.** This is a reliability fix and can ship early.
2. **Timers that survive the app closing.**
3. **Repeating reminders + natural-language entry.**
4. **Timeline and goals** rebuilt on the Kit, plus streak freeze and weekly review.
5. **Morning briefing, quiet hours and the widget.**

## Checks
- **Unit tests:**
  - Repeat-rule maths (next time for daily, weekdays, monthly on the 31st, and daylight-saving changes).
  - The "fire once" state across restarts; the snooze maths.
  - Timer end-time maths; quiet-hours deferral.
- **Live tests:**
  - Set a reminder 2 minutes ahead, **swipe the app away**, and it still rings.
  - Reboot the phone, and the reminder still rings.
  - Start a 1-minute timer, close the app, and it rings.
