package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

class SoundEngine {
    private val sampleRate = 44100
    private val twoPi = 2.0 * PI
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile var musicVolume: Float = 0.65f
    @Volatile var sfxVolume: Float = 0.85f
    @Volatile private var isPaused: Boolean = false
    @Volatile private var isReleased: Boolean = false
    @Volatile private var musicEnabled: Boolean = false

    private var mixerJob: Job? = null
    private var audioTrack: AudioTrack? = null

    private val activeVoices = ArrayList<SynthVoice>(24)
    private val voiceLock = Any()

    // Pentatonic combo state for melodic eating progression
    private var lastEatMs = 0L
    private var eatComboIdx = 0
    private val eatPentatonic = doubleArrayOf(523.25, 587.33, 659.25, 783.99, 880.00, 1046.50)

    private class SynthVoice(
        startDelaySamples: Int,
        val durationSamples: Int,
        val freqStart: Double,
        val freqEnd: Double,
        val gain: Double,
        val style: Int, // 0 = bubble/marimba, 1 = sparkle bell, 2 = boost whoosh, 3 = soft UI tap, 4 = rich chord/bass
    ) {
        var age: Int = -startDelaySamples
        var phase1: Double = 0.0
        var phase2: Double = 0.0
        var phase3: Double = 0.0
    }

    fun startMusic() {
        if (isReleased) return
        musicEnabled = true
        ensureMixerStarted()
    }

    private fun ensureMixerStarted() {
        if (isReleased || mixerJob?.isActive == true) return
        mixerJob = scope.launch {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val track = buildAudioTrack(minBuf, AudioTrack.MODE_STREAM) ?: return@launch
            audioTrack = track
            try {
                track.play()
                val chunkSamples = 512
                val pcm = ShortArray(chunkSamples)

                // Warm 96 BPM chill-arcade synth progression: Am7 -> Fmaj7 -> Cmaj7 -> G6
                val samplesPerEighth = (sampleRate * 60.0 / 96.0 / 2.0).toInt() // ~13781 samples
                val chordRoots = doubleArrayOf(110.00, 87.31, 130.81, 98.00)
                val padChord1 = doubleArrayOf(220.00, 174.61, 261.63, 196.00)
                val padChord2 = doubleArrayOf(261.63, 220.00, 329.63, 246.94)
                val padChord3 = doubleArrayOf(392.00, 329.63, 493.88, 329.63)
                val arpNotes = arrayOf(
                    doubleArrayOf(440.00, 523.25, 659.25, 783.99, 659.25, 523.25, 440.00, 523.25),
                    doubleArrayOf(349.23, 440.00, 523.25, 659.25, 523.25, 440.00, 349.23, 440.00),
                    doubleArrayOf(523.25, 659.25, 783.99, 987.77, 783.99, 659.25, 523.25, 659.25),
                    doubleArrayOf(392.00, 493.88, 587.33, 659.25, 587.33, 493.88, 392.00, 493.88),
                )

                var sampleCounter = 0L
                var bassPhase = 0.0
                var bassSubPhase = 0.0
                var padPhase1 = 0.0
                var padPhase2 = 0.0
                var padPhase3 = 0.0
                var arpPhase = 0.0
                var arpPhase2 = 0.0

                var curBassFreq = chordRoots[0]
                var curPad1 = padChord1[0]
                var curPad2 = padChord2[0]
                var curPad3 = padChord3[0]
                var curArpFreq = arpNotes[0][0]
                var smoothMusicVol = 0.0

                val attackSamples = (sampleRate * 0.006).toDouble() // 6ms anti-click attack

                while (isActive && !isReleased) {
                    val targetMusicVol = if (musicEnabled && !isPaused) musicVolume.toDouble() * 0.24 else 0.0
                    val sfxMaster = sfxVolume.toDouble()

                    // Snapshot active voices for this chunk under lock
                    val voicesCopy: ArrayList<SynthVoice>
                    synchronized(voiceLock) {
                        voicesCopy = ArrayList(activeVoices)
                    }

                    for (i in 0 until chunkSamples) {
                        smoothMusicVol += (targetMusicVol - smoothMusicVol) * 0.0008

                        // 1. Background music synthesis (continuous-phase oscillators)
                        var musicSample = 0.0
                        if (smoothMusicVol > 0.0005) {
                            val eighthStep = (sampleCounter / samplesPerEighth).toInt()
                            val barIdx = (eighthStep / 8) % 4
                            val stepInBar = eighthStep % 8
                            val stepSample = (sampleCounter % samplesPerEighth).toInt()
                            val stepFrac = stepSample.toDouble() / samplesPerEighth

                            // Smoothly slew frequencies to eliminate chord-switch clicks
                            curBassFreq += (chordRoots[barIdx] - curBassFreq) * 0.0025
                            curPad1 += (padChord1[barIdx] - curPad1) * 0.0012
                            curPad2 += (padChord2[barIdx] - curPad2) * 0.0012
                            curPad3 += (padChord3[barIdx] - curPad3) * 0.0012
                            curArpFreq += (arpNotes[barIdx][stepInBar] - curArpFreq) * 0.015

                            bassPhase = (bassPhase + twoPi * curBassFreq / sampleRate) % twoPi
                            bassSubPhase = (bassSubPhase + twoPi * (curBassFreq * 0.5) / sampleRate) % twoPi
                            padPhase1 = (padPhase1 + twoPi * curPad1 / sampleRate) % twoPi
                            padPhase2 = (padPhase2 + twoPi * curPad2 / sampleRate) % twoPi
                            padPhase3 = (padPhase3 + twoPi * curPad3 / sampleRate) % twoPi
                            arpPhase = (arpPhase + twoPi * curArpFreq / sampleRate) % twoPi
                            arpPhase2 = (arpPhase2 + twoPi * (curArpFreq * 2.0) / sampleRate) % twoPi

                            // Soft rhythmic groove: stronger pulse on beats 0, 2, 4, 6
                            val beatWeight = if (stepInBar % 2 == 0) 1.0 else 0.45
                            val pulseAttack = (stepSample / attackSamples).coerceIn(0.0, 1.0)
                            val bassEnv = pulseAttack * exp(-stepFrac * 2.9) * beatWeight

                            val bass = (sin(bassPhase) * 0.65 + sin(bassSubPhase) * 0.35) * bassEnv * 0.48
                            val pad = (sin(padPhase1) * 0.40 + sin(padPhase2) * 0.32 + sin(padPhase3) * 0.28) * 0.34

                            val arpAttack = (stepSample / (sampleRate * 0.008)).coerceIn(0.0, 1.0)
                            val arpEnv = arpAttack * exp(-stepFrac * 4.2) * (if (stepInBar % 2 == 1 || stepInBar == 0) 0.24 else 0.12)
                            val arp = (sin(arpPhase) * 0.80 + sin(arpPhase2) * 0.20) * arpEnv

                            musicSample = (bass + pad + arp) * smoothMusicVol
                        } else {
                            // Keep counter advancing calmly while silent
                        }

                        // 2. Polyphonic SFX synthesis
                        var sfxSample = 0.0
                        if (sfxMaster > 0.005 && voicesCopy.isNotEmpty()) {
                            for (vIdx in 0 until voicesCopy.size) {
                                val v = voicesCopy[vIdx]
                                val age = v.age
                                v.age = age + 1
                                if (age < 0 || age >= v.durationSamples) continue

                                val p = age.toDouble() / v.durationSamples
                                val freq = v.freqStart + (v.freqEnd - v.freqStart) * p
                                val fadeInSamples = when (v.style) {
                                    3 -> sampleRate * 0.003
                                    2 -> sampleRate * 0.015
                                    else -> sampleRate * 0.005
                                }
                                val fadeOutSamples = sampleRate * 0.014
                                val attack = (age.toDouble() / fadeInSamples).coerceIn(0.0, 1.0)
                                val release = ((v.durationSamples - age).toDouble() / fadeOutSamples).coerceIn(0.0, 1.0)

                                v.phase1 = (v.phase1 + twoPi * freq / sampleRate) % twoPi
                                val raw = when (v.style) {
                                    0 -> { // Juicy marimba / water bubble pop
                                        v.phase2 = (v.phase2 + twoPi * (freq * 2.0) / sampleRate) % twoPi
                                        val env = attack * release * exp(-p * 3.8)
                                        (sin(v.phase1) * 0.82 + sin(v.phase2) * 0.18) * env
                                    }
                                    1 -> { // Sparkling bell / coin chime
                                        v.phase2 = (v.phase2 + twoPi * (freq * 2.0) / sampleRate) % twoPi
                                        v.phase3 = (v.phase3 + twoPi * (freq * 3.0) / sampleRate) % twoPi
                                        val env = attack * release * exp(-p * 4.5)
                                        (sin(v.phase1) * 0.65 + sin(v.phase2) * 0.25 + sin(v.phase3) * 0.10) * env
                                    }
                                    2 -> { // Smooth boost pulse whoosh + shimmer
                                        v.phase2 = (v.phase2 + twoPi * (freq * 1.5) / sampleRate) % twoPi
                                        v.phase3 = (v.phase3 + twoPi * (freq * 2.5) / sampleRate) % twoPi
                                        val env = attack * release * sin(PI * p)
                                        (sin(v.phase1) * 0.55 + sin(v.phase2) * 0.30 + sin(v.phase3) * 0.15) * env
                                    }
                                    3 -> { // Clean woody UI tap
                                        val env = attack * release * exp(-p * 5.0)
                                        sin(v.phase1) * env
                                    }
                                    else -> { // Rich warm chord / elimination bass
                                        v.phase2 = (v.phase2 + twoPi * (freq * 1.498) / sampleRate) % twoPi
                                        v.phase3 = (v.phase3 + twoPi * (freq * 0.5) / sampleRate) % twoPi
                                        val env = attack * release * exp(-p * 2.6)
                                        (sin(v.phase1) * 0.55 + sin(v.phase2) * 0.22 + sin(v.phase3) * 0.23) * env
                                    }
                                }
                                sfxSample += raw * v.gain
                            }
                        }

                        // Soft-clipping master limiter prevents harsh digital clipping
                        val mixed = tanh((musicSample + sfxSample * sfxMaster) * 1.1)
                        pcm[i] = (mixed.coerceIn(-0.96, 0.96) * Short.MAX_VALUE).toInt().toShort()
                        sampleCounter++
                    }

                    // Prune finished voices cleanly
                    synchronized(voiceLock) {
                        activeVoices.removeAll { it.age >= it.durationSamples }
                    }

                    track.write(pcm, 0, chunkSamples)
                }
            } catch (_: Throwable) {
            } finally {
                runCatching {
                    track.pause()
                    track.flush()
                    track.release()
                }
                audioTrack = null
            }
        }
    }

    fun setPaused(paused: Boolean) {
        isPaused = paused
    }

    fun playEatFood(isRare: Boolean = false) {
        if (isReleased || sfxVolume <= 0.01f) return
        if (isRare) {
            enqueueVoices(
                SynthVoice(0, ms(140), 587.33, 587.33, 0.24, style = 1),
                SynthVoice(ms(45), ms(150), 783.99, 783.99, 0.24, style = 1),
                SynthVoice(ms(90), ms(220), 1046.50, 1054.0, 0.26, style = 1),
                SynthVoice(ms(135), ms(280), 1318.51, 1318.51, 0.22, style = 1),
            )
        } else {
            val now = System.currentTimeMillis()
            if (now - lastEatMs < 1100L) {
                eatComboIdx = (eatComboIdx + 1) % eatPentatonic.size
            } else {
                eatComboIdx = 0
            }
            lastEatMs = now
            val baseFreq = eatPentatonic[eatComboIdx]
            enqueueVoices(
                SynthVoice(0, ms(95), baseFreq * 0.88, baseFreq * 1.14, 0.24, style = 0),
            )
        }
    }

    fun playCoinPickup() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(110), 987.77, 987.77, 0.24, style = 1),
            SynthVoice(ms(48), ms(230), 1318.51, 1324.0, 0.26, style = 1),
        )
    }

    fun playBoostPulse() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(170), 165.0, 310.0, 0.16, style = 2),
        )
    }

    fun playElimination(isPlayer: Boolean) {
        if (isReleased || sfxVolume <= 0.01f) return
        if (isPlayer) {
            enqueueVoices(
                SynthVoice(0, ms(190), 293.66, 220.0, 0.28, style = 4),
                SynthVoice(ms(110), ms(260), 220.0, 146.83, 0.28, style = 4),
                SynthVoice(ms(220), ms(420), 146.83, 82.41, 0.30, style = 4),
            )
        } else {
            enqueueVoices(
                SynthVoice(0, ms(110), 523.25, 523.25, 0.22, style = 1),
                SynthVoice(ms(55), ms(120), 659.25, 659.25, 0.22, style = 1),
                SynthVoice(ms(110), ms(220), 783.99, 783.99, 0.24, style = 1),
            )
        }
    }

    fun playVictory() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(160), 523.25, 523.25, 0.24, style = 1),
            SynthVoice(ms(85), ms(170), 659.25, 659.25, 0.24, style = 1),
            SynthVoice(ms(170), ms(190), 783.99, 783.99, 0.26, style = 1),
            SynthVoice(ms(255), ms(460), 1046.50, 1046.50, 0.28, style = 1),
            SynthVoice(ms(255), ms(460), 523.25, 523.25, 0.20, style = 4),
        )
    }

    fun playButtonTap() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(28), 720.0, 520.0, 0.16, style = 3),
        )
    }

    private fun ms(millis: Int): Int = (sampleRate * millis / 1000).coerceAtLeast(64)

    private fun enqueueVoices(vararg voices: SynthVoice) {
        if (isReleased) return
        ensureMixerStarted()
        synchronized(voiceLock) {
            while (activeVoices.size + voices.size > 20 && activeVoices.isNotEmpty()) {
                activeVoices.removeAt(0)
            }
            for (v in voices) {
                activeVoices.add(v)
            }
        }
    }

    private fun buildAudioTrack(bufferBytes: Int, mode: Int): AudioTrack? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(mode)
                    .build()
            } else {
                @Suppress("DEPRECATION")
                AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes,
                    mode
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun release() {
        isReleased = true
        musicEnabled = false
        mixerJob?.cancel()
        synchronized(voiceLock) {
            activeVoices.clear()
        }
        runCatching {
            audioTrack?.pause()
            audioTrack?.release()
        }
        audioTrack = null
    }
}
