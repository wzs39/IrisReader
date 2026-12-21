package com.iris.reader.feature.notes.poster

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

object QuotePosterRenderer {

    private const val SHARE_SUBDIR = "shared_exports"
    private const val MAX_CACHED_EXPORTS = 10

    fun renderBitmap(
        content: QuotePosterContent,
        template: QuotePosterTemplate,
        accentColorArgb: Long = QuotePosterLayoutSpec.DEFAULT_ACCENT_ARGB,
    ): Bitmap {
        val dims = QuotePosterLayoutSpec.computeDimensions(content, template)
        val palette = QuotePosterLayoutSpec.paletteFor(template, accentColorArgb)
        val mildlinerColor = QuotePosterLayoutSpec.mildlinerArgb(content.highlightColorKey, palette.isDark).toInt()

        val bitmap = Bitmap.createBitmap(dims.widthPx, dims.heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val width = dims.widthPx.toFloat()
        val height = dims.heightPx.toFloat()

        // 1. Background + template ambient decorations
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.backgroundArgb.toInt() }
        canvas.drawRect(0f, 0f, width, height, bgPaint)

        when (template) {
            QuotePosterTemplate.CLOUD_POLAROID -> {
                val grad = LinearGradient(
                    0f, 0f, width, height,
                    intArrayOf(
                        palette.glowArgb.toInt(),
                        palette.backgroundArgb.toInt(),
                        mildlinerColor.withAlpha(0x38),
                    ),
                    null,
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, width, height, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = grad })
            }

            QuotePosterTemplate.EDITORIAL_MAGAZINE -> {
                // Warm paper subtle top/bottom hairline rules
                val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = palette.borderArgb.toInt()
                    strokeWidth = 2f
                }
                canvas.drawLine(dims.outerMarginPx.toFloat(), 64f, width - dims.outerMarginPx, 64f, rulePaint)
                canvas.drawLine(dims.outerMarginPx.toFloat(), height - 64f, width - dims.outerMarginPx, height - 64f, rulePaint)
            }

            QuotePosterTemplate.OBSIDIAN_GLOW -> {
                val orbTop = RadialGradient(
                    width * 0.22f,
                    height * 0.14f,
                    width * 0.72f,
                    palette.glowArgb.toInt(),
                    0x00101218,
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, width, height, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = orbTop })
                val orbBottom = RadialGradient(
                    width * 0.85f,
                    height * 0.86f,
                    width * 0.58f,
                    mildlinerColor.withAlpha(0x32),
                    0x00101218,
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, width, height, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = orbBottom })
            }
        }

        // 2. Main card surface
        val cardLeft = dims.outerMarginPx.toFloat()
        val cardTop = dims.outerMarginPx.toFloat()
        val cardRight = width - dims.outerMarginPx
        val cardBottom = height - dims.outerMarginPx
        val cardRect = RectF(cardLeft, cardTop, cardRight, cardBottom)
        val cornerRadius = when (template) {
            QuotePosterTemplate.CLOUD_POLAROID -> 44f
            QuotePosterTemplate.EDITORIAL_MAGAZINE -> 8f
            QuotePosterTemplate.OBSIDIAN_GLOW -> 40f
        }

        if (template != QuotePosterTemplate.EDITORIAL_MAGAZINE) {
            if (template == QuotePosterTemplate.CLOUD_POLAROID) {
                val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0x160F172A
                }
                val shadowRect = RectF(cardLeft, cardTop + 14f, cardRight, cardBottom + 18f)
                canvas.drawRoundRect(shadowRect, cornerRadius, cornerRadius, shadowPaint)
            }
            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.cardArgb.toInt() }
            canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, cardPaint)
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.borderArgb.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
            }
            canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, borderPaint)
        }

        val innerLeft = cardLeft + dims.cardPaddingPx
        val innerRight = cardRight - dims.cardPaddingPx
        val contentWidth = (innerRight - innerLeft).toInt().coerceAtLeast(300)
        var cursorY = cardTop + dims.cardPaddingPx

        // 3. Header ornament
        when (template) {
            QuotePosterTemplate.CLOUD_POLAROID -> {
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mildlinerColor }
                canvas.drawCircle(innerLeft + 14f, cursorY + 18f, 12f, dotPaint)
                val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = palette.textSecondaryArgb.toInt()
                    textSize = 24f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    letterSpacing = 0.08f
                }
                canvas.drawText("READING NOTE", innerLeft + 40f, cursorY + 26f, labelPaint)
                cursorY += 92f
            }

            QuotePosterTemplate.EDITORIAL_MAGAZINE -> {
                val quoteGlyphPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = palette.accentArgb.toInt().withAlpha(0xC8)
                    textSize = 152f
                    typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                }
                canvas.drawText("“", innerLeft - 10f, cursorY + 96f, quoteGlyphPaint)
                cursorY += 126f
            }

            QuotePosterTemplate.OBSIDIAN_GLOW -> {
                val pillRect = RectF(innerLeft, cursorY, innerLeft + 178f, cursorY + 44f)
                val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mildlinerColor.withAlpha(0x2E) }
                canvas.drawRoundRect(pillRect, 22f, 22f, pillBg)
                val pillText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = mildlinerColor
                    textSize = 22f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    letterSpacing = 0.06f
                }
                canvas.drawText("EXCERPT", innerLeft + 34f, cursorY + 30f, pillText)
                cursorY += 96f
            }
        }

        // 4. Quote body with Mildliner vertical bar
        val quoteTypeface = if (template == QuotePosterTemplate.EDITORIAL_MAGAZINE) {
            Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        } else {
            Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val quotePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.textPrimaryArgb.toInt()
            textSize = dims.quoteFontPx
            typeface = quoteTypeface
        }
        val cleanQuote = content.quoteText.trim().ifEmpty { "无摘录内容" }
        val quoteLayout = StaticLayout.Builder
            .obtain(cleanQuote, 0, cleanQuote.length, quotePaint, contentWidth - 36)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.56f)
            .setIncludePad(false)
            .build()

        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mildlinerColor }
        canvas.drawRoundRect(
            RectF(innerLeft, cursorY + 6f, innerLeft + 10f, cursorY + quoteLayout.height - 4f),
            5f,
            5f,
            barPaint,
        )
        canvas.save()
        canvas.translate(innerLeft + 36f, cursorY)
        quoteLayout.draw(canvas)
        canvas.restore()
        cursorY += quoteLayout.height + 52f

        // 5. Optional personal note/comment block
        val cleanComment = if (content.includeComment) content.commentText.trim() else ""
        if (cleanComment.isNotEmpty()) {
            val commentPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.textSecondaryArgb.toInt()
                textSize = dims.commentFontPx
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val commentWidth = (contentWidth - 64).coerceAtLeast(240)
            val commentLayout = StaticLayout.Builder
                .obtain(cleanComment, 0, cleanComment.length, commentPaint, commentWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.46f)
                .setIncludePad(false)
                .build()

            val boxBottom = (cursorY + commentLayout.height + 44f).coerceAtMost(cardBottom - dims.cardPaddingPx - 160f)
            if (boxBottom > cursorY + 48f) {
                val commentBox = RectF(innerLeft, cursorY, innerRight, boxBottom)
                val boxFill = if (palette.isDark) 0x16FFFFFF else 0x0A18191C
                canvas.drawRoundRect(
                    commentBox,
                    20f,
                    20f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = boxFill },
                )
                canvas.save()
                canvas.translate(innerLeft + 32f, cursorY + 22f)
                commentLayout.draw(canvas)
                canvas.restore()
            }
        }

        // 6. Footer metadata (book title, author, locator, subtle watermark)
        val dividerY = cardBottom - dims.cardPaddingPx - 118f
        val footerRulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.borderArgb.toInt()
            strokeWidth = 2f
        }
        canvas.drawLine(innerLeft, dividerY, innerRight, dividerY, footerRulePaint)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.textPrimaryArgb.toInt()
            textSize = dims.metaFontPx + 4f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val titleText = "《${content.bookTitle.ifBlank { "IrisReader 书摘" }}》"
        val titleY = dividerY + 52f
        canvas.drawText(ellipsize(titleText, titlePaint, (contentWidth - 180).toFloat()), innerLeft, titleY, titlePaint)

        val subMeta = buildList {
            if (content.bookAuthor.isNotBlank()) add(content.bookAuthor.trim())
            if (content.showSourceLocation && content.locatorLabel.isNotBlank()) add(content.locatorLabel.trim())
        }.joinToString(" · ")
        if (subMeta.isNotEmpty()) {
            val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.textSecondaryArgb.toInt()
                textSize = dims.metaFontPx - 2f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            canvas.drawText(
                ellipsize(subMeta, subPaint, (contentWidth - 180).toFloat()),
                innerLeft,
                titleY + 42f,
                subPaint,
            )
        }

        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.textSecondaryArgb.toInt().withAlpha(0xB0)
            textSize = 22f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
            letterSpacing = 0.04f
        }
        canvas.drawText("IrisReader", innerRight, titleY + 42f, brandPaint)

        return bitmap
    }

    suspend fun saveToGallery(
        context: Context,
        content: QuotePosterContent,
        template: QuotePosterTemplate,
        accentColorArgb: Long = QuotePosterLayoutSpec.DEFAULT_ACCENT_ARGB,
    ): Result<String> = withContext(Dispatchers.Default) {
        runCatching {
            val fileName = "iris_quote_${System.currentTimeMillis()}.png"
            val bitmap = renderBitmap(content, template, accentColorArgb)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/IrisReader")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: throw IllegalStateException("无法创建相册图片条目")
                    try {
                        resolver.openOutputStream(uri)?.use { out ->
                            compressPng(bitmap, out)
                        } ?: throw IllegalStateException("无法写入相册输出流")
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        resolver.update(uri, values, null, null)
                        "已保存到相册 Pictures/IrisReader/$fileName"
                    } catch (err: Exception) {
                        runCatching { resolver.delete(uri, null, null) }
                        throw err
                    }
                } else {
                    val dir = File(
                        context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir,
                        "IrisReader",
                    ).apply { mkdirs() }
                    val file = File(dir, fileName)
                    FileOutputStream(file).use { out -> compressPng(bitmap, out) }
                    "已保存至 ${file.absolutePath}"
                }
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }

    suspend fun writeShareablePng(
        context: Context,
        content: QuotePosterContent,
        template: QuotePosterTemplate,
        accentColorArgb: Long = QuotePosterLayoutSpec.DEFAULT_ACCENT_ARGB,
    ): Result<Uri> = withContext(Dispatchers.Default) {
        runCatching {
            val exportDir = File(context.cacheDir, SHARE_SUBDIR).apply { mkdirs() }
            pruneOldFiles(exportDir)
            val file = File(exportDir, "iris_quote_${System.currentTimeMillis()}.png")
            val bitmap = renderBitmap(content, template, accentColorArgb)
            try {
                FileOutputStream(file).use { out -> compressPng(bitmap, out) }
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }

    private fun compressPng(bitmap: Bitmap, out: OutputStream) {
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
            throw IllegalStateException("PNG 压缩导出失败")
        }
        out.flush()
    }

    private fun pruneOldFiles(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        files.drop(MAX_CACHED_EXPORTS).forEach { runCatching { it.delete() } }
    }

    private fun ellipsize(text: String, paint: TextPaint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }

    private fun Int.withAlpha(alpha: Int): Int =
        ((alpha.coerceIn(0, 255)) shl 24) or (this and 0x00FFFFFF)
}
