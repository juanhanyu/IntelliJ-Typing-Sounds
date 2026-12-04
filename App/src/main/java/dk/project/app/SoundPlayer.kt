// Package
package dk.project.app

// Imports
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.LineEvent
import java.awt.event.KeyEvent
import kotlin.math.log10

class SoundPlayer {

    // Same as "public static" in .java basically
    companion object {
        const val ENTER_MARKER = -1000
    }

    // Attributes
    private var lastPlayedTime = 0L
    private val cooldownMs = 140L
    private val pressedKeys = mutableSetOf<Int>()
    private val typingData: ByteArray by lazy { loadSound("/sounds/typing.wav") }
    private val enterData: ByteArray by lazy { loadSound("/sounds/enter2.wav") }
    private val backData: ByteArray by lazy { loadSound("/sounds/back2.wav") }
    private val completeData: ByteArray by lazy { loadSound("/sounds/complete.wav") }
    private val abortedData: ByteArray by lazy { loadSound("/sounds/aborted.wav") }

    // Clips are opened once and reused (see ClipPool). A few per sound so fast typing can overlap.
    private val typingClips: ClipPool by lazy { ClipPool(typingData, 4) }
    private val enterClips: ClipPool by lazy { ClipPool(enterData, 2) }
    private val backClips: ClipPool by lazy { ClipPool(backData, 3) }

    // __________________________________________________________
    // Loads our .wav file and converts it to ByteArray for better stability

    private fun loadSound(path: String): ByteArray {
        val inputStream = this::class.java.getResourceAsStream(path)
            ?: throw IllegalStateException("$path not found in /resources folder location")
        val buffer = ByteArrayOutputStream()
        inputStream.use { inp ->
            val data = ByteArray(1024)
            var n: Int
            while (inp.read(data).also { n = it } != -1) {
                buffer.write(data, 0, n)
            }
        }
        return buffer.toByteArray()
    }

    // __________________________________________________________

    fun playSound(keyCode: Int) {
        // Check if sound is enabled
        if (!SettingsService.getInstance().isSoundEnabled()) return

        // Key sounds are played from several coroutines at once, so guard the shared state.
        // Only the bookkeeping is inside the lock; the audio work happens in ClipPool.
        val pool = synchronized(this) {
            val currentTime = System.currentTimeMillis()

            // If same key is pressed
            if (pressedKeys.contains(keyCode)) return

            // Prevent cooldown on important keys such as BACK_SPACE & ENTER.
            val isBackOrDelete = (keyCode == KeyEvent.VK_BACK_SPACE || keyCode == KeyEvent.VK_DELETE)
            val isEnterMarker = (keyCode == ENTER_MARKER)
            val ignoreCooldown = isBackOrDelete || isEnterMarker

            if (!ignoreCooldown && currentTime - lastPlayedTime < cooldownMs) return

            lastPlayedTime = currentTime

            if (!isEnterMarker) {
                pressedKeys.add(keyCode)
            }

            // Choose correct sound
            when {
                isEnterMarker -> enterClips
                keyCode == KeyEvent.VK_ENTER -> enterClips
                isBackOrDelete -> backClips
                else -> typingClips
            }
        }

        try {
            val baseDb = percentToDb(SettingsService.getInstance().getVolume())
            val randomOffset = (-5..5).random()
            pool.play(baseDb + randomOffset)
        } catch (e: Exception) {
            e.printStackTrace()
        }

    }

    // __________________________________________________________

    // Helper to convert percent volume to decibels
    private fun percentToDb(volumePercent: Int): Float {
        val p = volumePercent.coerceIn(0, 100)
        if (p == 0) return -80.0f // prevent log(0)
        return (20 * log10(p / 100.0)).toFloat()
    }

    // __________________________________________________________

    private fun playRawSound(soundData: ByteArray) {
        try {
            val audioStream = AudioSystem.getAudioInputStream(ByteArrayInputStream(soundData))
            val clip = AudioSystem.getClip()
            clip.open(audioStream)
            // One-off sound: release the audio line when it has finished playing
            clip.addLineListener { event -> if (event.type == LineEvent.Type.STOP) clip.close() }
            clip.start()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // __________________________________________________________

    @Synchronized
    fun keyReleased(keyCode: Int) {
        pressedKeys.remove(keyCode)
    }

    // __________________________________________________________

    fun playBuildComplete() {
        playRawSound(completeData)
    }

    // __________________________________________________________

    fun playBuildAborted() {
        playRawSound(abortedData)
    }

    // __________________________________________________________

    fun playBuildCompleteAsync() {
        Thread {
            playBuildComplete()
        }.start()
    }

    // __________________________________________________________

    fun playBuildAbortedAsync() {
        Thread {
            playBuildAborted()
        }.start()
    }

} // SoundPlayer end