package com.iris.reader.feature.notes.di

import com.iris.reader.core.model.OfflineDictionaryLookup
import com.iris.reader.feature.notes.dictionary.AndroidDictionaryStorageDirProvider
import com.iris.reader.feature.notes.dictionary.DictionaryStorageDirProvider
import com.iris.reader.feature.notes.dictionary.StarDictManager
import com.iris.reader.feature.notes.repository.NoteAnnotationStore
import com.iris.reader.feature.notes.repository.RoomNoteAnnotationStore
import com.iris.reader.feature.notes.repository.RoomVocabularyStore
import com.iris.reader.feature.notes.repository.VocabularyStore
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class NotesDataModule {

    @Binds
    @Singleton
    abstract fun bindDictionaryStorageDirProvider(
        impl: AndroidDictionaryStorageDirProvider,
    ): DictionaryStorageDirProvider

    @Binds
    @Singleton
    abstract fun bindOfflineDictionaryLookup(
        impl: StarDictManager,
    ): OfflineDictionaryLookup

    @Binds
    @Singleton
    abstract fun bindNoteAnnotationStore(
        impl: RoomNoteAnnotationStore,
    ): NoteAnnotationStore

    @Binds
    @Singleton
    abstract fun bindVocabularyStore(
        impl: RoomVocabularyStore,
    ): VocabularyStore
}
