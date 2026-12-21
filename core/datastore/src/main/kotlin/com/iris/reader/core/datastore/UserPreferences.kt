package com.iris.reader.core.datastore

import com.iris.reader.core.model.AccentTheme
import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.model.OcrScript
import com.iris.reader.core.model.PageTurnMode
import com.iris.reader.core.model.PdfColorFilterMode
import com.iris.reader.core.model.PdfReadingMode
import com.iris.reader.core.model.ReaderCanvasTheme
import com.iris.reader.core.model.ScreenOrientationLock
import com.iris.reader.core.model.ShelfViewMode

data class UserPreferences(
    val accentTheme: AccentTheme = AccentTheme.SEA_SALT_BLUE,
    val useDynamicColor: Boolean = false,
    val darkModeOverride: Boolean? = null,
    val isEInkMode: Boolean = false,
    val canvasTheme: ReaderCanvasTheme = ReaderCanvasTheme.OAT_MILK,
    val shelfViewMode: ShelfViewMode = ShelfViewMode.GRID,
    val fontSizeSp: Float = 18f,
    val lineHeightMultiplier: Float = 1.62f,
    val paragraphSpacingEm: Float = 0.72f,
    val firstLineIndentEm: Float = 2.0f,
    val horizontalMarginDp: Float = 20f,
    val justifyText: Boolean = true,
    val pageTurnMode: PageTurnMode = PageTurnMode.SLIDE,
    val customFontPath: String? = null,
    val overrideBookStyles: Boolean = true,
    val mergeHardLineBreaks: Boolean = false,
    val dimImagesInDarkMode: Boolean = true,
    val volumeKeyPageTurn: Boolean = true,
    val keepScreenOn: Boolean = true,
    val screenOrientationLock: ScreenOrientationLock = ScreenOrientationLock.SYSTEM,
    val followSystemDarkForCanvas: Boolean = true,
    val globalReplaceRulesJson: String = "[]",
    val comicReadingMode: ComicReadingMode = ComicReadingMode.WEBTOON,
    val comicAutoCropBorders: Boolean = false,
    val comicDualPageInLandscape: Boolean = true,
    val comicCoverPageOffset: Boolean = true,
    val comicCanvasBackground: ComicCanvasBackground = ComicCanvasBackground.PURE_BLACK,
    val pdfReadingMode: PdfReadingMode = PdfReadingMode.ORIGINAL,
    val pdfColorFilterMode: PdfColorFilterMode = PdfColorFilterMode.ORIGINAL,
    val pdfFollowSystemDarkFilter: Boolean = true,
    val pdfDualColumnOverlap: Float = 0.10f,
    val translationTargetLanguage: String = "zh",
    val ocrScript: OcrScript = OcrScript.CHINESE,
    val autoTranslateOnLookupMiss: Boolean = true,
)
