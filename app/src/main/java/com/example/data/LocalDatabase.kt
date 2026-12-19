package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "local_profile")
data class LocalProfileEntity(
    @PrimaryKey val id: String = LOCAL_PROFILE_ID,
    val displayName: String = "ViperPlayer",
    val totalGames: Long = 0L,
    val bestScore: Long = 0L,
    val highestLength: Long = 10L,
    val totalCoins: Long = 150L,
    val totalVictories: Long = 0L,
    val unlockedSkinsCsv: String = "emerald_viper",
    val unlockedEyesCsv: String = "classic_reptile",
    val unlockedAccessoriesCsv: String = "none",
    val unlockedTrailsCsv: String = "standard_spark",
    val equippedSkin: String = "emerald_viper",
    val equippedEye: String = "classic_reptile",
    val equippedAccessory: String = "none",
    val equippedTrail: String = "standard_spark",
    val equippedAvatar: String = "viper",
) {
    companion object {
        const val LOCAL_PROFILE_ID = "local_player"
    }
}

@Entity(tableName = "local_matches")
data class LocalMatchRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val playerName: String,
    val modeId: String,
    val arenaId: String,
    val score: Long,
    val maxLength: Long,
    val coinsEarned: Long,
    val rank: Int,
    val victory: Boolean,
    val playedAtMs: Long = System.currentTimeMillis(),
)

@Dao
interface LocalPlayerDao {
    @Query("SELECT * FROM local_profile WHERE id = :profileId LIMIT 1")
    fun observeProfile(profileId: String = LocalProfileEntity.LOCAL_PROFILE_ID): Flow<LocalProfileEntity?>

    @Query("SELECT * FROM local_profile WHERE id = :profileId LIMIT 1")
    suspend fun getProfileOnce(profileId: String = LocalProfileEntity.LOCAL_PROFILE_ID): LocalProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: LocalProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMatchRecord(record: LocalMatchRecordEntity)

    @Query("SELECT * FROM local_matches ORDER BY score DESC, playedAtMs DESC LIMIT 20")
    fun observeTopMatches(): Flow<List<LocalMatchRecordEntity>>
}

@Database(
    entities = [LocalProfileEntity::class, LocalMatchRecordEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class SnakeArenaDatabase : RoomDatabase() {
    abstract fun localPlayerDao(): LocalPlayerDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE local_profile ADD COLUMN equippedAvatar TEXT NOT NULL DEFAULT 'viper'")
            }
        }

        @Volatile
        private var instance: SnakeArenaDatabase? = null

        fun getInstance(context: Context): SnakeArenaDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SnakeArenaDatabase::class.java,
                    "snake_arena_offline.db",
                )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build().also { instance = it }
            }
    }
}
