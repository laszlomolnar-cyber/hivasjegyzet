package hu.lacko.hivasjegyzet

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class CallEntry(
    val number: String,
    val key: String,
    val type: Int,
    val date: Long,
    val duration: Long,
    val cachedName: String?
)

data class CallStats(
    val total: Int,
    val last30: Int,
    val missed30: Int,
    val lastCall: CallEntry?,
    val recent: List<CallEntry>
)

object CallInfo {

    private fun has(ctx: Context, perm: String) =
        ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

    /** Név a telefonkönyvből (ha szerepel benne). */
    fun contactName(ctx: Context, number: String?): String? {
        if (number.isNullOrBlank() || !has(ctx, Manifest.permission.READ_CONTACTS)) return null
        return try {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)
            )
            ctx.contentResolver.query(
                uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Mit írjunk ki egy számhoz:
     *  - telefonkönyvben van → csak a név, a szám sehol
     *  - nincs, de van saját megnevezés → név, a szám a dátumsor jobb oldalán
     *  - egyik sincs → a név helyén maga a szám, máshol nem
     */
    data class Who(val title: String, val numberRight: String)

    fun who(ctx: Context, key: String, number: String, cachedName: String? = null): Who {
        val label = NotesDb.get(ctx).person(key)?.label?.takeIf { it.isNotBlank() }
        val contact = contactName(ctx, number) ?: cachedName?.takeIf { it.isNotBlank() }
        return when {
            contact != null -> Who(if (label != null && label != contact) "$label ($contact)" else label ?: contact, "")
            label != null -> Who(label, number)
            else -> Who(number, "")
        }
    }

    /** Megjelenítendő név (lásd: who). */
    fun displayName(ctx: Context, key: String, number: String): String = who(ctx, key, number).title

    fun typeLabel(type: Int): String = when (type) {
        CallLog.Calls.INCOMING_TYPE -> "↙ bejövő"
        CallLog.Calls.OUTGOING_TYPE -> "↗ kimenő"
        CallLog.Calls.MISSED_TYPE -> "✕ nem fogadott"
        CallLog.Calls.REJECTED_TYPE -> "⊘ elutasított"
        CallLog.Calls.BLOCKED_TYPE -> "⊘ letiltott"
        CallLog.Calls.VOICEMAIL_TYPE -> "hangposta"
        else -> "hívás"
    }

    /** Egy szám hívás-előzményei a telefon hívásnaplójából. */
    fun stats(ctx: Context, number: String, recentLimit: Int = 5): CallStats {
        val empty = CallStats(0, 0, 0, null, emptyList())
        if (!has(ctx, Manifest.permission.READ_CALL_LOG)) return empty
        val key = PhoneUtil.key(number)
        if (key.isEmpty()) return empty
        val tail = key.takeLast(7)
        val list = ArrayList<CallEntry>()
        try {
            ctx.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE,
                    CallLog.Calls.DURATION, CallLog.Calls.CACHED_NAME
                ),
                "${CallLog.Calls.NUMBER} LIKE ?",
                arrayOf("%$tail"),
                "${CallLog.Calls.DATE} DESC"
            )?.use { c ->
                while (c.moveToNext()) {
                    val n = c.getString(0) ?: continue
                    if (PhoneUtil.key(n) != key) continue
                    list.add(CallEntry(n, key, c.getInt(1), c.getLong(2), c.getLong(3), c.getString(4)))
                }
            }
        } catch (e: Exception) {
            return empty
        }
        val since = System.currentTimeMillis() - 30L * 86_400_000L
        val in30 = list.filter { it.date >= since }
        return CallStats(
            total = list.size,
            last30 = in30.size,
            missed30 = in30.count { it.type == CallLog.Calls.MISSED_TYPE || it.type == CallLog.Calls.REJECTED_TYPE },
            lastCall = list.firstOrNull(),
            recent = list.take(recentLimit)
        )
    }

    /** Legutóbbi hívások, számonként egyszer. */
    fun recentDistinct(ctx: Context, limit: Int = 80): List<CallEntry> {
        if (!has(ctx, Manifest.permission.READ_CALL_LOG)) return emptyList()
        val seen = HashSet<String>()
        val out = ArrayList<CallEntry>()
        try {
            ctx.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE,
                    CallLog.Calls.DURATION, CallLog.Calls.CACHED_NAME
                ),
                null, null, "${CallLog.Calls.DATE} DESC"
            )?.use { c ->
                var scanned = 0
                while (c.moveToNext() && out.size < limit && scanned < 2000) {
                    scanned++
                    val n = c.getString(0) ?: continue
                    val k = PhoneUtil.key(n)
                    if (k.isEmpty() || !seen.add(k)) continue
                    out.add(CallEntry(n, k, c.getInt(1), c.getLong(2), c.getLong(3), c.getString(4)))
                }
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun statsLine(s: CallStats): String {
        if (s.total == 0) return "Még nem volt hívás ezzel a számmal a hívásnaplóban."
        val sb = StringBuilder()
        sb.append("Összesen ${s.total} hívás")
        sb.append(" · 30 napban ${s.last30}")
        if (s.missed30 > 0) sb.append(" (ebből ${s.missed30} nem fogadott)")
        s.lastCall?.let {
            sb.append("\nUtoljára: ${PhoneUtil.formatDateTime(it.date)}, ${typeLabel(it.type)}")
            val d = PhoneUtil.formatDuration(it.duration)
            if (d.isNotEmpty()) sb.append(", $d")
        }
        return sb.toString()
    }
}
