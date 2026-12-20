package com.iris.reader.engine.comic.source

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import com.iris.reader.engine.comic.sort.ComicImageFilter
import com.iris.reader.engine.comic.sort.NaturalSortComparator
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

interface DirectoryEntryNode {
    val relativePath: String
    val displayName: String
    val sizeBytes: Long
    fun openStream(): InputStream?
}

open class DirectoryComicPageSource(
    rawNodes: List<DirectoryEntryNode>,
) : ComicPageSource {

    private val orderedNodes: List<DirectoryEntryNode> = rawNodes
        .filter { ComicImageFilter.isSupportedImagePath(it.relativePath) }
        .sortedWith { a, b -> NaturalSortComparator.compare(a.relativePath, b.relativePath) }

    private val pages: List<ComicPageDescriptor> = orderedNodes.mapIndexed { index, node ->
        ComicPageDescriptor(
            pageIndex = index,
            entryKey = ComicImageFilter.normalizePath(node.relativePath),
            displayName = node.displayName,
            sizeBytes = node.sizeBytes.coerceAtLeast(0L),
        )
    }

    override fun listPages(): List<ComicPageDescriptor> = pages

    override fun openPageStream(pageIndex: Int): InputStream? {
        val node = orderedNodes.getOrNull(pageIndex) ?: return null
        return runCatching { node.openStream() }.getOrNull()
    }

    override fun readPageDimensions(pageIndex: Int): ComicPageDimensions? =
        ComicArchiveReader.decodeDimensions { openPageStream(pageIndex) }

    override fun close() {
        // Directory sources open per-page streams on demand; no long-lived container handle to close.
    }
}

class FileDirectoryComicPageSource(
    rootDir: File,
) : DirectoryComicPageSource(collectFileNodes(rootDir)) {

    companion object {
        private fun collectFileNodes(rootDir: File): List<DirectoryEntryNode> {
            if (!rootDir.exists() || !rootDir.isDirectory) return emptyList()
            val visitedDirs = mutableSetOf<String>()
            val nodes = mutableListOf<DirectoryEntryNode>()
            walk(rootDir, "", visitedDirs, nodes)
            return nodes
        }

        private fun walk(
            dir: File,
            prefix: String,
            visitedDirs: MutableSet<String>,
            out: MutableList<DirectoryEntryNode>,
        ) {
            val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: return
            if (!visitedDirs.add(canonical)) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                val name = child.name
                if (name.startsWith('.') || name.equals("__MACOSX", ignoreCase = true)) continue
                val relPath = if (prefix.isEmpty()) name else "$prefix/$name"
                if (child.isDirectory) {
                    walk(child, relPath, visitedDirs, out)
                } else if (child.isFile && ComicImageFilter.isSupportedImagePath(relPath)) {
                    out.add(FileEntryNode(child, relPath))
                }
            }
        }
    }

    private class FileEntryNode(
        private val file: File,
        override val relativePath: String,
    ) : DirectoryEntryNode {
        override val displayName: String = file.name
        override val sizeBytes: Long = file.length().coerceAtLeast(0L)
        override fun openStream(): InputStream? =
            runCatching { FileInputStream(file) }.getOrNull()
    }
}

class DocumentFileComicPageSource(
    context: Context,
    rootDir: DocumentFile,
) : DirectoryComicPageSource(collectDocumentNodes(context.applicationContext, rootDir)) {

    companion object {
        private const val MAX_DEPTH = 12

        private fun collectDocumentNodes(
            appContext: Context,
            rootDir: DocumentFile,
        ): List<DirectoryEntryNode> {
            if (!rootDir.exists() || !rootDir.isDirectory) return emptyList()
            val nodes = mutableListOf<DirectoryEntryNode>()
            walk(appContext, rootDir, "", 0, nodes)
            return nodes
        }

        private fun walk(
            appContext: Context,
            dir: DocumentFile,
            prefix: String,
            depth: Int,
            out: MutableList<DirectoryEntryNode>,
        ) {
            if (depth > MAX_DEPTH) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (child in children) {
                val name = child.name ?: continue
                if (name.startsWith('.') || name.equals("__MACOSX", ignoreCase = true)) continue
                val relPath = if (prefix.isEmpty()) name else "$prefix/$name"
                if (child.isDirectory) {
                    walk(appContext, child, relPath, depth + 1, out)
                } else if (child.isFile && ComicImageFilter.isSupportedImagePath(relPath)) {
                    out.add(DocumentEntryNode(appContext, child, relPath, name))
                }
            }
        }
    }

    private class DocumentEntryNode(
        private val appContext: Context,
        private val document: DocumentFile,
        override val relativePath: String,
        override val displayName: String,
    ) : DirectoryEntryNode {
        override val sizeBytes: Long = document.length().coerceAtLeast(0L)
        override fun openStream(): InputStream? =
            runCatching { appContext.contentResolver.openInputStream(document.uri) }.getOrNull()
    }
}
