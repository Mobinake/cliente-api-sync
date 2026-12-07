package com.tufdora.clienteapisync.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.tufdora.clienteapisync.data.auth.AuthRepository
import com.tufdora.clienteapisync.data.auth.DefaultAuthRepository
import com.tufdora.clienteapisync.data.session.DataStoreSessionStore
import com.tufdora.clienteapisync.data.session.KeystoreTokenCipher
import com.tufdora.clienteapisync.data.session.SessionStore
import com.tufdora.clienteapisync.data.session.TokenCipher
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SessionModule {

    @Binds
    @Singleton
    abstract fun bindTokenCipher(impl: KeystoreTokenCipher): TokenCipher

    @Binds
    @Singleton
    abstract fun bindSessionStore(impl: DataStoreSessionStore): SessionStore

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: DefaultAuthRepository): AuthRepository

    companion object {
        private const val SESSION_DATASTORE_NAME = "session"

        @Provides
        @Singleton
        fun provideSessionDataStore(
            @ApplicationContext context: Context,
        ): DataStore<Preferences> {
            return PreferenceDataStoreFactory.create {
                context.preferencesDataStoreFile(SESSION_DATASTORE_NAME)
            }
        }
    }
}
