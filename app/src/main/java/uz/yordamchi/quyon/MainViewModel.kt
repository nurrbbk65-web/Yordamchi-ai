package uz.yordamchi.quyon

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uz.yordamchi.quyon.brain.BunnyBrain
import uz.yordamchi.quyon.bunny.BunnyController
import uz.yordamchi.quyon.bunny.BunnyMood
import uz.yordamchi.quyon.voice.ListeningManager
import uz.yordamchi.quyon.voice.SpeechEngine
import uz.yordamchi.quyon.voice.TtsStatus

enum class Phase { IDLE, LISTENING, THINKING, SPEAKING }

data class ChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String
)

data class UiState(
    val messages: List<ChatMessage> = emptyList(),
    val phase: Phase = Phase.IDLE,
    val partialText: String = "",
    val lastUserText: String = "",
    val tts: TtsStatus = TtsStatus(),
    val speakReplies: Boolean = true
)

/**
 * Holds the whole conversation state. It wires together the offline
 * [BunnyBrain], the animated bunny ([BunnyController]), the TTS [SpeechEngine] and
 * the speech recognizer ([ListeningManager]).
 */
class MainViewModel(application: Application) : AndroidViewModel(application),
    SpeechEngine.Listener, ListeningManager.Callback {

    private val controller = BunnyController()
    private val brain = BunnyBrain()
    private val prefs: SharedPreferences =
        application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val speechEngine: SpeechEngine
    private val listeningManager: ListeningManager

    val bunnyController: BunnyController get() = controller

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var nextId = 1L
    private var speakReplies = true
    private var savedName: String? = null
    private var pendingGreetingSpeech = false
    private var inBackground = false

    private var currentUtterance: String? = null
    private var currentCelebrate = false
    private var speechWatchdog: Job? = null
    private var replyJob: Job? = null
    private var happyJob: Job? = null

    private val speechById = mutableMapOf<Long, String>()
    private val celebrateIds = mutableSetOf<Long>()

    init {
        speakReplies = prefs.getBoolean(KEY_SPEAK_REPLIES, true)
        brain.restoreName(prefs.getString(KEY_USER_NAME, null))
        savedName = brain.userName

        speechEngine = SpeechEngine(application, controller)
        speechEngine.listener = this

        listeningManager = ListeningManager(application)
        listeningManager.callback = this

        val greetingId = nextId++
        val greeting = ChatMessage(greetingId, fromUser = false, text = GREETING_TEXT)
        speechById[greetingId] = GREETING_TEXT

        _uiState.value = UiState(
            messages = listOf(greeting),
            phase = Phase.IDLE,
            tts = speechEngine.status,
            speakReplies = speakReplies
        )
        pendingGreetingSpeech = speakReplies
    }

    // ---------------------------------------------------------------------
    // Text input / answers
    // ---------------------------------------------------------------------

    fun submit(rawText: String) {
        val text = rawText.trim().take(MAX_INPUT)
        if (text.isEmpty()) return
        val phase = _uiState.value.phase
        if (phase == Phase.THINKING) return
        if (phase == Phase.LISTENING) {
            listeningManager.cancel()
        }

        stopSpeechInternal()
        happyJob?.cancel()
        replyJob?.cancel()

        appendMessage(ChatMessage(nextId++, fromUser = true, text = text))
        _uiState.update { it.copy(phase = Phase.THINKING, partialText = "", lastUserText = text) }
        controller.setMood(BunnyMood.THINKING)

        replyJob = viewModelScope.launch {
            // A tiny pause makes the bunny's "thinking" animation readable.
            delay(THINKING_DELAY_MS)
            val reply = brain.reply(text)
            persistNameIfNeeded()

            val botMessage = ChatMessage(nextId++, fromUser = false, text = reply.text)
            speechById[botMessage.id] = reply.speech
            if (reply.celebrate) celebrateIds += botMessage.id
            appendMessage(botMessage)

            if (speakReplies && speechEngine.status.ready && !inBackground) {
                startSpeaking("msg-${botMessage.id}", reply.speech, reply.celebrate)
            } else {
                _uiState.update { it.copy(phase = Phase.IDLE) }
                if (reply.celebrate) {
                    controller.hop()
                    controller.setMood(BunnyMood.HAPPY)
                    scheduleHappyReset()
                } else {
                    controller.setMood(BunnyMood.IDLE)
                }
            }
        }
    }

    private fun appendMessage(message: ChatMessage) {
        val current = _uiState.value.messages
        val combined = current + message
        val trimmed = if (combined.size > MAX_MESSAGES) {
            val removed = combined.take(combined.size - MAX_MESSAGES)
            removed.forEach {
                speechById.remove(it.id)
                celebrateIds.remove(it.id)
            }
            combined.takeLast(MAX_MESSAGES)
        } else {
            combined
        }
        _uiState.update { it.copy(messages = trimmed) }
    }

    private fun persistNameIfNeeded() {
        val name = brain.userName
        if (!name.isNullOrBlank() && name != savedName) {
            savedName = name
            prefs.edit().putString(KEY_USER_NAME, name).apply()
        }
    }

    // ---------------------------------------------------------------------
    // Speech output
    // ---------------------------------------------------------------------

    override fun onTtsStateChanged(status: TtsStatus) {
        _uiState.update { it.copy(tts = status) }
        if (status.ready && pendingGreetingSpeech) {
            pendingGreetingSpeech = false
            val state = _uiState.value
            if (speakReplies && !inBackground && state.phase == Phase.IDLE) {
                val greeting = state.messages.firstOrNull { !it.fromUser } ?: return
                startSpeaking(
                    "msg-${greeting.id}",
                    speechById[greeting.id] ?: greeting.text,
                    celebrate = false
                )
            }
        }
    }

    private fun startSpeaking(utteranceId: String, speech: String, celebrate: Boolean) {
        currentUtterance = utteranceId
        currentCelebrate = celebrate
        _uiState.update { it.copy(phase = Phase.SPEAKING) }
        controller.setMood(BunnyMood.SPEAKING)
        watchdogFor(utteranceId, speech)
        val ok = speechEngine.speak(speech, utteranceId)
        if (!ok) finishSpeech(utteranceId)
    }

    private fun watchdogFor(utteranceId: String, speech: String) {
        speechWatchdog?.cancel()
        val timeout = (speech.length * 90L + 8000L).coerceIn(10000L, 90000L)
        speechWatchdog = viewModelScope.launch {
            delay(timeout)
            // Some TTS engines never send onDone: recover so the UI never sticks.
            finishSpeech(utteranceId)
        }
    }

    private fun finishSpeech(utteranceId: String) {
        if (currentUtterance != utteranceId) return
        currentUtterance = null
        speechWatchdog?.cancel()
        speechWatchdog = null
        val celebrate = currentCelebrate
        currentCelebrate = false
        _uiState.update { if (it.phase == Phase.SPEAKING) it.copy(phase = Phase.IDLE) else it }
        if (celebrate) {
            controller.hop()
            controller.setMood(BunnyMood.HAPPY)
            scheduleHappyReset()
        } else if (_uiState.value.phase == Phase.IDLE) {
            controller.setMood(BunnyMood.IDLE)
        }
    }

    private fun scheduleHappyReset() {
        happyJob?.cancel()
        happyJob = viewModelScope.launch {
            delay(HAPPY_MS)
            if (_uiState.value.phase == Phase.IDLE) controller.setMood(BunnyMood.IDLE)
        }
    }

    private fun stopSpeechInternal() {
        currentUtterance = null
        currentCelebrate = false
        speechWatchdog?.cancel()
        speechWatchdog = null
        speechEngine.stop()
    }

    override fun onSpeechStart(utteranceId: String) {
        if (utteranceId == currentUtterance) {
            _uiState.update { it.copy(phase = Phase.SPEAKING) }
            controller.setMood(BunnyMood.SPEAKING)
        }
    }

    override fun onSpeechDone(utteranceId: String) = finishSpeech(utteranceId)

    override fun onSpeechError(utteranceId: String, errorCode: Int) = finishSpeech(utteranceId)

    override fun onSpeechStop(utteranceId: String) = finishSpeech(utteranceId)

    /** Stops the current spoken answer (mic button while speaking). */
    fun stopSpeaking() {
        if (currentUtterance == null && _uiState.value.phase != Phase.SPEAKING) return
        stopSpeechInternal()
        happyJob?.cancel()
        _uiState.update { if (it.phase == Phase.SPEAKING) it.copy(phase = Phase.IDLE) else it }
        if (_uiState.value.phase == Phase.IDLE) controller.setMood(BunnyMood.IDLE)
    }

    /** Repeats the last bunny answer out loud. */
    fun replayLast() {
        val state = _uiState.value
        if (state.phase != Phase.IDLE || !state.tts.ready) return
        val last = state.messages.lastOrNull { !it.fromUser } ?: return
        val speech = speechById[last.id] ?: last.text
        if (speech.isBlank()) return
        startSpeaking("msg-${last.id}", speech, celebrate = last.id in celebrateIds)
    }

    /** Speaks a short demo line from the settings dialog. */
    fun previewVoice() {
        val state = _uiState.value
        if (!state.tts.ready || state.phase == Phase.LISTENING || state.phase == Phase.THINKING) return
        stopSpeechInternal()
        happyJob?.cancel()
        startSpeaking(
            "preview-${nextId++}",
            "Assalomu alaykum! Men Yordamchi quyonman. Ovozim sizga yoqdimi?",
            celebrate = false
        )
    }

    // ---------------------------------------------------------------------
    // Speech input
    // ---------------------------------------------------------------------

    fun startListening() {
        val phase = _uiState.value.phase
        if (phase == Phase.LISTENING || phase == Phase.THINKING) return
        stopSpeechInternal()
        happyJob?.cancel()
        replyJob?.cancel()

        _uiState.update { it.copy(phase = Phase.LISTENING, partialText = "") }
        controller.setMood(BunnyMood.LISTENING)

        val started = listeningManager.start()
        if (!started) {
            controller.setMood(BunnyMood.IDLE)
            addNotice(
                "Telefoningizda nutqni tanish xizmati topilmadi yoki u ishga tushmadi. Savolingizni yozib yuboring yoki qurilma sozlamalarida nutq xizmatlarini yoqing.",
                speak = false
            )
        }
    }

    /** Cancels listening without any error message (mic stop button, app hidden). */
    fun cancelListening() {
        if (_uiState.value.phase != Phase.LISTENING) return
        listeningManager.cancel()
        _uiState.update { it.copy(phase = Phase.IDLE, partialText = "") }
        controller.setMood(BunnyMood.IDLE)
    }

    override fun onListeningPartial(text: String) {
        if (_uiState.value.phase != Phase.LISTENING) return
        _uiState.update { it.copy(partialText = text) }
    }

    override fun onListeningResult(text: String) {
        if (_uiState.value.phase != Phase.LISTENING) return
        _uiState.update { it.copy(partialText = "") }
        submit(text)
    }

    override fun onListeningError(message: String) {
        if (_uiState.value.phase != Phase.LISTENING) return
        _uiState.update { it.copy(partialText = "") }
        controller.setMood(BunnyMood.IDLE)
        addNotice(message, speak = true)
    }

    fun onMicrophonePermissionDenied() {
        if (_uiState.value.phase != Phase.IDLE) return
        addNotice(
            "Mikrofonga ruxsat berilmadi. Ovozli muloqot uchun ilova sozlamalaridan mikrofon ruxsatini yoqing yoki savolingizni yozib yuboring.",
            speak = false
        )
    }

    private fun addNotice(text: String, speak: Boolean) {
        val message = ChatMessage(nextId++, fromUser = false, text = text)
        speechById[message.id] = text
        appendMessage(message)
        if (speak && speakReplies && speechEngine.status.ready && !inBackground) {
            startSpeaking("msg-${message.id}", text, celebrate = false)
        } else {
            _uiState.update { it.copy(phase = Phase.IDLE) }
            controller.setMood(BunnyMood.IDLE)
        }
    }

    // ---------------------------------------------------------------------
    // Settings / history / lifecycle
    // ---------------------------------------------------------------------

    fun toggleSpeakReplies(enabled: Boolean) {
        speakReplies = enabled
        prefs.edit().putBoolean(KEY_SPEAK_REPLIES, enabled).apply()
        _uiState.update { it.copy(speakReplies = enabled) }
        if (!enabled) stopSpeaking()
    }

    fun clearHistory() {
        listeningManager.cancel()
        stopSpeechInternal()
        replyJob?.cancel()
        happyJob?.cancel()
        brain.resetConversation()
        speechById.clear()
        celebrateIds.clear()

        val greetingId = nextId++
        val greeting = ChatMessage(greetingId, fromUser = false, text = GREETING_TEXT)
        speechById[greetingId] = GREETING_TEXT
        _uiState.update {
            it.copy(
                messages = listOf(greeting),
                phase = Phase.IDLE,
                partialText = "",
                lastUserText = ""
            )
        }
        controller.setMood(BunnyMood.IDLE)
    }

    fun onAppBackgrounded() {
        inBackground = true
        if (_uiState.value.phase == Phase.LISTENING) {
            listeningManager.cancel()
        }
        stopSpeechInternal()
        happyJob?.cancel()
        _uiState.update {
            if (it.phase == Phase.IDLE) it.copy(partialText = "") else it.copy(phase = Phase.IDLE, partialText = "")
        }
        controller.setMood(BunnyMood.IDLE)
    }

    fun onAppForegrounded() {
        inBackground = false
    }

    override fun onCleared() {
        replyJob?.cancel()
        happyJob?.cancel()
        speechWatchdog?.cancel()
        listeningManager.callback = null
        listeningManager.destroy()
        speechEngine.listener = null
        speechEngine.shutdown()
        super.onCleared()
    }

    companion object {
        private const val PREFS_NAME = "quyon_prefs"
        private const val KEY_SPEAK_REPLIES = "speak_replies"
        private const val KEY_USER_NAME = "user_name"

        private const val MAX_INPUT = 400
        private const val MAX_MESSAGES = 80
        private const val THINKING_DELAY_MS = 450L
        private const val HAPPY_MS = 1300L

        const val GREETING_TEXT =
            "Assalomu alaykum! Men Yordamchi quyon — sizning oflayn yordamchingizman. " +
                "Menga savol bering, hazil so‘rang yoki shunchaki «Salom» deb yozing. " +
                "Pastdagi mikrofon tugmasini bosib gapirsangiz ham bo‘ladi."
    }
}
