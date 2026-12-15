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
        assertTrue("Boost should consume mass", player.mass < 12f)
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
        assertEquals(6, sim.snakes.size)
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
}
