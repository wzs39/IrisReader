package com.iris.reader.feature.notes.mlkit

import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.iris.reader.core.model.OcrRecognizedElement
import com.iris.reader.core.model.OcrScript
import com.iris.reader.core.model.RegionalOcrService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MlKitRegionalOcrService @Inject constructor() : RegionalOcrService {

    override suspend fun recognize(
        imageBytes: ByteArray,
        script: OcrScript,
    ): List<OcrRecognizedElement> = withContext(Dispatchers.Default) {
        if (imageBytes.isEmpty()) return@withContext emptyList()
        val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
            ?: return@withContext emptyList()

        try {
            val width = bitmap.width.toFloat()
            val height = bitmap.height.toFloat()
            if (width <= 0f || height <= 0f) return@withContext emptyList()

            val image = InputImage.fromBitmap(bitmap, 0)
            val recognizer = when (script) {
                OcrScript.CHINESE -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
                OcrScript.JAPANESE -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
                OcrScript.LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            }
            val result = try {
                recognizer.process(image).awaitMlKit()
            } finally {
                runCatching { recognizer.close() }
            }

            val elements = ArrayList<OcrRecognizedElement>()
            for (block in result.textBlocks) {
                for (line in block.lines) {
                    if (line.elements.isNotEmpty()) {
                        for (element in line.elements) {
                            val text = element.text.trim()
                            val box = element.boundingBox ?: continue
                            if (text.isEmpty()) continue
                            elements.add(
                                OcrRecognizedElement(
                                    text = text,
                                    normLeft = (box.left / width).coerceIn(0f, 1f),
                                    normTop = (box.top / height).coerceIn(0f, 1f),
                                    normRight = (box.right / width).coerceIn(0f, 1f),
                                    normBottom = (box.bottom / height).coerceIn(0f, 1f),
                                ),
                            )
                        }
                    } else {
                        val text = line.text.trim()
                        val box = line.boundingBox ?: continue
                        if (text.isEmpty()) continue
                        elements.add(
                            OcrRecognizedElement(
                                text = text,
                                normLeft = (box.left / width).coerceIn(0f, 1f),
                                normTop = (box.top / height).coerceIn(0f, 1f),
                                normRight = (box.right / width).coerceIn(0f, 1f),
                                normBottom = (box.bottom / height).coerceIn(0f, 1f),
                            ),
                        )
                    }
                }
            }
            elements
        } catch (_: Exception) {
            emptyList()
        } finally {
            bitmap.recycle()
        }
    }
}
