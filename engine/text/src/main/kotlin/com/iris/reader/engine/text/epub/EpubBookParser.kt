package com.iris.reader.engine.text.epub

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

object EpubPathResolver {

    fun splitHrefAndFragment(rawHref: String): Pair<String, String?> {
        val trimmed = rawHref.trim()
        val hashIdx = trimmed.indexOf('#')
        return if (hashIdx >= 0) {
            trimmed.substring(0, hashIdx) to trimmed.substring(hashIdx + 1).ifEmpty { null }
        } else {
            trimmed to null
        }
    }

    /**
     * Resolves [rawHref] relative to [baseDir] inside an EPUB archive.
     * Decodes percent-encoding safely while preserving literal `+` characters,
     * normalizes separators and `.`/`..`, and returns `null` if path traversal escapes root.
     */
    fun resolveRelative(baseDir: String, rawHref: String): String? {
        val (pathPart, _) = splitHrefAndFragment(rawHref)
        val decoded = decodePercentPreservingPlus(pathPart)
            .replace('\\', '/')
            .trim()
        if (decoded.isEmpty()) return null
        if (decoded.contains('\u0000')) return null
        if (decoded.startsWith("http://", ignoreCase = true) ||
            decoded.startsWith("https://", ignoreCase = true) ||
            decoded.startsWith("data:", ignoreCase = true) ||
            decoded.startsWith("javascript:", ignoreCase = true)
        ) {
            return null
        }

        val combined = if (decoded.startsWith("/") || baseDir.isBlank()) {
            decoded.trimStart('/')
        } else {
            "${baseDir.replace('\\', '/').trim('/')}/$decoded"
        }

        val segments = ArrayDeque<String>()
        for (segment in combined.split('/')) {
            when (segment) {
                "", "." -> continue
                ".." -> {
                    if (segments.isEmpty()) return null
                    segments.removeLast()
                }
                else -> segments.addLast(segment)
            }
        }
        return if (segments.isEmpty()) null else segments.joinToString("/")
    }

    fun parentDir(path: String): String = path.substringBeforeLast('/', missingDelimiterValue = "")

    private fun decodePercentPreservingPlus(raw: String): String {
        val safe = raw.replace("+", "%2B")
        return runCatching { URLDecoder.decode(safe, StandardCharsets.UTF_8.name()) }
            .getOrDefault(raw)
    }
}

object EpubBookParser {
    private const val MAX_RESOURCE_BYTES: Int = 16 * 1024 * 1024

    fun parse(file: File): EpubBookPackage {
        ZipFile(file).use { zip ->
            val opfPath = findOpfPath(zip)
                ?: throw IllegalArgumentException("Invalid EPUB: missing OPF package file")
            val opfEntry = findEntry(zip, opfPath)
                ?: throw IllegalArgumentException("Invalid EPUB: OPF entry not readable ($opfPath)")
            val opfXml = readEntryText(zip, opfEntry)
            val opfDoc = Jsoup.parse(opfXml, "", Parser.xmlParser())
            val opfDir = EpubPathResolver.parentDir(opfPath)

            val manifest = parseManifest(opfDoc, opfDir)
            val spine = parseSpine(opfDoc, manifest)
            val spineIndexByPath = spine.associate { it.resourcePath to it.index }

            val metadata = parseMetadata(
                opfDoc = opfDoc,
                manifest = manifest,
                fallbackTitle = file.nameWithoutExtension,
            )

            val toc = parseToc(
                zip = zip,
                opfDoc = opfDoc,
                manifest = manifest,
                spine = spine,
                spineIndexByPath = spineIndexByPath,
            )

            return EpubBookPackage(
                metadata = metadata,
                opfPath = opfPath,
                manifest = manifest,
                spine = spine,
                toc = toc,
            )
        }
    }

    fun readChapterHtml(
        file: File,
        pkg: EpubBookPackage,
        spineIndex: Int,
    ): String? {
        val item = pkg.spine.getOrNull(spineIndex) ?: return null
        val resource = readResource(file, item.resourcePath, item.mediaType) ?: return null
        return String(resource.bytes, StandardCharsets.UTF_8)
    }

    fun readResource(
        file: File,
        resourcePath: String,
        fallbackMediaType: String? = null,
    ): EpubResource? {
        val safePath = EpubPathResolver.resolveRelative("", resourcePath) ?: return null
        return runCatching {
            ZipFile(file).use { zip ->
                val entry = findEntry(zip, safePath) ?: return@use null
                val bytes = readEntryBytesCapped(zip, entry, MAX_RESOURCE_BYTES) ?: return@use null
                EpubResource(
                    path = safePath,
                    mediaType = fallbackMediaType ?: guessMediaType(safePath),
                    bytes = bytes,
                )
            }
        }.getOrNull()
    }

    private fun findOpfPath(zip: ZipFile): String? {
        val containerEntry = findEntry(zip, "META-INF/container.xml")
        if (containerEntry != null) {
            val containerXml = runCatching { readEntryText(zip, containerEntry) }.getOrNull()
            if (!containerXml.isNullOrBlank()) {
                val doc = Jsoup.parse(containerXml, "", Parser.xmlParser())
                val rootFile = doc.selectFirst("rootfile[full-path]")
                val rawPath = rootFile?.attr("full-path")?.trim()
                if (!rawPath.isNullOrEmpty()) {
                    return EpubPathResolver.resolveRelative("", rawPath)
                }
            }
        }
        return zip.entries().asSequence()
            .firstOrNull { !it.isDirectory && it.name.lowercase().endsWith(".opf") }
            ?.name
    }

    private fun parseMetadata(
        opfDoc: Document,
        manifest: Map<String, EpubManifestItem>,
        fallbackTitle: String,
    ): EpubMetadata {
        val title = firstTextByLocalName(opfDoc, "title")?.ifBlank { null } ?: fallbackTitle
        val author = firstTextByLocalName(opfDoc, "creator").orEmpty()
        val language = firstTextByLocalName(opfDoc, "language").orEmpty()

        // Cover lookup: EPUB 3 cover-image property -> EPUB 2 meta[name=cover] -> image matching "cover"
        val epub3Cover = manifest.values.firstOrNull { item ->
            item.properties.split(Regex("\\s+")).any { it.equals("cover-image", ignoreCase = true) }
        }?.resourcePath

        val epub2CoverId = opfDoc.allElements
            .firstOrNull { it.localName().equals("meta", ignoreCase = true) && it.attr("name").equals("cover", ignoreCase = true) }
            ?.attr("content")
            ?.trim()
        val epub2Cover = epub2CoverId?.let { manifest[it]?.resourcePath }

        val heuristicCover = manifest.values.firstOrNull { item ->
            item.mediaType.startsWith("image/", ignoreCase = true) &&
                item.resourcePath.substringAfterLast('/').lowercase().contains("cover")
        }?.resourcePath

        return EpubMetadata(
            title = title,
            author = author,
            language = language,
            coverResourcePath = epub3Cover ?: epub2Cover ?: heuristicCover,
        )
    }

    private fun parseManifest(opfDoc: Document, opfDir: String): Map<String, EpubManifestItem> {
        val map = LinkedHashMap<String, EpubManifestItem>()
        for (el in opfDoc.allElements) {
            if (!el.localName().equals("item", ignoreCase = true)) continue
            val id = el.attr("id").trim()
            val href = el.attr("href").trim()
            if (id.isEmpty() || href.isEmpty()) continue
            val resolvedPath = EpubPathResolver.resolveRelative(opfDir, href) ?: continue
            val mediaType = el.attr("media-type").trim().ifEmpty { guessMediaType(resolvedPath) }
            val properties = el.attr("properties").trim()
            map[id] = EpubManifestItem(
                id = id,
                resourcePath = resolvedPath,
                mediaType = mediaType,
                properties = properties,
            )
        }
        return map
    }

    private fun parseSpine(
        opfDoc: Document,
        manifest: Map<String, EpubManifestItem>,
    ): List<EpubSpineItem> {
        val spineEl = opfDoc.allElements.firstOrNull { it.localName().equals("spine", ignoreCase = true) }
            ?: return emptyList()
        val items = ArrayList<EpubSpineItem>()
        for (el in spineEl.children()) {
            if (!el.localName().equals("itemref", ignoreCase = true)) continue
            val idRef = el.attr("idref").trim()
            val manifestItem = manifest[idRef] ?: continue
            if (el.attr("linear").equals("no", ignoreCase = true)) continue
            items.add(
                EpubSpineItem(
                    index = items.size,
                    idRef = idRef,
                    resourcePath = manifestItem.resourcePath,
                    mediaType = manifestItem.mediaType,
                ),
            )
        }
        return items
    }

    private fun parseToc(
        zip: ZipFile,
        opfDoc: Document,
        manifest: Map<String, EpubManifestItem>,
        spine: List<EpubSpineItem>,
        spineIndexByPath: Map<String, Int>,
    ): List<EpubTocItem> {
        // 1. Prefer EPUB 3 nav.xhtml
        val navItem = manifest.values.firstOrNull { item ->
            item.properties.split(Regex("\\s+")).any { it.equals("nav", ignoreCase = true) }
        }
        if (navItem != null) {
            val navEntry = findEntry(zip, navItem.resourcePath)
            if (navEntry != null) {
                val navHtml = runCatching { readEntryText(zip, navEntry) }.getOrNull()
                if (!navHtml.isNullOrBlank()) {
                    val parsed = parseEpub3Nav(navHtml, navItem.resourcePath, spineIndexByPath)
                    if (parsed.isNotEmpty()) return parsed
                }
            }
        }

        // 2. Fallback to EPUB 2 toc.ncx
        val spineTocId = opfDoc.allElements
            .firstOrNull { it.localName().equals("spine", ignoreCase = true) }
            ?.attr("toc")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val ncxItem = spineTocId?.let { manifest[it] }
            ?: manifest.values.firstOrNull {
                it.mediaType.equals("application/x-dtbncx+xml", ignoreCase = true) ||
                    it.resourcePath.lowercase().endsWith(".ncx")
            }
        if (ncxItem != null) {
            val ncxEntry = findEntry(zip, ncxItem.resourcePath)
            if (ncxEntry != null) {
                val ncxXml = runCatching { readEntryText(zip, ncxEntry) }.getOrNull()
                if (!ncxXml.isNullOrBlank()) {
                    val parsed = parseEpub2Ncx(ncxXml, ncxItem.resourcePath, spineIndexByPath)
                    if (parsed.isNotEmpty()) return parsed
                }
            }
        }

        // 3. Final fallback: flat spine TOC
        return spine.mapIndexed { idx, item ->
            EpubTocItem(
                title = "第 ${idx + 1} 节",
                resourcePath = item.resourcePath,
                spineIndex = item.index,
            )
        }
    }

    private fun parseEpub3Nav(
        navHtml: String,
        navResourcePath: String,
        spineIndexByPath: Map<String, Int>,
    ): List<EpubTocItem> {
        val doc = Jsoup.parse(navHtml, "", Parser.xmlParser())
        val navDir = EpubPathResolver.parentDir(navResourcePath)
        val tocNav = doc.allElements.firstOrNull { el ->
            el.localName().equals("nav", ignoreCase = true) && (
                el.attr("epub:type").equals("toc", ignoreCase = true) ||
                    el.attr("type").equals("toc", ignoreCase = true) ||
                    el.attr("role").equals("doc-toc", ignoreCase = true)
                )
        } ?: doc.allElements.firstOrNull { it.localName().equals("nav", ignoreCase = true) }
            ?: return emptyList()

        val rootOl = tocNav.children().firstOrNull { it.localName().equals("ol", ignoreCase = true) }
            ?: return emptyList()
        return parseNavOl(rootOl, navDir, spineIndexByPath)
    }

    private fun parseNavOl(
        ol: Element,
        navDir: String,
        spineIndexByPath: Map<String, Int>,
    ): List<EpubTocItem> {
        val items = ArrayList<EpubTocItem>()
        for (li in ol.children()) {
            if (!li.localName().equals("li", ignoreCase = true)) continue
            val link = li.children().firstOrNull { it.localName().equals("a", ignoreCase = true) }
            val labelEl = link ?: li.children().firstOrNull { it.localName().equals("span", ignoreCase = true) }
            val title = labelEl?.text()?.trim().orEmpty()
            val rawHref = link?.attr("href")?.trim().orEmpty()

            val (_, fragment) = EpubPathResolver.splitHrefAndFragment(rawHref)
            val resolvedPath = if (rawHref.isNotEmpty()) {
                EpubPathResolver.resolveRelative(navDir, rawHref)
            } else {
                null
            }

            val childOl = li.children().firstOrNull { it.localName().equals("ol", ignoreCase = true) }
            val children = childOl?.let { parseNavOl(it, navDir, spineIndexByPath) } ?: emptyList()

            if (title.isEmpty() && children.isEmpty()) continue
            val finalPath = resolvedPath ?: children.firstOrNull()?.resourcePath.orEmpty()
            if (finalPath.isEmpty() && children.isEmpty()) continue

            items.add(
                EpubTocItem(
                    title = title.ifEmpty { "未命名章节" },
                    resourcePath = finalPath,
                    fragment = fragment,
                    spineIndex = spineIndexByPath[finalPath],
                    children = children,
                ),
            )
        }
        return items
    }

    private fun parseEpub2Ncx(
        ncxXml: String,
        ncxResourcePath: String,
        spineIndexByPath: Map<String, Int>,
    ): List<EpubTocItem> {
        val doc = Jsoup.parse(ncxXml, "", Parser.xmlParser())
        val ncxDir = EpubPathResolver.parentDir(ncxResourcePath)
        val navMap = doc.allElements.firstOrNull { it.localName().equals("navMap", ignoreCase = true) }
            ?: return emptyList()
        return parseNavPoints(navMap, ncxDir, spineIndexByPath)
    }

    private fun parseNavPoints(
        parent: Element,
        ncxDir: String,
        spineIndexByPath: Map<String, Int>,
    ): List<EpubTocItem> {
        val items = ArrayList<EpubTocItem>()
        for (el in parent.children()) {
            if (!el.localName().equals("navPoint", ignoreCase = true)) continue
            val navLabel = el.children().firstOrNull { it.localName().equals("navLabel", ignoreCase = true) }
            val title = navLabel?.children()
                ?.firstOrNull { it.localName().equals("text", ignoreCase = true) }
                ?.text()
                ?.trim()
                .orEmpty()
            val contentEl = el.children().firstOrNull { it.localName().equals("content", ignoreCase = true) }
            val rawSrc = contentEl?.attr("src")?.trim().orEmpty()
            val (_, fragment) = EpubPathResolver.splitHrefAndFragment(rawSrc)
            val resolvedPath = if (rawSrc.isNotEmpty()) {
                EpubPathResolver.resolveRelative(ncxDir, rawSrc)
            } else {
                null
            }
            val children = parseNavPoints(el, ncxDir, spineIndexByPath)
            if (resolvedPath == null && children.isEmpty()) continue
            val finalPath = resolvedPath ?: children.firstOrNull()?.resourcePath.orEmpty()
            items.add(
                EpubTocItem(
                    title = title.ifEmpty { "未命名章节" },
                    resourcePath = finalPath,
                    fragment = fragment,
                    spineIndex = spineIndexByPath[finalPath],
                    children = children,
                ),
            )
        }
        return items
    }

    private fun firstTextByLocalName(doc: Document, localName: String): String? =
        doc.allElements
            .firstOrNull { it.localName().equals(localName, ignoreCase = true) && it.text().isNotBlank() }
            ?.text()
            ?.trim()

    private fun findEntry(zip: ZipFile, normalizedPath: String): ZipEntry? {
        zip.getEntry(normalizedPath)?.let { return it }
        return zip.entries().asSequence().firstOrNull { entry ->
            entry.name.replace('\\', '/').equals(normalizedPath, ignoreCase = true)
        }
    }

    private fun readEntryText(zip: ZipFile, entry: ZipEntry): String {
        val bytes = readEntryBytesCapped(zip, entry, MAX_RESOURCE_BYTES)
            ?: throw IllegalStateException("Entry exceeds size cap: ${entry.name}")
        return String(bytes, StandardCharsets.UTF_8)
    }

    private fun readEntryBytesCapped(zip: ZipFile, entry: ZipEntry, maxBytes: Int): ByteArray? {
        zip.getInputStream(entry).use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) return null
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    private fun guessMediaType(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "xhtml", "html", "htm" -> "application/xhtml+xml"
        "css" -> "text/css"
        "svg" -> "image/svg+xml"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ncx" -> "application/x-dtbncx+xml"
        else -> "application/octet-stream"
    }

    private fun Element.localName(): String {
        val name = tagName()
        val colonIdx = name.indexOf(':')
        return if (colonIdx >= 0) name.substring(colonIdx + 1) else name
    }
}
