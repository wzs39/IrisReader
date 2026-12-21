package com.iris.reader.feature.shelf.ingest

import com.iris.reader.core.model.Book
import com.iris.reader.core.model.BookCategory
import com.iris.reader.core.model.BookFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.Socket
import java.nio.charset.StandardCharsets

class LanIngestServerTest {

    private data class HttpResponse(val statusLine: String, val body: String)

    private fun sendRawHttp(
        port: Int,
        method: String,
        path: String,
        headers: Map<String, String> = emptyMap(),
        body: ByteArray = ByteArray(0),
        declaredContentLength: Long = body.size.toLong(),
    ): HttpResponse {
        Socket(InetAddress.getLoopbackAddress(), port).use { socket ->
            socket.soTimeout = 5000
            val out = socket.getOutputStream()
            val reqHeaders = buildString {
                append("$method $path HTTP/1.1\r\n")
                append("Host: 127.0.0.1:$port\r\n")
                append("Connection: close\r\n")
                if (declaredContentLength > 0L || method == "POST") {
                    append("Content-Length: $declaredContentLength\r\n")
                }
                headers.forEach { (k, v) -> append("$k: $v\r\n") }
                append("\r\n")
            }
            out.write(reqHeaders.toByteArray(StandardCharsets.ISO_8859_1))
            if (body.isNotEmpty()) {
                out.write(body)
            }
            out.flush()

            val input = BufferedInputStream(socket.getInputStream())
            val full = input.readBytes().toString(Charsets.UTF_8)
            val splitIdx = full.indexOf("\r\n\r\n")
            val head = if (splitIdx >= 0) full.substring(0, splitIdx) else full
            val respBody = if (splitIdx >= 0) full.substring(splitIdx + 4) else ""
            val statusLine = head.lineSequence().firstOrNull().orEmpty()
            return HttpResponse(statusLine, respBody)
        }
    }

    private fun fakeBook(title: String): Book = Book(
        id = "book-$title",
        fileFingerprint = "fp-$title",
        title = title,
        author = "",
        format = BookFormat.MARKDOWN,
        category = BookCategory.TEXTBOOK,
        sourceUri = "file:///tmp/$title.md",
        localCopyPath = "/tmp/$title.md",
        coverPath = null,
        dominantColorHex = null,
        emojiTags = emptyList(),
        progress = 0f,
        lastLocatorJson = null,
        totalReadingMillis = 0L,
        lastReadAt = null,
        addedAt = 1000L,
    )

    @Test
    fun servesWebUiEnforcesTokenHandlesUploadCapsBodyAndStopsCleanly() {
        var uploadedName: String? = null
        val server = LanIngestServer(
            onIngestText = { payload ->
                IngestResult(fakeBook(payload.title ?: "Untitled"), isUpdated = false)
            },
            onUploadFile = { fileName, _ ->
                uploadedName = fileName
                IngestResult(fakeBook(fileName), isUpdated = false)
            },
        )

        assertTrue(server.start(preferredPort = 0, bindAddress = InetAddress.getLoopbackAddress()))
        val port = server.state.value.port
        val token = server.state.value.token
        assertTrue(port > 0)
        assertEquals(6, token.length)

        try {
            // 1. GET / serves built-in web UI
            val uiResp = sendRawHttp(port, "GET", "/")
            assertTrue("Expected 200 but got ${uiResp.statusLine}", uiResp.statusLine.contains("200"))
            assertTrue(uiResp.body.contains("IrisReader 局域网接收台"))

            // 2. POST /api/v1/ingest with invalid token -> 401
            val wrongToken = if (token == "000000") "999999" else "000000"
            val jsonBytes = """{"title":"高数讲义","content":"# 极限"}""".toByteArray(Charsets.UTF_8)
            val unauth = sendRawHttp(
                port = port,
                method = "POST",
                path = "/api/v1/ingest",
                headers = mapOf("Content-Type" to "application/json", "X-Iris-Token" to wrongToken),
                body = jsonBytes,
            )
            assertTrue("Expected 401 but got ${unauth.statusLine}", unauth.statusLine.contains("401"))

            // 3. POST /api/v1/ingest with valid token -> 200 & increments receivedCount
            val ok = sendRawHttp(
                port = port,
                method = "POST",
                path = "/api/v1/ingest",
                headers = mapOf("Content-Type" to "application/json", "X-Iris-Token" to token),
                body = jsonBytes,
            )
            assertTrue("Expected 200 but got ${ok.statusLine}", ok.statusLine.contains("200"))
            assertTrue(ok.body.contains("高数讲义"))
            assertEquals(1, server.state.value.receivedCount)

            // 4. POST /api/v1/upload sanitizes traversal filename
            val uploadResp = sendRawHttp(
                port = port,
                method = "POST",
                path = "/api/v1/upload",
                headers = mapOf("X-Iris-Token" to token, "X-Iris-Filename" to "../evil.md"),
                body = "# test".toByteArray(Charsets.UTF_8),
            )
            assertTrue("Expected 200 but got ${uploadResp.statusLine}", uploadResp.statusLine.contains("200"))
            assertEquals("evil.md", uploadedName)
            assertEquals(2, server.state.value.receivedCount)

            // 5. Declared Content-Length > 10MB -> immediate 413 without buffering payload
            val tooLarge = sendRawHttp(
                port = port,
                method = "POST",
                path = "/api/v1/ingest",
                headers = mapOf("Content-Type" to "application/json", "X-Iris-Token" to token),
                body = ByteArray(0),
                declaredContentLength = LanIngestServer.MAX_BODY_BYTES + 1024L,
            )
            assertTrue("Expected 413 but got ${tooLarge.statusLine}", tooLarge.statusLine.contains("413"))
        } finally {
            server.stop()
        }

        assertFalse(server.state.value.isRunning)
    }
}
