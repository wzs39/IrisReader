package com.iris.reader.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.iris.reader.core.model.AccentTheme
import com.iris.reader.core.model.ComicCanvasBackground
import com.iris.reader.core.model.ComicReadingMode
import com.iris.reader.core.model.OcrScript
import com.iris.reader.core.model.PageTurnMode
import com.iris.reader.core.model.PdfColorFilterMode
import com.iris.reader.core.model.PdfReadingMode
import com.iris.reader.core.model.ReaderCanvasTheme
import com.iris.reader.core.model.ReplaceRule
import com.iris.reader.core.model.ScreenOrientationLock
import com.iris.reader.core.model.ShelfViewMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private object Keys {
        val ACCENT_THEME = stringPreferencesKey("accent_theme")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("use_dynamic_color")
        val DARK_MODE_OVERRIDE = stringPreferencesKey("dark_mode_override")
        val IS_E_INK_MODE = booleanPreferencesKey("is_e_ink_mode")
        val CANVAS_THEME = stringPreferencesKey("canvas_theme")
        val SHELF_VIEW_MODE = stringPreferencesKey("shelf_view_mode")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val LINE_HEIGHT_MULTIPLIER = floatPreferencesKey("line_height_multiplier")
        val PARAGRAPH_SPACING_EM = floatPreferencesKey("paragraph_spacing_em")
        val FIRST_LINE_INDENT_EM = floatPreferencesKey("first_line_indent_em")
        val HORIZONTAL_MARGIN_DP = floatPreferencesKey("horizontal_margin_dp")
        val JUSTIFY_TEXT = booleanPreferencesKey("justify_text")
        val PAGE_TURN_MODE = stringPreferencesKey("page_turn_mode")
        val CUSTOM_FONT_PATH = stringPreferencesKey("custom_font_path")
        val OVERRIDE_BOOK_STYLES = booleanPreferencesKey("override_book_styles")
        val MERGE_HARD_LINE_BREAKS = booleanPreferencesKey("merge_hard_line_breaks")
        val DIM_IMAGES_IN_DARK_MODE = booleanPreferencesKey("dim_images_in_dark_mode")
        val VOLUME_KEY_PAGE_TURN = booleanPreferencesKey("volume_key_page_turn")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val SCREEN_ORIENTATION_LOCK = stringPreferencesKey("screen_orientation_lock")
        val FOLLOW_SYSTEM_DARK_FOR_CANVAS = booleanPreferencesKey("follow_system_dark_for_canvas")
        val GLOBAL_REPLACE_RULES_JSON = stringPreferencesKey("global_replace_rules_json")
        val COMIC_READING_MODE = stringPreferencesKey("comic_reading_mode")
        val COMIC_AUTO_CROP_BORDERS = booleanPreferencesKey("comic_auto_crop_borders")
        val COMIC_DUAL_PAGE_IN_LANDSCAPE = booleanPreferencesKey("comic_dual_page_in_landscape")
        val COMIC_COVER_PAGE_OFFSET = booleanPreferencesKey("comic_cover_page_offset")
        val COMIC_CANVAS_BACKGROUND = stringPreferencesKey("comic_canvas_background")
        val PDF_READING_MODE = stringPreferencesKey("pdf_reading_mode")
        val PDF_COLOR_FILTER_MODE = stringPreferencesKey("pdf_color_filter_mode")
        val PDF_FOLLOW_SYSTEM_DARK_FILTER = booleanPreferencesKey("pdf_follow_system_dark_filter")
        val PDF_DUAL_COLUMN_OVERLAP = floatPreferencesKey("pdf_dual_column_overlap")
        val TRANSLATION_TARGET_LANGUAGE = stringPreferencesKey("translation_target_language")
        val OCR_SCRIPT = stringPreferencesKey("ocr_script")
        val AUTO_TRANSLATE_ON_LOOKUP_MISS = booleanPreferencesKey("auto_translate_on_lookup_miss")
    }

    val preferences: Flow<UserPreferences> = dataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
            UserPreferences(
                accentTheme = prefs[Keys.ACCENT_THEME].toEnumOrDefault(AccentTheme.SEA_SALT_BLUE),
                useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false,
                darkModeOverride = when (prefs[Keys.DARK_MODE_OVERRIDE]) {
                    "true" -> true
                    "false" -> false
                    else -> null
                },
                isEInkMode = prefs[Keys.IS_E_INK_MODE] ?: false,
                canvasTheme = prefs[Keys.CANVAS_THEME].toEnumOrDefault(ReaderCanvasTheme.OAT_MILK),
                shelfViewMode = prefs[Keys.SHELF_VIEW_MODE].toEnumOrDefault(ShelfViewMode.GRID),
                fontSizeSp = prefs[Keys.FONT_SIZE_SP] ?: 18f,
                lineHeightMultiplier = prefs[Keys.LINE_HEIGHT_MULTIPLIER] ?: 1.62f,
                paragraphSpacingEm = prefs[Keys.PARAGRAPH_SPACING_EM] ?: 0.72f,
                firstLineIndentEm = prefs[Keys.FIRST_LINE_INDENT_EM] ?: 2.0f,
                horizontalMarginDp = prefs[Keys.HORIZONTAL_MARGIN_DP] ?: 20f,
                justifyText = prefs[Keys.JUSTIFY_TEXT] ?: true,
                pageTurnMode = prefs[Keys.PAGE_TURN_MODE].toEnumOrDefault(PageTurnMode.SLIDE),
                customFontPath = prefs[Keys.CUSTOM_FONT_PATH]?.takeIf { it.isNotBlank() },
                overrideBookStyles = prefs[Keys.OVERRIDE_BOOK_STYLES] ?: true,
                mergeHardLineBreaks = prefs[Keys.MERGE_HARD_LINE_BREAKS] ?: false,
                dimImagesInDarkMode = prefs[Keys.DIM_IMAGES_IN_DARK_MODE] ?: true,
                volumeKeyPageTurn = prefs[Keys.VOLUME_KEY_PAGE_TURN] ?: true,
                keepScreenOn = prefs[Keys.KEEP_SCREEN_ON] ?: true,
                screenOrientationLock = prefs[Keys.SCREEN_ORIENTATION_LOCK].toEnumOrDefault(ScreenOrientationLock.SYSTEM),
                followSystemDarkForCanvas = prefs[Keys.FOLLOW_SYSTEM_DARK_FOR_CANVAS] ?: true,
                globalReplaceRulesJson = prefs[Keys.GLOBAL_REPLACE_RULES_JSON] ?: "[]",
                comicReadingMode = prefs[Keys.COMIC_READING_MODE].toEnumOrDefault(ComicReadingMode.WEBTOON),
                comicAutoCropBorders = prefs[Keys.COMIC_AUTO_CROP_BORDERS] ?: false,
                comicDualPageInLandscape = prefs[Keys.COMIC_DUAL_PAGE_IN_LANDSCAPE] ?: true,
                comicCoverPageOffset = prefs[Keys.COMIC_COVER_PAGE_OFFSET] ?: true,
                comicCanvasBackground = prefs[Keys.COMIC_CANVAS_BACKGROUND].toEnumOrDefault(ComicCanvasBackground.PURE_BLACK),
                pdfReadingMode = prefs[Keys.PDF_READING_MODE].toEnumOrDefault(PdfReadingMode.ORIGINAL),
                pdfColorFilterMode = prefs[Keys.PDF_COLOR_FILTER_MODE].toEnumOrDefault(PdfColorFilterMode.ORIGINAL),
                pdfFollowSystemDarkFilter = prefs[Keys.PDF_FOLLOW_SYSTEM_DARK_FILTER] ?: true,
                pdfDualColumnOverlap = (prefs[Keys.PDF_DUAL_COLUMN_OVERLAP] ?: 0.10f).coerceIn(0f, 0.35f),
                translationTargetLanguage = prefs[Keys.TRANSLATION_TARGET_LANGUAGE]?.takeIf { it.isNotBlank() } ?: "zh",
                ocrScript = prefs[Keys.OCR_SCRIPT].toEnumOrDefault(OcrScript.CHINESE),
                autoTranslateOnLookupMiss = prefs[Keys.AUTO_TRANSLATE_ON_LOOKUP_MISS] ?: true,
            )
        }

    suspend fun setAccentTheme(theme: AccentTheme) {
        dataStore.edit { it[Keys.ACCENT_THEME] = theme.name }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        dataStore.edit { it[Keys.USE_DYNAMIC_COLOR] = enabled }
    }

    suspend fun setDarkModeOverride(override: Boolean?) {
        dataStore.edit { prefs ->
            if (override == null) {
                prefs.remove(Keys.DARK_MODE_OVERRIDE)
            } else {
                prefs[Keys.DARK_MODE_OVERRIDE] = override.toString()
            }
        }
    }

    suspend fun setEInkMode(enabled: Boolean) {
        dataStore.edit { it[Keys.IS_E_INK_MODE] = enabled }
    }

    suspend fun setCanvasTheme(theme: ReaderCanvasTheme) {
        dataStore.edit { it[Keys.CANVAS_THEME] = theme.name }
    }

    suspend fun setShelfViewMode(mode: ShelfViewMode) {
        dataStore.edit { it[Keys.SHELF_VIEW_MODE] = mode.name }
    }

    suspend fun setFontSizeSp(sizeSp: Float) {
        dataStore.edit { it[Keys.FONT_SIZE_SP] = sizeSp.coerceIn(12f, 36f) }
    }

    suspend fun setLineHeightMultiplier(multiplier: Float) {
        dataStore.edit { it[Keys.LINE_HEIGHT_MULTIPLIER] = multiplier.coerceIn(1.2f, 2.4f) }
    }

    suspend fun setParagraphSpacingEm(spacingEm: Float) {
        dataStore.edit { it[Keys.PARAGRAPH_SPACING_EM] = spacingEm.coerceIn(0f, 2.0f) }
    }

    suspend fun setFirstLineIndentEm(indentEm: Float) {
        dataStore.edit { it[Keys.FIRST_LINE_INDENT_EM] = indentEm.coerceIn(0f, 4.0f) }
    }

    suspend fun setHorizontalMarginDp(marginDp: Float) {
        dataStore.edit { it[Keys.HORIZONTAL_MARGIN_DP] = marginDp.coerceIn(8f, 48f) }
    }

    suspend fun setJustifyText(justify: Boolean) {
        dataStore.edit { it[Keys.JUSTIFY_TEXT] = justify }
    }

    suspend fun setPageTurnMode(mode: PageTurnMode) {
        dataStore.edit { it[Keys.PAGE_TURN_MODE] = mode.name }
    }

    suspend fun setCustomFontPath(path: String?) {
        dataStore.edit { prefs ->
            if (path.isNullOrBlank()) {
                prefs.remove(Keys.CUSTOM_FONT_PATH)
            } else {
                prefs[Keys.CUSTOM_FONT_PATH] = path
            }
        }
    }

    suspend fun setOverrideBookStyles(enabled: Boolean) {
        dataStore.edit { it[Keys.OVERRIDE_BOOK_STYLES] = enabled }
    }

    suspend fun setMergeHardLineBreaks(enabled: Boolean) {
        dataStore.edit { it[Keys.MERGE_HARD_LINE_BREAKS] = enabled }
    }

    suspend fun setDimImagesInDarkMode(enabled: Boolean) {
        dataStore.edit { it[Keys.DIM_IMAGES_IN_DARK_MODE] = enabled }
    }

    suspend fun setVolumeKeyPageTurn(enabled: Boolean) {
        dataStore.edit { it[Keys.VOLUME_KEY_PAGE_TURN] = enabled }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        dataStore.edit { it[Keys.KEEP_SCREEN_ON] = enabled }
    }

    suspend fun setScreenOrientationLock(lock: ScreenOrientationLock) {
        dataStore.edit { it[Keys.SCREEN_ORIENTATION_LOCK] = lock.name }
    }

    suspend fun setFollowSystemDarkForCanvas(enabled: Boolean) {
        dataStore.edit { it[Keys.FOLLOW_SYSTEM_DARK_FOR_CANVAS] = enabled }
    }

    suspend fun setGlobalReplaceRulesJson(rawJson: String) {
        dataStore.edit { it[Keys.GLOBAL_REPLACE_RULES_JSON] = rawJson.ifBlank { "[]" } }
    }

    suspend fun setGlobalReplaceRules(rules: List<ReplaceRule>) {
        setGlobalReplaceRulesJson(json.encodeToString(rules))
    }

    suspend fun setComicReadingMode(mode: ComicReadingMode) {
        dataStore.edit { it[Keys.COMIC_READING_MODE] = mode.name }
    }

    suspend fun setComicAutoCropBorders(enabled: Boolean) {
        dataStore.edit { it[Keys.COMIC_AUTO_CROP_BORDERS] = enabled }
    }

    suspend fun setComicDualPageInLandscape(enabled: Boolean) {
        dataStore.edit { it[Keys.COMIC_DUAL_PAGE_IN_LANDSCAPE] = enabled }
    }

    suspend fun setComicCoverPageOffset(enabled: Boolean) {
        dataStore.edit { it[Keys.COMIC_COVER_PAGE_OFFSET] = enabled }
    }

    suspend fun setComicCanvasBackground(background: ComicCanvasBackground) {
        dataStore.edit { it[Keys.COMIC_CANVAS_BACKGROUND] = background.name }
    }

    suspend fun setPdfReadingMode(mode: PdfReadingMode) {
        dataStore.edit { it[Keys.PDF_READING_MODE] = mode.name }
    }

    suspend fun setPdfColorFilterMode(mode: PdfColorFilterMode) {
        dataStore.edit { it[Keys.PDF_COLOR_FILTER_MODE] = mode.name }
    }

    suspend fun setPdfFollowSystemDarkFilter(enabled: Boolean) {
        dataStore.edit { it[Keys.PDF_FOLLOW_SYSTEM_DARK_FILTER] = enabled }
    }

    suspend fun setPdfDualColumnOverlap(overlap: Float) {
        dataStore.edit { it[Keys.PDF_DUAL_COLUMN_OVERLAP] = overlap.coerceIn(0f, 0.35f) }
    }

    suspend fun setTranslationTargetLanguage(langCode: String) {
        val cleaned = langCode.trim().ifEmpty { "zh" }
        dataStore.edit { it[Keys.TRANSLATION_TARGET_LANGUAGE] = cleaned }
    }

    suspend fun setOcrScript(script: OcrScript) {
        dataStore.edit { it[Keys.OCR_SCRIPT] = script.name }
    }

    suspend fun setAutoTranslateOnLookupMiss(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_TRANSLATE_ON_LOOKUP_MISS] = enabled }
    }

    private inline fun <reified T : Enum<T>> String?.toEnumOrDefault(default: T): T {
        if (this.isNullOrBlank()) return default
        return runCatching { enumValueOf<T>(this) }.getOrDefault(default)
    }
}
