package hu.lacko.hivasjegyzet

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager

/**
 * Lezárt képernyőn ez mutatja a hívó kártyáját.
 * Csak a képernyő felső részét foglalja el (ugyanakkora, mint a lebegő kártya),
 * a többi átlátszó, így a Samsung zöld/piros gombja alatta használható marad.
 */
class LockCardActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        // A kártyán kívüli érintések a mögötte lévő hívásképernyőhöz jutnak.
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        val v = OverlayController.attach(this)
        if (v == null) {
            finish(); return
        }
        setContentView(v)
        // A lebegő ablak méretét a rendszer a setContentView-ban visszaállítja,
        // ezért utána állítjuk teljes szélességre, a képernyő tetejére.
        window.decorView.setPadding(0, 0, 0, 0)
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        window.setGravity(Gravity.TOP or Gravity.START)
        window.attributes = window.attributes.apply {
            x = 0
            y = 0
            horizontalMargin = 0f
            verticalMargin = 0f
        }
    }

    // Ha egy előző kártya ablaka még bezárás alatt volt, az új hívás ide érkezik.
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (isFinishing) return
        val v = OverlayController.attach(this) ?: return
        setContentView(v)
    }

    /** Teljes képernyő, vagy összecsukva csak a kártya fejléce. */
    fun setFull(full: Boolean) {
        window.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            if (full) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT
        )
        if (full) moveTo(0)
    }

    fun currentY() = window.attributes.y

    fun moveTo(y: Int) {
        window.attributes = window.attributes.apply { this.y = y }
    }

    override fun onDestroy() {
        OverlayController.detached(this)
        super.onDestroy()
    }
}
