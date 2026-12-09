package com.tufdora.clienteapisync.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * Ejecuta la cola de sincronización en segundo plano y traduce el resultado a WorkManager.
 */
@HiltWorker
class SyncNotasWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val syncer: NotasSyncer,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = when (syncer.syncPending()) {
        is SyncOutcome.Completed -> Result.success()
        SyncOutcome.Retry -> Result.retry()
        SyncOutcome.SessionExpired -> Result.success()
    }
}
