package com.iris.reader.engine.pdf

import com.iris.reader.engine.pdf.parser.PdfMetadataInspector
import com.iris.reader.engine.pdf.parser.PdfOpenResult
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PdfMetadataInspectorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createOutlinedPdf(file: File, password: String? = null) {
        PDDocument().use { doc ->
            val p0 = PDPage(PDRectangle.A4)
            val p1 = PDPage(PDRectangle.A4).apply { rotation = 90 }
            val p2 = PDPage(PDRectangle.A4)
            doc.addPage(p0)
            doc.addPage(p1)
            doc.addPage(p2)

            doc.documentInformation.title = "Linear Algebra Notes"
            doc.documentInformation.author = "Iris Author"

            val outline = PDDocumentOutline()
            doc.documentCatalog.documentOutline = outline

            val ch1 = PDOutlineItem().apply {
                title = "Chapter 1"
                destination = PDPageFitDestination().apply { page = p0 }
            }
            val sec1_1 = PDOutlineItem().apply {
                title = "1.1 Vectors"
                destination = PDPageFitDestination().apply { page = p1 }
            }
            ch1.addLast(sec1_1)
            ch1.openNode()

            val ch2 = PDOutlineItem().apply {
                title = "Chapter 2"
                destination = PDPageFitDestination().apply { page = p2 }
            }
            outline.addLast(ch1)
            outline.addLast(ch2)

            if (password != null) {
                val policy = StandardProtectionPolicy("owner-secret", password, AccessPermission()).apply {
                    encryptionKeyLength = 128
                    isPreferAES = true
                }
                doc.protect(policy)
            }
            doc.save(file)
        }
    }

    @Test
    fun parsesPagesRotationAndNestedOutlineTree() {
        val pdfFile = tempFolder.newFile("outlined.pdf")
        createOutlinedPdf(pdfFile, password = null)

        val result = PdfMetadataInspector.inspect(pdfFile)
        assertTrue(result is PdfOpenResult.Opened)
        val meta = (result as PdfOpenResult.Opened).metadata
        assertEquals(3, meta.pageCount)
        assertEquals("Linear Algebra Notes", meta.title)
        assertEquals("Iris Author", meta.author)
        assertFalse(meta.isEncrypted)

        // Page 1 rotated 90 deg -> effective width & height swapped
        val page1 = meta.pages[1]
        assertEquals(90, page1.rotationDegrees)
        assertTrue(page1.effectiveWidthPt > page1.effectiveHeightPt)

        // Nested outline tree
        assertEquals(2, meta.outline.size)
        assertEquals("Chapter 1", meta.outline[0].title)
        assertEquals(0, meta.outline[0].pageIndex)
        assertEquals(1, meta.outline[0].children.size)
        assertEquals("1.1 Vectors", meta.outline[0].children[0].title)
        assertEquals(1, meta.outline[0].children[0].pageIndex)
        assertEquals(1, meta.outline[0].children[0].level)
        assertEquals("Chapter 2", meta.outline[1].title)
        assertEquals(2, meta.outline[1].pageIndex)
    }

    @Test
    fun handlesEncryptedPdfPasswordFlow() {
        val encrypted = tempFolder.newFile("encrypted.pdf")
        createOutlinedPdf(encrypted, password = "iris-pass")

        assertTrue(PdfMetadataInspector.inspect(encrypted) is PdfOpenResult.PasswordRequired)
        assertTrue(PdfMetadataInspector.inspect(encrypted, password = "wrong") is PdfOpenResult.InvalidPassword)

        val unlocked = PdfMetadataInspector.inspect(encrypted, password = "iris-pass")
        assertTrue(unlocked is PdfOpenResult.Opened)
        val meta = (unlocked as PdfOpenResult.Opened).metadata
        assertTrue(meta.isEncrypted)
        assertEquals(3, meta.pageCount)
        assertEquals(2, meta.outline.size)
    }

    @Test
    fun returnsCorruptedForInvalidFile() {
        val bad = tempFolder.newFile("garbage.pdf").apply {
            writeText("not a pdf document", Charsets.UTF_8)
        }
        assertTrue(PdfMetadataInspector.inspect(bad) is PdfOpenResult.Corrupted)
    }
}
