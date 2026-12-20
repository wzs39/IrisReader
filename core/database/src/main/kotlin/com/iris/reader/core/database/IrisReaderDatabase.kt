package com.iris.reader.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.iris.reader.core.database.converter.IrisTypeConverters
import com.iris.reader.core.database.dao.AiArtifactDao
import com.iris.reader.core.database.dao.BookDao
import com.iris.reader.core.database.dao.BookSearchFtsDao
import com.iris.reader.core.database.dao.ExternalSourceDao
import com.iris.reader.core.database.dao.NoteAnnotationDao
import com.iris.reader.core.database.dao.ReadingSessionDao
import com.iris.reader.core.database.dao.VocabularyDao
import com.iris.reader.core.database.entity.AiArtifactEntity
import com.iris.reader.core.database.entity.BookEntity
import com.iris.reader.core.database.entity.BookSearchFtsEntity
import com.iris.reader.core.database.entity.ExternalSourceEntity
import com.iris.reader.core.database.entity.NoteAnnotationEntity
import com.iris.reader.core.database.entity.ReadingSessionEntity
import com.iris.reader.core.database.entity.VocabularyEntity

@Database(
    entities = [
        BookEntity::class,
        NoteAnnotationEntity::class,
        VocabularyEntity::class,
        AiArtifactEntity::class,
        ReadingSessionEntity::class,
        ExternalSourceEntity::class,
        BookSearchFtsEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(IrisTypeConverters::class)
abstract class IrisReaderDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun noteAnnotationDao(): NoteAnnotationDao
    abstract fun vocabularyDao(): VocabularyDao
    abstract fun aiArtifactDao(): AiArtifactDao
    abstract fun readingSessionDao(): ReadingSessionDao
    abstract fun externalSourceDao(): ExternalSourceDao
    abstract fun bookSearchFtsDao(): BookSearchFtsDao
}
