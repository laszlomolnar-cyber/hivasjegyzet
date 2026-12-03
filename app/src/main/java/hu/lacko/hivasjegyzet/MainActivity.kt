package hu.lacko.hivasjegyzet

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.ContactsContract
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.tabs.TabLayout

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: EntryAdapter
    private lateinit var search: EditText
    private lateinit var emptyTv: TextView
    private lateinit var tabs: TabLayout
    private var all: List<Entry> = emptyList()

    private val runtimePerms: Array<String>
        get() {
            val l = mutableListOf(
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.READ_CALL_LOG,
                Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.ANSWER_PHONE_CALLS
            )
            if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
            return l.toTypedArray()
        }

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            updatePermBox(); reload()
            // Ha a futásidejű engedélyek megvannak, jöhet a következő lépés.
            if (missingRuntime().isEmpty()) nextPermStep()
        }

    private val pickContact =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val uri = res.data?.data ?: return@registerForActivityResult
            try {
                contentResolver.query(
                    uri,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
                    ), null, null, null
                )?.use { c ->
                    if (c.moveToFirst()) openDetail(c.getString(0) ?: "")
                }
            } catch (e: Exception) {
                toast("Nem sikerült beolvasni a névjegyet.")
            }
        }

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) {
                val ok = Backup.export(this, uri)
                toast(if (ok) "Mentés elkészült." else "A mentés nem sikerült.")
            }
        }

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                val n = Backup.import(this, uri)
                toast(if (n >= 0) "Visszaállítva: $n új jegyzet." else "A fájl nem olvasható.")
                reload()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        OverlayService.ensureChannel(this)
        // Fejléc: saját Lotzi logó + appnév
        supportActionBar?.apply {
            setDisplayShowTitleEnabled(false)
            setDisplayShowCustomEnabled(true)
            setCustomView(R.layout.header_logo)
        }

        adapter = EntryAdapter { e ->
            if (e.callDate > 0) callMenu(e) else openDetail(e.number)
        }
        findViewById<RecyclerView>(R.id.list).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
        }
        search = findViewById(R.id.search)
        emptyTv = findViewById(R.id.empty)
        tabs = findViewById(R.id.tabs)
        tabs.addTab(tabs.newTab().setText("Jegyzeteim"))
        tabs.addTab(tabs.newTab().setText("Legutóbbi hívások"))
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) = reload()
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = applyFilter()
        })
        findViewById<MaterialButton>(R.id.perm_btn).setOnClickListener { nextPermStep() }
        findViewById<ExtendedFloatingActionButton>(R.id.fab).setOnClickListener { addNew() }
    }

    override fun onResume() {
        super.onResume()
        updatePermBox()
        reload()
    }

    // ---------- Engedélyek ----------

    private fun missingRuntime() = runtimePerms.filter {
        ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
    }

    private fun batteryOk(): Boolean {
        val pm = getSystemService(PowerManager::class.java)
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    private fun updatePermBox() {
        val missing = mutableListOf<String>()
        val rt = missingRuntime()
        if (Manifest.permission.READ_CONTACTS in rt) missing.add("• Névjegyek olvasása (nevek megjelenítése)")
        if (Manifest.permission.READ_CALL_LOG in rt) missing.add("• Hívásnapló (mikor, hányszor hívott)")
        if (Manifest.permission.READ_PHONE_STATE in rt) missing.add("• Telefonhívások (a bejövő hívás észleléséhez)")
        if (Manifest.permission.ANSWER_PHONE_CALLS in rt) missing.add("• Hívások fogadása (Felvesz/Elutasít gomb a kártyán zárt képernyőn)")
        if (Build.VERSION.SDK_INT >= 33 && Manifest.permission.POST_NOTIFICATIONS in rt)
            missing.add("• Értesítések (lezárt képernyőn is látszik a jegyzet)")
        if (!Settings.canDrawOverlays(this)) missing.add("• Megjelenítés más alkalmazások felett (a felugró kártyához)")
        if (!batteryOk()) missing.add("• Akkumulátor-optimalizálás kikapcsolása (hogy a Samsung ne állítsa le)")
        val box = findViewById<LinearLayout>(R.id.perm_box)
        box.visibility = if (missing.isEmpty()) View.GONE else View.VISIBLE
        findViewById<TextView>(R.id.perm_text).text =
            "A működéshez ezek kellenek még:\n" + missing.joinToString("\n")
    }

    @SuppressLint("BatteryLife")
    private fun nextPermStep() {
        when {
            missingRuntime().isNotEmpty() -> permLauncher.launch(runtimePerms)
            !Settings.canDrawOverlays(this) -> {
                toast("Kapcsold be: „Megjelenítés más alkalmazások felett”")
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
            }
            !batteryOk() -> {
                try {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                    )
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
            else -> updatePermBox()
        }
    }

    // ---------- Lista ----------

    private fun reload() {
        val db = NotesDb.get(this)
        all = if (tabs.selectedTabPosition == 1) {
            CallInfo.recentDistinct(this).map { c ->
                val p = db.person(c.key)
                // Ehhez a (legutóbbi) híváshoz írt jegyzetek
                val callNotes = db.notes(c.key, 50).filter { Timeline.matches(it, c) }.sortedBy { it.created }
                val who = CallInfo.who(this, c.key, c.number, c.cachedName)
                val name = who.title
                val detail = (
                    listOfNotNull(p?.summary?.takeIf { it.isNotBlank() }?.let { "📌 $it" }) +
                        callNotes.map { "📝 ${it.text}" }
                    ).joinToString("\n")
                val d = PhoneUtil.formatDuration(c.duration)
                Entry(
                    number = c.number,
                    title = name,
                    sub = "${PhoneUtil.formatDateTime(c.date)} · ${CallInfo.typeLabel(c.type)}" +
                        (if (d.isNotEmpty()) " · $d" else ""),
                    subRight = who.numberRight,
                    detail = detail,
                    hasNotes = db.hasData(c.key),
                    searchText = "$name ${c.number} ${c.key} $detail".lowercase(),
                    callDate = c.date,
                    callLabel = "${PhoneUtil.formatDateTime(c.date)} · ${CallInfo.typeLabel(c.type)}"
                )
            }
        } else {
            db.allPersons().map { p ->
                val notes = db.notes(p.key, 50)
                val who = CallInfo.who(this, p.key, p.number)
                val name = who.title
                val last = notes.firstOrNull()
                val detail = p.summary.takeIf { it.isNotBlank() }?.let { "📌 $it" } ?: last?.text ?: ""
                Entry(
                    number = p.number,
                    title = name,
                    sub = last?.let { PhoneUtil.formatDateTime(it.created) } ?: "",
                    subRight = who.numberRight,
                    detail = detail,
                    hasNotes = false,
                    searchText = (listOf(name, p.number, p.key, p.summary) + notes.map { it.text })
                        .joinToString(" ").lowercase()
                )
            }
        }
        applyFilter()
    }

    private fun applyFilter() {
        val q = search.text.toString().trim().lowercase()
        val qDigits = PhoneUtil.key(q)
        val list = if (q.isEmpty()) all else all.filter {
            it.searchText.contains(q) || (qDigits.length >= 3 && it.searchText.contains(qDigits))
        }
        adapter.submit(list)
        emptyTv.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        emptyTv.text = when {
            q.isNotEmpty() -> "Nincs találat."
            tabs.selectedTabPosition == 1 -> "Nincs megjeleníthető hívás (kell a hívásnapló engedély)."
            else -> "Még nincs jegyzeted.\n\nKoppints az „Új jegyzet” gombra, vagy nézd meg a „Legutóbbi hívások” fület, és válaszd ki, kihez írnál."
        }
    }

    // ---------- Új jegyzet ----------

    private fun addNew() {
        AlertDialog.Builder(this)
            .setTitle("Kihez írsz jegyzetet?")
            .setItems(arrayOf("Kiválasztom a névjegyzékből", "Beírom a számot")) { _, which ->
                if (which == 0) {
                    try {
                        pickContact.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
                    } catch (e: Exception) {
                        toast("Nem nyitható meg a névjegyzék.")
                    }
                } else askNumber()
            }
            .show()
    }

    private fun askNumber() {
        val et = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_PHONE
            hint = "pl. 06 30 123 4567"
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val wrap = LinearLayout(this).apply { setPadding(pad, pad / 2, pad, 0); addView(et) }
        AlertDialog.Builder(this)
            .setTitle("Telefonszám")
            .setView(wrap)
            .setPositiveButton("Tovább") { _, _ ->
                val n = et.text.toString().trim()
                if (PhoneUtil.key(n).length >= 6) openDetail(n) else toast("Ez nem tűnik telefonszámnak.")
            }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun openDetail(number: String, callDate: Long = 0) {
        if (number.isBlank()) return
        val i = Intent(this, DetailActivity::class.java).putExtra(DetailActivity.EXTRA_NUMBER, number)
        if (callDate > 0) i.putExtra(DetailActivity.EXTRA_CALL_DATE, callDate)
        startActivity(i)
    }

    /** Hívásra koppintva: adatlap, vagy jegyzet pont ehhez a híváshoz. */
    private fun callMenu(e: Entry) {
        val dlg = AlertDialog.Builder(this)
            .setTitle("${e.title}\n${e.callLabel}")
            .setItems(arrayOf("📝 Új jegyzet ehhez a híváshoz", "✏️ Jegyzetek szerkesztése / adatlap")) { _, which ->
                if (which == 0) openDetail(e.number, e.callDate) else openDetail(e.number)
            }
            // Zöld Hívás gomb: megnyitja a tárcsázót a beírt számmal.
            .setPositiveButton("📞  Hívás") { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(e.number))))
                } catch (_: Exception) {}
            }
            .show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
            setBackgroundColor(0xFF2E7D32.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 17f
            setPadding(dp(28), dp(10), dp(28), dp(10))
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ---------- Menü ----------

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 5, 0, "QR-kód")
            .setIcon(android.R.drawable.ic_menu_share)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        menu.add(0, 6, 0, "Megosztás QR-kóddal")
        menu.add(0, 1, 0, "Beállítások")
        menu.add(0, 2, 1, "Próba: kártya megjelenítése")
        menu.add(0, 3, 2, "Mentés fájlba")
        menu.add(0, 4, 3, "Visszaállítás fájlból")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            1 -> startActivity(Intent(this, SettingsActivity::class.java))
            2 -> testOverlay()
            5, 6 -> startActivity(Intent(this, ShareActivity::class.java))
            3 -> exportLauncher.launch("hivasjegyzet-mentes-${System.currentTimeMillis() / 1000}.json")
            4 -> importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun testOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            toast("Előbb add meg a „Megjelenítés más alkalmazások felett” engedélyt.")
            nextPermStep(); return
        }
        val number = NotesDb.get(this).allPersons().firstOrNull()?.number
            ?: CallInfo.recentDistinct(this, 1).firstOrNull()?.number
            ?: "+36301234567"
        OverlayController.show(this, number, "Próba – így fog kinézni")
        toast("Lépj ki az appból, hogy lásd a kártyát. Bezárás: ✕")
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
