package com.iris.reader.engine.comic.di

import android.content.Context
import com.iris.reader.engine.comic.cache.ComicPageDiskCache
import com.iris.reader.engine.comic.image.AndroidComicImageInspector
import com.iris.reader.engine.comic.image.ComicImageInspector
import com.iris.reader.engine.comic.ocr.AndroidComicPageOcrRecognizer
import com.iris.reader.engine.comic.ocr.ComicPageOcrRecognizer
import com.iris.reader.engine.comic.progress.ComicProgressStore
import com.iris.reader.engine.comic.progress.RoomComicProgressStore
import com.iris.reader.engine.comic.repository.AndroidComicSourceOpener
import com.iris.reader.engine.comic.repository.ComicSourceOpener
import com.iris.reader.engine.comic.ui.ComicReaderGateway
import com.iris.reader.engine.comic.ui.DefaultComicReaderGateway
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
object ComicEngineModule {

    @Provides
    @Singleton
    fun provideComicPageDiskCache(@ApplicationContext context: Context): ComicPageDiskCache =
        ComicPageDiskCache(File(context.cacheDir, "comic_pages"))
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ComicEngineBindingsModule {

    @Binds
    @Singleton
    abstract fun bindComicProgressStore(impl: RoomComicProgressStore): ComicProgressStore

    @Binds
    @Singleton
    abstract fun bindComicImageInspector(impl: AndroidComicImageInspector): ComicImageInspector

    @Binds
    @Singleton
    abstract fun bindComicSourceOpener(impl: AndroidComicSourceOpener): ComicSourceOpener

    @Binds
    @Singleton
    abstract fun bindComicPageOcrRecognizer(impl: AndroidComicPageOcrRecognizer): ComicPageOcrRecognizer

    @Binds
    @Singleton
    abstract fun bindComicReaderGateway(impl: DefaultComicReaderGateway): ComicReaderGateway
}
