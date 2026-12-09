package com.tufdora.clienteapisync.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Base de datos local Room de notas.
 */
@Database(
    entities = [NotaEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class NotasDatabase : RoomDatabase() {
    abstract fun notaDao(): NotaDao
}
