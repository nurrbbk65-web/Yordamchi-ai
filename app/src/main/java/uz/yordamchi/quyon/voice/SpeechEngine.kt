package uz.yordamchi.quyon.voice

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import uz.yordamchi.quyon.bunny.BunnyController
import java.util.Locale

/**
 * Snapshot of the device text-to-speech engine state, shown in the settings
 * dialog so the user understands which voice is used and whether it works
 * offline.
 */
data class TtsStatus(
    val ready: Boolean = false,
    val uzbek: Boolean = false,
    val offlineVoice: Boolean = false,
    val engineLabel: String = "",
    val message: String = "Ovoz tayyorlanmoqda..."
)

/**
 * Thin coroutine-free wrapper around the Android system [TextToSpeech]
 * service. It picks the best available Uzbek voice (preferring an offline /
 * on-device one), falls back to Russian/English when no Uzbek voice is
 * installed, and reports all callbacks on the main thread.
 */
class SpeechEngine(context: Context, private val controller: BunnyController) {

    interface Listener {
        fun onTtsStateChanged(status: TtsStatus) {}
        fun onSpeechStart(utteranceId: String) {}
        fun onSpeechDone(utteranceId: String) {}
        fun onSpeechError(utteranceId: String, errorCode: Int) {}
        fun onSpeechStop(utteranceId: String) {}
    }

    private val appContext: Context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var destroyed = false

    var listener: Listener? = null

    var status: TtsStatus = TtsStatus()
        private set

    init {
        tts = TextToSpeech(appContext) { initStatus ->
            main.post { handleInit(initStatus) }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val id = utteranceId ?: return
                main.post { if (!destroyed) listener?.onSpeechStart(id) }
            }

            override fun onDone(utteranceId: String?) {
                val id = utteranceId ?: return
                main.post { if (!destroyed) listener?.onSpeechDone(id) }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                val id = utteranceId ?: return
                main.post { if (!destroyed) listener?.onSpeechError(id, TextToSpeech.ERROR) }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                val id = utteranceId ?: return
                main.post { if (!destroyed) listener?.onSpeechError(id, errorCode) }
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                val id = utteranceId ?: return
                main.post { if (!destroyed) listener?.onSpeechStop(id) }
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                // Move the bunny's mouth while each word is being spoken.
                controller.pulse()
            }
        })
    }

    private fun handleInit(initStatus: Int) {
        if (destroyed) {
            runCatching { tts?.shutdown() }
            tts = null
            return
        }
        if (initStatus != TextToSpeech.SUCCESS) {
            status = TtsStatus(
                ready = false,
                message = "Ovoz xizmati ishga tushmadi. Telefoningizda «Matndan nutqqa» (TTS) xizmati o‘rnatilganligini tekshiring. Yozma javoblar baribir ishlaydi."
            )
            listener?.onTtsStateChanged(status)
            return
        }
        status = configureTts()
        listener?.onTtsStateChanged(status)
    }

    private fun configureTts(): TtsStatus {
        val engine = tts ?: return TtsStatus(ready = false, message = "Ovoz xizmati topilmadi.")
        val engineLabel = runCatching { engine.defaultEngine }.getOrNull().orEmpty().ifBlank { "Tizim TTS" }

        val voices: List<Voice> = runCatching { engine.voices }.getOrNull()?.filterNotNull().orEmpty()
        val uzVoices = voices.filter { it.locale.language.equals("uz", ignoreCase = true) }
        // Prefer a fully offline (on-device) Uzbek voice, then any Uzbek voice.
        val chosen = uzVoices.firstOrNull { !it.isNetworkConnectionRequired } ?: uzVoices.firstOrNull()

        var uzbek = false
        var offline = false

        val voiceSet = chosen != null &&
            runCatching { engine.setVoice(chosen) == TextToSpeech.SUCCESS }.getOrDefault(false)

        if (voiceSet && chosen != null) {
            uzbek = true
            offline = !chosen.isNetworkConnectionRequired
        } else {
            val uzResult = runCatching { engine.setLanguage(Locale.forLanguageTag("uz-UZ")) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (uzResult >= TextToSpeech.LANG_AVAILABLE) {
                uzbek = true
                val defaultVoice = runCatching { engine.defaultVoice }.getOrNull()
                offline = defaultVoice != null && !defaultVoice.isNetworkConnectionRequired
            } else {
                // No Uzbek voice on this device: fall back to Russian, then English.
                val ruResult = runCatching { engine.setLanguage(Locale.forLanguageTag("ru-RU")) }
                    .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                if (ruResult < TextToSpeech.LANG_AVAILABLE) {
                    runCatching { engine.setLanguage(Locale.US) }
                }
            }
        }

        runCatching { engine.setPitch(1.12f) }
        runCatching { engine.setSpeechRate(0.98f) }

        val message = when {
            uzbek && offline ->
                "O‘zbekcha ovoz topildi va u qurilmaning o‘zida (oflayn) ishlaydi."
            uzbek ->
                "O‘zbekcha ovoz topildi, lekin u internet talab qilishi mumkin. To‘liq oflayn ovoz uchun telefoningizga o‘zbekcha TTS ovozini o‘rnating."
            else ->
                "Qurilmada o‘zbekcha ovoz topilmadi. Hozircha zaxira ovoz ishlatiladi. O‘zbekcha ovoz uchun «TTS sozlamalari» bo‘limidan o‘zbek tilini o‘rnating."
        }

        return TtsStatus(
            ready = true,
            uzbek = uzbek,
            offlineVoice = offline,
            engineLabel = engineLabel,
            message = message
        )
    }

    /** Speaks [speech] replacing any current utterance. Returns false when not possible. */
    fun speak(speech: String, utteranceId: String): Boolean {
        if (destroyed || !status.ready) return false
        val engine = tts ?: return false
        val clean = sanitizeForSpeech(speech)
        if (clean.isEmpty()) return false
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }
        return runCatching {
            engine.speak(clean, TextToSpeech.QUEUE_FLUSH, params, utteranceId) == TextToSpeech.SUCCESS
        }.getOrDefault(false)
    }

    fun stop() {
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        destroyed = true
        listener = null
        main.removeCallbacksAndMessages(null)
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        status = TtsStatus()
    }

    companion object {
        /**
         * Removes emojis, symbols and line breaks so TTS engines read clean
         * Uzbek sentences without spelling out odd characters.
         */
        fun sanitizeForSpeech(text: String): String {
            val sb = StringBuilder(text.length)
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val charCount = Character.charCount(cp)
                val type = Character.getType(cp)
                val isEmojiLike = cp >= 0x1F000 ||
                    cp == 0xFE0F || cp == 0x200D ||
                    type == Character.OTHER_SYMBOL.toInt()
                when {
                    isEmojiLike -> sb.append(' ')
                    cp == '\n'.code || cp == '\r'.code || cp == '\t'.code -> sb.append(' ')
                    else -> sb.appendCodePoint(cp)
                }
                i += charCount
            }
            return sb.toString().replace(Regex("\\s+"), " ").trim()
        }
    }
}

/** Opens the system text-to-speech settings screen, with a safe fallback. */
fun openTtsSettings(context: Context) {
    val candidates = listOf(
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(Settings.ACTION_SETTINGS)
    )
    for (intent in candidates) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
            // try the next screen
        } catch (_: SecurityException) {
            // try the next screen
        }
    }
}
