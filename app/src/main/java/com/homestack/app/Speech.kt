package com.homestack.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

private const val LINGER_MS = 5_000L

/**
 * The phone's own voices for the stack's pages: res/raw/speech.js makes them the page's
 * speechSynthesis. The engine starts when a page first asks for voices.
 */
class Speech(private val context: Context, private val web: WebView) {
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready: Boolean? = null
    private val waiting = mutableListOf<() -> Unit>()
    private var voices = emptyMap<String, Voice>()
    private var using: Pair<String, String>? = null
    private var serving = false
    private val rest = Runnable {
        if (serving) context.stopService(Intent(context, SpeechService::class.java))
        serving = false
    }
    @Volatile private var known = "[]"

    /** Give the pages of this address a voice. */
    fun attach(address: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        val script = context.resources.openRawResource(R.raw.speech).bufferedReader().use { it.readText() }
        web.addJavascriptInterface(this, "HomeStackSpeech")
        runCatching { WebViewCompat.addDocumentStartJavaScript(web, script, setOf(address)) }
    }

    fun close() {
        main.removeCallbacksAndMessages(null)
        rest.run()
        engine?.shutdown()
    }

    @JavascriptInterface
    fun voices(): String {
        main.post(::start)
        return known
    }

    @JavascriptInterface
    fun speak(id: String, text: String, voice: String, lang: String, rate: Float) {
        main.post {
            start()
            val turn = { say(id, text, voice, lang, rate) }
            if (ready == null) waiting += turn else turn()
        }
    }

    @JavascriptInterface
    fun cancel() {
        main.post {
            waiting.clear()
            engine?.stop()
            linger()
        }
    }

    private fun start() {
        if (engine != null) return
        engine = TextToSpeech(context.applicationContext) { status -> main.post { started(status == TextToSpeech.SUCCESS) } }
    }

    private fun started(ok: Boolean) {
        ready = ok
        if (ok) {
            engine?.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            engine?.setOnUtteranceProgressListener(progress)
            known = describe()
        }
        tell("voiceschanged")
        waiting.forEach { it() }
        waiting.clear()
    }

    private fun describe(): String {
        val usual = runCatching { engine?.defaultVoice?.name }.getOrNull()
        val installed = runCatching { engine?.voices }.getOrNull().orEmpty()
            .filterNot { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in it.features.orEmpty() }
            .sortedBy(Voice::getName)
        voices = installed.associateBy(Voice::getName)
        return JSONArray(
            installed.map {
                JSONObject().put("voiceURI", it.name).put("name", it.name).put("lang", it.locale.toLanguageTag())
                    .put("localService", !it.isNetworkConnectionRequired).put("default", it.name == usual)
            },
        ).toString()
    }

    private fun say(id: String, text: String, voice: String, lang: String, rate: Float) {
        val tts = engine?.takeIf { ready == true } ?: return tell("error", id, "error" to "synthesis-unavailable")
        if (using != voice to lang) {
            val chosen = voices[voice]
            if (chosen != null) tts.voice = chosen else tts.language = Locale.forLanguageTag(lang)
            using = voice to lang
        }
        tts.setSpeechRate(rate)
        main.removeCallbacks(rest)
        if (!serving) {
            serving = runCatching {
                ContextCompat.startForegroundService(context, Intent(context, SpeechService::class.java))
            }.isSuccess
        }
        if (tts.speak(text, TextToSpeech.QUEUE_ADD, null, id) != TextToSpeech.SUCCESS) {
            progress.onError(id, TextToSpeech.ERROR)
        }
    }

    /** The service stays on between sentences, and stops when no more come. */
    private fun linger() {
        main.removeCallbacks(rest)
        main.postDelayed(rest, LINGER_MS)
    }

    private fun tell(type: String, id: String = "", vararg more: Pair<String, Any>) {
        val event = JSONObject(mapOf("type" to type, "id" to id, *more))
        main.post {
            web.evaluateJavascript("window.dispatchEvent(new CustomEvent('homestack-speech', {detail: $event}))", null)
        }
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(id: String) = tell("start", id)

        override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) =
            tell("boundary", id, "name" to "word", "charIndex" to start, "charLength" to end - start)

        override fun onDone(id: String) {
            linger()
            tell("end", id)
        }

        @Deprecated("Android calls the one with a code")
        override fun onError(id: String) = onError(id, TextToSpeech.ERROR)

        override fun onError(id: String, code: Int) {
            linger()
            tell("error", id, "error" to "synthesis-failed")
        }
    }
}

/** Keeps the app running while it reads aloud with the screen off or another app in front. */
class SpeechService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService<NotificationManager>()?.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.reading_aloud), NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, LibraryActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        startForeground(
            1,
            Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_library_glyph)
                .setContentTitle(getString(R.string.reading_aloud)).setContentIntent(open).build(),
        )
        return START_NOT_STICKY
    }

    private companion object {
        const val CHANNEL = "speech"
    }
}
