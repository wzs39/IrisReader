package com.iris.reader.feature.shelf.data

import com.iris.reader.core.database.dao.BookDao
import com.iris.reader.core.database.mapper.toEntity
import com.iris.reader.core.database.mapper.toModel
import com.iris.reader.core.model.Book
import com.iris.reader.feature.shelf.ingest.AndroidIngestStorageDirProvider
import com.iris.reader.feature.shelf.ingest.IngestStorageDirProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

interface ShelfBookStore {
    fun observeAll(): Flow<List<Book>>
    suspend fun findByFingerprint(fingerprint: String): Book?
    suspend fun insert(book: Book)
    suspend fun update(book: Book)
    suspend fun deleteById(id: String)
}

@Singleton
class RoomShelfBookStore @Inject constructor(
    private val bookDao: BookDao,
) : ShelfBookStore {
    override fun observeAll(): Flow<List<Book>> =
        bookDao.observeAll().map { entities -> entities.map { it.toModel() } }

    override suspend fun findByFingerprint(fingerprint: String): Book? =
        bookDao.findByFingerprint(fingerprint)?.toModel()

    override suspend fun insert(book: Book) {
        bookDao.insert(book.toEntity())
    }

    override suspend fun update(book: Book) {
        bookDao.update(book.toEntity())
    }

    override suspend fun deleteById(id: String) {
        bookDao.deleteById(id)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ShelfModule {
    @Binds
    @Singleton
    abstract fun bindShelfBookStore(impl: RoomShelfBookStore): ShelfBookStore

    @Binds
    @Singleton
    abstract fun bindIngestStorageDirProvider(impl: AndroidIngestStorageDirProvider): IngestStorageDirProvider
}
