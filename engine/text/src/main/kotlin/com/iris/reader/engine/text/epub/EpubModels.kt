package com.iris.reader.engine.text.epub

import kotlinx.serialization.Serializable

@Serializable
data class EpubMetadata(
    val title: String,
    val author: String,
    val language: String = "",
    val coverResourcePath: String? = null,
)

@Serializable
data class EpubManifestItem(
    val id: String,
    val resourcePath: String,
    val mediaType: String,
    val properties: String = "",
)

@Serializable
data class EpubSpineItem(
    val index: Int,
    val idRef: String,
    val resourcePath: String,
    val mediaType: String,
)

@Serializable
data class EpubTocItem(
    val title: String,
    val resourcePath: String,
    val fragment: String? = null,
    val spineIndex: Int? = null,
    val children: List<EpubTocItem> = emptyList(),
)

data class EpubBookPackage(
    val metadata: EpubMetadata,
    val opfPath: String,
    val manifest: Map<String, EpubManifestItem>,
    val spine: List<EpubSpineItem>,
    val toc: List<EpubTocItem>,
)

data class EpubResource(
    val path: String,
    val mediaType: String,
    val bytes: ByteArray,
)
