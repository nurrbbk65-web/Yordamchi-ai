package uz.yordamchi.quyon.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Wraps Android's [SpeechRecognizer]. On Android 12+ it first tries the
 * on-device recognizer (offline capable); if that fails because of a missing
 * offline model or unsupported language, it retries once with the standard
 * system recognizer. All callbacks are delivered on the main thread.
 */
class ListeningManager(context: Context) {

    interface Callback {
        fun onListeningPartial(text: String)
        fun onListeningResult(text: String)
        fun onListeningError(message: String)
    }

    private val appContext: Context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    var callback: Callback? = null

    private var recognizer: SpeechRecognizer? = null
    private var generation = 0
    private var usingOnDevice = false
    private var retriedWithStandard = false
    private var active = false

    fun isAvailable(): Boolean {
        val standard = runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(false)
        val onDevice = Build.VERSION.SDK_INT >= 31 &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) }.getOrDefault(false)
        return standard || onDevice
    }

    /**
     * Starts a new listening session. Returns false if no recognizer could be
     * created or started; otherwise results arrive through [callback].
     */
    fun start(): Boolean {
        // Drop any previous session silently.
        generation++
        active = false
        destroyRecognizer()

        if (!isAvailable()) return false

        generation++
        val gen = generation
        retriedWithStandard = false
        active = true
        val ok = startRecognizer(gen)
        if (!ok) {
            active = false
            return false
        }
        return true
    }

    /** Stops listening and drops every pending callback. */
    fun cancel() {
        generation++
        active = false
        destroyRecognizer()
    }

    fun destroy() {
        generation++
        active = false
        callback = null
        destroyRecognizer()
    }

    private fun buildIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uz-UZ")
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "uz-UZ")
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1200L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
    }

    private fun startRecognizer(gen: Int): Boolean {
        if (gen != generation || !active) return false
        destroyRecognizer()

        val onDeviceAvailable = Build.VERSION.SDK_INT >= 31 &&
            !retriedWithStandard &&
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) }.getOrDefault(false)

        val created: SpeechRecognizer? = try {
            if (onDeviceAvailable) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }
        } catch (_: Throwable) {
            null
        }

        if (created == null) {
            if (onDeviceAvailable) {
                retriedWithStandard = true
                return startRecognizer(gen)
            }
            return false
        }

        usingOnDevice = onDeviceAvailable
        recognizer = created
        created.setRecognitionListener(listenerFor(gen, created))

        return try {
            created.startListening(buildIntent())
            true
        } catch (_: Throwable) {
            // Some devices advertise on-device recognition but fail to start it.
            recognizer = null
            runCatching { created.destroy() }
            if (onDeviceAvailable) {
                retriedWithStandard = true
                startRecognizer(gen)
            } else {
                false
            }
        }
    }

    private fun listenerFor(gen: Int, owner: SpeechRecognizer) = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onPartialResults(partialResults: Bundle?) {
            if (gen != generation || !active) return
            val text = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull { !it.isNullOrBlank() }
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) callback?.onListeningPartial(text)
        }

        override fun onResults(results: Bundle?) {
            if (gen != generation || !active) return
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull { !it.isNullOrBlank() }
                ?.trim()
                .orEmpty()
            finish(owner)
            if (text.isNotEmpty()) {
                callback?.onListeningResult(text)
            } else {
                callback?.onListeningError(ERROR_EMPTY)
            }
        }

        override fun onError(error: Int) {
            if (gen != generation || !active) return
            val wasOnDevice = usingOnDevice
            val shouldRetry = wasOnDevice && !retriedWithStandard && isRetryableOnDeviceError(error)

            // Release the failed recognizer after its callback returns.
            recognizer = null
            runCatching { owner.destroy() }

            if (shouldRetry) {
                retriedWithStandard = true
                main.post {
                    if (gen != generation || !active) return@post
                    if (!startRecognizer(gen)) {
                        active = false
                        callback?.onListeningError(errorMessage(error))
                    }
                }
            } else {
                active = false
                callback?.onListeningError(errorMessage(error))
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun finish(owner: SpeechRecognizer) {
        active = false
        if (recognizer === owner) recognizer = null
        main.post { runCatching { owner.destroy() } }
    }

    private fun destroyRecognizer() {
        val rec = recognizer
        recognizer = null
        if (rec != null) {
            runCatching { rec.cancel() }
            runCatching { rec.destroy() }
        }
    }

    private fun isRetryableOnDeviceError(error: Int): Boolean = when (error) {
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_SERVER,
        SpeechRecognizer.ERROR_CLIENT,
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS,
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> true
        else -> false
    }

    private fun errorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> ERROR_EMPTY
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Mikrofonga ruxsat berilmaganga o‘xshaydi. Ruxsatni tekshirib, qayta urinib ko‘ring."
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER,
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED ->
            "Nutqni tanish oflayn ishlamadi. Internet yo‘q bo‘lsa, telefon sozlamalarida o‘zbekcha oflayn nutq paketini yuklab oling yoki savolingizni yozib yuboring."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "Telefoningizdagi nutq xizmati o‘zbek tilini qo‘llab-quvvatlamayapti. Savolingizni yozib yuboring yoki telefon sozlamalarida nutq tili va oflayn paketni tekshiring."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "Nutq xizmati band. Bir oz kutib, qayta urinib ko‘ring."
        SpeechRecognizer.ERROR_AUDIO ->
            "Mikrofon ishlamadi. Uni boshqa ilova band qilmaganini tekshirib, qayta urinib ko‘ring."
        else -> ERROR_GENERIC
    }

    companion object {
        private const val ERROR_EMPTY =
            "Kechirasiz, gapingizni eshita olmadim. Yana bir bor urinib ko‘ring yoki savolingizni yozib yuboring."
        private const val ERROR_GENERIC =
            "Ovozni tanishda xatolik yuz berdi. Yana bir bor urinib ko‘ring yoki savolingizni yozib yuboring."
    }
}
