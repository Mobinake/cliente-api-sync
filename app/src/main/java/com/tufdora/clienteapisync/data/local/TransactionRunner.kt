package com.tufdora.clienteapisync.data.local

import androidx.room.withTransaction
import javax.inject.Inject

/**
 * Ejecuta bloques atómicos sobre la base local.
 */
interface TransactionRunner {
    suspend fun <R> runInTransaction(block: suspend () -> R): R
}

class RoomTransactionRunner @Inject constructor(
    private val database: NotasDatabase,
) : TransactionRunner {

    override suspend fun <R> runInTransaction(block: suspend () -> R): R =
        database.withTransaction { block() }
}
