package com.iris.reader.feature.shelf.ingest

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom

data class LanServerState(
    val isRunning: Boolean = false,
    val hostIp: String = "127.0.0.1",
    val port: Int = 0,
    val token: String = "",
    val receivedCount: Int = 0,
    val lastReceivedTitle: String? = null,
    val errorMessage: String? = null,
) {
    val baseUrl: String
        get() = if (port > 0) "http://$hostIp:$port" else ""
}

@Serializable
data class LanIngestJsonPayload(
    val title: String? = null,
    val format: String? = null,
    val slug: String? = null,
    val tags: List<String> = emptyList(),
    val author: String? = null,
    val category: String? = null,
    val content: String = "",
)

@Serializable
data class LanIngestResponseDto(
    val ok: Boolean,
    val bookId: String? = null,
    val title: String? = null,
    val updated: Boolean = false,
    val error: String? = null,
)

class LanIngestServer(
    private val onIngestText: suspend (LanIngestJsonPayload) -> IngestResult,
    private val onUploadFile: suspend (fileName: String, bytes: ByteArray) -> IngestResult,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val random = SecureRandom()

    private val _state = MutableStateFlow(LanServerState(token = generatePin()))
    val state: StateFlow<LanServerState> = _state.asStateFlow()

    @Volatile
    private var serverSocket: ServerSocket? = null
    private var serverScope: CoroutineScope? = null
    private var acceptJob: Job? = null

    @Synchronized
    fun start(
        preferredPort: Int = DEFAULT_PORT,
        bindAddress: InetAddress? = null,
    ): Boolean {
        if (_state.value.isRunning && serverSocket != null) return true
        stop()

        val socket = openServerSocket(preferredPort, bindAddress)
        if (socket == null) {
            _state.update { it.copy(isRunning = false, errorMessage = "无法绑定局域网端口") }
            return false
        }

        val token = generatePin()
        val hostIp = if (bindAddress != null && bindAddress.isLoopbackAddress) {
            "127.0.0.1"
        } else {
            detectLocalIpv4()
        }

        serverSocket = socket
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        serverScope = scope

        _state.value = LanServerState(
            isRunning = true,
            hostIp = hostIp,
            port = socket.localPort,
            token = token,
            receivedCount = 0,
            lastReceivedTitle = null,
            errorMessage = null,
        )

        acceptJob = scope.launch {
            while (isActive && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    if (socket.isClosed) break
                    continue
                }
                scope.launch {
                    handleClient(client)
                }
            }
        }
        return true
    }

    @Synchronized
    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverScope?.cancel()
        serverScope = null
        _state.update { it.copy(isRunning = false, port = 0) }
    }

    fun refreshToken(): String {
        val next = generatePin()
        _state.update { it.copy(token = next) }
        return next
    }

    private suspend fun handleClient(client: Socket) {
        client.use { socket ->
            socket.soTimeout = SOCKET_TIMEOUT_MS
            val input = BufferedInputStream(socket.getInputStream())
            val output = socket.getOutputStream()

            val headerBytes = readHeaderBytes(input) ?: return
            val headerText = String(headerBytes, StandardCharsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            if (lines.isEmpty()) return

            val requestParts = lines[0].trim().split(' ')
            if (requestParts.size < 2) {
                writeJson(output, 400, "Bad Request", LanIngestResponseDto(ok = false, error = "Invalid request line"))
                return
            }

            val method = requestParts[0].uppercase()
            val rawPath = requestParts[1].substringBefore('?')
            val headers = HashMap<String, String>()
            for (i in 1 until lines.size) {
                val line = lines[i]
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val contentLength = headers["content-length"]?.let { rawLen ->
                val parsed = rawLen.toLongOrNull()
                if (parsed == null || parsed < 0L) {
                    writeJson(output, 400, "Bad Request", LanIngestResponseDto(ok = false, error = "Invalid Content-Length"))
                    return
                }
                parsed
            } ?: 0L

            if (contentLength > MAX_BODY_BYTES) {
                writeJson(
                    output,
                    413,
                    "Payload Too Large",
                    LanIngestResponseDto(ok = false, error = "Body exceeds 10MB limit"),
                )
                return
            }

            when {
                method == "GET" && rawPath == "/" -> {
                    writeHtml(output, 200, "OK", BUILT_IN_WEB_UI)
                }

                method == "GET" && rawPath == "/health" -> {
                    writeRaw(output, 200, "OK", "application/json; charset=utf-8", """{"ok":true}""".toByteArray(Charsets.UTF_8))
                }

                method == "POST" && rawPath == "/api/v1/ingest" -> {
                    if (!verifyToken(headers["x-iris-token"])) {
                        writeJson(output, 401, "Unauthorized", LanIngestResponseDto(ok = false, error = "Invalid or missing X-Iris-Token"))
                        return
                    }
                    val body = readExactBytes(input, contentLength.toInt())
                    if (body == null) {
                        writeJson(output, 400, "Bad Request", LanIngestResponseDto(ok = false, error = "Incomplete body"))
                        return
                    }
                    val payload = runCatching {
                        json.decodeFromString<LanIngestJsonPayload>(body.toString(Charsets.UTF_8))
                    }.getOrElse {
                        writeJson(output, 400, "Bad Request", LanIngestResponseDto(ok = false, error = "Invalid JSON payload"))
                        return
                    }
                    if (payload.content.isBlank()) {
                        writeJson(output, 400, "Bad Request", LanIngestResponseDto(ok = false, error = "Content is blank"))
                        return
                    }
                    val result = runCatching { onIngestText(payload) }
                    result.onSuccess { res ->
                        _state.update {
                            it.copy(
                                receivedCount = it.receivedCount + 1,
                                lastReceivedTitle = res.book.title,
                                errorMessage = null,
                            )
                        }
                        writeJson(
                            output,
                            200,
                            "OK",
                            LanIngestResponseDto(
                                ok = true,
                                bookId = res.book.id,
                                title = res.book.title,
                                updated = res.isUpdated,
                            ),
                        )
                    }.onFailure { err ->
                        writeJson(
                            output,
                            400,
                            "Bad Request",
                            LanIngestResponseDto(ok = false, error = err.message ?: "Ingest failed"),
                        )
                    }
                }

                method == "POST" && rawPath == "/api/v1/upload" -> {
                    if (!verifyToken(headers["x-iris-token"])) {
                        writeJson(output, 401, "Unauthorized", LanIngestResponseDto(ok = false, error = "Invalid or missing X-Iris-Token"))
                        return
                    }
                    val body = readExactBytes(input, contentLength.toInt())
                    if (body == null) {
                        writeJson(output, 400, "Bad Request", LanIngestResponseDto(ok = false, error = "Incomplete body"))
                        return
                    }
                    val rawFileName = headers["x-iris-filename"].orEmpty()
                    val decodedName = runCatching {
                        URLDecoder.decode(rawFileName.replace("+", "%2B"), StandardCharsets.UTF_8.name())
                    }.getOrDefault(rawFileName)
                    val safeName = DocumentIngestHelper.sanitizeFileName(decodedName, "md")
                    val result = runCatching { onUploadFile(safeName, body) }
                    result.onSuccess { res ->
                        _state.update {
                            it.copy(
                                receivedCount = it.receivedCount + 1,
                                lastReceivedTitle = res.book.title,
                                errorMessage = null,
                            )
                        }
                        writeJson(
                            output,
                            200,
                            "OK",
                            LanIngestResponseDto(
                                ok = true,
                                bookId = res.book.id,
                                title = res.book.title,
                                updated = res.isUpdated,
                            ),
                        )
                    }.onFailure { err ->
                        writeJson(
                            output,
                            400,
                            "Bad Request",
                            LanIngestResponseDto(ok = false, error = err.message ?: "Upload failed"),
                        )
                    }
                }

                rawPath == "/api/v1/ingest" || rawPath == "/api/v1/upload" -> {
                    writeJson(output, 405, "Method Not Allowed", LanIngestResponseDto(ok = false, error = "Method not allowed"))
                }

                else -> {
                    writeJson(output, 404, "Not Found", LanIngestResponseDto(ok = false, error = "Not found"))
                }
            }
        }
    }

    private fun verifyToken(provided: String?): Boolean {
        val expected = _state.value.token
        if (provided.isNullOrBlank() || expected.isBlank()) return false
        return MessageDigest.isEqual(
            provided.trim().toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8),
        )
    }

    private fun readHeaderBytes(input: BufferedInputStream): ByteArray? {
        val out = ByteArrayOutputStream(512)
        var stateMatch = 0
        while (out.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            out.write(b)
            stateMatch = when (stateMatch) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) return out.toByteArray() else if (b == '\r'.code) 1 else 0
                else -> 0
            }
        }
        return null
    }

    private fun readExactBytes(input: BufferedInputStream, length: Int): ByteArray? {
        if (length == 0) return ByteArray(0)
        val buffer = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = try {
                input.read(buffer, offset, length - offset)
            } catch (_: EOFException) {
                return null
            }
            if (read == -1) return null
            offset += read
        }
        return buffer
    }

    private fun writeJson(output: OutputStream, code: Int, reason: String, dto: LanIngestResponseDto) {
        val payload = json.encodeToString(dto).toByteArray(Charsets.UTF_8)
        writeRaw(output, code, reason, "application/json; charset=utf-8", payload)
    }

    private fun writeHtml(output: OutputStream, code: Int, reason: String, html: String) {
        writeRaw(output, code, reason, "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
    }

    private fun writeRaw(
        output: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: ByteArray,
    ) {
        val headers = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Connection: close\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("\r\n")
        }.toByteArray(StandardCharsets.ISO_8859_1)
        runCatching {
            output.write(headers)
            output.write(body)
            output.flush()
        }
    }

    private fun openServerSocket(preferredPort: Int, bindAddress: InetAddress?): ServerSocket? {
        if (preferredPort == 0) {
            return runCatching { ServerSocket(0, 16, bindAddress) }.getOrNull()
        }
        for (port in preferredPort..(preferredPort + 10)) {
            val s = runCatching { ServerSocket(port, 16, bindAddress) }.getOrNull()
            if (s != null) return s
        }
        return runCatching { ServerSocket(0, 16, bindAddress) }.getOrNull()
    }

    private fun generatePin(): String = "%06d".format(random.nextInt(1_000_000))

    private fun detectLocalIpv4(): String {
        val fallback = "127.0.0.1"
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return fallback
        var candidate: String? = null
        while (interfaces.hasMoreElements()) {
            val ni = interfaces.nextElement()
            if (!runCatching { ni.isUp && !ni.isLoopback }.getOrDefault(false)) continue
            val addrs = ni.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    val host = addr.hostAddress ?: continue
                    if (addr.isSiteLocalAddress) return host
                    if (candidate == null) candidate = host
                }
            }
        }
        return candidate ?: fallback
    }

    companion object {
        const val DEFAULT_PORT: Int = 8765
        const val MAX_BODY_BYTES: Long = 10L * 1024L * 1024L
        private const val MAX_HEADER_BYTES: Int = 32 * 1024
        private const val SOCKET_TIMEOUT_MS: Int = 10_000

        private val BUILT_IN_WEB_UI: String = """
            <!DOCTYPE html>
            <html lang="zh-CN">
            <head>
            <meta charset="utf-8" />
            <meta name="viewport" content="width=device-width,initial-scale=1" />
            <title>IrisReader 局域网传书 &amp; AI 推送</title>
            <style>
            *{box-sizing:border-box}
            body{margin:0;padding:24px;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;background:#F6F8FC;color:#18191C}
            .card{max-width:680px;margin:0 auto;background:#fff;border:1px solid #EDF0F7;border-radius:20px;padding:20px;box-shadow:0 4px 20px rgba(15,23,42,.05)}
            h1{font-size:20px;margin:0 0 6px}
            p.sub{margin:0 0 18px;font-size:13px;color:#848A99}
            label{display:block;font-size:13px;font-weight:600;margin:12px 0 6px}
            input,select,textarea{width:100%;padding:10px 12px;border:1px solid #DCE1EC;border-radius:12px;font-size:14px;background:#FAFBFD}
            textarea{min-height:180px;font-family:ui-monospace,Consolas,monospace}
            .row{display:grid;grid-template-columns:1fr 1fr;gap:10px}
            button{margin-top:14px;width:100%;padding:12px;border:none;border-radius:999px;background:#3B82F6;color:#fff;font-weight:700;font-size:14px;cursor:pointer}
            .drop{margin-top:18px;padding:20px;border:1.5px dashed #B8C4DC;border-radius:14px;text-align:center;color:#64748B;cursor:pointer}
            #msg{margin-top:14px;font-size:13px;font-weight:600}
            </style>
            </head>
            <body>
            <div class="card">
            <h1>IrisReader 局域网接收台</h1>
            <p class="sub">输入手机上显示的 6 位 PIN 码，即可直接推送 Markdown 讲义、单文件 HTML 或电子书。</p>
            <label>6 位安全 PIN 码</label>
            <input id="pin" inputmode="numeric" maxlength="6" placeholder="例如 482910" />
            <div class="row">
            <div><label>标题（可选）</label><input id="title" placeholder="自动识别" /></div>
            <div><label>slug（可选，同 ID 覆盖更新）</label><input id="slug" placeholder="linear-algebra-01" /></div>
            </div>
            <label>内容（Markdown 或单文件 HTML）</label>
            <textarea id="content" placeholder="在此粘贴 AI 生成的 Markdown 或 HTML..."></textarea>
            <button onclick="sendText()">推送至 IrisReader 书架</button>
            <div class="drop" id="drop" onclick="document.getElementById('file').click()">点击或拖拽上传文件（.md / .html / .txt / .epub / .pdf / .cbz）</div>
            <input id="file" type="file" style="display:none" onchange="sendFile(this.files[0])" />
            <div id="msg"></div>
            </div>
            <script>
            function show(t,ok){var m=document.getElementById('msg');m.textContent=t;m.style.color=ok?'#059669':'#DC2626';}
            async function sendText(){
              var pin=document.getElementById('pin').value.trim();
              var body={title:document.getElementById('title').value.trim()||null,slug:document.getElementById('slug').value.trim()||null,content:document.getElementById('content').value};
              try{
                var r=await fetch('/api/v1/ingest',{method:'POST',headers:{'Content-Type':'application/json','X-Iris-Token':pin},body:JSON.stringify(body)});
                var j=await r.json();
                show(r.ok?(j.updated?'已热更新：《'+j.title+'》':'已导入：《'+j.title+'》'):('失败：'+(j.error||r.status)),r.ok);
              }catch(e){show('网络异常：'+e,false);}
            }
            async function sendFile(f){
              if(!f)return;
              var pin=document.getElementById('pin').value.trim();
              try{
                var r=await fetch('/api/v1/upload',{method:'POST',headers:{'X-Iris-Token':pin,'X-Iris-Filename':encodeURIComponent(f.name)},body:f});
                var j=await r.json();
                show(r.ok?('已上传：《'+j.title+'》'):('失败：'+(j.error||r.status)),r.ok);
              }catch(e){show('上传异常：'+e,false);}
            }
            var dz=document.getElementById('drop');
            dz.ondragover=function(e){e.preventDefault();};
            dz.ondrop=function(e){e.preventDefault();sendFile(e.dataTransfer.files[0]);};
            </script>
            </body>
            </html>
        """.trimIndent()
    }
}
