package com.c7c9d5.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.c7c9d5.data.entity.IncomingDropEntity
import com.c7c9d5.data.entity.PairedHubEntity
import com.c7c9d5.data.entity.SyncProfileEntity
import com.c7c9d5.data.entity.SyncedFileRecordEntity
import com.c7c9d5.data.entity.TransferLogEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncProfileDao {
    @Query("SELECT * FROM sync_profiles ORDER BY createdEpochMs DESC")
    fun observeAll(): Flow<List<SyncProfileEntity>>

    @Query("SELECT * FROM sync_profiles WHERE enabled = 1 ORDER BY createdEpochMs DESC")
    suspend fun getEnabled(): List<SyncProfileEntity>

    @Query("SELECT * FROM sync_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SyncProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: SyncProfileEntity): Long

    @Update
    suspend fun update(profile: SyncProfileEntity)

    @Query("UPDATE sync_profiles SET lastSyncedEpochMs = :epochMs WHERE id = :id")
    suspend fun updateLastSynced(id: Long, epochMs: Long)

    @Query("DELETE FROM sync_profiles WHERE id = :id")
    suspend fun removeProfileRecord(id: Long)
}

@Dao
interface PairedHubDao {
    @Query("SELECT * FROM paired_hubs ORDER BY lastSeenEpochMs DESC")
    fun observeAll(): Flow<List<PairedHubEntity>>

    @Query("SELECT * FROM paired_hubs WHERE hubId = :hubId LIMIT 1")
    suspend fun getById(hubId: String): PairedHubEntity?

    @Query("SELECT * FROM paired_hubs ORDER BY lastSeenEpochMs DESC")
    suspend fun getAll(): List<PairedHubEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(hub: PairedHubEntity)

    @Query("UPDATE paired_hubs SET lanHost = :lanHost, lanPort = :lanPort, lastSeenEpochMs = :epochMs WHERE hubId = :hubId")
    suspend fun updateEndpoint(hubId: String, lanHost: String, lanPort: Int, epochMs: Long)

    @Query("DELETE FROM paired_hubs WHERE hubId = :hubId")
    suspend fun removePairing(hubId: String)
}

@Dao
interface SyncedFileRecordDao {
    @Query("SELECT * FROM synced_file_records WHERE destinationId = :destinationId AND fastFingerprint = :fastFingerprint LIMIT 1")
    suspend fun findByDestinationAndFingerprint(destinationId: String, fastFingerprint: String): SyncedFileRecordEntity?

    @Query("SELECT fastFingerprint FROM synced_file_records WHERE destinationId = :destinationId")
    suspend fun getFingerprintsForDestination(destinationId: String): List<String>

    @Query("SELECT COUNT(*) FROM synced_file_records WHERE destinationId = :destinationId")
    fun observeCountForDestination(destinationId: String): Flow<Int>

    @Query("SELECT * FROM synced_file_records ORDER BY captureEpochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<SyncedFileRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(record: SyncedFileRecordEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: SyncedFileRecordEntity): Long
}

@Dao
interface TransferLogDao {
    @Query("SELECT * FROM transfer_logs ORDER BY startedEpochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<TransferLogEntity>>

    @Query("SELECT * FROM transfer_logs ORDER BY startedEpochMs DESC")
    suspend fun getAll(): List<TransferLogEntity>

    @Query("SELECT COALESCE(SUM(rawBytes), 0) FROM transfer_logs WHERE status = 'VERIFIED'")
    fun observeTotalRawBytes(): Flow<Long>

    @Query("SELECT COALESCE(SUM(wireBytes), 0) FROM transfer_logs WHERE status = 'VERIFIED'")
    fun observeTotalWireBytes(): Flow<Long>

    @Query("SELECT COALESCE(SUM(failoverCount), 0) FROM transfer_logs")
    fun observeTotalFailovers(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(log: TransferLogEntity)
}

@Dao
interface IncomingDropDao {
    @Query("SELECT * FROM incoming_drops ORDER BY receivedEpochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<IncomingDropEntity>>

    @Query("SELECT * FROM incoming_drops WHERE dropId = :dropId LIMIT 1")
    suspend fun getById(dropId: String): IncomingDropEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(drop: IncomingDropEntity)
}
