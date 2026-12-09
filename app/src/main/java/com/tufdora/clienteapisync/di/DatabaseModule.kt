package com.tufdora.clienteapisync.di

import android.content.Context
import androidx.room.Room
import com.tufdora.clienteapisync.data.local.NotaDao
import com.tufdora.clienteapisync.data.local.NotasDatabase
import com.tufdora.clienteapisync.data.local.RoomTransactionRunner
import com.tufdora.clienteapisync.data.local.TransactionRunner
import com.tufdora.clienteapisync.data.notas.NotasRepository
import com.tufdora.clienteapisync.data.notas.OfflineFirstNotasRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Módulo Hilt de la base local y sus consumidores.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class DatabaseModule {

    @Binds
    @Singleton
    abstract fun bindTransactionRunner(impl: RoomTransactionRunner): TransactionRunner

    @Binds
    @Singleton
    abstract fun bindNotasRepository(impl: OfflineFirstNotasRepository): NotasRepository

    companion object {

        private const val DATABASE_NAME = "cliente_api_sync.db"

        @Provides
        @Singleton
        fun provideNotasDatabase(
            @ApplicationContext context: Context,
        ): NotasDatabase = Room.databaseBuilder(
            context,
            NotasDatabase::class.java,
            DATABASE_NAME,
        ).build()

        @Provides
        fun provideNotaDao(database: NotasDatabase): NotaDao = database.notaDao()
    }
}
