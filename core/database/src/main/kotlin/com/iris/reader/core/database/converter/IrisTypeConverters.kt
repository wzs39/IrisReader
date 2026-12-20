package com.iris.reader.core.database.converter

import androidx.room.TypeConverter
import com.iris.reader.core.model.AiArtifactType
import com.iris.reader.core.model.AnnotationType
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class IrisTypeConverters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun fromBookFormat(value: BookFormat): String = value.name

    @TypeConverter
    fun toBookFormat(value: String): BookFormat =
        runCatching { BookFormat.valueOf(value) }.getOrDefault(BookFormat.UNKNOWN)

    @TypeConverter
    fun fromBookCategory(value: BookCategory): String = value.name

    @TypeConverter
    fun toBookCategory(value: String): BookCategory =
        runCatching { BookCategory.valueOf(value) }.getOrDefault(BookCategory.NOVEL)

    @TypeConverter
    fun fromAnnotationType(value: AnnotationType): String = value.name

    @TypeConverter
    fun toAnnotationType(value: String): AnnotationType =
        runCatching { AnnotationType.valueOf(value) }.getOrDefault(AnnotationType.INLINE_HIGHLIGHT)

    @TypeConverter
    fun fromAiArtifactType(value: AiArtifactType): String = value.name

    @TypeConverter
    fun toAiArtifactType(value: String): AiArtifactType =
        runCatching { AiArtifactType.valueOf(value) }.getOrDefault(AiArtifactType.EXPLANATION)

    @TypeConverter
    fun fromStringList(value: List<String>): String = json.encodeToString(value)

    @TypeConverter
    fun toStringList(value: String): List<String> =
        if (value.isBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<String>>(value) }.getOrDefault(emptyList())
        }
}
