package hu.lacko.hivasjegyzet

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager

/** A telefon hívásállapot-változásait figyeli (csörög / felvették / vége). */
class CallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        try {
            when (state) {
                TelephonyManager.EXTRA_STATE_RINGING -> OverlayController.onRinging(context, number)
                TelephonyManager.EXTRA_STATE_OFFHOOK -> OverlayController.onOffhook(context, number)
                TelephonyManager.EXTRA_STATE_IDLE -> OverlayController.onIdle(context)
            }
        } catch (e: Exception) {
            // Hiba esetén se akadjon meg a telefon – csak nem jelenik meg a kártya.
        }
    }
}
