package com.iris.reader.feature.notes.mlkit

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.iris.reader.core.model.OfflineTranslationService
import com.iris.reader.core.model.TranslationLanguagePack
import com.iris.reader.core.model.TranslationModelManager
import com.iris.reader.core.model.TranslationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MlKitTranslationService @Inject constructor() : OfflineTranslationService, TranslationModelManager {

    private val modelManager: RemoteModelManager
        get() = RemoteModelManager.getInstance()

    override suspend fun translate(
        text: String,
        sourceLang: String?,
        targetLang: String,
    ): TranslationResult = withContext(Dispatchers.Default) {
        val cleanedText = text.trim()
        if (cleanedText.isEmpty()) {
            return@withContext TranslationResult.Failed("待翻译内容为空")
        }

        val normalizedTarget = LanguageDetectionHeuristic.normalizeLangCode(targetLang) ?: targetLang
        val mlTarget = TranslateLanguage.fromLanguageTag(normalizedTarget)
            ?: return@withContext TranslationResult.UnsupportedLanguage(targetLang)

        val resolvedSourceCode = resolveSourceLanguage(cleanedText, sourceLang)
            ?: return@withContext TranslationResult.UnsupportedLanguage("und")
        val mlSource = TranslateLanguage.fromLanguageTag(resolvedSourceCode)
            ?: return@withContext TranslationResult.UnsupportedLanguage(resolvedSourceCode)

        if (mlSource == mlTarget) {
            return@withContext TranslationResult.Success(
                translatedText = cleanedText,
                detectedSourceLang = mlSource,
                targetLang = mlTarget,
            )
        }

        // Strict offline guard: NEVER trigger silent network downloads during lookup/translation.
        val sourceDownloaded = runCatching { isMlKitModelDownloaded(mlSource) }.getOrDefault(false)
        val targetDownloaded = runCatching { isMlKitModelDownloaded(mlTarget) }.getOrDefault(false)
        if (!sourceDownloaded) {
            return@withContext TranslationResult.ModelNotDownloaded(sourceLang = mlSource, targetLang = mlTarget)
        }
        if (!targetDownloaded) {
            return@withContext TranslationResult.ModelNotDownloaded(sourceLang = mlSource, targetLang = mlTarget)
        }

        val options = TranslatorOptions.Builder()
            .setSourceLanguage(mlSource)
            .setTargetLanguage(mlTarget)
            .build()
        val translator = Translation.getClient(options)
        try {
            val translated = translator.translate(cleanedText).awaitMlKit()
            TranslationResult.Success(
                translatedText = translated,
                detectedSourceLang = mlSource,
                targetLang = mlTarget,
            )
        } catch (err: Exception) {
            TranslationResult.Failed(err.message ?: "离线翻译失败")
        } finally {
            runCatching { translator.close() }
        }
    }

    override suspend fun listCommonLanguages(): List<TranslationLanguagePack> = withContext(Dispatchers.IO) {
        COMMON_LANGUAGES.map { (code, displayName) ->
            val downloaded = runCatching { isModelDownloaded(code) }.getOrDefault(false)
            TranslationLanguagePack(
                languageCode = code,
                displayName = displayName,
                isDownloaded = downloaded,
            )
        }
    }

    override suspend fun isModelDownloaded(langCode: String): Boolean = withContext(Dispatchers.IO) {
        val normalized = LanguageDetectionHeuristic.normalizeLangCode(langCode) ?: return@withContext false
        val mlCode = TranslateLanguage.fromLanguageTag(normalized) ?: return@withContext false
        runCatching { isMlKitModelDownloaded(mlCode) }.getOrDefault(false)
    }

    override suspend fun downloadModel(langCode: String, requireWifi: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val normalized = LanguageDetectionHeuristic.normalizeLangCode(langCode)
                    ?: throw IllegalArgumentException("不支持的语言代码: $langCode")
                val mlCode = TranslateLanguage.fromLanguageTag(normalized)
                    ?: throw IllegalArgumentException("ML Kit 不支持的语言: $langCode")
                val model = TranslateRemoteModel.Builder(mlCode).build()
                val conditionsBuilder = DownloadConditions.Builder()
                if (requireWifi) {
                    conditionsBuilder.requireWifi()
                }
                modelManager.download(model, conditionsBuilder.build()).awaitMlKit()
                Unit
            }
        }

    override suspend fun deleteModel(langCode: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val normalized = LanguageDetectionHeuristic.normalizeLangCode(langCode)
                    ?: throw IllegalArgumentException("不支持的语言代码: $langCode")
                val mlCode = TranslateLanguage.fromLanguageTag(normalized)
                    ?: throw IllegalArgumentException("ML Kit 不支持的语言: $langCode")
                val model = TranslateRemoteModel.Builder(mlCode).build()
                modelManager.deleteDownloadedModel(model).awaitMlKit()
                Unit
            }
        }

    private suspend fun isMlKitModelDownloaded(mlLangCode: String): Boolean {
        val model = TranslateRemoteModel.Builder(mlLangCode).build()
        return modelManager.isModelDownloaded(model).awaitMlKit()
    }

    private suspend fun resolveSourceLanguage(text: String, explicitSource: String?): String? {
        LanguageDetectionHeuristic.normalizeLangCode(explicitSource)?.let { return it }

        val identified = runCatching {
            val identifier = LanguageIdentification.getClient()
            try {
                identifier.identifyLanguage(text.take(300)).awaitMlKit()
            } finally {
                runCatching { identifier.close() }
            }
        }.getOrNull()

        LanguageDetectionHeuristic.normalizeLangCode(identified)?.let { return it }
        return LanguageDetectionHeuristic.detectFallbackLanguage(text)
    }

    companion object {
        val COMMON_LANGUAGES: List<Pair<String, String>> = listOf(
            "zh" to "简体中文",
            "en" to "English",
            "ja" to "日本語",
            "ko" to "한국어",
            "fr" to "Français",
            "de" to "Deutsch",
            "es" to "Español",
            "ru" to "Русский",
            "it" to "Italiano",
            "pt" to "Português",
            "fi" to "Suomi",
        )
    }
}
