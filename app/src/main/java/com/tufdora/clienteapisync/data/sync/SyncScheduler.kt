package com.tufdora.clienteapisync.data.sync

/**
 * Dispara la sincronización de las notas pendientes sin bloquear al caller.
 */
interface SyncScheduler {
    fun enqueueSync()
}
