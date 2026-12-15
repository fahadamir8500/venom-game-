// Venom Web - Polyphonic Web Audio Synthesizer & Ambient Arcade Soundtrack

export class WebSoundEngine {
  constructor() {
    this.ctx = null;
    this.masterGain = null;
    this.musicGain = null;
    this.sfxGain = null;

    this.musicVolume = 0.65;
    this.sfxVolume = 0.85;
    this.isPaused = false;
    this.musicEnabled = false;
    this.muted = false;

    this.lastEatMs = 0;
    this.eatComboIdx = 0;
    this.eatPentatonic = [523.25, 587.33, 659.25, 783.99, 880.00, 1046.50];

    this.musicTimer = null;
    this.stepIndex = 0;

    // Warm 96 BPM chill-arcade synth progression: Am7 -> Fmaj7 -> Cmaj7 -> G6
    this.chordRoots = [110.00, 87.31, 130.81, 98.00];
    this.padChords = [
      [220.00, 261.63, 392.00],
      [174.61, 220.00, 329.63],
      [261.63, 329.63, 493.88],
      [196.00, 246.94, 329.63],
    ];
    this.arpNotes = [
      [440.00, 523.25, 659.25, 783.99, 659.25, 523.25, 440.00, 523.25],
      [349.23, 440.00, 523.25, 659.25, 523.25, 440.00, 349.23, 440.00],
      [523.25, 659.25, 783.99, 987.77, 783.99, 659.25, 523.25, 659.25],
      [392.00, 493.88, 587.33, 659.25, 587.33, 493.88, 392.00, 493.88],
    ];
  }

  unlock() {
    try {
      if (!this.ctx) {
        const AudioCtx = window.AudioContext || window.webkitAudioContext;
        if (!AudioCtx) return false;
        this.ctx = new AudioCtx();
        const compressor = this.ctx.createDynamicsCompressor();
        compressor.threshold.value = -10;
        compressor.knee.value = 12;
        compressor.ratio.value = 4;
        compressor.attack.value = 0.005;
        compressor.release.value = 0.15;

        this.masterGain = this.ctx.createGain();
        this.musicGain = this.ctx.createGain();
        this.sfxGain = this.ctx.createGain();

        this.musicGain.connect(compressor);
        this.sfxGain.connect(compressor);
        compressor.connect(this.masterGain);
        this.masterGain.connect(this.ctx.destination);
        this.syncVolumes();
      }
      if (this.ctx.state === 'suspended') {
        this.ctx.resume().catch(() => {});
      }
      return true;
    } catch {
      return false;
    }
  }

  syncVolumes() {
    if (!this.ctx) return;
    const now = this.ctx.currentTime;
    const mTarget = (this.musicEnabled && !this.isPaused && !this.muted) ? this.musicVolume * 0.22 : 0;
    const sTarget = (!this.muted) ? this.sfxVolume : 0;
    this.musicGain.gain.setTargetAtTime(mTarget, now, 0.04);
    this.sfxGain.gain.setTargetAtTime(sTarget, now, 0.02);
  }

  setVolumes(musicVol, sfxVol) {
    this.musicVolume = musicVol;
    this.sfxVolume = sfxVol;
    this.syncVolumes();
  }

  setPaused(paused) {
    this.isPaused = paused;
    this.syncVolumes();
  }

  setMuted(muted) {
    this.muted = muted;
    this.syncVolumes();
  }

  startMusic() {
    this.musicEnabled = true;
    this.unlock();
    this.syncVolumes();
    if (this.musicTimer !== null) return;
    const eighthMs = (60 / 96 / 2) * 1000; // ~312.5ms
    this.musicTimer = window.setInterval(() => {
      this.scheduleMusicStep();
    }, eighthMs);
  }

  scheduleMusicStep() {
    if (!this.ctx || this.ctx.state !== 'running' || !this.musicEnabled || this.isPaused || this.muted || this.musicVolume <= 0.01) {
      return;
    }
    const now = this.ctx.currentTime;
    const barIdx = Math.floor(this.stepIndex / 8) % 4;
    const stepInBar = this.stepIndex % 8;
    const dur = 0.28;

    // Bass groove
    const bassFreq = this.chordRoots[barIdx];
    const beatWeight = (stepInBar % 2 === 0) ? 0.36 : 0.16;
    this.playTone(this.musicGain, bassFreq, bassFreq, now, dur, beatWeight, 'triangle');

    // Warm pad chord on bar start
    if (stepInBar === 0) {
      const chord = this.padChords[barIdx];
      chord.forEach((f, idx) => {
        this.playTone(this.musicGain, f, f, now, 2.35, idx === 0 ? 0.12 : 0.09, 'sine', 0.08);
      });
    }

    // Gentle arpeggio sparkle
    const arpFreq = this.arpNotes[barIdx][stepInBar];
    const arpVol = (stepInBar % 2 === 1 || stepInBar === 0) ? 0.13 : 0.07;
    this.playTone(this.musicGain, arpFreq, arpFreq, now, 0.22, arpVol, 'sine', 0.008);

    this.stepIndex = (this.stepIndex + 1) % 32;
  }

  playTone(dest, freqStart, freqEnd, startTime, duration, peakGain, type = 'sine', attack = 0.006) {
    if (!this.ctx || !dest) return;
    const osc = this.ctx.createOscillator();
    const env = this.ctx.createGain();
    osc.type = type;
    osc.frequency.setValueAtTime(freqStart, startTime);
    if (freqEnd !== freqStart) {
      osc.frequency.exponentialRampToValueAtTime(Math.max(20, freqEnd), startTime + duration);
    }

    env.gain.setValueAtTime(0.0001, startTime);
    env.gain.linearRampToValueAtTime(peakGain, startTime + Math.min(attack, duration * 0.35));
    env.gain.exponentialRampToValueAtTime(0.0001, startTime + duration);

    osc.connect(env);
    env.connect(dest);
    osc.start(startTime);
    osc.stop(startTime + duration + 0.02);
  }

  playEatFood(isRare = false) {
    if (!this.unlock() || this.muted || this.sfxVolume <= 0.01) return;
    const now = this.ctx.currentTime;
    if (isRare) {
      [587.33, 783.99, 1046.50, 1318.51].forEach((f, idx) => {
        this.playTone(this.sfxGain, f, f * 1.01, now + idx * 0.045, 0.18, 0.20, 'triangle');
      });
    } else {
      const msNow = performance.now();
      if (msNow - this.lastEatMs < 1100) {
        this.eatComboIdx = (this.eatComboIdx + 1) % this.eatPentatonic.length;
      } else {
        this.eatComboIdx = 0;
      }
      this.lastEatMs = msNow;
      const base = this.eatPentatonic[this.eatComboIdx];
      this.playTone(this.sfxGain, base * 0.88, base * 1.14, now, 0.10, 0.22, 'sine');
    }
  }

  playCoinPickup() {
    if (!this.unlock() || this.muted || this.sfxVolume <= 0.01) return;
    const now = this.ctx.currentTime;
    this.playTone(this.sfxGain, 987.77, 987.77, now, 0.11, 0.20, 'sine');
    this.playTone(this.sfxGain, 1318.51, 1324.0, now + 0.048, 0.22, 0.22, 'sine');
  }

  playBoostPulse() {
    if (!this.unlock() || this.muted || this.sfxVolume <= 0.01) return;
    const now = this.ctx.currentTime;
    this.playTone(this.sfxGain, 165, 310, now, 0.17, 0.15, 'triangle', 0.02);
  }

  playElimination(isPlayer) {
    if (!this.unlock() || this.muted || this.sfxVolume <= 0.01) return;
    const now = this.ctx.currentTime;
    if (isPlayer) {
      this.playTone(this.sfxGain, 293.66, 220.0, now, 0.19, 0.24, 'sawtooth');
      this.playTone(this.sfxGain, 220.0, 146.83, now + 0.11, 0.25, 0.24, 'sawtooth');
      this.playTone(this.sfxGain, 146.83, 82.41, now + 0.22, 0.42, 0.26, 'triangle');
    } else {
      this.playTone(this.sfxGain, 523.25, 523.25, now, 0.11, 0.18, 'triangle');
      this.playTone(this.sfxGain, 659.25, 659.25, now + 0.055, 0.12, 0.18, 'triangle');
      this.playTone(this.sfxGain, 783.99, 783.99, now + 0.11, 0.22, 0.20, 'triangle');
    }
  }

  playVictory() {
    if (!this.unlock() || this.muted || this.sfxVolume <= 0.01) return;
    const now = this.ctx.currentTime;
    const notes = [523.25, 659.25, 783.99, 1046.50];
    notes.forEach((f, idx) => {
      this.playTone(this.sfxGain, f, f, now + idx * 0.085, idx === 3 ? 0.45 : 0.18, 0.22, 'triangle');
    });
    this.playTone(this.sfxGain, 261.63, 261.63, now + 0.255, 0.46, 0.18, 'sine');
  }

  playButtonTap() {
    if (!this.unlock() || this.muted || this.sfxVolume <= 0.01) return;
    const now = this.ctx.currentTime;
    this.playTone(this.sfxGain, 720, 520, now, 0.032, 0.14, 'sine', 0.003);
  }
}
