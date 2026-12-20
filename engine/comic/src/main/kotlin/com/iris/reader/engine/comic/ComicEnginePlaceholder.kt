package com.iris.reader.engine.comic

import com.iris.reader.core.model.BookFormat
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ComicEngineDescriptor @Inject constructor() {
    val engineId: String = "engine.comic"
    val displayName: String = "Comic Archive Engine"
    val supportedFormats: Set<BookFormat> = setOf(
        BookFormat.CBZ,
        BookFormat.ZIP,
        BookFormat.IMAGE_FOLDER,
    )
    val isImplemented: Boolean = false
}
