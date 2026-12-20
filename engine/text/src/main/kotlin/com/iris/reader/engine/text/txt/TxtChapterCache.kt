package com.iris.reader.engine.text.txt

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class TxtChapterCache(
    private val cacheDir: File,
    private val maxCachedFiles: Int = 32,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    init {
        cacheDir.mkdirs()
    }

    fun get(fileFingerprint: String, charsetName: String): List<TxtChapterIndex>? {
        val file = fileFor(fileFingerprint, charsetName)
        if (!file.exists()) return null
        return runCatching {
            val content = file.readText(Charsets.UTF_8)
            val parsed = json.decodeFromString<List<TxtChapterIndex>>(content)
            file.setLastModified(System.currentTimeMillis())
            parsed
        }.getOrElse {
            runCatching { file.delete() }
            null
        }
    }

    fun put(
        fileFingerprint: String,
        charsetName: String,
        chapters: List<TxtChapterIndex>,
    ) {
        cacheDir.mkdirs()
        val target = fileFor(fileFingerprint, charsetName)
        val tmp = File(cacheDir, "${target.name}.tmp")
        tmp.writeText(json.encodeToString(chapters), Charsets.UTF_8)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeText(json.encodeToString(chapters), Charsets.UTF_8)
            tmp.delete()
        }
        evictIfNeeded()
    }

    fun invalidate(fileFingerprint: String) {
        val prefix = sanitizeKey(fileFingerprint) + "_"
        cacheDir.listFiles { f -> f.isFile && f.name.startsWith(prefix) }
            ?.forEach { runCatching { it.delete() } }
    }

    fun clearAll() {
        cacheDir.listFiles { f -> f.isFile }?.forEach { runCatching { it.delete() } }
    }

    private fun evictIfNeeded() {
        val files = cacheDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        if (files.size > maxCachedFiles) {
            files.drop(maxCachedFiles).forEach { runCatching { it.delete() } }
        }
    }

    private fun fileFor(fileFingerprint: String, charsetName: String): File =
        File(cacheDir, "${sanitizeKey(fileFingerprint)}_${sanitizeKey(charsetName)}.json")

    private fun sanitizeKey(raw: String): String =
        raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
}
