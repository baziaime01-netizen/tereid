package com.example.data.local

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
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_candles", primaryKeys = ["symbol", "timeframeCode", "openTimeEpochMs"])
data class CachedCandleEntity(
    val symbol: String,
    val timeframeCode: String,
    val openTimeEpochMs: Long,
    val closeTimeEpochMs: Long,
    val marketTypeName: String,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double?,
    val timezoneId: String,
    val fetchedAtEpochMs: Long,
    val sourceId: String,
    val sourceName: String,
    val isClosed: Boolean,
    val isComplete: Boolean,
    val priceUnit: String,
    val quoteCurrency: String
)

@Entity(tableName = "signal_audit_log")
data class SignalAuditEntity(
    @PrimaryKey val signalId: String,
    val marketTypeName: String,
    val symbol: String,
    val timeframeCode: String,
    val directionName: String,
    val outputStatusName: String,
    val qualityScore: Int,
    val createdAtEpochMs: Long,
    val validUntilEpochMs: Long,
    val referencePrice: Double?,
    val invalidationPrice: Double?,
    val targetPrice: Double?,
    val stopLossPrice: Double?,
    val outcomeStatusName: String,
    val evaluatedAtEpochMs: Long?,
    val realizedMovePct: Double?,
    val algorithmVersion: String
)

@Entity(tableName = "paper_positions")
data class PaperPositionEntity(
    @PrimaryKey val id: String,
    val signalId: String,
    val marketTypeName: String,
    val symbol: String,
    val directionName: String,
    val entryPrice: Double,
    val stopLoss: Double,
    val targetPrice: Double,
    val invalidationPrice: Double,
    val notionalSizeUsd: Double,
    val openedAtEpochMs: Long,
    val validUntilEpochMs: Long,
    val statusName: String,
    val closedAtEpochMs: Long?,
    val exitPrice: Double?,
    val realizedPnlPct: Double?,
    val algorithmVersion: String,
    val noteFa: String
)

@Entity(tableName = "backtest_runs")
data class BacktestRunEntity(
    @PrimaryKey val runId: String,
    val symbol: String,
    val timeframeCode: String,
    val executedAtEpochMs: Long,
    val payloadJson: String
)

@Entity(tableName = "user_settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 1,
    val payloadJson: String
)

@Dao
interface CandleCacheDao {
    @Query("SELECT * FROM cached_candles WHERE symbol = :symbol AND timeframeCode = :timeframeCode ORDER BY openTimeEpochMs ASC")
    suspend fun getCandles(symbol: String, timeframeCode: String): List<CachedCandleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCandles(candles: List<CachedCandleEntity>)

    @Query("DELETE FROM cached_candles")
    suspend fun clearAllCache()
}

@Dao
interface SignalAuditDao {
    @Query("SELECT * FROM signal_audit_log ORDER BY createdAtEpochMs DESC")
    fun observeAllAuditRecords(): Flow<List<SignalAuditEntity>>

    @Query("SELECT * FROM signal_audit_log WHERE outcomeStatusName = 'PENDING' ORDER BY createdAtEpochMs ASC")
    suspend fun getPendingRecords(): List<SignalAuditEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAuditRecord(record: SignalAuditEntity)

    @Query("UPDATE signal_audit_log SET outcomeStatusName = :outcomeStatusName, evaluatedAtEpochMs = :evaluatedAtMs, realizedMovePct = :realizedMovePct WHERE signalId = :signalId")
    suspend fun updateAuditOutcome(
        signalId: String,
        outcomeStatusName: String,
        evaluatedAtMs: Long,
        realizedMovePct: Double?
    )
}

@Dao
interface PaperPositionDao {
    @Query("SELECT * FROM paper_positions ORDER BY openedAtEpochMs DESC")
    fun observeAllPositions(): Flow<List<PaperPositionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPosition(position: PaperPositionEntity)
}

@Dao
interface BacktestRunDao {
    @Query("SELECT * FROM backtest_runs ORDER BY executedAtEpochMs DESC LIMIT 20")
    fun observeRecentRuns(): Flow<List<BacktestRunEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRun(run: BacktestRunEntity)
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM user_settings WHERE id = 1")
    fun observeSettings(): Flow<SettingsEntity?>

    @Query("SELECT * FROM user_settings WHERE id = 1")
    suspend fun getSettingsOnce(): SettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSettings(settings: SettingsEntity)
}

@Database(
    entities = [
        CachedCandleEntity::class,
        SignalAuditEntity::class,
        PaperPositionEntity::class,
        BacktestRunEntity::class,
        SettingsEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AtlasDatabase : RoomDatabase() {
    abstract fun candleCacheDao(): CandleCacheDao
    abstract fun signalAuditDao(): SignalAuditDao
    abstract fun paperPositionDao(): PaperPositionDao
    abstract fun backtestRunDao(): BacktestRunDao
    abstract fun settingsDao(): SettingsDao
}

object AtlasDbProvider {
    @Volatile
    private var instance: AtlasDatabase? = null

    fun get(context: Context): AtlasDatabase =
        instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AtlasDatabase::class.java,
                "atlas_trader.db"
            ).build().also { instance = it }
        }
}
