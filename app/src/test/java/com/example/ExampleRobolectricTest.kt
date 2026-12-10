package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.BluetoothMultiplayerManager
import com.example.data.LocalPlayerRepository
import com.example.data.SnakeArenaDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name and firestore database id from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        val dbId = context.getString(R.string.firestore_database_id)
        assertEquals("Venom", appName)
        assertTrue(dbId.isNotBlank())
    }

    @Test
    fun `offline room repository initializes profile, unlocks skin, and records match`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, SnakeArenaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = LocalPlayerRepository(db.localPlayerDao())
            val initial = repo.ensureInitialized("OfflineAce")
            assertEquals("OfflineAce", initial.displayName)
            assertEquals(150L, initial.totalCoins)

            // Unlock Crimson Cobra (80 coins) completely offline
            val buyResult = repo.unlockAndEquipSkin("crimson_cobra")
            assertTrue(buyResult.isSuccess)

            val updated = repo.recordMatchResult(
                modeId = "classic_survival",
                arenaId = "classic_dark",
                score = 920,
                maxLength = 64,
                coinsEarned = 35,
                rank = 1,
                victory = true,
            )
            assertEquals(105L, updated.totalCoins)
            assertEquals("crimson_cobra", updated.equippedSkin)
            assertEquals(920L, updated.bestScore)
            assertEquals(1L, updated.totalVictories)

            val leaderboard = repo.observeOfflineLeaderboard().first()
            assertTrue(leaderboard.any { it.id == "local_self" && it.bestScore == 920L })
        } finally {
            db.close()
        }
    }

    @Test
    fun `bluetooth manager exposes Android 12+ nearby permissions cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bt = BluetoothMultiplayerManager(context)
        try {
            val perms = bt.requiredPermissions()
            assertTrue(perms.isNotEmpty())
        } finally {
            bt.release()
        }
    }
}
