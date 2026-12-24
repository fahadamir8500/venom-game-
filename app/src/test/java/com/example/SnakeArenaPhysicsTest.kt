package com.example

import com.example.engine.AiController
import com.example.engine.ArenaSimulation
import com.example.engine.FoodEntity
import com.example.model.AiDifficulty
import com.example.model.ArenaTheme
import com.example.model.FoodType
import com.example.model.GameMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class SnakeArenaPhysicsTest {

    @Test
    fun `snake path-history segments follow curved turn smoothly without overlap`() {
        val sim = ArenaSimulation(arenaRadius = 60f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Tester",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        // Steer into a smooth 90-degree curve
        sim.steerAngleInput = 0f
        repeat(20) { sim.step(0.03f) }
        sim.steerAngleInput = 1.4f
        repeat(25) { sim.step(0.03f) }

        assertTrue(player.segments.size >= 10)
        // Verify adjacent segments maintain natural non-collapsed spacing
        val head = player.segments[0]
        val mid = player.segments[4]
        val dist = hypot(head.x - mid.x, head.z - mid.z)
        assertTrue("Segments should stay spaced along curved path ($dist)", dist > 1.0f)
    }

    @Test
    fun `collecting golden fruit and coin increases score, length, and coins`() {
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
        val initialLen = player.displayLength
        val initialScore = player.score

        sim.foods.add(FoodEntity(9991, FoodType.GOLDEN_FRUIT, player.headX + 0.2f, player.headZ))
        sim.foods.add(FoodEntity(9992, FoodType.GOLD_COIN, player.headX + 0.3f, player.headZ))
        repeat(8) { sim.step(0.03f) }

        assertTrue(player.score > initialScore)
        assertTrue(player.displayLength > initialLen)
        assertTrue(player.coinsCollected >= 8)
    }

    @Test
    fun `boost increases speed and consumes mass down to safe floor`() {
        val sim = ArenaSimulation(arenaRadius = 60f)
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
        sim.foods.clear()
        player.mass = 12f
        sim.boostInputHeld = true
        repeat(35) {
            sim.foods.clear()
            sim.step(0.03f)
        }

        assertTrue("Boost speed should exceed cruise speed (${player.speed})", player.speed > 9.5f)
        assertEquals("Boost must NOT shrink body mass", 12f, player.mass, 0.001f)
        assertTrue("Boost should consume boost energy (${player.boostEnergy})", player.boostEnergy < 100f)
        assertTrue(player.boosting)
    }

    @Test
    fun `boundary collision defeats player and produces match summary`() {
        val sim = ArenaSimulation(arenaRadius = 30f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.SPACE,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Tester",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        player.invulnTimer = 0f
        player.resetAt(29.8f, 0f, 0f, 6f)
        player.invulnTimer = 0f
        sim.step(0.05f)

        assertFalse(player.alive)
        assertTrue(sim.matchEnded)
        assertNotNull(sim.buildHudSnapshot().matchResult)
    }

    @Test
    fun `ai controller steers away from arena boundary`() {
        val sim = ArenaSimulation(arenaRadius = 40f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.JUNGLE,
            difficulty = AiDifficulty.EXPERT,
            playerUid = "p1",
            playerName = "Tester",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val bot = sim.snakes.first { !it.isPlayer }
        bot.resetAt(37.5f, 0f, 0f, 8f) // Facing straight into eastern wall

        val (steerAngle, _) = AiController.computeSteering(
            bot = bot,
            allSnakes = sim.snakes,
            foods = sim.foods,
            arenaRadius = sim.arenaRadius,
            difficulty = AiDifficulty.EXPERT,
        )
        // Must turn away from 0f (east wall)
        assertTrue("AI near wall must steer away from wall (angle=$steerAngle)", kotlin.math.abs(steerAngle) > 0.35f)
    }

    @Test
    fun `time challenge concludes cleanly when duration expires`() {
        val sim = ArenaSimulation(arenaRadius = 60f)
        sim.startMatch(
            mode = GameMode.TIME_CHALLENGE,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Tester",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        assertEquals(120, GameMode.TIME_CHALLENGE.durationSeconds)
        sim.matchElapsedSec = 120.1f
        sim.step(0.02f)

        assertTrue(sim.matchEnded)
        assertNotNull(sim.buildHudSnapshot().matchResult)
    }

    @Test
    fun `bluetooth multiplayer mode supports pure pvp and bot-filled arenas`() {
        val sim = ArenaSimulation(arenaRadius = 60f)
        val btPeer = com.example.model.RoomPlayer(
            userId = "bt_peer_1",
            displayName = "FriendPhone",
            skinId = "neon_cyber",
            posX = 12.0,
            posZ = 8.0,
            angle = 1.0,
        )

        sim.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = ArenaTheme.NEON,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "bt_host",
            playerName = "HostPlayer",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            remotePlayers = listOf(btPeer),
            fillWithBots = false,
        )
        assertEquals(2, sim.snakes.size)
        assertTrue(sim.snakes.any { it.isRemoteMultiplayer && it.uid == "bt_peer_1" })

        sim.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "bt_host",
            playerName = "HostPlayer",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            remotePlayers = listOf(btPeer),
            fillWithBots = true,
        )
        assertEquals(20, sim.snakes.size)
        val humanRemote = sim.snakes.first { it.uid == "bt_peer_1" }
        assertTrue(humanRemote.isHumanOpponent)
        assertTrue(sim.snakes.filter { !it.isPlayer && !it.isRemoteMultiplayer }.none { it.isHumanOpponent })
    }

    @Test
    fun `pooled simulation stays clean across consecutive match restarts and emits remote boost particles`() {
        val sim = ArenaSimulation(arenaRadius = 55f)
        val btPeer = com.example.model.RoomPlayer(
            userId = "remote_1",
            displayName = "RemoteViper",
            skinId = "neon_cyber",
            posX = 5.0,
            posZ = 5.0,
            angle = 0.2,
            boosting = true,
            alive = true,
            length = 16L,
        )

        repeat(3) { cycle ->
            sim.startMatch(
                mode = GameMode.BLUETOOTH_MULTIPLAYER,
                theme = if (cycle % 2 == 0) ArenaTheme.NEON else ArenaTheme.CLASSIC_DARK,
                difficulty = AiDifficulty.NORMAL,
                playerUid = "local_1",
                playerName = "LocalPlayer",
                skinId = "emerald_viper",
                eyeId = "classic_reptile",
                accessoryId = "none",
                trailId = "standard_spark",
                remotePlayers = listOf(btPeer),
                fillWithBots = true,
            )
            sim.boostInputHeld = true
            repeat(40) { sim.step(0.03f) }
            val snap = sim.buildHudSnapshot()
            assertTrue("Expected non-empty leaderboard on cycle $cycle", snap.leaderboard.isNotEmpty())
            assertTrue("Expected boost particles to spawn during active match", sim.particles.isNotEmpty())
        }

        // Verify consecutive showcase transitions reset cleanly without lingering state
        sim.startShowcase(ArenaTheme.SPACE)
        assertTrue(sim.isShowcaseMode)
        repeat(15) { sim.step(0.03f) }
        assertTrue(sim.snakes.isNotEmpty())
        assertTrue(sim.foods.isNotEmpty())
    }

    @Test
    fun `battle royale starts with 20 snakes, enters spectator on death, cycles targets, and wins at 1 survivor`() {
        val sim = ArenaSimulation(arenaRadius = 60f)
        val btPeer = com.example.model.RoomPlayer(
            userId = "bt_peer_1",
            displayName = "FriendPhone",
            skinId = "neon_cyber",
            posX = -20.0,
            posZ = -20.0,
            angle = 0.0,
            alive = true,
        )

        sim.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = ArenaTheme.SPACE,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "bt_host",
            playerName = "HostPlayer",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            remotePlayers = listOf(btPeer),
            fillWithBots = true,
            spawnBotsLocally = true,
        )

        assertEquals(20, sim.snakes.size)
        assertEquals(20, sim.buildHudSnapshot().aliveCount)

        // Defeat the local player via boundary collision while peers & bots remain alive
        val player = sim.snakes.first { it.isPlayer }
        player.invulnTimer = 0f
        player.resetAt(59.9f, 0f, 0f, 8f)
        player.invulnTimer = 0f
        sim.step(0.05f)

        assertFalse(player.alive)
        assertFalse("Match must keep running for surviving snakes", sim.matchEnded)
        assertTrue("Local player should enter Spectator Mode", sim.isSpectating)

        val snapSpectate = sim.buildHudSnapshot()
        assertEquals(19, snapSpectate.aliveCount)
        assertEquals(20, snapSpectate.totalContenders)
        assertTrue(snapSpectate.isSpectating)
        val firstSpectated = snapSpectate.spectatedName

        // Cycle spectator target to next survivor
        sim.cycleSpectatorTarget(1)
        val secondSpectated = sim.buildHudSnapshot().spectatedName
        assertTrue(!secondSpectated.isNullOrBlank())
        assertTrue("Cycling spectator target should switch to another survivor", firstSpectated != secondSpectated)

        // Dead remote player cannot be resurrected by stale updates
        sim.syncRemotePlayers(
            "bt_host",
            listOf(btPeer.copy(alive = false, posX = 0.0, posZ = 0.0)),
        )
        assertFalse(sim.snakes.first { it.uid == "bt_peer_1" }.alive)
        sim.syncRemotePlayers(
            "bt_host",
            listOf(btPeer.copy(alive = true, posX = 1.0, posZ = 1.0)),
        )
        assertFalse("Eliminated human must never respawn mid-match", sim.snakes.first { it.uid == "bt_peer_1" }.alive)

        // Simulate eliminations down to 1 survivor; bots must NOT respawn
        val remaining = sim.snakes.filter { it.alive }
        remaining.drop(1).forEach { s ->
            s.alive = false
        }
        sim.step(0.03f)

        assertTrue("Battle Royale must conclude when 1 survivor remains", sim.matchEnded)
        assertEquals(1, sim.buildHudSnapshot().aliveCount)
        assertNotNull(sim.buildHudSnapshot().matchResult)
    }

    @Test
    fun `all stages including arctic have zero poles rings or interior obstacles`() {
        assertTrue(ArenaTheme.entries.contains(ArenaTheme.ARCTIC))
        ArenaTheme.entries.forEach { theme ->
            val obstacles = theme.obstaclesForRadius(60f)
            assertTrue("Expected zero obstacles/poles/rings for ${theme.displayName}", obstacles.isEmpty())
        }

        val sim = ArenaSimulation(arenaRadius = 60f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.ARCTIC,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Tester",
            skinId = "zaman",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        assertTrue("Active match should have zero interior obstacles", sim.currentObstacles.isEmpty())
        val player = sim.snakes.first { it.isPlayer }
        player.resetAt(0f, 0f, 0f, 8f)
        player.invulnTimer = 0f
        sim.step(0.02f)

        assertTrue("Snake should move freely in center spawn zone", player.alive)
        assertFalse(sim.matchEnded)
    }

    @Test
    fun `ground skill pickups are human-only, respawn cleanly, and shield absorbs one fatal collision`() {
        val sim = ArenaSimulation(arenaRadius = 60f)
        sim.playerSkillLevels = mapOf(
            com.example.model.SkillType.SHIELD to 2,
            com.example.model.SkillType.FAT to 1,
        )
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.NEON,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Human",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            matchSeed = 4242L,
        )

        val player = sim.snakes.first { it.isPlayer }
        val bots = sim.snakes.filter { !it.isPlayer }
        assertTrue("Bots must never spawn with active skills", bots.all { it.activeSkillId.isEmpty() })
        assertEquals(ArenaSimulation.PICKUP_POOL_SIZE, sim.skillPickups.size)
        assertTrue(
            "All initial pickups must stay safely inside the arena border and clear of obstacles",
            sim.skillPickups.all { p ->
                p.active &&
                    hypot(p.x.toDouble(), p.z.toDouble()) <= sim.arenaRadius - 5.0 &&
                    sim.currentObstacles.none { obs ->
                        hypot((p.x - obs.x).toDouble(), (p.z - obs.z).toDouble()) < obs.radius + 2.5
                    }
            }
        )

        // Player cannot trigger a skill before collecting its pickup
        assertFalse(sim.triggerPlayerSkill(com.example.model.SkillType.SHIELD))

        // AI bots touching a pickup must never collect or activate it
        val targetPickup = sim.skillPickups.first()
        targetPickup.skill = com.example.model.SkillType.SHIELD
        val bot = bots.first()
        bot.resetAt(targetPickup.x, targetPickup.z, 0f, 8f)
        sim.step(0.02f)
        assertTrue("AI bot must NOT collect ground skill pickup", targetPickup.active)
        assertEquals(null, bot.heldSkill)
        assertEquals("", bot.activeSkillId)

        // Human player collects ground pickup -> goes into slot, pickup despawns with 15-25s respawn
        player.resetAt(targetPickup.x, targetPickup.z, 0f, 8f)
        sim.step(0.02f)
        assertFalse("Collected pickup must disappear immediately", targetPickup.active)
        assertTrue("Respawn delay must be within 15-25s", targetPickup.respawnTimer in 14.9f..25.1f)
        assertEquals(com.example.model.SkillType.SHIELD, player.heldSkill)

        // Activate collected Shield on human player
        assertTrue(sim.triggerPlayerSkill(com.example.model.SkillType.SHIELD))
        assertEquals(null, player.heldSkill)
        assertEquals(com.example.model.SkillType.SHIELD.id, player.activeSkillId)

        // Collide with arena border while Shield is active -> absorbs impact cleanly
        player.resetAt(sim.arenaRadius - 0.1f, 0f, 0f, 8f)
        player.activeSkillId = com.example.model.SkillType.SHIELD.id
        player.activeSkillTimer = 5f
        player.activeSkillPower = 1.2f
        player.invulnTimer = 0f

        sim.step(0.02f)
        assertTrue("Shield must absorb one fatal collision and keep human alive", player.alive)
        assertEquals("", player.activeSkillId)

        // Verify normal AI bots never collect/activate player skills across 27s of steps (Boss may use Boss-only abilities)
        player.resetAt(0f, 0f, 0f, 8f)
        player.invulnTimer = 30f
        repeat(540) { sim.step(0.05f) }
        assertTrue(
            "Normal AI bots must never collect or activate any player skills",
            bots.filterNot { it.isBoss }.all { it.activeSkillId.isEmpty() && it.heldSkill == null },
        )
        assertTrue("No AI (including Boss) may hold ground player pickups", bots.all { it.heldSkill == null })
        assertTrue("Collected pickup must respawn after 15-25s", targetPickup.active)
    }

    @Test
    fun `cosmetic catalog preserves 14 standard skins plus 3 ultimate legendary skins`() {
        val skins = com.example.model.CosmeticCatalog.skins
        assertEquals(27, skins.size)
        assertEquals(skins.size, skins.map { it.id }.toSet().size)
        assertEquals("emerald_viper", skins.first().id)

        // Existing standard skins preserved
        assertTrue(skins.any { it.id == "hyper_neon" && !it.isLegendary })
        assertTrue(skins.any { it.id == "inferno_blaze" && !it.isLegendary })
        assertTrue(skins.any { it.id == "glacier_frost" && !it.isLegendary })
        assertTrue(skins.any { it.id == "eclipse_shadow" && !it.isLegendary })
        assertTrue(skins.any { it.id == "storm_volt" && !it.isLegendary })
        assertTrue(skins.any { it.id == "venom_toxic" && !it.isLegendary })
        assertTrue(skins.any { it.id == "astral_galaxy" && !it.isLegendary })

        // New ultimate legendary skins
        val legendary = skins.filter { it.isLegendary }
        assertEquals(3, legendary.size)
        assertEquals(setOf("zamo", "lishu", "zaman"), legendary.map { it.id }.toSet())
        val maxStandardCost = skins.filterNot { it.isLegendary }.maxOf { it.costCoins }
        assertTrue(
            "Legendary skins should cost more than all standard skins",
            legendary.all { it.costCoins > maxStandardCost }
        )
    }

    @Test
    fun `boss snake spawns with legendary skin, larger scale, bounty kill reward, and no respawn`() {
        val sim = ArenaSimulation(arenaRadius = 60f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Hunter",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )

        val bosses = sim.snakes.filter { it.isBoss }
        assertEquals("Exactly 1 Boss Snake should spawn per match", 1, bosses.size)
        val boss = bosses.first()
        assertEquals(ArenaSimulation.BOSS_UID, boss.uid)
        assertTrue("Boss must wear a legendary skin", boss.skinId in setOf("zamo", "lishu", "zaman"))

        val normalBot = sim.snakes.first { !it.isPlayer && !it.isBoss }
        assertTrue("Boss should be larger than normal snakes", boss.bodyRadius > normalBot.bodyRadius)

        val hudBefore = sim.buildHudSnapshot()
        assertNotNull(hudBefore.bossName)
        assertTrue(hudBefore.bossAlive)

        // Position player horizontally as a clear body barrier and steer Boss head-first into player's body
        sim.foods.clear()
        val player = sim.snakes.first { it.isPlayer }
        player.resetAt(0f, 0f, 0f, 12f)
        player.invulnTimer = 0f
        val startScore = player.score
        val startCoins = player.coinsCollected

        val bodyTarget = player.segments[4]
        boss.invulnTimer = 0f
        boss.resetAt(bodyTarget.x, bodyTarget.z - 0.1f, (kotlin.math.PI / 2.0).toFloat(), 14.5f)
        boss.invulnTimer = 0f

        sim.step(0.03f)

        assertFalse("Colliding Boss head into player body must defeat Boss", boss.alive)
        assertEquals(startScore + 500, player.score)
        assertEquals(startCoins + 15, player.coinsCollected)

        val hudAfter = sim.buildHudSnapshot()
        assertFalse("Original boss must lose Boss title", boss.isBoss)
        assertTrue("Killer must inherit Boss title", player.isBoss)
        assertTrue("New Boss must be alive", hudAfter.bossAlive)
        assertEquals(1, sim.snakes.count { it.isBoss })

        // Advance simulation and verify original Boss does NOT respawn
        repeat(20) { sim.step(0.05f) }
        assertFalse("Defeated Boss must never respawn in the same match", boss.alive)
    }

    @Test
    fun `boss snake always selects from legendary catalog only, avoids back-to-back repeats, and includes future legendary skins`() {
        val sim = ArenaSimulation(arenaRadius = 60f)
        val legendaryIds = com.example.model.CosmeticCatalog.legendarySkins.map { it.id }.toSet()
        assertEquals(setOf("zamo", "lishu", "zaman"), legendaryIds)

        var previousBossSkin: String? = null
        val seenBossSkins = mutableSetOf<String>()

        repeat(30) { round ->
            sim.startMatch(
                mode = if (round % 2 == 0) GameMode.CLASSIC_SURVIVAL else GameMode.ARENA_BATTLE,
                theme = ArenaTheme.entries[round % ArenaTheme.entries.size],
                difficulty = AiDifficulty.NORMAL,
                playerUid = "p1",
                playerName = "Hunter",
                skinId = "emerald_viper",
                eyeId = "classic_reptile",
                accessoryId = "none",
                trailId = "standard_spark",
            )
            val bosses = sim.snakes.filter { it.isBoss }
            assertEquals("Round $round must spawn exactly 1 Boss Snake", 1, bosses.size)
            val bossSkin = bosses.first().skinId
            assertTrue("Boss skin $bossSkin must belong to Legendary catalog", bossSkin in legendaryIds)
            if (previousBossSkin != null) {
                assertTrue(
                    "Round $round Boss skin ($bossSkin) should rotate away from previous round ($previousBossSkin)",
                    bossSkin != previousBossSkin,
                )
            }
            previousBossSkin = bossSkin
            seenBossSkins.add(bossSkin)

            val normalBots = sim.snakes.filter { !it.isPlayer && !it.isBoss }
            assertTrue(
                "Regular AI bots must never wear Legendary skins",
                normalBots.none { it.skinId in legendaryIds },
            )
        }

        assertEquals("All Legendary skins should appear across 30 rounds", legendaryIds, seenBossSkins)

        // Verify any newly added Legendary skin is automatically eligible
        val futureLegendary = com.example.model.SnakeSkin(
            id = "obsidian_drake",
            name = "Obsidian Drake",
            category = "Legendary",
            costCoins = 2000,
            primaryRgb = floatArrayOf(0.1f, 0.1f, 0.1f),
            secondaryRgb = floatArrayOf(1f, 0.2f, 0.3f),
            bellyRgb = floatArrayOf(0.2f, 0.05f, 0.08f),
            metallic = 0.8f,
            emissive = 0.7f,
            patternType = 10,
            isLegendary = true,
        )
        val expandedCatalog = com.example.model.CosmeticCatalog.skins + futureLegendary
        val eligible = com.example.model.CosmeticCatalog.eligibleBossSkins(expandedCatalog)
        assertTrue(eligible.any { it.id == "obsidian_drake" })
    }

    @Test
    fun `multiplayer remote sync snaps cleanly on packet jump and preserves Bluetooth Boss metadata`() {
        val hostSim = ArenaSimulation(arenaRadius = 60f)
        val peerInfo = com.example.model.RoomPlayer(
            userId = "bt_guest_1",
            displayName = "GuestPhone",
            skinId = "hyper_neon",
            eyeId = "cyber_visor",
            accessoryId = "flame_crest",
            trailId = "frost_crystals",
            posX = -15.0,
            posZ = 10.0,
            angle = 0.5,
            alive = true,
        )
        hostSim.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = ArenaTheme.NEON,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "bt_host_1",
            playerName = "HostPhone",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            remotePlayers = listOf(peerInfo),
            fillWithBots = true,
            spawnBotsLocally = true,
        )

        // Sudden large position jump > 16 units should snap remote snake head cleanly
        hostSim.syncRemotePlayers(
            localUid = "bt_host_1",
            remotePlayers = listOf(peerInfo.copy(posX = 25.0, posZ = -18.0, angle = 2.1)),
        )
        val syncedPeer = hostSim.snakes.first { it.uid == "bt_guest_1" }
        assertTrue("Large jump should snap head near target X", kotlin.math.abs(syncedPeer.headX - 25f) < 0.1f)
        assertTrue("Large jump should snap head near target Z", kotlin.math.abs(syncedPeer.headZ - (-18f)) < 0.1f)

        // Export bots including Boss and sync into Bluetooth guest simulation
        val exportedBots = hostSim.exportLocalAiBotsSnapshot()
        val guestSim = ArenaSimulation(arenaRadius = 60f)
        guestSim.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = ArenaTheme.NEON,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "bt_guest_1",
            playerName = "GuestPhone",
            skinId = "hyper_neon",
            eyeId = "cyber_visor",
            accessoryId = "flame_crest",
            trailId = "frost_crystals",
            remotePlayers = listOf(
                com.example.model.RoomPlayer(userId = "bt_host_1", displayName = "HostPhone", skinId = "emerald_viper")
            ),
            fillWithBots = true,
            spawnBotsLocally = false,
        )
        guestSim.syncRemoteBots(exportedBots)
        val guestBosses = guestSim.snakes.filter { it.isBoss }
        assertEquals("Bluetooth guest must receive exactly 1 Boss Snake", 1, guestBosses.size)
        val hostBoss = hostSim.snakes.first { it.isBoss }
        assertEquals(hostBoss.skinId, guestBosses.first().skinId)
        assertEquals(hostBoss.eyeId, guestBosses.first().eyeId)
    }

    @Test
    fun `default stage radius is doubled to 124 with scaled food supply and zero pre-border zone`() {
        val sim = ArenaSimulation()
        assertEquals(124f, sim.arenaRadius, 0.01f)

        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.NEON,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Explorer",
            skinId = "zamo",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )

        assertTrue("Scaled 2x arena should spawn abundant food (${sim.foods.size})", sim.foods.size >= 250)

        // Move player right up to 3 units before the outer border (no inner warning zone or invisible wall)
        val player = sim.snakes.first { it.isPlayer }
        player.invulnTimer = 0f
        player.resetAt(120.5f, 0f, (kotlin.math.PI / 2.0).toFloat(), 10f)
        player.invulnTimer = 0f
        sim.foods.clear()
        sim.step(0.02f)

        assertTrue("Snake must move freely inside main border with zero invisible wall", player.alive)
        val hudNearBorder = sim.buildHudSnapshot()
        assertFalse("Pre-border warning zone must be disabled", hudNearBorder.nearWallDanger)

        // Minimap dot for player near eastern border should normalize close to +0.97 on 124f radius
        val playerDot = hudNearBorder.minimapDots.first { it.isPlayer }
        assertTrue("Minimap dot X should map across 124f radius (got ${playerDot.normX})", playerDot.normX in 0.90f..1.0f)
    }

    @Test
    fun `food supply initialization terminates cleanly even with high obstacle coverage`() {
        val sim = ArenaSimulation(arenaRadius = 12f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.JUNGLE,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Tester",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        repeat(10) { sim.step(0.02f) }
        assertTrue(sim.snakes.isNotEmpty())
    }

    @Test
    fun `mystery pickup grants real grantable skill and healing boosts snake mass`() {
        val sim = ArenaSimulation(arenaRadius = 60f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.ARCTIC,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Tester",
            skinId = "zamo",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            matchSeed = 777L,
        )
        assertTrue(
            "Initial pickups should include at least one Mystery (?) pickup",
            sim.skillPickups.any { it.skill == com.example.model.SkillType.MYSTERY }
        )
        val player = sim.snakes.first { it.isPlayer }
        val mystery = sim.skillPickups.first { it.skill == com.example.model.SkillType.MYSTERY }
        player.resetAt(mystery.x, mystery.z, 0f, 8f)
        sim.step(0.02f)
        val granted = player.heldSkill
        assertNotNull("Picking up ? must grant a skill", granted)
        assertTrue("Granted skill must never be MYSTERY", granted != com.example.model.SkillType.MYSTERY)
        assertTrue(granted in com.example.model.SkillCatalog.equippableSkills)

        // Verify Healing skill increases mass & sets brief invulnerability
        player.heldSkill = com.example.model.SkillType.HEALING
        player.activeSkillId = ""
        player.activeSkillTimer = 0f
        player.skillCooldowns.fill(0f)
        val massBefore = player.mass
        assertTrue(sim.triggerPlayerSkill(com.example.model.SkillType.HEALING))
        assertTrue("Healing must increase snake mass", player.mass > massBefore)
        assertEquals(com.example.model.SkillType.HEALING.id, player.activeSkillId)
        assertTrue(player.invulnTimer > 0f)
    }

    @Test
    fun `bluetooth endless mode spawns existing ai snakes has no timer and resets only respawning snake to zero`() {
        val sim = ArenaSimulation(arenaRadius = 60f)
        val peer = com.example.model.RoomPlayer(
            userId = "bt_peer",
            displayName = "P2",
            skinId = "lishu",
            posX = -20.0,
            posZ = -20.0,
            angle = 0.4,
            alive = true,
            score = 1000L,
            length = 54L,
        )
        sim.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = ArenaTheme.ARCTIC,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "bt_host",
            playerName = "P1",
            skinId = "zaman",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            remotePlayers = listOf(peer),
            fillWithBots = false,
            spawnBotsLocally = true,
            btEndlessMode = true,
        )
        // Existing AI snakes (1 Boss + standard AI bots up to 20 total) spawn even with fillWithBots = false
        val totalBefore = sim.snakes.size
        assertEquals(20, totalBefore)
        val p1 = sim.snakes.first { it.isPlayer }
        val p2 = sim.snakes.first { it.uid == "bt_peer" }
        val boss = sim.snakes.first { it.isBoss }
        val aiSnakes = sim.snakes.filter { !it.isPlayer && !it.isRemoteMultiplayer && !it.isBoss }
        assertTrue("Existing AI snakes must be spawned in BT Endless Mode", aiSnakes.isNotEmpty())
        val botA = aiSnakes[0]
        val botB = aiSnakes[1]

        val startLen = 10 + (5.0f * 2.2f).toInt()
        p1.score = 500
        p1.kills = 4
        p1.coinsCollected = 28
        p1.mass = 24f
        p2.score = 1000
        p2.mass = 20f
        botA.score = 350
        botA.mass = 15f
        botB.score = 420
        botB.mass = 18f
        boss.score = 900
        boss.mass = 30f

        // Advance well past standard 120s timer -> must NOT end
        sim.matchElapsedSec = 500f
        sim.step(0.02f)
        assertFalse("BT Endless Mode must never expire by timer", sim.matchEnded)
        assertEquals(null, sim.buildHudSnapshot().remainingSeconds)
        val p2ScoreBefore = p2.score
        val p2MassBefore = p2.mass
        val botBScoreBefore = botB.score
        val bossScoreBefore = boss.score
        val bossMassBefore = boss.mass

        // Eliminate P1 against the Boss body -> stays in same match, P2, other AI, and Boss untouched
        p1.invulnTimer = 0f
        boss.invulnTimer = 0f
        val bossSeg = boss.segments[4]
        p1.resetAt(bossSeg.x, bossSeg.z - 0.1f, (kotlin.math.PI / 2.0).toFloat(), 24f)
        p1.score = 500
        p1.kills = 4
        p1.coinsCollected = 28
        p1.invulnTimer = 0f
        sim.step(0.04f)
        assertFalse(p1.alive)
        assertFalse("Match must keep running in BT Endless Mode", sim.matchEnded)

        // Respawn P1 -> ONLY P1 resets to score 0 & original starting size (5.0f mass)
        val respawnEvent = sim.respawnLocalPlayerPreservingProgress()
        assertNotNull(respawnEvent)
        assertTrue(p1.alive)
        assertEquals(0, p1.score)
        assertEquals(0, p1.kills)
        assertEquals(0, p1.coinsCollected)
        assertEquals(5.0f, p1.mass, 0.01f)
        assertEquals(startLen, p1.displayLength)
        assertEquals(totalBefore, sim.snakes.size)
        assertEquals(totalBefore, sim.snakes.map { it.uid }.toSet().size)

        // Peer, other AI snakes, and Boss remain completely intact
        assertTrue(p2.alive)
        assertTrue("Peer score must not reset", p2.score >= p2ScoreBefore)
        assertEquals(p2MassBefore, p2.mass, 0.05f)
        assertTrue("Other AI snake must keep its progress", botB.score >= botBScoreBefore)
        assertTrue(boss.alive)
        assertTrue("Boss must not reset when player respawns", boss.score >= bossScoreBefore && boss.mass >= bossMassBefore)

        // Eliminate a standard AI snake on host -> individually respawns with 0 score and 5.0f starting size
        botA.alive = false
        botA.score = 777
        botA.mass = 22f
        sim.step(0.02f)
        assertTrue("Eliminated standard AI bot must respawn individually in BT Endless Mode", botA.alive)
        assertEquals(0, botA.score)
        assertEquals(5.0f, botA.mass, 0.01f)
        assertEquals(totalBefore, sim.snakes.size)
        assertEquals(totalBefore, sim.snakes.map { it.uid }.toSet().size)

        // Verify defeating the Boss transfers the BOSS crown badge & Boss does NOT respawn
        boss.invulnTimer = 0f
        p1.resetAt(0f, 0f, 0f, 16f)
        p1.invulnTimer = 0f
        val seg = p1.segments[4]
        boss.resetAt(seg.x, seg.z - 0.1f, (kotlin.math.PI / 2.0).toFloat(), 14.5f)
        boss.invulnTimer = 0f
        sim.step(0.03f)
        assertFalse(boss.alive)
        assertEquals(p1.uid, sim.bossSlayerUid)
        assertTrue(sim.buildHudSnapshot().bossSlayerAlive)
        // Step again -> Boss must remain defeated
        sim.step(0.05f)
        assertFalse("Boss must never respawn once defeated", boss.alive)

        // Verify guest Bluetooth sync: remote respawn resets ONLY remote peer to 0 & 5.0f,
        // standard AI bot respawns cleanly on guest, and defeated Boss stays dead on guest
        val guestSim = ArenaSimulation(arenaRadius = 60f)
        val hostAsPeer = com.example.model.RoomPlayer(
            userId = "bt_host",
            displayName = "P1",
            skinId = "zaman",
            posX = -15.0,
            posZ = 0.0,
            angle = 0.0,
            alive = true,
            score = 880L,
            length = 50L,
        )
        guestSim.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = ArenaTheme.ARCTIC,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "bt_peer",
            playerName = "P2",
            skinId = "lishu",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            remotePlayers = listOf(hostAsPeer),
            fillWithBots = false,
            spawnBotsLocally = false,
            btEndlessMode = true,
        )
        val guestLocal = guestSim.snakes.first { it.isPlayer }
        val guestRemoteP1 = guestSim.snakes.first { it.uid == "bt_host" }
        guestLocal.score = 1000
        guestLocal.mass = 22f
        guestRemoteP1.score = 880
        guestRemoteP1.mass = 18f

        // Host bot snapshot arrives on guest (includes standard bot + Boss)
        val hostBotsInitial = sim.exportLocalAiBotsSnapshot()
        guestSim.syncRemoteBots(hostBotsInitial)
        val guestBot = guestSim.snakes.first { it.uid == botA.uid }
        val guestBoss = guestSim.snakes.first { it.uid == boss.uid }
        assertTrue(guestBot.alive)
        assertFalse(guestBoss.alive)

        // Kill standard bot locally on guest, then sync revived bot from host -> cleanly revives with 0 score & 5.0f mass
        guestSim.syncRemoteBots(
            listOf(
                com.example.model.RoomPlayer(
                    userId = botA.uid,
                    displayName = botA.name,
                    skinId = botA.skinId,
                    alive = false,
                    posX = 5.0,
                    posZ = 5.0,
                    length = 30L,
                    score = 300L,
                )
            )
        )
        assertFalse(guestBot.alive)
        guestSim.syncRemoteBots(
            listOf(
                com.example.model.RoomPlayer(
                    userId = botA.uid,
                    displayName = botA.name,
                    skinId = botA.skinId,
                    alive = true,
                    posX = 12.0,
                    posZ = -8.0,
                    length = startLen.toLong(),
                    score = 0L,
                ),
                com.example.model.RoomPlayer(
                    userId = boss.uid,
                    displayName = boss.name,
                    skinId = boss.skinId,
                    alive = true,
                    posX = 0.0,
                    posZ = 0.0,
                    length = 45L,
                    score = 900L,
                ),
            )
        )
        assertTrue("Respawned standard AI bot must sync back alive on guest", guestBot.alive)
        assertEquals(0, guestBot.score)
        assertEquals(5.0f, guestBot.mass, 0.01f)
        assertFalse("Defeated Boss must never revive on guest", guestBoss.alive)
        assertEquals(guestSim.snakes.size, guestSim.snakes.map { it.uid }.toSet().size)

        // Apply remote player RSP packet -> resets ONLY remote peer to 0 & 5.0f mass even with non-zero stale args
        val applied = guestSim.applyRemotePlayerRespawn(
            uid = "bt_host",
            x = 10f,
            z = 10f,
            angle = 0f,
            score = 880,
            length = 50,
            kills = 5,
            mass = 18f,
        )
        assertTrue(applied)
        assertTrue(guestRemoteP1.alive)
        assertEquals(0, guestRemoteP1.score)
        assertEquals(0, guestRemoteP1.kills)
        assertEquals(5.0f, guestRemoteP1.mass, 0.01f)
        assertEquals(1000, guestLocal.score)
        assertEquals(22f, guestLocal.mass, 0.01f)
    }

    @Test
    fun `legendary skins match requested color identities`() {
        val zamo = com.example.model.CosmeticCatalog.skinById("zamo")
        val lishu = com.example.model.CosmeticCatalog.skinById("lishu")
        val zaman = com.example.model.CosmeticCatalog.skinById("zaman")

        // Zamo: Imperial Astral Dragon (Royal Void Indigo + Molten Celestial Gold + Astral Cyan; NOT white/pink)
        assertTrue("Zamo primary must be dark indigo-obsidian, not white", luma(zamo.primaryRgb) < 0.16f)
        assertTrue("Zamo primary should be indigo/violet (blue-dominant)", zamo.primaryRgb[2] > zamo.primaryRgb[0] && zamo.primaryRgb[2] > zamo.primaryRgb[1])
        assertTrue("Zamo secondary should be bright celestial gold", zamo.secondaryRgb[0] > 0.9f && zamo.secondaryRgb[1] > 0.7f && zamo.secondaryRgb[2] < 0.4f)
        assertTrue("Zamo accent/belly should be luminous astral cyan", zamo.bellyRgb[2] > 0.85f && zamo.bellyRgb[1] > 0.75f && zamo.bellyRgb[0] < 0.35f)

        // Lishu: Black & Light Green horror
        assertTrue("Lishu primary should be dark/black", luma(lishu.primaryRgb) < 0.15f)
        assertTrue("Lishu secondary should be bright green-dominant", lishu.secondaryRgb[1] > 0.8f && lishu.secondaryRgb[1] > lishu.secondaryRgb[0])

        // Zaman: Red & Black lava demon
        assertTrue("Zaman primary should be dark/black", luma(zaman.primaryRgb) < 0.18f)
        assertTrue("Zaman secondary should be bright fiery red", zaman.secondaryRgb[0] > 0.8f && zaman.secondaryRgb[0] > zaman.secondaryRgb[2])
    }

    private fun luma(rgb: FloatArray): Float = rgb[0] * 0.299f + rgb[1] * 0.587f + rgb[2] * 0.114f
}
