package com.iris.reader.engine.text

import com.iris.reader.engine.text.epub.EpubBookParser
import com.iris.reader.engine.text.epub.EpubPathResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubBookParserTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parsesEpub2NcxMetadataCoverSpineAndNestedToc() {
        val file = createZip(
            "sample_v2.epub",
            mapOf(
                "mimetype" to "application/epub+zip".toByteArray(),
                "META-INF/container.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent().toByteArray(),
                "OEBPS/content.opf" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>星辰大海</dc:title>
                        <dc:creator>测试作者</dc:creator>
                        <dc:language>zh-CN</dc:language>
                        <meta name="cover" content="cover-img"/>
                      </metadata>
                      <manifest>
                        <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                        <item id="cover-img" href="images/cover.jpg" media-type="image/jpeg"/>
                        <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="ch2" href="text/ch2%20%E7%AB%A0.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine toc="ncx">
                        <itemref idref="ch1"/>
                        <itemref idref="ch2"/>
                      </spine>
                    </package>
                """.trimIndent().toByteArray(),
                "OEBPS/toc.ncx" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
                      <navMap>
                        <navPoint id="p1" playOrder="1">
                          <navLabel><text>第一部</text></navLabel>
                          <content src="text/ch1.xhtml#start"/>
                          <navPoint id="p2" playOrder="2">
                            <navLabel><text>第二章（中文路径）</text></navLabel>
                            <content src="text/ch2%20%E7%AB%A0.xhtml"/>
                          </navPoint>
                        </navPoint>
                      </navMap>
                    </ncx>
                """.trimIndent().toByteArray(),
                "OEBPS/images/cover.jpg" to byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()),
                "OEBPS/text/ch1.xhtml" to "<html><body><p>Chapter 1 body</p></body></html>".toByteArray(),
                "OEBPS/text/ch2 章.xhtml" to "<html><body><p>中文路径正文</p></body></html>".toByteArray(),
            ),
        )

        val pkg = EpubBookParser.parse(file)
        assertEquals("星辰大海", pkg.metadata.title)
        assertEquals("测试作者", pkg.metadata.author)
        assertEquals("OEBPS/images/cover.jpg", pkg.metadata.coverResourcePath)
        assertEquals(2, pkg.spine.size)
        assertEquals(1, pkg.toc.size)
        assertEquals("第一部", pkg.toc[0].title)
        assertEquals(0, pkg.toc[0].spineIndex)
        assertEquals("start", pkg.toc[0].fragment)
        assertEquals(1, pkg.toc[0].children.size)
        assertEquals("第二章（中文路径）", pkg.toc[0].children[0].title)
        assertEquals(1, pkg.toc[0].children[0].spineIndex)

        val ch2Html = EpubBookParser.readChapterHtml(file, pkg, spineIndex = 1)
        assertNotNull(ch2Html)
        assertTrue(ch2Html!!.contains("中文路径正文"))
    }

    @Test
    fun parsesEpub3NavXhtmlAndBlocksPathTraversal() {
        val file = createZip(
            "sample_v3.epub",
            mapOf(
                "META-INF/container.xml" to """
                    <container><rootfiles><rootfile full-path="EPUB/package.opf"/></rootfiles></container>
                """.trimIndent().toByteArray(),
                "EPUB/package.opf" to """
                    <package version="3.0" xmlns="http://www.idpf.org/2007/opf">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>EPUB3 Sample</dc:title>
                        <dc:creator>Ada</dc:creator>
                      </metadata>
                      <manifest>
                        <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                        <item id="c" href="cover.png" media-type="image/png" properties="cover-image"/>
                        <item id="s1" href="part1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="s2" href="sub/part2.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="s1"/>
                        <itemref idref="s2"/>
                      </spine>
                    </package>
                """.trimIndent().toByteArray(),
                "EPUB/nav.xhtml" to """
                    <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                      <body>
                        <nav epub:type="toc">
                          <ol>
                            <li>
                              <a href="part1.xhtml">Part 1</a>
                              <ol>
                                <li><a href="sub/part2.xhtml">Section 1.1</a></li>
                              </ol>
                            </li>
                          </ol>
                        </nav>
                      </body>
                    </html>
                """.trimIndent().toByteArray(),
                "EPUB/cover.png" to byteArrayOf(1, 2, 3, 4),
                "EPUB/part1.xhtml" to "<html><body><p>Hello EPUB3</p></body></html>".toByteArray(),
                "EPUB/sub/part2.xhtml" to "<html><body><p>Nested Section</p></body></html>".toByteArray(),
            ),
        )

        val pkg = EpubBookParser.parse(file)
        assertEquals("EPUB3 Sample", pkg.metadata.title)
        assertEquals("EPUB/cover.png", pkg.metadata.coverResourcePath)
        assertEquals(1, pkg.toc.size)
        assertEquals("Part 1", pkg.toc[0].title)
        assertEquals("Section 1.1", pkg.toc[0].children.single().title)
        assertEquals(1, pkg.toc[0].children.single().spineIndex)

        // Path traversal rejection and missing entry tolerance
        assertNull(EpubPathResolver.resolveRelative("EPUB/sub", "../../../../etc/passwd"))
        assertNull(EpubBookParser.readResource(file, "../../etc/passwd"))
        assertNull(EpubBookParser.readResource(file, "EPUB/missing.png"))
        assertNull(EpubBookParser.readChapterHtml(file, pkg, spineIndex = 99))
    }

    private fun createZip(name: String, entries: Map<String, ByteArray>): File {
        val file = tempFolder.newFile(name)
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            entries.forEach { (entryName, bytes) ->
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return file
    }
}
