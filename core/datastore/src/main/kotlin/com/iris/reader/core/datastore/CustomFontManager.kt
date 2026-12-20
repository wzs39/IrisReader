package com.iris.reader.core.datastore

import android.content.Context
import android.net.Uri
import com.iris.reader.core.model.ImportedFont
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CustomFontManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: UserPreferencesRepository,
) {
    private val fontsDir: File by lazy {
        File(context.filesDir, FONTS_DIR_NAME).apply { mkdirs() }
    }

    private val refreshTick = MutableStateFlow(0L)

    fun listFonts(): Flow<List<ImportedFont>> = refreshTick.map {
        buildList {
            add(
                ImportedFont(
                    id = SYSTEM_DEFAULT_ID,
                    displayName = "系统默认",
                    filePath = null,
                    fileSizeBytes = 0L,
                    isSystemDefault = true,
                ),
            )
            val files = fontsDir.listFiles { f ->
                f.isFile && f.extension.lowercase() in SUPPORTED_EXTENSIONS
            }?.sortedBy { it.name.lowercase() } ?: emptyList()

            for (file in files) {
                add(
                    ImportedFont(
                        id = file.name,
                        displayName = extractFriendlyName(file.nameWithoutExtension),
                        filePath = file.absolutePath,
                        fileSizeBytes = file.length(),
                        isSystemDefault = false,
                    ),
                )
            }
        }
    }

    suspend fun importFont(sourceUri: Uri, displayName: String): Result<ImportedFont> =
        withContext(Dispatchers.IO) {
            runCatching {
                val inputStream = context.contentResolver.openInputStream(sourceUri)
                    ?: throw IllegalArgumentException("无法读取所选字体文件")

                inputStream.use { input ->
                    val header = ByteArray(4)
                    var headerRead = 0
                    while (headerRead < 4) {
                        val n = input.read(header, headerRead, 4 - headerRead)
                        if (n <= 0) break
                        headerRead += n
                    }
                    val format = FontHeaderValidator.detectFormat(header.copyOf(headerRead))
                        ?: throw IllegalArgumentException("不支持或已损坏的字体文件（仅支持 TTF/OTF/TTC）")

                    val sanitizedBase = displayName
                        .substringBeforeLast('.', missingDelimiterValue = displayName)
                        .replace(Regex("[^\\p{L}\\p{N}_\\- ]"), "_")
                        .trim()
                        .ifEmpty { "custom_font" }
                        .take(36)
                    val uniqueSuffix = UUID.randomUUID().toString().take(8)
                    val targetFile = File(fontsDir, "${sanitizedBase}__${uniqueSuffix}.${format.extension}")

                    var totalBytes = 0L
                    FileOutputStream(targetFile).use { output ->
                        output.write(header, 0, headerRead)
                        totalBytes += headerRead
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n <= 0) break
                            totalBytes += n
                            if (totalBytes > MAX_FONT_BYTES) {
                                targetFile.delete()
                                throw IllegalArgumentException("字体文件超过 64MB 大小上限")
                            }
                            output.write(buffer, 0, n)
                        }
                    }

                    refreshTick.value += 1L
                    ImportedFont(
                        id = targetFile.name,
                        displayName = sanitizedBase,
                        filePath = targetFile.absolutePath,
                        fileSizeBytes = totalBytes,
                        isSystemDefault = false,
                    )
                }
            }
        }

    suspend fun deleteFont(fontId: String): Boolean = withContext(Dispatchers.IO) {
        if (fontId == SYSTEM_DEFAULT_ID) return@withContext false
        val file = resolveFontFile(fontId) ?: return@withContext false
        val deleted = file.delete()
        if (deleted) {
            val activePath = preferencesRepository.preferences.first().customFontPath
            if (activePath == file.absolutePath) {
                preferencesRepository.setCustomFontPath(null)
            }
            refreshTick.value += 1L
        }
        deleted
    }

    fun resolveFontFile(fileNameOrId: String): File? {
        if (fileNameOrId.isBlank() || fileNameOrId.contains('/') || fileNameOrId.contains('\\') || fileNameOrId.contains("..")) {
            return null
        }
        val candidate = File(fontsDir, fileNameOrId)
        val canonicalRoot = fontsDir.canonicalPath
        val canonicalCandidate = runCatching { candidate.canonicalPath }.getOrNull() ?: return null
        if (!canonicalCandidate.startsWith(canonicalRoot + File.separator)) return null
        return candidate.takeIf { it.isFile }
    }

    private fun extractFriendlyName(rawStem: String): String =
        rawStem.substringBeforeLast("__", missingDelimiterValue = rawStem)

    companion object {
        const val SYSTEM_DEFAULT_ID: String = "__system_default__"
        private const val FONTS_DIR_NAME: String = "fonts"
        private const val MAX_FONT_BYTES: Long = 64L * 1024L * 1024L
        private val SUPPORTED_EXTENSIONS = setOf("ttf", "otf", "ttc")
    }
}
