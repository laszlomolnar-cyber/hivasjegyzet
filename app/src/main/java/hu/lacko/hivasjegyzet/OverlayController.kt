package hu.lacko.hivasjegyzet

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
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

    val isShowing get() = view != null

    // ---------- Hívásállapotok ----------

    fun onRinging(ctx: Context, number: String?) {
        wasRinging = true
        wasAnswered = false
        if (number.isNullOrBlank()) return
        if (isShowing && PhoneUtil.key(currentNumber) == PhoneUtil.key(number)) return
        if (!shouldShow(ctx, number)) return
        show(ctx, number, "Bejövő hívás")
    }

    fun onOffhook(ctx: Context, number: String?) {
        if (isShowing) {
            handler.removeCallbacks(autoHide)
            if (wasRinging) {
                wasAnswered = true
                setStatus("Beszélgetés folyamatban")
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

        val themed = ContextThemeWrapper(app, R.style.Theme_Hivasjegyzet)
        val v = LayoutInflater.from(themed).inflate(R.layout.overlay_card, null)
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val margin = dp(app, 8)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = Prefs.overlayY(app)
            horizontalMargin = 0f
        }
        v.setPadding(margin, 0, margin, 0)

        currentNumber = number
        collapsed = false
        view = v
        params = lp
        fill(app, v, number, status)
        wireButtons(app, v, wm, lp)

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
        val v = view ?: return
        try {
            (ctx.applicationContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(v)
        } catch (e: Exception) {
        }
        view = null
        params = null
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
        view?.findViewById<TextView>(R.id.ov_status)?.text = s
    }

    private fun fill(ctx: Context, v: View, number: String, status: String) {
        val key = PhoneUtil.key(number)
        val db = NotesDb.get(ctx)
        val person = db.person(key)
        val stats = CallInfo.stats(ctx, number, 5)

        v.findViewById<TextView>(R.id.ov_status).text = status
        v.findViewById<TextView>(R.id.ov_name).text = CallInfo.displayName(ctx, key, number)
        v.findViewById<TextView>(R.id.ov_number).text = number
        v.findViewById<TextView>(R.id.ov_stats).text = CallInfo.statsLine(stats)

        val sum = v.findViewById<TextView>(R.id.ov_summary)
        if (person?.summary.isNullOrBlank()) {
            sum.text = "Nincs még összefoglaló ehhez a számhoz."
            sum.alpha = 0.6f
        } else {
            sum.text = "📌 " + person!!.summary
            sum.alpha = 1f
        }

        val notesBox = v.findViewById<LinearLayout>(R.id.ov_notes)
        notesBox.removeAllViews()
        val notes = db.notes(key, 4)
        v.findViewById<View>(R.id.ov_notes_title).visibility = if (notes.isEmpty()) View.GONE else View.VISIBLE
        for (n in notes) {
            val tv = TextView(v.context)
            tv.text = "${PhoneUtil.formatDateTime(n.created)}:  ${n.text}"
            tv.setTextColor(ctx.getColor(R.color.card_text))
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            tv.setPadding(0, dp(ctx, 4), 0, dp(ctx, 2))
            notesBox.addView(tv)
        }

        val callsTv = v.findViewById<TextView>(R.id.ov_calls)
        // Az épp folyamatban lévő hívás még nincs a naplóban, így ez az előzmény.
        val lines = stats.recent.joinToString("\n") {
            val d = PhoneUtil.formatDuration(it.duration)
            "${PhoneUtil.formatDateTime(it.date)} · ${CallInfo.typeLabel(it.type)}" + if (d.isNotEmpty()) " · $d" else ""
        }
        v.findViewById<View>(R.id.ov_calls_title).visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
        callsTv.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
        callsTv.text = lines

        applyCollapsed(v)
    }

    private fun applyCollapsed(v: View) {
        val vis = if (collapsed) View.GONE else View.VISIBLE
        v.findViewById<View>(R.id.ov_body).visibility = vis
        v.findViewById<View>(R.id.ov_actions).visibility = vis
        v.findViewById<TextView>(R.id.ov_min).text = if (collapsed) "▢" else "–"
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun wireButtons(app: Context, v: View, wm: WindowManager, lp: WindowManager.LayoutParams) {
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
                    startY = lp.y; touchY = e.rawY; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (e.rawY - touchY).toInt()
                    if (abs(dy) > dp(app, 6)) moved = true
                    if (moved) {
                        lp.y = (startY + dy).coerceAtLeast(0)
                        try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) Prefs.setOverlayY(app, lp.y)
                    else { collapsed = !collapsed; applyCollapsed(v) }
                    true
                }
                else -> false
            }
        }
    }

    private fun openDetail(app: Context, focusNote: Boolean, dictate: Boolean = false) {
        val n = currentNumber ?: return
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
