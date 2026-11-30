package hu.lacko.hivasjegyzet

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object PhoneUtil {

    /**
     * Egységes kulcs egy telefonszámhoz, hogy a "+36 30 123 4567",
     * a "06301234567" és a "301234567" ugyanannak számítson.
     */
    fun key(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val plus = raw.trim().startsWith("+")
        var d = raw.filter { it.isDigit() }
        when {
            d.startsWith("0036") -> d = d.substring(4)
            plus && d.startsWith("36") -> d = d.substring(2)
            d.startsWith("06") -> d = d.substring(2)
            !plus && d.startsWith("36") && d.length >= 10 -> d = d.substring(2)
        }
        return d
    }

    private val hu = Locale("hu", "HU")

    fun formatDateTime(millis: Long): String {
        if (millis <= 0) return "-"
        val now = Calendar.getInstance()
        val c = Calendar.getInstance().apply { timeInMillis = millis }
        val time = SimpleDateFormat("HH:mm", hu).format(Date(millis))
        val sameYear = now.get(Calendar.YEAR) == c.get(Calendar.YEAR)
        val dayDiff = daysBetween(c, now)
        return when {
            dayDiff == 0 -> "ma $time"
            dayDiff == 1 -> "tegnap $time"
            dayDiff in 2..6 -> "$dayDiff napja, $time"
            sameYear -> SimpleDateFormat("MMM d. HH:mm", hu).format(Date(millis))
            else -> SimpleDateFormat("yyyy. MMM d. HH:mm", hu).format(Date(millis))
        }
    }

    fun formatDate(millis: Long): String =
        SimpleDateFormat("yyyy.MM.dd. HH:mm", hu).format(Date(millis))

    private fun daysBetween(a: Calendar, b: Calendar): Int {
        val x = a.clone() as Calendar
        val y = b.clone() as Calendar
        for (cal in listOf(x, y)) {
            cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        }
        return ((y.timeInMillis - x.timeInMillis) / 86_400_000L).toInt()
    }

    fun formatDuration(sec: Long): String {
        if (sec <= 0) return ""
        val m = sec / 60
        val s = sec % 60
        return if (m >= 60) "${m / 60}ó ${m % 60}p" else "%d:%02d".format(m, s)
    }
}
