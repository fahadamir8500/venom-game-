package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

class SoundEngine {
    private val sampleRate = 44100
    private val twoPi = 2.0 * PI

    @Volatile var musicVolume: Float = 0.65f
    @Volatile var sfxVolume: Float = 0.85f
    @Volatile private var isPaused: Boolean = false
    @Volatile private var isReleased: Boolean = false
    @Volatile private var musicEnabled: Boolean = false
    @Volatile private var isMatchIntensity: Boolean = false
    @Volatile private var isBoostThrusterActive: Boolean = false

    private val mixerLock = Any()
    private var mixerThread: Thread? = null
    @Volatile private var audioTrack: AudioTrack? = null

    private val activeVoices = ArrayList<SynthVoice>(28)
    private val voicesScratch = ArrayList<SynthVoice>(28)
    private val voiceLock = Any()

    // Ascending 8-note combo when eating fruits quickly
    private var lastEatMs = 0L
    private var eatComboIdx = 0
    private val eatComboNotes = doubleArrayOf(523.25, 587.33, 659.25, 783.99, 880.00, 987.77, 1046.50, 1174.66)

    private class SynthVoice(
        startDelaySamples: Int,
        val durationSamples: Int,
        val freqStart: Double,
        val freqEnd: Double,
        val gain: Double,
        val style: Int, // 0=pop, 1=bell chime, 2=boost whoosh, 3=UI tap, 4=warm chord/bass, 5=collision rumble
        val pan: Double = 0.0, // -1.0 (left) .. +1.0 (right)
    ) {
        var age: Int = -startDelaySamples
        var phase1: Double = 0.0
        var phase2: Double = 0.0
        var phase3: Double = 0.0
        var lpState: Double = 0.0
    }

    fun startMusic() {
        if (isReleased) return
        musicEnabled = true
        ensureMixerStarted()
    }

    fun setMatchIntensity(inMatch: Boolean) {
        isMatchIntensity = inMatch
        if (!inMatch) {
            isBoostThrusterActive = false
        }
    }

    fun setBoostActive(active: Boolean) {
        isBoostThrusterActive = active
    }

    // Start a dedicated high-priority audio thread so playback never crackles or stutters
    private fun ensureMixerStarted() {
        if (isReleased) return
        synchronized(mixerLock) {
            if (isReleased || mixerThread?.isAlive == true) return
            val thread = Thread({
                runCatching {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                }
                runAudioMixerLoop()
            }, "VenomAudioMixer").apply {
                isDaemon = true
            }
            mixerThread = thread
            thread.start()
        }
    }

    private fun runAudioMixerLoop() {
        var track: AudioTrack? = null
        try {
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return

            // Use a comfortable buffer (at least 16 KB) to avoid hardware underruns on busy phones
            val bufferBytes = max(minBuf * 2, 16384)
            track = buildAudioTrack(bufferBytes, AudioTrack.MODE_STREAM) ?: return
            audioTrack = track
            track.play()
            var isTrackPaused = false

            val chunkFrames = 512
            val pcm = ShortArray(chunkFrames * 2)

            // Smooth 108 BPM progression: Am9 -> Fmaj7 -> Cmaj7 -> G6
            val samplesPerEighth = (sampleRate * 60.0 / 108.0 / 2.0).toInt()
            val chordRoots = doubleArrayOf(110.00, 87.31, 130.81, 98.00)
            val padChord1 = doubleArrayOf(220.00, 174.61, 261.63, 196.00)
            val padChord2 = doubleArrayOf(261.63, 220.00, 329.63, 246.94)
            val padChord3 = doubleArrayOf(392.00, 329.63, 493.88, 329.63)
            val padChord4 = doubleArrayOf(493.88, 440.00, 587.33, 440.00)
            val arpNotes = arrayOf(
                doubleArrayOf(440.00, 523.25, 659.25, 783.99, 659.25, 523.25, 493.88, 523.25),
                doubleArrayOf(349.23, 440.00, 523.25, 659.25, 523.25, 440.00, 392.00, 440.00),
                doubleArrayOf(523.25, 659.25, 783.99, 987.77, 783.99, 659.25, 587.33, 659.25),
                doubleArrayOf(392.00, 493.88, 587.33, 739.99, 587.33, 493.88, 440.00, 493.88),
            )

            var sampleCounter = 0L
            var bassPhase = 0.0
            var bassSubPhase = 0.0
            var kickPhase = 0.0
            var padPhase1L = 0.0
            var padPhase1R = 0.0
            var padPhase2L = 0.0
            var padPhase2R = 0.0
            var padPhase3 = 0.0
            var padPhase4 = 0.0
            var arpPhase = 0.0
            var arpPhase2 = 0.0
            var boostTurbinePhase = 0.0
            var boostTurbinePhase2 = 0.0

            var curBassFreq = chordRoots[0]
            var curPad1 = padChord1[0]
            var curPad2 = padChord2[0]
            var curPad3 = padChord3[0]
            var curPad4 = padChord4[0]
            var curArpFreq = arpNotes[0][0]
            var smoothMusicVol = 0.0
            var smoothMatchBlend = 0.0
            var smoothBoostEnv = 0.0
            var smoothBassEnv = 0.0
            var smoothArpEnv = 0.0

            // Multi-stage noise filters for warm, non-harsh sound on phone speakers
            var noiseSeed = 0x517CC1B7
            var boostLp1L = 0.0
            var boostLp2L = 0.0
            var boostLp1R = 0.0
            var boostLp2R = 0.0
            var hatLp1 = 0.0
            var hatLp2 = 0.0

            // Master DC-blocker and gentle high-end warmth filter state
            var dcPrevInL = 0.0
            var dcPrevOutL = 0.0
            var dcPrevInR = 0.0
            var dcPrevOutR = 0.0
            var masterLpL = 0.0
            var masterLpR = 0.0

            val attackSamples = sampleRate * 0.008
            val releaseSamples = sampleRate * 0.012
            var idleChunks = 0

            while (!isReleased && !Thread.currentThread().isInterrupted) {
                val targetMusicVol = if (musicEnabled && !isPaused) musicVolume.toDouble() * 0.28 else 0.0
                val sfxMaster = if (!isPaused) sfxVolume.toDouble() else 0.0
                val targetMatchBlend = if (isMatchIntensity && !isPaused) 1.0 else 0.0
                val targetBoost = if (isBoostThrusterActive && !isPaused && sfxMaster > 0.01) 1.0 else 0.0

                voicesScratch.clear()
                synchronized(voiceLock) {
                    for (idx in activeVoices.indices) {
                        voicesScratch.add(activeVoices[idx])
                    }
                }

                val isSilent = targetMusicVol <= 0.0005 &&
                    smoothMusicVol <= 0.0005 &&
                    targetBoost <= 0.001 &&
                    smoothBoostEnv <= 0.001 &&
                    voicesScratch.isEmpty()

                if (isSilent) {
                    idleChunks++
                    if (idleChunks < 4) {
                        pcm.fill(0)
                        track.write(pcm, 0, pcm.size)
                    } else {
                        // Pause and flush track cleanly so Android never logs buffer underruns while idle
                        if (!isTrackPaused) {
                            runCatching {
                                track.pause()
                                track.flush()
                            }
                            isTrackPaused = true
                        }
                        Thread.sleep(24L)
                    }
                    continue
                }

                if (isTrackPaused) {
                    runCatching { track.play() }
                    isTrackPaused = false
                }
                idleChunks = 0

                // Scale overlapping SFX voices gently so multi-chimes never clip
                var activePlayingCount = 0
                for (vIdx in 0 until voicesScratch.size) {
                    val v = voicesScratch[vIdx]
                    if (v.age + chunkFrames > 0 && v.age < v.durationSamples) {
                        activePlayingCount++
                    }
                }
                val sfxPolyScale = if (activePlayingCount > 2) {
                    1.0 / sqrt(activePlayingCount * 0.55)
                } else {
                    1.0
                }

                for (i in 0 until chunkFrames) {
                    smoothMusicVol += (targetMusicVol - smoothMusicVol) * 0.0009
                    smoothMatchBlend += (targetMatchBlend - smoothMatchBlend) * 0.0004
                    smoothBoostEnv += (targetBoost - smoothBoostEnv) * 0.0032

                    // Fast white noise source (-1..+1)
                    noiseSeed = noiseSeed xor (noiseSeed shl 13)
                    noiseSeed = noiseSeed xor (noiseSeed ushr 17)
                    noiseSeed = noiseSeed xor (noiseSeed shl 5)
                    val whiteL = (noiseSeed and 0xFFFF) / 32768.0 - 1.0
                    val whiteR = ((noiseSeed ushr 16) and 0xFFFF) / 32768.0 - 1.0

                    // 1. Clean stereo background music with click-free envelopes
                    var musicL = 0.0
                    var musicR = 0.0
                    if (smoothMusicVol > 0.0005) {
                        val eighthStep = (sampleCounter / samplesPerEighth).toInt()
                        val barIdx = (eighthStep / 8) % 4
                        val stepInBar = eighthStep % 8
                        val stepSample = (sampleCounter % samplesPerEighth).toInt()
                        val stepFrac = stepSample.toDouble() / samplesPerEighth

                        curBassFreq += (chordRoots[barIdx] - curBassFreq) * 0.0025
                        curPad1 += (padChord1[barIdx] - curPad1) * 0.0012
                        curPad2 += (padChord2[barIdx] - curPad2) * 0.0012
                        curPad3 += (padChord3[barIdx] - curPad3) * 0.0012
                        curPad4 += (padChord4[barIdx] - curPad4) * 0.0012
                        curArpFreq += (arpNotes[barIdx][stepInBar] - curArpFreq) * 0.015

                        bassPhase = (bassPhase + twoPi * curBassFreq / sampleRate) % twoPi
                        bassSubPhase = (bassSubPhase + twoPi * (curBassFreq * 0.5) / sampleRate) % twoPi

                        // Gentle stereo chorused synth pads (wide without phase cancellation)
                        padPhase1L = (padPhase1L + twoPi * (curPad1 * 0.9985) / sampleRate) % twoPi
                        padPhase1R = (padPhase1R + twoPi * (curPad1 * 1.0015) / sampleRate) % twoPi
                        padPhase2L = (padPhase2L + twoPi * (curPad2 * 1.0012) / sampleRate) % twoPi
                        padPhase2R = (padPhase2R + twoPi * (curPad2 * 0.9988) / sampleRate) % twoPi
                        padPhase3 = (padPhase3 + twoPi * curPad3 / sampleRate) % twoPi
                        padPhase4 = (padPhase4 + twoPi * curPad4 / sampleRate) % twoPi

                        arpPhase = (arpPhase + twoPi * curArpFreq / sampleRate) % twoPi
                        arpPhase2 = (arpPhase2 + twoPi * (curArpFreq * 2.0) / sampleRate) % twoPi

                        // Smooth fade-in and fade-out inside each note step so boundaries never pop
                        val noteAttack = (stepSample / attackSamples).coerceIn(0.0, 1.0)
                        val noteRelease = ((samplesPerEighth - stepSample) / releaseSamples).coerceIn(0.0, 1.0)
                        val beatWeight = if (stepInBar % 2 == 0) 1.0 else (0.40 + 0.30 * smoothMatchBlend)

                        val rawBassEnv = noteAttack * noteRelease * exp(-stepFrac * (2.6 + smoothMatchBlend * 0.6)) * beatWeight
                        smoothBassEnv += (rawBassEnv - smoothBassEnv) * 0.035
                        val bass = (sin(bassPhase) * 0.65 + sin(bassSubPhase) * 0.35) * smoothBassEnv * 0.44

                        val padC = sin(padPhase3) * 0.24 + sin(padPhase4) * 0.13 * (0.5 + 0.5 * smoothMatchBlend)
                        val padL = (sin(padPhase1L) * 0.38 + sin(padPhase2L) * 0.30 + padC) * 0.34
                        val padR = (sin(padPhase1R) * 0.38 + sin(padPhase2R) * 0.30 + padC) * 0.34

                        val rawArpEnv = noteAttack * noteRelease * exp(-stepFrac * 4.2) *
                            (if (stepInBar % 2 == 1 || stepInBar == 0) 0.24 else 0.14) *
                            (0.85 + 0.30 * smoothMatchBlend)
                        smoothArpEnv += (rawArpEnv - smoothArpEnv) * 0.045
                        val arpSig = (sin(arpPhase) * 0.84 + sin(arpPhase2) * 0.16) * smoothArpEnv
                        val arpPan = if (stepInBar % 2 == 0) -0.28 else 0.28
                        val arpL = arpSig * (1.0 - arpPan) * 0.62
                        val arpR = arpSig * (1.0 + arpPan) * 0.62

                        // Soft warm match rhythm (gentle kick + smoothed soft shaker tick)
                        var perc = 0.0
                        if (smoothMatchBlend > 0.02) {
                            if (stepInBar == 0 || stepInBar == 4) {
                                val kickFreq = 50.0 + 65.0 * exp(-stepFrac * 20.0)
                                kickPhase = (kickPhase + twoPi * kickFreq / sampleRate) % twoPi
                                val kickEnv = noteAttack * noteRelease * exp(-stepFrac * 9.0)
                                perc += sin(kickPhase) * kickEnv * 0.30 * smoothMatchBlend
                            }
                            if (stepInBar % 2 == 1) {
                                hatLp1 += (whiteL - hatLp1) * 0.35
                                hatLp2 += (hatLp1 - hatLp2) * 0.08
                                val softShaker = hatLp1 - hatLp2
                                val hatEnv = (stepSample / (sampleRate * 0.003)).coerceIn(0.0, 1.0) * exp(-stepFrac * 22.0)
                                perc += softShaker * hatEnv * 0.045 * smoothMatchBlend
                            }
                        }

                        musicL = (bass + padL + arpL + perc) * smoothMusicVol
                        musicR = (bass + padR + arpR + perc) * smoothMusicVol
                    }

                    // 2. Smooth stereo boost thruster (2-stage warm lowpass, no anti-phase cancellation)
                    var boostSfxL = 0.0
                    var boostSfxR = 0.0
                    if (smoothBoostEnv > 0.002 && sfxMaster > 0.005) {
                        boostTurbinePhase = (boostTurbinePhase + twoPi * (135.0 + smoothBoostEnv * 48.0) / sampleRate) % twoPi
                        boostTurbinePhase2 = (boostTurbinePhase2 + twoPi * (270.0 + smoothBoostEnv * 85.0) / sampleRate) % twoPi

                        boostLp1L += (whiteL - boostLp1L) * 0.09
                        boostLp2L += (boostLp1L - boostLp2L) * 0.09
                        boostLp1R += (whiteR - boostLp1R) * 0.09
                        boostLp2R += (boostLp1R - boostLp2R) * 0.09

                        val hum = sin(boostTurbinePhase) * 0.38 + sin(boostTurbinePhase2) * 0.14
                        val boostGain = smoothBoostEnv * 0.13 * sfxMaster
                        boostSfxL = (hum + boostLp2L * 0.42) * boostGain
                        boostSfxR = (hum + boostLp2R * 0.42) * boostGain
                    }

                    // 3. Clean polyphonic stereo SFX voices
                    var sfxL = boostSfxL
                    var sfxR = boostSfxR
                    if (sfxMaster > 0.005 && voicesScratch.isNotEmpty()) {
                        for (vIdx in 0 until voicesScratch.size) {
                            val v = voicesScratch[vIdx]
                            val age = v.age
                            v.age = age + 1
                            if (age < 0 || age >= v.durationSamples) continue

                            val p = age.toDouble() / v.durationSamples
                            val freq = v.freqStart + (v.freqEnd - v.freqStart) * p
                            val fadeInSamples = when (v.style) {
                                3 -> sampleRate * 0.0035
                                2, 5 -> sampleRate * 0.012
                                else -> sampleRate * 0.005
                            }
                            val fadeOutSamples = sampleRate * 0.016
                            val attack = (age.toDouble() / fadeInSamples).coerceIn(0.0, 1.0)
                            val release = ((v.durationSamples - age).toDouble() / fadeOutSamples).coerceIn(0.0, 1.0)

                            v.phase1 = (v.phase1 + twoPi * freq / sampleRate) % twoPi
                            val raw = when (v.style) {
                                0 -> { // Clean marimba pop
                                    v.phase2 = (v.phase2 + twoPi * (freq * 2.0) / sampleRate) % twoPi
                                    val env = attack * release * exp(-p * 3.8)
                                    (sin(v.phase1) * 0.84 + sin(v.phase2) * 0.16) * env
                                }
                                1 -> { // Crystal bell chime
                                    v.phase2 = (v.phase2 + twoPi * (freq * 2.0) / sampleRate) % twoPi
                                    v.phase3 = (v.phase3 + twoPi * (freq * 3.0) / sampleRate) % twoPi
                                    val env = attack * release * exp(-p * 4.2)
                                    (sin(v.phase1) * 0.68 + sin(v.phase2) * 0.24 + sin(v.phase3) * 0.08) * env
                                }
                                2 -> { // Smooth boost ignition whoosh
                                    v.phase2 = (v.phase2 + twoPi * (freq * 1.5) / sampleRate) % twoPi
                                    v.lpState += (whiteL - v.lpState) * 0.075
                                    val env = attack * release * sin(PI * p)
                                    (sin(v.phase1) * 0.48 + sin(v.phase2) * 0.20 + v.lpState * 0.32) * env
                                }
                                3 -> { // Soft clean UI wood/glass tap
                                    v.phase2 = (v.phase2 + twoPi * (freq * 2.0) / sampleRate) % twoPi
                                    val env = attack * release * exp(-p * 5.0)
                                    (sin(v.phase1) * 0.86 + sin(v.phase2) * 0.14) * env
                                }
                                5 -> { // Warm deep collision thump (heavily smoothed noise)
                                    v.lpState += (whiteL - v.lpState) * 0.048
                                    val env = attack * release * exp(-p * 3.2)
                                    (v.lpState * 0.54 + sin(v.phase1) * 0.46) * env
                                }
                                else -> { // Rich warm chord / sub impact
                                    v.phase2 = (v.phase2 + twoPi * (freq * 1.498) / sampleRate) % twoPi
                                    v.phase3 = (v.phase3 + twoPi * (freq * 0.5) / sampleRate) % twoPi
                                    val env = attack * release * exp(-p * 2.6)
                                    (sin(v.phase1) * 0.54 + sin(v.phase2) * 0.22 + sin(v.phase3) * 0.24) * env
                                }
                            } * v.gain * sfxMaster * sfxPolyScale

                            val gainL = ((1.0 - v.pan) * 0.5).coerceIn(0.18, 1.0)
                            val gainR = ((1.0 + v.pan) * 0.5).coerceIn(0.18, 1.0)
                            sfxL += raw * gainL * 1.15
                            sfxR += raw * gainR * 1.15
                        }
                    }

                    // 4. Clean DC blocker + gentle speaker warmth filter + transparent soft-knee peak limiter
                    val mixL = musicL + sfxL
                    val mixR = musicR + sfxR

                    val dcL = mixL - dcPrevInL + 0.996 * dcPrevOutL
                    dcPrevInL = mixL
                    dcPrevOutL = dcL

                    val dcR = mixR - dcPrevInR + 0.996 * dcPrevOutR
                    dcPrevInR = mixR
                    dcPrevOutR = dcR

                    masterLpL += (dcL - masterLpL) * 0.72
                    masterLpR += (dcR - masterLpR) * 0.72

                    val outL = softLimitSample(masterLpL)
                    val outR = softLimitSample(masterLpR)

                    pcm[i * 2] = (outL * Short.MAX_VALUE).toInt().toShort()
                    pcm[i * 2 + 1] = (outR * Short.MAX_VALUE).toInt().toShort()
                    sampleCounter++
                }

                synchronized(voiceLock) {
                    for (idx in activeVoices.size - 1 downTo 0) {
                        if (activeVoices[idx].age >= activeVoices[idx].durationSamples) {
                            activeVoices.removeAt(idx)
                        }
                    }
                }

                track.write(pcm, 0, pcm.size)
            }
        } catch (_: Throwable) {
        } finally {
            runCatching {
                track?.pause()
                track?.flush()
                track?.release()
            }
            audioTrack = null
        }
    }

    // Keeps normal audio 100% distortion-free below 0.80, and softly compresses peaks above 0.80
    private fun softLimitSample(x: Double): Double {
        val ax = abs(x)
        if (ax <= 0.80) return x
        val excess = ax - 0.80
        val compressed = 0.80 + (0.16 * excess) / (0.16 + excess)
        return sign(x) * compressed.coerceAtMost(0.96)
    }

    fun setPaused(paused: Boolean) {
        isPaused = paused
        if (paused) {
            isBoostThrusterActive = false
        }
    }

    fun playEatFood(isRare: Boolean = false) {
        if (isReleased || sfxVolume <= 0.01f) return
        if (isRare) {
            enqueueVoices(
                SynthVoice(0, ms(140), 587.33, 587.33, 0.24, style = 1, pan = -0.32),
                SynthVoice(ms(42), ms(150), 783.99, 783.99, 0.24, style = 1, pan = 0.24),
                SynthVoice(ms(85), ms(220), 1046.50, 1052.0, 0.25, style = 1, pan = -0.14),
                SynthVoice(ms(130), ms(300), 1318.51, 1324.0, 0.22, style = 1, pan = 0.32),
            )
        } else {
            val now = System.currentTimeMillis()
            if (now - lastEatMs < 1150L) {
                eatComboIdx = (eatComboIdx + 1) % eatComboNotes.size
            } else {
                eatComboIdx = 0
            }
            lastEatMs = now
            val baseFreq = eatComboNotes[eatComboIdx]
            val pan = if (eatComboIdx % 2 == 0) -0.16 else 0.16
            enqueueVoices(
                SynthVoice(0, ms(95), baseFreq * 0.88, baseFreq * 1.15, 0.24, style = 0, pan = pan),
            )
        }
    }

    fun playCoinPickup() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(110), 987.77, 987.77, 0.24, style = 1, pan = -0.22),
            SynthVoice(ms(45), ms(240), 1318.51, 1326.0, 0.25, style = 1, pan = 0.22),
        )
    }

    // Happy shimmering chime when claiming the Daily Reward
    fun playDailyReward() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(160), 523.25, 523.25, 0.24, style = 1, pan = -0.28),
            SynthVoice(ms(65), ms(170), 659.25, 659.25, 0.24, style = 1, pan = 0.28),
            SynthVoice(ms(130), ms(210), 783.99, 783.99, 0.25, style = 1, pan = -0.15),
            SynthVoice(ms(195), ms(420), 1046.50, 1050.0, 0.28, style = 1, pan = 0.15),
            SynthVoice(ms(195), ms(420), 523.25, 523.25, 0.20, style = 4, pan = 0.0),
        )
    }

    fun playBoostPulse() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(185), 135.0, 310.0, 0.20, style = 2, pan = 0.0),
        )
    }

    fun playMatchStart() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(130), 392.0, 392.0, 0.22, style = 4, pan = -0.2),
            SynthVoice(ms(70), ms(240), 523.25, 526.0, 0.24, style = 1, pan = 0.2),
        )
    }

    fun playElimination(isPlayer: Boolean) {
        if (isReleased || sfxVolume <= 0.01f) return
        if (isPlayer) {
            enqueueVoices(
                SynthVoice(0, ms(240), 170.0, 60.0, 0.30, style = 5, pan = 0.0),
                SynthVoice(0, ms(200), 293.66, 220.0, 0.25, style = 4, pan = -0.2),
                SynthVoice(ms(110), ms(280), 220.0, 146.83, 0.25, style = 4, pan = 0.2),
                SynthVoice(ms(220), ms(440), 146.83, 82.41, 0.28, style = 4, pan = 0.0),
            )
        } else {
            enqueueVoices(
                SynthVoice(0, ms(130), 210.0, 92.0, 0.22, style = 5, pan = 0.0),
                SynthVoice(0, ms(120), 523.25, 523.25, 0.22, style = 1, pan = -0.28),
                SynthVoice(ms(55), ms(130), 659.25, 659.25, 0.22, style = 1, pan = 0.28),
                SynthVoice(ms(110), ms(240), 783.99, 788.0, 0.24, style = 1, pan = 0.0),
            )
        }
    }

    fun playVictory() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(160), 523.25, 523.25, 0.24, style = 1, pan = -0.28),
            SynthVoice(ms(85), ms(170), 659.25, 659.25, 0.24, style = 1, pan = 0.28),
            SynthVoice(ms(170), ms(190), 783.99, 783.99, 0.25, style = 1, pan = -0.18),
            SynthVoice(ms(255), ms(480), 1046.50, 1048.0, 0.28, style = 1, pan = 0.18),
            SynthVoice(ms(255), ms(480), 523.25, 523.25, 0.20, style = 4, pan = 0.0),
        )
    }

    fun playButtonTap() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(36), 660.0, 500.0, 0.15, style = 3, pan = 0.0),
        )
    }

    private fun ms(millis: Int): Int = (sampleRate * millis / 1000).coerceAtLeast(64)

    private fun enqueueVoices(vararg voices: SynthVoice) {
        if (isReleased) return
        ensureMixerStarted()
        synchronized(voiceLock) {
            while (activeVoices.size + voices.size > 24 && activeVoices.isNotEmpty()) {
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
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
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
                    AudioFormat.CHANNEL_OUT_STEREO,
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
        isBoostThrusterActive = false
        synchronized(mixerLock) {
            mixerThread?.interrupt()
            mixerThread = null
        }
        synchronized(voiceLock) {
            activeVoices.clear()
        }
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null
    }
}
