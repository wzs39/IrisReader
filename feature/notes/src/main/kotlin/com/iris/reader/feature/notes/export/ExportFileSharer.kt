package com.iris.reader.feature.notes.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object ExportFileSharer {
    private const val SHARE_SUBDIR = "shared_exports"
    private const val MAX_CACHED_EXPORTS = 10

    suspend fun writeMarkdownToUri(
        context: Context,
        uri: Uri,
        markdownContent: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openOutputStream(uri)
                ?: throw IllegalStateException("无法打开导出文件")
            stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(markdownContent)
                writer.flush()
            }
        }
    }

    suspend fun writeShareableMarkdown(
        context: Context,
        fileName: String,
        markdownContent: String,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = File(context.cacheDir, SHARE_SUBDIR).apply { mkdirs() }
            pruneOldFiles(exportDir)
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._\\-\\u4e00-\\u9fff]"), "_")
                .ifBlank { "iris_notes.md" }
            val file = File(exportDir, safeName)
            file.writeText(markdownContent, Charsets.UTF_8)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }

    fun launchShareIntent(
        context: Context,
        uri: Uri,
        mimeType: String,
        chooserTitle: String,
    ) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }

    private fun pruneOldFiles(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        files.drop(MAX_CACHED_EXPORTS).forEach { runCatching { it.delete() } }
    }
}
