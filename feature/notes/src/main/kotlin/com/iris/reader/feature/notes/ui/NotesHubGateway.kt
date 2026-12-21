package com.iris.reader.feature.notes.ui

import android.content.Context
import android.net.Uri
import com.iris.reader.core.database.dao.BookDao
import com.iris.reader.core.database.dao.ReadingSessionDao
import com.iris.reader.core.database.mapper.toModel
import com.iris.reader.core.datastore.UserPreferences
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.ImportedDictionary
import com.iris.reader.core.model.NoteAnnotation
import com.iris.reader.core.model.OcrScript
import com.iris.reader.core.model.ReadingSession
import com.iris.reader.core.model.TranslationLanguagePack
import com.iris.reader.core.model.TranslationModelManager
import com.iris.reader.core.model.VocabularyEntry
import com.iris.reader.feature.notes.dictionary.StarDictManager
import com.iris.reader.feature.notes.repository.NotesRepository
import com.iris.reader.feature.notes.repository.VocabularyRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

interface NotesHubGateway {
    fun observeBooks(): Flow<List<Book>>
    fun observeReadingSessions(): Flow<List<ReadingSession>>
    fun observeNotes(): Flow<List<NoteAnnotation>>
    fun observeVocabulary(): Flow<List<VocabularyEntry>>
    val dictionaries: StateFlow<List<ImportedDictionary>>
    val userPreferences: Flow<UserPreferences>

    suspend fun updateNote(
        note: NoteAnnotation,
        highlightColorKey: String,
        comment: String,
    ): NoteAnnotation

    suspend fun softDeleteNote(id: String)
    suspend fun softDeleteVocabulary(id: String)

    suspend fun importDictionaryZip(uri: Uri): Result<ImportedDictionary>
    suspend fun importDictionaryFolder(treeUri: Uri): Result<ImportedDictionary>
    suspend fun setDictionaryEnabled(id: String, enabled: Boolean)
    suspend fun reorderDictionaries(orderedIds: List<String>)
    suspend fun deleteDictionary(id: String): Boolean

    suspend fun listLanguagePacks(): List<TranslationLanguagePack>
    suspend fun downloadLanguagePack(langCode: String, requireWifi: Boolean = false): Result<Unit>
    suspend fun deleteLanguagePack(langCode: String): Result<Unit>

    suspend fun setTranslationTargetLanguage(langCode: String)
    suspend fun setAutoTranslateOnLookupMiss(enabled: Boolean)
    suspend fun setOcrScript(script: OcrScript)
}

@Singleton
class DefaultNotesHubGateway @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bookDao: BookDao,
    private val readingSessionDao: ReadingSessionDao,
    private val notesRepository: NotesRepository,
    private val vocabularyRepository: VocabularyRepository,
    private val starDictManager: StarDictManager,
    private val preferencesRepository: UserPreferencesRepository,
    private val translationModelManager: TranslationModelManager,
) : NotesHubGateway {

    override fun observeBooks(): Flow<List<Book>> =
        bookDao.observeAll().map { entities -> entities.map { it.toModel() } }

    override fun observeReadingSessions(): Flow<List<ReadingSession>> =
        readingSessionDao.observeAllActive().map { entities -> entities.map { it.toModel() } }

    override fun observeNotes(): Flow<List<NoteAnnotation>> = notesRepository.observeAllActive()

    override fun observeVocabulary(): Flow<List<VocabularyEntry>> = vocabularyRepository.observeAllActive()

    override val dictionaries: StateFlow<List<ImportedDictionary>> = starDictManager.dictionaries

    override val userPreferences: Flow<UserPreferences> = preferencesRepository.preferences

    override suspend fun updateNote(
        note: NoteAnnotation,
        highlightColorKey: String,
        comment: String,
    ): NoteAnnotation = notesRepository.updateNote(
        note = note,
        highlightColorKey = highlightColorKey,
        comment = comment,
    )

    override suspend fun softDeleteNote(id: String) {
        notesRepository.softDelete(id)
    }

    override suspend fun softDeleteVocabulary(id: String) {
        vocabularyRepository.softDelete(id)
    }

    override suspend fun importDictionaryZip(uri: Uri): Result<ImportedDictionary> =
        starDictManager.importFromSafZip(context, uri)

    override suspend fun importDictionaryFolder(treeUri: Uri): Result<ImportedDictionary> =
        starDictManager.importFromSafFolder(context, treeUri)

    override suspend fun setDictionaryEnabled(id: String, enabled: Boolean) {
        starDictManager.setEnabled(id, enabled)
    }

    override suspend fun reorderDictionaries(orderedIds: List<String>) {
        orderedIds.forEachIndexed { index, id ->
            starDictManager.updatePriority(id, index)
        }
    }

    override suspend fun deleteDictionary(id: String): Boolean =
        starDictManager.deleteDictionary(id)

    override suspend fun listLanguagePacks(): List<TranslationLanguagePack> =
        translationModelManager.listCommonLanguages()

    override suspend fun downloadLanguagePack(langCode: String, requireWifi: Boolean): Result<Unit> =
        translationModelManager.downloadModel(langCode, requireWifi)

    override suspend fun deleteLanguagePack(langCode: String): Result<Unit> =
        translationModelManager.deleteModel(langCode)

    override suspend fun setTranslationTargetLanguage(langCode: String) {
        preferencesRepository.setTranslationTargetLanguage(langCode)
    }

    override suspend fun setAutoTranslateOnLookupMiss(enabled: Boolean) {
        preferencesRepository.setAutoTranslateOnLookupMiss(enabled)
    }

    override suspend fun setOcrScript(script: OcrScript) {
        preferencesRepository.setOcrScript(script)
    }
}
