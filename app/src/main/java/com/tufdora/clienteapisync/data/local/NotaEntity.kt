package com.tufdora.clienteapisync.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Nota persistida en Room; `owner_username` aísla los datos por cuenta.
 */
@Entity(
    tableName = "notas",
    indices = [
        Index(value = ["owner_username", "fecha_atencion", "local_updated_at"]),
        Index(value = ["owner_username", "sync_status"]),
    ],
)
data class NotaEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "owner_username")
    val ownerUsername: String,
    val paciente: String,
    val contenido: String,
    @ColumnInfo(name = "fecha_atencion")
    val fechaAtencion: String,
    val estado: String,
    @ColumnInfo(name = "sync_status")
    val syncStatus: String,
    @ColumnInfo(name = "remote_updated_at")
    val remoteUpdatedAt: String?,
    @ColumnInfo(name = "local_updated_at")
    val localUpdatedAt: Long,
    @ColumnInfo(name = "last_sync_error")
    val lastSyncError: String?,
)
