package hu.lacko.hivasjegyzet

/**
 * Jegyzetek hívásokhoz rendelése.
 * - Ha a jegyzethez kézzel választottunk hívást (callDate > 0), ahhoz tartozik.
 * - Különben ahhoz a híváshoz, ami alatt vagy aminek a vége után 30 percen belül írtuk.
 */
object Timeline {

    const val AFTER_MS = 30 * 60_000L
    private const val BEFORE_MS = 60_000L

    data class CallWithNotes(val call: CallEntry, val notes: List<Note>)

    /** A hívás, amihez a jegyzet tartozik (a hívások időrendben csökkenő sorrendben). */
    fun callFor(note: Note, calls: List<CallEntry>): CallEntry? {
        if (note.callDate > 0) {
            calls.firstOrNull { it.date == note.callDate }?.let { return it }
            // Ha a pontos hívás már nincs a naplóban, a legközelebbi 2 percen belül.
            return calls.minByOrNull { kotlin.math.abs(it.date - note.callDate) }
                ?.takeIf { kotlin.math.abs(it.date - note.callDate) < 120_000L }
        }
        return calls.firstOrNull { matches(note, it) }
    }

    /** Időben ehhez a híváshoz tartozik-e (kézi hozzárendelésnél csak a pontos egyezés számít). */
    fun matches(note: Note, call: CallEntry): Boolean {
        if (note.callDate > 0) return note.callDate == call.date
        val end = call.date + call.duration * 1000L
        return note.created >= call.date - BEFORE_MS && note.created <= end + AFTER_MS
    }

    /** Hívások a hozzájuk tartozó jegyzetekkel + a hívás nélküli jegyzetek. */
    fun build(calls: List<CallEntry>, notes: List<Note>): Pair<List<CallWithNotes>, List<Note>> {
        val byCall = HashMap<Long, MutableList<Note>>()
        val loose = ArrayList<Note>()
        for (n in notes) {
            val c = callFor(n, calls)
            if (c == null) loose.add(n) else byCall.getOrPut(c.date) { ArrayList() }.add(n)
        }
        val list = calls.map { c ->
            CallWithNotes(c, byCall[c.date]?.sortedBy { it.created } ?: emptyList())
        }
        return list to loose.sortedByDescending { it.created }
    }
}
