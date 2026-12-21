package com.iris.reader.engine.text.epub

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

sealed interface EpubRoute {
    data class Chapter(val spineIndex: Int) : EpubRoute
    data class Font(val fileName: String) : EpubRoute
    data class WebLib(val assetName: String) : EpubRoute
    data class BookResource(val normalizedPath: String) : EpubRoute
    data class Blocked(val statusCode: Int = 403, val reason: String) : EpubRoute
}

object EpubVirtualHostRouter {
    const val VIRTUAL_HOST: String = EpubCssSanitizer.LOCAL_VIRTUAL_HOST
    const val ORIGIN: String = "https://$VIRTUAL_HOST"

    private val SAFE_WEB_LIB_NAME = Regex("^[A-Za-z0-9._-]+$")

    fun chapterUrl(spineIndex: Int): String = "$ORIGIN/chapter/$spineIndex"
    fun fontUrl(fileName: String): String = "$ORIGIN/fonts/$fileName"
    fun webLibUrl(assetName: String): String = "$ORIGIN/libs/$assetName"
    fun bookResourceUrl(normalizedPath: String): String = "$ORIGIN/book/${normalizedPath.trimStart('/')}"

    fun routeUri(uri: Uri): EpubRoute = route(
        scheme = uri.scheme,
        host = uri.host,
        rawPath = uri.encodedPath,
    )

    fun route(
        scheme: String?,
        host: String?,
        rawPath: String?,
    ): EpubRoute {
        if (!"https".equals(scheme, ignoreCase = true)) {
            return EpubRoute.Blocked(reason = "Unsupported scheme: $scheme")
        }
        if (!VIRTUAL_HOST.equals(host, ignoreCase = true)) {
            return EpubRoute.Blocked(reason = "Disallowed host: $host")
        }
        if (rawPath.isNullOrBlank()) {
            return EpubRoute.Blocked(reason = "Empty path")
        }
        if (rawPath.contains("..") || rawPath.contains('\\') || rawPath.contains('\u0000')) {
            return EpubRoute.Blocked(reason = "Traversal attempt rejected")
        }

        val decodedPath = runCatching {
            URLDecoder.decode(rawPath.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        }.getOrNull() ?: return EpubRoute.Blocked(reason = "Malformed percent-encoding")

        if (decodedPath.contains("..") || decodedPath.contains('\\') || decodedPath.contains('\u0000')) {
            return EpubRoute.Blocked(reason = "Traversal attempt rejected after decode")
        }

        return when {
            decodedPath.startsWith("/chapter/") -> {
                val indexStr = decodedPath.removePrefix("/chapter/")
                val index = indexStr.toIntOrNull()
                if (index != null && index >= 0 && indexStr.all { it.isDigit() }) {
                    EpubRoute.Chapter(index)
                } else {
                    EpubRoute.Blocked(reason = "Invalid chapter index: $indexStr")
                }
            }

            decodedPath.startsWith("/fonts/") -> {
                val fileName = decodedPath.removePrefix("/fonts/")
                if (fileName.isNotEmpty() && !fileName.contains('/') && !fileName.contains("..")) {
                    EpubRoute.Font(fileName)
                } else {
                    EpubRoute.Blocked(reason = "Invalid font path: $fileName")
                }
            }

            decodedPath.startsWith("/libs/") -> {
                val assetName = decodedPath.removePrefix("/libs/")
                if (
                    assetName.isNotEmpty() &&
                    !assetName.contains('/') &&
                    !assetName.contains('\\') &&
                    !assetName.contains("..") &&
                    SAFE_WEB_LIB_NAME.matches(assetName)
                ) {
                    EpubRoute.WebLib(assetName)
                } else {
                    EpubRoute.Blocked(reason = "Invalid web lib path: $assetName")
                }
            }

            decodedPath.startsWith("/book/") -> {
                val subPath = decodedPath.removePrefix("/book/")
                val normalized = EpubPathResolver.resolveRelative("", subPath)
                if (normalized != null) {
                    EpubRoute.BookResource(normalized)
                } else {
                    EpubRoute.Blocked(reason = "Invalid book resource path: $subPath")
                }
            }

            else -> EpubRoute.Blocked(reason = "Unknown route: $decodedPath")
        }
    }

    fun fontMimeType(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "ttc" -> "font/collection"
        "woff2" -> "font/woff2"
        "woff" -> "font/woff"
        else -> "application/octet-stream"
    }

    fun webLibMimeType(assetName: String): String = when (assetName.substringAfterLast('.', "").lowercase()) {
        "css" -> "text/css"
        "js", "mjs" -> "application/javascript"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "woff2" -> "font/woff2"
        "woff" -> "font/woff"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        else -> "application/octet-stream"
    }

    fun createForbiddenResponse(reason: String = "Forbidden"): WebResourceResponse =
        WebResourceResponse(
            "text/plain",
            "UTF-8",
            403,
            reason.take(40).ifBlank { "Forbidden" },
            emptyMap(),
            ByteArrayInputStream(ByteArray(0)),
        )
}
