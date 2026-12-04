// Package
package dk.project.app

// Imports
import java.io.ByteArrayInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.FloatControl

/*
    A small set of clips for one sound, opened once and reused for every key press.

    Opening a new Clip on every key press costs an audio line open each time (slow),
    and those clips were never closed, so every key press kept one more audio line
    open until the IDE exited. With a pool, the number of open lines stays at `size`.
*/

class ClipPool(private val soundData: ByteArray, private val size: Int) {

    // Attributes
    private val clips = ArrayList<Clip>(size)
    private var next = 0

    // __________________________________________________________

    @Synchronized
    fun play(gainDb: Float) {
        if (clips.isEmpty() && !openClips()) return

        // Prefer a clip that has finished playing. If all of them are still
        // playing (very fast typing), restart the oldest one.
        var chosen = next
        for (i in clips.indices) {
            val index = (next + i) % clips.size
            if (!clips[index].isRunning) {
                chosen = index
                break
            }
        }
        next = (chosen + 1) % clips.size

        val clip = clips[chosen]
        clip.stop()
        clip.framePosition = 0
        val volumeControl = clip.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl
        volumeControl.value = gainDb.coerceIn(volumeControl.minimum, volumeControl.maximum)
        clip.start()
    }

    // __________________________________________________________

    @Synchronized
    fun close() {
        clips.forEach { it.close() }
        clips.clear()
    }

    // __________________________________________________________

    private fun openClips(): Boolean {
        return try {
            repeat(size) {
                val clip = AudioSystem.getClip()
                clip.open(AudioSystem.getAudioInputStream(ByteArrayInputStream(soundData)))
                clips.add(clip)
            }
            true
        } catch (e: Exception) {
            // No usable audio device right now: release what was opened and try again next time
            close()
            e.printStackTrace()
            false
        }
    }

} // ClipPool end
