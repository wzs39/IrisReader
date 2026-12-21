package com.iris.reader.feature.notes.dictionary

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StarDictEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parsesPlain32BitDictAndCleansHtmlAndXdxfWithPhonetics() {
        val dictDir = buildTestStarDictDir(
            folder = tempFolder.newFolder("plain32"),
            bookName = "Iris Test HTML",
            entries = listOf(
                "Alpha" to "/ˈælfə/ <b>first</b> letter<br/>Greek &amp; math",
                "apple" to "/ˈæpəl/ <p>a crisp fruit</p>",
                "beta" to "second letter",
            ),
            idxOffsetBits = 32,
            sameTypeSequence = "h",
            useDictzip = false,
        )

        StarDictDictionary.open(dictDir).use { dict ->
            assertFalse(dict.isDictzipRandomAccess)

            // Exact & case-insensitive lookup
            val alphaHits = dict.lookupExact("ALPHA")
            assertEquals(1, alphaHits.size)
            assertEquals("Alpha", alphaHits[0].word)
            assertEquals("/ˈælfə/", alphaHits[0].phonetic)
            assertTrue(alphaHits[0].definition.contains("first letter"))
            assertTrue(alphaHits[0].definition.contains("Greek & math"))
            assertFalse(alphaHits[0].definition.contains("<b>"))

            // Prefix suggestion
            assertEquals(listOf("Alpha", "apple"), dict.suggestPrefix("a", limit = 5))
        }

        // XDXF format test
        val xdxfDir = buildTestStarDictDir(
            folder = tempFolder.newFolder("xdxf"),
            bookName = "Iris Test XDXF",
            entries = listOf(
                "matrix" to "<k>matrix</k><tr>ˈmeɪtrɪks</tr><dtrn>rectangular array of numbers</dtrn>",
            ),
            idxOffsetBits = 32,
            sameTypeSequence = "x",
            useDictzip = false,
        )
        StarDictDictionary.open(xdxfDir).use { dict ->
            val hits = dict.lookupExact("matrix")
            assertEquals(1, hits.size)
            assertEquals("/ˈmeɪtrɪks/", hits[0].phonetic)
            assertEquals("rectangular array of numbers", hits[0].definition)
        }
    }

    @Test
    fun reads64BitIdxAndRandomAccessDictzipAcrossMultipleChunks() {
        val longDef = "Cross-chunk definition: " + "knowledge ".repeat(14) + "END_MARKER"
        val dictDir = buildTestStarDictDir(
            folder = tempFolder.newFolder("dictzip64"),
            bookName = "Iris Dictzip 64",
            entries = listOf(
                "aardvark" to "/ˈɑːrdvɑːrk/ burrowing mammal",
                "epsilon" to "/ˈɛpsɪlɒn/ $longDef",
                "zebra" to "/ˈziːbrə/ striped equine",
            ),
            idxOffsetBits = 64,
            sameTypeSequence = "m",
            useDictzip = true,
            dictzipChunkLength = 48,
        )

        StarDictDictionary.open(dictDir).use { dict ->
            assertTrue("Expected RFC 1952 RA dictzip mode", dict.isDictzipRandomAccess)
            val hits = dict.lookupExact("epsilon")
            assertEquals(1, hits.size)
            assertEquals("/ˈɛpsɪlɒn/", hits[0].phonetic)
            assertTrue(hits[0].definition.contains("END_MARKER"))
            assertEquals(longDef, hits[0].definition)

            val lastHits = dict.lookupExact("Zebra")
            assertEquals(1, lastHits.size)
            assertEquals("striped equine", lastHits[0].definition)
        }
    }

    @Test
    fun rejectsCorruptedIfoAndIdx() {
        val badIfo = runCatching { StarDictIfoParser.parse("not a stardict file\nbookname=x") }
        assertTrue(badIfo.isFailure)

        val badOffsetBits = runCatching {
            StarDictIfoParser.parse(
                "StarDict's dict ifo file\nbookname=Bad\nwordcount=1\nidxfilesize=10\nidxoffsetbits=16\n",
            )
        }
        assertTrue(badOffsetBits.isFailure)

        val truncatedIdx = "hello\u0000\u0000\u0000".toByteArray(Charsets.UTF_8)
        val badIdx = runCatching { StarDictIndexReader.parse(truncatedIdx, idxOffsetBits = 32) }
        assertTrue(badIdx.isFailure)
    }

    @Test
    fun managerImportsDirectoryAndZipRejectsZipSlipRespectsPriorityAndDeletes() = runTest {
        val storageRoot = tempFolder.newFolder("dict_storage")
        val manager = StarDictManager(storageDirProvider = { storageRoot })

        val srcDir1 = buildTestStarDictDir(
            folder = tempFolder.newFolder("src1"),
            bookName = "Dict Low",
            entries = listOf("iris" to "flower"),
            idxOffsetBits = 32,
            sameTypeSequence = "m",
            useDictzip = false,
        )
        val srcDir2 = buildTestStarDictDir(
            folder = tempFolder.newFolder("src2"),
            bookName = "Dict High",
            entries = listOf("iris" to "rainbow goddess"),
            idxOffsetBits = 32,
            sameTypeSequence = "m",
            useDictzip = true,
            dictzipChunkLength = 32,
        )

        val imported1 = manager.importFromDirectory(srcDir1).getOrThrow()
        val zipBytes = zipDirectory(srcDir2, prefix = "nested_dict/")
        val imported2 = manager.importFromZipStream(ByteArrayInputStream(zipBytes)).getOrThrow()

        assertTrue(manager.hasEnabledDictionaries())
        manager.updatePriority(imported2.id, priority = -1)
        val hits = manager.lookup("iris", limit = 2)
        assertEquals(2, hits.size)
        assertEquals("Dict High", hits[0].dictionaryName)
        assertEquals("Dict Low", hits[1].dictionaryName)

        // Disable high-priority dict
        manager.setEnabled(imported2.id, enabled = false)
        val afterDisable = manager.lookup("iris", limit = 2)
        assertEquals(1, afterDisable.size)
        assertEquals("Dict Low", afterDisable[0].dictionaryName)

        // Reject Zip Slip archive
        val evilZip = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("../evil.ifo"))
                zos.write("bad".toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }.toByteArray()
        assertTrue(manager.importFromZipStream(ByteArrayInputStream(evilZip)).isFailure)

        // Delete both
        assertTrue(manager.deleteDictionary(imported1.id))
        assertTrue(manager.deleteDictionary(imported2.id))
        assertFalse(manager.hasEnabledDictionaries())
    }

    companion object {
        fun buildTestStarDictDir(
            folder: File,
            bookName: String,
            entries: List<Pair<String, String>>,
            idxOffsetBits: Int = 32,
            sameTypeSequence: String = "m",
            useDictzip: Boolean = false,
            dictzipChunkLength: Int = 48,
        ): File {
            val sorted = entries.sortedWith { a, b -> StarDictIndexReader.stardictCompare(a.first, b.first) }
            val dictBytesOut = ByteArrayOutputStream()
            val idxBytesOut = ByteArrayOutputStream()

            for ((word, definition) in sorted) {
                val payload = definition.toByteArray(Charsets.UTF_8)
                val offset = dictBytesOut.size().toLong()
                dictBytesOut.write(payload)

                idxBytesOut.write(word.toByteArray(Charsets.UTF_8))
                idxBytesOut.write(0)
                if (idxOffsetBits == 64) {
                    idxBytesOut.write(ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(offset).array())
                } else {
                    idxBytesOut.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(offset.toInt()).array())
                }
                idxBytesOut.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(payload.size).array())
            }

            val rawDict = dictBytesOut.toByteArray()
            val idxBytes = idxBytesOut.toByteArray()

            File(folder, "test.idx").writeBytes(idxBytes)
            val ifoText = buildString {
                appendLine("StarDict's dict ifo file")
                appendLine("version=2.4.2")
                appendLine("wordcount=${sorted.size}")
                appendLine("idxfilesize=${idxBytes.size}")
                appendLine("idxoffsetbits=$idxOffsetBits")
                appendLine("bookname=$bookName")
                if (sameTypeSequence.isNotEmpty()) {
                    appendLine("sametypesequence=$sameTypeSequence")
                }
            }
            File(folder, "test.ifo").writeText(ifoText, Charsets.UTF_8)

            if (useDictzip) {
                File(folder, "test.dict.dz").writeBytes(encodeDictzip(rawDict, dictzipChunkLength))
            } else {
                File(folder, "test.dict").writeBytes(rawDict)
            }
            return folder
        }

        private fun encodeDictzip(raw: ByteArray, chunkLength: Int): ByteArray {
            val chunks = ArrayList<ByteArray>()
            var pos = 0
            while (pos < raw.size) {
                val end = minOf(raw.size, pos + chunkLength)
                val slice = raw.copyOfRange(pos, end)
                val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, /* nowrap = */ true)
                val compressed = try {
                    deflater.setInput(slice)
                    deflater.finish()
                    val buf = ByteArrayOutputStream()
                    val scratch = ByteArray(1024)
                    while (!deflater.finished()) {
                        val n = deflater.deflate(scratch)
                        if (n > 0) buf.write(scratch, 0, n)
                    }
                    buf.toByteArray()
                } finally {
                    deflater.end()
                }
                chunks.add(compressed)
                pos = end
            }

            val subLen = 6 + chunks.size * 2
            val xlen = 4 + subLen
            val out = ByteArrayOutputStream()
            // GZIP header with FEXTRA (0x04)
            out.write(0x1F)
            out.write(0x8B)
            out.write(8)
            out.write(0x04)
            out.write(ByteArray(6)) // MTIME(4) + XFL(1) + OS(1)

            // XLEN (u16 LE)
            writeU16Le(out, xlen)
            // Subfield SI1='R', SI2='A', LEN=subLen
            out.write('R'.code)
            out.write('A'.code)
            writeU16Le(out, subLen)
            // VER=1, CHLEN, CHCNT
            writeU16Le(out, 1)
            writeU16Le(out, chunkLength)
            writeU16Le(out, chunks.size)
            chunks.forEach { writeU16Le(out, it.size) }
            chunks.forEach { out.write(it) }

            val crc = CRC32().apply { update(raw) }.value
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(crc.toInt()).array())
            out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(raw.size).array())
            return out.toByteArray()
        }

        private fun writeU16Le(out: ByteArrayOutputStream, value: Int) {
            out.write(value and 0xFF)
            out.write((value ushr 8) and 0xFF)
        }

        private fun zipDirectory(dir: File, prefix: String = ""): ByteArray {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zos ->
                dir.listFiles { f -> f.isFile }?.forEach { file ->
                    zos.putNextEntry(ZipEntry("$prefix${file.name}"))
                    file.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
            return out.toByteArray()
        }
    }
}
