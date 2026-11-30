package hu.lacko.hivasjegyzet

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

/** QR-kód, amivel más is letöltheti az appot. Mindig a legfrissebb verzióra mutat. */
class ShareActivity : AppCompatActivity() {

    companion object {
        const val DOWNLOAD_URL =
            "https://github.com/laszlomolnar-cyber/hivasjegyzet/releases/latest/download/Hivasjegyzet.apk"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_share)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        title = "Megosztás"

        // Teljes fényerő, hogy a másik telefon könnyen beolvassa.
        window.attributes = window.attributes.apply {
            screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
        }

        val ver = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) { "" }
        findViewById<TextView>(R.id.version).text = "Saját verziód: $ver · a kód mindig a legújabbat tölti le"

        findViewById<MaterialButton>(R.id.share_link).setOnClickListener {
            val i = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Hívásjegyzet app")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Hívásjegyzet – jegyzetek, amik hívás közben felugranak (Android):\n$DOWNLOAD_URL"
                )
            }
            startActivity(Intent.createChooser(i, "Link küldése"))
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }
}
