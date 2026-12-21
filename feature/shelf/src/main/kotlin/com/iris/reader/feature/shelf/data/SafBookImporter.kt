package com.iris.reader.feature.shelf.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import androidx.palette.graphics.Palette
import com.iris.reader.core.model.BookFormat
import com.iris.reader.core.model.BookFormatResolver
import com.iris.reader.core.model.FileFingerprint
import com.iris.reader.feature.shelf.domain.CoverExtractionResult
import com.iris.reader.feature.shelf.domain.FolderImageEntry
import com.iris.reader.feature.shelf.domain.ImageFolderComicScanner
import com.iris.reader.feature.shelf.domain.ImportCandidate
import com.iris.reader.feature.shelf.domain.ImportSummary
import com.iris.reader.feature.shelf.domain.ShelfImportCoordinator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SafBookImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coordinator: ShelfImportCoordinator,
) {
    data class ImageFolderImportResult(
        val summary: ImportSummary,
        val imageCount: Int,
    )

    private val coverDir: File by lazy {
        File(context.filesDir, "covers").apply { mkdirs() }
    }

    suspend fun importSingleDocument(uri: Uri): ImportSummary = withContext(Dispatchers.IO) {
        persistReadPermission(uri)
        val displayName = resolveDisplayName(uri) ?: "未命名书籍"
        val format = BookFormatResolver.fromFileName(displayName)
        val candidate = ImportCandidate(
            displayName = displayName,
            sourceUri = uri.toString(),
            isDirectory = false,
            computeFingerprint = { computeUriFingerprint(uri) },
            extractCover = { fp -> extractCoverSafely(uri, format, fp) },
        )
        coordinator.importCandidates(listOf(candidate))
    }

    suspend fun importDocumentTree(treeUri: Uri): ImportSummary = withContext(Dispatchers.IO) {
        persistReadPermission(treeUri)
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext ImportSummary()
        val candidates = ArrayList<ImportCandidate>()
        collectTreeCandidates(root, candidates, maxDepth = 6, currentDepth = 0)
        coordinator.importCandidates(candidates)
    }

    suspend fun importImageFolderAsComic(treeUri: Uri): ImageFolderImportResult = withContext(Dispatchers.IO) {
        persistReadPermission(treeUri)
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: return@withContext ImageFolderImportResult(ImportSummary(), imageCount = 0)

        val entries = mutableListOf<FolderImageEntry>()
        val uriByPath = HashMap<String, Uri>()
        collectImageFolderEntries(root, prefix = "", entries = entries, uriByPath = uriByPath, maxDepth = 8, currentDepth = 0)

        val sorted = ImageFolderComicScanner.filterAndSort(entries)
        if (sorted.isEmpty()) {
            return@withContext ImageFolderImportResult(ImportSummary(), imageCount = 0)
        }

        val firstUri = uriByPath[sorted.first().relativePath]
        val folderName = root.name?.takeIf { it.isNotBlank() } ?: "未命名漫画目录"
        val candidate = ImageFolderComicScanner.buildSingleComicCandidate(
            folderDisplayName = folderName,
            treeUri = treeUri.toString(),
            entries = sorted,
            extractCover = { fp -> firstUri?.let { extractCoverFromImageUri(it, fp) } },
        ) ?: return@withContext ImageFolderImportResult(ImportSummary(), imageCount = 0)

        val summary = coordinator.importCandidates(listOf(candidate))
        ImageFolderImportResult(summary = summary, imageCount = sorted.size)
    }

    private fun collectImageFolderEntries(
        dir: DocumentFile,
        prefix: String,
        entries: MutableList<FolderImageEntry>,
        uriByPath: MutableMap<String, Uri>,
        maxDepth: Int,
        currentDepth: Int,
    ) {
        if (currentDepth > maxDepth) return
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (child in children) {
            val name = child.name ?: continue
            if (name.startsWith(".") || name.equals("__MACOSX", ignoreCase = true)) continue
            val relPath = if (prefix.isEmpty()) name else "$prefix/$name"
            if (child.isDirectory) {
                collectImageFolderEntries(child, relPath, entries, uriByPath, maxDepth, currentDepth + 1)
            } else if (child.isFile) {
                entries.add(FolderImageEntry(relativePath = relPath, sizeBytes = child.length().coerceAtLeast(0L)))
                uriByPath[relPath] = child.uri
            }
        }
    }

    private fun extractCoverFromImageUri(uri: Uri, fingerprint: String): CoverExtractionResult? = runCatching {
        val maxBytes = 8 * 1024 * 1024
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) return@runCatching null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } ?: return@runCatching null

        val bitmap = decodeSampledBitmap(bytes, reqWidth = 420, reqHeight = 560) ?: return@runCatching null
        val targetFile = File(coverDir, "$fingerprint.jpg")
        try {
            FileOutputStream(targetFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            CoverExtractionResult(
                coverPath = targetFile.absolutePath,
                dominantColorHex = extractDominantHex(bitmap),
            )
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }.getOrNull()

    private fun collectTreeCandidates(
        dir: DocumentFile,
        out: MutableList<ImportCandidate>,
        maxDepth: Int,
        currentDepth: Int,
    ) {
        if (currentDepth > maxDepth) return
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (child in children) {
            val name = child.name ?: continue
            if (name.startsWith(".")) continue
            if (child.isDirectory) {
                collectTreeCandidates(child, out, maxDepth, currentDepth + 1)
            } else if (child.isFile) {
                val format = BookFormatResolver.fromFileName(name)
                if (BookFormatResolver.isSupportedImportFormat(format)) {
                    val fileUri = child.uri
                    out.add(
                        ImportCandidate(
                            displayName = name,
                            sourceUri = fileUri.toString(),
                            isDirectory = false,
                            computeFingerprint = { computeUriFingerprint(fileUri) },
                            extractCover = { fp -> extractCoverSafely(fileUri, format, fp) },
                        ),
                    )
                }
            }
        }
    }

    private fun persistReadPermission(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        }
        return DocumentFile.fromSingleUri(context, uri)?.name ?: uri.lastPathSegment
    }

    private fun computeUriFingerprint(uri: Uri): String {
        val chunk = FileFingerprint.SAMPLE_CHUNK_BYTES
        // Fast O(1) seekable path via FileChannel
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val size = pfd.statSize
                if (size >= 0L) {
                    FileInputStream(pfd.fileDescriptor).use { fis ->
                        val channel = fis.channel
                        val headLen = minOf(chunk.toLong(), size).toInt()
                        val headBuf = ByteBuffer.allocate(headLen)
                        if (headLen > 0) {
                            channel.position(0L)
                            readFully(channel, headBuf)
                        }
                        val tailBytes = if (size > chunk) {
                            val tailStart = maxOf(chunk.toLong(), size - chunk)
                            val tailLen = (size - tailStart).toInt()
                            val tailBuf = ByteBuffer.allocate(tailLen)
                            channel.position(tailStart)
                            readFully(channel, tailBuf)
                            tailBuf.array()
                        } else {
                            ByteArray(0)
                        }
                        return FileFingerprint.compute(headBuf.array(), tailBytes, size)
                    }
                }
            }
        }

        // Streaming fallback when provider does not expose seekable statSize
        context.contentResolver.openInputStream(uri)?.use { input ->
            val headOut = ByteArrayOutputStream()
            val tailRing = ArrayDeque<Byte>(chunk)
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                if (headOut.size() < chunk) {
                    val take = minOf(read, chunk - headOut.size())
                    headOut.write(buffer, 0, take)
                }
                if (total + read > chunk) {
                    val startInBuf = if (total < chunk) (chunk - total).toInt() else 0
                    for (i in startInBuf until read) {
                        if (tailRing.size == chunk) tailRing.removeFirst()
                        tailRing.addLast(buffer[i])
                    }
                }
                total += read
            }
            val tail = ByteArray(tailRing.size)
            tailRing.forEachIndexed { idx, b -> tail[idx] = b }
            return FileFingerprint.compute(headOut.toByteArray(), tail, total)
        } ?: error("Unable to open input stream for URI")
    }

    private fun readFully(channel: java.nio.channels.FileChannel, target: ByteBuffer) {
        while (target.hasRemaining()) {
            val n = channel.read(target)
            if (n <= 0) break
        }
    }

    private fun extractCoverSafely(
        uri: Uri,
        format: BookFormat,
        fingerprint: String,
    ): CoverExtractionResult? = runCatching {
        val targetFile = File(coverDir, "$fingerprint.jpg")
        val bitmap: Bitmap = when (format) {
            BookFormat.PDF -> renderPdfFirstPage(uri)
            BookFormat.CBZ, BookFormat.ZIP -> extractFirstImageFromZip(uri, preferCoverName = false, maxBytes = 6 * 1024 * 1024)
            BookFormat.EPUB -> extractFirstImageFromZip(uri, preferCoverName = true, maxBytes = 4 * 1024 * 1024)
            else -> null
        } ?: return null

        try {
            FileOutputStream(targetFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            val dominantHex = extractDominantHex(bitmap)
            CoverExtractionResult(
                coverPath = targetFile.absolutePath,
                dominantColorHex = dominantHex,
            )
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }.getOrNull()

    private fun renderPdfFirstPage(uri: Uri): Bitmap? {
        return context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount <= 0) return@use null
                renderer.openPage(0).use { page ->
                    val maxWidth = 420
                    val scale = maxWidth.toFloat() / maxOf(1, page.width)
                    val targetW = maxWidth
                    val targetH = (page.height * scale).toInt().coerceIn(1, 840)
                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    }

    private fun extractFirstImageFromZip(
        uri: Uri,
        preferCoverName: Boolean,
        maxBytes: Int,
    ): Bitmap? {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        input.use { raw ->
            ZipInputStream(raw).use { zis ->
                var fallbackBytes: ByteArray? = null
                val imageExts = setOf("jpg", "jpeg", "png", "webp")
                var scanned = 0
                while (scanned < 400) {
                    val entry = zis.nextEntry ?: break
                    scanned++
                    if (entry.isDirectory) continue
                    val name = entry.name
                    val baseName = name.substringAfterLast('/')
                    if (baseName.startsWith(".") || name.startsWith("__MACOSX/")) continue
                    val ext = baseName.substringAfterLast('.', "").lowercase()
                    if (ext !in imageExts) continue

                    val isCoverMatch = !preferCoverName || baseName.lowercase().contains("cover")
                    if (!isCoverMatch && fallbackBytes != null) continue

                    val bytes = readCappedBytes(zis, maxBytes) ?: continue
                    if (isCoverMatch) {
                        return decodeSampledBitmap(bytes, reqWidth = 420, reqHeight = 560)
                    } else if (fallbackBytes == null) {
                        fallbackBytes = bytes
                    }
                }
                return fallbackBytes?.let { decodeSampledBitmap(it, reqWidth = 420, reqHeight = 560) }
            }
        }
    }

    private fun readCappedBytes(input: ZipInputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun decodeSampledBitmap(bytes: ByteArray, reqWidth: Int, reqHeight: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var inSampleSize = 1
        while (bounds.outWidth / inSampleSize > reqWidth * 2 && bounds.outHeight / inSampleSize > reqHeight * 2) {
            inSampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun extractDominantHex(bitmap: Bitmap): String? = runCatching {
        val palette = Palette.from(bitmap).maximumColorCount(12).generate()
        val swatch = palette.vibrantSwatch ?: palette.dominantSwatch ?: palette.mutedSwatch ?: return@runCatching null
        String.format("#%06X", 0xFFFFFF and swatch.rgb)
    }.getOrNull()
}
