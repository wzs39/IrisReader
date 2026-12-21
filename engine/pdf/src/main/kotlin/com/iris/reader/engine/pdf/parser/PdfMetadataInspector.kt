package com.iris.reader.engine.pdf.parser

import android.content.Context
import com.iris.reader.engine.pdf.model.PdfOutlineItem
import com.iris.reader.engine.pdf.model.PdfPageMetrics
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class PdfDocumentMetadata(
    val pageCount: Int,
    val title: String?,
    val author: String?,
    val pages: List<PdfPageMetrics>,
    val outline: List<PdfOutlineItem>,
    val isEncrypted: Boolean,
)

sealed interface PdfOpenResult {
    data class Opened(val metadata: PdfDocumentMetadata) : PdfOpenResult
    data object PasswordRequired : PdfOpenResult
    data object InvalidPassword : PdfOpenResult
    data class Corrupted(val reason: String) : PdfOpenResult
}

object PdfMetadataInspector {
    private val initialized = AtomicBoolean(false)
    private const val MAX_OUTLINE_DEPTH = 16

    fun ensureInitialized(context: Context) {
        if (initialized.compareAndSet(false, true)) {
            PDFBoxResourceLoader.init(context.applicationContext)
        }
    }

    fun inspect(file: File, password: String? = null): PdfOpenResult {
        if (!file.exists() || !file.isFile || file.length() <= 0L) {
            return PdfOpenResult.Corrupted("PDF 文件不存在或为空")
        }

        return try {
            val document = if (password.isNullOrEmpty()) {
                PDDocument.load(file)
            } else {
                PDDocument.load(file, password)
            }
            document.use { doc ->
                val pageIndexByCos = HashMap<COSBase, Int>(doc.numberOfPages)
                val pages = ArrayList<PdfPageMetrics>(doc.numberOfPages)
                for (i in 0 until doc.numberOfPages) {
                    val page = doc.getPage(i)
                    pageIndexByCos[page.cosObject] = i
                    val box = page.cropBox ?: page.mediaBox
                    pages.add(
                        PdfPageMetrics(
                            pageIndex = i,
                            widthPt = box?.width ?: 595f,
                            heightPt = box?.height ?: 842f,
                            rotationDegrees = page.rotation,
                        ),
                    )
                }

                val outline = runCatching {
                    parseOutline(doc, pageIndexByCos)
                }.getOrDefault(emptyList())

                val info = runCatching { doc.documentInformation }.getOrNull()
                PdfOpenResult.Opened(
                    PdfDocumentMetadata(
                        pageCount = doc.numberOfPages,
                        title = info?.title?.takeIf { it.isNotBlank() },
                        author = info?.author?.takeIf { it.isNotBlank() },
                        pages = pages,
                        outline = outline,
                        isEncrypted = doc.isEncrypted,
                    ),
                )
            }
        } catch (_: InvalidPasswordException) {
            if (password.isNullOrEmpty()) PdfOpenResult.PasswordRequired else PdfOpenResult.InvalidPassword
        } catch (t: Throwable) {
            PdfOpenResult.Corrupted(t.message ?: "无法解析 PDF 文档")
        }
    }

    private fun parseOutline(
        document: PDDocument,
        pageIndexByCos: Map<COSBase, Int>,
    ): List<PdfOutlineItem> {
        val root = document.documentCatalog?.documentOutline ?: return emptyList()
        val visited = HashSet<COSBase>()
        return parseOutlineSiblings(
            firstChild = root.firstChild,
            document = document,
            pageIndexByCos = pageIndexByCos,
            visited = visited,
            level = 0,
        )
    }

    private fun parseOutlineSiblings(
        firstChild: PDOutlineItem?,
        document: PDDocument,
        pageIndexByCos: Map<COSBase, Int>,
        visited: MutableSet<COSBase>,
        level: Int,
    ): List<PdfOutlineItem> {
        if (firstChild == null || level > MAX_OUTLINE_DEPTH) return emptyList()
        val items = mutableListOf<PdfOutlineItem>()
        var current: PDOutlineItem? = firstChild
        while (current != null) {
            val cos = current.cosObject
            if (cos != null && !visited.add(cos)) break

            val children = parseOutlineSiblings(
                firstChild = current.firstChild,
                document = document,
                pageIndexByCos = pageIndexByCos,
                visited = visited,
                level = level + 1,
            )
            val pageIndex = resolvePageIndex(current, document, pageIndexByCos)
                ?: children.firstOrNull()?.pageIndex
                ?: 0
            val title = current.title?.trim().orEmpty()
            if (title.isNotEmpty() || children.isNotEmpty()) {
                items.add(
                    PdfOutlineItem(
                        title = title.ifEmpty { "第 ${pageIndex + 1} 页" },
                        pageIndex = pageIndex.coerceIn(0, (document.numberOfPages - 1).coerceAtLeast(0)),
                        level = level,
                        children = children,
                    ),
                )
            }
            current = current.nextSibling
        }
        return items
    }

    private fun resolvePageIndex(
        item: PDOutlineItem,
        document: PDDocument,
        pageIndexByCos: Map<COSBase, Int>,
    ): Int? {
        val fromDest = runCatching { resolveDestinationPage(item.destination, document, pageIndexByCos) }.getOrNull()
        if (fromDest != null) return fromDest

        val action = runCatching { item.action }.getOrNull()
        if (action is PDActionGoTo) {
            return runCatching { resolveDestinationPage(action.destination, document, pageIndexByCos) }.getOrNull()
        }
        return null
    }

    private fun resolveDestinationPage(
        dest: PDDestination?,
        document: PDDocument,
        pageIndexByCos: Map<COSBase, Int>,
    ): Int? = when (dest) {
        is PDPageDestination -> {
            val byNumber = dest.retrievePageNumber()
            if (byNumber >= 0 && byNumber < document.numberOfPages) {
                byNumber
            } else {
                val pageCos = dest.page?.cosObject
                if (pageCos != null) pageIndexByCos[pageCos] else null
            }
        }

        is PDNamedDestination -> {
            val resolved = document.documentCatalog?.findNamedDestinationPage(dest)
            if (resolved != null) resolveDestinationPage(resolved, document, pageIndexByCos) else null
        }

        else -> null
    }
}
