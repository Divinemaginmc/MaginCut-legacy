package com.example.engine.planner

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.util.NotificationHelper
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * ⚑ LANDMARK Planner engine · Scheduler (v-2:2). Every active reminder is a real Android alarm, so it
 * rings with the app closed, survives reboots / time-zone changes ([PlannerBootReceiver]) and never
 * rings twice for the same time after a restart (fired keys are saved). Exact alarms when Android
 * allows them (Settings → Alarms & reminders), otherwise within a few minutes.
 * Notification actions: ✓ Done (applied to the memory next time the app opens) and 💤 Snooze 10 min.
 */
object ReminderScheduler {
    data class Reminder(val id: String, val title: String, val text: String, val at: Long)

    private const val PREFS = "planner_scheduler"
    private const val K_SET = "set"
    private const val K_FIRED = "fired"
    private const val K_DONE = "done"
    private const val K_SOUND = "sound"
    private const val K_SNOOZE = "snoozed"

    fun alarmSound(c: Context): String? = prefs(c).getString(K_SOUND, null)
    const val ACTION_FIRE = "com.absolute.magin.planner.FIRE"
    const val ACTION_DONE = "com.absolute.magin.planner.DONE"
    const val ACTION_SNOOZE = "com.absolute.magin.planner.SNOOZE"
    const val SNOOZE_MS = 10 * 60_000L

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    internal fun key(id: String, at: Long) = "$id@$at"

    fun wasFired(c: Context, id: String, at: Long): Boolean = prefs(c).getStringSet(K_FIRED, emptySet())!!.contains(key(id, at))

    fun markFired(c: Context, id: String, at: Long) {
        val p = prefs(c)
        val s = p.getStringSet(K_FIRED, emptySet())!!.toMutableSet()
        s += key(id, at)
        // keep the newest 300 keys
        val trimmed = if (s.size > 300) s.sortedBy { it.substringAfterLast('@').toLongOrNull() ?: 0L }.takeLast(300).toSet() else s
        p.edit().putStringSet(K_FIRED, trimmed).apply()
    }

    fun canExact(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        val am = c.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return runCatching { am.canScheduleExactAlarms() }.getOrDefault(false)
    }

    /** Make Android's alarms match [items] (the active reminders). Cheap; call whenever they change. */
    fun sync(c: Context, items: List<Reminder>, alarmSound: String? = null) {
        val ctx = c.applicationContext
        if (alarmSound != null) prefs(ctx).edit().putString(K_SOUND, alarmSound).apply()
        val old = load(ctx)
        val now = System.currentTimeMillis()
        val keep = items.filter { it.at > now - 60_000 && !wasFired(ctx, it.id, it.at) }
        val keepIds = keep.map { it.id }.toSet()
        old.filter { it.id !in keepIds }.forEach { cancel(ctx, it.id) }
        keep.forEach { r -> if (old.none { it == r }) schedule(ctx, r) }
        save(ctx, keep)
        runCatching { BriefingWidget.refresh(ctx) }
        runCatching { MorningBriefing.schedule(ctx) }
        // Snoozed alarms share the reminder's PendingIntent: re-arm them (unless the reminder is gone).
        val allIds = items.map { it.id }.toSet()
        val snoozes = snoozed(ctx).filter { it.id in allIds }
        saveSnoozes(ctx, snoozes)
        snoozes.forEach { schedule(ctx, it) }
    }

    /** Remember a snooze so [sync]/[restore] never cancel it. */
    fun addSnooze(c: Context, r: Reminder) {
        val ctx = c.applicationContext
        saveSnoozes(ctx, snoozed(ctx).filter { it.id != r.id } + r)
        schedule(ctx, r)
    }

    private fun snoozed(c: Context): List<Reminder> {
        val now = System.currentTimeMillis()
        return decode(prefs(c).getString(K_SNOOZE, null)).filter { it.at > now - 60_000 && !wasFired(c, it.id, it.at) }
    }

    private fun saveSnoozes(c: Context, list: List<Reminder>) = prefs(c).edit().putString(K_SNOOZE, encode(list)).apply()

    /** After reboot / time change / app update: re-arm everything saved. */
    fun restore(c: Context) {
        val ctx = c.applicationContext
        load(ctx).forEach { if (!wasFired(ctx, it.id, it.at)) schedule(ctx, it) }
        snoozed(ctx).forEach { schedule(ctx, it) }
    }

    private fun pending(c: Context, id: String, r: Reminder?): PendingIntent {
        val i = Intent(c, PlannerAlarmReceiver::class.java).setAction(ACTION_FIRE).putExtra("id", id)
        if (r != null) i.putExtra("title", r.title).putExtra("text", r.text).putExtra("at", r.at)
        return PendingIntent.getBroadcast(c, ("alarm:$id").hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun schedule(c: Context, r: Reminder) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pending(c, r.id, r)
        val at = r.at.coerceAtLeast(System.currentTimeMillis() + 1_000)
        runCatching {
            when {
                Build.VERSION.SDK_INT >= 23 && canExact(c) -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                Build.VERSION.SDK_INT >= 23 -> am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
                else -> am.setExact(AlarmManager.RTC_WAKEUP, at, pi)
            }
        }.onFailure { runCatching { am.set(AlarmManager.RTC_WAKEUP, at, pi) } }
    }

    fun cancel(c: Context, id: String) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching { am.cancel(pending(c, id, null)) }
    }

    // ---- "Done" taps from the notification, applied by the app on next open
    fun addPendingDone(c: Context, id: String) {
        val p = prefs(c); p.edit().putStringSet(K_DONE, p.getStringSet(K_DONE, emptySet())!! + id).apply()
    }

    fun takePendingDone(c: Context): Set<String> {
        val p = prefs(c); val s = p.getStringSet(K_DONE, emptySet())!!.toSet()
        if (s.isNotEmpty()) p.edit().remove(K_DONE).apply()
        return s
    }

    internal fun encode(list: List<Reminder>): String = JSONArray().apply {
        list.forEach { put(JSONObject().put("id", it.id).put("t", it.title).put("x", it.text).put("at", it.at)) }
    }.toString()

    internal fun decode(raw: String?): List<Reminder> = runCatching {
        val a = JSONArray(raw ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it) }.map { Reminder(it.getString("id"), it.optString("t"), it.optString("x"), it.getLong("at")) }
    }.getOrDefault(emptyList())

    private fun load(c: Context) = decode(prefs(c).getString(K_SET, null))

    /** The active reminders as last synced by the app (used by the morning briefing and the widget). */
    fun scheduled(c: Context): List<Reminder> = load(c.applicationContext)
    private fun save(c: Context, list: List<Reminder>) = prefs(c).edit().putString(K_SET, encode(list)).apply()

    internal fun notifId(id: String) = 4200 + (id.hashCode() and 0x3fff)

    fun notify(c: Context, id: String, title: String, text: String) {
        if (!NotificationHelper.hasNotificationPermission(c)) return
        NotificationHelper.createNotificationChannels(c)
        fun action(a: String, req: Int) = PendingIntent.getBroadcast(
            c, (a + id).hashCode() + req, Intent(c, PlannerAlarmReceiver::class.java).setAction(a).putExtra("id", id).putExtra("title", title).putExtra("text", text),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(
            c, id.hashCode(), Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(c, NotificationHelper.CHANNEL_REMINDERS_ID)
            .setSmallIcon(R.drawable.ic_stat_nexus)
            .setContentTitle("Absolution Recall: $title")
            .setContentText(text.ifBlank { "Scheduled memory recall is due now." }.take(120))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, "✓ Done", action(ACTION_DONE, 1))
            .addAction(0, "💤 Snooze 10 min", action(ACTION_SNOOZE, 2))
            .build()
        runCatching { NotificationManagerCompat.from(c).notify(notifId(id), n) }
    }
}

/** Alarm fired / Done / Snooze. Works with the app closed. */
class PlannerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            MorningBriefing.ACTION_FIRE -> { runCatching { MorningBriefing.fire(context) }; return }
            MorningBriefing.ACTION_OFF -> { runCatching { MorningBriefing.setOn(context, false) }; return }
        }
        val id = intent.getStringExtra("id") ?: return
        val title = intent.getStringExtra("title").orEmpty()
        val text = intent.getStringExtra("text").orEmpty()
        when (intent.action) {
            ReminderScheduler.ACTION_FIRE -> {
                val at = intent.getLongExtra("at", 0L)
                if (ReminderScheduler.wasFired(context, id, at)) return
                ReminderScheduler.markFired(context, id, at)
                ReminderScheduler.notify(context, id, title, text)
                // The user's alarm sound, kept alive briefly with goAsync (the app may be closed).
                val pending = goAsync()
                val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
                runCatching {
                    val name = ReminderScheduler.alarmSound(context)
                    val pref = com.example.model.AlarmSoundPreference.entries.firstOrNull { it.name == name }
                        ?: com.example.model.AlarmSoundPreference.ZEN_BELL
                    com.example.util.AlarmSoundPlayer.playAlarm(context, pref, loop = false, scope = scope)
                }
                scope.launch { kotlinx.coroutines.delay(8_000); pending.finish() }
            }
            ReminderScheduler.ACTION_DONE -> {
                ReminderScheduler.addPendingDone(context, id)
                NotificationManagerCompat.from(context).cancel(ReminderScheduler.notifId(id))
            }
            ReminderScheduler.ACTION_SNOOZE -> {
                NotificationManagerCompat.from(context).cancel(ReminderScheduler.notifId(id))
                ReminderScheduler.addSnooze(context, ReminderScheduler.Reminder(id, title, text, System.currentTimeMillis() + ReminderScheduler.SNOOZE_MS))
            }
        }
    }
}

/** Reboot, time / time-zone change, app update: re-arm the saved alarms. */
class PlannerBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runCatching { ReminderScheduler.restore(context) }
        runCatching { MorningBriefing.schedule(context) }
        runCatching { BriefingWidget.refresh(context) }
    }
}
