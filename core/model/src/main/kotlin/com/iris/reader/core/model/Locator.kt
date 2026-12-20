package com.iris.reader.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val CURRENT_LOCATOR_VERSION = 1

@Serializable
sealed interface Locator {
    val version: Int
}

@Serializable
@SerialName("text")
data class TextLocator(
    val chapterIndex: Int,
    val charOffset: Int,
    val quoteSnippet: String = "",
    override val version: Int = CURRENT_LOCATOR_VERSION,
) : Locator

@Serializable
@SerialName("pdf")
data class PdfLocator(
    val pageIndex: Int,
    val normX: Float = 0f,
    val normY: Float = 0f,
    val normW: Float = 0f,
    val normH: Float = 0f,
    val quoteSnippet: String = "",
    override val version: Int = CURRENT_LOCATOR_VERSION,
) : Locator

@Serializable
@SerialName("comic")
data class ComicLocator(
    val pageIndex: Int,
    val pinX: Float = 0f,
    val pinY: Float = 0f,
    override val version: Int = CURRENT_LOCATOR_VERSION,
) : Locator

object LocatorJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun encode(locator: Locator): String = json.encodeToString(Locator.serializer(), locator)

    fun decode(raw: String): Locator = json.decodeFromString(Locator.serializer(), raw)

    fun decodeOrNull(raw: String?): Locator? {
        if (raw.isNullOrBlank()) return null
        return runCatching { decode(raw) }.getOrNull()
    }
}
