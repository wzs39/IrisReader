package com.iris.reader.feature.notes.dictionary

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.iris.reader.core.model.DictionaryEntry
import com.iris.reader.core.model.ImportedDictionary
import com.iris.reader.core.model.OfflineDictionaryLookup
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.lang.ref.SoftReference
import java.util.UUID
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

fun interface DictionaryStorageDirProvider {
    fun getDir(): File
}

@Singleton
class AndroidDictionaryStorageDirProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : DictionaryStorageDirProvider {
    override fun getDir(): File = File(context.filesDir, "dictionaries").apply { mkdirs() }
}

@Singleton
class StarDictManager @Inject constructor(
    private val storageDirProvider: DictionaryStorageDirProvider,
) : OfflineDictionaryLookup {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val rootDir: File
        get() = storageDirProvider.getDir().apply { mkdirs() }

    private val manifestFile: File
        get() = File(rootDir, MANIFEST_FILE_NAME)

    private val cacheLock = Any()
    private val openCache = HashMap<String, SoftReference<StarDictDictionary>>()

    private val _dictionaries = MutableStateFlow(loadManifest())
    val dictionaries: StateFlow<List<ImportedDictionary>> = _dictionaries.asStateFlow()

    override suspend fun hasEnabledDictionaries(): Boolean =
        _dictionaries.value.any { it.isEnabled }

    override suspend fun lookup(word: String, limit: Int): List<DictionaryEntry> =
        withContext(Dispatchers.IO) {
            val query = word.trim()
            if (query.isEmpty() || limit <= 0) return@withContext emptyList()

            val enabled = _dictionaries.value
                .filter { it.isEnabled }
                .sortedWith(compareBy({ it.priority }, { it.importedAt }))
            if (enabled.isEmpty()) return@withContext emptyList()

            val directHits = queryAcrossDictionaries(enabled, query, limit)
            if (directHits.isNotEmpty()) return@withContext directHits

            for (candidate in EnglishMorphologyFallback.generateCandidates(query)) {
                val hits = queryAcrossDictionaries(enabled, candidate, limit)
                if (hits.isNotEmpty()) return@withContext hits
            }
            emptyList()
        }

    suspend fun importFromDirectory(sourceDir: File): Result<ImportedDictionary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dict = StarDictDictionary.open(sourceDir)
                val ifo = dict.ifo
                dict.close()

                val id = UUID.randomUUID().toString()
                val targetDir = File(rootDir, id).apply { mkdirs() }
                try {
                    val triplet = findStarDictTriplet(sourceDir)
                    var totalSize = 0L
                    for (src in triplet) {
                        val dst = File(targetDir, src.name)
                        src.copyTo(dst, overwrite = true)
                        totalSize += dst.length()
                    }
                    registerDictionary(
                        ImportedDictionary(
                            id = id,
                            name = ifo.bookName,
                            wordCount = ifo.wordCount,
                            directoryPath = targetDir.absolutePath,
                            isEnabled = true,
                            priority = _dictionaries.value.size,
                            sizeBytes = totalSize,
                            importedAt = System.currentTimeMillis(),
                        ),
                    )
                } catch (err: Exception) {
                    targetDir.deleteRecursively()
                    throw err
                }
            }
        }

    suspend fun importFromZipStream(zipStream: InputStream): Result<ImportedDictionary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val stagingDir = File(rootDir, "_staging_${UUID.randomUUID()}").apply { mkdirs() }
                try {
                    val canonicalStaging = stagingDir.canonicalPath
                    var extractedBytes = 0L
                    ZipInputStream(zipStream).use { zis ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val entry = zis.nextEntry ?: break
                            val rawName = entry.name.replace('\\', '/')
                            if (rawName.startsWith("/") || rawName.contains("..") || rawName.contains('\u0000')) {
                                throw IllegalArgumentException("压缩包包含不安全路径: $rawName")
                            }
                            val targetFile = File(stagingDir, rawName)
                            val canonicalTarget = targetFile.canonicalPath
                            if (!canonicalTarget.startsWith(canonicalStaging + File.separator)) {
                                throw IllegalArgumentException("检测到 Zip Slip 路径穿越: $rawName")
                            }
                            if (entry.isDirectory) {
                                targetFile.mkdirs()
                                continue
                            }
                            targetFile.parentFile?.mkdirs()
                            FileOutputStream(targetFile).use { out ->
                                while (true) {
                                    val n = zis.read(buffer)
                                    if (n <= 0) break
                                    extractedBytes += n
                                    if (extractedBytes > MAX_EXTRACTED_BYTES) {
                                        throw IllegalArgumentException("词典压缩包解压后超过 256MB 安全上限")
                                    }
                                    out.write(buffer, 0, n)
                                }
                            }
                        }
                    }

                    val dictRoot = locateDictionaryRoot(stagingDir)
                        ?: throw IllegalArgumentException("压缩包中未找到成套的 .ifo / .idx / .dict(.dz) 文件")
                    importFromDirectory(dictRoot).getOrThrow()
                } finally {
                    stagingDir.deleteRecursively()
                }
            }
        }

    suspend fun importFromSafZip(context: Context, uri: Uri): Result<ImportedDictionary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val stream = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalArgumentException("无法打开所选词典压缩包")
                stream.use { importFromZipStream(it).getOrThrow() }
            }
        }

    suspend fun importFromSafFolder(context: Context, treeUri: Uri): Result<ImportedDictionary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tree = DocumentFile.fromTreeUri(context, treeUri)
                    ?: throw IllegalArgumentException("无法访问所选词典文件夹")
                val stagingDir = File(rootDir, "_saf_${UUID.randomUUID()}").apply { mkdirs() }
                try {
                    var totalCopied = 0L
                    for (doc in tree.listFiles()) {
                        if (!doc.isFile) continue
                        val name = doc.name ?: continue
                        val lower = name.lowercase()
                        if (
                            !lower.endsWith(".ifo") &&
                            !lower.endsWith(".idx") &&
                            !lower.endsWith(".dict") &&
                            !lower.endsWith(".dict.dz")
                        ) {
                            continue
                        }
                        if (name.contains('/') || name.contains('\\') || name.contains("..")) continue
                        val dst = File(stagingDir, name)
                        context.contentResolver.openInputStream(doc.uri)?.use { src ->
                            FileOutputStream(dst).use { out ->
                                val copied = src.copyTo(out)
                                totalCopied += copied
                                if (totalCopied > MAX_EXTRACTED_BYTES) {
                                    throw IllegalArgumentException("词典文件总大小超过 256MB 安全上限")
                                }
                            }
                        }
                    }
                    importFromDirectory(stagingDir).getOrThrow()
                } finally {
                    stagingDir.deleteRecursively()
                }
            }
        }

    suspend fun setEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        val updated = _dictionaries.value.map {
            if (it.id == id) it.copy(isEnabled = enabled) else it
        }
        if (!enabled) evictCached(id)
        saveManifest(updated)
    }

    suspend fun updatePriority(id: String, priority: Int) = withContext(Dispatchers.IO) {
        val updated = _dictionaries.value
            .map { if (it.id == id) it.copy(priority = priority) else it }
            .sortedWith(compareBy({ it.priority }, { it.importedAt }))
        saveManifest(updated)
    }

    suspend fun deleteDictionary(id: String): Boolean = withContext(Dispatchers.IO) {
        val target = _dictionaries.value.firstOrNull { it.id == id } ?: return@withContext false
        evictCached(id)
        runCatching { File(target.directoryPath).deleteRecursively() }
        val updated = _dictionaries.value.filterNot { it.id == id }
        saveManifest(updated)
        true
    }

    private fun queryAcrossDictionaries(
        enabled: List<ImportedDictionary>,
        queryWord: String,
        limit: Int,
    ): List<DictionaryEntry> {
        val out = ArrayList<DictionaryEntry>(limit)
        for (meta in enabled) {
            if (out.size >= limit) break
            val dict = getOrOpenDictionary(meta) ?: continue
            val hits = dict.lookupExact(queryWord, limit = limit - out.size)
            out.addAll(hits)
        }
        return out
    }

    private fun getOrOpenDictionary(meta: ImportedDictionary): StarDictDictionary? {
        synchronized(cacheLock) {
            openCache[meta.id]?.get()?.let { return it }
            val opened = runCatching { StarDictDictionary.open(File(meta.directoryPath)) }.getOrNull()
                ?: return null
            openCache[meta.id] = SoftReference(opened)
            return opened
        }
    }

    private fun evictCached(id: String) {
        synchronized(cacheLock) {
            val existing = openCache.remove(id)?.get()
            runCatching { existing?.close() }
        }
    }

    private fun findStarDictTriplet(dir: File): List<File> {
        val files = dir.listFiles { f -> f.isFile }?.toList().orEmpty()
        val ifo = files.firstOrNull { it.extension.equals("ifo", ignoreCase = true) }
            ?: throw IllegalArgumentException("缺少 .ifo 文件")
        val idx = files.firstOrNull { it.extension.equals("idx", ignoreCase = true) }
            ?: throw IllegalArgumentException("缺少 .idx 文件")
        val dict = files.firstOrNull { it.name.endsWith(".dict.dz", ignoreCase = true) }
            ?: files.firstOrNull { it.extension.equals("dict", ignoreCase = true) }
            ?: throw IllegalArgumentException("缺少 .dict/.dict.dz 文件")
        return listOf(ifo, idx, dict)
    }

    private fun locateDictionaryRoot(stagingDir: File): File? {
        if (hasTriplet(stagingDir)) return stagingDir
        return stagingDir.walkTopDown()
            .maxDepth(3)
            .firstOrNull { it.isDirectory && hasTriplet(it) }
    }

    private fun hasTriplet(dir: File): Boolean {
        val files = dir.listFiles { f -> f.isFile }?.toList().orEmpty()
        val hasIfo = files.any { it.extension.equals("ifo", ignoreCase = true) }
        val hasIdx = files.any { it.extension.equals("idx", ignoreCase = true) }
        val hasDict = files.any {
            it.name.endsWith(".dict.dz", ignoreCase = true) || it.extension.equals("dict", ignoreCase = true)
        }
        return hasIfo && hasIdx && hasDict
    }

    private fun registerDictionary(entry: ImportedDictionary): ImportedDictionary {
        val updated = (_dictionaries.value + entry)
            .sortedWith(compareBy({ it.priority }, { it.importedAt }))
        saveManifest(updated)
        return entry
    }

    private fun loadManifest(): List<ImportedDictionary> {
        val file = manifestFile
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<List<ImportedDictionary>>(file.readText(Charsets.UTF_8))
                .sortedWith(compareBy({ it.priority }, { it.importedAt }))
        }.getOrDefault(emptyList())
    }

    private fun saveManifest(list: List<ImportedDictionary>) {
        val target = manifestFile
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(json.encodeToString(list), Charsets.UTF_8)
        if (target.exists() && !target.delete()) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        } else if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        _dictionaries.value = list
    }

    companion object {
        private const val MANIFEST_FILE_NAME = "dictionaries_manifest.json"
        private const val MAX_EXTRACTED_BYTES = 256L * 1024L * 1024L
    }
}
