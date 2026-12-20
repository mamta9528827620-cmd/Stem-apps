package com.harshit.stem
import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import android.speech.*
import android.speech.tts.*
import java.util.*

class StemService : Service(), TextToSpeech.OnInitListener {
    private lateinit var tts: TextToSpeech
    private lateinit var brain: Brain
    private var sr: SpeechRecognizer? = null
    private val h = Handler(Looper.getMainLooper())
    private var activeUntil = 0L
    private var speaking = false
    private var ready = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        brain = Brain(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("stem", "STEM", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "stem").setContentTitle("STEM active").setContentText("Say \"STEM\"")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        tts = TextToSpeech(this, this)
    }

    override fun onInit(s: Int) {
        tts.language = Locale("hi", "IN")
        tts.setPitch(0.8f); tts.setSpeechRate(0.95f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { speaking = true }
            override fun onDone(id: String?) { speaking = false; h.post { listen() } }
            @Deprecated("") override fun onError(id: String?) { speaking = false; h.post { listen() } }
        })
        ready = true
        say("STEM online. Boss, main sun raha hu.")
    }

    private fun say(t: String) { speaking = true; sr?.cancel(); tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "u") }

    private fun listen() {
        if (!ready || speaking) return
        sr?.destroy()
        sr = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(r: Bundle?) {
                    val t = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (t.isNullOrBlank()) listen() else heard(t)
                }
                override fun onError(e: Int) { h.postDelayed({ listen() }, 700) }
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            })
        }
    }

    private fun heard(text: String) {
        val t = text.lowercase(Locale.ROOT)
        val wake = Regex("\\bstem\\b|स्टेम")
        val now = System.currentTimeMillis()
        if (!wake.containsMatchIn(t) && now > activeUntil) { listen(); return }
        val cmd = t.replace(wake, "").trim(' ', ',', '?', '.')
        activeUntil = now + 30000
        if (cmd.isEmpty()) { say("Yes, Boss?"); return }
        if (cmd.contains("band ho jao")) { say("Band ho raha hu, Boss."); h.postDelayed({ stopSelf() }, 2500); return }
        Thread { val r = brain.handle(cmd); h.post { say(r) } }.start()
    }

    override fun onDestroy() { sr?.destroy(); tts.shutdown(); super.onDestroy() }
}
