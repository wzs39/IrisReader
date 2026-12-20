package com.iris.reader.core.datastore.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.iris.reader.core.datastore.BookReaderOverrideStore
import com.iris.reader.core.datastore.SecureCredentialStore
import com.iris.reader.core.datastore.TinkCredentialStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

private val Context.irisUserPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "iris_reader_preferences",
)

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {

    @Provides
    @Singleton
    fun providePreferencesDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        context.irisUserPreferencesDataStore

    @Provides
    @Singleton
    fun provideBookReaderOverrideStore(@ApplicationContext context: Context): BookReaderOverrideStore =
        BookReaderOverrideStore(File(context.filesDir, "book_overrides"))
}

@Module
@InstallIn(SingletonComponent::class)
abstract class CredentialStoreModule {

    @Binds
    @Singleton
    abstract fun bindSecureCredentialStore(impl: TinkCredentialStore): SecureCredentialStore
}
