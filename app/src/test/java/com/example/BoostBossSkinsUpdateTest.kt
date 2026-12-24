package com.example

import com.example.engine.ArenaSimulation
import com.example.model.AiDifficulty
import com.example.model.ArenaTheme
import com.example.model.CosmeticCatalog
import com.example.model.GameMode
import com.example.model.RoomPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoostBossSkinsUpdateTest {

    @Test
    fun boostHysteresis_preventsRapidBlinkingOscillationWhenDrained() {
        val sim = ArenaSimulation()
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Zamo",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        player.invulnTimer = 0f
        player.boostEnergy = 3f
        sim.boostInputHeld = true

        var flips = 0
        var prevBoosting = player.boosting
        // Step ~1.8 seconds (108 frames at 60 Hz): drains to 0 once, locks out smoothly, recharges past 25%, re-engages cleanly
        repeat(108) {
            sim.step(1f / 60f)
            if (!player.alive) return@repeat
            if (player.boosting != prevBoosting) {
                flips++
                prevBoosting = player.boosting
            }
        }
        // Without hysteresis, energy oscillates around 4.0f causing 30+ flips.
        // With hysteresis (lockout until >= 25%), at most 3 clean transitions occur (off->on, on->off, off->on).
        assertTrue("Expected smooth boost transitions (<= 3), but saw $flips flips", flips <= 3)
    }

    @Test
    fun boostHysteresis_releasingBoostClearsLockoutImmediately() {
        val sim = ArenaSimulation()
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
        player.boostEnergy = 0f
        player.boostLockedOut = true
        sim.boostInputHeld = false
        sim.step(1f / 60f)
        assertFalse("Releasing boost should clear boostLockedOut", player.boostLockedOut)
    }

    @Test
    fun bossDefeat_transfersTitleToKillerShowsBannerAndAutoClears() {
        val sim = ArenaSimulation()
        sim.startMatch(
            mode = GameMode.CLASSIC_SURVIVAL,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Zamo",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        val boss = sim.snakes.first { it.isBoss }
        assertTrue(boss.isBoss)
        assertEquals(1, sim.snakes.count { it.isBoss })

        // Park other snakes far away and force a clean collision where Boss head hits Player body segment
        sim.snakes.forEach { if (it.id != player.id && it.id != boss.id) it.alive = false }
        player.resetAt(0f, 0f, 0f, 16f)
        player.invulnTimer = 0f
        val bodySeg = player.segments[4]
        boss.resetAt(bodySeg.x, bodySeg.z - 0.1f, (kotlin.math.PI / 2.0).toFloat(), 14f)
        boss.invulnTimer = 0f
        sim.step(0.03f)

        assertFalse("Original boss should be eliminated", boss.alive)
        assertFalse("Defeated boss must lose Boss title", boss.isBoss)
        assertTrue("Killer must inherit Boss title", player.isBoss)
        assertEquals("Exactly one snake may hold Boss title", 1, sim.snakes.count { it.isBoss })

        val hudAfterKill = sim.buildHudSnapshot()
        assertEquals("Zamo Defeated the BOSS!", hudAfterKill.bossDefeatedBannerText)
        assertTrue(hudAfterKill.bossDefeatedLabelActive)
        assertEquals("p1", hudAfterKill.bossOwnerUid)
        assertTrue(hudAfterKill.bossAlive)
        assertTrue(
            "Leaderboard should mark the new Boss owner",
            hudAfterKill.leaderboard.any { it.uid == "p1" && it.isBoss },
        )

        // Advance past 3.8s auto-hide timer (keep player alive & safe)
        player.invulnTimer = 10f
        repeat(240) {
            sim.step(1f / 60f)
        }
        val hudLater = sim.buildHudSnapshot()
        assertNull("Boss Defeated notification must auto-clear", hudLater.bossDefeatedBannerText)
        assertFalse(hudLater.bossDefeatedLabelActive)
        assertTrue("New Boss retains Boss identity after banner clears", player.isBoss)
        assertEquals(1, sim.snakes.count { it.isBoss })
    }

    @Test
    fun bossIdentity_consecutiveTransfersMaintainSingleBossInvariant() {
        val sim = ArenaSimulation()
        sim.startMatch(
            mode = GameMode.ENDLESS,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "p1",
            playerName = "Alpha",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
        )
        val player = sim.snakes.first { it.isPlayer }
        val originalBoss = sim.snakes.first { it.isBoss }
        val rivalAi = sim.snakes.first { !it.isPlayer && !it.isBoss }

        // First transfer: Player kills original Boss
        sim.applyRemoteBossTransfer(player.uid, originalBoss.name, player.name)
        assertTrue(player.isBoss)
        assertFalse(originalBoss.isBoss)
        assertFalse(rivalAi.isBoss)
        assertEquals(1, sim.snakes.count { it.isBoss })

        // Second transfer: Rival AI kills Player (new Boss)
        sim.applyRemoteBossTransfer(rivalAi.uid, player.name, rivalAi.name)
        assertTrue(rivalAi.isBoss)
        assertFalse(player.isBoss)
        assertFalse(originalBoss.isBoss)
        assertEquals(1, sim.snakes.count { it.isBoss })
        assertEquals("${rivalAi.name} Defeated the BOSS!", sim.buildHudSnapshot().bossDefeatedBannerText)
    }

    @Test
    fun bluetoothBossTransfer_syncRemoteBotsDoesNotRevertBossTitle() {
        val sim = ArenaSimulation()
        sim.startMatch(
            mode = GameMode.BLUETOOTH_MULTIPLAYER,
            theme = ArenaTheme.CLASSIC_DARK,
            difficulty = AiDifficulty.NORMAL,
            playerUid = "host_p1",
            playerName = "HostHero",
            skinId = "emerald_viper",
            eyeId = "classic_reptile",
            accessoryId = "none",
            trailId = "standard_spark",
            remotePlayers = listOf(
                RoomPlayer(
                    id = "guest_p2",
                    userId = "guest_p2",
                    displayName = "GuestAce",
                    skinId = "crimson_cobra",
                    ready = true,
                    alive = true,
                )
            ),
            spawnBotsLocally = false,
            btEndlessMode = true,
        )
        val guest = sim.snakes.first { it.uid == "guest_p2" }
        // First sync creates BOSS_UID remote bot
        sim.syncRemoteBots(
            listOf(
                RoomPlayer(
                    id = ArenaSimulation.BOSS_UID,
                    userId = ArenaSimulation.BOSS_UID,
                    displayName = "BOSS Zamo",
                    skinId = "zamo",
                    alive = true,
                    posX = 25.0,
                    posZ = 25.0,
                    length = 40L,
                )
            )
        )
        val bossBot = sim.snakes.first { it.uid == ArenaSimulation.BOSS_UID }
        assertTrue(bossBot.isBoss)

        // Apply remote Boss transfer to guest_p2
        sim.applyRemoteBossTransfer("guest_p2", "ZAMO", "GuestAce")
        assertTrue(guest.isBoss)
        assertFalse(bossBot.isBoss)
        assertEquals(1, sim.snakes.count { it.isBoss })

        // Subsequent BOTS sync must NOT revert Boss title back to BOSS_UID
        sim.syncRemoteBots(
            listOf(
                RoomPlayer(
                    id = ArenaSimulation.BOSS_UID,
                    userId = ArenaSimulation.BOSS_UID,
                    displayName = "BOSS Zamo",
                    skinId = "zamo",
                    alive = false,
                    posX = 25.0,
                    posZ = 25.0,
                    length = 40L,
                )
            )
        )
        assertTrue("guest_p2 must remain Boss after bot sync", guest.isBoss)
        assertFalse("Old boss bot must NOT regain Boss title", bossBot.isBoss)
        assertEquals(1, sim.snakes.count { it.isBoss })
    }

    @Test
    fun tenNewSkins_allExistWithUniqueIdsPatternsAndPreserveBossLegendaryPool() {
        val expectedNewSkins = mapOf(
            "golden_panda" to "Golden Panda",
            "arctic_fox" to "Arctic Fox",
            "peacock_royal" to "Peacock Royal",
            "forest_bear" to "Forest Bear",
            "mecha_striker" to "Mecha Striker",
            "chill_sloth" to "Chill Sloth",
            "steam_express" to "Steam Express",
            "cloud_unicorn" to "Cloud Unicorn",
            "midnight_cat" to "Midnight Cat",
            "white_tiger" to "White Tiger",
        )
        val allSkins = CosmeticCatalog.skins
        assertEquals("Expected 17 existing + 10 new = 27 total skins", 27, allSkins.size)
        assertEquals("All skin IDs must be unique", allSkins.size, allSkins.map { it.id }.toSet().size)

        expectedNewSkins.forEach { (id, name) ->
            val found = allSkins.firstOrNull { it.id == id }
            assertNotNull("Missing skin $id", found)
            assertEquals("Skin name mismatch for $id", name, found?.name)
            assertFalse("New skin $id must not be Legendary", found!!.isLegendary)
        }

        // Boss Legendary-only pool must remain strictly zamo, lishu, zaman
        val bossIds = CosmeticCatalog.legendarySkins.map { it.id }.toSet()
        assertEquals(setOf("zamo", "lishu", "zaman"), bossIds)
    }
}
