package hu.lacko.hivasjegyzet

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.Build
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * A hívás közben felugró kártya kezelése.
 * A hívás állapotát a CallReceiver jelzi ide.
 */
object OverlayController {

    private var view: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var currentNumber: String? = null
    private var collapsed = false

    private var wasRinging = false
    private var wasAnswered = false

    private val handler = Handler(Looper.getMainLooper())
    private var appCtx: Context? = null
    private val autoHide = Runnable { appCtx?.let { hide(it) } }

    // Lezárt képernyőn a kártya egy saját, átlátszó képernyőn (LockCardActivity) jelenik meg,
    // mert a lebegő ablakot az Android a lezárt képernyő mögé teszi.
    private var lockActivity: LockCardActivity? = null
    private var lockPending = false
    private var pendingStatus = ""
    private var presentReceiver: BroadcastReceiver? = null

    /** 0 = nincs hívás, 1 = csörög, 2 = beszélgetés */
    private var callState = 0
    private var speakerOn = false

    /** A kártya ablakának átméretezése: true = teljes képernyő, false = összecsukva. */
    private var resize: ((Boolean) -> Unit)? = null

    val isShowing get() = view != null || lockPending || lockActivity != null

    // ---------- Hívásállapotok ----------

    fun onRinging(ctx: Context, number: String?) {
        if (callState != 1) speakerOn = false
        callState = 1
        wasRinging = true
        wasAnswered = false
        if (number.isNullOrBlank()) return
        if (isShowing && PhoneUtil.key(currentNumber) == PhoneUtil.key(number)) {
            // Ugyanaz a szám hív újra, míg az előző kártya még fent van ("Hívás vége"):
            // a kártya újra bejövő hívás lesz, gombokkal.
            if (pendingStatus != "Bejövő hívás") {
                handler.removeCallbacks(autoHide)
                setStatus("Bejövő hívás")
                view?.findViewById<View>(R.id.ov_dictate)?.visibility = View.GONE
                refresh(ctx)
                view?.let { updateCallButtons(ctx.applicationContext, it) }
                if (lockActivity != null) launchLock(ctx.applicationContext, 400)
            }
            return
        }
        if (!shouldShow(ctx, number)) return
        show(ctx, number, "Bejövő hívás")
    }

    fun onOffhook(ctx: Context, number: String?) {
        if (callState == 0) speakerOn = false
        callState = 2
        if (isShowing) {
            handler.removeCallbacks(autoHide)
            if (wasRinging) {
                wasAnswered = true
                setStatus("Beszélgetés folyamatban")
                pendingStatus = "Beszélgetés folyamatban"
            }
            view?.let { updateCallButtons(ctx.applicationContext, it) }
            // Felvételkor a Samsung hívásképernyője elénk ugorhat – visszahozzuk a kártyát.
            if (lockActivity != null || lockPending) {
                ctx.applicationContext.let { launchLock(it, 700); launchLock(it, 2000) }
            }
            return
        }
        // Kimenő hívás (előtte nem csengett)
        if (!wasRinging && !number.isNullOrBlank() && Prefs.showOutgoing(ctx) && shouldShow(ctx, number)) {
            wasAnswered = true
            show(ctx, number, "Kimenő hívás")
        }
    }

    fun onIdle(ctx: Context) {
        callState = 0
        speakerOn = false
        view?.let { updateCallButtons(ctx.applicationContext, it) }
        val missed = wasRinging && !wasAnswered
        wasRinging = false
        wasAnswered = false
        if (!isShowing) return
        if (!Prefs.afterCall(ctx)) {
            hide(ctx); return
        }
        if (view?.findViewById<TextView>(R.id.ov_status)?.text?.startsWith("Hívás vége") == true ||
            view?.findViewById<TextView>(R.id.ov_status)?.text?.startsWith("Nem fogadott") == true
        ) return // második IDLE jelzés, már kezeltük
        setStatus(if (missed) "Nem fogadott hívás" else "Hívás vége – írd fel a lényeget!")
        // A mikrofon most már szabad, lehet diktálni.
        view?.findViewById<View>(R.id.ov_dictate)?.visibility = View.VISIBLE
        refresh(ctx) // a hívásnapló addigra frissül
        val min = Prefs.autoHideMin(ctx)
        handler.removeCallbacks(autoHide)
        if (min > 0) handler.postDelayed(autoHide, min * 60_000L)
    }

    private fun shouldShow(ctx: Context, number: String): Boolean {
        if (!Settings.canDrawOverlays(ctx)) return false
        return Prefs.showForAll(ctx) || NotesDb.get(ctx).hasData(PhoneUtil.key(number))
    }

    // ---------- Megjelenítés ----------

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    fun show(ctx: Context, number: String, status: String) {
        val app = ctx.applicationContext
        appCtx = app
        if (!Settings.canDrawOverlays(app)) return
        hide(app)
        handler.removeCallbacks(autoHide)

        if (isLocked(app)) {
            showLocked(app, number, status)
            return
        }

        val themed = ContextThemeWrapper(app, R.style.Theme_Hivasjegyzet)
        val v = LayoutInflater.from(themed).inflate(R.layout.overlay_card, null)
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val margin = dp(app, 8)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            horizontalMargin = 0f
        }
        v.setPadding(margin, 0, margin, 0)
        // Teljes képernyő; összecsukva csak a fejléc (és a hívásgombok) látszik, húzható.
        resize = { full ->
            lp.height = if (full) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT
            lp.y = if (full) 0 else Prefs.overlayY(app)
            try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
        }

        currentNumber = number
        collapsed = false
        view = v
        params = lp
        fill(app, v, number, status)
        wireButtons(app, v, { lp.y }) { y ->
            lp.y = y
            try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
        }

        try {
            wm.addView(v, lp)
        } catch (e: Exception) {
            view = null; params = null; currentNumber = null
            return
        }
        OverlayService.start(app, notifTitle(app, number), notifText(app, number))
    }

    fun hide(ctx: Context) {
        handler.removeCallbacks(autoHide)
        val app = ctx.applicationContext
        val act = lockActivity
        val wasLock = act != null || lockPending
        lockActivity = null
        lockPending = false
        unregisterPresent(app)
        val v = view
        if (!wasLock && v == null) return
        if (act != null) {
            try { act.finish() } catch (_: Exception) {}
        } else if (v != null) {
            try {
                (app.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v)
            } catch (e: Exception) {
            }
        }
        view = null
        params = null
        resize = null
        currentNumber = null
        OverlayService.stop(ctx.applicationContext)
    }

    /** Újratölti a kártya tartalmát (pl. új jegyzet után). */
    fun refresh(ctx: Context) {
        val v = view ?: return
        val n = currentNumber ?: return
        val status = v.findViewById<TextView>(R.id.ov_status).text.toString()
        fill(ctx.applicationContext, v, n, status)
    }

    private fun setStatus(s: String) {
        pendingStatus = s
        view?.findViewById<TextView>(R.id.ov_status)?.text = s
    }

    private fun fill(ctx: Context, v: View, number: String, status: String) {
        val key = PhoneUtil.key(number)
        val db = NotesDb.get(ctx)
        val person = db.person(key)
        val stats = CallInfo.stats(ctx, number, 40)

        v.findViewById<TextView>(R.id.ov_status).text = status
        val who = CallInfo.who(ctx, key, number)
        v.findViewById<TextView>(R.id.ov_name).text = who.title
        v.findViewById<TextView>(R.id.ov_number).apply {
            text = who.numberRight
            visibility = if (who.numberRight.isBlank()) View.GONE else View.VISIBLE
        }
        v.findViewById<TextView>(R.id.ov_stats).text = CallInfo.statsLine(stats)

        val sum = v.findViewById<TextView>(R.id.ov_summary)
        if (person?.summary.isNullOrBlank()) {
            sum.text = "Nincs még összefoglaló ehhez a számhoz."
            sum.alpha = 0.6f
        } else {
            sum.text = "📌 " + person!!.summary
            sum.alpha = 1f
        }

        // Jegyzetek a hívásokhoz rendelve; ami egyik híváshoz sem tartozik, külön látszik.
        val (timeline, loose) = Timeline.build(stats.recent, db.notes(key))
        val notesBox = v.findViewById<LinearLayout>(R.id.ov_notes)
        notesBox.removeAllViews()
        val notes = loose.take(4)
        v.findViewById<View>(R.id.ov_notes_title).visibility = if (notes.isEmpty()) View.GONE else View.VISIBLE
        for (n in notes) {
            val tv = TextView(v.context)
            tv.text = "${PhoneUtil.formatDateTime(n.created)}\n${n.text}"
            tv.setTextColor(ctx.getColor(R.color.card_text))
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            tv.setPadding(0, dp(ctx, 4), 0, dp(ctx, 2))
            notesBox.addView(tv)
        }

        val callsTv = v.findViewById<TextView>(R.id.ov_calls)
        // Az épp folyamatban lévő hívás még nincs a naplóban, így ez az előzmény.
        // Minden hívás alatt a hozzá írt jegyzetek – a kártyán végiggörgethető.
        val sb = SpannableStringBuilder()
        val noteColor = ctx.getColor(R.color.card_text)
        for ((i, item) in timeline.withIndex()) {
            if (i > 0) sb.append("\n")
            val c = item.call
            val d = PhoneUtil.formatDuration(c.duration)
            val head = "${PhoneUtil.formatDateTime(c.date)} · ${CallInfo.typeLabel(c.type)}" + if (d.isNotEmpty()) " · $d" else ""
            val hs = sb.length
            sb.append(head)
            if (item.notes.isNotEmpty()) sb.setSpan(StyleSpan(Typeface.BOLD), hs, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            for (n in item.notes) {
                sb.append("\n")
                val ns = sb.length
                sb.append("   📝 ").append(n.text)
                sb.setSpan(ForegroundColorSpan(noteColor), ns, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(RelativeSizeSpan(1.08f), ns, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        val empty = sb.isEmpty()
        v.findViewById<View>(R.id.ov_calls_title).visibility = if (empty) View.GONE else View.VISIBLE
        callsTv.visibility = if (empty) View.GONE else View.VISIBLE
        callsTv.text = sb

        applyCollapsed(v)
        updateCallButtons(ctx, v)
    }

    private fun applyCollapsed(v: View) {
        val vis = if (collapsed) View.GONE else View.VISIBLE
        // Teljes képernyőn a görgethető rész kitölti a helyet, a gombok alul vannak.
        (v.findViewById<View>(R.id.ov_body) as? MaxHeightScrollView)?.let { sv ->
            sv.maxHeightPx = Int.MAX_VALUE / 2
            sv.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        resize?.invoke(!collapsed)
        v.findViewById<View>(R.id.ov_body).visibility = vis
        v.findViewById<View>(R.id.ov_actions).visibility = vis
        v.findViewById<TextView>(R.id.ov_min).text = if (collapsed) "▢" else "–"
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun wireButtons(app: Context, v: View, getY: () -> Int, moveTo: (Int) -> Unit) {
        v.findViewById<View>(R.id.ov_close).setOnClickListener { hide(app) }
        v.findViewById<View>(R.id.ov_min).setOnClickListener {
            collapsed = !collapsed
            applyCollapsed(v)
        }
        v.findViewById<View>(R.id.ov_open).setOnClickListener { openDetail(app, false) }
        v.findViewById<View>(R.id.ov_note).setOnClickListener { openDetail(app, true) }
        v.findViewById<View>(R.id.ov_dictate).setOnClickListener { openDetail(app, true, dictate = true) }

        // A fejléc húzásával fel-le mozgatható a kártya.
        val header = v.findViewById<View>(R.id.ov_header)
        var startY = 0
        var touchY = 0f
        var moved = false
        header.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startY = getY(); touchY = e.rawY; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (e.rawY - touchY).toInt()
                    if (abs(dy) > dp(app, 6)) moved = true
                    if (moved && collapsed) moveTo((startY + dy).coerceAtLeast(0))
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) { if (collapsed) Prefs.setOverlayY(app, getY()) }
                    else { collapsed = !collapsed; applyCollapsed(v) }
                    true
                }
                else -> false
            }
        }
    }

    private fun openDetail(app: Context, focusNote: Boolean, dictate: Boolean = false, afterUnlock: Boolean = false) {
        val n = currentNumber ?: return
        // Lezárt telefonon előbb fel kell oldani (ujjlenyomat/PIN), utána nyílik a jegyzet.
        val act = lockActivity
        if (act != null && !afterUnlock && isLocked(app)) {
            try {
                val km = app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                km.requestDismissKeyguard(act, object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() {
                        handler.postDelayed({ openDetail(app, focusNote, dictate, afterUnlock = true) }, 300)
                    }
                })
            } catch (_: Exception) {}
            return
        }
        val i = Intent(app, DetailActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(DetailActivity.EXTRA_NUMBER, n)
            putExtra(DetailActivity.EXTRA_FOCUS_NOTE, focusNote)
            putExtra(DetailActivity.EXTRA_DICTATE, dictate)
        }
        // Hívás közben a kártya kicsinyítve fent marad, hogy ne takarja az appot.
        collapsed = true
        view?.let { applyCollapsed(it) }
        try { app.startActivity(i) } catch (_: Exception) {}
    }

    // ---------- Lezárt képernyő ----------

    private fun isLocked(ctx: Context) = try {
        (ctx.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
    } catch (_: Exception) { false }

    private fun showLocked(app: Context, number: String, status: String) {
        currentNumber = number
        collapsed = false
        pendingStatus = status
        lockPending = true
        registerPresent(app)
        // Kis késleltetés, hogy a Samsung hívásképernyője már fent legyen, és a kártya fölé kerüljön.
        launchLock(app, 400)
        launchLock(app, 1500)
        OverlayService.start(app, notifTitle(app, number), notifText(app, number))
    }

    private fun launchLock(app: Context, delayMs: Long) {
        handler.postDelayed({
            if (!lockPending && lockActivity == null) return@postDelayed
            val i = Intent(app, LockCardActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
            try { app.startActivity(i) } catch (_: Exception) {}
        }, delayMs)
    }

    /** A LockCardActivity hívja: elkészíti benne a kártyát. */
    fun attach(act: LockCardActivity): View? {
        val app = act.applicationContext
        appCtx = app
        val n = currentNumber ?: return null
        if (!lockPending && lockActivity == null) return null
        if (lockActivity === act && view != null) return null
        lockActivity = act
        lockPending = false

        val themed = ContextThemeWrapper(act, R.style.Theme_Hivasjegyzet)
        val v = LayoutInflater.from(themed).inflate(R.layout.overlay_card, null)
        val margin = dp(app, 8)
        v.setPadding(margin, 0, margin, 0)
        view = v
        fill(app, v, n, pendingStatus)
        resize = { full -> act.setFull(full) }
        wireButtons(app, v, { act.currentY() }) { y -> act.moveTo(y) }
        return v
    }

    /** A LockCardActivity bezárult (pl. Vissza gomb) – a kártya is záruljon. */
    fun detached(act: LockCardActivity) {
        if (lockActivity === act) hide(act.applicationContext)
    }

    /** Feloldás után a kártya átköltözik a megszokott lebegő ablakba. */
    private fun toOverlay(app: Context) {
        if (lockActivity == null && !lockPending) return
        val n = currentNumber ?: return
        val status = view?.findViewById<TextView>(R.id.ov_status)?.text?.toString() ?: pendingStatus
        val wasCollapsed = collapsed
        show(app, n, status)
        collapsed = wasCollapsed
        view?.let { applyCollapsed(it) }
        if (status.startsWith("Hívás vége") || status.startsWith("Nem fogadott")) {
            view?.findViewById<View>(R.id.ov_dictate)?.visibility = View.VISIBLE
            val min = Prefs.autoHideMin(app)
            if (min > 0) handler.postDelayed(autoHide, min * 60_000L)
        }
    }

    /**
     * Hívásgombok a kártyán (elég rányomni):
     * csörgéskor Elutasít / Felvesz, beszélgetés közben Kihangosítás / Bontás.
     */
    private fun updateCallButtons(app: Context, v: View) {
        val ok = canAnswer(app)
        val ring = v.findViewById<View>(R.id.ov_callbtns)
        val talk = v.findViewById<View>(R.id.ov_incall)
        ring.visibility = if (ok && callState == 1) View.VISIBLE else View.GONE
        talk.visibility = if (ok && callState == 2) View.VISIBLE else View.GONE
        v.findViewById<View>(R.id.ov_answer).setOnClickListener { answerCall(app) }
        v.findViewById<View>(R.id.ov_reject).setOnClickListener { rejectCall(app) }
        v.findViewById<View>(R.id.ov_hangup).setOnClickListener { rejectCall(app) }
        v.findViewById<View>(R.id.ov_speaker).setOnClickListener { toggleSpeaker(app) }
        showSpeaker(v)
    }

    private fun showSpeaker(v: View) {
        val tv = v.findViewById<TextView>(R.id.ov_speaker)
        tv.text = if (speakerOn) "🔊 Kihangosítás: BE" else "🔈 Kihangosítás"
        tv.setBackgroundResource(if (speakerOn) R.drawable.btn_bg else R.drawable.btn_grey)
        tv.setTextColor(if (speakerOn) 0xFFFFFFFF.toInt() else 0xFF1A1A1A.toInt())
    }

    @Suppress("DEPRECATION")
    private fun toggleSpeaker(app: Context) {
        val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val on = !speakerOn
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                if (on) {
                    am.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                        ?.let { am.setCommunicationDevice(it) }
                } else {
                    am.clearCommunicationDevice()
                }
            }
            am.isSpeakerphoneOn = on
        } catch (_: Exception) {}
        speakerOn = on
        view?.let { showSpeaker(it) }
    }

    private fun canAnswer(ctx: Context) =
        ctx.checkSelfPermission(android.Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun answerCall(app: Context) {
        try {
            (app.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).acceptRingingCall()
            view?.findViewById<View>(R.id.ov_callbtns)?.visibility = View.GONE
        } catch (_: Exception) {}
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun rejectCall(app: Context) {
        if (Build.VERSION.SDK_INT < 28) return
        try {
            (app.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).endCall()
            view?.findViewById<View>(R.id.ov_callbtns)?.visibility = View.GONE
            view?.findViewById<View>(R.id.ov_incall)?.visibility = View.GONE
        } catch (_: Exception) {}
    }

    private fun registerPresent(app: Context) {
        if (presentReceiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                handler.postDelayed({ toOverlay(app) }, 300)
            }
        }
        presentReceiver = r
        try {
            val f = IntentFilter(Intent.ACTION_USER_PRESENT)
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, f, Context.RECEIVER_EXPORTED)
            else app.registerReceiver(r, f)
        } catch (_: Exception) { presentReceiver = null }
    }

    private fun unregisterPresent(app: Context) {
        val r = presentReceiver ?: return
        presentReceiver = null
        try { app.unregisterReceiver(r) } catch (_: Exception) {}
    }

    private fun notifTitle(ctx: Context, number: String) =
        CallInfo.displayName(ctx, PhoneUtil.key(number), number)

    private fun notifText(ctx: Context, number: String): String {
        val key = PhoneUtil.key(number)
        val db = NotesDb.get(ctx)
        val sb = StringBuilder()
        db.person(key)?.summary?.takeIf { it.isNotBlank() }?.let { sb.append("📌 ").append(it).append("\n") }
        db.notes(key, 2).forEach { sb.append(PhoneUtil.formatDateTime(it.created)).append(": ").append(it.text).append("\n") }
        sb.append(CallInfo.statsLine(CallInfo.stats(ctx, number, 1)))
        return sb.toString()
    }

    private fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
}
