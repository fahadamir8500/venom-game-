package com.example

import com.example.audio.SoundEngine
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinalUpdateVerificationTest {

    @Test
    fun `ai snakes spawn in every supported game mode`() {
        val modes = listOf(
            GameMode.CLASSIC_SURVIVAL,
            GameMode.ARENA_BATTLE,
            GameMode.TIME_CHALLENGE,
            GameMode.ENDLESS,
            GameMode.MULTIPLAYER_BATTLE,
            GameMode.PRIVATE_ROOM,
            GameMode.BLUETOOTH_MULTIPLAYER,
        )
        for (mode in modes) {
            val sim = ArenaSimulation(arenaRadius = 80f)
            sim.startMatch(
                mode = mode,
                theme = ArenaTheme.CLASSIC_DARK,
                difficulty = AiDifficulty.NORMAL,
                playerUid = "p1",
                playerName = "Host",
                skinId = "emerald_viper",
                eyeId = "classic_reptile",
                accessoryId = "none",
                trailId = "standard_spark",
                fillWithBots = true,
                spawnBotsLocally = true,
                btEndlessMode = mode == GameMode.BLUETOOTH_MULTIPLAYER,
                privateEndlessMode = mode == GameMode.PRIVATE_ROOM,
            )
            val normalAiCount = sim.snakes.count { !it.isPlayer && !it.isHumanOpponent && !it.isBoss }
            val bossCount = sim.snakes.count { it.isBoss }
            assertTrue("Expected AI snakes in $mode, got $normalAiCount", normalAiCount >= 5)
            assertEquals("Expected exactly 1 Boss in $mode", 1, bossCount)
        }
    }

    @Test
    fun `boss uses cooldown skills while normal ai snakes never use skills`() {
        val sim = ArenaSimulation(arenaRadius = 85f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.NEON,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Tester",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        val boss = sim.snakes.first { it.isBoss }
        val normalBots = sim.snakes.filter { !it.isPlayer && !it.isBoss }
        assertTrue(normalBots.isNotEmpty())

        var bossSkillSeen = false
        for (i in 0 until 320) {
            sim.foods.clear()
            player.invulnTimer = 2f // keep match running for deterministic skill observation
            boss.invulnTimer = 2f // keep boss alive for deterministic skill observation
            sim.step(0.04f)
            if (boss.activeSkillTimer > 0f && boss.activeSkillId.isNotBlank()) {
                bossSkillSeen = true
            }
            for (bot in normalBots) {
                assertNull("Normal AI must never hold a player skill", bot.heldSkill)
                assertEquals("Normal AI must never activate a skill", "", bot.activeSkillId)
                assertEquals(0f, bot.activeSkillTimer, 0.0001f)
            }
        }
        assertTrue("Boss should activate at least one Boss ability over ~12.8s", bossSkillSeen)
    }

    @Test
    fun `collected food disappears immediately and never double collects`() {
        val sim = ArenaSimulation(arenaRadius = 60f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.GOLDEN,
            difficulty = AiDifficulty.BEGINNER,
            playerUid = "p1",
            playerName = "Tester",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        sim.foods.clear()
        val startScore = player.score
        val startCoins = player.coinsCollected
        val coin = FoodEntity(8801, FoodType.GOLD_COIN, player.headX, player.headZ)
        sim.foods.add(coin)

        // Single simulation tick must collect & remove immediately
        sim.step(0.02f)

        assertTrue("Collected coin must be removed immediately from arena foods", sim.foods.none { it.id == 8801 })
        assertEquals(startScore + FoodType.GOLD_COIN.points, player.score)
        assertEquals(startCoins + FoodType.GOLD_COIN.coinReward, player.coinsCollected)

        // Subsequent ticks must not double credit
        repeat(10) {
            sim.foods.clear()
            sim.step(0.02f)
        }
        assertEquals(startScore + FoodType.GOLD_COIN.points, player.score)
        assertEquals(startCoins + FoodType.GOLD_COIN.coinReward, player.coinsCollected)
    }

    @Test
    fun `score based coin loot scales with victim score and boss drops high reward`() {
        val lowScoreCoins = measureDroppedCoinsOnKill(score = 40, isBoss = false)
        val highScoreCoins = measureDroppedCoinsOnKill(score = 850, isBoss = false)
        val bossCoins = measureDroppedCoinsOnKill(score = 500, isBoss = true)

        assertTrue("High-score snake ($highScoreCoins) must drop more coins than low-score ($lowScoreCoins)", highScoreCoins > lowScoreCoins)
        assertTrue("Boss ($bossCoins) must drop high coin reward", bossCoins >= 12)
    }

    private fun measureDroppedCoinsOnKill(score: Int, isBoss: Boolean): Int {
        val sim = ArenaSimulation(arenaRadius = 60f)
        sim.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.BEGINNER,
            playerUid = "p1",
            playerName = "Slayer",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            fillWithBots = true,
            spawnBotsLocally = true,
            btEndlessMode = false,
        )
        val player = sim.snakes.first { it.isPlayer }
        val victim = if (isBoss) sim.snakes.first { it.isBoss } else sim.snakes.first { !it.isPlayer && !it.isBoss }
        // Park everyone else far away so no stray collisions interfere
        sim.snakes.forEach { if (it.id != player.id && it.id != victim.id) it.alive = false }
        sim.foods.clear()

        player.resetAt(0f, 0f, 0f, 12f)
        player.invulnTimer = 0f // must be tangible so victim collides with player's body
        victim.resetAt(25f, 25f, 0f, if (isBoss) 14f else 9f)
        victim.invulnTimer = 0f
        victim.score = score
        val targetSeg = player.segments[4]
        victim.headX = targetSeg.x
        victim.headZ = targetSeg.z
        victim.prevHeadX = targetSeg.x
        victim.prevHeadZ = targetSeg.z

        sim.step(0.016f)
        assertTrue("Player must remain alive in loot drop measurement", player.alive)
        assertFalse("Victim must be eliminated in loot drop measurement", victim.alive)
        val lootEvents = sim.drainLootDropEvents()
        assertTrue("Killing a snake must emit a score-based coin loot event", lootEvents.isNotEmpty())
        return lootEvents.sumOf { it.coinCount }
    }

    @Test
    fun `boss defeat announces dynamic boss name and sets slayer badge state`() {
        val sim = ArenaSimulation(arenaRadius = 60f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.BEGINNER,
            playerUid = "p1",
            playerName = "Slayer",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        val boss = sim.snakes.first { it.isBoss }
        val expectedBossShortName = boss.name.removePrefix("BOSS ").trim().uppercase()
        sim.snakes.forEach { if (it.id != player.id && it.id != boss.id) it.alive = false }

        player.resetAt(0f, 0f, 0f, 16f)
        player.invulnTimer = 0f
        val targetSeg = player.segments[4]
        boss.resetAt(targetSeg.x, targetSeg.z, 1.57f, 14f)
        boss.invulnTimer = 0f
        boss.prevHeadX = targetSeg.x
        boss.prevHeadZ = targetSeg.z

        sim.step(0.016f)

        val hud = sim.buildHudSnapshot()
        assertFalse("Defeated original boss must stay eliminated", boss.alive)
        assertFalse("Defeated original boss must lose Boss title", boss.isBoss)
        assertTrue("Killer must receive Boss title", player.isBoss)
        assertTrue("Transferred Boss should be alive", hud.bossAlive)
        assertEquals(player.uid, hud.bossSlayerUid)
        assertEquals(expectedBossShortName, hud.bossDefeatedName)
        assertEquals("Slayer Defeated the BOSS!", hud.bossDefeatedBannerText)
        assertTrue(hud.bossDefeatedLabelActive)
    }

    @Test
    fun `boost drains energy without shrinking mass and recharges when released`() {
        val sim = ArenaSimulation(arenaRadius = 80f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.BEGINNER,
            playerUid = "p1",
            playerName = "Runner",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        player.mass = 18f
        val startLength = player.displayLength
        sim.foods.clear()

        sim.boostInputHeld = true
        repeat(40) {
            sim.foods.clear()
            sim.step(0.03f)
        }
        val drainedEnergy = player.boostEnergy
        assertEquals("Mass must never decrease during boost", 18f, player.mass, 0.0001f)
        assertEquals("Length must never decrease during boost", startLength, player.displayLength)
        assertTrue("Boost energy must drain below 100 ($drainedEnergy)", drainedEnergy < 85f)

        sim.boostInputHeld = false
        repeat(40) {
            sim.foods.clear()
            sim.step(0.03f)
        }
        assertTrue("Boost energy must recharge after releasing boost (${player.boostEnergy} > $drainedEnergy)", player.boostEnergy > drainedEnergy)
    }

    @Test
    fun `private room endless mode has no timer and stays stable past 2 hours`() {
        val sim = ArenaSimulation(arenaRadius = 90f)
        sim.startMatch(
            mode = GameMode.PRIVATE_ROOM,
            theme = ArenaTheme.SPACE,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Host",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            privateEndlessMode = true,
        )
        assertNull("Private Room Endless must have null remainingSeconds", sim.buildHudSnapshot().remainingSeconds)

        // Simulate past 2 hours of match time (7300s) without auto-ending or overflowing pools
        sim.matchElapsedSec = 7300f
        sim.timeSec = 7300f
        repeat(20) { sim.step(0.04f) }

        assertFalse("Private Room Endless must never auto-end on time", sim.matchEnded)
        assertNull(sim.buildHudSnapshot().remainingSeconds)
        assertTrue("Foods pool must remain bounded (${sim.foods.size})", sim.foods.size <= 350)
        assertTrue("Particles pool must remain bounded (${sim.particles.size})", sim.particles.size <= 320)
    }

    @Test
    fun `remote human player keeps collision active after packet snap in 4 player match`() {
        val sim = ArenaSimulation(arenaRadius = 80f)
        val remotes = listOf(
            RoomPlayer(userId = "p2", displayName = "Two", posX = 12.0, posZ = 0.0, alive = true, length = 40L),
            RoomPlayer(userId = "p3", displayName = "Three", posX = -12.0, posZ = 0.0, alive = true, length = 40L),
            RoomPlayer(userId = "p4", displayName = "Four", posX = 0.0, posZ = 12.0, alive = true, length = 40L),
        )
        sim.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Host",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            remotePlayers = remotes,
            fillWithBots = true,
            spawnBotsLocally = true,
            btEndlessMode = true,
        )
        // Advance past spawn invulnerability
        sim.matchElapsedSec = 5.0f
        sim.snakes.forEach { it.invulnTimer = 0f }

        val p2 = sim.snakes.first { it.uid == "p2" && it.isHumanOpponent }
        // Simulate a >16-unit packet-loss snap on remote player p2
        val snappedRemotes = remotes.map {
            if (it.userId == "p2") it.copy(posX = 35.0, posZ = 0.0, angle = 0.0, alive = true) else it
        }
        sim.syncRemotePlayers("p1", snappedRemotes)
        assertEquals("Packet-loss snap must NOT grant spawn invulnerability", 0f, p2.invulnTimer, 0.0001f)

        // Drive an AI bot straight into snapped human player p2's body
        val aiBot = sim.snakes.first { !it.isPlayer && !it.isHumanOpponent && !it.isBoss }
        aiBot.invulnTimer = 0f
        aiBot.score = 420
        aiBot.mass = 12f
        val bodySeg = p2.segments[3]
        aiBot.headX = bodySeg.x
        aiBot.headZ = bodySeg.z
        aiBot.prevHeadX = bodySeg.x - 1.5f
        aiBot.prevHeadZ = bodySeg.z
        sim.step(0.016f)

        // In BT Endless, an eliminated AI snake drops loot and immediately respawns reset to 0 score & 5.0 mass
        val lootEvents = sim.drainLootDropEvents()
        assertTrue("Colliding AI must have been eliminated and dropped coin loot", lootEvents.isNotEmpty())
        assertEquals("Respawned AI in BT Endless must reset score to 0", 0, aiBot.score)
        assertEquals("Respawned AI in BT Endless must reset mass to 5.0f", 5.0f, aiBot.mass, 0.001f)
        assertTrue("Remote human player p2 must remain alive", p2.alive)
    }

    @Test
    fun `skill upgrades strictly improve stats across every level`() {
        for (skill in SkillCatalog.equippableSkills) {
            var prev = SkillCatalog.statsFor(skill, 1)
            for (lvl in 2..SkillCatalog.MAX_LEVEL) {
                val cur = SkillCatalog.statsFor(skill, lvl)
                assertTrue("$skill duration should rise at lv $lvl", cur.durationSec > prev.durationSec)
                assertTrue("$skill cooldown should drop at lv $lvl", cur.cooldownSec < prev.cooldownSec)
                if (skill == SkillType.SCORE_5X) {
                    assertEquals("SCORE_5X power must stay 5x at lv $lvl", 5.0f, cur.powerMultiplier, 0.001f)
                } else {
                    assertTrue("$skill power should rise at lv $lvl", cur.powerMultiplier > prev.powerMultiplier)
                }
                prev = cur
            }
            assertNotNull(SkillCatalog.upgradeCostCoins(skill, 0))
            assertNull(SkillCatalog.upgradeCostCoins(skill, SkillCatalog.MAX_LEVEL))
        }
    }

    @Test
    fun `sound engine handles rapid simultaneous eliminations safely`() {
        val engine = SoundEngine()
        engine.sfxVolume = 0.9f
        engine.musicVolume = 0.7f
        repeat(10) {
            engine.playElimination(isPlayer = false)
            engine.playCoinPickup()
            engine.playSkillActivated(SkillType.SHIELD)
        }
        engine.playElimination(isPlayer = true)
        engine.release()
    }
}
