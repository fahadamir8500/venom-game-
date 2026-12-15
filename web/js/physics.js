// Venom Web - 3D Arena Simulation, Snake Spine Physics, and Smart AI Controller

import { COSMETIC_CATALOG, FOOD_TYPES, difficultyById, modeById, themeById } from './models.js';

export const TWO_PI = Math.PI * 2;

export const Math3D = {
  clamp(v, lo, hi) {
    return v < lo ? lo : v > hi ? hi : v;
  },
  lerp(a, b, t) {
    return a + (b - a) * t;
  },
  normalizeAngle(a) {
    let r = a % TWO_PI;
    if (r > Math.PI) r -= TWO_PI;
    if (r < -Math.PI) r += TWO_PI;
    return r;
  },
  angleDiff(from, to) {
    return this.normalizeAngle(to - from);
  },
  lerpAngle(from, to, t) {
    return this.normalizeAngle(from + this.angleDiff(from, to) * t);
  },
  directionToAngle(dx, dz) {
    return Math.atan2(dz, dx);
  },
  angleRadToYawDeg(angleRad) {
    return ((-angleRad * 180) / Math.PI) + 90;
  },
};

export class SnakeEntity {
  constructor(id, uid, name, isPlayer, skinId, eyeId, accessoryId, trailId) {
    this.id = id;
    this.uid = uid;
    this.name = name;
    this.isPlayer = isPlayer;
    this.skinId = skinId;
    this.eyeId = eyeId;
    this.accessoryId = accessoryId;
    this.trailId = trailId;

    this.headX = 0;
    this.headZ = 0;
    this.angle = 0;
    this.targetAngle = 0;
    this.speed = 6.6;
    this.mass = 5.0;
    this.score = 0;
    this.kills = 0;
    this.coinsCollected = 0;
    this.alive = true;
    this.boosting = false;
    this.wantsBoost = false;
    this.invulnTimer = 2.4;
    this.growPulse = 0;
    this.boostDropAccum = 0;
    this.boostParticleAccum = 0;
    this.aiDecisionTimer = 0;

    this.boundsCenterX = 0;
    this.boundsCenterZ = 0;
    this.boundsRadius = 2;

    this.pathHistory = [];
    this.totalArc = 0;
    this.segments = [];
  }

  get bodyRadius() {
    return Math3D.clamp(0.56 + this.mass * 0.0085, 0.56, 1.15);
  }

  get segmentCount() {
    return Math3D.clamp(7 + Math.floor(this.mass * 1.15), 7, 220);
  }

  get displayLength() {
    return Math.max(10, 10 + Math.floor(this.mass * 2.2));
  }

  canBoost() {
    return this.alive && this.mass > 3.6;
  }

  resetAt(x, z, initialAngle, startMass = 5.0) {
    this.headX = x;
    this.headZ = z;
    this.angle = initialAngle;
    this.targetAngle = initialAngle;
    this.speed = 6.6;
    this.mass = startMass;
    this.kills = 0;
    this.coinsCollected = 0;
    this.alive = true;
    this.boosting = false;
    this.wantsBoost = false;
    this.invulnTimer = 2.4;
    this.growPulse = 0;
    this.boostDropAccum = 0;
    this.boostParticleAccum = 0;

    this.pathHistory = [];
    this.totalArc = 0;
    const segs = this.segmentCount;
    const spacing = this.bodyRadius * 0.88;
    for (let i = segs; i >= 0; i--) {
      const d = i * spacing;
      const px = x - Math.cos(initialAngle) * d;
      const pz = z - Math.sin(initialAngle) * d;
      const arc = (segs - i) * spacing;
      this.pathHistory.push({ x: px, z: pz, arcLen: arc });
      this.totalArc = arc;
    }
    this.rebuildSegments(0);
  }

  recordHeadPosition() {
    const len = this.pathHistory.length;
    if (len === 0) {
      this.pathHistory.push({ x: this.headX, z: this.headZ, arcLen: 0 });
      return;
    }
    const last = this.pathHistory[len - 1];
    const dist = Math.hypot(this.headX - last.x, this.headZ - last.z);
    if (dist >= 0.14) {
      this.totalArc += dist;
      this.pathHistory.push({ x: this.headX, z: this.headZ, arcLen: this.totalArc });
      const maxNeededArc = this.segmentCount * this.bodyRadius * 1.15 + 8;
      while (this.pathHistory.length > 4 && (this.totalArc - this.pathHistory[0].arcLen) > maxNeededArc) {
        this.pathHistory.shift();
      }
    }
  }

  rebuildSegments(timeSec) {
    const count = this.segmentCount;
    while (this.segments.length < count) {
      this.segments.push({ x: 0, z: 0, radius: 0.5, angle: 0 });
    }
    if (this.segments.length > count) {
      this.segments.length = count;
    }

    const baseR = this.bodyRadius * (1 + this.growPulse * 0.12);
    const spacing = baseR * 0.88;

    let minX = Infinity;
    let maxX = -Infinity;
    let minZ = Infinity;
    let maxZ = -Infinity;

    let historyIdx = this.pathHistory.length - 1;
    const firstArc = this.pathHistory.length > 0 ? this.pathHistory[0].arcLen : 0;

    for (let i = 0; i < count; i++) {
      const targetArc = Math.max(firstArc, this.totalArc - i * spacing);
      while (historyIdx > 0 && this.pathHistory[historyIdx - 1].arcLen > targetArc) {
        historyIdx--;
      }
      const seg = this.segments[i];
      if (i === 0 || this.pathHistory.length < 2) {
        seg.x = this.headX;
        seg.z = this.headZ;
        seg.angle = this.angle;
      } else {
        const p1 = this.pathHistory[historyIdx];
        const p0 = historyIdx > 0 ? this.pathHistory[historyIdx - 1] : p1;
        const span = Math.max(0.0001, p1.arcLen - p0.arcLen);
        const t = Math3D.clamp((targetArc - p0.arcLen) / span, 0, 1);
        let sx = Math3D.lerp(p0.x, p1.x, t);
        let sz = Math3D.lerp(p0.z, p1.z, t);
        const segAngle = Math3D.directionToAngle(p1.x - p0.x, p1.z - p0.z);
        const tailRatio = i / count;
        const slitherAmp = baseR * 0.09 * tailRatio;
        const wave = Math.sin(timeSec * 4.8 - i * 0.55) * slitherAmp;
        sx += -Math.sin(segAngle) * wave;
        sz += Math.cos(segAngle) * wave;
        seg.x = sx;
        seg.z = sz;
        seg.angle = segAngle;
      }
      const tFrac = i / Math.max(1, count - 1);
      const taper = tFrac > 0.72 ? 1 - ((tFrac - 0.72) / 0.28) * 0.62 : 1;
      seg.radius = baseR * taper;
      if (seg.x < minX) minX = seg.x;
      if (seg.x > maxX) maxX = seg.x;
      if (seg.z < minZ) minZ = seg.z;
      if (seg.z > maxZ) maxZ = seg.z;
    }
    this.boundsCenterX = (minX + maxX) * 0.5;
    this.boundsCenterZ = (minZ + maxZ) * 0.5;
    this.boundsRadius = Math.hypot(maxX - this.boundsCenterX, maxZ - this.boundsCenterZ) + baseR + 0.5;
  }
}

const FEELER_ANGLES = [0, -0.40, 0.40, -0.88, 0.88, -1.45, 1.45, -2.20, 2.20];

export const AiController = {
  computeSteering(bot, allSnakes, foods, arenaRadius, difficulty, waveAggressionBoost = 0) {
    const lookahead = difficulty.lookaheadDist + bot.bodyRadius * 2.5;
    const effectiveAggression = Math3D.clamp(difficulty.aggression + waveAggressionBoost, 0, 1.2);
    const currentDistFromCenter = Math.hypot(bot.headX, bot.headZ);

    let bestClearAngle = bot.angle;
    let bestScore = -Infinity;
    let dangerAhead = false;

    for (let fIdx = 0; fIdx < FEELER_ANGLES.length; fIdx++) {
      const offset = FEELER_ANGLES[fIdx];
      const testAngle = Math3D.normalizeAngle(bot.angle + offset);
      const dx = Math.cos(testAngle);
      const dz = Math.sin(testAngle);

      let clearance = lookahead;
      const steps = 5;
      for (let s = 1; s <= steps; s++) {
        const d = (lookahead * s) / steps;
        const px = bot.headX + dx * d;
        const pz = bot.headZ + dz * d;
        if (Math.hypot(px, pz) > arenaRadius - 2.4) {
          clearance = Math.min(clearance, d * 0.7);
          if (Math.abs(offset) < 0.5) dangerAhead = true;
          break;
        }
      }

      for (let sIdx = 0; sIdx < allSnakes.length; sIdx++) {
        const other = allSnakes[sIdx];
        if (!other.alive || other.id === bot.id) continue;
        const segs = other.segments;
        const step = segs.length > 40 ? 2 : 1;
        for (let idx = 0; idx < segs.length; idx += step) {
          const seg = segs[idx];
          const sx = seg.x - bot.headX;
          const sz = seg.z - bot.headZ;
          const distSq = sx * sx + sz * sz;
          const limit = lookahead + 3;
          if (distSq < limit * limit) {
            const proj = sx * dx + sz * dz;
            if (proj > 0 && proj < lookahead) {
              const perpSq = distSq - proj * proj;
              const safeR = bot.bodyRadius + seg.radius + 1.3;
              if (perpSq < safeR * safeR) {
                clearance = Math.min(clearance, proj);
                if (Math.abs(offset) < 0.5 && proj < lookahead * 0.72) {
                  dangerAhead = true;
                }
              }
            }
          }
        }
      }

      const probeDist = Math.min(clearance, 5.5);
      const projX = bot.headX + dx * probeDist;
      const projZ = bot.headZ + dz * probeDist;
      const distFromCenter = Math.hypot(projX, projZ);
      const centerBonus = (1 - distFromCenter / arenaRadius) * 6.5;
      const outwardDot = currentDistFromCenter > 0.1
        ? (bot.headX * dx + bot.headZ * dz) / currentDistFromCenter
        : 0;
      const wallPenalty = (currentDistFromCenter > arenaRadius - 7.5 && outwardDot > 0)
        ? outwardDot * 14
        : 0;
      const straightBonus = (1 - Math.abs(offset) / 2.4) * 1.1;
      const rayScore = clearance * 2.2 + centerBonus + straightBonus - wallPenalty;

      if (rayScore > bestScore) {
        bestScore = rayScore;
        bestClearAngle = testAngle;
      }
    }

    if (dangerAhead) {
      const shouldBoost = bot.canBoost() && difficulty.id !== 'beginner' &&
        (Math.random() < difficulty.boostChance + 0.25);
      return [bestClearAngle, shouldBoost];
    }

    if (effectiveAggression > 0.55 && bot.mass > 7) {
      let targetPrey = null;
      let minPreyDist = 17;
      for (let i = 0; i < allSnakes.length; i++) {
        const other = allSnakes[i];
        if (!other.alive || other.id === bot.id) continue;
        const d = Math.hypot(other.headX - bot.headX, other.headZ - bot.headZ);
        if (d >= 4.5 && d <= minPreyDist) {
          minPreyDist = d;
          targetPrey = other;
        }
      }
      if (targetPrey) {
        const interceptX = targetPrey.headX + Math.cos(targetPrey.angle) * 5.2;
        const interceptZ = targetPrey.headZ + Math.sin(targetPrey.angle) * 5.2;
        if (Math.hypot(interceptX, interceptZ) < arenaRadius - 5) {
          const cutAngle = Math3D.directionToAngle(interceptX - bot.headX, interceptZ - bot.headZ);
          const boostCut = bot.canBoost() && Math.random() < difficulty.boostChance;
          return [cutAngle, boostCut];
        }
      }
    }

    let bestFoodAngle = bestClearAngle;
    let bestFoodScore = -Infinity;
    let chaseBoost = false;

    for (let i = 0; i < foods.length; i++) {
      const food = foods[i];
      if (food.eatenBySnakeId >= 0) continue;
      const dx = food.x - bot.headX;
      const dz = food.z - bot.headZ;
      const dist = Math.hypot(dx, dz);
      if (dist > 28) continue;

      let valueWeight = 1.2;
      if (food.type.id === 'GOLDEN_FRUIT') valueWeight = 5.5;
      else if (food.type.id === 'SNAKE_DROP') valueWeight = 3.6;
      else if (food.type.id === 'GOLD_COIN') valueWeight = 3.0;
      else if (food.type.id === 'ENERGY_ORB') valueWeight = 2.8;

      const foodAngle = Math3D.directionToAngle(dx, dz);
      const anglePenalty = Math.abs(Math3D.angleDiff(bot.angle, foodAngle)) * 1.4;
      const utility = (valueWeight * 12) / (dist + 2.2) - anglePenalty;
      if (utility > bestFoodScore) {
        bestFoodScore = utility;
        bestFoodAngle = foodAngle;
        chaseBoost = food.type.isRare && dist >= 4 && dist <= 14 && bot.canBoost() &&
          Math.random() < difficulty.boostChance;
      }
    }

    const probeX = bot.headX + Math.cos(bestFoodAngle) * 5;
    const probeZ = bot.headZ + Math.sin(bestFoodAngle) * 5;
    const finalAngle = Math.hypot(probeX, probeZ) > arenaRadius - 3.5 ? bestClearAngle : bestFoodAngle;
    return [finalAngle, chaseBoost];
  },
};

const BOT_NAMES = [
  'ApexViper', 'CyberBoa', 'NeonFang', 'TitanCobra', 'ShadowAdder',
  'SolarSerpent', 'FrostMamba', 'GoldPython', 'VenomStrike', 'NovaKrait',
  'VortexHydra', 'PixelTaipan', 'CrimsonRacer', 'ObsidianWyrm',
];

export class ArenaSimulation {
  constructor(arenaRadius = 62) {
    this.arenaRadius = arenaRadius;
    this.snakes = [];
    this.foods = [];
    this.particles = [];

    this.arenaTheme = themeById('classic_dark');
    this.gameMode = modeById('classic_survival');
    this.aiDifficulty = difficultyById('normal');

    this.timeSec = 0;
    this.matchElapsedSec = 0;
    this.matchEnded = false;
    this.isShowcaseMode = true;
    this.isPaused = false;

    this.nextEntityId = 1;
    this.nextFoodId = 1;
    this.playerId = -1;
    this.maxPlayerLength = 10;
    this.lastEndResult = null;

    this.steerAngleInput = null;
    this.boostInputHeld = false;
    this.soundCallbacks = null;

    this.startShowcase(this.arenaTheme);
  }

  startShowcase(theme) {
    this.arenaTheme = theme;
    this.isShowcaseMode = true;
    this.isPaused = false;
    this.matchEnded = false;
    this.lastEndResult = null;
    this.timeSec = 0;
    this.matchElapsedSec = 0;
    this.snakes = [];
    this.foods = [];
    this.particles = [];
    this.playerId = -1;

    for (let i = 0; i < 8; i++) {
      this.spawnAiSnake(i);
    }
    this.maintainFoodSupply();
  }

  startMatch({ mode, theme, difficulty, playerUid, playerName, skinId, eyeId, accessoryId, trailId }) {
    this.gameMode = mode;
    this.arenaTheme = theme;
    this.aiDifficulty = difficulty;
    this.isShowcaseMode = false;
    this.isPaused = false;
    this.matchEnded = false;
    this.lastEndResult = null;
    this.timeSec = 0;
    this.matchElapsedSec = 0;
    this.steerAngleInput = null;
    this.boostInputHeld = false;
    this.snakes = [];
    this.foods = [];
    this.particles = [];

    const player = new SnakeEntity(
      this.nextEntityId++,
      playerUid,
      playerName,
      true,
      skinId,
      eyeId,
      accessoryId,
      trailId
    );
    const spawnAng = Math.random() * TWO_PI;
    const spawnDist = 8;
    player.resetAt(Math.cos(spawnAng) * spawnDist, Math.sin(spawnAng) * spawnDist, spawnAng + Math.PI, 5.0);
    this.playerId = player.id;
    this.maxPlayerLength = player.displayLength;
    this.snakes.push(player);

    const botCount = mode.id === 'arena_battle' ? 10
      : mode.id === 'time_challenge' ? 9
        : mode.id === 'endless' ? 11 : 12;
    for (let i = 0; i < botCount; i++) {
      this.spawnAiSnake(i);
    }
    this.maintainFoodSupply();
  }

  spawnAiSnake(index) {
    const skin = COSMETIC_CATALOG.skins[index % COSMETIC_CATALOG.skins.length];
    const eye = COSMETIC_CATALOG.eyes[index % COSMETIC_CATALOG.eyes.length];
    const acc = COSMETIC_CATALOG.accessories[index % COSMETIC_CATALOG.accessories.length];
    const trail = COSMETIC_CATALOG.trails[index % COSMETIC_CATALOG.trails.length];

    const bot = new SnakeEntity(
      this.nextEntityId++,
      `ai_${index}`,
      BOT_NAMES[index % BOT_NAMES.length],
      false,
      skin.id,
      eye.id,
      acc.id,
      trail.id
    );
    const ang = Math.random() * TWO_PI;
    const dist = 16 + Math.random() * (this.arenaRadius - 26);
    const startMass = 4.5 + Math.random() * 7.5;
    bot.resetAt(Math.cos(ang) * dist, Math.sin(ang) * dist, ang + Math.PI + (Math.random() - 0.5), startMass);
    bot.aiDecisionTimer = (index % 6) * 0.02;
    bot.score = Math.floor(startMass * 15);
    this.snakes.push(bot);
  }

  step(rawDt) {
    if (this.isPaused || this.matchEnded) return;
    const dt = Math3D.clamp(rawDt, 0.001, 0.05);
    this.timeSec += dt;
    if (!this.isShowcaseMode) {
      this.matchElapsedSec += dt;
    }

    const waveBoost = this.gameMode.id === 'endless' ? Math.min(0.45, this.matchElapsedSec / 90) : 0;

    for (let i = 0; i < this.snakes.length; i++) {
      const snake = this.snakes[i];
      if (!snake.alive) continue;
      if (snake.invulnTimer > 0) snake.invulnTimer = Math.max(0, snake.invulnTimer - dt);
      if (snake.growPulse > 0) snake.growPulse = Math.max(0, snake.growPulse - dt * 3.5);

      if (snake.isPlayer) {
        if (this.steerAngleInput !== null) snake.targetAngle = this.steerAngleInput;
        snake.wantsBoost = this.boostInputHeld;
      } else {
        snake.aiDecisionTimer -= dt;
        if (snake.aiDecisionTimer <= 0) {
          snake.aiDecisionTimer = this.aiDifficulty.id === 'beginner' ? 0.22
            : this.aiDifficulty.id === 'normal' ? 0.14
              : this.aiDifficulty.id === 'advanced' ? 0.09 : 0.06;
          const [steer, boost] = AiController.computeSteering(
            snake,
            this.snakes,
            this.foods,
            this.arenaRadius,
            this.aiDifficulty,
            waveBoost
          );
          snake.targetAngle = steer;
          snake.wantsBoost = boost;
        }
      }

      const turnRate = snake.isPlayer ? 3.7 : 3.2 * this.aiDifficulty.turnMultiplier;
      const maxTurn = turnRate * dt;
      const diff = Math3D.angleDiff(snake.angle, snake.targetAngle);
      snake.angle = Math3D.normalizeAngle(snake.angle + Math3D.clamp(diff, -maxTurn, maxTurn));

      const actuallyBoosting = snake.wantsBoost && snake.canBoost();
      snake.boosting = actuallyBoosting;
      const speedScale = 1 + waveBoost * 0.16;
      const targetSpeed = (actuallyBoosting ? 12.2 : 6.6) * speedScale;
      const speedAlpha = 1 - Math.exp(-7.0 * dt);
      snake.speed = Math3D.lerp(snake.speed, targetSpeed, speedAlpha);

      if (actuallyBoosting) {
        snake.mass = Math.max(3.2, snake.mass - 0.65 * dt);
        snake.boostDropAccum += dt;
        if (snake.boostDropAccum >= 0.55) {
          snake.boostDropAccum = 0;
          const tail = snake.segments[snake.segments.length - 1];
          if (tail && this.foods.length < 220) {
            const skin = COSMETIC_CATALOG.skinById(snake.skinId);
            this.foods.push({
              id: this.nextFoodId++,
              type: FOOD_TYPES.ENERGY_ORB,
              x: tail.x,
              z: tail.z,
              bobPhase: Math.random() * TWO_PI,
              eatenBySnakeId: -1,
              eatProgress: 0,
              customRgb: skin.primaryRgb,
            });
          }
        }
        snake.boostParticleAccum += dt;
        if (snake.boostParticleAccum >= 0.032) {
          snake.boostParticleAccum = 0;
          this.emitBoostParticles(snake);
        }
      }

      snake.headX += Math.cos(snake.angle) * snake.speed * dt;
      snake.headZ += Math.sin(snake.angle) * snake.speed * dt;
      snake.recordHeadPosition();
      snake.rebuildSegments(this.timeSec);

      if (snake.isPlayer) {
        this.maxPlayerLength = Math.max(this.maxPlayerLength, snake.displayLength);
      }
    }

    this.updateFoods(dt);
    this.checkCollisions();
    this.updateParticles(dt);

    if (this.isShowcaseMode || this.gameMode.id === 'classic_survival' || this.gameMode.id === 'time_challenge' || this.gameMode.id === 'endless') {
      const targetBots = this.isShowcaseMode ? 8 : 11;
      let activeBots = 0;
      let deadBot = null;
      for (let i = 0; i < this.snakes.length; i++) {
        const s = this.snakes[i];
        if (!s.isPlayer) {
          if (s.alive) activeBots++;
          else if (!deadBot) deadBot = s;
        }
      }
      if (activeBots < targetBots && deadBot) {
        const ang = Math.random() * TWO_PI;
        const dist = 18 + Math.random() * (this.arenaRadius - 28);
        deadBot.resetAt(Math.cos(ang) * dist, Math.sin(ang) * dist, ang + Math.PI, 4.5 + Math.random() * 4);
        deadBot.score = Math.floor(deadBot.mass * 12);
      }
    }
    this.maintainFoodSupply();
    this.checkMatchEndConditions();
  }

  updateFoods(dt) {
    for (let i = this.foods.length - 1; i >= 0; i--) {
      const food = this.foods[i];
      if (food.eatenBySnakeId >= 0) {
        food.eatProgress += dt * 7.5;
        const eater = this.snakes.find((s) => s.id === food.eatenBySnakeId);
        if (eater) {
          const pull = Math.min(1, dt * 18);
          food.x = Math3D.lerp(food.x, eater.headX, pull);
          food.z = Math3D.lerp(food.z, eater.headZ, pull);
        }
        if (food.eatProgress >= 1) {
          this.foods.splice(i, 1);
        }
        continue;
      }

      for (let j = 0; j < this.snakes.length; j++) {
        const snake = this.snakes[j];
        if (!snake.alive) continue;
        const dx = food.x - snake.headX;
        const dz = food.z - snake.headZ;
        const distSq = dx * dx + dz * dz;
        const pickupR = snake.bodyRadius + food.type.radius + 0.78;
        const magnetR = pickupR * 1.85;
        if (distSq <= pickupR * pickupR) {
          food.eatenBySnakeId = snake.id;
          snake.mass = Math.min(210, snake.mass + food.type.massGain);
          snake.score += food.type.points;
          snake.growPulse = 1;
          if (food.type.coinReward > 0) {
            snake.coinsCollected += food.type.coinReward;
          }
          this.emitFoodParticles(food);
          if (snake.isPlayer) {
            this.maxPlayerLength = Math.max(this.maxPlayerLength, snake.displayLength);
            if (this.soundCallbacks) {
              if (food.type.id === 'GOLD_COIN') {
                this.soundCallbacks.onCoinPickup();
              } else {
                this.soundCallbacks.onEatFood(food.type.isRare);
              }
            }
          }
          break;
        } else if (distSq <= magnetR * magnetR) {
          const pullAlpha = Math.min(0.45, dt * 7.5);
          food.x = Math3D.lerp(food.x, snake.headX, pullAlpha);
          food.z = Math3D.lerp(food.z, snake.headZ, pullAlpha);
        }
      }
    }
  }

  checkCollisions() {
    for (let sIdx = 0; sIdx < this.snakes.length; sIdx++) {
      const snake = this.snakes[sIdx];
      if (!snake.alive || snake.invulnTimer > 0) continue;

      const distFromCenter = Math.hypot(snake.headX, snake.headZ);
      if (distFromCenter + snake.bodyRadius >= this.arenaRadius - 0.35) {
        this.killSnake(snake, null, 'Crashed into the arena barrier');
        continue;
      }

      for (let oIdx = 0; oIdx < this.snakes.length; oIdx++) {
        const other = this.snakes[oIdx];
        if (other.id === snake.id || !other.alive || other.invulnTimer > 0) continue;

        const bdx = snake.headX - other.boundsCenterX;
        const bdz = snake.headZ - other.boundsCenterZ;
        const broadLimit = other.boundsRadius + snake.bodyRadius;
        if (bdx * bdx + bdz * bdz > broadLimit * broadLimit) continue;

        const segs = other.segments;
        for (let i = 0; i < segs.length; i++) {
          const seg = segs[i];
          const dx = snake.headX - seg.x;
          const dz = snake.headZ - seg.z;
          const hitR = snake.bodyRadius * 0.78 + seg.radius * 0.78;
          if (dx * dx + dz * dz < hitR * hitR) {
            if (i === 0) {
              if (snake.mass < other.mass * 0.96) {
                this.killSnake(snake, other, `Outmatched in head-on clash with ${other.name}`);
              }
            } else {
              this.killSnake(snake, other, `Collided with ${other.name}`);
            }
            break;
          }
        }
        if (!snake.alive) break;
      }
    }
  }

  killSnake(victim, killer, reason) {
    if (!victim.alive) return;
    victim.alive = false;
    if (killer) {
      killer.kills += 1;
      killer.score += 150;
    }

    const skin = COSMETIC_CATALOG.skinById(victim.skinId);
    const segs = victim.segments;
    const dropStep = Math.max(1, Math.floor(segs.length / 26));
    for (let i = 0; i < segs.length && this.foods.length < 250; i += dropStep) {
      const seg = segs[i];
      const isCoin = i % 6 === 0;
      this.foods.push({
        id: this.nextFoodId++,
        type: isCoin ? FOOD_TYPES.GOLD_COIN : FOOD_TYPES.SNAKE_DROP,
        x: seg.x + (Math.random() - 0.5) * 0.6,
        z: seg.z + (Math.random() - 0.5) * 0.6,
        bobPhase: Math.random() * TWO_PI,
        eatenBySnakeId: -1,
        eatProgress: 0,
        customRgb: isCoin ? null : skin.primaryRgb,
      });
    }

    for (let p = 0; p < 28; p++) {
      const a = Math.random() * TWO_PI;
      const spd = 3 + Math.random() * 10;
      this.spawnParticle(
        victim.headX, 0.8, victim.headZ,
        Math.cos(a) * spd, 2.5 + Math.random() * 6, Math.sin(a) * spd,
        0.65 + Math.random() * 0.45,
        0.24 + Math.random() * 0.22,
        skin.primaryRgb[0], skin.primaryRgb[1], skin.primaryRgb[2]
      );
    }

    if (!this.isShowcaseMode && this.soundCallbacks) {
      this.soundCallbacks.onElimination(victim.isPlayer);
    }
    if (victim.isPlayer && !this.isShowcaseMode) {
      this.concludeMatch(false, reason);
    }
  }

  checkMatchEndConditions() {
    if (this.isShowcaseMode || this.matchEnded) return;
    const player = this.snakes.find((s) => s.id === this.playerId);
    if (!player) return;

    const dur = this.gameMode.durationSeconds;
    if (dur !== null && this.matchElapsedSec >= dur) {
      const ranked = [...this.snakes].sort((a, b) => b.score - a.score);
      const playerRank = ranked.findIndex((s) => s.id === player.id) + 1;
      const won = playerRank === 1 && player.alive;
      this.concludeMatch(
        won,
        won ? 'Time expired — You dominated the arena at #1!' : `Time expired — Finished #${playerRank}`
      );
      return;
    }

    if (this.gameMode.id === 'arena_battle') {
      const aliveRivals = this.snakes.filter((s) => !s.isPlayer && s.alive).length;
      if (aliveRivals === 0 && player.alive) {
        this.concludeMatch(true, 'All rival snakes eliminated — Arena Champion!');
      }
    }
  }

  concludeMatch(victory, reason) {
    if (this.matchEnded) return;
    this.matchEnded = true;
    const player = this.snakes.find((s) => s.id === this.playerId);
    const ranked = [...this.snakes].sort((a, b) => b.score - a.score);
    const rank = player ? Math.max(1, ranked.findIndex((s) => s.id === player.id) + 1) : 1;
    const finalScore = player ? player.score : 0;
    const bonusCoins = Math.floor(finalScore / 60) + (victory ? 50 : rank <= 3 ? 15 : 5);
    const totalCoins = (player ? player.coinsCollected : 0) + bonusCoins;

    if (victory) {
      if (this.soundCallbacks) this.soundCallbacks.onVictory();
      for (let i = 0; i < 42; i++) {
        const a = Math.random() * TWO_PI;
        const spd = 4 + Math.random() * 12;
        this.spawnParticle(
          player ? player.headX : 0, 1.5, player ? player.headZ : 0,
          Math.cos(a) * spd, 4 + Math.random() * 8, Math.sin(a) * spd,
          1.1, 0.25, 1.0, 0.82, 0.22
        );
      }
    }

    this.lastEndResult = {
      victory,
      finalScore,
      finalRank: rank,
      totalContenders: Math.max(1, this.snakes.length),
      maxLength: Math.max(this.maxPlayerLength, player ? player.displayLength : 10),
      survivalSeconds: Math.floor(this.matchElapsedSec),
      coinsEarned: totalCoins,
      kills: player ? player.kills : 0,
      reason,
    };
  }

  maintainFoodSupply() {
    const targetFoods = 135;
    while (this.foods.length < targetFoods) {
      const roll = Math.random();
      let type = FOOD_TYPES.GRAPES;
      if (roll < 0.035) type = FOOD_TYPES.GOLDEN_FRUIT;
      else if (roll < 0.09) type = FOOD_TYPES.GOLD_COIN;
      else if (roll < 0.16) type = FOOD_TYPES.ENERGY_ORB;
      else if (roll < 0.34) type = FOOD_TYPES.APPLE;
      else if (roll < 0.50) type = FOOD_TYPES.BANANA;
      else if (roll < 0.67) type = FOOD_TYPES.STRAWBERRY;
      else if (roll < 0.84) type = FOOD_TYPES.ORANGE;

      const ang = Math.random() * TWO_PI;
      const r = Math.sqrt(Math.random()) * (this.arenaRadius - 3.5);
      this.foods.push({
        id: this.nextFoodId++,
        type,
        x: Math.cos(ang) * r,
        z: Math.sin(ang) * r,
        bobPhase: Math.random() * TWO_PI,
        eatenBySnakeId: -1,
        eatProgress: 0,
        customRgb: null,
      });
    }
  }

  emitFoodParticles(food) {
    const count = food.type.isRare ? 14 : 7;
    for (let i = 0; i < count; i++) {
      const a = Math.random() * TWO_PI;
      const spd = 2 + Math.random() * 5;
      this.spawnParticle(
        food.x, 0.6, food.z,
        Math.cos(a) * spd, 1.8 + Math.random() * 3.5, Math.sin(a) * spd,
        0.45,
        food.type.isRare ? 0.18 : 0.13,
        food.type.primaryRgb[0], food.type.primaryRgb[1], food.type.primaryRgb[2]
      );
    }
  }

  emitBoostParticles(snake) {
    const tail = snake.segments[snake.segments.length - 1];
    if (!tail) return;
    const trail = COSMETIC_CATALOG.trailById(snake.trailId);
    for (let i = 0; i < 2; i++) {
      this.spawnParticle(
        tail.x + (Math.random() - 0.5) * 0.5,
        0.45 + Math.random() * 0.3,
        tail.z + (Math.random() - 0.5) * 0.5,
        -Math.cos(snake.angle) * 2.5 + (Math.random() - 0.5) * 1.5,
        0.6 + Math.random() * 1.4,
        -Math.sin(snake.angle) * 2.5 + (Math.random() - 0.5) * 1.5,
        0.38,
        0.20,
        trail.rgb[0], trail.rgb[1], trail.rgb[2]
      );
    }
  }

  spawnParticle(x, y, z, vx, vy, vz, maxLife, size, r, g, b) {
    if (this.particles.length >= 300) return;
    this.particles.push({ x, y, z, vx, vy, vz, life: maxLife, maxLife, size, r, g, b });
  }

  updateParticles(dt) {
    for (let i = this.particles.length - 1; i >= 0; i--) {
      const p = this.particles[i];
      p.life -= dt;
      if (p.life <= 0) {
        this.particles.splice(i, 1);
      } else {
        p.x += p.vx * dt;
        p.y += p.vy * dt;
        p.z += p.vz * dt;
        p.vy -= 6.5 * dt;
        if (p.y < 0.08) p.y = 0.08;
      }
    }
  }

  buildHudSnapshot() {
    const player = this.snakes.find((s) => s.id === this.playerId) || this.snakes[0] || null;
    const ranked = this.snakes
      .filter((s) => s.alive || s.id === this.playerId)
      .sort((a, b) => b.score - a.score);
    const playerRank = player ? Math.max(1, ranked.findIndex((s) => s.id === player.id) + 1) : 1;

    const topEntries = ranked.slice(0, 5).map((s) => ({
      uid: s.uid,
      name: s.name,
      score: s.score,
      length: s.displayLength,
      isPlayer: s.id === this.playerId,
    }));

    const minimapDots = [];
    for (let i = 0; i < this.snakes.length; i++) {
      const s = this.snakes[i];
      if (!s.alive) continue;
      minimapDots.push({
        normX: Math3D.clamp(s.headX / this.arenaRadius, -1, 1),
        normZ: Math3D.clamp(s.headZ / this.arenaRadius, -1, 1),
        isPlayer: s.id === this.playerId,
        isRareFood: false,
        color: s.id === this.playerId ? '#00E5A3' : '#FF4D6D',
      });
    }
    for (let i = 0; i < this.foods.length; i++) {
      const f = this.foods[i];
      if (f.type.id === 'GOLDEN_FRUIT') {
        minimapDots.push({
          normX: Math3D.clamp(f.x / this.arenaRadius, -1, 1),
          normZ: Math3D.clamp(f.z / this.arenaRadius, -1, 1),
          isPlayer: false,
          isRareFood: true,
          color: '#FFC845',
        });
      }
    }

    const distWall = player ? this.arenaRadius - Math.hypot(player.headX, player.headZ) : this.arenaRadius;
    const dur = this.gameMode.durationSeconds;
    const remaining = dur !== null ? Math.max(0, dur - Math.floor(this.matchElapsedSec)) : null;

    return {
      score: player ? player.score : 0,
      length: player ? player.displayLength : 10,
      maxLength: this.maxPlayerLength,
      coinsCollected: player ? player.coinsCollected : 0,
      kills: player ? player.kills : 0,
      playerRank,
      totalSnakes: Math.max(1, ranked.length),
      leaderboard: topEntries,
      minimapDots,
      boostFraction: player ? Math3D.clamp((player.mass - 3.6) / 20, 0, 1) : 0,
      isBoosting: player ? player.boosting : false,
      nearWallDanger: !!(player && player.alive && distWall < 7.5),
      elapsedSeconds: Math.floor(this.matchElapsedSec),
      remainingSeconds: remaining,
      matchResult: this.lastEndResult,
      playerAlive: player ? player.alive : false,
    };
  }

  getCameraTarget() {
    const target = this.isShowcaseMode
      ? this.snakes.find((s) => s.alive)
      : (this.snakes.find((s) => s.id === this.playerId) || this.snakes.find((s) => s.alive));
    if (!target) return { x: 0, z: 0, mass: 5, boosting: false };
    return { x: target.headX, z: target.headZ, mass: target.mass, boosting: target.boosting };
  }
}
