package com.c7c9d5.data.repository

import com.c7c9d5.data.db.C7C9D5Database
import com.c7c9d5.data.entity.IncomingDropEntity
import com.c7c9d5.data.entity.PairedHubEntity
import com.c7c9d5.data.entity.SyncProfileEntity
import com.c7c9d5.data.entity.SyncedFileRecordEntity
import com.c7c9d5.data.entity.TransferLogEntity
import com.c7c9d5.data.security.TokenStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class StorageAnalyticsSummary(
    val totalRawBytes: Long = 0L,
    val totalWireBytes: Long = 0L,
    val totalFailovers: Int = 0
) {
    val bytesSavedByZstd: Long
        get() = (totalRawBytes - totalWireBytes).coerceAtLeast(0L)

    val savingsPercent: Float
        get() = if (totalRawBytes > 0L) {
            (bytesSavedByZstd.toFloat() / totalRawBytes.toFloat()) * 100f
        } else {
            0f
        }
}

/**
 * Single source of truth for Room persistence and encrypted Bearer tokens.
 * Strictly non-destructive with respect to user files on disk.
 */
class C7C9D5Repository(
    private val db: C7C9D5Database,
    private val tokenStore: TokenStore
) {
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    // --- Reactive Flows for UI ---

    fun observeProfiles(): Flow<List<SyncProfileEntity>> = db.syncProfileDao().observeAll()

    fun observePairedHubs(): Flow<List<PairedHubEntity>> = db.pairedHubDao().observeAll()

    fun observeRecentTransferLogs(limit: Int = 100): Flow<List<TransferLogEntity>> =
        db.transferLogDao().observeRecent(limit)

    fun observeRecentIncomingDrops(limit: Int = 50): Flow<List<IncomingDropEntity>> =
        db.incomingDropDao().observeRecent(limit)

    fun observeRecentSyncedFiles(limit: Int = 200): Flow<List<SyncedFileRecordEntity>> =
        db.syncedFileRecordDao().observeRecent(limit)

    fun observeSyncedCountForDestination(destinationId: String): Flow<Int> =
        db.syncedFileRecordDao().observeCountForDestination(destinationId)

    fun observeAnalyticsSummary(): Flow<StorageAnalyticsSummary> = combine(
        db.transferLogDao().observeTotalRawBytes(),
        db.transferLogDao().observeTotalWireBytes(),
        db.transferLogDao().observeTotalFailovers()
    ) { raw, wire, failovers ->
        StorageAnalyticsSummary(
            totalRawBytes = raw,
            totalWireBytes = wire,
            totalFailovers = failovers
        )
    }

    // --- Sync Profiles ---

    suspend fun getProfile(id: Long): SyncProfileEntity? = db.syncProfileDao().getById(id)

    suspend fun getEnabledProfiles(): List<SyncProfileEntity> = db.syncProfileDao().getEnabled()

    suspend fun saveProfile(profile: SyncProfileEntity): Long = db.syncProfileDao().upsert(profile)

    suspend fun markProfileSynced(id: Long, epochMs: Long = System.currentTimeMillis()) {
        db.syncProfileDao().updateLastSynced(id, epochMs)
    }

    suspend fun removeProfileConfiguration(id: Long) {
        db.syncProfileDao().removeProfileRecord(id)
    }

    // --- Paired Hubs & Encrypted Tokens ---

    suspend fun getPairedHub(hubId: String): PairedHubEntity? = db.pairedHubDao().getById(hubId)

    suspend fun getAllPairedHubs(): List<PairedHubEntity> = db.pairedHubDao().getAll()

    suspend fun savePairedHub(hub: PairedHubEntity, bearerToken: String) {
        tokenStore.saveToken(hub.tokenKeyAlias, bearerToken)
        db.pairedHubDao().upsert(hub)
    }

    suspend fun updateHubEndpoint(hubId: String, lanHost: String, lanPort: Int) {
        db.pairedHubDao().updateEndpoint(hubId, lanHost, lanPort, System.currentTimeMillis())
    }

    fun getHubBearerToken(hub: PairedHubEntity): String? = tokenStore.getToken(hub.tokenKeyAlias)

    suspend fun unpairHub(hubId: String) {
        val existing = db.pairedHubDao().getById(hubId)
        if (existing != null) {
            tokenStore.removeToken(existing.tokenKeyAlias)
        }
        db.pairedHubDao().removePairing(hubId)
    }

    // --- Multi-Destination Synced File Index ---

    suspend fun isAlreadySynced(destinationId: String, fastFingerprint: String): Boolean =
        db.syncedFileRecordDao().findByDestinationAndFingerprint(destinationId, fastFingerprint) != null

    suspend fun getKnownFingerprints(destinationId: String): Set<String> =
        db.syncedFileRecordDao().getFingerprintsForDestination(destinationId).toHashSet()

    suspend fun recordSyncedFile(record: SyncedFileRecordEntity): Long =
        db.syncedFileRecordDao().upsert(record)

    // --- Transfer Logs & Reports ---

    suspend fun recordTransferLog(log: TransferLogEntity) {
        db.transferLogDao().upsert(log)
    }

    suspend fun exportTransferLogsJson(): String {
        val logs = db.transferLogDao().getAll()
        return json.encodeToString(logs)
    }

    suspend fun exportTransferLogsCsv(): String {
        val logs = db.transferLogDao().getAll()
        val sb = StringBuilder()
        sb.appendLine("session_id,profile_id,direction,transport,failover_count,files_transferred,raw_bytes,wire_bytes,zstd_saved_bytes,started_epoch_ms,finished_epoch_ms,status,note")
        for (log in logs) {
            val escapedNote = log.summaryNote.replace("\"", "\"\"")
            sb.appendLine(
                "${log.sessionId},${log.profileId ?: ""},${log.direction},${log.activeTransport}," +
                    "${log.failoverCount},${log.filesTransferred},${log.rawBytes},${log.wireBytes}," +
                    "${log.bytesSavedByZstd},${log.startedEpochMs},${log.finishedEpochMs ?: ""},${log.status},\"$escapedNote\""
            )
        }
        return sb.toString()
    }

    // --- Incoming Drops ---

    suspend fun recordIncomingDrop(drop: IncomingDropEntity) {
        db.incomingDropDao().upsert(drop)
    }

    suspend fun getIncomingDrop(dropId: String): IncomingDropEntity? =
        db.incomingDropDao().getById(dropId)
}
