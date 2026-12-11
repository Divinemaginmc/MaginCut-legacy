package com.example.engine.planner

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.util.NotificationHelper
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * ⚑ LANDMARK Planner engine · Morning briefing (NOT_BUILT A10) + home-screen widget (A11).
 *
 * Every day at 7:30 (on by default, switch in Settings → Alarms) a notification lists today's reminders
 * and the latest vault briefing. It reads the reminder list that [ReminderScheduler] already keeps for its
 * alarms, so it works with the app closed and never opens the database from a background broadcast.
 * The alarm is inexact (no special permission) and re-armed after reboots by [PlannerBootReceiver].
 * The [BriefingWidget] shows the same "today" view on the home screen.
 */
object MorningBriefing {
    const val ACTION_FIRE = "com.absolute.magin.planner.BRIEFING"
    const val ACTION_OFF = "com.absolute.magin.planner.BRIEFING_OFF"
    const val NOTIF_ID = 4190
    const val HOUR = 7
    const val MINUTE = 30

    private const val PREFS = "morning_briefing"
    private const val K_ON = "on"
    private const val K_SNAPSHOT = "snapshot"
    private const val K_LAST_DAY = "last_day"
    private const val REQ_ALARM = 7300
    private const val REQ_OFF = 7301
    private const val REQ_OPEN = 7302

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isOn(c: Context): Boolean = prefs(c).getBoolean(K_ON, true)

    fun setOn(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(K_ON, on).apply()
        if (on) schedule(c) else cancel(c)
    }

    /** The vault summary line the app last showed (Home briefing card). Shown under today's reminders. */
    fun saveSnapshot(c: Context, text: String) {
        // "Next self-reminder in 2 h: …" goes stale by morning; keep only the timeless part after it.
        val t = text.trim()
        val clean = (if (t.startsWith("Next self-reminder")) t.substringAfter("\". ", "") else t).trim().take(240)
        if (clean.isEmpty() || clean == prefs(c).getString(K_SNAPSHOT, null)) return
        prefs(c).edit().putString(K_SNAPSHOT, clean).apply()
        BriefingWidget.refresh(c)
    }

    private fun snapshot(c: Context): String? = prefs(c).getString(K_SNAPSHOT, null)

    // ---- pure helpers (unit-tested in MorningBriefingTest)

    /** Next [hour]:[minute] strictly after [now] (+30 s so a just-fired alarm moves to tomorrow). */
    fun nextAt(now: Long, tz: TimeZone = TimeZone.getDefault(), hour: Int = HOUR, minute: Int = MINUTE): Long {
        val cal = Calendar.getInstance(tz).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= now + 30_000L) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    fun dayKey(now: Long, tz: TimeZone = TimeZone.getDefault()): String {
        val cal = Calendar.getInstance(tz).apply { timeInMillis = now }
        return String.format(Locale.US, "%04d-%02d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }

    private fun clock(at: Long, tz: TimeZone): String {
        val cal = Calendar.getInstance(tz).apply { timeInMillis = at }
        return String.format(Locale.US, "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    }

    /** Today's reminders (from now until midnight), earliest first. */
    fun today(items: List<ReminderScheduler.Reminder>, now: Long, tz: TimeZone = TimeZone.getDefault()): List<ReminderScheduler.Reminder> {
        val today = dayKey(now, tz)
        return items.filter { it.at >= now - 60_000L && dayKey(it.at, tz) == today }.sortedBy { it.at }
    }

    /** Notification title + body for the 7:30 briefing. */
    fun compose(
        items: List<ReminderScheduler.Reminder>,
        snapshot: String?,
        now: Long,
        tz: TimeZone = TimeZone.getDefault()
    ): Pair<String, String> {
        val list = today(items, now, tz)
        val title = when (list.size) {
            0 -> "☀️ Good morning: nothing scheduled today"
            1 -> "☀️ Good morning: 1 reminder today"
            else -> "☀️ Good morning: ${list.size} reminders today"
        }
        val lines = list.take(5).map { "${clock(it.at, tz)} · ${it.title.ifBlank { "Reminder" }.take(60)}" }.toMutableList()
        if (list.size > 5) lines += "+${list.size - 5} more"
        if (!snapshot.isNullOrBlank()) lines += snapshot
        if (lines.isEmpty()) lines += "A clear day. Tell MAGIN-X what to remember and when."
        return title to lines.joinToString("\n")
    }

    /** Widget title + body: the next 3 reminders (today shows the time, later days the date too). */
    fun widgetText(
        items: List<ReminderScheduler.Reminder>,
        snapshot: String?,
        now: Long,
        tz: TimeZone = TimeZone.getDefault()
    ): Pair<String, String> {
        val next = items.filter { it.at >= now - 60_000L }.sortedBy { it.at }.take(3)
        val today = dayKey(now, tz)
        val tomorrow = dayKey(now + 86_400_000L, tz)
        val lines = next.map { r ->
            val day = when (dayKey(r.at, tz)) {
                today -> ""
                tomorrow -> "Tomorrow "
                else -> dayKey(r.at, tz).substring(5) + " "
            }
            "$day${clock(r.at, tz)} · ${r.title.ifBlank { "Reminder" }.take(48)}"
        }
        val body = when {
            lines.isNotEmpty() -> lines.joinToString("\n")
            !snapshot.isNullOrBlank() -> snapshot
            else -> "No reminders yet. Tap to add one."
        }
        val count = today(items, now, tz).size
        val title = if (count == 0) "Absolution · Today" else "Absolution · $count today"
        return title to body
    }

    // ---- Android side

    private fun alarmIntent(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, REQ_ALARM, Intent(c, PlannerAlarmReceiver::class.java).setAction(ACTION_FIRE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /** Arm the next 7:30 (idempotent: the same PendingIntent replaces the old alarm). */
    fun schedule(c: Context) {
        val ctx = c.applicationContext
        if (!isOn(ctx)) return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val at = nextAt(System.currentTimeMillis())
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent(ctx)) }
            .onFailure { runCatching { am.set(AlarmManager.RTC_WAKEUP, at, alarmIntent(ctx)) } }
    }

    fun cancel(c: Context) {
        val ctx = c.applicationContext
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching { am.cancel(alarmIntent(ctx)) }
        runCatching { NotificationManagerCompat.from(ctx).cancel(NOTIF_ID) }
    }

    /** The alarm went off: post once per day (skipped if the phone was off until the afternoon), re-arm. */
    fun fire(c: Context) {
        val ctx = c.applicationContext
        if (!isOn(ctx)) return
        val now = System.currentTimeMillis()
        val day = dayKey(now)
        val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        if (prefs(ctx).getString(K_LAST_DAY, null) != day && hour < 12) {
            prefs(ctx).edit().putString(K_LAST_DAY, day).apply()
            val (title, body) = compose(ReminderScheduler.scheduled(ctx), snapshot(ctx), now)
            post(ctx, title, body)
        }
        BriefingWidget.refresh(ctx)
        schedule(ctx)
    }

    private fun post(c: Context, title: String, body: String) {
        if (!NotificationHelper.hasNotificationPermission(c)) return
        NotificationHelper.createNotificationChannels(c)
        val open = PendingIntent.getActivity(
            c, REQ_OPEN, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val off = PendingIntent.getBroadcast(
            c, REQ_OFF, Intent(c, PlannerAlarmReceiver::class.java).setAction(ACTION_OFF),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(c, NotificationHelper.CHANNEL_REMINDERS_ID)
            .setSmallIcon(R.drawable.ic_stat_nexus)
            .setContentTitle(title)
            .setContentText(body.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, "Stop daily briefing", off)
            .build()
        runCatching { NotificationManagerCompat.from(c).notify(NOTIF_ID, n) }
    }

    internal fun widgetViews(c: Context): RemoteViews {
        val (title, body) = widgetText(ReminderScheduler.scheduled(c), snapshot(c), System.currentTimeMillis())
        val open = PendingIntent.getActivity(
            c, REQ_OPEN + 1, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return RemoteViews(c.packageName, R.layout.widget_briefing).apply {
            setTextViewText(R.id.widget_briefing_title, title)
            setTextViewText(R.id.widget_briefing_body, body)
            setOnClickPendingIntent(R.id.widget_briefing_root, open)
        }
    }
}

/** Home-screen widget "Absolution · Today": next reminders, tap to open the app. */
class BriefingWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        runCatching {
            val views = MorningBriefing.widgetViews(context)
            appWidgetIds.forEach { appWidgetManager.updateAppWidget(it, views) }
        }
    }

    companion object {
        /** Redraw every placed widget (cheap no-op when none is on the home screen). */
        fun refresh(c: Context) {
            runCatching {
                val ctx = c.applicationContext
                val manager = AppWidgetManager.getInstance(ctx) ?: return
                val ids = manager.getAppWidgetIds(ComponentName(ctx, BriefingWidget::class.java))
                if (ids != null && ids.isNotEmpty()) manager.updateAppWidget(ids, MorningBriefing.widgetViews(ctx))
            }
        }
    }
}
