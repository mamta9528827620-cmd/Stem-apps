package com.harshit.stem
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.*

class MainActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        val key = EditText(this).apply {
            hint = "Gemini API key (free: aistudio.google.com)"
            setText(getSharedPreferences("cfg", 0).getString("key", ""))
        }
        fun btn(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() }; l.addView(this) }
        l.addView(TextView(this).apply { text = "S.T.E.M.\nAssist. Protect. Respect. Stay under Owner Control."; textSize = 18f })
        l.addView(key)
        btn("1. Save key") { getSharedPreferences("cfg", 0).edit().putString("key", key.text.toString().trim()).apply(); toast("Saved") }
        btn("2. Grant permissions") {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS,
                Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS, Manifest.permission.CAMERA), 1)
        }
        btn("3. Allow display over apps (to open apps)") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        btn("4. START STEM") { startForegroundService(Intent(this, StemService::class.java)); toast("Say: STEM") }
        btn("Stop STEM") { stopService(Intent(this, StemService::class.java)) }
        setContentView(l)
    }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
