package uz.yordamchi.quyon.bunny

import java.util.concurrent.atomic.AtomicBoolean

/** Moods that drive the bunny animation. */
enum class BunnyMood {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    HAPPY
}

/**
 * Thread-safe bridge between the chat logic (main thread) and the Compose
 * animation loop that draws the bunny.
 */
class BunnyController {

    @Volatile
    var mood: BunnyMood = BunnyMood.IDLE
        private set

    private val hopRequested = AtomicBoolean(false)
    private val pulseRequested = AtomicBoolean(false)

    fun setMood(newMood: BunnyMood) {
        mood = newMood
    }

    /** Makes the bunny do a happy little jump. */
    fun hop() {
        hopRequested.set(true)
    }

    /** Called by TTS on each spoken word range so the mouth moves in sync. */
    fun pulse() {
        pulseRequested.set(true)
    }

    fun consumeHop(): Boolean = hopRequested.getAndSet(false)

    fun consumePulse(): Boolean = pulseRequested.getAndSet(false)
}
