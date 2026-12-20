package com.iris.reader.engine.pdf

import com.iris.reader.core.model.BookFormat
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PdfEngineDescriptor @Inject constructor() {
    val engineId: String = "engine.pdf"
    val displayName: String = "PDF Textbook Engine"
    val supportedFormats: Set<BookFormat> = setOf(BookFormat.PDF)
    val isImplemented: Boolean = false
}
