package com.iris.reader.engine.pdf

import com.iris.reader.engine.pdf.text.PdfTextWordExtractor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PdfTextWordExtractorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createMultiLinePdf(file: File) {
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { stream ->
                stream.beginText()
                stream.setFont(PDType1Font.HELVETICA, 12f)
                stream.newLineAtOffset(72f, 750f)
                stream.showText("Hello world 2026.")
                stream.newLineAtOffset(0f, -24f)
                stream.showText("Linear algebra rocks")
                stream.endText()
            }
            doc.save(file)
        }
    }

    @Test
    fun extractsNormalizedWordsInTopToBottomOrder() {
        val pdfFile = tempFolder.newFile("text_extract.pdf")
        createMultiLinePdf(pdfFile)

        PDDocument.load(pdfFile).use { doc ->
            val words = PdfTextWordExtractor.extractWords(doc, pageIndex = 0)
            assertEquals(listOf("Hello", "world", "2026.", "Linear", "algebra", "rocks"), words.map { it.text })

            for (word in words) {
                assertTrue("normX out of range: ${word.normX}", word.normX in 0f..1f)
                assertTrue("normY out of range: ${word.normY}", word.normY in 0f..1f)
                assertTrue("normW must be > 0", word.normW > 0f && word.normRight <= 1.0001f)
                assertTrue("normH must be > 0", word.normH > 0f && word.normBottom <= 1.0001f)
            }

            // Line 0 left-to-right
            assertTrue(words[0].normX < words[1].normX)
            assertTrue(words[1].normX < words[2].normX)

            // Line 1 is strictly below line 0 in top-left normalized coordinates
            assertTrue(words[3].normY > words[0].normY)
            assertTrue(words[3].lineIndex > words[0].lineIndex)
        }
    }
}
