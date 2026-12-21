package com.iris.reader.feature.notes.dictionary

import java.io.File

data class StarDictIfo(
    val version: String,
    val bookName: String,
    val wordCount: Int,
    val idxFileSize: Long,
    val idxOffsetBits: Int = 32,
    val sameTypeSequence: String = "",
)

object StarDictIfoParser {
    private const val MAGIC_HEADER = "StarDict's dict ifo file"

    fun parse(file: File): StarDictIfo {
        if (!file.isFile) {
            throw IllegalArgumentException("StarDict .ifo 文件不存在: ${file.name}")
        }
        return parse(file.readText(Charsets.UTF_8))
    }

    fun parse(content: String): StarDictIfo {
        val cleaned = content.removePrefix("\uFEFF")
        val lines = cleaned.lineSequence()
            .map { it.trimEnd('\r').trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (lines.isEmpty() || lines[0] != MAGIC_HEADER) {
            throw IllegalArgumentException("无效的 StarDict .ifo 文件头")
        }

        val props = LinkedHashMap<String, String>()
        for (i in 1 until lines.size) {
            val line = lines[i]
            val eqIdx = line.indexOf('=')
            if (eqIdx <= 0) continue
            val key = line.substring(0, eqIdx).trim().lowercase()
            val value = line.substring(eqIdx + 1).trim()
            props[key] = value
        }

        val bookName = props["bookname"]?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException(".ifo 缺少有效的 bookname 字段")
        val wordCount = props["wordcount"]?.toIntOrNull()?.takeIf { it >= 0 }
            ?: throw IllegalArgumentException(".ifo 缺少有效的 wordcount 字段")
        val idxFileSize = props["idxfilesize"]?.toLongOrNull()?.takeIf { it > 0L }
            ?: throw IllegalArgumentException(".ifo 缺少有效的 idxfilesize 字段")
        val idxOffsetBits = props["idxoffsetbits"]?.toIntOrNull() ?: 32
        if (idxOffsetBits != 32 && idxOffsetBits != 64) {
            throw IllegalArgumentException("不支持的 idxoffsetbits: $idxOffsetBits（仅支持 32 或 64）")
        }

        return StarDictIfo(
            version = props["version"].orEmpty().ifBlank { "2.4.2" },
            bookName = bookName,
            wordCount = wordCount,
            idxFileSize = idxFileSize,
            idxOffsetBits = idxOffsetBits,
            sameTypeSequence = props["sametypesequence"].orEmpty(),
        )
    }
}
