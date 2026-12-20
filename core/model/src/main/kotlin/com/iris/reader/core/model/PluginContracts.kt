package com.iris.reader.core.model

import kotlinx.serialization.Serializable
import java.io.InputStream

@Serializable
data class WordTapEvent(
    val bookId: String,
    val word: String,
    val sentenceContext: String,
    val locator: Locator,
    val screenX: Float = 0f,
    val screenY: Float = 0f,
)

sealed interface ContentPayload {
    data class Text(
        val content: String,
        val mimeType: String = "text/plain",
        val chapterTitle: String = "",
    ) : ContentPayload

    data class ImageList(
        val imageUris: List<String>,
        val pageOffset: Int = 0,
    ) : ContentPayload

    data class FileStream(
        val mimeType: String,
        val contentLength: Long = -1L,
        val openStream: () -> InputStream,
    ) : ContentPayload
}

interface ContentSource {
    val id: String
    val displayName: String
    suspend fun search(query: String): List<Book>
    suspend fun fetchContent(book: Book, locator: Locator): ContentPayload
}

@Serializable
enum class AiSlot {
    TEXT_EXPLAIN,
    INTERACTIVE_CODE,
    IMAGE_GEN,
    VIDEO_GEN,
}

@Serializable
data class AiProviderSlotConfig(
    val slot: AiSlot,
    val baseUrl: String = "",
    val modelName: String = "",
    val credentialKey: String = "",
    val enabled: Boolean = false,
)

interface AiProvider {
    val id: String
    val displayName: String
    suspend fun generate(
        slot: AiSlot,
        prompt: String,
        context: String,
    ): Result<AiArtifact>
}
