package hu.lacko.hivasjegyzet

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.MenuItem
import android.widget.RadioGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.google.android.material.button.MaterialButton

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        findViewById<SwitchCompat>(R.id.s_all).apply {
            isChecked = Prefs.showForAll(context)
            setOnCheckedChangeListener { _, v -> Prefs.setShowForAll(context, v) }
        }
        findViewById<SwitchCompat>(R.id.s_out).apply {
            isChecked = Prefs.showOutgoing(context)
            setOnCheckedChangeListener { _, v -> Prefs.setShowOutgoing(context, v) }
        }
        findViewById<SwitchCompat>(R.id.s_after).apply {
            isChecked = Prefs.afterCall(context)
            setOnCheckedChangeListener { _, v -> Prefs.setAfterCall(context, v) }
        }

        val rg = findViewById<RadioGroup>(R.id.s_hide)
        rg.check(
            when (Prefs.autoHideMin(this)) {
                1 -> R.id.h1
                10 -> R.id.h10
                0 -> R.id.h0
                else -> R.id.h3
            }
        )
        rg.setOnCheckedChangeListener { _, id ->
            Prefs.setAutoHideMin(
                this, when (id) {
                    R.id.h1 -> 1
                    R.id.h10 -> 10
                    R.id.h0 -> 0
                    else -> 3
                }
            )
        }

        findViewById<MaterialButton>(R.id.s_appinfo).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }
}
