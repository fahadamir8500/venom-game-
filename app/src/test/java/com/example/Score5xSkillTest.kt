package com.example

import com.example.engine.ArenaSimulation
import com.example.engine.FoodEntity
import com.example.model.AiDifficulty
import com.example.model.ArenaTheme
import com.example.model.FoodType
import com.example.model.GameMode
import com.example.model.SkillCatalog
import com.example.model.SkillType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Score5xSkillTest {

    private fun startSim(mode: GameMode): ArenaSimulation {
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
    fun `score 5x skill is registered in catalog with scaled duration and 5x power`() {
        assertTrue(SkillCatalog.equippableSkills.contains(SkillType.SCORE_5X))
        val lv1 = SkillCatalog.statsFor(SkillType.SCORE_5X, 1)
        val lv5 = SkillCatalog.statsFor(SkillType.SCORE_5X, 5)
        assertEquals(5.0f, lv1.powerMultiplier, 0.001f)
        assertEquals(5.0f, lv5.powerMultiplier, 0.001f)
        assertTrue("Level 5 duration must exceed level 1", lv5.durationSec > lv1.durationSec)
        assertTrue("Level 5 cooldown must be shorter than level 1", lv5.cooldownSec < lv1.cooldownSec)
        assertEquals("5X", lv1.powerValueText)
    }

    @Test
    fun `score 5x multiplies food points by 5x while active and returns to 1x after expiry`() {
        for (mode in listOf(GameMode.CLASSIC_SURVIVAL, GameMode.BLUETOOTH_MULTIPLAYER, GameMode.MULTIPLAYER_BATTLE, GameMode.PRIVATE_ROOM)) {
            val sim = startSim(mode)
            val player = sim.snakes.first { it.isPlayer }
            sim.snakes.forEach { if (!it.isPlayer && !it.isBoss) it.alive = false }
            sim.snakes.firstOrNull { it.isBoss }?.let {
                it.resetAt(55f, 55f, 0f, 15f)
                it.invulnTimer = 20f
            }
            sim.foods.clear()
            player.resetAt(0f, 0f, 0f, 12f)
            player.score = 0
            player.heldSkill = SkillType.SCORE_5X

            assertTrue("Should activate SCORE_5X in $mode", sim.triggerPlayerSkill(SkillType.SCORE_5X))
            val snapActive = sim.buildHudSnapshot()
            assertEquals(SkillType.SCORE_5X.id, snapActive.activeSkillId)
            assertTrue("Countdown timer must be active", snapActive.activeSkillRemainingSec > 7f)

            sim.foods.add(FoodEntity(id = 10, type = FoodType.APPLE, x = player.headX + 0.1f, z = player.headZ))
            sim.step(0.016f)
            assertEquals("Food must award 5x points in $mode", FoodType.APPLE.points * 5, player.score)

            // Expire timer and verify 1x points return
            player.activeSkillTimer = 0f
            player.activeSkillId = ""
            sim.foods.clear()
            val scoreBeforeExpiry = player.score
            sim.foods.add(FoodEntity(id = 11, type = FoodType.APPLE, x = player.headX + 0.1f, z = player.headZ))
            sim.step(0.016f)
            assertEquals("Food must award 1x points after expiry in $mode", scoreBeforeExpiry + FoodType.APPLE.points, player.score)
        }
    }

    @Test
    fun `score 5x multiplies elimination bounty and boss defeat toast fades out cleanly`() {
        val sim = startSim(GameMode.ARENA_BATTLE)
        val player = sim.snakes.first { it.isPlayer }
        val boss = sim.snakes.first { it.isBoss }
        sim.snakes.forEach { if (it.id != player.id && it.id != boss.id) it.alive = false }
        sim.foods.clear()

        player.resetAt(0f, 18f, 0f, 20f)
        player.invulnTimer = 0f
        player.score = 0
        player.heldSkill = SkillType.SCORE_5X
        assertTrue(sim.triggerPlayerSkill(SkillType.SCORE_5X))

        val seg = player.segments[4]
        boss.resetAt(seg.x, seg.z, 1.57f, 18f)
        boss.invulnTimer = 0f
        boss.prevHeadX = seg.x
        boss.prevHeadZ = seg.z

        sim.step(0.016f)
        assertEquals("Boss elimination bounty must be 5x (2500)", 2500, player.score)
        assertNotNull("Boss defeat notification must appear", sim.buildHudSnapshot().bossDefeatedBannerText)

        // Advance past ~2.8s display duration so banner smoothly exits
        repeat(75) { sim.step(0.045f) }
        assertNull("Boss defeat notification must clear after brief display", sim.buildHudSnapshot().bossDefeatedBannerText)
    }
}
