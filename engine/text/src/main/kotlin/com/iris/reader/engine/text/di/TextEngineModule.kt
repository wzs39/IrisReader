package com.iris.reader.engine.text.di

import android.content.Context
import com.iris.reader.engine.text.progress.ReadingProgressStore
import com.iris.reader.engine.text.progress.RoomReadingProgressStore
import com.iris.reader.engine.text.txt.TxtChapterCache
import com.iris.reader.engine.text.ui.DefaultTextReaderGateway
import com.iris.reader.engine.text.ui.TextReaderGateway
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object TextEngineModule {

    @Provides
    @Singleton
    fun provideTxtChapterCache(@ApplicationContext context: Context): TxtChapterCache =
        TxtChapterCache(File(context.cacheDir, "txt_chapters"))
}

@Module
@InstallIn(SingletonComponent::class)
abstract class TextEngineBindingsModule {

    @Binds
    @Singleton
    abstract fun bindReadingProgressStore(impl: RoomReadingProgressStore): ReadingProgressStore

    @Binds
    @Singleton
    abstract fun bindTextReaderGateway(impl: DefaultTextReaderGateway): TextReaderGateway
}
