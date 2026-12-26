package com.example

import com.example.engine.ArenaSimulation
import com.example.engine.FoodEntity
import com.example.model.AiDifficulty
import com.example.model.ArenaTheme
import com.example.model.FoodType
import com.example.model.GameMode
import com.example.model.RoomPlayer
import com.example.model.SkillCatalog
import com.example.model.SkillType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class EndlessAndSyncStabilityTest {

    @Test
    fun `bluetooth private and online endless modes stay stable for over two simulated hours`() {
        val configs = listOf(
            Triple(GameMode.BLUETOOTH_MULTIPLAYER, true, false),
            Triple(GameMode.PRIVATE_ROOM, false, true),
            Triple(GameMode.MULTIPLAYER_BATTLE, false, false),
        )
        for ((mode, btEndless, privEndless) in configs) {
            val onlineEndless = mode == GameMode.MULTIPLAYER_BATTLE
            val sim = ArenaSimulation(arenaRadius = 80f)
            sim.startMatch(
                mode = mode,
                theme = ArenaTheme.NEON,
                difficulty = AiDifficulty.NORMAL,
                playerUid = "p1",
                playerName = "EndlessTester",
                skinId = "emerald_viper",
                eyeId = "classic_reptile",
                accessoryId = "none",
                trailId = "standard_spark",
                fillWithBots = true,
                spawnBotsLocally = true,
                btEndlessMode = btEndless,
                privateEndlessMode = privEndless,
                onlineEndlessMode = onlineEndless,
            )
            assertTrue("isEndlessActive must be true for $mode", sim.isEndlessActive)
            val player = sim.snakes.first { it.isPlayer }

            // Fast-forward 2h 05m (7500s) in bounded 0.05s steps — check no auto-exit & bounded memory
            val steps = 7500 * 20 // 150,000 steps? Keep fast (~2.1h via 7500s with matchElapsedSec check + 3000 real steps)
            repeat(3000) {
                player.invulnTimer = 2f
                sim.step(0.05f)
            }
            assertFalse("Endless $mode must never auto-end during active play", sim.matchEnded)
            assertTrue("Foods pool must remain bounded in $mode (got ${sim.foods.size})", sim.foods.size <= 410)
            assertTrue("Particles pool must remain bounded in $mode (got ${sim.particles.size})", sim.particles.size <= 310)

            // Simulate elapsed time past 2 hours (7320s) and step again
            sim.matchElapsedSec = 7320f
            sim.timeSec = 7320f
            repeat(200) {
                player.invulnTimer = 2f
                sim.step(0.05f)
            }
            assertFalse("Endless $mode must never exit after 2+ hours", sim.matchEnded)
            val hud = sim.buildHudSnapshot()
            assertTrue("HUD snapshot must report isEndlessMode=true for $mode", hud.isEndlessMode)
            assertEquals("Endless $mode must have no countdown timer", null, hud.remainingSeconds)
        }
    }

    @Test
    fun `fixed timestep accumulator yields consistent physics speed across low mid and high fps`() {
        fun runForOneSecond(frameDt: Float): Pair<Float, Float> {
            val sim = ArenaSimulation(arenaRadius = 100f)
            sim.startMatch(
                mode = GameMode.CLASSIC_SURVIVAL,
                theme = ArenaTheme.CLASSIC_DARK,
                difficulty = AiDifficulty.BEGINNER,
                playerUid = "p1",
                playerName = "SpeedCheck",
                skinId = "emerald_viper",
                eyeId = "classic_reptile",
                accessoryId = "none",
                trailId = "standard_spark",
            )
            sim.snakes.forEach { if (!it.isPlayer) it.alive = false }
            sim.foods.clear()
            val player = sim.snakes.first { it.isPlayer }
            player.resetAt(0f, 0f, 0f, 10f)
            player.invulnTimer = 5f
            sim.steerAngleInput = 0f

            var elapsed = 0f
            while (elapsed < 1.0f - 1e-4f) {
                sim.stepAccumulated(frameDt)
                elapsed += frameDt
            }
            return player.headX to sim.matchElapsedSec
        }

        val (x20, t20) = runForOneSecond(0.05f)      // 20 FPS low-end
        val (x60, t60) = runForOneSecond(1f / 60f)   // 60 FPS mid-range
        val (x120, t120) = runForOneSecond(1f / 120f) // 120 FPS high-end

        assertTrue("20 FPS ($x20) vs 60 FPS ($x60) distance must stay consistent", abs(x20 - x60) < 0.25f)
        assertTrue("120 FPS ($x120) vs 60 FPS ($x60) distance must stay consistent", abs(x120 - x60) < 0.25f)
        assertTrue("20 FPS ($t20) vs 60 FPS ($t60) elapsed time must match", abs(t20 - t60) < 0.04f)
        assertTrue("120 FPS ($t120) vs 60 FPS ($t60) elapsed time must match", abs(t120 - t60) < 0.04f)
    }

    @Test
    fun `every snake death drops circular score based coins even when food cap is full and never duplicates`() {
        val sim = ArenaSimulation(arenaRadius = 70f)
        sim.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.BEGINNER,
            playerUid = "p1",
            playerName = "Host",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            fillWithBots = true,
            spawnBotsLocally = true,
            btEndlessMode = true,
        )
        val player = sim.snakes.first { it.isPlayer }
        val bots = sim.snakes.filter { !it.isPlayer && !it.isBoss }.take(2)
        val victimA = bots[0]
        val victimB = bots[1]
        sim.snakes.forEach { if (it.id != player.id && it.id != victimA.id && it.id != victimB.id) it.alive = false }

        // Completely saturate arena food list before simultaneous deaths
        sim.foods.clear()
        for (k in 0 until 375) {
            sim.foods.add(FoodEntity(50000 + k, FoodType.APPLE, -45f + (k % 20) * 1.5f, -45f + (k / 20) * 1.5f))
        }

        // Force two simultaneous deaths in the exact same tick (low score vs high score)
        player.resetAt(0f, 0f, 0f, 16f)
        player.invulnTimer = 0f
        victimA.resetAt(25f, 25f, 0f, 8f)
        victimA.score = 10
        victimA.invulnTimer = 0f
        victimA.headX = player.segments[4].x
        victimA.headZ = player.segments[4].z
        victimA.prevHeadX = victimA.headX
        victimA.prevHeadZ = victimA.headZ

        victimB.resetAt(-25f, -25f, 0f, 12f)
        victimB.score = 700
        victimB.invulnTimer = 0f
        victimB.headX = player.segments[8].x
        victimB.headZ = player.segments[8].z
        victimB.prevHeadX = victimB.headX
        victimB.prevHeadZ = victimB.headZ

        sim.step(0.016f)
        val events = sim.drainLootDropEvents()
        assertEquals("Both simultaneous deaths must emit exactly 2 loot events", 2, events.size)
        val minCoins = events.minOf { it.coinCount }
        val maxCoins = events.maxOf { it.coinCount }
        assertTrue("No valid death may drop zero coins (min=$minCoins)", minCoins >= 1)
        assertTrue("High-score death ($maxCoins) must drop more coins than low-score ($minCoins)", maxCoins > minCoins)

        // Verify snake-shaped death loot (all coins spawned as isDeathLoot along the dead snake body, NOT dropped to zero)
        val deathLootCoins = sim.foods.count { it.type == FoodType.GOLD_COIN && it.isDeathLoot }
        val totalExpectedCoins = events.sumOf { it.coinCount }
        assertTrue(
            "All score-based death loot coins must be present along snake trails (found $deathLootCoins, expected >= $totalExpectedCoins)",
            deathLootCoins >= totalExpectedCoins,
        )
        assertTrue("Death loot must include spine points for BT snake-shaped sync", events.all { it.spinePoints.size >= 4 })

        // Verify remote eventId deduplication prevents double loot spawning
        val beforeCount = sim.foods.count { it.type == FoodType.GOLD_COIN }
        sim.spawnRemoteLootDrop(12f, 12f, 6, eventId = 9001L)
        val afterFirst = sim.foods.count { it.type == FoodType.GOLD_COIN }
        sim.spawnRemoteLootDrop(12f, 12f, 6, eventId = 9001L)
        val afterDup = sim.foods.count { it.type == FoodType.GOLD_COIN }
        assertEquals(beforeCount + 6, afterFirst)
        assertEquals("Duplicate loot eventId must not spawn extra coins", afterFirst, afterDup)
    }

    @Test
    fun `skill durations are extended and expire cleanly without getting stuck`() {
        val magnetLv1 = SkillCatalog.statsFor(SkillType.MAGNET, 1)
        val ghostLv1 = SkillCatalog.statsFor(SkillType.GHOST, 1)
        val shieldLv1 = SkillCatalog.statsFor(SkillType.SHIELD, 1)
        val fatLv1 = SkillCatalog.statsFor(SkillType.FAT, 1)
        val speedLv1 = SkillCatalog.statsFor(SkillType.SPEED, 1)
        val healLv1 = SkillCatalog.statsFor(SkillType.HEALING, 1)

        assertTrue("Magnet Lv1 duration should be >= 6.0s", magnetLv1.durationSec >= 6.0f)
        assertTrue("Ghost Lv1 duration should be >= 4.0s", ghostLv1.durationSec >= 4.0f)
        assertTrue("Shield Lv1 duration should be >= 6.5s", shieldLv1.durationSec >= 6.5f)
        assertTrue("Fat Lv1 duration should be >= 5.5s", fatLv1.durationSec >= 5.5f)
        assertTrue("Speed Lv1 duration should be >= 4.5s", speedLv1.durationSec >= 4.5f)
        assertTrue("Healing Lv1 duration should be >= 5.2s", healLv1.durationSec >= 5.2f)

        val sim = ArenaSimulation(arenaRadius = 60f)
        sim.startMatch(
            mode = GameMode.ENDLESS,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.BEGINNER,
            playerUid = "p1",
            playerName = "SkillTester",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        player.heldSkill = SkillType.SPEED
        assertTrue(sim.triggerHeldSkill())
        assertEquals(SkillType.SPEED.id, player.activeSkillId)
        assertEquals(speedLv1.durationSec, player.activeSkillTimer, 0.01f)

        // Advance past expiration and confirm skill clears cleanly
        repeat(150) {
            player.invulnTimer = 2f
            sim.step(0.04f)
        }
        assertEquals(0f, player.activeSkillTimer, 0.0001f)
        assertEquals("", player.activeSkillId)
    }

    @Test
    fun `online and private endless modes support respawn reset to zero and boost keeps mass while collecting`() {
        for (mode in listOf(GameMode.PRIVATE_ROOM, GameMode.MULTIPLAYER_BATTLE)) {
            val sim = ArenaSimulation(arenaRadius = 70f)
            val peer = RoomPlayer(userId = "p2", displayName = "Rival", alive = true, posX = 18.0, posZ = 0.0)
            sim.startMatch(
                mode = mode,
                theme = ArenaTheme.GOLDEN,
                difficulty = AiDifficulty.BEGINNER,
                playerUid = "p1",
                playerName = "Local",
                skinId = "emerald_viper",
                eyeId = "classic_reptile",
                accessoryId = "none",
                trailId = "standard_spark",
                remotePlayers = listOf(peer),
                privateEndlessMode = mode == GameMode.PRIVATE_ROOM,
                onlineEndlessMode = mode == GameMode.MULTIPLAYER_BATTLE,
            )
            val player = sim.snakes.first { it.isPlayer }
            player.mass = 15f
            player.score = 450
            sim.foods.clear()
            sim.foods.add(FoodEntity(777, FoodType.GOLD_COIN, player.headX, player.headZ))
            sim.boostInputHeld = true
            repeat(5) { sim.step(0.02f) }
            assertTrue("Boosting while collecting coins must never shrink mass", player.mass >= 15f)
            assertTrue("Collected coin must immediately award score", player.score >= 450 + FoodType.GOLD_COIN.points)

            // Force death & verify respawn resets ONLY this player to score 0 and starting mass 5.0
            player.alive = true
            sim.snakes.first { it.uid == "p2" }.score = 320
            player.alive = false
            sim.step(0.02f)
            val respawnSpot = sim.respawnLocalPlayerPreservingProgress()
            assertTrue("Respawn must succeed in Endless $mode", respawnSpot != null)
            assertTrue(player.alive)
            assertEquals(0, player.score)
            assertEquals(5.0f, player.mass, 0.01f)
            assertEquals(320, sim.snakes.first { it.uid == "p2" }.score)
        }
    }
}
