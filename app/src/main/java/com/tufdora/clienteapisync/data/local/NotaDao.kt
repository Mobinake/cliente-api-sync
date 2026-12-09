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
}
