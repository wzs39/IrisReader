package com.iris.reader.feature.notes.di

import com.iris.reader.core.model.OfflineDictionaryLookup
import com.iris.reader.core.model.OfflineTranslationService
import com.iris.reader.core.model.ReaderStudyGateway
import com.iris.reader.core.model.RegionalOcrService
import com.iris.reader.core.model.TranslationModelManager
import com.iris.reader.feature.notes.dictionary.AndroidDictionaryStorageDirProvider
import com.iris.reader.feature.notes.dictionary.DictionaryStorageDirProvider
import com.iris.reader.feature.notes.dictionary.StarDictManager
import com.iris.reader.feature.notes.mlkit.MlKitRegionalOcrService
import com.iris.reader.feature.notes.mlkit.MlKitTranslationService
import com.iris.reader.feature.notes.repository.NoteAnnotationStore
import com.iris.reader.feature.notes.repository.RoomNoteAnnotationStore
import com.iris.reader.feature.notes.repository.RoomVocabularyStore
import com.iris.reader.feature.notes.repository.VocabularyStore
import com.iris.reader.feature.notes.study.DefaultReaderStudyGateway
import com.iris.reader.feature.notes.ui.DefaultNotesHubGateway
import com.iris.reader.feature.notes.ui.NotesHubGateway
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
    abstract fun bindOfflineTranslationService(
        impl: MlKitTranslationService,
    ): OfflineTranslationService

    @Binds
    @Singleton
    abstract fun bindTranslationModelManager(
        impl: MlKitTranslationService,
    ): TranslationModelManager

    @Binds
    @Singleton
    abstract fun bindRegionalOcrService(
        impl: MlKitRegionalOcrService,
    ): RegionalOcrService

    @Binds
    @Singleton
    abstract fun bindReaderStudyGateway(
        impl: DefaultReaderStudyGateway,
    ): ReaderStudyGateway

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

    @Binds
    @Singleton
    abstract fun bindNotesHubGateway(
        impl: DefaultNotesHubGateway,
    ): NotesHubGateway
}
