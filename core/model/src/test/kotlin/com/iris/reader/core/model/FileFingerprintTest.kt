package com.iris.reader.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileFingerprintTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun identicalFilesProduceSameSha256Hex() {
        val content = "IrisReader fingerprint test ".repeat(500).toByteArray(Charsets.UTF_8)
        val f1 = tempFolder.newFile("a.txt").apply { writeBytes(content) }
        val f2 = tempFolder.newFile("b.txt").apply { writeBytes(content) }

        val fp1 = FileFingerprint.compute(f1)
        val fp2 = FileFingerprint.compute(f2)

        assertEquals(64, fp1.length)
        assertEquals(fp1, fp2)
    }

    @Test
    fun differentFileSizesProduceDifferentFingerprints() {
        val head = ByteArray(16) { it.toByte() }
        val tail = ByteArray(16) { (it + 1).toByte() }

        val fp1 = FileFingerprint.compute(head, tail, totalSize = 100L)
        val fp2 = FileFingerprint.compute(head, tail, totalSize = 101L)

        assertNotEquals(fp1, fp2)
    }

    @Test
    fun largeFileSamplesHeadAndTailChanges() {
        val size = FileFingerprint.SAMPLE_CHUNK_BYTES * 3
        val base = ByteArray(size) { (it % 127).toByte() }
        val tailChanged = base.copyOf().also { it[it.lastIndex] = (it[it.lastIndex] + 1).toByte() }
        val headChanged = base.copyOf().also { it[0] = (it[0] + 1).toByte() }

        val fBase = tempFolder.newFile("base.bin").apply { writeBytes(base) }
        val fTail = tempFolder.newFile("tail.bin").apply { writeBytes(tailChanged) }
        val fHead = tempFolder.newFile("head.bin").apply { writeBytes(headChanged) }

        val fpBase = FileFingerprint.compute(fBase)
        val fpTail = FileFingerprint.compute(fTail)
        val fpHead = FileFingerprint.compute(fHead)

        assertNotEquals(fpBase, fpTail)
        assertNotEquals(fpBase, fpHead)
    }
}
