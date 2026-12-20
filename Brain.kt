package com.harshit.stem
import android.content.*
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.telephony.SmsManager
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.*
import java.net.*
import java.text.SimpleDateFormat
import java.util.*

class Brain(private val c: Context) {
    private val MODEL = "gemini-2.5-flash"
    private val mem = EncryptedSharedPreferences.create(c, "stem_mem",
        MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    private var pending: (() -> String)? = null

    private fun go(i: Intent) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); c.startActivity(i) }

    fun handle(raw: String): String {
        val t = raw.lowercase(Locale.ROOT).trim()
        try {
            pending?.let { p ->
                pending = null
                return if (listOf("haan", "han", "yes", "kar do", "confirm", "ok").any { t.contains(it) }) p() else "Theek hai Boss, cancel kar diya."
            }
            if (t.contains("mera naam kya")) return mem.getString("name", null)?.let { "Tumhara naam $it hai, Boss." } ?: "Abhi tak bataya nahi, Boss."
            Regex("mera naam (.+?)( hai)?$").find(t)?.let { mem.edit().putString("name", it.groupValues[1]).apply(); return "Yaad rakh liya, ${it.groupValues[1]}." }
            if (t.startsWith("yaad rakh")) {
                val v = t.removePrefix("yaad rakh").trim()
                if (v.isEmpty()) return "Kya yaad rakhu, Boss?"
                mem.edit().putString("m${System.currentTimeMillis()}", v).apply(); return "Yaad rakh liya."
            }
            if (t.contains("kya yaad") || t.contains("memory dikhao")) { val l = mem.all.values.joinToString(". "); return if (l.isEmpty()) "Memory khaali hai." else l }
            if (t.contains("bhool ja") || t.contains("memory delete")) { mem.edit().clear().apply(); return "Sab bhool gaya, Boss." }
            if (Regex("torch|flashlight|flash").containsMatchIn(t)) {
                val on = !Regex("band|off|bujha").containsMatchIn(t)
                val cm = c.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                cm.setTorchMode(cm.cameraIdList[0], on); return if (on) "Torch on." else "Torch off."
            }
            if (t.contains("timer")) {
                Regex("(\\d+)\\s*(second|sec|minute|min|ghant|hour)").find(t)?.let {
                    val n = it.groupValues[1].toInt(); val u = it.groupValues[2]
                    val s = if (u.startsWith("sec")) n else if (u.startsWith("min")) n * 60 else n * 3600
                    go(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, s).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                    return "Timer set."
                }
                return "Kitne der ka timer, Boss?"
            }
            if (t.contains("alarm")) {
                Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|baje)?").find(t)?.let {
                    var hr = it.groupValues[1].toInt(); val m = it.groupValues[2].ifEmpty { "0" }.toInt()
                    if (it.groupValues[3] == "pm" && hr < 12) hr += 12
                    go(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hr).putExtra(AlarmClock.EXTRA_MINUTES, m).putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                    return "Alarm $hr:${"%02d".format(m)} par set."
                }
                return "Kitne baje ka alarm, Boss?"
            }
            if (t.contains("volume")) {
                val a = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val d = if (Regex("badha|up|zyada|increase").containsMatchIn(t)) AudioManager.ADJUST_RAISE
                else if (t.contains("mute")) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_LOWER
                repeat(3) { a.adjustStreamVolume(AudioManager.STREAM_MUSIC, d, 0) }; return "Ho gaya."
            }
            if (Regex("time kya|kitne baje hain|abhi samay").containsMatchIn(t)) return "Abhi ${SimpleDateFormat("h:mm a", Locale.US).format(Date())} hue hain."
            if (t.startsWith("open ") || t.endsWith(" kholo") || t.endsWith(" khol do") || t.endsWith(" open karo")) {
                val n = t.removePrefix("open ").removeSuffix(" kholo").removeSuffix(" khol do").removeSuffix(" open karo").trim()
                val pm = c.packageManager
                val li = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                    .firstOrNull { it.loadLabel(pm).toString().lowercase().contains(n) } ?: return "$n nahi mila, Boss."
                go(pm.getLaunchIntentForPackage(li.activityInfo.packageName)!!); return "$n khol diya."
            }
            if (t.contains("call")) {
                val q = t.replace(Regex("\\b(call|karo|kar|ko|do|lagao)\\b"), "").trim()
                val num = phone(q) ?: return "$q ka number nahi mila."
                pending = { go(Intent(Intent.ACTION_CALL, Uri.parse("tel:$num"))); "Call laga raha hu." }
                return "$q ko call karu, Boss? Confirm bolo."
            }
            Regex("(.+?) ko (?:message|sms|bol do|bol)\\s*(?:bhej do |kar do )?(.+)").find(t)?.let {
                val n = it.groupValues[1]; val body = it.groupValues[2]
                val num = phone(n) ?: return "$n ka number nahi mila, Boss."
                pending = { SmsManager.getDefault().sendTextMessage(num, null, body, null, null); "SMS bhej diya." }
                return "$n ko SMS: $body. Bhejun?"
            }
            return ask(raw)
        } catch (e: Exception) { return "Boss, ye kaam fail hua: ${e.message}" }
    }

    private fun phone(q: String): String? {
        if (q.replace(" ", "").matches(Regex("\\+?\\d{6,}"))) return q.replace(" ", "")
        if (q.isEmpty()) return null
        val P = ContactsContract.CommonDataKinds.Phone
        c.contentResolver.query(P.CONTENT_URI, arrayOf(P.NUMBER), "${P.DISPLAY_NAME} LIKE ?", arrayOf("%$q%"), null)
            ?.use { return if (it.moveToFirst()) it.getString(0) else null }
        return null
    }

    private fun ask(q: String): String {
        val key = c.getSharedPreferences("cfg", 0).getString("key", "") ?: ""
        if (key.isEmpty()) return "Boss, app me Gemini key daalo. Free milti hai."
        return try {
            val sys = "Tum STEM ho, Boss Harshit ka personal AI. Calm, witty, dry humour. Hinglish me max 2 chhote vaakya. Jo nahi pata wo banao mat. Boss ke baare me yaad: " + mem.all.values.joinToString("; ")
            val body = JSONObject()
                .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", q)))))
            val con = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent?key=$key").openConnection() as HttpURLConnection
            con.requestMethod = "POST"; con.doOutput = true; con.connectTimeout = 8000; con.readTimeout = 15000
            con.setRequestProperty("Content-Type", "application/json")
            con.outputStream.write(body.toString().toByteArray())
            JSONObject(con.inputStream.bufferedReader().readText()).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
        } catch (e: Exception) { "Network ya key me dikkat hai, Boss." }
    }
}
