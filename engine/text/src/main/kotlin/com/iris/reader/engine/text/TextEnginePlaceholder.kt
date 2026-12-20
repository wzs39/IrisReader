package com.iris.reader.engine.text

import com.iris.reader.core.model.BookFormat
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TextEngineDescriptor @Inject constructor() {
    val engineId: String = "engine.text"
    val displayName: String = "Text & EPUB Engine"
    val supportedFormats: Set<BookFormat> = setOf(
        BookFormat.TXT,
        BookFormat.EPUB,
        BookFormat.MARKDOWN,
        BookFormat.HTML,
    )
    val isImplemented: Boolean = true
}
