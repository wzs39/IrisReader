package com.iris.reader.core.model

import kotlinx.serialization.Serializable

@Serializable
data class ReplaceRule(
    val id: String,
    val name: String,
    val pattern: String,
    val replacement: String = "",
    val isRegex: Boolean = true,
    val isEnabled: Boolean = true,
    val scopeBookId: String? = null,
    val priority: Int = 0,
)

@Serializable
data class ImportedFont(
    val id: String,
    val displayName: String,
    val filePath: String?,
    val fileSizeBytes: Long = 0L,
    val isSystemDefault: Boolean = false,
)
