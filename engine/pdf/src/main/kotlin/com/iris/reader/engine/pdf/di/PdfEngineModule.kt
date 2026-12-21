package com.iris.reader.engine.pdf.di

import com.iris.reader.engine.pdf.ocr.PdfRegionalOcrEngine
import com.iris.reader.engine.pdf.ocr.UnavailablePdfRegionalOcrEngine
import com.iris.reader.engine.pdf.progress.PdfProgressStore
import com.iris.reader.engine.pdf.progress.RoomPdfProgressStore
import com.iris.reader.engine.pdf.repository.AndroidPdfRendererFactory
import com.iris.reader.engine.pdf.repository.AndroidPdfSourceOpener
import com.iris.reader.engine.pdf.repository.PdfRendererFactory
import com.iris.reader.engine.pdf.repository.PdfSourceOpener
import com.iris.reader.engine.pdf.text.PdfPageTextLayerProvider
import com.iris.reader.engine.pdf.text.PdfTextWordExtractor
import com.iris.reader.engine.pdf.ui.DefaultPdfReaderGateway
import com.iris.reader.engine.pdf.ui.PdfReaderGateway
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PdfEngineModule {

    @Provides
    @Singleton
    fun providePdfTextLayerProvider(): PdfPageTextLayerProvider = PdfTextWordExtractor
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PdfEngineBindingsModule {

    @Binds
    @Singleton
    abstract fun bindPdfProgressStore(impl: RoomPdfProgressStore): PdfProgressStore

    @Binds
    @Singleton
    abstract fun bindPdfRegionalOcrEngine(impl: UnavailablePdfRegionalOcrEngine): PdfRegionalOcrEngine

    @Binds
    @Singleton
    abstract fun bindPdfSourceOpener(impl: AndroidPdfSourceOpener): PdfSourceOpener

    @Binds
    @Singleton
    abstract fun bindPdfRendererFactory(impl: AndroidPdfRendererFactory): PdfRendererFactory

    @Binds
    @Singleton
    abstract fun bindPdfReaderGateway(impl: DefaultPdfReaderGateway): PdfReaderGateway
}
