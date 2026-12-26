package com.example

import com.example.engine.ArenaSimulation
import com.example.engine.FoodEntity
import com.example.model.AiDifficulty
import com.example.model.ArenaTheme
import com.example.model.FoodType
import com.example.model.GameMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class BoostLootBossLabelTest {

    private fun startCleanSim(mode: GameMode = GameMode.CLASSIC_SURVIVAL): ArenaSimulation {
        val sim = ArenaSimulation(arenaRadius = 90f)
        sim.startMatch(
            mode = mode,
            theme = ArenaTheme.NEON,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Hero",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        return sim
    }

    @Test
    fun `computeDeathLootScale scales strictly with snake size and stays bounded`() {
        val tiny = ArenaSimulation.computeDeathLootScale(mass = 2f, displayLength = 8, bodyRadius = 0.45f, isBoss = false)
        val small = ArenaSimulation.computeDeathLootScale(mass = 6f, displayLength = 24, bodyRadius = 0.58f, isBoss = false)
        val medium = ArenaSimulation.computeDeathLootScale(mass = 26f, displayLength = 75, bodyRadius = 0.85f, isBoss = false)
        val large = ArenaSimulation.computeDeathLootScale(mass = 65f, displayLength = 140, bodyRadius = 1.22f, isBoss = false)
        val boss = ArenaSimulation.computeDeathLootScale(mass = 50f, displayLength = 120, bodyRadius = 1.15f, isBoss = true)
        val megaBoss = ArenaSimulation.computeDeathLootScale(mass = 500f, displayLength = 999, bodyRadius = 4.0f, isBoss = true)

        assertTrue("Tiny scale must be clamped >= 0.72 (got $tiny)", tiny >= 0.72f)
        assertTrue("Small ($small) must be smaller than medium ($medium)", small < medium)
        assertTrue("Medium ($medium) must be smaller than large ($large)", medium < large)
        assertTrue("Boss ($boss) must receive larger scale than comparable non-boss", boss > ArenaSimulation.computeDeathLootScale(50f, 120, 1.15f, false))
        assertTrue("Mega boss scale must stay capped <= 1.85 (got $megaBoss)", megaBoss <= 1.85f)
    }

    private fun killVictimAndMeanLootScale(targetMass: Float, isBossVictim: Boolean): Pair<Float, List<FoodEntity>> {
        val sim = startCleanSim(mode = GameMode.ARENA_BATTLE)
        val player = sim.snakes.first { it.isPlayer }
        val victim = if (isBossVictim) {
            sim.snakes.first { it.isBoss }
        } else {
            sim.snakes.first { !it.isPlayer && !it.isBoss }
        }
        sim.snakes.forEach { if (it.id != player.id && it.id != victim.id) it.alive = false }
        sim.foods.clear()

        player.resetAt(0f, 18f, 0f, 18f)
        player.invulnTimer = 0f
        val targetSeg = player.segments[5]
        victim.resetAt(targetSeg.x, targetSeg.z, 1.57f, targetMass)
        victim.invulnTimer = 0f
        victim.score = (targetMass * 12f).toInt()
        victim.prevHeadX = targetSeg.x
        victim.prevHeadZ = targetSeg.z

        sim.step(0.016f)
        assertFalse("Victim must die on collision", victim.alive)
        val loot = sim.foods.filter { it.isDeathLoot }
        assertTrue("Death must drop loot items", loot.isNotEmpty())
        val meanScale = loot.map { it.sizeScale }.average().toFloat()
        return meanScale to loot
    }

    @Test
    fun `killing small medium large and boss snakes produces proportionally scaled spaced loot`() {
        val (smallScale, smallLoot) = killVictimAndMeanLootScale(targetMass = 6f, isBossVictim = false)
        val (mediumScale, mediumLoot) = killVictimAndMeanLootScale(targetMass = 28f, isBossVictim = false)
        val (largeScale, largeLoot) = killVictimAndMeanLootScale(targetMass = 64f, isBossVictim = false)
        val (bossScale, bossLoot) = killVictimAndMeanLootScale(targetMass = 64f, isBossVictim = true)

        assertTrue("Small loot scale ($smallScale) < medium ($mediumScale)", smallScale < mediumScale)
        assertTrue("Medium loot scale ($mediumScale) < large ($largeScale)", mediumScale < largeScale)
        assertTrue("Boss loot scale ($bossScale) > equal-mass regular snake ($largeScale)", bossScale > largeScale)

        // All scales bounded and adjacent items maintain balanced spacing without severe crowding
        for (lootSet in listOf(smallLoot, mediumLoot, largeLoot, bossLoot)) {
            assertTrue(lootSet.all { it.sizeScale in 0.72f..1.85f })
            if (lootSet.size >= 2) {
                var minPairDist = Float.MAX_VALUE
                for (i in 0 until lootSet.size) {
                    for (j in i + 1 until lootSet.size) {
                        val d = hypot(lootSet[i].x - lootSet[j].x, lootSet[i].z - lootSet[j].z)
                        if (d < minPairDist) minPairDist = d
                    }
                }
                assertTrue("Loot items must stay separated (minPairDist=$minPairDist)", minPairDist >= 0.35f)
            }
        }
    }

    @Test
    fun `remote loot drop preserves synced scale and clamps extreme values`() {
        val sim = startCleanSim()
        sim.foods.clear()

        sim.spawnRemoteLootDrop(
            x = 10f,
            z = 10f,
            coinCount = 6,
            eventId = 101L,
            spinePoints = floatArrayOf(10f, 10f, 12f, 10f, 14f, 10f, 16f, 10f),
            lootSizeScale = 1.55f,
        )
        val synced = sim.foods.filter { it.isDeathLoot }
        assertTrue("Expected remote loot spawned", synced.isNotEmpty())
        val meanSynced = synced.map { it.sizeScale }.average().toFloat()
        assertTrue("Synced scale should center near 1.55 (got $meanSynced)", meanSynced in 1.40f..1.72f)

        sim.foods.clear()
        sim.spawnRemoteLootDrop(
            x = -10f,
            z = -10f,
            coinCount = 4,
            eventId = 102L,
            spinePoints = floatArrayOf(-10f, -10f, -8f, -10f),
            lootSizeScale = 9.9f,
        )
        assertTrue("Extreme remote scale must clamp <= 1.85", sim.foods.all { it.sizeScale <= 1.85f })
    }

    @Test
    fun `scaled death loot gives proportionally higher reward while ambient food stays exact`() {
        val simAmbient = startCleanSim()
        val pAmbient = simAmbient.snakes.first { it.isPlayer }
        simAmbient.snakes.forEach { if (!it.isPlayer) it.alive = false }
        simAmbient.foods.clear()
        pAmbient.resetAt(0f, 0f, 0f, 10f)
        pAmbient.score = 0
        val baseHead = pAmbient.segments[0]
        simAmbient.foods.add(
            FoodEntity(id = 1, type = FoodType.APPLE, x = baseHead.x + 0.1f, z = baseHead.z, isDeathLoot = false, sizeScale = 1.8f),
        )
        simAmbient.step(0.016f)
        assertEquals("Ambient food must grant exact base points regardless of scale", FoodType.APPLE.points, pAmbient.score)

        val simSmall = startCleanSim()
        val pSmall = simSmall.snakes.first { it.isPlayer }
        simSmall.snakes.forEach { if (!it.isPlayer) it.alive = false }
        simSmall.foods.clear()
        pSmall.resetAt(0f, 0f, 0f, 10f)
        pSmall.score = 0
        simSmall.foods.add(
            FoodEntity(id = 2, type = FoodType.GOLD_COIN, x = pSmall.segments[0].x + 0.1f, z = pSmall.segments[0].z, isDeathLoot = true, sizeScale = 0.75f),
        )
        simSmall.step(0.016f)

        val simLarge = startCleanSim()
        val pLarge = simLarge.snakes.first { it.isPlayer }
        simLarge.snakes.forEach { if (!it.isPlayer) it.alive = false }
        simLarge.foods.clear()
        pLarge.resetAt(0f, 0f, 0f, 10f)
        pLarge.score = 0
        simLarge.foods.add(
            FoodEntity(id = 3, type = FoodType.GOLD_COIN, x = pLarge.segments[0].x + 0.1f, z = pLarge.segments[0].z, isDeathLoot = true, sizeScale = 1.80f),
        )
        simLarge.step(0.016f)

        assertTrue("Large death loot score (${pLarge.score}) must exceed small (${pSmall.score})", pLarge.score > pSmall.score)
        assertTrue("Large death loot mass (${pLarge.mass}) must exceed small (${pSmall.mass})", pLarge.mass > pSmall.mass)
    }

    @Test
    fun `boost flag stays off during normal play toggles cleanly while turning and turns off on release`() {
        val sim = startCleanSim()
        val player = sim.snakes.first { it.isPlayer }
        sim.snakes.forEach { if (!it.isPlayer) it.alive = false }
        player.resetAt(0f, 0f, 0f, 10f)

        // Normal cruising
        sim.steerAngleInput = 0f
        sim.boostInputHeld = false
        repeat(5) { sim.step(0.016f) }
        assertFalse("Boost must remain false during normal movement", sim.buildHudSnapshot().isBoosting)

        // Start boosting and turn sharply
        sim.steerAngleInput = 1.15f
        sim.boostInputHeld = true
        repeat(6) { sim.step(0.016f) }
        val boostSnap = sim.buildHudSnapshot()
        assertTrue("Boost must activate cleanly while boosting", boostSnap.isBoosting)
        val angleDuringTurn = boostSnap.playerAngle

        // Keep turning while boosting — playerAngle updates for directional streaks
        sim.steerAngleInput = -1.25f
        sim.boostInputHeld = true
        repeat(10) { sim.step(0.016f) }
        val turnSnap = sim.buildHudSnapshot()
        assertTrue("Boost must remain active while held during turns", turnSnap.isBoosting)
        assertTrue("playerAngle must track turning direction", kotlin.math.abs(turnSnap.playerAngle - angleDuringTurn) > 0.05f)

        // Release boost — must turn off immediately
        sim.steerAngleInput = -1.25f
        sim.boostInputHeld = false
        sim.step(0.016f)
        assertFalse("Boost must turn off promptly upon release", sim.buildHudSnapshot().isBoosting)
    }
}
