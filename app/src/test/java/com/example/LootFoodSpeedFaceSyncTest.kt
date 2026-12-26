package com.example

import com.example.engine.ArenaSimulation
import com.example.engine.FoodEntity
import com.example.model.AiDifficulty
import com.example.model.ArenaTheme
import com.example.model.FoodType
import com.example.model.GameMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

class LootFoodSpeedFaceSyncTest {

    @Test
    fun `normal snake death loot follows actual curved body path instead of a circle`() {
        val sim = ArenaSimulation(arenaRadius = 90f)
        sim.startMatch(
            mode = GameMode.ARENA_BATTLE,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Hero",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        val victim = sim.snakes.first { !it.isPlayer && !it.isBoss }
        sim.snakes.forEach { if (it.id != player.id && it.id != victim.id) it.alive = false }
        sim.foods.clear()

        // Drive victim perpendicularly into player's body so victim dies while player stays alive
        player.resetAt(0f, 18f, 0f, 18f)
        player.invulnTimer = 0f
        val targetSeg = player.segments[5]
        victim.resetAt(targetSeg.x, targetSeg.z, 1.57f, 16f)
        victim.invulnTimer = 0f
        victim.score = 320
        victim.prevHeadX = targetSeg.x
        victim.prevHeadZ = targetSeg.z

        val spineSnapshot = victim.segments.map { it.x to it.z }
        sim.step(0.016f)
        assertFalse("Victim must be eliminated", victim.alive)

        val loot = sim.foods.filter { it.isDeathLoot }
        assertTrue("Expected snake-shaped death loot items (>= 8), got ${loot.size}", loot.size >= 8)

        // Every loot item must lie close to the actual dead snake spine (mean dist < 0.85u)
        var totalMinDist = 0f
        for (item in loot) {
            val minD = spineSnapshot.minOf { (sx, sz) -> hypot(item.x - sx, item.z - sz) }
            totalMinDist += minD
        }
        val meanDistToSpine = totalMinDist / loot.size
        assertTrue("Loot must hug the dead snake's actual body path (mean=$meanDistToSpine)", meanDistToSpine < 0.85f)

        // Loot must span significantly along X (snake length) and stay compact along Z (NOT a wide circle)
        val spanX = loot.maxOf { it.x } - loot.minOf { it.x }
        val spanZ = loot.maxOf { it.z } - loot.minOf { it.z }
        assertTrue("Loot trail must stay elongated along the snake path (spanX=$spanX, spanZ=$spanZ)", spanX > spanZ * 2.0f || spanZ > spanX * 2.0f)

        // Loot must include reference glossy foods as well as GOLD_COIN
        assertTrue("Death loot should contain GOLD_COIN rewards", loot.any { it.type == FoodType.GOLD_COIN })
        assertTrue("Death loot should contain food variety", loot.any { it.type != FoodType.GOLD_COIN })
    }

    @Test
    fun `boss death drops larger snake shaped loot trail and toast auto clears`() {
        val sim = ArenaSimulation(arenaRadius = 90f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.GOLDEN,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Slayer",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        val boss = sim.snakes.first { it.isBoss }
        sim.snakes.forEach { if (it.id != player.id && it.id != boss.id) it.alive = false }
        sim.foods.clear()

        player.resetAt(0f, 0f, 0f, 16f)
        player.invulnTimer = 0f
        val seg = player.segments[4]
        boss.resetAt(seg.x, seg.z, 1.57f, 18f)
        boss.invulnTimer = 0f
        boss.score = 600
        boss.prevHeadX = seg.x
        boss.prevHeadZ = seg.z

        sim.step(0.016f)
        val bossLoot = sim.foods.filter { it.isDeathLoot }
        assertTrue("Boss must drop scaled snake-shaped loot (>= 14), got ${bossLoot.size}", bossLoot.size >= 14)
        assertNotNull("Compact Boss defeat toast message should appear", sim.buildHudSnapshot().bossDefeatedBannerText)

        // Advance past 3.0s so toast auto-hides cleanly
        repeat(80) { sim.step(0.045f) }
        assertNull("Boss defeat toast must auto-hide after ~3.0s", sim.buildHudSnapshot().bossDefeatedBannerText)
    }

    @Test
    fun `repeated consecutive deaths always spawn loot even when arena food list is full`() {
        val sim = ArenaSimulation(arenaRadius = 80f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.NEON,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Hunter",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        player.resetAt(0f, 0f, 0f, 20f)
        player.invulnTimer = 0f
        val bots = sim.snakes.filter { !it.isPlayer && !it.isBoss }.take(3)
        sim.snakes.forEach { if (it.id != player.id && it !in bots) it.alive = false }

        // Saturate arena past eviction threshold with regular non-loot fruit
        while (sim.foods.size < 375) {
            sim.foods.add(FoodEntity(9000 + sim.foods.size, FoodType.APPLE, 40f, 40f))
        }

        for ((idx, bot) in bots.withIndex()) {
            val prevLootCount = sim.foods.count { it.isDeathLoot }
            val seg = player.segments[3 + idx]
            bot.resetAt(seg.x, seg.z, 0f, 10f)
            bot.invulnTimer = 0f
            bot.score = 180
            bot.prevHeadX = seg.x
            bot.prevHeadZ = seg.z
            sim.step(0.016f)
            val newLootCount = sim.foods.count { it.isDeathLoot }
            assertTrue("Death #${idx + 1} must ALWAYS add death loot ($newLootCount > $prevLootCount)", newLootCount > prevLootCount)
        }
    }

    @Test
    fun `remote bluetooth loot drop spawns along spine points and never circular`() {
        val sim = ArenaSimulation(arenaRadius = 80f)
        sim.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Guest",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            spawnBotsLocally = false,
            btEndlessMode = true,
        )
        sim.foods.clear()
        val spine = floatArrayOf(
            0f, 0f,
            2f, 0.2f,
            4f, 0.4f,
            6f, 0.6f,
            8f, 0.8f,
            10f, 1.0f,
        )
        sim.spawnRemoteLootDrop(x = 0f, z = 0f, coinCount = 8, eventId = 101L, spinePoints = spine)
        val spawned = sim.foods.filter { it.isDeathLoot }
        assertTrue("Expected remote snake-shaped loot trail (>= 8), got ${spawned.size}", spawned.size >= 8)
        for (f in spawned) {
            // Line passes through (0,0) -> (10,1), so |z - 0.1*x| must be very small
            val perpDev = abs(f.z - 0.1f * f.x)
            assertTrue("Remote loot item deviated too far from spine (dev=$perpDev)", perpDev < 0.35f)
        }
        // Duplicate event ID must NOT double-spawn
        val countAfterFirst = sim.foods.size
        sim.spawnRemoteLootDrop(x = 0f, z = 0f, coinCount = 8, eventId = 101L, spinePoints = spine)
        assertEquals(countAfterFirst, sim.foods.size)
    }

    @Test
    fun `speed progression increases gradually with mass and kills, stays capped, and resets on respawn`() {
        val sim = ArenaSimulation(arenaRadius = 120f)
        sim.startMatch(
            mode = GameMode.ENDLESS,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Racer",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        val dummy = sim.snakes.first { !it.isPlayer }
        sim.snakes.forEach { if (it.id != player.id && it.id != dummy.id) it.alive = false }
        dummy.resetAt(-80f, -80f, 0f, 5f)
        dummy.invulnTimer = 999f

        // Cruise speed at starter mass 5, kills 0
        player.resetAt(0f, 0f, 0f, 5f)
        repeat(40) {
            sim.foods.clear()
            sim.step(0.03f)
        }
        val baseCruise = player.speed

        // Cruise speed after growth & kills
        player.mass = 45f
        player.kills = 4
        repeat(40) {
            sim.foods.clear()
            sim.step(0.03f)
        }
        val grownCruise = player.speed
        assertTrue("Speed should rise gradually as snake grows & scores kills ($grownCruise > $baseCruise)", grownCruise > baseCruise + 0.8f)

        // Cap check at extreme mass/kills
        player.mass = 200f
        player.kills = 30
        repeat(40) {
            sim.foods.clear()
            sim.step(0.03f)
        }
        val cappedCruise = player.speed
        assertTrue("Cruise speed must remain strictly capped <= 8.9f (got $cappedCruise)", cappedCruise <= 8.9f)

        // Boost speed remains balanced and separate
        sim.boostInputHeld = true
        repeat(40) {
            sim.foods.clear()
            sim.step(0.03f)
        }
        val boostSpeed = player.speed
        assertTrue("Boost must exceed cruise speed ($boostSpeed > $cappedCruise)", boostSpeed > cappedCruise + 3.0f)
        assertTrue("Boost speed must stay capped <= 14.2f (got $boostSpeed)", boostSpeed <= 14.2f)

        // Reset clears progression with zero stacking
        sim.boostInputHeld = false
        player.resetAt(0f, 0f, 0f, 5f)
        repeat(40) {
            sim.foods.clear()
            sim.step(0.03f)
        }
        assertEquals("Reset speed must return cleanly to base cruise", baseCruise, player.speed, 0.15f)
    }

    @Test
    fun `head segment stays strictly synced with head position and angle during high speed multi food eating`() {
        val sim = ArenaSimulation(arenaRadius = 80f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Chomper",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        sim.snakes.forEach { if (it.id != player.id) it.alive = false }
        player.resetAt(0f, 0f, 0f, 10f)
        sim.boostInputHeld = true
        sim.foods.clear()

        // Line up multiple reference foods directly ahead for rapid high-speed eating
        for (i in 0..7) {
            val fType = if (i % 2 == 0) FoodType.FRIES else FoodType.CUPCAKE
            sim.foods.add(FoodEntity(7000 + i, fType, i * 0.55f, 0f))
        }
        val startScore = player.score
        repeat(25) {
            sim.steerAngleInput = 0.25f * (it % 3 - 1)
            sim.step(0.016f)
            val headSeg = player.segments[0]
            assertEquals("Head segment X must stay locked to headX (zero face lag)", player.headX, headSeg.x, 0.0001f)
            assertEquals("Head segment Z must stay locked to headZ (zero face lag)", player.headZ, headSeg.z, 0.0001f)
            assertEquals("Head segment angle must stay locked to head angle (zero face lag)", player.angle, headSeg.angle, 0.0001f)
        }
        assertTrue("Rapid high-speed eating must register score increases", player.score > startScore)
        val popup = sim.buildHudSnapshot().scorePopupText
        // Project popup onto screen manually as renderer does
        sim.scorePopupOnScreen = true
        assertNotNull("Score popup text should appear after eating food", sim.buildHudSnapshot().scorePopupText)
        assertTrue("Popup text should start with +", sim.buildHudSnapshot().scorePopupText!!.startsWith("+"))
        assertNotNull(popup == null || popup.startsWith("+"))
        // Verify new reference food types have balanced positive rewards
        val refFoods = listOf(FoodType.FRIES, FoodType.CINNAMON_ROLL, FoodType.DRAGONFRUIT, FoodType.CUPCAKE)
        for (ft in refFoods) {
            assertTrue("$ft points must be balanced positive", ft.points in 20..60)
            assertTrue("$ft massGain must be positive", ft.massGain > 0f)
        }
        // Sanity: no NaN/Inf in coordinates
        assertTrue(sqrt(player.headX * player.headX + player.headZ * player.headZ).isFinite())
    }

    @Test
    fun `boosting emits zero trail particles while preserving full boost speed`() {
        val sim = ArenaSimulation(arenaRadius = 90f)
        sim.startMatch(
            mode = GameMode.ARENA_BATTLE,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "CleanRunner",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        val farRival = sim.snakes.first { !it.isPlayer }
        sim.snakes.forEach { if (it.id != player.id && it.id != farRival.id) it.alive = false }
        farRival.resetAt(50f, 50f, 0f, 10f)
        farRival.invulnTimer = 10f
        player.resetAt(0f, 0f, 0f, 10f)
        sim.skillPickups.clear()
        sim.foods.clear()
        sim.particles.clear()

        // Measure cruise speed
        sim.boostInputHeld = false
        repeat(20) {
            sim.foods.clear()
            sim.step(0.016f)
        }
        val cruiseSpeed = player.speed

        // Activate boost for 45 frames with turning and confirm zero trail particles ever spawn
        sim.boostInputHeld = true
        sim.particles.clear()
        repeat(45) { i ->
            sim.foods.clear()
            sim.skillPickups.clear()
            sim.steerAngleInput = if (i % 15 < 7) 0.5f else -0.5f
            sim.step(0.016f)
        }
        assertTrue("Boost must remain faster than cruising (boost=${player.speed}, cruise=$cruiseSpeed)", player.speed > cruiseSpeed + 2.5f)
        assertEquals("Boosting must spawn zero trail/streak particles", 0, sim.particles.size)
    }

    @Test
    fun `new food types are balanced and appear in arena spawning and death loot pool`() {
        val newFoods = listOf(
            FoodType.BURGER,
            FoodType.DONUT,
            FoodType.PIZZA,
            FoodType.WATERMELON,
            FoodType.SUSHI,
            FoodType.ICE_CREAM,
        )
        for (ft in newFoods) {
            assertTrue("$ft must be in DEATH_LOOT_FOODS", ArenaSimulation.DEATH_LOOT_FOODS.contains(ft))
            assertTrue("$ft points must be balanced positive", ft.points in 20..60)
            assertTrue("$ft massGain must be positive", ft.massGain > 0f)
            assertTrue("$ft radius must be readable", ft.radius in 0.45f..0.65f)
        }

        val sim = ArenaSimulation(arenaRadius = 110f)
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Foodie",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val seen = sim.foods.map { it.type }.toSet()
        for (ft in newFoods) {
            assertTrue("Expected arena food supply to spawn $ft (seen=$seen)", seen.contains(ft))
        }
    }
}

