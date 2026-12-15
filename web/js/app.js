// Venom Web - Main Application Loop, Multi-Touch/Mouse/Keyboard/Gamepad Input, UI, and PWA Controller

import {
  AI_DIFFICULTIES,
  ARENA_THEMES,
  COSMETIC_CATALOG,
  GAME_MODES,
  GRAPHICS_QUALITIES,
  StorageRepo,
  difficultyById,
  modeById,
  qualityById,
  rgbToCss,
  themeById,
} from './models.js';
import { WebSoundEngine } from './audio.js';
import { ArenaSimulation, Math3D } from './physics.js';
import { ArenaWebRenderer } from './renderer3d.js';

class VenomWebApp {
  constructor() {
    this.profile = StorageRepo.loadProfile();
    this.settings = StorageRepo.loadSettings();
    this.leaderboard = StorageRepo.loadLeaderboard();

    this.selectedMode = GAME_MODES[0];
    this.selectedArena = ARENA_THEMES[0];
    this.currentScreen = 'MENU'; // MENU | PLAYING | SHOP | PROFILE | SETTINGS
    this.shopTab = 0;
    this.isPaused = false;
    this.matchRecorded = false;
    this.deferredInstallPrompt = null;

    this.canvas = document.getElementById('arena-canvas');
    this.sim = new ArenaSimulation(62);
    this.sound = new WebSoundEngine();
    this.renderer = new ArenaWebRenderer(this.canvas, this.sim);

    this.sound.setVolumes(this.settings.musicVolume, this.settings.sfxVolume);
    this.renderer.setQuality(qualityById(this.settings.graphicsQuality));
    this.syncRendererPreview();

    this.sim.soundCallbacks = {
      onEatFood: (isRare) => this.sound.playEatFood(isRare),
      onCoinPickup: () => this.sound.playCoinPickup(),
      onElimination: (isPlayer) => {
        this.sound.playElimination(isPlayer);
        if (isPlayer) this.vibrate(70);
      },
      onVictory: () => {
        this.sound.playVictory();
        this.vibrate([40, 40, 80]);
      },
    };

    // Controls state
    this.joyCenter = null;
    this.joyKnob = { x: 0, y: 0 };
    this.joyMaxRadius = 64;
    this.joyPointerId = null;
    this.canvasSwipePointerId = null;
    this.canvasSwipeOrigin = null;
    this.pressedKeys = new Set();
    this.mouseSteerActive = false;

    this.bindElements();
    this.bindEvents();
    this.registerServiceWorker();
    this.renderMenuData();
    this.startLoop();
    this.finishLoading();
  }

  bindElements() {
    this.el = {
      loading: document.getElementById('loading-screen'),
      loadingProgress: document.getElementById('loading-progress'),
      errorOverlay: document.getElementById('error-overlay'),
      errorMsg: document.getElementById('error-message'),
      scrim: document.getElementById('menu-scrim'),
      screens: {
        MENU: document.getElementById('menu-screen'),
        PLAYING: document.getElementById('hud-screen'),
        SHOP: document.getElementById('shop-screen'),
        PROFILE: document.getElementById('profile-screen'),
        SETTINGS: document.getElementById('settings-screen'),
      },
      menuName: document.getElementById('menu-player-name'),
      menuBest: document.getElementById('menu-best-score'),
      menuCoins: document.getElementById('menu-total-coins'),
      modeList: document.getElementById('mode-list'),
      arenaList: document.getElementById('arena-list'),
      btnPlayNow: document.getElementById('btn-play-now'),
      btnInstallPwa: document.getElementById('btn-install-pwa'),
      hudLbTitle: document.getElementById('hud-lb-title'),
      hudLbRows: document.getElementById('hud-lb-rows'),
      hudScore: document.getElementById('hud-score'),
      hudLen: document.getElementById('hud-len'),
      hudCoins: document.getElementById('hud-coins'),
      hudTimerWrap: document.getElementById('hud-timer-wrap'),
      hudTimer: document.getElementById('hud-timer'),
      wallDanger: document.getElementById('wall-danger'),
      minimapCanvas: document.getElementById('minimap-canvas'),
      joystickZone: document.getElementById('joystick-zone'),
      joystickCanvas: document.getElementById('joystick-canvas'),
      btnBoost: document.getElementById('btn-boost'),
      boostRingCanvas: document.getElementById('boost-ring-canvas'),
      shopCoins: document.getElementById('shop-total-coins'),
      shopList: document.getElementById('shop-list'),
      shopOrbitArea: document.getElementById('shop-orbit-area'),
      inputPlayerName: document.getElementById('input-player-name'),
      statBest: document.getElementById('stat-best-score'),
      statLen: document.getElementById('stat-max-len'),
      statWins: document.getElementById('stat-wins'),
      lbList: document.getElementById('leaderboard-list'),
      sliderMusic: document.getElementById('slider-music'),
      sliderSfx: document.getElementById('slider-sfx'),
      lblMusic: document.getElementById('lbl-music-vol'),
      lblSfx: document.getElementById('lbl-sfx-vol'),
      qualityChips: document.getElementById('quality-chips'),
      difficultyChips: document.getElementById('difficulty-chips'),
      chkFloatingJoy: document.getElementById('chk-floating-joy'),
      chkHaptics: document.getElementById('chk-haptics'),
      pauseModal: document.getElementById('pause-modal'),
      pauseModeLabel: document.getElementById('pause-mode-label'),
      gameoverModal: document.getElementById('gameover-modal'),
      gameoverCard: document.getElementById('gameover-card'),
      goTitle: document.getElementById('go-title'),
      goReason: document.getElementById('go-reason'),
      goScore: document.getElementById('go-score'),
      goRank: document.getElementById('go-rank'),
      goLen: document.getElementById('go-len'),
      goTime: document.getElementById('go-time'),
      goKills: document.getElementById('go-kills'),
      goCoins: document.getElementById('go-coins'),
      toast: document.getElementById('toast'),
      iconSoundOn: document.getElementById('icon-sound-on'),
      iconSoundOff: document.getElementById('icon-sound-off'),
    };
  }

  finishLoading() {
    this.el.loadingProgress.style.width = '100%';
    window.setTimeout(() => {
      this.el.loading.classList.add('hidden');
      this.handleQueryAction();
    }, 260);
  }

  handleQueryAction() {
    try {
      const params = new URLSearchParams(window.location.search);
      const action = (params.get('action') || '').toLowerCase();
      if (action === 'play') {
        this.startMatch();
      } else if (action === 'shop') {
        this.openShop(0);
      }
    } catch {
      // Ignore query parse failures
    }
  }

  bindEvents() {
    const unlockAudio = () => {
      this.sound.startMusic();
      window.removeEventListener('pointerdown', unlockAudio);
      window.removeEventListener('keydown', unlockAudio);
    };
    window.addEventListener('pointerdown', unlockAudio, { passive: true });
    window.addEventListener('keydown', unlockAudio, { passive: true });

    const onResize = () => {
      this.renderer.resize(window.innerWidth, window.innerHeight);
      const rect = this.el.joystickZone.getBoundingClientRect();
      if (rect.width > 0 && rect.height > 0) {
        this.el.joystickCanvas.width = Math.floor(rect.width * (window.devicePixelRatio || 1));
        this.el.joystickCanvas.height = Math.floor(rect.height * (window.devicePixelRatio || 1));
      }
    };
    window.addEventListener('resize', onResize);
    onResize();

    document.addEventListener('visibilitychange', () => {
      const hidden = document.hidden;
      this.sound.setPaused(hidden);
      if (hidden && this.currentScreen === 'PLAYING' && !this.isPaused && !this.sim.matchEnded) {
        this.togglePause(true);
      }
    });

    document.getElementById('error-reload-btn').addEventListener('click', () => window.location.reload());

    // Menu buttons
    this.el.btnPlayNow.addEventListener('click', () => this.startMatch());
    document.getElementById('btn-open-profile').addEventListener('click', () => this.openScreen('PROFILE'));
    document.getElementById('btn-open-coins-shop').addEventListener('click', () => this.openShop(0));
    document.getElementById('btn-nav-shop').addEventListener('click', () => this.openShop(0));
    document.getElementById('btn-nav-customize').addEventListener('click', () => this.openShop(1));
    document.getElementById('btn-nav-ranks').addEventListener('click', () => this.openScreen('PROFILE'));
    document.getElementById('btn-open-settings').addEventListener('click', () => this.openScreen('SETTINGS'));

    const shareAction = () => this.shareGameLink();
    document.getElementById('btn-share-link').addEventListener('click', shareAction);
    document.getElementById('btn-share-pill').addEventListener('click', shareAction);

    // PWA install prompt
    window.addEventListener('beforeinstallprompt', (e) => {
      e.preventDefault();
      this.deferredInstallPrompt = e;
      this.el.btnInstallPwa.style.display = 'inline-flex';
    });
    this.el.btnInstallPwa.addEventListener('click', async () => {
      if (!this.deferredInstallPrompt) return;
      this.deferredInstallPrompt.prompt();
      const choice = await this.deferredInstallPrompt.userChoice;
      if (choice && choice.outcome === 'accepted') {
        this.showToast('Venom installed!');
      }
      this.deferredInstallPrompt = null;
      this.el.btnInstallPwa.style.display = 'none';
    });

    // Sub-screen Back buttons
    document.getElementById('btn-shop-back').addEventListener('click', () => this.navigateToMenu());
    document.getElementById('btn-profile-back').addEventListener('click', () => this.navigateToMenu());
    document.getElementById('btn-settings-back').addEventListener('click', () => this.navigateToMenu());

    // Shop tabs & 3D orbit drag
    document.querySelectorAll('[data-shop-tab]').forEach((btn) => {
      btn.addEventListener('click', () => {
        this.sound.playButtonTap();
        this.shopTab = Number(btn.getAttribute('data-shop-tab'));
        this.renderShop();
      });
    });

    let orbitDragging = false;
    let lastOrbitX = 0;
    let lastOrbitY = 0;
    this.el.shopOrbitArea.addEventListener('pointerdown', (e) => {
      orbitDragging = true;
      lastOrbitX = e.clientX;
      lastOrbitY = e.clientY;
      this.el.shopOrbitArea.setPointerCapture(e.pointerId);
    });
    this.el.shopOrbitArea.addEventListener('pointermove', (e) => {
      if (!orbitDragging) return;
      const dx = e.clientX - lastOrbitX;
      const dy = e.clientY - lastOrbitY;
      lastOrbitX = e.clientX;
      lastOrbitY = e.clientY;
      this.renderer.previewYawDeg += dx * 0.6;
      this.renderer.previewPitchDeg = Math3D.clamp(this.renderer.previewPitchDeg + dy * 0.4, 10, 62);
    });
    const endOrbit = () => { orbitDragging = false; };
    this.el.shopOrbitArea.addEventListener('pointerup', endOrbit);
    this.el.shopOrbitArea.addEventListener('pointercancel', endOrbit);

    // Profile save
    document.getElementById('btn-save-name').addEventListener('click', () => {
      const cleaned = this.el.inputPlayerName.value.trim().slice(0, 16);
      if (cleaned.length < 2) {
        this.showToast('Name must be at least 2 characters');
        return;
      }
      this.profile.displayName = cleaned;
      StorageRepo.saveProfile(this.profile);
      this.renderProfile();
      this.renderMenuHeader();
      this.showToast('Display name updated');
    });

    // Settings controls
    this.el.sliderMusic.addEventListener('input', (e) => {
      this.settings.musicVolume = Number(e.target.value) / 100;
      this.sound.setVolumes(this.settings.musicVolume, this.settings.sfxVolume);
      StorageRepo.saveSettings(this.settings);
      this.el.lblMusic.textContent = `Music Volume (${Math.round(this.settings.musicVolume * 100)}%)`;
    });
    this.el.sliderSfx.addEventListener('input', (e) => {
      this.settings.sfxVolume = Number(e.target.value) / 100;
      this.sound.setVolumes(this.settings.musicVolume, this.settings.sfxVolume);
      StorageRepo.saveSettings(this.settings);
      this.el.lblSfx.textContent = `Sound Effects (${Math.round(this.settings.sfxVolume * 100)}%)`;
    });
    this.el.chkFloatingJoy.addEventListener('change', (e) => {
      this.settings.floatingJoystick = e.target.checked;
      StorageRepo.saveSettings(this.settings);
    });
    this.el.chkHaptics.addEventListener('change', (e) => {
      this.settings.hapticsEnabled = e.target.checked;
      StorageRepo.saveSettings(this.settings);
    });

    // HUD buttons & Modals
    document.getElementById('btn-mute').addEventListener('click', () => {
      const next = !this.sound.muted;
      this.sound.setMuted(next);
      this.el.iconSoundOn.style.display = next ? 'none' : 'block';
      this.el.iconSoundOff.style.display = next ? 'block' : 'none';
    });
    document.getElementById('btn-pause').addEventListener('click', () => this.togglePause());
    document.getElementById('btn-resume').addEventListener('click', () => this.togglePause(false));
    document.getElementById('btn-pause-restart').addEventListener('click', () => this.startMatch());
    document.getElementById('btn-pause-menu').addEventListener('click', () => this.navigateToMenu());
    document.getElementById('btn-play-again').addEventListener('click', () => this.startMatch());
    document.getElementById('btn-go-menu').addEventListener('click', () => this.navigateToMenu());

    this.bindGameplayControls();
  }

  bindGameplayControls() {
    // 1. Virtual Joystick (Multi-touch safe)
    const jz = this.el.joystickZone;
    const handleJoyMove = (clientX, clientY) => {
      const rect = jz.getBoundingClientRect();
      const px = clientX - rect.left;
      const py = clientY - rect.top;
      if (!this.joyCenter) return;
      const dx = px - this.joyCenter.x;
      const dy = py - this.joyCenter.y;
      const dist = Math.hypot(dx, dy);
      if (dist > this.joyMaxRadius) {
        this.joyKnob.x = (dx / dist) * this.joyMaxRadius;
        this.joyKnob.y = (dy / dist) * this.joyMaxRadius;
      } else {
        this.joyKnob.x = dx;
        this.joyKnob.y = dy;
      }
      if (dist > 6) {
        this.sim.steerAngleInput = Math.atan2(dy, dx);
      }
    };

    jz.addEventListener('pointerdown', (e) => {
      if (this.currentScreen !== 'PLAYING' || this.isPaused || this.sim.matchEnded) return;
      e.preventDefault();
      this.joyPointerId = e.pointerId;
      jz.setPointerCapture(e.pointerId);
      const rect = jz.getBoundingClientRect();
      this.joyCenter = this.settings.floatingJoystick
        ? { x: e.clientX - rect.left, y: e.clientY - rect.top }
        : { x: rect.width * 0.34, y: rect.height * 0.66 };
      handleJoyMove(e.clientX, e.clientY);
    });
    jz.addEventListener('pointermove', (e) => {
      if (e.pointerId !== this.joyPointerId) return;
      e.preventDefault();
      handleJoyMove(e.clientX, e.clientY);
    });
    const endJoy = (e) => {
      if (e.pointerId !== this.joyPointerId) return;
      this.joyPointerId = null;
      this.joyCenter = null;
      this.joyKnob = { x: 0, y: 0 };
    };
    jz.addEventListener('pointerup', endJoy);
    jz.addEventListener('pointercancel', endJoy);

    // 2. Direct Swipe / Pointer Steering on the 3D Arena Canvas
    this.canvas.addEventListener('pointerdown', (e) => {
      if (this.currentScreen !== 'PLAYING' || this.isPaused || this.sim.matchEnded) return;
      if (e.pointerType === 'touch') {
        this.canvasSwipePointerId = e.pointerId;
        this.canvasSwipeOrigin = { x: e.clientX, y: e.clientY };
      } else {
        this.mouseSteerActive = true;
        this.updateMouseSteer(e.clientX, e.clientY);
      }
    });
    this.canvas.addEventListener('pointermove', (e) => {
      if (this.currentScreen !== 'PLAYING' || this.isPaused || this.sim.matchEnded) return;
      if (e.pointerType === 'touch' && e.pointerId === this.canvasSwipePointerId && this.canvasSwipeOrigin) {
        const dx = e.clientX - this.canvasSwipeOrigin.x;
        const dy = e.clientY - this.canvasSwipeOrigin.y;
        if (Math.hypot(dx, dy) > 10) {
          this.sim.steerAngleInput = Math.atan2(dy, dx);
        }
      } else if (e.pointerType !== 'touch') {
        this.updateMouseSteer(e.clientX, e.clientY);
      }
    });
    const endCanvasSwipe = (e) => {
      if (e.pointerId === this.canvasSwipePointerId) {
        this.canvasSwipePointerId = null;
        this.canvasSwipeOrigin = null;
      }
      this.mouseSteerActive = false;
    };
    this.canvas.addEventListener('pointerup', endCanvasSwipe);
    this.canvas.addEventListener('pointercancel', endCanvasSwipe);

    // 3. Boost Button (Multi-touch independent)
    const boostBtn = this.el.btnBoost;
    const setBoost = (held) => {
      if (held && !this.sim.boostInputHeld && !this.isPaused && !this.sim.matchEnded) {
        this.sound.playBoostPulse();
        this.vibrate(25);
      }
      this.sim.boostInputHeld = held;
      boostBtn.classList.toggle('active', held);
    };
    boostBtn.addEventListener('pointerdown', (e) => {
      e.preventDefault();
      boostBtn.setPointerCapture(e.pointerId);
      setBoost(true);
    });
    boostBtn.addEventListener('pointerup', () => setBoost(false));
    boostBtn.addEventListener('pointercancel', () => setBoost(false));

    // 4. Desktop Keyboard (WASD / Arrows / Space / Escape)
    window.addEventListener('keydown', (e) => {
      if (this.currentScreen !== 'PLAYING') return;
      if (e.code === 'Escape') {
        e.preventDefault();
        this.togglePause();
        return;
      }
      if (e.code === 'Space') {
        e.preventDefault();
        if (!e.repeat) setBoost(true);
        return;
      }
      if (['KeyW', 'KeyA', 'KeyS', 'KeyD', 'ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight'].includes(e.code)) {
        e.preventDefault();
        this.pressedKeys.add(e.code);
        this.applyKeyboardSteer();
      }
    });
    window.addEventListener('keyup', (e) => {
      if (e.code === 'Space') {
        setBoost(false);
        return;
      }
      this.pressedKeys.delete(e.code);
      this.applyKeyboardSteer();
    });
  }

  updateMouseSteer(clientX, clientY) {
    const cx = window.innerWidth * 0.5;
    const cy = window.innerHeight * 0.5;
    const dx = clientX - cx;
    const dy = clientY - cy;
    if (Math.hypot(dx, dy) > 18) {
      this.sim.steerAngleInput = Math.atan2(dy, dx);
    }
  }

  applyKeyboardSteer() {
    let kx = 0;
    let kz = 0;
    if (this.pressedKeys.has('KeyW') || this.pressedKeys.has('ArrowUp')) kz -= 1;
    if (this.pressedKeys.has('KeyS') || this.pressedKeys.has('ArrowDown')) kz += 1;
    if (this.pressedKeys.has('KeyA') || this.pressedKeys.has('ArrowLeft')) kx -= 1;
    if (this.pressedKeys.has('KeyD') || this.pressedKeys.has('ArrowRight')) kx += 1;
    if (kx !== 0 || kz !== 0) {
      this.sim.steerAngleInput = Math.atan2(kz, kx);
    }
  }

  openScreen(name) {
    this.sound.playButtonTap();
    this.currentScreen = name;
    Object.entries(this.el.screens).forEach(([k, node]) => {
      node.classList.toggle('active', k === name);
    });
    this.el.scrim.style.display = name === 'MENU' ? 'block' : 'none';
    this.el.pauseModal.classList.remove('active');
    this.el.gameoverModal.classList.remove('active');

    if (name === 'SHOP') {
      this.renderer.sceneMode = 'SHOP_PREVIEW';
      this.syncRendererPreview();
      this.renderShop();
    } else if (name === 'PROFILE') {
      this.renderer.sceneMode = 'ARENA';
      this.renderProfile();
    } else if (name === 'SETTINGS') {
      this.renderer.sceneMode = 'ARENA';
      this.renderSettings();
    } else if (name === 'MENU') {
      this.renderer.sceneMode = 'ARENA';
      this.renderMenuHeader();
    } else {
      this.renderer.sceneMode = 'ARENA';
    }
  }

  openShop(tabIndex = 0) {
    this.shopTab = tabIndex;
    this.openScreen('SHOP');
  }

  navigateToMenu() {
    this.isPaused = false;
    this.sim.isPaused = false;
    this.sim.boostInputHeld = false;
    this.sim.startShowcase(this.selectedArena);
    this.renderer.requestCameraSnap();
    this.openScreen('MENU');
  }

  startMatch() {
    this.sound.playButtonTap();
    this.sound.startMusic();
    this.matchRecorded = false;
    this.isPaused = false;
    this.pressedKeys.clear();
    this.sim.startMatch({
      mode: this.selectedMode,
      theme: this.selectedArena,
      difficulty: difficultyById(this.settings.aiDifficulty),
      playerUid: this.profile.userId,
      playerName: this.profile.displayName,
      skinId: this.profile.equippedSkin,
      eyeId: this.profile.equippedEye,
      accessoryId: this.profile.equippedAccessory,
      trailId: this.profile.equippedTrail,
    });
    this.renderer.requestCameraSnap();
    this.openScreen('PLAYING');
    this.el.pauseModeLabel.textContent = this.selectedMode.title;
  }

  togglePause(forceState = null) {
    if (this.currentScreen !== 'PLAYING' || this.sim.matchEnded) return;
    this.sound.playButtonTap();
    this.isPaused = forceState !== null ? forceState : !this.isPaused;
    this.sim.isPaused = this.isPaused;
    if (this.isPaused) {
      this.sim.boostInputHeld = false;
      this.el.btnBoost.classList.remove('active');
    }
    this.el.pauseModal.classList.toggle('active', this.isPaused);
  }

  syncRendererPreview() {
    this.renderer.previewSkinId = this.profile.equippedSkin;
    this.renderer.previewEyeId = this.profile.equippedEye;
    this.renderer.previewAccessoryId = this.profile.equippedAccessory;
    this.renderer.previewTrailId = this.profile.equippedTrail;
  }

  renderMenuData() {
    this.renderMenuHeader();

    // Modes
    this.el.modeList.innerHTML = '';
    GAME_MODES.forEach((mode) => {
      const btn = document.createElement('button');
      btn.className = `select-card ${this.selectedMode.id === mode.id ? 'selected' : ''}`;
      btn.innerHTML = `<h4>${mode.title}</h4><p>${mode.subtitle}</p>`;
      btn.addEventListener('click', () => {
        this.sound.playButtonTap();
        this.selectedMode = mode;
        this.renderMenuData();
      });
      this.el.modeList.appendChild(btn);
    });

    // Arenas
    this.el.arenaList.innerHTML = '';
    ARENA_THEMES.forEach((arena) => {
      const selected = this.selectedArena.id === arena.id;
      const btn = document.createElement('button');
      btn.className = `select-card arena-card ${selected ? 'selected' : ''}`;
      btn.style.borderColor = selected ? arena.accentHex : '';
      btn.innerHTML = `<h4><span class="arena-dot" style="background:${arena.accentHex};"></span>${arena.displayName}</h4><p>${arena.subtitle}</p>`;
      btn.addEventListener('click', () => {
        this.sound.playButtonTap();
        this.selectedArena = arena;
        if (this.currentScreen === 'MENU' && this.sim.isShowcaseMode) {
          this.sim.startShowcase(arena);
        }
        this.renderMenuData();
      });
      this.el.arenaList.appendChild(btn);
    });

    this.el.btnPlayNow.textContent = `PLAY NOW • ${this.selectedMode.title.toUpperCase()}`;
  }

  renderMenuHeader() {
    this.el.menuName.textContent = this.profile.displayName;
    this.el.menuBest.textContent = `Best: ${this.profile.bestScore}`;
    this.el.menuCoins.textContent = `${this.profile.totalCoins}`;
  }

  renderShop() {
    this.el.shopCoins.textContent = `${this.profile.totalCoins}`;
    document.querySelectorAll('[data-shop-tab]').forEach((btn) => {
      btn.classList.toggle('active', Number(btn.getAttribute('data-shop-tab')) === this.shopTab);
    });

    const list = this.el.shopList;
    list.innerHTML = '';

    let items = [];
    if (this.shopTab === 0) items = COSMETIC_CATALOG.skins;
    else if (this.shopTab === 1) items = COSMETIC_CATALOG.eyes;
    else if (this.shopTab === 2) items = COSMETIC_CATALOG.accessories;
    else items = COSMETIC_CATALOG.trails;

    items.forEach((item) => {
      let unlocked = false;
      let equipped = false;
      let swatch = '#00E5A3';
      let subtitle = '';

      if (this.shopTab === 0) {
        unlocked = this.profile.unlockedSkins.includes(item.id);
        equipped = this.profile.equippedSkin === item.id;
        swatch = `linear-gradient(135deg, ${rgbToCss(item.primaryRgb)}, ${rgbToCss(item.secondaryRgb)})`;
        subtitle = `${item.category} • ${item.metallic > 0.7 ? 'Metallic Finish' : item.emissive > 0.4 ? 'Glow Finish' : 'Scaled Finish'}`;
      } else if (this.shopTab === 1) {
        unlocked = this.profile.unlockedEyes.includes(item.id);
        equipped = this.profile.equippedEye === item.id;
        swatch = `radial-gradient(circle, ${rgbToCss(item.irisRgb)} 45%, ${rgbToCss(item.scleraRgb)} 90%)`;
        subtitle = item.glowStrength > 0.5 ? 'Emissive Luminous Pupils' : 'Natural Reptile Gaze';
      } else if (this.shopTab === 2) {
        unlocked = this.profile.unlockedAccessories.includes(item.id);
        equipped = this.profile.equippedAccessory === item.id;
        swatch = rgbToCss(item.rgb);
        subtitle = item.id === 'none' ? 'Clean aerodynamic head' : '3D Headgear Ornament';
      } else {
        unlocked = this.profile.unlockedTrails.includes(item.id);
        equipped = this.profile.equippedTrail === item.id;
        swatch = rgbToCss(item.rgb);
        subtitle = 'Boost energy particle & glow trail';
      }

      const canAfford = this.profile.totalCoins >= item.costCoins;
      const statusHtml = equipped
        ? '<span style="color:var(--primary);">EQUIPPED</span>'
        : unlocked
          ? '<span style="color:var(--secondary);">EQUIP</span>'
          : `<span style="color:${canAfford ? 'var(--tertiary)' : 'var(--danger)'};">${item.costCoins} COINS</span>`;

      const card = document.createElement('button');
      card.className = `item-card ${equipped ? 'equipped' : ''}`;
      card.innerHTML = `
        <span class="swatch" style="background:${swatch};"></span>
        <span class="item-meta"><h4>${item.name}</h4><p>${subtitle}</p></span>
        <span class="item-status">${statusHtml}</span>
      `;
      card.addEventListener('click', () => this.buyOrEquip(this.shopTab, item));
      list.appendChild(card);
    });
  }

  buyOrEquip(tab, item) {
    this.sound.playButtonTap();
    const keyMap = [
      { unlocked: 'unlockedSkins', equipped: 'equippedSkin' },
      { unlocked: 'unlockedEyes', equipped: 'equippedEye' },
      { unlocked: 'unlockedAccessories', equipped: 'equippedAccessory' },
      { unlocked: 'unlockedTrails', equipped: 'equippedTrail' },
    ][tab];

    const list = this.profile[keyMap.unlocked];
    if (!list.includes(item.id)) {
      if (this.profile.totalCoins < item.costCoins) {
        this.showToast(`Need ${item.costCoins - this.profile.totalCoins} more coins`);
        return;
      }
      this.profile.totalCoins -= item.costCoins;
      list.push(item.id);
      this.showToast(`Unlocked ${item.name}!`);
    }
    this.profile[keyMap.equipped] = item.id;
    StorageRepo.saveProfile(this.profile);
    this.syncRendererPreview();
    this.renderShop();
  }

  renderProfile() {
    this.el.inputPlayerName.value = this.profile.displayName;
    this.el.statBest.textContent = `${this.profile.bestScore}`;
    this.el.statLen.textContent = `${this.profile.maxLength}`;
    this.el.statWins.textContent = `${this.profile.wins}/${this.profile.matchesPlayed}`;

    const list = this.el.lbList;
    list.innerHTML = '';
    if (this.leaderboard.length === 0) {
      list.innerHTML = '<div class="card-box" style="text-align:center; color:var(--text-secondary);">Play a match to record your local high scores!</div>';
      return;
    }
    this.leaderboard.forEach((entry, idx) => {
      const row = document.createElement('div');
      row.className = 'card-box';
      row.style.flexDirection = 'row';
      row.style.justifyContent = 'space-between';
      row.style.alignItems = 'center';
      row.innerHTML = `
        <div>
          <div style="font-weight:600;">#${idx + 1} ${entry.name}</div>
          <div style="font-size:12px; color:var(--text-secondary);">${entry.mode} • Len ${entry.maxLength}</div>
        </div>
        <div style="font-family:var(--font-display); color:var(--tertiary); font-weight:700;">${entry.score}</div>
      `;
      list.appendChild(row);
    });
  }

  renderSettings() {
    this.el.sliderMusic.value = Math.round(this.settings.musicVolume * 100);
    this.el.sliderSfx.value = Math.round(this.settings.sfxVolume * 100);
    this.el.lblMusic.textContent = `Music Volume (${Math.round(this.settings.musicVolume * 100)}%)`;
    this.el.lblSfx.textContent = `Sound Effects (${Math.round(this.settings.sfxVolume * 100)}%)`;
    this.el.chkFloatingJoy.checked = this.settings.floatingJoystick;
    this.el.chkHaptics.checked = this.settings.hapticsEnabled;

    this.el.qualityChips.innerHTML = '';
    GRAPHICS_QUALITIES.forEach((q) => {
      const btn = document.createElement('button');
      btn.className = `choice-chip ${this.settings.graphicsQuality === q.id ? 'active' : ''}`;
      btn.textContent = q.displayName;
      btn.addEventListener('click', () => {
        this.sound.playButtonTap();
        this.settings.graphicsQuality = q.id;
        this.renderer.setQuality(q);
        StorageRepo.saveSettings(this.settings);
        this.renderSettings();
      });
      this.el.qualityChips.appendChild(btn);
    });

    this.el.difficultyChips.innerHTML = '';
    AI_DIFFICULTIES.forEach((d) => {
      const btn = document.createElement('button');
      btn.className = `choice-chip ${this.settings.aiDifficulty === d.id ? 'active' : ''}`;
      btn.textContent = d.displayName;
      btn.addEventListener('click', () => {
        this.sound.playButtonTap();
        this.settings.aiDifficulty = d.id;
        StorageRepo.saveSettings(this.settings);
        this.renderSettings();
      });
      this.el.difficultyChips.appendChild(btn);
    });
  }

  async shareGameLink() {
    this.sound.playButtonTap();
    const url = window.location.href.split('?')[0];
    const shareData = {
      title: 'VENOM — 3D Serpent Arena',
      text: 'Play VENOM 3D Snake Arena right in your browser — no download required!',
      url,
    };
    if (navigator.share) {
      try {
        await navigator.share(shareData);
        return;
      } catch (err) {
        if (err && err.name === 'AbortError') return;
      }
    }
    try {
      await navigator.clipboard.writeText(url);
      this.showToast('Game link copied to clipboard!');
    } catch {
      this.showToast(`Share URL: ${url}`);
    }
  }

  showToast(msg) {
    this.el.toast.textContent = msg;
    this.el.toast.classList.add('visible');
    window.clearTimeout(this.toastTimer);
    this.toastTimer = window.setTimeout(() => {
      this.el.toast.classList.remove('visible');
    }, 2800);
  }

  vibrate(pattern) {
    if (!this.settings.hapticsEnabled || !navigator.vibrate) return;
    try {
      navigator.vibrate(pattern);
    } catch {
      // Ignore on unsupported browsers
    }
  }

  startLoop() {
    let lastTime = performance.now();
    const tick = (now) => {
      const dt = Math3D.clamp((now - lastTime) / 1000, 0.001, 0.045);
      lastTime = now;

      try {
        if (this.currentScreen !== 'SHOP') {
          this.sim.step(dt);
        }
        this.renderer.render(dt);

        if (this.currentScreen === 'PLAYING') {
          this.updateHud();
        }
      } catch (err) {
        this.el.errorMsg.textContent = err && err.message ? err.message : 'Unexpected graphics error';
        this.el.errorOverlay.classList.remove('hidden');
        return;
      }
      window.requestAnimationFrame(tick);
    };
    window.requestAnimationFrame(tick);
  }

  updateHud() {
    const hud = this.sim.buildHudSnapshot();
    this.el.hudScore.textContent = `${hud.score}`;
    this.el.hudLen.textContent = `${hud.length}`;
    this.el.hudCoins.textContent = `${hud.coinsCollected}`;
    this.el.hudLbTitle.textContent = `LEADERBOARD (${hud.playerRank}/${hud.totalSnakes})`;
    this.el.wallDanger.classList.toggle('visible', hud.nearWallDanger && !hud.matchResult);

    if (hud.remainingSeconds !== null) {
      this.el.hudTimerWrap.style.display = 'flex';
      const m = Math.floor(hud.remainingSeconds / 60);
      const s = hud.remainingSeconds % 60;
      this.el.hudTimer.textContent = `${m}:${s < 10 ? '0' : ''}${s}`;
      this.el.hudTimer.style.color = hud.remainingSeconds <= 15 ? 'var(--danger)' : 'var(--text-primary)';
    } else {
      this.el.hudTimerWrap.style.display = 'none';
    }

    // Top-5 leaderboard rows
    this.el.hudLbRows.innerHTML = hud.leaderboard
      .map((entry, idx) => `<div class="hud-lb-row ${entry.isPlayer ? 'me' : ''}"><span>${idx + 1}. ${entry.name.slice(0, 10)}</span><span>${entry.score}</span></div>`)
      .join('');

    this.drawMinimap(hud.minimapDots);
    this.drawJoystick();
    this.drawBoostRing(hud.boostFraction, hud.isBoosting);

    if (hud.matchResult && !this.matchRecorded) {
      this.matchRecorded = true;
      this.onMatchFinished(hud.matchResult);
    }
  }

  drawMinimap(dots) {
    const c = this.el.minimapCanvas;
    const ctx = c.getContext('2d');
    const w = c.width;
    const h = c.height;
    const r = Math.min(w, h) * 0.5 - 4;
    const cx = w * 0.5;
    const cy = h * 0.5;
    ctx.clearRect(0, 0, w, h);

    ctx.strokeStyle = 'rgba(0, 212, 255, 0.25)';
    ctx.lineWidth = 2;
    ctx.beginPath();
    ctx.arc(cx, cy, r, 0, Math.PI * 2);
    ctx.stroke();

    for (const dot of dots) {
      ctx.fillStyle = dot.color;
      ctx.beginPath();
      ctx.arc(cx + dot.normX * (r - 4), cy + dot.normZ * (r - 4), dot.isPlayer ? 5 : dot.isRareFood ? 3.5 : 2.8, 0, Math.PI * 2);
      ctx.fill();
    }
  }

  drawJoystick() {
    const c = this.el.joystickCanvas;
    const ctx = c.getContext('2d');
    const dpr = window.devicePixelRatio || 1;
    const w = c.width;
    const h = c.height;
    ctx.clearRect(0, 0, w, h);

    const cx = this.joyCenter ? this.joyCenter.x * dpr : w * 0.34;
    const cy = this.joyCenter ? this.joyCenter.y * dpr : h * 0.66;
    const rad = this.joyMaxRadius * dpr;

    ctx.fillStyle = 'rgba(0, 229, 163, 0.16)';
    ctx.beginPath();
    ctx.arc(cx, cy, rad, 0, Math.PI * 2);
    ctx.fill();

    ctx.strokeStyle = 'rgba(0, 229, 163, 0.55)';
    ctx.lineWidth = 2.5 * dpr;
    ctx.stroke();

    const kx = cx + this.joyKnob.x * dpr;
    const ky = cy + this.joyKnob.y * dpr;
    if (this.joyKnob.x !== 0 || this.joyKnob.y !== 0) {
      ctx.strokeStyle = 'rgba(0, 229, 163, 0.55)';
      ctx.lineWidth = 4 * dpr;
      ctx.beginPath();
      ctx.moveTo(cx, cy);
      ctx.lineTo(kx, ky);
      ctx.stroke();
    }

    ctx.fillStyle = 'rgba(0, 229, 163, 0.85)';
    ctx.beginPath();
    ctx.arc(kx, ky, 24 * dpr, 0, Math.PI * 2);
    ctx.fill();
  }

  drawBoostRing(fraction, isBoosting) {
    const c = this.el.boostRingCanvas;
    const ctx = c.getContext('2d');
    const w = c.width;
    const h = c.height;
    const cx = w * 0.5;
    const cy = h * 0.5;
    const r = cx - 8;
    ctx.clearRect(0, 0, w, h);

    const color = isBoosting ? '#FFC845' : '#00D4FF';
    ctx.strokeStyle = isBoosting ? 'rgba(255,200,69,0.3)' : 'rgba(0,212,255,0.3)';
    ctx.lineWidth = 8;
    ctx.beginPath();
    ctx.arc(cx, cy, r, 0, Math.PI * 2);
    ctx.stroke();

    ctx.strokeStyle = color;
    ctx.lineWidth = 9;
    ctx.beginPath();
    ctx.arc(cx, cy, r, -Math.PI * 0.5, -Math.PI * 0.5 + Math.PI * 2 * fraction);
    ctx.stroke();
  }

  onMatchFinished(res) {
    this.profile.totalCoins += res.coinsEarned;
    this.profile.bestScore = Math.max(this.profile.bestScore, res.finalScore);
    this.profile.maxLength = Math.max(this.profile.maxLength, res.maxLength);
    this.profile.matchesPlayed += 1;
    if (res.victory) this.profile.wins += 1;
    StorageRepo.saveProfile(this.profile);

    this.leaderboard = StorageRepo.addLeaderboardEntry({
      name: this.profile.displayName,
      score: res.finalScore,
      maxLength: res.maxLength,
      mode: this.selectedMode.title,
      ts: Date.now(),
    });

    this.el.gameoverCard.classList.toggle('victory', res.victory);
    this.el.goTitle.textContent = res.victory ? 'ARENA VICTORY!' : 'MATCH OVER';
    this.el.goTitle.style.color = res.victory ? 'var(--tertiary)' : 'var(--danger)';
    this.el.goReason.textContent = res.reason;
    this.el.goScore.textContent = `${res.finalScore}`;
    this.el.goRank.textContent = `#${res.finalRank}/${res.totalContenders}`;
    this.el.goLen.textContent = `${res.maxLength}`;
    this.el.goTime.textContent = `${res.survivalSeconds}s`;
    this.el.goKills.textContent = `${res.kills}`;
    this.el.goCoins.textContent = `+${res.coinsEarned}`;
    this.el.gameoverModal.classList.add('active');
  }

  registerServiceWorker() {
    if (!('serviceWorker' in navigator)) return;
    navigator.serviceWorker.register('./service-worker.js').catch(() => {
      // Ignore if served from file:// during local preview
    });
  }
}

window.addEventListener('DOMContentLoaded', () => {
  try {
    new VenomWebApp();
  } catch (err) {
    const errEl = document.getElementById('error-overlay');
    const msgEl = document.getElementById('error-message');
    if (msgEl) msgEl.textContent = err && err.message ? err.message : 'Initialization failed';
    if (errEl) errEl.classList.remove('hidden');
  }
});
