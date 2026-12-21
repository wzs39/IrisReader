package com.iris.reader.engine.text.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.iris.reader.core.model.PageTurnMode
import com.iris.reader.core.model.TextLocator
import com.iris.reader.core.model.WordTapEvent
import com.iris.reader.core.ui.theme.LocalEInkMode
import com.iris.reader.engine.text.epub.EpubPathResolver
import com.iris.reader.engine.text.epub.EpubResource
import com.iris.reader.engine.text.epub.EpubRoute
import com.iris.reader.engine.text.epub.EpubVirtualHostRouter
import com.iris.reader.core.ui.reader.PageTurnDirection
import kotlinx.coroutines.flow.Flow
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.nio.charset.StandardCharsets

private const val JS_BRIDGE_NAME = "IrisEpubBridge"

private class IrisEpubBridge(
    private val onProgress: (ratio: Float, charOffset: Int, snippet: String) -> Unit,
    private val onWord: (word: String, sentence: String, charOffset: Int, normX: Float, normY: Float) -> Unit,
    private val onCenter: () -> Unit,
    private val onTurnPage: (direction: Int) -> Unit,
) {
    @JavascriptInterface
    fun onProgressChanged(ratio: Float, charOffset: Int, snippet: String) {
        onProgress(ratio.coerceIn(0f, 1f), charOffset.coerceAtLeast(0), snippet)
    }

    @JavascriptInterface
    fun onWordTapped(word: String, sentence: String, charOffset: Int, normX: Float, normY: Float) {
        if (word.isNotBlank()) {
            onWord(word, sentence, charOffset.coerceAtLeast(0), normX, normY)
        }
    }

    @JavascriptInterface
    fun onCenterTap() {
        onCenter()
    }

    @JavascriptInterface
    fun onTurnPageRequest(direction: Int) {
        onTurnPage(direction)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EpubSandboxWebView(
    bookId: String,
    spineIndex: Int,
    sanitizedHtml: String,
    baseResourcePath: String,
    initialCharOffset: Int,
    initialFragment: String?,
    pageTurnMode: PageTurnMode,
    customFontFileName: String?,
    pageTurnCommands: Flow<PageTurnDirection>,
    resolveBookResource: (normalizedPath: String) -> EpubResource?,
    resolveFontFile: (fileName: String) -> File?,
    resolveInternalChapterIndex: (normalizedPath: String) -> Int?,
    onProgressChanged: (ratio: Float, charOffset: Int, snippet: String) -> Unit,
    onCenterTap: () -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onInternalLinkJump: (targetSpineIndex: Int, fragment: String?) -> Unit,
    onWordTap: (WordTapEvent, Offset) -> Unit,
    modifier: Modifier = Modifier,
    singleTapWordLookup: Boolean = false,
    allowInteractiveControls: Boolean = false,
    forceSmoothScroll: Boolean = false,
    allowExternalHttpsOnce: Boolean = false,
    fragmentJumpNonce: Int = 0,
) {
    val context = LocalContext.current
    val isEInkMode = LocalEInkMode.current
    val effectiveMode = when {
        forceSmoothScroll -> PageTurnMode.SMOOTH_SCROLL
        isEInkMode && pageTurnMode == PageTurnMode.SLIDE -> PageTurnMode.NONE_EINK
        else -> pageTurnMode
    }

    val latestHtml by rememberUpdatedState(sanitizedHtml)
    val latestBaseResourcePath by rememberUpdatedState(baseResourcePath)
    val latestResolveBook by rememberUpdatedState(resolveBookResource)
    val latestResolveFont by rememberUpdatedState(resolveFontFile)
    val latestResolveChapter by rememberUpdatedState(resolveInternalChapterIndex)
    val latestOnProgress by rememberUpdatedState(onProgressChanged)
    val latestOnCenter by rememberUpdatedState(onCenterTap)
    val latestOnPrevChapter by rememberUpdatedState(onPreviousChapter)
    val latestOnNextChapter by rememberUpdatedState(onNextChapter)
    val latestOnInternalJump by rememberUpdatedState(onInternalLinkJump)
    val latestOnWordTap by rememberUpdatedState(onWordTap)
    val latestAllowInteractive by rememberUpdatedState(allowInteractiveControls)
    val latestAllowExternalHttps by rememberUpdatedState(allowExternalHttpsOnce)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val webView = remember(context) {
        WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            settings.apply {
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                // Match WebViewAssetLoader pattern: allow virtual HTTPS origin requests to reach
                // shouldInterceptRequest; EpubVirtualHostRouter blocks all non-whitelisted hosts with 403
                // and EpubCssSanitizer enforces strict offline CSP in <head>.
                blockNetworkLoads = false
                blockNetworkImage = false
                cacheMode = WebSettings.LOAD_NO_CACHE
                setGeolocationEnabled(false)
                domStorageEnabled = false
                javaScriptEnabled = true // Strictly for IrisReader's own injected script; book <script> stripped.
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            }

            addJavascriptInterface(
                IrisEpubBridge(
                    onProgress = { ratio, charOffset, snippet ->
                        post { latestOnProgress(ratio, charOffset, snippet) }
                    },
                    onWord = { word, sentence, charOffset, normX, normY ->
                        post {
                            val px = normX * width.coerceAtLeast(1)
                            val py = normY * height.coerceAtLeast(1)
                            latestOnWordTap(
                                WordTapEvent(
                                    bookId = bookId,
                                    word = word,
                                    sentenceContext = sentence,
                                    locator = TextLocator(
                                        chapterIndex = spineIndex,
                                        charOffset = charOffset,
                                        quoteSnippet = sentence.take(64),
                                    ),
                                    screenX = px,
                                    screenY = py,
                                ),
                                Offset(px, py),
                            )
                        }
                    },
                    onCenter = { post { latestOnCenter() } },
                    onTurnPage = { dir ->
                        post {
                            if (dir < 0) latestOnPrevChapter() else latestOnNextChapter()
                        }
                    },
                ),
                JS_BRIDGE_NAME,
            )

            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val uri = request?.url ?: return EpubVirtualHostRouter.createForbiddenResponse()
                    return when (val route = EpubVirtualHostRouter.routeUri(uri)) {
                        is EpubRoute.Chapter -> {
                            val html = augmentEpubHtml(
                                html = latestHtml,
                                pageTurnMode = effectiveMode,
                                customFontFileName = customFontFileName,
                                singleTapWordLookup = singleTapWordLookup,
                                allowInteractiveControls = latestAllowInteractive,
                                initialCharOffset = initialCharOffset,
                                initialFragment = initialFragment,
                            )
                            WebResourceResponse(
                                "text/html",
                                "UTF-8",
                                ByteArrayInputStream(html.toByteArray(StandardCharsets.UTF_8)),
                            )
                        }

                        is EpubRoute.Font -> {
                            val fontFile = latestResolveFont(route.fileName)
                            if (fontFile == null || !fontFile.isFile) {
                                EpubVirtualHostRouter.createForbiddenResponse("Font missing")
                            } else {
                                runCatching {
                                    WebResourceResponse(
                                        EpubVirtualHostRouter.fontMimeType(fontFile.name),
                                        null,
                                        FileInputStream(fontFile),
                                    )
                                }.getOrElse { EpubVirtualHostRouter.createForbiddenResponse("Font read error") }
                            }
                        }

                        is EpubRoute.WebLib -> {
                            runCatching {
                                val stream = context.assets.open("web_libs/${route.assetName}")
                                WebResourceResponse(
                                    EpubVirtualHostRouter.webLibMimeType(route.assetName),
                                    "UTF-8",
                                    stream,
                                )
                            }.getOrElse {
                                EpubVirtualHostRouter.createForbiddenResponse("WebLib missing")
                            }
                        }

                        is EpubRoute.BookResource -> {
                            val res = latestResolveBook(route.normalizedPath)
                            if (res == null) {
                                EpubVirtualHostRouter.createForbiddenResponse("Resource missing")
                            } else {
                                WebResourceResponse(
                                    res.mediaType,
                                    if (res.mediaType.startsWith("text/") || res.mediaType.contains("xml")) "UTF-8" else null,
                                    ByteArrayInputStream(res.bytes),
                                )
                            }
                        }

                        is EpubRoute.Blocked -> {
                            if (
                                latestAllowExternalHttps &&
                                "https".equals(uri.scheme, ignoreCase = true) &&
                                !EpubVirtualHostRouter.VIRTUAL_HOST.equals(uri.host, ignoreCase = true)
                            ) {
                                // User explicitly granted one-session read-only HTTPS subresource load.
                                null
                            } else {
                                EpubVirtualHostRouter.createForbiddenResponse(route.reason)
                            }
                        }
                    }
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val uri: Uri = request?.url ?: return true
                    val raw = uri.toString()
                    if (raw.startsWith("javascript:", ignoreCase = true)) return true
                    val (pathPart, fragment) = EpubPathResolver.splitHrefAndFragment(uri.encodedPath.orEmpty())
                    val currentDir = EpubPathResolver.parentDir(latestBaseResourcePath)

                    if (EpubVirtualHostRouter.VIRTUAL_HOST.equals(uri.host, ignoreCase = true)) {
                        val candidatePath = when {
                            pathPart.startsWith("/book/") -> pathPart.removePrefix("/book/")
                            pathPart.startsWith("/chapter/") -> {
                                val targetIdx = pathPart.removePrefix("/chapter/").toIntOrNull()
                                if (targetIdx != null) {
                                    latestOnInternalJump(targetIdx, uri.fragment ?: fragment)
                                }
                                return true
                            }
                            else -> pathPart
                        }
                        val normalized = EpubPathResolver.resolveRelative(currentDir, candidatePath)
                            ?: EpubPathResolver.resolveRelative("", candidatePath)
                        val targetSpine = normalized?.let { latestResolveChapter(it) }
                        if (targetSpine != null) {
                            latestOnInternalJump(targetSpine, uri.fragment ?: fragment)
                        }
                    }
                    // Strictly block all external navigation.
                    return true
                }
            }
            webViewRef = this
        }
    }

    // Load or refresh chapter via virtual HTTPS origin so shouldInterceptRequest handles all sub-resources
    LaunchedEffect(
        spineIndex,
        sanitizedHtml,
        effectiveMode,
        customFontFileName,
        singleTapWordLookup,
        allowInteractiveControls,
        allowExternalHttpsOnce,
    ) {
        val augmented = augmentEpubHtml(
            html = sanitizedHtml,
            pageTurnMode = effectiveMode,
            customFontFileName = customFontFileName,
            singleTapWordLookup = singleTapWordLookup,
            allowInteractiveControls = allowInteractiveControls,
            initialCharOffset = initialCharOffset,
            initialFragment = initialFragment,
        )
        webView.loadDataWithBaseURL(
            EpubVirtualHostRouter.bookResourceUrl(EpubPathResolver.parentDir(baseResourcePath) + "/"),
            augmented,
            "text/html",
            "UTF-8",
            null,
        )
    }

    // Smoothly scroll to heading fragment on same-document TOC jumps without reloading HTML
    LaunchedEffect(fragmentJumpNonce, webView) {
        if (fragmentJumpNonce > 0 && !initialFragment.isNullOrBlank()) {
            val safeFrag = initialFragment.replace("\\", "\\\\").replace("'", "\\'")
            webView.evaluateJavascript(
                "(function(){var el=document.getElementById('$safeFrag');if(el){el.scrollIntoView({behavior:'smooth',block:'start'});}})();",
                null,
            )
        }
    }

    LaunchedEffect(pageTurnCommands, webView) {
        pageTurnCommands.collect { dir ->
            val arg = if (dir == PageTurnDirection.NEXT) 1 else -1
            webView.evaluateJavascript("window.__irisTurnPage && window.__irisTurnPage($arg);", null)
        }
    }

    DisposableEffect(webView) {
        onDispose {
            webViewRef = null
            runCatching { webView.removeJavascriptInterface(JS_BRIDGE_NAME) }
            runCatching { webView.stopLoading() }
            webView.webChromeClient = null
            webView.webViewClient = object : WebViewClient() {}
            runCatching { webView.loadUrl("about:blank") }
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.removeAllViews()
            webView.destroy()
        }
    }

    AndroidView(
        factory = { webView },
        modifier = modifier.fillMaxSize(),
    )
}

private fun augmentEpubHtml(
    html: String,
    pageTurnMode: PageTurnMode,
    customFontFileName: String?,
    singleTapWordLookup: Boolean,
    allowInteractiveControls: Boolean,
    initialCharOffset: Int,
    initialFragment: String?,
): String {
    val fontFaceCss = if (!customFontFileName.isNullOrBlank()) {
        val fontUrl = EpubVirtualHostRouter.fontUrl(customFontFileName)
        """
        @font-face {
            font-family: 'IrisCustomFont';
            src: url('$fontUrl');
            font-display: swap;
        }
        """.trimIndent()
    } else {
        ""
    }

    val safeFragment = initialFragment
        ?.replace("\\", "\\\\")
        ?.replace("'", "\\'")
        .orEmpty()
    val paginated = pageTurnMode != PageTurnMode.SMOOTH_SCROLL
    val pagedCss = if (paginated) {
        """
        html, body {
            height: 100vh !important;
            overflow: hidden !important;
        }
        body {
            column-gap: 32px;
            column-width: calc(100vw - 40px);
            column-fill: auto;
        }
        """.trimIndent()
    } else {
        ""
    }

    val injection = """
        <style id="iris-runtime-style">
        $fontFaceCss
        $pagedCss
        </style>
        <script id="iris-runtime-script">
        (function() {
            var bridge = window.$JS_BRIDGE_NAME;
            var paginated = $paginated;
            var singleTapLookup = $singleTapWordLookup;
            var allowInteractive = $allowInteractiveControls;
            var currentPage = 0;

            function totalPages() {
                var vw = window.innerWidth || 1;
                return Math.max(1, Math.ceil((document.body.scrollWidth || vw) / vw));
            }

            function reportProgress() {
                if (!bridge) return;
                var ratio = 0;
                if (paginated) {
                    var tp = totalPages();
                    ratio = tp <= 1 ? 1 : (currentPage / (tp - 1));
                } else {
                    var maxScroll = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
                    ratio = window.scrollY / maxScroll;
                }
                var textLen = (document.body.innerText || '').length;
                var charOffset = Math.floor(Math.max(0, Math.min(1, ratio)) * textLen);
                var snippet = (document.body.innerText || '').slice(charOffset, charOffset + 48).replace(/\s+/g, ' ');
                bridge.onProgressChanged(ratio, charOffset, snippet);
            }

            window.__irisTurnPage = function(dir) {
                if (paginated) {
                    var tp = totalPages();
                    var next = currentPage + dir;
                    if (next < 0) { bridge && bridge.onTurnPageRequest(-1); return; }
                    if (next >= tp) { bridge && bridge.onTurnPageRequest(1); return; }
                    currentPage = next;
                    document.body.style.transform = 'translateX(' + (-currentPage * window.innerWidth) + 'px)';
                    reportProgress();
                } else {
                    window.scrollBy({ top: dir * window.innerHeight * 0.85, behavior: 'auto' });
                    reportProgress();
                }
            };

            function emitWordAt(x, y) {
                if (!bridge || !document.caretRangeFromPoint) return false;
                var range = document.caretRangeFromPoint(x, y);
                if (!range || !range.startContainer || range.startContainer.nodeType !== 3) return false;
                var text = range.startContainer.textContent || '';
                var off = Math.min(Math.max(0, range.startOffset), Math.max(0, text.length - 1));
                var word = text.slice(off, Math.min(text.length, off + 2)).trim();
                if (!word) return false;
                var sentStart = Math.max(0, off - 40);
                var sentEnd = Math.min(text.length, off + 60);
                var sentence = text.slice(sentStart, sentEnd).trim();
                bridge.onWordTapped(word, sentence, $initialCharOffset + off, x / (window.innerWidth || 1), y / (window.innerHeight || 1));
                return true;
            }

            var pressTimer = null;
            document.addEventListener('touchstart', function(e) {
                if (!e.touches || !e.touches[0]) return;
                var t = e.touches[0];
                pressTimer = setTimeout(function() { emitWordAt(t.clientX, t.clientY); }, 420);
            }, { passive: true });
            document.addEventListener('touchend', function() { if (pressTimer) clearTimeout(pressTimer); }, { passive: true });
            document.addEventListener('touchmove', function() { if (pressTimer) clearTimeout(pressTimer); }, { passive: true });

            document.addEventListener('click', function(e) {
                var target = e.target;
                if (target && target.closest) {
                    if (allowInteractive) {
                        if (target.closest('a[href], button, input, select, textarea, label, summary, details, canvas, svg, [role="button"], [onclick]')) return;
                    } else if (target.closest('a[href]')) {
                        return;
                    }
                }
                if (singleTapLookup && emitWordAt(e.clientX, e.clientY)) return;
                var ratio = e.clientX / (window.innerWidth || 1);
                if (ratio < 0.30) {
                    window.__irisTurnPage(-1);
                } else if (ratio > 0.70) {
                    window.__irisTurnPage(1);
                } else {
                    bridge && bridge.onCenterTap();
                }
            });

            window.addEventListener('scroll', function() {
                if (!paginated) reportProgress();
            }, { passive: true });

            window.addEventListener('load', function() {
                var frag = '$safeFragment';
                if (frag) {
                    var el = document.getElementById(frag);
                    if (el) el.scrollIntoView();
                }
                reportProgress();
            });
        })();
        </script>
    """.trimIndent()

    return if (html.contains("</body>", ignoreCase = true)) {
        html.replace(Regex("</body>", RegexOption.IGNORE_CASE), "$injection</body>")
    } else {
        html + injection
    }
}
