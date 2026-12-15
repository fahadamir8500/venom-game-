// Venom Web - Game Models, Cosmetic Catalog, and Local Persistence

export const GAME_MODES = [
  {
    id: 'classic_survival',
    title: 'Classic Survival',
    subtitle: 'Grow massive, outmaneuver AI rivals, and claim #1',
    durationSeconds: null,
  },
  {
    id: 'arena_battle',
    title: 'Arena Battle',
    subtitle: 'Eliminate contenders — biggest survivor wins the crown',
    durationSeconds: 120,
  },
  {
    id: 'time_challenge',
    title: 'Time Challenge',
    subtitle: '2-minute frenzy: rack up maximum points before time expires',
    durationSeconds: 120,
  },
  {
    id: 'endless',
    title: 'Endless Mode',
    subtitle: 'Survive escalating AI speed & aggression waves',
    durationSeconds: null,
  },
];

export const ARENA_THEMES = [
  {
    id: 'classic_dark',
    ordinal: 0,
    displayName: 'Classic Dark',
    subtitle: 'Obsidian slate tiles with crisp cyan boundary',
    floorPrimaryRgb: [0.08, 0.11, 0.16],
    floorSecondaryRgb: [0.11, 0.15, 0.22],
    gridLineRgb: [0.18, 0.28, 0.42],
    borderGlowRgb: [0.0, 0.88, 0.65],
    bgClearRgb: [0.03, 0.05, 0.09],
    ambientRgb: [0.34, 0.38, 0.46],
    lightRgb: [1.0, 0.98, 0.95],
    accentHex: '#00E5A3',
  },
  {
    id: 'neon',
    ordinal: 1,
    displayName: 'Neon Cyber',
    subtitle: 'Electric synthgrid with glowing magenta pylons',
    floorPrimaryRgb: [0.05, 0.04, 0.12],
    floorSecondaryRgb: [0.08, 0.06, 0.19],
    gridLineRgb: [0.0, 0.85, 1.0],
    borderGlowRgb: [1.0, 0.15, 0.72],
    bgClearRgb: [0.02, 0.02, 0.07],
    ambientRgb: [0.30, 0.34, 0.52],
    lightRgb: [0.85, 0.95, 1.0],
    accentHex: '#00D4FF',
  },
  {
    id: 'jungle',
    ordinal: 2,
    displayName: 'Jungle Ruins',
    subtitle: 'Mossy temple stone, ferns, and golden sunlight',
    floorPrimaryRgb: [0.09, 0.20, 0.12],
    floorSecondaryRgb: [0.13, 0.25, 0.15],
    gridLineRgb: [0.24, 0.42, 0.22],
    borderGlowRgb: [0.45, 0.95, 0.28],
    bgClearRgb: [0.04, 0.10, 0.06],
    ambientRgb: [0.36, 0.42, 0.30],
    lightRgb: [1.0, 0.94, 0.78],
    accentHex: '#6EE755',
  },
  {
    id: 'golden',
    ordinal: 3,
    displayName: 'Golden Palace',
    subtitle: 'Royal marble & brushed gold championship floor',
    floorPrimaryRgb: [0.16, 0.13, 0.09],
    floorSecondaryRgb: [0.22, 0.18, 0.11],
    gridLineRgb: [0.85, 0.68, 0.24],
    borderGlowRgb: [1.0, 0.80, 0.22],
    bgClearRgb: [0.08, 0.06, 0.04],
    ambientRgb: [0.42, 0.36, 0.24],
    lightRgb: [1.0, 0.92, 0.72],
    accentHex: '#FFC845',
  },
  {
    id: 'space',
    ordinal: 4,
    displayName: 'Cosmic Void',
    subtitle: 'Deep starfield platform with nebula crystals',
    floorPrimaryRgb: [0.06, 0.07, 0.15],
    floorSecondaryRgb: [0.10, 0.09, 0.22],
    gridLineRgb: [0.55, 0.38, 0.96],
    borderGlowRgb: [0.62, 0.42, 1.0],
    bgClearRgb: [0.02, 0.02, 0.06],
    ambientRgb: [0.32, 0.30, 0.48],
    lightRgb: [0.90, 0.88, 1.0],
    accentHex: '#A855F7',
  },
];

export const AI_DIFFICULTIES = [
  { id: 'beginner', displayName: 'Beginner', lookaheadDist: 4.5, turnMultiplier: 0.78, aggression: 0.15, boostChance: 0.08 },
  { id: 'normal', displayName: 'Normal', lookaheadDist: 7.0, turnMultiplier: 0.95, aggression: 0.40, boostChance: 0.22 },
  { id: 'advanced', displayName: 'Advanced', lookaheadDist: 9.8, turnMultiplier: 1.08, aggression: 0.72, boostChance: 0.45 },
  { id: 'expert', displayName: 'Expert', lookaheadDist: 13.0, turnMultiplier: 1.20, aggression: 0.95, boostChance: 0.70 },
];

export const GRAPHICS_QUALITIES = [
  { id: 'low', displayName: 'Low', sphereStacks: 8, maxParticles: 90, shadowsEnabled: false },
  { id: 'medium', displayName: 'Medium', sphereStacks: 12, maxParticles: 180, shadowsEnabled: true },
  { id: 'high', displayName: 'High', sphereStacks: 16, maxParticles: 300, shadowsEnabled: true },
];

export const FOOD_TYPES = {
  APPLE: { id: 'APPLE', points: 15, massGain: 0.75, coinReward: 0, radius: 0.46, primaryRgb: [0.92, 0.16, 0.18], secondaryRgb: [0.22, 0.75, 0.24], isRare: false },
  BANANA: { id: 'BANANA', points: 20, massGain: 0.90, coinReward: 0, radius: 0.50, primaryRgb: [1.00, 0.86, 0.16], secondaryRgb: [0.45, 0.30, 0.10], isRare: false },
  STRAWBERRY: { id: 'STRAWBERRY', points: 25, massGain: 1.05, coinReward: 0, radius: 0.44, primaryRgb: [0.95, 0.12, 0.34], secondaryRgb: [0.20, 0.78, 0.28], isRare: false },
  ORANGE: { id: 'ORANGE', points: 22, massGain: 0.95, coinReward: 0, radius: 0.47, primaryRgb: [1.00, 0.52, 0.08], secondaryRgb: [0.24, 0.72, 0.20], isRare: false },
  GRAPES: { id: 'GRAPES', points: 30, massGain: 1.25, coinReward: 0, radius: 0.52, primaryRgb: [0.58, 0.22, 0.88], secondaryRgb: [0.32, 0.72, 0.25], isRare: false },
  GOLDEN_FRUIT: { id: 'GOLDEN_FRUIT', points: 90, massGain: 2.50, coinReward: 5, radius: 0.60, primaryRgb: [1.00, 0.82, 0.18], secondaryRgb: [1.00, 0.96, 0.65], isRare: true },
  ENERGY_ORB: { id: 'ENERGY_ORB', points: 45, massGain: 1.80, coinReward: 1, radius: 0.44, primaryRgb: [0.05, 0.90, 1.00], secondaryRgb: [0.85, 0.25, 1.00], isRare: true },
  GOLD_COIN: { id: 'GOLD_COIN', points: 35, massGain: 0.40, coinReward: 3, radius: 0.48, primaryRgb: [1.00, 0.80, 0.15], secondaryRgb: [1.00, 0.95, 0.55], isRare: true },
  SNAKE_DROP: { id: 'SNAKE_DROP', points: 28, massGain: 1.35, coinReward: 1, radius: 0.48, primaryRgb: [0.20, 0.95, 0.75], secondaryRgb: [1.00, 1.00, 1.00], isRare: false },
};

export const COSMETIC_CATALOG = {
  skins: [
    { id: 'emerald_viper', name: 'Emerald Viper', category: 'Classic', costCoins: 0, primaryRgb: [0.05, 0.85, 0.55], secondaryRgb: [0.04, 0.45, 0.35], bellyRgb: [0.65, 0.96, 0.80], metallic: 0.25, emissive: 0.08, patternType: 0 },
    { id: 'crimson_cobra', name: 'Crimson Cobra', category: 'Classic', costCoins: 80, primaryRgb: [0.92, 0.15, 0.28], secondaryRgb: [0.28, 0.05, 0.12], bellyRgb: [0.98, 0.72, 0.58], metallic: 0.30, emissive: 0.10, patternType: 1 },
    { id: 'neon_cyber', name: 'Neon Cyberpulse', category: 'Neon', costCoins: 150, primaryRgb: [0.0, 0.90, 1.0], secondaryRgb: [1.0, 0.10, 0.72], bellyRgb: [0.15, 0.18, 0.32], metallic: 0.45, emissive: 0.55, patternType: 2 },
    { id: 'arctic_chrome', name: 'Arctic Chrome', category: 'Metallic', costCoins: 220, primaryRgb: [0.75, 0.90, 1.0], secondaryRgb: [0.32, 0.58, 0.85], bellyRgb: [0.92, 0.97, 1.0], metallic: 0.92, emissive: 0.12, patternType: 0 },
    { id: 'molten_magma', name: 'Molten Magma', category: 'Metallic', costCoins: 300, primaryRgb: [0.16, 0.12, 0.14], secondaryRgb: [1.0, 0.36, 0.05], bellyRgb: [1.0, 0.65, 0.15], metallic: 0.55, emissive: 0.62, patternType: 3 },
    { id: 'royal_gold', name: 'Imperial Gold', category: 'Golden', costCoins: 450, primaryRgb: [1.0, 0.80, 0.22], secondaryRgb: [0.68, 0.44, 0.08], bellyRgb: [1.0, 0.94, 0.68], metallic: 0.96, emissive: 0.18, patternType: 1 },
    { id: 'void_nebula', name: 'Void Nebula', category: 'Neon', costCoins: 600, primaryRgb: [0.58, 0.22, 0.98], secondaryRgb: [0.05, 0.92, 0.82], bellyRgb: [0.12, 0.08, 0.25], metallic: 0.65, emissive: 0.58, patternType: 3 },
  ],
  eyes: [
    { id: 'classic_reptile', name: 'Classic Gold', costCoins: 0, scleraRgb: [1, 0.96, 0.78], irisRgb: [0.08, 0.10, 0.12], glowStrength: 0.05 },
    { id: 'cyber_cyan', name: 'Cyber Cyan', costCoins: 60, scleraRgb: [0.85, 0.98, 1], irisRgb: [0.0, 0.85, 1.0], glowStrength: 0.65 },
    { id: 'crimson_fury', name: 'Crimson Fury', costCoins: 110, scleraRgb: [1, 0.85, 0.85], irisRgb: [1.0, 0.12, 0.24], glowStrength: 0.70 },
    { id: 'solar_gold', name: 'Solar Radiance', costCoins: 180, scleraRgb: [1, 0.98, 0.82], irisRgb: [1.0, 0.76, 0.10], glowStrength: 0.80 },
  ],
  accessories: [
    { id: 'none', name: 'None', costCoins: 0, rgb: [0.8, 0.8, 0.8] },
    { id: 'royal_crown', name: 'Royal Crown', costCoins: 140, rgb: [1.0, 0.82, 0.20] },
    { id: 'cyber_horns', name: 'Cyber Horns', costCoins: 200, rgb: [0.0, 0.90, 1.0] },
    { id: 'halo_ring', name: 'Solar Halo', costCoins: 260, rgb: [1.0, 0.90, 0.45] },
    { id: 'battle_crest', name: 'Apex Crest', costCoins: 320, rgb: [1.0, 0.25, 0.42] },
  ],
  trails: [
    { id: 'standard_spark', name: 'Emerald Spark', costCoins: 0, rgb: [0.0, 0.92, 0.65] },
    { id: 'neon_ribbon', name: 'Cyber Cyan', costCoins: 90, rgb: [0.0, 0.86, 1.0] },
    { id: 'golden_stardust', name: 'Golden Stardust', costCoins: 180, rgb: [1.0, 0.82, 0.22] },
    { id: 'plasma_magenta', name: 'Plasma Nova', costCoins: 240, rgb: [1.0, 0.18, 0.75] },
  ],
  skinById(id) { return this.skins.find((s) => s.id === id) || this.skins[0]; },
  eyeById(id) { return this.eyes.find((e) => e.id === id) || this.eyes[0]; },
  accessoryById(id) { return this.accessories.find((a) => a.id === id) || this.accessories[0]; },
  trailById(id) { return this.trails.find((t) => t.id === id) || this.trails[0]; },
};

export function modeById(id) { return GAME_MODES.find((m) => m.id === id) || GAME_MODES[0]; }
export function themeById(id) { return ARENA_THEMES.find((t) => t.id === id) || ARENA_THEMES[0]; }
export function difficultyById(id) { return AI_DIFFICULTIES.find((d) => d.id === id) || AI_DIFFICULTIES[1]; }
export function qualityById(id) { return GRAPHICS_QUALITIES.find((q) => q.id === id) || GRAPHICS_QUALITIES[2]; }

export function rgbToCss(rgb) {
  const r = Math.round(Math.max(0, Math.min(1, rgb[0])) * 255);
  const g = Math.round(Math.max(0, Math.min(1, rgb[1])) * 255);
  const b = Math.round(Math.max(0, Math.min(1, rgb[2])) * 255);
  return `rgb(${r}, ${g}, ${b})`;
}

const STORAGE_PROFILE_KEY = 'venom_profile_v1';
const STORAGE_SETTINGS_KEY = 'venom_settings_v1';
const STORAGE_SCORES_KEY = 'venom_scores_v1';

export class StorageRepo {
  static defaultProfile() {
    return {
      userId: 'web_player',
      displayName: 'VenomPlayer',
      totalCoins: 120,
      bestScore: 0,
      maxLength: 10,
      matchesPlayed: 0,
      wins: 0,
      equippedSkin: 'emerald_viper',
      equippedEye: 'classic_reptile',
      equippedAccessory: 'none',
      equippedTrail: 'standard_spark',
      unlockedSkins: ['emerald_viper'],
      unlockedEyes: ['classic_reptile'],
      unlockedAccessories: ['none'],
      unlockedTrails: ['standard_spark'],
    };
  }

  static defaultSettings() {
    return {
      musicVolume: 0.65,
      sfxVolume: 0.85,
      graphicsQuality: 'high',
      aiDifficulty: 'normal',
      floatingJoystick: true,
      hapticsEnabled: true,
    };
  }

  static loadProfile() {
    try {
      const raw = localStorage.getItem(STORAGE_PROFILE_KEY);
      if (!raw) return this.defaultProfile();
      return { ...this.defaultProfile(), ...JSON.parse(raw) };
    } catch {
      return this.defaultProfile();
    }
  }

  static saveProfile(profile) {
    try {
      localStorage.setItem(STORAGE_PROFILE_KEY, JSON.stringify(profile));
    } catch {
      // Ignore private browsing quota errors gracefully
    }
  }

  static loadSettings() {
    try {
      const raw = localStorage.getItem(STORAGE_SETTINGS_KEY);
      if (!raw) return this.defaultSettings();
      return { ...this.defaultSettings(), ...JSON.parse(raw) };
    } catch {
      return this.defaultSettings();
    }
  }

  static saveSettings(settings) {
    try {
      localStorage.setItem(STORAGE_SETTINGS_KEY, JSON.stringify(settings));
    } catch {
      // Ignore quota errors
    }
  }

  static loadLeaderboard() {
    try {
      const raw = localStorage.getItem(STORAGE_SCORES_KEY);
      if (!raw) return [];
      const parsed = JSON.parse(raw);
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      return [];
    }
  }

  static addLeaderboardEntry(entry) {
    try {
      const list = this.loadLeaderboard();
      list.push(entry);
      list.sort((a, b) => b.score - a.score);
      const trimmed = list.slice(0, 20);
      localStorage.setItem(STORAGE_SCORES_KEY, JSON.stringify(trimmed));
      return trimmed;
    } catch {
      return [];
    }
  }
}
