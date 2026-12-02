package hu.lacko.hivasjegyzet

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import java.util.TimeZone

/** Esemény beírása a telefon naptárába, emlékeztetőkkel. */
object CalendarUtil {

    val PERMS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    /** Emlékeztető lehetőségek: felirat → perc. */
    val REMINDERS = listOf(
        "15 perccel előtte" to 15,
        "1 órával előtte" to 60,
        "2 órával előtte" to 120,
        "1 nappal előtte" to 1440
    )
    /** Alapból bepipálva: 2 órával előtte */
    val DEFAULT_CHECKED = booleanArrayOf(false, false, true, false)

    fun hasPerms(ctx: Context) = PERMS.all {
        ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    /** A fő (lehetőleg Google-fiókos) naptár, amibe írni lehet. */
    private fun calendarId(ctx: Context): Long? {
        val proj = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE
        )
        var best: Long? = null
        var bestScore = -1
        try {
            ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, proj, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val access = c.getInt(3)
                    if (access < CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR) continue
                    var score = 0
                    if (c.getInt(1) == 1) score += 4
                    if (c.getString(2) == "com.google") score += 2
                    if (c.getInt(4) == 1) score += 1
                    if (score > bestScore) { bestScore = score; best = c.getLong(0) }
                }
            }
        } catch (_: Exception) {}
        return best
    }

    /** @return true, ha sikerült */
    fun addEvent(
        ctx: Context, title: String, description: String,
        startMillis: Long, durationMin: Int, reminderMinutes: List<Int>
    ): Boolean {
        val calId = calendarId(ctx) ?: return false
        return try {
            val ev = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calId)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DESCRIPTION, description)
                put(CalendarContract.Events.DTSTART, startMillis)
                put(CalendarContract.Events.DTEND, startMillis + durationMin * 60_000L)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                put(CalendarContract.Events.HAS_ALARM, if (reminderMinutes.isEmpty()) 0 else 1)
            }
            val uri = ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, ev) ?: return false
            val eventId = uri.lastPathSegment?.toLong() ?: return false
            for (m in reminderMinutes) {
                val r = ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, m)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                }
                ctx.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, r)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
