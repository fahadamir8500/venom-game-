package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import com.example.model.SkillType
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
    @Volatile private var targetBossWarning: Float = 0f

    private val mixerLock = Any()
    private var mixerThread: Thread? = null
    @Volatile private var audioTrack: AudioTrack? = null

    private val activeVoices = ArrayList<SynthVoice>(36)
    private val voicesScratch = ArrayList<SynthVoice>(36)
    private val voiceLock = Any()

    // Ascending 8-note combo when eating fruits quickly
    private var lastEatMs = 0L
    private var eatComboIdx = 0
    private val eatComboNotes = doubleArrayOf(523.25, 587.33, 659.25, 783.99, 880.00, 987.77, 1046.50, 1174.66)

    // Cooldown debounce timestamps so clustered pickups never clip or overload the mixer
    @Volatile private var lastEatTriggerMs = 0L
    @Volatile private var lastRareTriggerMs = 0L
    @Volatile private var lastCoinTriggerMs = 0L
    @Volatile private var lastTapTriggerMs = 0L
    @Volatile private var lastElimTriggerMs = 0L
    @Volatile private var lastBossIntroMs = 0L
    @Volatile private var lastSkillPickupMs = 0L
    @Volatile private var lastSkillActivateMs = 0L
    @Volatile private var lastBoostPulseMs = 0L

    private class SynthVoice(
        startDelaySamples: Int,
        val durationSamples: Int,
        val freqStart: Double,
        val freqEnd: Double,
        val gain: Double,
        val style: Int, // 0=pop, 1=bell chime, 2=boost whoosh, 3=UI tap, 4=warm chord/bass, 5=collision rumble
        val pan: Double = 0.0, // -1.0 (left) .. +1.0 (right)
        val priority: Int = 1, // 0=pickup/tap, 1=skill/boost, 2=elim/boss/victory
        seedHint: Int = 0x2F6E2B1,
    ) {
        var age: Int = -startDelaySamples
        var phase1: Double = 0.0
        var phase2: Double = 0.0
        var phase3: Double = 0.0
        var lpState: Double = 0.0
        var noiseSeed: Int = if (seedHint == 0) 0x517CC1B7 else seedHint
        // Written by game thread, read by audio thread (no torn writes)
        @Volatile var evictRequested: Boolean = false
        // Owned strictly by the audio thread
        var evictFadeTotal: Int = 0
        var evictFadeElapsed: Int = 0
        var doneOnAudioThread: Boolean = false

        fun isFinished(): Boolean =
            doneOnAudioThread || age >= durationSamples || (evictFadeTotal > 0 && evictFadeElapsed >= evictFadeTotal)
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
            targetBossWarning = 0f
        }
    }

    fun setBoostActive(active: Boolean) {
        isBoostThrusterActive = active && !isPaused && !isReleased
    }

    /**
     * Smoothly adjusts the eerie Boss proximity warning sound (0 = silent, 1 = very close).
     */
    fun setBossWarningIntensity(intensity: Float) {
        targetBossWarning = if (isPaused || isReleased || !isMatchIntensity) {
            0f
        } else {
            intensity.coerceIn(0f, 1f)
        }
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

            // Comfortable stereo buffer (>= 24 KB) prevents hardware underruns on busy frames
            val bufferBytes = max(minBuf * 3, 24576)
            var activeTrack: AudioTrack = buildAudioTrack(bufferBytes, AudioTrack.MODE_STREAM) ?: return
            track = activeTrack
            audioTrack = activeTrack
            activeTrack.play()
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
            var smoothBossWarn = 0.0
            var smoothPolyScale = 1.0
            var bossDronePhaseA = 0.0
            var bossDronePhaseB = 0.0
            var bossDronePhaseC = 0.0
            var bossPulsePhase = 0.0
            var bossHeartPhase = 0.0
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
            val releaseSamples = sampleRate * 0.014
            val evictFadeSamples = ms(12)
            var idleChunks = 0

            while (!isReleased && !Thread.currentThread().isInterrupted) {
                val targetMusicVol = if (musicEnabled && !isPaused) musicVolume.toDouble() * 0.16 else 0.0
                val sfxMaster = if (!isPaused) sfxVolume.toDouble() else 0.0
                val targetMatchBlend = if (isMatchIntensity && !isPaused) 1.0 else 0.0
                val targetBoost = if (isBoostThrusterActive && !isPaused && sfxMaster > 0.01) 1.0 else 0.0
                val targetWarn = if (!isPaused && sfxMaster > 0.01 && isMatchIntensity) targetBossWarning.toDouble() else 0.0

                voicesScratch.clear()
                synchronized(voiceLock) {
                    for (idx in activeVoices.indices) {
                        voicesScratch.add(activeVoices[idx])
                    }
                }

                val isSilent = targetMusicVol <= 0.0004 &&
                    smoothMusicVol <= 0.0004 &&
                    targetBoost <= 0.001 &&
                    smoothBoostEnv <= 0.001 &&
                    targetWarn <= 0.002 &&
                    smoothBossWarn <= 0.002 &&
                    voicesScratch.isEmpty()

                if (isSilent) {
                    idleChunks++
                    // Wait ~520ms (45 chunks) of true silence before pausing hardware so quick UI taps never click
                    if (idleChunks < 45) {
                        pcm.fill(0)
                        val written = runCatching { activeTrack.write(pcm, 0, pcm.size) }.getOrDefault(-1)
                        if (written < 0) {
                            activeTrack = recreateAudioTrack(activeTrack, bufferBytes) ?: return
                            track = activeTrack
                            isTrackPaused = false
                        }
                    } else {
                        if (!isTrackPaused) {
                            runCatching {
                                activeTrack.pause()
                                activeTrack.flush()
                            }
                            dcPrevInL = 0.0
                            dcPrevOutL = 0.0
                            dcPrevInR = 0.0
                            dcPrevOutR = 0.0
                            masterLpL = 0.0
                            masterLpR = 0.0
                            isTrackPaused = true
                        }
                        Thread.sleep(24L)
                    }
                    continue
                }

                if (isTrackPaused) {
                    runCatching { activeTrack.play() }
                    isTrackPaused = false
                }
                idleChunks = 0

                // Scale overlapping SFX voices smoothly so chords never distort or saturate
                var activePlayingCount = 0
                for (vIdx in 0 until voicesScratch.size) {
                    val v = voicesScratch[vIdx]
                    if (v.age + chunkFrames > 0 && !v.isFinished()) {
                        activePlayingCount++
                    }
                }
                val targetPolyScale = if (activePlayingCount > 1) {
                    (1.0 / sqrt(activePlayingCount.toDouble())).coerceAtLeast(0.32)
                } else {
                    1.0
                }

                for (i in 0 until chunkFrames) {
                    smoothMusicVol += (targetMusicVol - smoothMusicVol) * 0.0009
                    smoothMatchBlend += (targetMatchBlend - smoothMatchBlend) * 0.0004
                    smoothBoostEnv += (targetBoost - smoothBoostEnv) * 0.0030
                    smoothBossWarn += (targetWarn - smoothBossWarn) * 0.00035
                    // Smooth per-sample polyphony scaling prevents zipper/click jumps on rapid deaths
                    smoothPolyScale += (targetPolyScale - smoothPolyScale) * 0.0022

                    // Fast xorshift white noise source (-1..+1)
                    noiseSeed = noiseSeed xor (noiseSeed shl 13)
                    noiseSeed = noiseSeed xor (noiseSeed ushr 17)
                    noiseSeed = noiseSeed xor (noiseSeed shl 5)
                    val whiteL = (noiseSeed and 0xFFFF) / 32768.0 - 1.0
                    val whiteR = ((noiseSeed ushr 16) and 0xFFFF) / 32768.0 - 1.0

                    // 1. Clean stereo background music with click-free envelopes
                    var musicL = 0.0
                    var musicR = 0.0
                    if (smoothMusicVol > 0.0004) {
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

                        val noteAttack = (stepSample / attackSamples).coerceIn(0.0, 1.0)
                        val noteRelease = ((samplesPerEighth - stepSample) / releaseSamples).coerceIn(0.0, 1.0)
                        val beatWeight = if (stepInBar % 2 == 0) 1.0 else (0.40 + 0.30 * smoothMatchBlend)

                        val rawBassEnv = noteAttack * noteRelease * exp(-stepFrac * (2.6 + smoothMatchBlend * 0.6)) * beatWeight
                        smoothBassEnv += (rawBassEnv - smoothBassEnv) * 0.035
                        val bass = (sin(bassPhase) * 0.65 + sin(bassSubPhase) * 0.35) * smoothBassEnv * 0.42

                        val padC = sin(padPhase3) * 0.24 + sin(padPhase4) * 0.13 * (0.5 + 0.5 * smoothMatchBlend)
                        val padL = (sin(padPhase1L) * 0.38 + sin(padPhase2L) * 0.30 + padC) * 0.32
                        val padR = (sin(padPhase1R) * 0.38 + sin(padPhase2R) * 0.30 + padC) * 0.32

                        val rawArpEnv = noteAttack * noteRelease * exp(-stepFrac * 4.2) *
                            (if (stepInBar % 2 == 1 || stepInBar == 0) 0.22 else 0.12) *
                            (0.85 + 0.28 * smoothMatchBlend)
                        smoothArpEnv += (rawArpEnv - smoothArpEnv) * 0.045
                        val arpSig = (sin(arpPhase) * 0.86 + sin(arpPhase2) * 0.14) * smoothArpEnv
                        val arpPan = if (stepInBar % 2 == 0) -0.26 else 0.26
                        val arpL = arpSig * (1.0 - arpPan) * 0.58
                        val arpR = arpSig * (1.0 + arpPan) * 0.58

                        var perc = 0.0
                        if (smoothMatchBlend > 0.02) {
                            if (stepInBar == 0 || stepInBar == 4) {
                                val kickFreq = 50.0 + 62.0 * exp(-stepFrac * 20.0)
                                kickPhase = (kickPhase + twoPi * kickFreq / sampleRate) % twoPi
                                val kickEnv = noteAttack * noteRelease * exp(-stepFrac * 9.0)
                                perc += sin(kickPhase) * kickEnv * 0.26 * smoothMatchBlend
                            }
                            if (stepInBar % 2 == 1) {
                                hatLp1 += (whiteL - hatLp1) * 0.32
                                hatLp2 += (hatLp1 - hatLp2) * 0.08
                                val softShaker = hatLp1 - hatLp2
                                val hatEnv = (stepSample / (sampleRate * 0.004)).coerceIn(0.0, 1.0) * exp(-stepFrac * 22.0)
                                perc += softShaker * hatEnv * 0.04 * smoothMatchBlend
                            }
                        }

                        musicL = (bass + padL + arpL + perc) * smoothMusicVol
                        musicR = (bass + padR + arpR + perc) * smoothMusicVol
                    }

                    // 2. Smooth stereo boost thruster (warm 2-pole filtered jet air + turbine)
                    var boostSfxL = 0.0
                    var boostSfxR = 0.0
                    if (smoothBoostEnv > 0.002 && sfxMaster > 0.005) {
                        boostTurbinePhase = (boostTurbinePhase + twoPi * (128.0 + smoothBoostEnv * 44.0) / sampleRate) % twoPi
                        boostTurbinePhase2 = (boostTurbinePhase2 + twoPi * (256.0 + smoothBoostEnv * 78.0) / sampleRate) % twoPi

                        boostLp1L += (whiteL - boostLp1L) * 0.08
                        boostLp2L += (boostLp1L - boostLp2L) * 0.08
                        boostLp1R += (whiteR - boostLp1R) * 0.08
                        boostLp2R += (boostLp1R - boostLp2R) * 0.08

                        val hum = sin(boostTurbinePhase) * 0.34 + sin(boostTurbinePhase2) * 0.12
                        val boostGain = smoothBoostEnv * 0.10 * sfxMaster
                        boostSfxL = (hum + boostLp2L * 0.38) * boostGain
                        boostSfxR = (hum + boostLp2R * 0.38) * boostGain
                    }

                    // 2b. Scary pulsing boss proximity drone + ominous heartbeat thump
                    var bossSfxL = 0.0
                    var bossSfxR = 0.0
                    if (smoothBossWarn > 0.004 && sfxMaster > 0.005) {
                        val beatRateHz = 0.85 + smoothBossWarn * 1.45
                        bossPulsePhase = (bossPulsePhase + beatRateHz / sampleRate) % 1.0
                        bossDronePhaseA = (bossDronePhaseA + twoPi * 55.0 / sampleRate) % twoPi
                        bossDronePhaseB = (bossDronePhaseB + twoPi * 77.78 / sampleRate) % twoPi // menacing tritone
                        bossDronePhaseC = (bossDronePhaseC + twoPi * 58.27 / sampleRate) % twoPi // eerie minor-2nd beat
                        val heartTrig = if (bossPulsePhase < 0.22) {
                            sin((bossPulsePhase / 0.22) * PI)
                        } else if (bossPulsePhase in 0.28..0.44) {
                            sin(((bossPulsePhase - 0.28) / 0.16) * PI) * 0.65
                        } else {
                            0.0
                        }
                        val heartFreq = 44.0 + heartTrig * 26.0
                        bossHeartPhase = (bossHeartPhase + twoPi * heartFreq / sampleRate) % twoPi
                        val drone = sin(bossDronePhaseA) * 0.40 + sin(bossDronePhaseB) * 0.28 + sin(bossDronePhaseC) * 0.24
                        val heartbeat = sin(bossHeartPhase) * heartTrig * 0.65
                        val warnGain = smoothBossWarn * smoothBossWarn * 0.22 * sfxMaster
                        val lfo = 0.72 + 0.28 * sin(twoPi * bossPulsePhase)
                        bossSfxL = (drone * lfo + heartbeat) * warnGain
                        bossSfxR = (drone * (1.0 - 0.22 * sin(twoPi * bossPulsePhase)) + heartbeat) * warnGain
                    }

                    // 3. Clean polyphonic stereo SFX voices with click-free eviction fade
                    var sfxL = boostSfxL + bossSfxL
                    var sfxR = boostSfxR + bossSfxR
                    if (sfxMaster > 0.005 && voicesScratch.isNotEmpty()) {
                        for (vIdx in 0 until voicesScratch.size) {
                            val v = voicesScratch[vIdx]
                            val age = v.age
                            v.age = age + 1
                            if (v.evictRequested && v.evictFadeTotal == 0) {
                                v.evictFadeTotal = evictFadeSamples
                                v.evictFadeElapsed = 0
                            }
                            if (v.evictFadeTotal > 0) {
                                v.evictFadeElapsed = v.evictFadeElapsed + 1
                            }
                            if (age < 0) continue
                            if (v.age >= v.durationSamples || (v.evictFadeTotal > 0 && v.evictFadeElapsed >= v.evictFadeTotal)) {
                                v.doneOnAudioThread = true
                                continue
                            }

                            val p = age.toDouble() / v.durationSamples
                            val freq = v.freqStart + (v.freqEnd - v.freqStart) * p
                            val fadeInSamples = when (v.style) {
                                3 -> sampleRate * 0.004
                                2, 5 -> sampleRate * 0.014
                                else -> sampleRate * 0.006
                            }
                            val fadeOutSamples = sampleRate * 0.018
                            val attack = (age.toDouble() / fadeInSamples).coerceIn(0.0, 1.0)
                            val release = ((v.durationSamples - age).toDouble() / fadeOutSamples).coerceIn(0.0, 1.0)
                            val evictGain = if (v.evictFadeTotal > 0) {
                                (1.0 - v.evictFadeElapsed.toDouble() / v.evictFadeTotal).coerceIn(0.0, 1.0)
                            } else {
                                1.0
                            }

                            v.phase1 = (v.phase1 + twoPi * freq / sampleRate) % twoPi
                            val raw = when (v.style) {
                                0 -> { // Clean marimba pop
                                    v.phase2 = (v.phase2 + twoPi * (freq * 2.0) / sampleRate) % twoPi
                                    val env = attack * release * exp(-p * 3.8)
                                    (sin(v.phase1) * 0.85 + sin(v.phase2) * 0.15) * env
                                }
                                1 -> { // Crystal bell chime
                                    v.phase2 = (v.phase2 + twoPi * (freq * 2.0) / sampleRate) % twoPi
                                    v.phase3 = (v.phase3 + twoPi * (freq * 3.0) / sampleRate) % twoPi
                                    val env = attack * release * exp(-p * 4.2)
                                    (sin(v.phase1) * 0.70 + sin(v.phase2) * 0.22 + sin(v.phase3) * 0.08) * env
                                }
                                2 -> { // Smooth boost ignition whoosh (per-voice uncorrelated noise)
                                    v.phase2 = (v.phase2 + twoPi * (freq * 1.5) / sampleRate) % twoPi
                                    v.noiseSeed = v.noiseSeed xor (v.noiseSeed shl 13)
                                    v.noiseSeed = v.noiseSeed xor (v.noiseSeed ushr 17)
                                    v.noiseSeed = v.noiseSeed xor (v.noiseSeed shl 5)
                                    val vn = (v.noiseSeed and 0xFFFF) / 32768.0 - 1.0
                                    v.lpState += (vn - v.lpState) * 0.07
                                    val env = attack * release * sin(PI * p)
                                    (sin(v.phase1) * 0.48 + sin(v.phase2) * 0.20 + v.lpState * 0.30) * env
                                }
                                3 -> { // Soft clean UI wood/glass tap
                                    v.phase2 = (v.phase2 + twoPi * (freq * 2.0) / sampleRate) % twoPi
                                    val env = attack * release * exp(-p * 5.2)
                                    (sin(v.phase1) * 0.88 + sin(v.phase2) * 0.12) * env
                                }
                                5 -> { // Warm deep collision thump (per-voice uncorrelated noise prevents rumble saturation)
                                    v.noiseSeed = v.noiseSeed xor (v.noiseSeed shl 13)
                                    v.noiseSeed = v.noiseSeed xor (v.noiseSeed ushr 17)
                                    v.noiseSeed = v.noiseSeed xor (v.noiseSeed shl 5)
                                    val vn = (v.noiseSeed and 0xFFFF) / 32768.0 - 1.0
                                    v.lpState += (vn - v.lpState) * 0.045
                                    val env = attack * release * exp(-p * 3.4)
                                    (v.lpState * 0.44 + sin(v.phase1) * 0.56) * env
                                }
                                else -> { // Rich warm horn / chord / sub impact
                                    v.phase2 = (v.phase2 + twoPi * (freq * 1.498) / sampleRate) % twoPi
                                    v.phase3 = (v.phase3 + twoPi * (freq * 0.5) / sampleRate) % twoPi
                                    val env = attack * release * exp(-p * 2.6)
                                    (sin(v.phase1) * 0.54 + sin(v.phase2) * 0.22 + sin(v.phase3) * 0.24) * env
                                }
                            } * v.gain * evictGain * sfxMaster * smoothPolyScale

                            val gainL = (0.72 - 0.36 * v.pan).coerceIn(0.24, 1.0)
                            val gainR = (0.72 + 0.36 * v.pan).coerceIn(0.24, 1.0)
                            sfxL += raw * gainL
                            sfxR += raw * gainR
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

                    masterLpL += (dcL - masterLpL) * 0.68
                    masterLpR += (dcR - masterLpR) * 0.68

                    val outL = softLimitSample(masterLpL)
                    val outR = softLimitSample(masterLpR)

                    pcm[i * 2] = (outL * Short.MAX_VALUE).toInt().toShort()
                    pcm[i * 2 + 1] = (outR * Short.MAX_VALUE).toInt().toShort()
                    sampleCounter++
                }

                synchronized(voiceLock) {
                    for (idx in activeVoices.size - 1 downTo 0) {
                        if (activeVoices[idx].isFinished()) {
                            activeVoices.removeAt(idx)
                        }
                    }
                }

                val written = runCatching { activeTrack.write(pcm, 0, pcm.size) }.getOrDefault(-1)
                if (written < 0) {
                    activeTrack = recreateAudioTrack(activeTrack, bufferBytes) ?: return
                    track = activeTrack
                    isTrackPaused = false
                }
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

    private fun recreateAudioTrack(oldTrack: AudioTrack?, bufferBytes: Int): AudioTrack? {
        runCatching {
            oldTrack?.pause()
            oldTrack?.flush()
            oldTrack?.release()
        }
        val rebuilt = buildAudioTrack(bufferBytes, AudioTrack.MODE_STREAM)
        audioTrack = rebuilt
        if (rebuilt != null) {
            runCatching { rebuilt.play() }
        }
        return rebuilt
    }

    // Keeps normal audio 100% distortion-free below 0.72, and softly compresses peaks above 0.72
    private fun softLimitSample(x: Double): Double {
        val ax = abs(x)
        if (ax <= 0.72) return x
        val excess = ax - 0.72
        val compressed = 0.72 + (0.20 * excess) / (0.20 + excess)
        return sign(x) * compressed.coerceAtMost(0.92)
    }

    fun setPaused(paused: Boolean) {
        isPaused = paused
        if (paused) {
            isBoostThrusterActive = false
            targetBossWarning = 0f
        }
    }

    fun playEatFood(isRare: Boolean = false) {
        if (isReleased || isPaused || sfxVolume <= 0.01f) return
        val now = System.currentTimeMillis()
        if (isRare) {
            if (now - lastRareTriggerMs < 70L) return
            lastRareTriggerMs = now
            enqueueVoices(
                SynthVoice(0, ms(140), 587.33, 587.33, 0.22, style = 1, pan = -0.30),
                SynthVoice(ms(42), ms(150), 783.99, 783.99, 0.22, style = 1, pan = 0.24),
                SynthVoice(ms(85), ms(220), 1046.50, 1052.0, 0.23, style = 1, pan = -0.14),
                SynthVoice(ms(130), ms(300), 1318.51, 1324.0, 0.20, style = 1, pan = 0.30),
            )
        } else {
            if (now - lastEatTriggerMs < 52L) return
            lastEatTriggerMs = now
            if (now - lastEatMs < 1150L) {
                eatComboIdx = (eatComboIdx + 1) % eatComboNotes.size
            } else {
                eatComboIdx = 0
            }
            lastEatMs = now
            val baseFreq = eatComboNotes[eatComboIdx]
            val pan = if (eatComboIdx % 2 == 0) -0.16 else 0.16
            enqueueVoices(
                SynthVoice(0, ms(92), baseFreq * 0.88, baseFreq * 1.14, 0.22, style = 0, pan = pan),
            )
        }
    }

    fun playCoinPickup() {
        if (isReleased || isPaused || sfxVolume <= 0.01f) return
        val now = System.currentTimeMillis()
        if (now - lastCoinTriggerMs < 55L) return
        lastCoinTriggerMs = now
        enqueueVoices(
            SynthVoice(0, ms(110), 987.77, 987.77, 0.22, style = 1, pan = -0.22),
            SynthVoice(ms(45), ms(230), 1318.51, 1326.0, 0.23, style = 1, pan = 0.22),
        )
    }

    // Happy shimmering chime when claiming the Daily Reward
    fun playDailyReward() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(160), 523.25, 523.25, 0.22, style = 1, pan = -0.28),
            SynthVoice(ms(65), ms(170), 659.25, 659.25, 0.22, style = 1, pan = 0.28),
            SynthVoice(ms(130), ms(210), 783.99, 783.99, 0.23, style = 1, pan = -0.15),
            SynthVoice(ms(195), ms(420), 1046.50, 1050.0, 0.25, style = 1, pan = 0.15),
            SynthVoice(ms(195), ms(420), 523.25, 523.25, 0.18, style = 4, pan = 0.0),
        )
    }

    // Deep cyber-dragon horn chord when the Boss Snake enters the arena
    fun playBossIntro() {
        if (isReleased || isPaused || sfxVolume <= 0.01f) return
        val now = System.currentTimeMillis()
        if (now - lastBossIntroMs < 600L) return
        lastBossIntroMs = now
        enqueueVoices(
            SynthVoice(0, ms(260), 146.83, 146.83, 0.24, style = 4, pan = -0.22),
            SynthVoice(ms(90), ms(320), 220.00, 220.00, 0.22, style = 4, pan = 0.22),
            SynthVoice(ms(190), ms(460), 293.66, 290.00, 0.24, style = 4, pan = 0.0),
            SynthVoice(ms(210), ms(380), 880.00, 886.00, 0.15, style = 1, pan = 0.0),
        )
    }

    fun playBoostPulse() {
        if (isReleased || isPaused || sfxVolume <= 0.01f) return
        val now = System.currentTimeMillis()
        if (now - lastBoostPulseMs < 140L) return
        lastBoostPulseMs = now
        enqueueVoices(
            SynthVoice(0, ms(175), 135.0, 300.0, 0.18, style = 2, pan = 0.0),
        )
    }

    fun playMatchStart() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(130), 392.0, 392.0, 0.20, style = 4, pan = -0.2),
            SynthVoice(ms(70), ms(240), 523.25, 526.0, 0.22, style = 1, pan = 0.2),
        )
    }

    fun playElimination(isPlayer: Boolean) {
        if (isReleased || sfxVolume <= 0.01f) return
        val now = System.currentTimeMillis()
        if (!isPlayer) {
            if (now - lastElimTriggerMs < 95L) return
            lastElimTriggerMs = now
        }
        if (isPlayer) {
            enqueueVoices(
                SynthVoice(0, ms(240), 170.0, 60.0, 0.23, style = 5, pan = 0.0, priority = 2, seedHint = 0x1A2B3C4D),
                SynthVoice(0, ms(200), 293.66, 220.0, 0.20, style = 4, pan = -0.2, priority = 2),
                SynthVoice(ms(110), ms(280), 220.0, 146.83, 0.20, style = 4, pan = 0.2, priority = 2),
                SynthVoice(ms(220), ms(420), 146.83, 82.41, 0.21, style = 4, pan = 0.0, priority = 2),
            )
        } else {
            val seed = (now and 0x7FFFFFFFL).toInt() xor 0x3D1F9B27
            enqueueVoices(
                SynthVoice(0, ms(125), 210.0, 92.0, 0.17, style = 5, pan = 0.0, priority = 2, seedHint = seed),
                SynthVoice(0, ms(115), 523.25, 523.25, 0.18, style = 1, pan = -0.26, priority = 2),
                SynthVoice(ms(55), ms(125), 659.25, 659.25, 0.18, style = 1, pan = 0.26, priority = 2),
                SynthVoice(ms(110), ms(220), 783.99, 788.0, 0.19, style = 1, pan = 0.0, priority = 2),
            )
        }
    }

    fun playVictory() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(160), 523.25, 523.25, 0.22, style = 1, pan = -0.28),
            SynthVoice(ms(85), ms(170), 659.25, 659.25, 0.22, style = 1, pan = 0.28),
            SynthVoice(ms(170), ms(190), 783.99, 783.99, 0.23, style = 1, pan = -0.18),
            SynthVoice(ms(255), ms(480), 1046.50, 1048.0, 0.25, style = 1, pan = 0.18),
            SynthVoice(ms(255), ms(480), 523.25, 523.25, 0.18, style = 4, pan = 0.0),
        )
    }

    fun playSkillPickup(skill: SkillType) {
        if (isReleased || isPaused || sfxVolume <= 0.01f) return
        val now = System.currentTimeMillis()
        if (now - lastSkillPickupMs < 90L) return
        lastSkillPickupMs = now
        val baseNote = when (skill) {
            SkillType.MAGNET -> 659.25
            SkillType.GHOST -> 739.99
            SkillType.SHIELD -> 587.33
            SkillType.FAT -> 523.25
            SkillType.SPEED -> 783.99
            SkillType.HEALING -> 698.46
            SkillType.SCORE_5X -> 987.77
            SkillType.MYSTERY -> 880.00
        }
        enqueueVoices(
            SynthVoice(0, ms(85), baseNote, baseNote * 1.12, 0.20, style = 1, pan = -0.18),
            SynthVoice(ms(45), ms(170), baseNote * 1.5, baseNote * 1.52, 0.22, style = 1, pan = 0.18),
        )
    }

    fun playSkillActivated(skill: SkillType) {
        if (isReleased || sfxVolume <= 0.01f) return
        val now = System.currentTimeMillis()
        if (now - lastSkillActivateMs < 110L) return
        lastSkillActivateMs = now
        when (skill) {
            SkillType.MAGNET -> enqueueVoices(
                SynthVoice(0, ms(110), 440.0, 587.33, 0.20, style = 1, pan = -0.22),
                SynthVoice(ms(55), ms(180), 659.25, 880.0, 0.22, style = 1, pan = 0.22),
            )
            SkillType.GHOST -> enqueueVoices(
                SynthVoice(0, ms(240), 740.0, 370.0, 0.18, style = 2, pan = -0.25),
                SynthVoice(ms(40), ms(220), 587.33, 523.25, 0.18, style = 4, pan = 0.25),
            )
            SkillType.SHIELD -> enqueueVoices(
                SynthVoice(0, ms(140), 523.25, 523.25, 0.21, style = 1, pan = -0.2),
                SynthVoice(ms(50), ms(240), 783.99, 785.0, 0.22, style = 1, pan = 0.2),
            )
            SkillType.FAT -> enqueueVoices(
                SynthVoice(0, ms(260), 140.0, 98.0, 0.24, style = 4, pan = 0.0),
                SynthVoice(ms(50), ms(180), 220.0, 261.63, 0.18, style = 4, pan = 0.0),
            )
            SkillType.SPEED -> enqueueVoices(
                SynthVoice(0, ms(220), 180.0, 520.0, 0.22, style = 2, pan = 0.0),
                SynthVoice(ms(40), ms(180), 659.25, 987.77, 0.16, style = 1, pan = 0.0),
            )
            SkillType.HEALING -> enqueueVoices(
                SynthVoice(0, ms(120), 523.25, 659.25, 0.21, style = 1, pan = -0.22),
                SynthVoice(ms(60), ms(180), 659.25, 783.99, 0.21, style = 1, pan = 0.22),
                SynthVoice(ms(120), ms(280), 1046.50, 1050.0, 0.22, style = 1, pan = 0.0),
            )
            SkillType.SCORE_5X -> enqueueVoices(
                SynthVoice(0, ms(95), 523.25, 659.25, 0.22, style = 1, pan = -0.25),
                SynthVoice(ms(55), ms(110), 659.25, 783.99, 0.22, style = 1, pan = 0.0),
                SynthVoice(ms(110), ms(260), 1046.50, 1318.51, 0.24, style = 1, pan = 0.25),
            )
            SkillType.MYSTERY -> enqueueVoices(
                SynthVoice(0, ms(100), 587.33, 880.0, 0.22, style = 1, pan = -0.18),
                SynthVoice(ms(60), ms(190), 880.0, 1174.66, 0.22, style = 1, pan = 0.18),
            )
        }
    }

    fun playShieldBreak() {
        if (isReleased || sfxVolume <= 0.01f) return
        enqueueVoices(
            SynthVoice(0, ms(140), 987.77, 330.0, 0.24, style = 5, pan = 0.0),
            SynthVoice(ms(35), ms(190), 523.25, 392.0, 0.20, style = 1, pan = 0.18),
        )
    }

    fun playButtonTap() {
        if (isReleased || sfxVolume <= 0.01f) return
        val now = System.currentTimeMillis()
        if (now - lastTapTriggerMs < 45L) return
        lastTapTriggerMs = now
        enqueueVoices(
            SynthVoice(0, ms(36), 660.0, 500.0, 0.14, style = 3, pan = 0.0),
        )
    }

    private fun ms(millis: Int): Int = (sampleRate * millis / 1000).coerceAtLeast(64)

    private fun enqueueVoices(vararg voices: SynthVoice) {
        if (isReleased) return
        ensureMixerStarted()
        synchronized(voiceLock) {
            // Remove already-finished voices before checking headroom
            for (idx in activeVoices.size - 1 downTo 0) {
                if (activeVoices[idx].isFinished()) {
                    activeVoices.removeAt(idx)
                }
            }
            var liveCount = activeVoices.count { !it.evictRequested }
            // Gracefully fade out lowest-priority voices first (never hard-cut an active waveform)
            val targetMaxLive = 20
            if (liveCount + voices.size > targetMaxLive) {
                for (prio in 0..1) {
                    for (idx in activeVoices.indices) {
                        if (liveCount + voices.size <= targetMaxLive) break
                        val existing = activeVoices[idx]
                        if (!existing.evictRequested && existing.priority == prio) {
                            existing.evictRequested = true
                            liveCount--
                        }
                    }
                }
            }
            // If still over budget with high-priority voices, fade oldest high-priority ones too
            if (liveCount + voices.size > 24) {
                for (idx in activeVoices.indices) {
                    if (liveCount + voices.size <= 24) break
                    val existing = activeVoices[idx]
                    if (!existing.evictRequested) {
                        existing.evictRequested = true
                        liveCount--
                    }
                }
            }
            // Absolute hard cap only allows dropping already-evicting or lowest-priority voices
            while (activeVoices.size + voices.size > 32 && activeVoices.isNotEmpty()) {
                val dropIdx = activeVoices.indexOfFirst { it.isFinished() }
                    .takeIf { it >= 0 }
                    ?: activeVoices.indexOfFirst { it.evictRequested }
                        .takeIf { it >= 0 }
                    ?: 0
                activeVoices.removeAt(dropIdx)
            }
            for (v in voices) {
                activeVoices.add(v)
            }
        }
    }

    private fun buildAudioTrack(bufferBytes: Int, mode: Int): AudioTrack? {
        return try {
            val track = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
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
            if (track.state != AudioTrack.STATE_INITIALIZED) {
                runCatching { track.release() }
                null
            } else {
                track
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun release() {
        isReleased = true
        musicEnabled = false
        isBoostThrusterActive = false
        targetBossWarning = 0f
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
