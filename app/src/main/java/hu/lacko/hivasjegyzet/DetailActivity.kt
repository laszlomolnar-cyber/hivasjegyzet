package hu.lacko.hivasjegyzet

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.util.TypedValue
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

class DetailActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_NUMBER = "number"
        const val EXTRA_FOCUS_NOTE = "focus_note"
        const val EXTRA_DICTATE = "dictate"
        const val EXTRA_CALL_DATE = "call_date"
    }

    private lateinit var number: String
    private lateinit var key: String
    private lateinit var labelEt: EditText
    private lateinit var summaryEt: EditText
    private lateinit var newNoteEt: EditText
    private var loadedLabel = ""
    private var loadedSummary = ""
    /** Melyik híváshoz kerüljön az új jegyzet (0 = automatikus, idő alapján). */
    private var targetCallDate = 0L
    private var targetCallLabel = ""

    private val db get() = NotesDb.get(this)

    /** Melyik mezőbe kerüljön a diktált szöveg. */
    private var dictTarget: EditText? = null

    /** Naptár-engedély után ezt a jegyzetet visszük a naptárba. */
    private var pendingCalNote: Note? = null

    private val calPerms =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val n = pendingCalNote
            pendingCalNote = null
            if (n != null && CalendarUtil.hasPerms(this)) pickDate(n)
            else if (n != null) toast("A naptárba íráshoz engedélyezd a Naptár hozzáférést.")
        }

    private val speech =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val text = res.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            val et = dictTarget ?: return@registerForActivityResult
            if (text.isNullOrEmpty()) return@registerForActivityResult
            val cur = et.text.toString().trimEnd()
            val add = text.replaceFirstChar { it.uppercase() }
            val joined = if (cur.isEmpty()) add else "$cur $add"
            et.setText(joined)
            et.setSelection(joined.length)
            et.requestFocus()
        }

    private fun dictate(target: EditText) {
        dictTarget = target
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hu-HU")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hu-HU")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Mondd a jegyzetet…")
        }
        try {
            speech.launch(i)
        } catch (e: Exception) {
            toast("A diktálás nem érhető el. Használd a billentyűzet 🎤 gombját.")
        }
    }

    // ---------- Nagyító: a képernyő közepén lévő jegyzet nagyobb ----------

    private val noteViews = ArrayList<TextView>()
    /** Jegyzetenként a normál bal behúzás (hívás alatti jegyzetnél beljebb van). */
    private val noteIndent = HashMap<TextView, Int>()
    private var adjusting = false
    private val baseSp = 15f
    private val extraSp = 7f // középen: 22sp

    private fun centerInScroll(sv: View, v: View): Float {
        var y = v.top.toFloat()
        var p = v.parent as? View
        while (p != null && p !== sv) { y += p.top; p = p.parent as? View }
        return y + v.height / 2f
    }

    /** Görgetés közben folyamatosan: minél közelebb van a jegyzet a közepéhez, annál nagyobb. */
    private fun applyFocus() {
        if (adjusting) return
        val sv = findViewById<android.widget.ScrollView>(R.id.scroll)
        if (sv.height == 0 || noteViews.isEmpty()) return
        val center = sv.scrollY + sv.height / 2f
        val range = sv.height * 0.32f
        val focus = noteViews.minByOrNull { kotlin.math.abs(centerInScroll(sv, it) - center) }
        val before = focus?.let { centerInScroll(sv, it) - sv.scrollY }
        var changed = false
        for (tv in noteViews) {
            val dist = kotlin.math.abs(centerInScroll(sv, tv) - center)
            val f = (1f - dist / range).coerceIn(0f, 1f)
            val e = f * f * (3f - 2f * f) // lágy átmenet
            val size = baseSp + extraSp * e
            val cur = tv.tag as? Float ?: baseSp
            if (kotlin.math.abs(cur - size) > 0.1f) {
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
                tv.tag = size
                changed = true
            }
            tv.background?.alpha = (110 + 145 * e).toInt()
            tv.translationZ = dp(8) * e
            // Középen a buborék a képernyő teljes szélességére kinyúlik (a lap 16dp-s margóján túl).
            (tv.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                val indent = noteIndent[tv] ?: 0
                val pad = dp(16)
                val start = (indent * (1f - e) - pad * e).toInt()
                val end = (-pad * e).toInt()
                if (lp.marginStart != start || lp.marginEnd != end) {
                    lp.marginStart = start
                    lp.marginEnd = end
                    tv.layoutParams = lp
                    changed = true
                }
            }
        }
        // A középen lévő buborék maradjon a helyén, a szomszédai húzódjanak félre.
        if (changed && focus != null && before != null) {
            adjusting = true
            sv.post {
                val after = centerInScroll(sv, focus) - sv.scrollY
                val dy = (after - before).toInt()
                if (dy != 0) sv.scrollBy(0, dy)
                adjusting = false
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_detail)
        findViewById<View>(R.id.scroll).setOnScrollChangeListener { _, _, _, _, _ -> applyFocus() }
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        labelEt = findViewById(R.id.d_label)
        summaryEt = findViewById(R.id.d_summary)
        newNoteEt = findViewById(R.id.d_new_note)
        loadFromIntent(intent)

        val saveBtn = findViewById<MaterialButton>(R.id.d_save)
        saveBtn.setOnClickListener {
            saveFields(force = true)
            showSaved(saveBtn)
        }
        findViewById<MaterialButton>(R.id.d_add).setOnClickListener { addNote() }
        findViewById<MaterialButton>(R.id.d_mic_note).setOnClickListener { dictate(newNoteEt) }
        findViewById<MaterialButton>(R.id.d_mic_summary).setOnClickListener { dictate(summaryEt) }
        findViewById<MaterialButton>(R.id.d_call).setOnClickListener {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))))
        }
        findViewById<MaterialButton>(R.id.d_preview).setOnClickListener {
            saveFields(force = false)
            if (!Settings.canDrawOverlays(this)) {
                toast("Ehhez kell a „Megjelenítés más alkalmazások felett” engedély (főképernyő).")
            } else {
                OverlayController.show(this, number, "Előnézet")
                toast("Lépj ki az appból, hogy lásd. Bezárás: ✕")
            }
        }
    }

    /** Mentés visszajelzés: a gomb felpattan, 2 mp-ig sötétebb és „✓ Mentve” felirat. */
    private val resetSaveBtn = Runnable {
        findViewById<MaterialButton>(R.id.d_save)?.apply {
            text = "Mentés"
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#00897B"))
        }
    }

    private fun showSaved(btn: MaterialButton) {
        btn.removeCallbacks(resetSaveBtn)
        btn.text = "✓ Mentve"
        btn.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#00695C"))
        btn.animate().cancel()
        btn.scaleX = 1f
        btn.scaleY = 1f
        btn.animate().scaleX(1.15f).scaleY(1.15f).setDuration(120)
            .withEndAction {
                btn.animate().scaleX(1f).scaleY(1f).setDuration(180)
                    .setInterpolator(OvershootInterpolator(3f)).start()
            }.start()
        btn.postDelayed(resetSaveBtn, 2000)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        saveFields(force = false)
        setIntent(intent)
        loadFromIntent(intent)
    }

    private fun loadFromIntent(i: Intent) {
        number = i.getStringExtra(EXTRA_NUMBER) ?: ""
        key = PhoneUtil.key(number)
        if (key.isEmpty()) { finish(); return }
        val p = db.person(key)
        loadedLabel = p?.label ?: ""
        loadedSummary = p?.summary ?: ""
        labelEt.setText(loadedLabel)
        summaryEt.setText(loadedSummary)
        newNoteEt.setText("")
        targetCallDate = 0L
        render()
        val cd = i.getLongExtra(EXTRA_CALL_DATE, 0L)
        if (cd > 0) {
            val c = CallInfo.stats(this, number, 200).recent.firstOrNull { it.date == cd }
            setTarget(cd, c?.let { callLabel(it) } ?: PhoneUtil.formatDateTime(cd))
        } else if (i.getBooleanExtra(EXTRA_DICTATE, false)) {
            newNoteEt.requestFocus()
            newNoteEt.postDelayed({ dictate(newNoteEt) }, 400)
        } else if (i.getBooleanExtra(EXTRA_FOCUS_NOTE, false)) {
            newNoteEt.requestFocus()
            newNoteEt.postDelayed({
                getSystemService(InputMethodManager::class.java)
                    ?.showSoftInput(newNoteEt, InputMethodManager.SHOW_IMPLICIT)
            }, 300)
        }
    }

    private fun render() {
        val who = CallInfo.who(this, key, number)
        title = who.title
        findViewById<TextView>(R.id.d_name).text = who.title
        val contact = CallInfo.contactName(this, number)
        // A szám csak akkor látszik, ha nincs a telefonkönyvben, de van saját megnevezése.
        findViewById<TextView>(R.id.d_number).apply {
            text = who.numberRight
            visibility = if (who.numberRight.isBlank()) View.GONE else View.VISIBLE
        }
        labelEt.hint = contact ?: "pl. Kovács Béla – bérlő, Kossuth u. 12."

        val stats = CallInfo.stats(this, number, 100)
        findViewById<TextView>(R.id.d_stats).text = CallInfo.statsLine(stats)
        // Napló: a hívások a hozzájuk írt jegyzetekkel, és a hívás nélküli jegyzetek, időrendben.
        val box = findViewById<LinearLayout>(R.id.d_notes)
        box.removeAllViews()
        noteViews.clear()
        noteIndent.clear()
        // A kinagyított buborék kilóghat a lap margójára.
        box.clipChildren = false
        (box.parent as? android.view.ViewGroup)?.apply { clipChildren = false; clipToPadding = false }
        val (timeline, loose) = Timeline.build(stats.recent, db.notes(key))
        val items = ArrayList<Pair<Long, () -> Unit>>()
        for (item in timeline) items.add(item.call.date to { addCallRow(box, item) })
        for (n in loose) items.add(n.created to { addNoteView(box, n, PhoneUtil.formatDate(n.created), 0) })
        if (items.isEmpty()) {
            box.addView(TextView(this).apply {
                text = "Még nincs se hívás, se jegyzet."
                setTextColor(getColor(R.color.card_muted))
                setPadding(0, dp(6), 0, 0)
            })
        }
        items.sortedByDescending { it.first }.forEach { it.second() }
        // Üres hely a végén, hogy az utolsó jegyzet is a képernyő közepére görgethető legyen.
        if (noteViews.isNotEmpty()) {
            box.addView(View(this), LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, resources.displayMetrics.heightPixels / 3
            ))
        }
        findViewById<View>(R.id.scroll).post { applyFocus() }
    }

    private fun callLabel(c: CallEntry): String {
        val d = PhoneUtil.formatDuration(c.duration)
        return "${PhoneUtil.formatDateTime(c.date)} · ${CallInfo.typeLabel(c.type)}" + if (d.isNotEmpty()) " · $d" else ""
    }

    private fun addCallRow(box: LinearLayout, item: Timeline.CallWithNotes) {
        val c = item.call
        val head = TextView(this).apply {
            text = "📞 " + callLabel(c) + if (item.notes.isEmpty()) "   ＋ jegyzet" else ""
            setTextColor(getColor(if (item.notes.isEmpty()) R.color.card_muted else R.color.card_text))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            if (item.notes.isNotEmpty()) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(10), 0, dp(2))
            setOnClickListener { setTarget(c.date, callLabel(c)) }
        }
        box.addView(head)
        for (n in item.notes) addNoteView(box, n, PhoneUtil.formatDateTime(n.created), dp(18))
    }

    private fun addNoteView(box: LinearLayout, n: Note, header: String, indent: Int) {
        val tv = TextView(this).apply {
            text = "$header   ✏️\n${n.text}"
            setTextColor(getColor(R.color.card_text))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundResource(R.drawable.summary_bg)
            background.mutate().alpha = 110
            // Koppintásra (vagy hosszan nyomva) szerkeszthető, mentés után is bármikor.
            setOnClickListener { editNote(n) }
            isLongClickable = true
            setOnLongClickListener { editNote(n); true }
        }
        noteViews.add(tv)
        noteIndent[tv] = indent
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6); marginStart = indent }
        box.addView(tv, lp)
    }

    /** Kiválasztott hívás: az új jegyzet ehhez kerül. */
    private fun setTarget(callDate: Long, label: String) {
        targetCallDate = callDate
        targetCallLabel = label
        val tv = findViewById<TextView>(R.id.d_call_target)
        tv.text = "📞 Jegyzet ehhez a híváshoz: $label   ✕"
        tv.visibility = View.VISIBLE
        tv.setOnClickListener { clearTarget() }
        newNoteEt.requestFocus()
        findViewById<View>(R.id.scroll).post {
            (findViewById<View>(R.id.scroll) as android.widget.ScrollView).smoothScrollTo(0, tv.top - dp(40))
        }
        newNoteEt.postDelayed({
            getSystemService(InputMethodManager::class.java)
                ?.showSoftInput(newNoteEt, InputMethodManager.SHOW_IMPLICIT)
        }, 300)
    }

    private fun clearTarget() {
        targetCallDate = 0L
        targetCallLabel = ""
        findViewById<TextView>(R.id.d_call_target).visibility = View.GONE
    }

    private fun addNote() {
        val t = newNoteEt.text.toString().trim()
        if (t.isEmpty()) { toast("Írj be valamit."); return }
        saveFields(force = false)
        db.addNote(key, number, t, callDate = targetCallDate)
        clearTarget()
        newNoteEt.setText("")
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(newNoteEt.windowToken, 0)
        render()
        OverlayController.refresh(this)
        toast("Jegyzet hozzáadva.")
    }

    private fun noteMenu(n: Note) {
        AlertDialog.Builder(this)
            .setTitle(PhoneUtil.formatDate(n.created))
            .setItems(arrayOf("Szerkesztés", "Törlés")) { _, which ->
                if (which == 0) editNote(n) else {
                    AlertDialog.Builder(this)
                        .setMessage("Biztosan törlöd ezt a jegyzetet?")
                        .setPositiveButton("Törlés") { _, _ ->
                            db.deleteNote(n.id); render(); OverlayController.refresh(this)
                        }
                        .setNegativeButton("Mégse", null)
                        .show()
                }
            }
            .show()
    }

    private fun editNote(n: Note) {
        val et = EditText(this).apply {
            setText(n.text)
            setSelection(n.text.length)
            minLines = 3
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        val del = TextView(this).apply {
            text = "🗑  Jegyzet törlése"
            setTextColor(0xFFC62828.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, dp(14), 0, dp(4))
        }
        val cal = TextView(this).apply {
            text = "📅  Naptárba (emlékeztetővel)"
            setTextColor(getColor(R.color.brand))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(14), 0, dp(4))
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(10), dp(20), 0)
            addView(et); addView(cal); addView(del)
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle("Jegyzet · " + PhoneUtil.formatDateTime(n.created))
            .setView(wrap)
            .setPositiveButton("Mentés") { _, _ ->
                val t = et.text.toString().trim()
                if (t.isNotEmpty()) {
                    db.updateNote(n.id, t); render(); OverlayController.refresh(this)
                    toast("Jegyzet mentve.")
                }
            }
            .setNeutralButton("🎤 Diktálás", null)
            .setNegativeButton("Mégse", null)
            .show()
        // A Diktálás ne zárja be az ablakot, csak hozzáírja a szöveget.
        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { dictate(et) }
        cal.setOnClickListener {
            // A még nem mentett módosítás is menjen a naptárba.
            val t = et.text.toString().trim()
            val cur = if (t.isNotEmpty() && t != n.text) {
                db.updateNote(n.id, t); render(); OverlayController.refresh(this); n.copy(text = t)
            } else n
            dlg.dismiss()
            toCalendar(cur)
        }
        del.setOnClickListener {
            AlertDialog.Builder(this)
                .setMessage("Biztosan törlöd ezt a jegyzetet?")
                .setPositiveButton("Törlés") { _, _ ->
                    db.deleteNote(n.id); render(); OverlayController.refresh(this)
                    dlg.dismiss()
                }
                .setNegativeButton("Mégse", null)
                .show()
        }
    }

    // ---------- Naptár ----------

    private fun toCalendar(n: Note) {
        if (CalendarUtil.hasPerms(this)) pickDate(n)
        else { pendingCalNote = n; calPerms.launch(CalendarUtil.PERMS) }
    }

    private fun pickDate(n: Note) {
        val c = java.util.Calendar.getInstance()
        android.app.DatePickerDialog(this, { _, y, m, d ->
            pickTime(n, y, m, d)
        }, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH))
            .apply { setTitle("Melyik napon?") }
            .show()
    }

    private fun pickTime(n: Note, y: Int, m: Int, d: Int) {
        android.app.TimePickerDialog(this, { _, h, min ->
            val start = java.util.Calendar.getInstance().apply {
                set(y, m, d, h, min, 0); set(java.util.Calendar.MILLISECOND, 0)
            }.timeInMillis
            pickReminders(n, start)
        }, 9, 0, true).apply { setTitle("Hány órakor?") }.show()
    }

    private fun pickReminders(n: Note, start: Long) {
        val labels = CalendarUtil.REMINDERS.map { it.first }.toTypedArray()
        val checked = CalendarUtil.DEFAULT_CHECKED.copyOf()
        AlertDialog.Builder(this)
            .setTitle("Emlékeztető · " + PhoneUtil.formatDateTime(start))
            .setMultiChoiceItems(labels, checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("Naptárba") { _, _ ->
                val mins = CalendarUtil.REMINDERS.filterIndexed { i, _ -> checked[i] }.map { it.second }
                saveToCalendar(n, start, mins)
            }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun saveToCalendar(n: Note, start: Long, reminders: List<Int>) {
        val name = CallInfo.displayName(this, key, number)
        val first = n.text.lineSequence().firstOrNull()?.trim().orEmpty()
        val short = if (first.length > 50) first.take(50).trimEnd() + "…" else first
        val call = Timeline.callFor(n, CallInfo.stats(this, number, 200).recent)
        val desc = buildString {
            append(n.text).append("\n\n")
            append("Telefon: ").append(number).append("\n")
            if (call != null) append("Hívás: ").append(callLabel(call)).append("\n")
            append("Jegyzet: ").append(PhoneUtil.formatDateTime(n.created)).append("\n")
            append("(Hívásjegyzet app)")
        }
        val ok = CalendarUtil.addEvent(this, "$name – $short", desc, start, 60, reminders)
        if (ok) {
            val r = if (reminders.isEmpty()) "emlékeztető nélkül" else "${reminders.size} emlékeztetővel"
            toast("Bekerült a naptárba: ${PhoneUtil.formatDateTime(start)}, $r.")
        } else {
            toast("Nem sikerült a naptárba írni (nincs írható naptár?).")
        }
    }

    /** Megnevezés + összefoglaló mentése, ha változott. */
    private fun saveFields(force: Boolean) {
        if (!::key.isInitialized || key.isEmpty()) return
        val label = labelEt.text.toString().trim()
        val summary = summaryEt.text.toString().trim()
        val changed = label != loadedLabel || summary != loadedSummary
        if (!changed && !force) return
        if (!changed && db.person(key) == null && label.isEmpty() && summary.isEmpty()) return
        db.savePerson(key, number, label, summary)
        loadedLabel = label
        loadedSummary = summary
        val who = CallInfo.who(this, key, number)
        title = who.title
        findViewById<TextView>(R.id.d_name).text = who.title
        findViewById<TextView>(R.id.d_number).apply {
            text = who.numberRight
            visibility = if (who.numberRight.isBlank()) View.GONE else View.VISIBLE
        }
        OverlayController.refresh(this)
    }

    override fun onPause() {
        super.onPause()
        saveFields(force = false)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "Minden adat törlése ehhez a számhoz")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> { finish(); return true }
            1 -> {
                AlertDialog.Builder(this)
                    .setMessage("Törlöd az összefoglalót és az összes jegyzetet ehhez a számhoz? (A hívásnapló nem változik.)")
                    .setPositiveButton("Törlés") { _, _ ->
                        db.deletePerson(key)
                        loadedLabel = ""; loadedSummary = ""
                        labelEt.setText(""); summaryEt.setText("")
                        render()
                        OverlayController.refresh(this)
                    }
                    .setNegativeButton("Mégse", null)
                    .show()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
