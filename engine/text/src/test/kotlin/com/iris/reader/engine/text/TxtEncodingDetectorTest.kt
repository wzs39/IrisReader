package com.iris.reader.engine.text

import com.iris.reader.engine.text.txt.TxtEncodingDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.Charset

class TxtEncodingDetectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun detectsUtf8AndUtf8Bom() {
        val text = "第一章 启程\n你好，世界。这是一段用来测试 UTF-8 编码探测的中文小说正文。"
        val utf8File = tempFolder.newFile("utf8.txt").apply {
            writeBytes(text.toByteArray(Charsets.UTF_8))
        }
        val detected = TxtEncodingDetector.detect(utf8File)
        assertEquals("UTF-8", detected.charsetName)
        assertEquals(0, detected.bomLength)
        assertFalse(detected.isManualOverride)

        val bomBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray(Charsets.UTF_8)
        val bomDetected = TxtEncodingDetector.detect(bomBytes)
        assertEquals("UTF-8", bomDetected.charsetName)
        assertEquals(3, bomDetected.bomLength)
    }

    @Test
    fun detectsUtf16LeAndBeViaBom() {
        val text = "Chapter 1\n中文 UTF-16 测试文本。"
        val leBytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        val le = TxtEncodingDetector.detect(leBytes)
        assertEquals("UTF-16LE", le.charsetName)
        assertEquals(2, le.bomLength)

        val beBytes = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + text.toByteArray(Charsets.UTF_16BE)
        val be = TxtEncodingDetector.detect(beBytes)
        assertEquals("UTF-16BE", be.charsetName)
        assertEquals(2, be.bomLength)
    }

    @Test
    fun fallsBackToGb18030ForGbkEncodedChineseText() {
        val text = "第一章 风起青萍\n少年推开木门，望着远处的山峦与云雾，心中默念着古老的诗句。"
        val gbkBytes = text.toByteArray(Charset.forName("GBK"))
        val gbkFile = tempFolder.newFile("gbk.txt").apply { writeBytes(gbkBytes) }

        val detected = TxtEncodingDetector.detect(gbkFile)
        assertEquals("GB18030", detected.charsetName)
        assertEquals(0, detected.bomLength)
        assertEquals(text, String(gbkBytes, detected.charset))
    }

    @Test
    fun toleratesTruncatedTrailingUtf8SequenceAtSampleBoundary() {
        val full = "中".repeat(TxtEncodingDetector.SAMPLE_SIZE_BYTES / 3 + 50).toByteArray(Charsets.UTF_8)
        val truncatedSample = full.copyOf(TxtEncodingDetector.SAMPLE_SIZE_BYTES)
        assertTrue(TxtEncodingDetector.isValidUtf8(truncatedSample, allowTrailingIncomplete = true))
        val detected = TxtEncodingDetector.detect(truncatedSample)
        assertEquals("UTF-8", detected.charsetName)
    }

    @Test
    fun supportsManualCharsetOverride() {
        val gbkBytes = "手动编码测试".toByteArray(Charset.forName("GBK"))
        val detected = TxtEncodingDetector.detect(gbkBytes, manualCharsetName = "GBK")
        assertTrue(detected.isManualOverride)
        assertEquals("GBK", detected.charsetName)
        assertEquals("手动编码测试", String(gbkBytes, detected.charset))
    }
}
