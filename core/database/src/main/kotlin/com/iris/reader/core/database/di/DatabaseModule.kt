package com.iris.reader.core.database.di

import android.content.Context
import androidx.room.Room
import com.iris.reader.core.database.IrisReaderDatabase
import com.iris.reader.core.database.dao.AiArtifactDao
import com.iris.reader.core.database.dao.BookDao
import com.iris.reader.core.database.dao.BookSearchFtsDao
import com.iris.reader.core.database.dao.ExternalSourceDao
import com.iris.reader.core.database.dao.NoteAnnotationDao
import com.iris.reader.core.database.dao.ReadingSessionDao
import com.iris.reader.core.database.dao.VocabularyDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    private const val DATABASE_NAME = "iris_reader.db"

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): IrisReaderDatabase =
        Room.databaseBuilder(
            context,
            IrisReaderDatabase::class.java,
            DATABASE_NAME,
        ).build()

    @Provides
    fun provideBookDao(db: IrisReaderDatabase): BookDao = db.bookDao()

    @Provides
    fun provideNoteAnnotationDao(db: IrisReaderDatabase): NoteAnnotationDao = db.noteAnnotationDao()

    @Provides
    fun provideVocabularyDao(db: IrisReaderDatabase): VocabularyDao = db.vocabularyDao()

    @Provides
    fun provideAiArtifactDao(db: IrisReaderDatabase): AiArtifactDao = db.aiArtifactDao()

    @Provides
    fun provideReadingSessionDao(db: IrisReaderDatabase): ReadingSessionDao = db.readingSessionDao()

    @Provides
    fun provideExternalSourceDao(db: IrisReaderDatabase): ExternalSourceDao = db.externalSourceDao()

    @Provides
    fun provideBookSearchFtsDao(db: IrisReaderDatabase): BookSearchFtsDao = db.bookSearchFtsDao()
}
