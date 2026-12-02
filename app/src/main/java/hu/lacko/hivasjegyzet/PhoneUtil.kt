package hu.lacko.hivasjegyzet

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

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

    private val honapok = arrayOf(
        "jan.", "febr.", "márc.", "ápr.", "máj.", "jún.",
        "júl.", "aug.", "szept.", "okt.", "nov.", "dec."
    )
    private val napok = arrayOf("hétfő", "kedd", "szerda", "csütörtök", "péntek", "szombat", "vasárnap")

    /**
     * Egységes időpont mindenhol:
     *  ma · dec. 2. 07:40 | tegnap · dec. 1. 16:20 | hétfő · nov. 30. 10:05 |
     *  múlt hét kedd · nov. 24. 14:32 | 2 hete kedd · nov. 17. 14:32 |
     *  nem idei: … · 25. dec. 3. 11:00   (a hét hétfőn kezdődik)
     */
    fun formatDateTime(millis: Long): String {
        if (millis <= 0) return "-"
        val zone = ZoneId.systemDefault()
        val dt = Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()
        val d = dt.toLocalDate()
        val today = LocalDate.now(zone)
        val nap = napok[d.dayOfWeek.value - 1]
        val ezAHet = today.minusDays(today.dayOfWeek.value - 1L)
        val azAHet = d.minusDays(d.dayOfWeek.value - 1L)
        val hetek = ChronoUnit.WEEKS.between(azAHet, ezAHet)
        val rel = when {
            d == today -> "ma"
            d == today.minusDays(1) -> "tegnap"
            hetek <= 0 -> nap
            hetek == 1L -> "múlt hét $nap"
            else -> "$hetek hete $nap"
        }
        val ev = if (d.year != today.year) "%02d. ".format(d.year % 100) else ""
        val datum = "$ev${honapok[d.monthValue - 1]} ${d.dayOfMonth}."
        return "$rel · $datum %02d:%02d".format(dt.hour, dt.minute)
    }

    /** Ugyanaz a forma, mint a formatDateTime – hogy mindenhol egyforma legyen. */
    fun formatDate(millis: Long): String = formatDateTime(millis)

    fun formatDuration(sec: Long): String {
        if (sec <= 0) return ""
        val m = sec / 60
        val s = sec % 60
        return if (m >= 60) "${m / 60}ó ${m % 60}p" else "%d:%02d".format(m, s)
    }
}
