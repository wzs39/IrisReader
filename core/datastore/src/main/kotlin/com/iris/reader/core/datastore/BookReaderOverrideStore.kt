package com.iris.reader.core.datastore

import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.model.PdfColorFilterMode
import com.iris.reader.core.model.PdfOddEvenCropProfile
import com.iris.reader.core.model.PdfReadingMode
import com.iris.reader.core.model.ReplaceRule
import com.iris.reader.core.model.ScreenOrientationLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

@Serializable
data class BookReaderOverride(
    val manualCharsetName: String? = null,
    val overrideBookStyles: Boolean? = null,
    val mergeHardLineBreaks: Boolean? = null,
    val screenOrientationLock: ScreenOrientationLock? = null,
    val bookReplaceRules: List<ReplaceRule> = emptyList(),
    val comicReadingMode: ComicReadingMode? = null,
    val comicAutoCropBorders: Boolean? = null,
    val comicDualPageInLandscape: Boolean? = null,
    val comicCoverPageOffset: Boolean? = null,
    val comicCanvasBackground: ComicCanvasBackground? = null,
    val pdfReadingMode: PdfReadingMode? = null,
    val pdfColorFilterMode: PdfColorFilterMode? = null,
    val pdfCustomOddEvenCrop: PdfOddEvenCropProfile? = null,
    val pdfDualColumnOverlap: Float? = null,
)

data class EffectiveBookReaderSettings(
    val manualCharsetName: String?,
    val overrideBookStyles: Boolean,
    val mergeHardLineBreaks: Boolean,
    val screenOrientationLock: ScreenOrientationLock,
    val dimImagesInDarkMode: Boolean,
    val volumeKeyPageTurn: Boolean,
    val keepScreenOn: Boolean,
    val followSystemDarkForCanvas: Boolean,
    val combinedReplaceRules: List<ReplaceRule>,
    val comicReadingMode: ComicReadingMode = ComicReadingMode.WEBTOON,
    val comicAutoCropBorders: Boolean = false,
    val comicDualPageInLandscape: Boolean = true,
    val comicCoverPageOffset: Boolean = true,
    val comicCanvasBackground: ComicCanvasBackground = ComicCanvasBackground.PURE_BLACK,
)

data class EffectiveComicReaderSettings(
    val readingMode: ComicReadingMode,
    val autoCropBorders: Boolean,
    val dualPageInLandscape: Boolean,
    val coverPageOffset: Boolean,
    val canvasBackground: ComicCanvasBackground,
    val screenOrientationLock: ScreenOrientationLock,
    val volumeKeyPageTurn: Boolean,
    val keepScreenOn: Boolean,
)

data class EffectivePdfReaderSettings(
    val readingMode: PdfReadingMode,
    val colorFilterMode: PdfColorFilterMode,
    val followSystemDarkFilter: Boolean,
    val customOddEvenCrop: PdfOddEvenCropProfile?,
    val dualColumnOverlap: Float,
    val screenOrientationLock: ScreenOrientationLock,
    val volumeKeyPageTurn: Boolean,
    val keepScreenOn: Boolean,
)

class BookReaderOverrideStore(
    private val storageDir: File,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()
    private val revisionFlow = MutableStateFlow(0L)

    init {
        storageDir.mkdirs()
    }

    fun getOverride(bookId: String): BookReaderOverride {
        if (bookId.isBlank()) return BookReaderOverride()
        synchronized(lock) {
            val file = fileFor(bookId)
            if (!file.exists()) return BookReaderOverride()
            return runCatching {
                json.decodeFromString<BookReaderOverride>(file.readText(Charsets.UTF_8))
            }.getOrDefault(BookReaderOverride())
        }
    }

    fun observeOverride(bookId: String): Flow<BookReaderOverride> =
        revisionFlow.map { getOverride(bookId) }

    fun updateOverride(
        bookId: String,
        transform: (BookReaderOverride) -> BookReaderOverride,
    ): BookReaderOverride {
        require(bookId.isNotBlank()) { "bookId must not be blank" }
        synchronized(lock) {
            val updated = transform(getOverride(bookId))
            writeAtomically(fileFor(bookId), json.encodeToString(updated))
            revisionFlow.value += 1L
            return updated
        }
    }

    fun resetBookOverrides(bookId: String) {
        if (bookId.isBlank()) return
        synchronized(lock) {
            val file = fileFor(bookId)
            if (file.exists()) {
                file.delete()
            }
            revisionFlow.value += 1L
        }
    }

    fun resolveEffectiveSettings(
        bookId: String,
        globalPrefs: UserPreferences,
    ): EffectiveBookReaderSettings {
        val override = getOverride(bookId)
        val globalRules = parseReplaceRules(globalPrefs.globalReplaceRulesJson)
            .map { it.copy(scopeBookId = null) }
        val scopedBookRules = override.bookReplaceRules
            .map { it.copy(scopeBookId = bookId) }

        return EffectiveBookReaderSettings(
            manualCharsetName = override.manualCharsetName?.takeIf { it.isNotBlank() },
            overrideBookStyles = override.overrideBookStyles ?: globalPrefs.overrideBookStyles,
            mergeHardLineBreaks = override.mergeHardLineBreaks ?: globalPrefs.mergeHardLineBreaks,
            screenOrientationLock = override.screenOrientationLock ?: globalPrefs.screenOrientationLock,
            dimImagesInDarkMode = globalPrefs.dimImagesInDarkMode,
            volumeKeyPageTurn = globalPrefs.volumeKeyPageTurn,
            keepScreenOn = globalPrefs.keepScreenOn,
            followSystemDarkForCanvas = globalPrefs.followSystemDarkForCanvas,
            combinedReplaceRules = scopedBookRules + globalRules,
            comicReadingMode = override.comicReadingMode ?: globalPrefs.comicReadingMode,
            comicAutoCropBorders = override.comicAutoCropBorders ?: globalPrefs.comicAutoCropBorders,
            comicDualPageInLandscape = override.comicDualPageInLandscape ?: globalPrefs.comicDualPageInLandscape,
            comicCoverPageOffset = override.comicCoverPageOffset ?: globalPrefs.comicCoverPageOffset,
            comicCanvasBackground = override.comicCanvasBackground ?: globalPrefs.comicCanvasBackground,
        )
    }

    fun resolveEffectiveComicSettings(
        bookId: String,
        globalPrefs: UserPreferences,
    ): EffectiveComicReaderSettings {
        val override = getOverride(bookId)
        return EffectiveComicReaderSettings(
            readingMode = override.comicReadingMode ?: globalPrefs.comicReadingMode,
            autoCropBorders = override.comicAutoCropBorders ?: globalPrefs.comicAutoCropBorders,
            dualPageInLandscape = override.comicDualPageInLandscape ?: globalPrefs.comicDualPageInLandscape,
            coverPageOffset = override.comicCoverPageOffset ?: globalPrefs.comicCoverPageOffset,
            canvasBackground = override.comicCanvasBackground ?: globalPrefs.comicCanvasBackground,
            screenOrientationLock = override.screenOrientationLock ?: globalPrefs.screenOrientationLock,
            volumeKeyPageTurn = globalPrefs.volumeKeyPageTurn,
            keepScreenOn = globalPrefs.keepScreenOn,
        )
    }

    fun resolveEffectivePdfSettings(
        bookId: String,
        globalPrefs: UserPreferences,
    ): EffectivePdfReaderSettings {
        val override = getOverride(bookId)
        return EffectivePdfReaderSettings(
            readingMode = override.pdfReadingMode ?: globalPrefs.pdfReadingMode,
            colorFilterMode = override.pdfColorFilterMode ?: globalPrefs.pdfColorFilterMode,
            followSystemDarkFilter = globalPrefs.pdfFollowSystemDarkFilter,
            customOddEvenCrop = override.pdfCustomOddEvenCrop,
            dualColumnOverlap = (override.pdfDualColumnOverlap ?: globalPrefs.pdfDualColumnOverlap).coerceIn(0f, 0.35f),
            screenOrientationLock = override.screenOrientationLock ?: globalPrefs.screenOrientationLock,
            volumeKeyPageTurn = globalPrefs.volumeKeyPageTurn,
            keepScreenOn = globalPrefs.keepScreenOn,
        )
    }

    private fun parseReplaceRules(rawJson: String): List<ReplaceRule> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString<List<ReplaceRule>>(rawJson)
        }.getOrDefault(emptyList())
    }

    private fun fileFor(bookId: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(bookId.toByteArray(Charsets.UTF_8))
        val hex = buildString(digest.size * 2) {
            for (b in digest) {
                val v = b.toInt() and 0xFF
                append(HEX_CHARS[v ushr 4])
                append(HEX_CHARS[v and 0x0F])
            }
        }
        return File(storageDir, "$hex.json")
    }

    private fun writeAtomically(target: File, content: String) {
        storageDir.mkdirs()
        val tmp = File(storageDir, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private companion object {
        const val HEX_CHARS = "0123456789abcdef"
    }
}
