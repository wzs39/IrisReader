package com.iris.reader.engine.comic.repository

import android.content.Context
import android.net.Uri
import com.iris.reader.core.datastore.BookReaderOverrideStore
import com.iris.reader.core.datastore.EffectiveComicReaderSettings
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookFormat
import com.iris.reader.engine.comic.cache.ComicPageDiskCache
import com.iris.reader.engine.comic.crop.NormalizedCropRect
import com.iris.reader.engine.comic.image.ComicImageInspector
import com.iris.reader.engine.comic.prefetch.ComicPagePrefetcher
import com.iris.reader.engine.comic.progress.ComicProgressTracker
import com.iris.reader.engine.comic.source.ComicArchiveReader
import com.iris.reader.engine.comic.source.ComicPageDescriptor
import com.iris.reader.engine.comic.source.ComicPageDimensions
import com.iris.reader.engine.comic.source.ComicPageSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

data class PreparedComicPage(
    val pageIndex: Int,
    val descriptor: ComicPageDescriptor,
    val cachedFile: File,
    val dimensions: ComicPageDimensions,
    val cropRect: NormalizedCropRect,
)

sealed interface ComicPageResult {
    data class Ready(val page: PreparedComicPage) : ComicPageResult
    data class Corrupted(val pageIndex: Int, val reason: String) : ComicPageResult
}

interface ComicSourceOpener {
    suspend fun openSource(book: Book): ComicPageSource
}

@Singleton
class AndroidComicSourceOpener @Inject constructor(
    @ApplicationContext private val context: Context,
) : ComicSourceOpener {

    private val archiveCacheDir: File by lazy {
        File(context.cacheDir, "comic_archives").apply { mkdirs() }
    }
    private val cacheLock = Any()

    override suspend fun openSource(book: Book): ComicPageSource = withContext(Dispatchers.IO) {
        when (book.format) {
            BookFormat.IMAGE_FOLDER -> openImageFolder(book)
            BookFormat.CBZ, BookFormat.ZIP -> openArchive(book)
            else -> openArchive(book)
        }
    }

    private fun openImageFolder(book: Book): ComicPageSource {
        book.localCopyPath?.let { path ->
            val dir = File(path)
            if (dir.isDirectory) return ComicArchiveReader.openDirectory(dir)
        }

        val uri = Uri.parse(book.sourceUri)
        if (uri.scheme == "file") {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val dir = File(path)
                if (dir.isDirectory) return ComicArchiveReader.openDirectory(dir)
            }
        }

        return ComicArchiveReader.openDocumentTree(context, uri)
            ?: throw IOException("无法打开漫画图片文件夹: ${book.sourceUri}")
    }

    private fun openArchive(book: Book): ComicPageSource {
        book.localCopyPath?.let { path ->
            val f = File(path)
            if (f.isFile && f.canRead()) return ComicArchiveReader.openZip(f)
        }

        val uri = Uri.parse(book.sourceUri)
        if (uri.scheme == "file") {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val f = File(path)
                if (f.isFile && f.canRead()) return ComicArchiveReader.openZip(f)
            }
        }

        val cachedArchive = copyUriToArchiveCache(book, uri)
        return ComicArchiveReader.openZip(cachedArchive)
    }

    private fun copyUriToArchiveCache(book: Book, uri: Uri): File {
        val ext = when (book.format) {
            BookFormat.CBZ -> "cbz"
            else -> "zip"
        }
        val safeFingerprint = book.fileFingerprint
            .replace(SAFE_NAME_REGEX, "_")
            .trim('_')
            .ifEmpty { "comic" }
            .take(64)

        val target = File(archiveCacheDir, "$safeFingerprint.$ext")
        synchronized(cacheLock) {
            if (target.isFile && target.length() > 0L) {
                target.setLastModified(System.currentTimeMillis())
                return target
            }
        }

        archiveCacheDir.mkdirs()
        val tmp = File(archiveCacheDir, "${target.name}.${System.nanoTime()}.tmp")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法打开漫画压缩包流: ${book.sourceUri}")

        val bytesCopied = try {
            input.use { src ->
                FileOutputStream(tmp).use { dst ->
                    val copied = src.copyTo(dst, bufferSize = COPY_BUFFER_BYTES)
                    dst.flush()
                    copied
                }
            }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }

        if (bytesCopied <= 0L) {
            tmp.delete()
            throw IOException("漫画压缩包内容为空: ${book.title}")
        }

        synchronized(cacheLock) {
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            target.setLastModified(System.currentTimeMillis())
            evictArchiveCacheLocked()
            return target
        }
    }

    private fun evictArchiveCacheLocked() {
        val files = archiveCacheDir.listFiles { file ->
            file.isFile && !file.name.endsWith(".tmp")
        }?.sortedBy { it.lastModified() }?.toMutableList() ?: return

        var totalBytes = files.sumOf { it.length() }
        var index = 0
        while (index < files.size && (files.size - index > MAX_CACHED_ARCHIVES || totalBytes > MAX_ARCHIVE_CACHE_BYTES)) {
            val victim = files[index++]
            val size = victim.length()
            if (victim.delete()) {
                totalBytes -= size
            }
        }
    }

    private companion object {
        const val MAX_CACHED_ARCHIVES = 8
        const val MAX_ARCHIVE_CACHE_BYTES = 512L * 1024L * 1024L
        const val COPY_BUFFER_BYTES = 32 * 1024
        val SAFE_NAME_REGEX = Regex("[^A-Za-z0-9_-]")
    }
}

class OpenedComicSession internal constructor(
    val book: Book,
    private val pageSource: ComicPageSource,
    private val diskCache: ComicPageDiskCache,
    private val inspector: ComicImageInspector,
    val effectiveSettings: EffectiveComicReaderSettings,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : Closeable {

    val pages: List<ComicPageDescriptor> = pageSource.listPages()

    private val closed = AtomicBoolean(false)
    private val dimensionsCache = ConcurrentHashMap<Int, ComicPageDimensions>()
    private val preparedCache = ConcurrentHashMap<Pair<Int, Boolean>, PreparedComicPage>()

    private val sessionScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val prefetcher = ComicPagePrefetcher<ComicPageResult>(
        parentScope = sessionScope,
        maxConcurrency = ComicPagePrefetcher.DEFAULT_MAX_CONCURRENCY,
        loader = { pageIndex, autoCrop -> loadAndCachePage(pageIndex, autoCrop) },
    )

    suspend fun preparePage(
        pageIndex: Int,
        autoCrop: Boolean = effectiveSettings.autoCropBorders,
    ): ComicPageResult {
        if (closed.get()) {
            return ComicPageResult.Corrupted(pageIndex, "阅读会话已关闭")
        }
        if (pageIndex !in pages.indices) {
            return ComicPageResult.Corrupted(pageIndex, "页码超出范围: $pageIndex")
        }

        val cacheKey = pageIndex to autoCrop
        val memoized = preparedCache[cacheKey]
        if (memoized != null && memoized.cachedFile.isFile && memoized.cachedFile.length() > 0L) {
            diskCache.get(book.fileFingerprint, pageIndex)
            return ComicPageResult.Ready(memoized)
        }

        return try {
            val result = prefetcher.awaitPage(pageIndex, autoCrop)
            result.getOrElse { err ->
                ComicPageResult.Corrupted(pageIndex, err.message ?: "页面读取失败")
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            ComicPageResult.Corrupted(pageIndex, t.message ?: "页面读取失败")
        }
    }

    suspend fun getPageDimensions(pageIndex: Int): ComicPageDimensions? = withContext(ioDispatcher) {
        if (closed.get() || pageIndex !in pages.indices) return@withContext null
        dimensionsCache[pageIndex]?.let { return@withContext it }

        val fromDisk = diskCache.get(book.fileFingerprint, pageIndex)
            ?.let { file -> inspector.inspectDimensions(file) }
        val resolved = fromDisk ?: pageSource.readPageDimensions(pageIndex)
        if (resolved != null) {
            dimensionsCache[pageIndex] = resolved
        }
        resolved
    }

    fun prefetchAround(
        currentPageIndex: Int,
        autoCrop: Boolean = effectiveSettings.autoCropBorders,
    ) {
        if (closed.get() || pages.isEmpty()) return
        prefetcher.prefetchAround(
            currentPageIndex = currentPageIndex,
            totalPages = pages.size,
            autoCrop = autoCrop,
        )
    }

    private fun loadAndCachePage(pageIndex: Int, autoCrop: Boolean): ComicPageResult {
        if (closed.get()) {
            return ComicPageResult.Corrupted(pageIndex, "阅读会话已关闭")
        }
        val descriptor = pages.getOrNull(pageIndex)
            ?: return ComicPageResult.Corrupted(pageIndex, "页码超出范围: $pageIndex")

        val cachedFile = diskCache.get(book.fileFingerprint, pageIndex) ?: run {
            val stream = pageSource.openPageStream(pageIndex)
                ?: return ComicPageResult.Corrupted(pageIndex, "无法读取页面流")
            stream.use { input ->
                diskCache.put(book.fileFingerprint, pageIndex, input)
            } ?: return ComicPageResult.Corrupted(pageIndex, "页面内容为空或落盘失败")
        }

        val inspection = inspector.inspectPage(cachedFile, autoCrop)
            ?: return ComicPageResult.Corrupted(pageIndex, "图片元数据解析失败")

        val prepared = PreparedComicPage(
            pageIndex = pageIndex,
            descriptor = descriptor,
            cachedFile = cachedFile,
            dimensions = inspection.dimensions,
            cropRect = inspection.cropRect,
        )
        dimensionsCache[pageIndex] = inspection.dimensions
        preparedCache[pageIndex to autoCrop] = prepared
        return ComicPageResult.Ready(prepared)
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        prefetcher.cancelAll()
        sessionScope.cancel()
        runCatching { pageSource.close() }
        preparedCache.clear()
        dimensionsCache.clear()
    }
}

@Singleton
class ComicBookRepository @Inject constructor(
    private val sourceOpener: ComicSourceOpener,
    private val diskCache: ComicPageDiskCache,
    private val inspector: ComicImageInspector,
    private val overrideStore: BookReaderOverrideStore,
    private val preferencesRepository: UserPreferencesRepository,
    val progressTracker: ComicProgressTracker,
) {
    suspend fun openBook(
        book: Book,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): OpenedComicSession = withContext(ioDispatcher) {
        val globalPrefs = preferencesRepository.preferences.first()
        val effective = overrideStore.resolveEffectiveComicSettings(book.id, globalPrefs)
        val source = sourceOpener.openSource(book)
        OpenedComicSession(
            book = book,
            pageSource = source,
            diskCache = diskCache,
            inspector = inspector,
            effectiveSettings = effective,
            ioDispatcher = ioDispatcher,
        )
    }

    fun openSessionForSource(
        book: Book,
        source: ComicPageSource,
        effectiveSettings: EffectiveComicReaderSettings,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): OpenedComicSession = OpenedComicSession(
        book = book,
        pageSource = source,
        diskCache = diskCache,
        inspector = inspector,
        effectiveSettings = effectiveSettings,
        ioDispatcher = ioDispatcher,
    )
}
