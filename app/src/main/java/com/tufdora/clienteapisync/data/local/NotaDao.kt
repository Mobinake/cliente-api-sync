package com.tufdora.clienteapisync.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Acceso a la tabla `notas`.
 */
@Dao
interface NotaDao {

    @Query(
        """
        SELECT * FROM notas
        WHERE owner_username = :ownerUsername
        ORDER BY fecha_atencion DESC, COALESCE(remote_updated_at, '') DESC, local_updated_at DESC
        """,
    )
    fun observeByOwner(ownerUsername: String): Flow<List<NotaEntity>>

    @Query("SELECT * FROM notas WHERE id = :id AND owner_username = :ownerUsername")
    suspend fun getById(id: String, ownerUsername: String): NotaEntity?

    @Query("SELECT id FROM notas WHERE owner_username = :ownerUsername AND sync_status != 'SYNCED'")
    suspend fun getUnsyncedIds(ownerUsername: String): List<String>

    @Upsert
    suspend fun upsertAll(entities: List<NotaEntity>)

    @Upsert
    suspend fun upsert(entity: NotaEntity)

    /**
     * Borra notas sincronizadas ausentes en el servidor. Con [keepIds] vacío usar
     * [deleteAllSynced]: `NOT IN ()` no es SQL válido.
     */
    @Query(
        """
        DELETE FROM notas
        WHERE owner_username = :ownerUsername
          AND sync_status = 'SYNCED'
          AND id NOT IN (:keepIds)
        """,
    )
    suspend fun deleteSyncedNotIn(ownerUsername: String, keepIds: List<String>)

    @Query("DELETE FROM notas WHERE owner_username = :ownerUsername AND sync_status = 'SYNCED'")
    suspend fun deleteAllSynced(ownerUsername: String)

    @Query(
        """
        SELECT * FROM notas
        WHERE owner_username = :ownerUsername AND sync_status = 'PENDING'
        ORDER BY local_updated_at ASC
        """,
    )
    suspend fun getPendingByOwner(ownerUsername: String): List<NotaEntity>

    @Query(
        """
        UPDATE notas
        SET sync_status = 'SYNCED',
            remote_updated_at = :remoteUpdatedAt,
            last_sync_error = NULL
        WHERE id = :id
          AND owner_username = :ownerUsername
          AND local_updated_at = :expectedLocalUpdatedAt
        """,
    )
    suspend fun markSynced(
        id: String,
        ownerUsername: String,
        expectedLocalUpdatedAt: Long,
        remoteUpdatedAt: String,
    ): Int

    @Query(
        """
        UPDATE notas
        SET sync_status = 'FAILED', last_sync_error = :error
        WHERE id = :id AND owner_username = :ownerUsername
        """,
    )
    suspend fun markFailed(id: String, ownerUsername: String, error: String)

    @Query(
        """
        UPDATE notas
        SET sync_status = 'PENDING', last_sync_error = NULL, local_updated_at = :localUpdatedAt
        WHERE id = :id AND owner_username = :ownerUsername
        """,
    )
    suspend fun markPending(id: String, ownerUsername: String, localUpdatedAt: Long)
}
