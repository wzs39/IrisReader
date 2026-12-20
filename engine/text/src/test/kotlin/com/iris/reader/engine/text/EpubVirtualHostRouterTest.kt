package com.iris.reader.engine.text

import com.iris.reader.engine.text.epub.EpubRoute
import com.iris.reader.engine.text.epub.EpubVirtualHostRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubVirtualHostRouterTest {

    @Test
    fun allowsWhitelistedChapterFontAndBookRoutes() {
        val ch = EpubVirtualHostRouter.route("https", EpubVirtualHostRouter.VIRTUAL_HOST, "/chapter/12")
        assertEquals(EpubRoute.Chapter(12), ch)

        val font = EpubVirtualHostRouter.route("https", EpubVirtualHostRouter.VIRTUAL_HOST, "/fonts/LXGW.ttf")
        assertEquals(EpubRoute.Font("LXGW.ttf"), font)
        assertEquals("font/ttf", EpubVirtualHostRouter.fontMimeType("LXGW.ttf"))
        assertEquals("font/otf", EpubVirtualHostRouter.fontMimeType("Noto.otf"))

        val img = EpubVirtualHostRouter.route("https", EpubVirtualHostRouter.VIRTUAL_HOST, "/book/OEBPS/images/a%20b.png")
        assertEquals(EpubRoute.BookResource("OEBPS/images/a b.png"), img)
    }

    @Test
    fun blocksExternalHostsInvalidSchemesTraversalAndUnknownPaths() {
        val external = EpubVirtualHostRouter.route("https", "evil.example", "/chapter/0")
        assertTrue(external is EpubRoute.Blocked && external.statusCode == 403)

        val httpScheme = EpubVirtualHostRouter.route("http", EpubVirtualHostRouter.VIRTUAL_HOST, "/chapter/0")
        assertTrue(httpScheme is EpubRoute.Blocked)

        val fileScheme = EpubVirtualHostRouter.route("file", "", "/etc/passwd")
        assertTrue(fileScheme is EpubRoute.Blocked)

        val jsScheme = EpubVirtualHostRouter.route("javascript", "", "alert(1)")
        assertTrue(jsScheme is EpubRoute.Blocked)

        val traversal = EpubVirtualHostRouter.route("https", EpubVirtualHostRouter.VIRTUAL_HOST, "/book/../../etc/passwd")
        assertTrue(traversal is EpubRoute.Blocked)

        val encodedTraversal = EpubVirtualHostRouter.route("https", EpubVirtualHostRouter.VIRTUAL_HOST, "/fonts/%2e%2e/secret.ttf")
        assertTrue(encodedTraversal is EpubRoute.Blocked)

        val unknown = EpubVirtualHostRouter.route("https", EpubVirtualHostRouter.VIRTUAL_HOST, "/api/secret")
        assertTrue(unknown is EpubRoute.Blocked)
    }
}
