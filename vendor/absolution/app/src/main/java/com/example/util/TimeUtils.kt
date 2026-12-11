package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class ReminderPreset(val label: String) {
    LATER_TODAY("Later today"),
    TONIGHT("Tonight 7 PM"),
    TOMORROW_MORNING("Tomorrow 9 AM"),
    NEXT_WEEK("Next Monday")
}

object TimeUtils {
    fun computePresetMillis(preset: ReminderPreset, nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return when (preset) {
            ReminderPreset.LATER_TODAY -> {
                cal.add(Calendar.HOUR_OF_DAY, 3)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }
            ReminderPreset.TONIGHT -> {
                cal.set(Calendar.HOUR_OF_DAY, 19)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                if (cal.timeInMillis <= nowMillis + 15 * 60_000L) {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
                cal.timeInMillis
            }
            ReminderPreset.TOMORROW_MORNING -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                cal.set(Calendar.HOUR_OF_DAY, 9)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }
            ReminderPreset.NEXT_WEEK -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                while (cal.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
                cal.set(Calendar.HOUR_OF_DAY, 9)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }
        }
    }

    fun formatReminderRelative(targetMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diff = targetMillis - nowMillis
        val absDiff = abs(diff)
        val minutes = absDiff / 60_000L
        val hours = absDiff / 3_600_000L
        val days = absDiff / 86_400_000L

        if (diff < 0) {
            return when {
                minutes < 60 -> "Overdue ${minutes.coerceAtLeast(1)}m"
                hours < 24 -> "Overdue ${hours}h"
                else -> "Overdue ${days}d"
            }
        }

        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        val dateTimeFmt = SimpleDateFormat("EEE, MMM d · h:mm a", Locale.getDefault())
        val todayCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val targetCal = Calendar.getInstance().apply { timeInMillis = targetMillis }

        val sameDay = todayCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
            todayCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)

        val tomorrowCal = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }
        val isTomorrow = tomorrowCal.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
            tomorrowCal.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)

        return when {
            minutes < 60 -> "In ${minutes.coerceAtLeast(1)}m"
            sameDay -> "Today · ${timeFmt.format(Date(targetMillis))}"
            isTomorrow -> "Tomorrow · ${timeFmt.format(Date(targetMillis))}"
            else -> dateTimeFmt.format(Date(targetMillis))
        }
    }

    fun formatFullDateTime(millis: Long): String {
        val fmt = SimpleDateFormat("EEE, MMM d, yyyy · h:mm a", Locale.getDefault())
        return fmt.format(Date(millis))
    }

    fun formatRelative(targetMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diff = nowMillis - targetMillis
        if (diff < 0L) return formatReminderRelative(targetMillis, nowMillis)
        val seconds = diff / 1000L
        val minutes = diff / 60_000L
        val hours = diff / 3_600_000L
        val days = diff / 86_400_000L
        return when {
            seconds < 45L -> "just now"
            minutes < 60L -> "${minutes}m ago"
            hours < 24L -> "${hours}h ago"
            days < 7L -> "${days}d ago"
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(targetMillis))
        }
    }

    fun currentIsoLocalString(nowMillis: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        return fmt.format(Date(nowMillis))
    }

    fun parseLocalIsoToMillis(isoString: String?): Long? {
        if (isoString.isNullOrBlank()) return null
        val cleaned = isoString.trim()
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm"
        )
        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                sdf.isLenient = false
                val parsed = sdf.parse(cleaned)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // try next pattern
            }
        }
        return null
    }
}
