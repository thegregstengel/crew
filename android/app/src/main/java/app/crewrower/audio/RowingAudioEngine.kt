package app.crewrower.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight, zero-asset procedural audio synthesizer for Crew using Android [AudioTrack].
 * Generates:
 * - Soft ambient water lap / hull glide modulated by boat speed and rapids
 * - Crisp oar-blade entry splash bursts on Catch -> Drive transitions
 * - Gentle harmonic chime on milestones & course completion
 */
class RowingAudioEngine(private val scope: CoroutineScope) {
    @Volatile var enabled: Boolean = true
    @Volatile private var active: Boolean = false
    @Volatile private var boatSpeedMps: Float = 0f
    @Volatile private var inRapids: Boolean = false
    @Volatile private var splashEnergy: Float = 0f
    @Volatile private var chimeEnergy: Float = 0f

    private var job: Job? = null

    fun start() {
        active = true
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.Default) {
            runSynthesisLoop()
        }
    }

    fun stop() {
        active = false
        job?.cancel()
        job = null
        splashEnergy = 0f
        chimeEnergy = 0f
    }

    fun updateState(speedMps: Float, rapids: Boolean) {
        boatSpeedMps = speedMps.coerceIn(0f, 8f)
        inRapids = rapids
    }

    fun triggerOarSplash(watts: Float) {
        if (!enabled || !active) return
        val intensity = (0.35f + watts / 340f).coerceIn(0.35f, 1.0f)
        splashEnergy = maxOf(splashEnergy, intensity)
    }

    fun triggerChime() {
        if (!enabled || !active) return
        chimeEnergy = 1.0f
    }

    private fun runSynthesisLoop() {
        val sampleRate = 22_050
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(2048)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.onFailure { Log.w(TAG, "AudioTrack init unavailable", it) }.getOrNull() ?: return

        val pcm = ShortArray(1024)
        val rng = Random(1337)
        var lpWater = 0f
        var lpSplash = 0f
        var prevSplash = 0f
        var lfoPhase = 0.0
        var chimePhase1 = 0.0
        var chimePhase2 = 0.0

        try {
            track.play()
            while (scope.isActive && active) {
                val isOn = enabled
                val speedNorm = (boatSpeedMps / 5.0f).coerceIn(0f, 1f)
                val rapidsBoost = if (inRapids) 0.14f else 0f
                val waterGain = if (isOn) (0.045f + speedNorm * 0.13f + rapidsBoost) else 0f
                val waterCutoff = 0.04f + speedNorm * 0.11f + (if (inRapids) 0.08f else 0f)

                var splash = if (isOn) splashEnergy else 0f
                var chime = if (isOn) chimeEnergy else 0f

                for (i in pcm.indices) {
                    val white = rng.nextFloat() * 2f - 1f
                    // Gentle low-passed water glide with slow rhythmic swell
                    lpWater += (white - lpWater) * waterCutoff
                    lfoPhase += 2.0 * PI * 0.35 / sampleRate
                    val swell = 0.75f + 0.25f * sin(lfoPhase).toFloat()
                    var sample = lpWater * waterGain * swell

                    // Band-shaped crisp oar splash burst (~280ms decay)
                    if (splash > 0.002f) {
                        lpSplash += (white - lpSplash) * 0.28f
                        val band = lpSplash - prevSplash * 0.72f
                        prevSplash = lpSplash
                        sample += band * splash * 0.42f
                        splash *= 0.99945f
                    }

                    // Soft two-note harmonic chime (~450ms decay)
                    if (chime > 0.002f) {
                        chimePhase1 += 2.0 * PI * 587.33 / sampleRate // D5
                        chimePhase2 += 2.0 * PI * 880.0 / sampleRate  // A5
                        val tone = (sin(chimePhase1) * 0.6 + sin(chimePhase2) * 0.4).toFloat()
                        sample += tone * chime * 0.22f
                        chime *= 0.99968f
                    }

                    val clamped = (sample * 32767f).coerceIn(-32000f, 32000f)
                    pcm[i] = clamped.toInt().toShort()
                }
                splashEnergy = if (splash > 0.002f) splash else 0f
                chimeEnergy = if (chime > 0.002f) chime else 0f
                if (lfoPhase > 2.0 * PI) lfoPhase -= 2.0 * PI
                if (chimePhase1 > 2.0 * PI) chimePhase1 -= 2.0 * PI
                if (chimePhase2 > 2.0 * PI) chimePhase2 -= 2.0 * PI

                val written = track.write(pcm, 0, pcm.size)
                if (written < 0) break
            }
        } catch (e: Exception) {
            Log.w(TAG, "Audio loop stopped", e)
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    companion object {
        private const val TAG = "RowingAudioEngine"
    }
}
