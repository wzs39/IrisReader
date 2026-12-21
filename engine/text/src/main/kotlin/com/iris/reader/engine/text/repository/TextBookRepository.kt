package com.iris.reader.engine.text.repository

import android.content.Context
import android.net.Uri
import com.iris.reader.core.datastore.BookReaderOverrideStore
import com.iris.reader.core.datastore.EffectiveBookReaderSettings
import com.iris.reader.core.datastore.UserPreferencesRepository
import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.ReplaceRule
import com.iris.reader.engine.text.epub.EpubBookPackage
import com.iris.reader.engine.text.epub.EpubBookParser
import com.iris.reader.engine.text.epub.EpubCssSanitizer
import com.iris.reader.engine.text.epub.EpubRenderStyle
import com.iris.reader.engine.text.epub.EpubResource
import com.iris.reader.engine.text.epub.EpubTocItem
import com.iris.reader.engine.text.html.HtmlDocumentSanitizer
import com.iris.reader.engine.text.markdown.MarkdownDocumentParser
import com.iris.reader.engine.text.progress.ReadingProgressTracker
import com.iris.reader.engine.text.purify.TextPurifier
import com.iris.reader.engine.text.search.BookSearchHit
import com.iris.reader.engine.text.search.BookSearchIndexManager
import com.iris.reader.engine.text.txt.TxtChapterCache
import com.iris.reader.engine.text.txt.TxtChapterIndex
import com.iris.reader.engine.text.txt.TxtChapterIndexer
import com.iris.reader.engine.text.txt.TxtCleanOptions
import com.iris.reader.engine.text.txt.TxtContentCleaner
import com.iris.reader.engine.text.txt.TxtEncodingDetector
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.TextNode
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import javax.inject.Inject
import javax.inject.Singleton

data class BookTocEntry(
    val chapterIndex: Int,
    val title: String,
    val depth: Int = 0,
    val fragment: String? = null,
)

data class OpenedTextBook(
    val book: Book,
    val resolvedFile: File,
    val effectiveSettings: EffectiveBookReaderSettings,
    val charset: Charset = Charsets.UTF_8,
    val charsetName: String = "UTF-8",
    val txtChapters: List<TxtChapterIndex> = emptyList(),
    val epubPackage: EpubBookPackage? = null,
    val tocEntries: List<BookTocEntry> = emptyList(),
    val rawDocumentText: String? = null,
) {
    val isMarkdown: Boolean
        get() = book.format == BookFormat.MARKDOWN

    val isStandaloneHtml: Boolean
        get() = book.format == BookFormat.HTML

    val totalChapters: Int
        get() = when {
            epubPackage != null -> epubPackage.spine.size
            isMarkdown || isStandaloneHtml -> 1
            else -> txtChapters.size
        }
}

sealed interface ChapterRenderContent {
    data class Txt(
        val chapterIndex: Int,
        val title: String,
        val paragraphs: List<String>,
        val plainText: String,
    ) : ChapterRenderContent

    data class Epub(
        val chapterIndex: Int,
        val title: String,
        val sanitizedHtml: String,
        val baseResourcePath: String,
        val hasExternalCdnRefs: Boolean = false,
        val allowInteractiveControls: Boolean = false,
        val forceSmoothScroll: Boolean = false,
    ) : ChapterRenderContent
}

@Singleton
class TextBookRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val overrideStore: BookReaderOverrideStore,
    private val preferencesRepository: UserPreferencesRepository,
    private val chapterCache: TxtChapterCache,
    private val searchIndexManager: BookSearchIndexManager,
    val progressTracker: ReadingProgressTracker,
) {
    private val openBookCacheDir: File by lazy {
        File(context.cacheDir, "open_books").apply { mkdirs() }
    }

    suspend fun openBook(book: Book): OpenedTextBook = withContext(Dispatchers.IO) {
        val globalPrefs = preferencesRepository.preferences.first()
        val effective = overrideStore.resolveEffectiveSettings(book.id, globalPrefs)
        val file = resolveReadableFile(book)

        when (book.format) {
            BookFormat.EPUB -> {
                val pkg = EpubBookParser.parse(file)
                val toc = flattenEpubToc(pkg.toc, depth = 0).ifEmpty {
                    pkg.spine.mapIndexed { idx, _ -> BookTocEntry(idx, "第 ${idx + 1} 节", depth = 0) }
                }
                OpenedTextBook(
                    book = book,
                    resolvedFile = file,
                    effectiveSettings = effective,
                    epubPackage = pkg,
                    tocEntries = toc,
                )
            }

            BookFormat.MARKDOWN -> {
                val detected = TxtEncodingDetector.detect(
                    file = file,
                    manualCharsetName = effective.manualCharsetName,
                )
                val rawText = readTextWithCharset(file, detected.charset, detected.bomLength)
                val purified = TextPurifier.purify(
                    text = rawText,
                    rules = effective.combinedReplaceRules,
                    bookId = book.id,
                ).text
                val parsed = MarkdownDocumentParser.parse(purified)
                val toc = parsed.headings.map { heading ->
                    BookTocEntry(
                        chapterIndex = 0,
                        title = heading.title,
                        depth = (heading.level - 1).coerceAtLeast(0),
                        fragment = heading.anchorId,
                    )
                }.ifEmpty {
                    listOf(BookTocEntry(chapterIndex = 0, title = parsed.title ?: book.title, depth = 0))
                }
                OpenedTextBook(
                    book = book,
                    resolvedFile = file,
                    effectiveSettings = effective,
                    charset = detected.charset,
                    charsetName = detected.charsetName,
                    tocEntries = toc,
                    rawDocumentText = rawText,
                )
            }

            BookFormat.HTML -> {
                val detected = TxtEncodingDetector.detect(
                    file = file,
                    manualCharsetName = effective.manualCharsetName,
                )
                val rawText = readTextWithCharset(file, detected.charset, detected.bomLength)
                val sanitized = HtmlDocumentSanitizer.sanitize(
                    rawHtml = rawText,
                    style = EpubRenderStyle(overrideBookStyles = effective.overrideBookStyles),
                    allowExternalHttpsOnce = false,
                )
                val toc = sanitized.headings.map { heading ->
                    BookTocEntry(
                        chapterIndex = 0,
                        title = heading.title,
                        depth = (heading.level - 1).coerceAtLeast(0),
                        fragment = heading.anchorId,
                    )
                }.ifEmpty {
                    listOf(BookTocEntry(chapterIndex = 0, title = sanitized.title ?: book.title, depth = 0))
                }
                OpenedTextBook(
                    book = book,
                    resolvedFile = file,
                    effectiveSettings = effective,
                    charset = detected.charset,
                    charsetName = detected.charsetName,
                    tocEntries = toc,
                    rawDocumentText = rawText,
                )
            }

            else -> {
                val detected = TxtEncodingDetector.detect(
                    file = file,
                    manualCharsetName = effective.manualCharsetName,
                )
                val cached = chapterCache.get(book.fileFingerprint, detected.charsetName)
                val chapters = cached ?: TxtChapterIndexer.indexChapters(
                    file = file,
                    charset = detected.charset,
                    bomLength = detected.bomLength,
                ).also { indexed ->
                    chapterCache.put(book.fileFingerprint, detected.charsetName, indexed)
                }
                val toc = chapters.map { ch ->
                    BookTocEntry(chapterIndex = ch.index, title = ch.title, depth = 0)
                }
                OpenedTextBook(
                    book = book,
                    resolvedFile = file,
                    effectiveSettings = effective,
                    charset = detected.charset,
                    charsetName = detected.charsetName,
                    txtChapters = chapters,
                    tocEntries = toc,
                )
            }
        }
    }

    suspend fun loadChapter(
        opened: OpenedTextBook,
        chapterIndex: Int,
        epubStyle: EpubRenderStyle,
        allowExternalHttpsOnce: Boolean = false,
    ): ChapterRenderContent? = withContext(Dispatchers.IO) {
        if (opened.isMarkdown) {
            if (chapterIndex != 0) return@withContext null
            val rawText = opened.rawDocumentText ?: readTextWithCharset(opened.resolvedFile, opened.charset, 0)
            val purified = TextPurifier.purify(
                text = rawText,
                rules = opened.effectiveSettings.combinedReplaceRules,
                bookId = opened.book.id,
            ).text
            val parsed = MarkdownDocumentParser.parse(purified)
            val styledHtml = MarkdownDocumentParser.buildStyledDocument(
                parsed = parsed,
                style = epubStyle.copy(overrideBookStyles = opened.effectiveSettings.overrideBookStyles),
            )
            return@withContext ChapterRenderContent.Epub(
                chapterIndex = 0,
                title = parsed.title ?: opened.book.title,
                sanitizedHtml = styledHtml,
                baseResourcePath = "document.md",
                hasExternalCdnRefs = false,
                allowInteractiveControls = true,
                forceSmoothScroll = true,
            )
        }
        if (opened.isStandaloneHtml) {
            if (chapterIndex != 0) return@withContext null
            val rawText = opened.rawDocumentText ?: readTextWithCharset(opened.resolvedFile, opened.charset, 0)
            val result = HtmlDocumentSanitizer.sanitize(
                rawHtml = rawText,
                style = epubStyle.copy(overrideBookStyles = opened.effectiveSettings.overrideBookStyles),
                allowExternalHttpsOnce = allowExternalHttpsOnce,
            )
            return@withContext ChapterRenderContent.Epub(
                chapterIndex = 0,
                title = result.title ?: opened.book.title,
                sanitizedHtml = result.html,
                baseResourcePath = "document.html",
                hasExternalCdnRefs = result.hasExternalCdnRefs,
                allowInteractiveControls = true,
                forceSmoothScroll = true,
            )
        }
        val epubPkg = opened.epubPackage
        if (epubPkg != null) {
            val spineItem = epubPkg.spine.getOrNull(chapterIndex) ?: return@withContext null
            val rawHtml = EpubBookParser.readChapterHtml(opened.resolvedFile, epubPkg, chapterIndex)
                ?: return@withContext null
            val purifiedHtml = purifyEpubTextNodes(
                rawHtml = rawHtml,
                rules = opened.effectiveSettings.combinedReplaceRules,
                bookId = opened.book.id,
            )
            val sanitized = EpubCssSanitizer.sanitize(
                rawHtml = purifiedHtml,
                style = epubStyle.copy(overrideBookStyles = opened.effectiveSettings.overrideBookStyles),
            )
            val title = opened.tocEntries.firstOrNull { it.chapterIndex == chapterIndex }?.title
                ?: "第 ${chapterIndex + 1} 节"
            ChapterRenderContent.Epub(
                chapterIndex = chapterIndex,
                title = title,
                sanitizedHtml = sanitized,
                baseResourcePath = spineItem.resourcePath,
            )
        } else {
            val ch = opened.txtChapters.getOrNull(chapterIndex) ?: return@withContext null
            val raw = TxtChapterIndexer.readChapter(opened.resolvedFile, ch, opened.charset)
            val cleaned = TxtContentCleaner.clean(
                rawText = raw,
                options = TxtCleanOptions(
                    mergeHardLineWraps = opened.effectiveSettings.mergeHardLineBreaks,
                ),
            )
            val purified = TextPurifier.purify(
                text = cleaned,
                rules = opened.effectiveSettings.combinedReplaceRules,
                bookId = opened.book.id,
            ).text
            val paragraphs = purified.split("\n\n").filter { it.isNotBlank() }
            ChapterRenderContent.Txt(
                chapterIndex = chapterIndex,
                title = ch.title,
                paragraphs = paragraphs,
                plainText = paragraphs.joinToString("\n\n"),
            )
        }
    }

    suspend fun readEpubResource(opened: OpenedTextBook, resourcePath: String): EpubResource? =
        withContext(Dispatchers.IO) {
            if (opened.epubPackage == null) return@withContext null
            EpubBookParser.readResource(opened.resolvedFile, resourcePath)
        }

    suspend fun indexBookForSearch(opened: OpenedTextBook) {
        searchIndexManager.ensureIndexed(
            bookId = opened.book.id,
            totalChapters = opened.totalChapters,
            chapterProvider = { idx -> extractPlainChapter(opened, idx) },
        )
    }

    suspend fun searchInBook(
        opened: OpenedTextBook,
        query: String,
        limit: Int = 50,
    ): List<BookSearchHit> = searchIndexManager.searchInBook(
        bookId = opened.book.id,
        rawQuery = query,
        chapterTextProvider = { idx -> extractPlainChapter(opened, idx) },
        limit = limit,
    )

    private fun extractPlainChapter(opened: OpenedTextBook, index: Int): Pair<String, String>? {
        if (opened.isMarkdown) {
            if (index != 0) return null
            val raw = opened.rawDocumentText ?: return null
            val parsed = MarkdownDocumentParser.parse(raw)
            return (parsed.title ?: opened.book.title) to parsed.plainText
        }
        if (opened.isStandaloneHtml) {
            if (index != 0) return null
            val raw = opened.rawDocumentText ?: return null
            val doc = Jsoup.parse(raw)
            val title = doc.title().trim().ifEmpty { opened.book.title }
            return title to doc.body()?.text().orEmpty()
        }
        val epubPkg = opened.epubPackage
        return if (epubPkg != null) {
            val html = EpubBookParser.readChapterHtml(opened.resolvedFile, epubPkg, index) ?: return null
            val plain = Jsoup.parse(html).body()?.text().orEmpty()
            val title = opened.tocEntries.firstOrNull { it.chapterIndex == index }?.title
                ?: "第 ${index + 1} 节"
            title to plain
        } else {
            val ch = opened.txtChapters.getOrNull(index) ?: return null
            val raw = TxtChapterIndexer.readChapter(opened.resolvedFile, ch, opened.charset)
            ch.title to raw
        }
    }

    private fun purifyEpubTextNodes(
        rawHtml: String,
        rules: List<ReplaceRule>,
        bookId: String,
    ): String {
        if (rules.isEmpty()) return rawHtml
        val doc = Jsoup.parse(rawHtml)
        doc.outputSettings().prettyPrint(false)
        val body = doc.body() ?: return rawHtml
        for (el in body.allElements) {
            for (node in el.childNodes()) {
                if (node is TextNode && node.wholeText.isNotBlank()) {
                    val result = TextPurifier.purify(node.wholeText, rules, bookId = bookId)
                    if (result.text != node.wholeText) {
                        node.text(result.text)
                    }
                }
            }
        }
        return doc.outerHtml()
    }

    private fun flattenEpubToc(items: List<EpubTocItem>, depth: Int): List<BookTocEntry> {
        val out = ArrayList<BookTocEntry>()
        for (item in items) {
            val idx = item.spineIndex
            if (idx != null) {
                out.add(
                    BookTocEntry(
                        chapterIndex = idx,
                        title = item.title,
                        depth = depth,
                        fragment = item.fragment,
                    ),
                )
            }
            if (item.children.isNotEmpty()) {
                out.addAll(flattenEpubToc(item.children, depth + 1))
            }
        }
        return out
    }

    private fun resolveReadableFile(book: Book): File {
        book.localCopyPath?.let { path ->
            val f = File(path)
            if (f.isFile && f.canRead()) return f
        }

        val uri = Uri.parse(book.sourceUri)
        if (uri.scheme == "file") {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val f = File(path)
                if (f.isFile && f.canRead()) return f
            }
        }

        val ext = when (book.format) {
            BookFormat.EPUB -> "epub"
            BookFormat.MARKDOWN -> "md"
            BookFormat.HTML -> "html"
            else -> "txt"
        }
        val cachedFile = File(openBookCacheDir, "${book.fileFingerprint}.$ext")
        if (cachedFile.isFile && cachedFile.length() > 0L) {
            cachedFile.setLastModified(System.currentTimeMillis())
            return cachedFile
        }

        openBookCacheDir.mkdirs()
        val tmp = File(openBookCacheDir, "${cachedFile.name}.tmp")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("无法打开书籍文件流")
        input.use { src ->
            FileOutputStream(tmp).use { dst ->
                src.copyTo(dst, bufferSize = 32 * 1024)
            }
        }
        if (cachedFile.exists()) cachedFile.delete()
        if (!tmp.renameTo(cachedFile)) {
            tmp.copyTo(cachedFile, overwrite = true)
            tmp.delete()
        }
        evictOpenBookCache()
        return cachedFile
    }

    private fun evictOpenBookCache() {
        val files = openBookCacheDir.listFiles { f -> f.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        if (files.size > MAX_CACHED_OPEN_BOOKS) {
            files.drop(MAX_CACHED_OPEN_BOOKS).forEach { runCatching { it.delete() } }
        }
    }

    private fun readTextWithCharset(file: File, charset: Charset, bomLength: Int): String {
        val bytes = file.readBytes()
        val offset = bomLength.coerceIn(0, bytes.size)
        return String(bytes, offset, bytes.size - offset, charset)
    }

    private companion object {
        const val MAX_CACHED_OPEN_BOOKS = 8
    }
}
