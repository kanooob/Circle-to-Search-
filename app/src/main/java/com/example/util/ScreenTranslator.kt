package com.example.util

import com.example.data.model.ScreenTextElement
import com.example.data.model.TranslationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class TranslatedOverlayItem(
    val element: ScreenTextElement,
    val translatedText: String,
    val sampleBgColor: Int,
    val useDarkText: Boolean,
    val isBoldHint: Boolean = false
)

data class ScreenTranslationResult(
    val translations: List<String>,
    val detectedSourceCode: String? = null,
    val errorMessage: String? = null,
    val failedCount: Int = 0,
    val usedService: TranslationService = TranslationService.DEEPL
)

internal sealed class TranslationEngineOutcome {
    data class Success(val text: String, val detectedSourceCode: String? = null) : TranslationEngineOutcome()
    data class Failure(val reason: String) : TranslationEngineOutcome()
}

internal fun interface TranslationEngineExecutor {
    fun translate(
        text: String,
        sourceLang: String,
        targetLang: String,
        service: TranslationService
    ): TranslationEngineOutcome
}

/**
 * Full-screen translator that strictly respects the user's selected [TranslationService].
 * No silent fallback to Google or any other engine is ever performed: if the selected
 * engine fails or refuses the request, [ScreenTranslationResult.errorMessage] reports it.
 */
object ScreenTranslator {

    private val cache = ConcurrentHashMap<String, Pair<String, String?>>()

    internal var engineExecutor: TranslationEngineExecutor = TranslationEngineExecutor { text, sl, tl, service ->
        when (service) {
            TranslationService.GOOGLE_TRANSLATE -> callGoogleTranslate(text, sl, tl)
            TranslationService.DEEPL -> callDeepL(text, sl, tl)
            TranslationService.BING_TRANSLATOR -> callBingTranslator(text, sl, tl)
            TranslationService.LIBRE_TRANSLATE -> callLibreTranslate(text, sl, tl)
        }
    }

    internal fun clearCacheForTests() {
        cache.clear()
    }

    suspend fun translateBlocks(
        blocks: List<String>,
        sourceLangCode: String,
        targetLangCode: String,
        preferredService: TranslationService
    ): ScreenTranslationResult = withContext(Dispatchers.IO) {
        if (blocks.isEmpty()) {
            return@withContext ScreenTranslationResult(emptyList(), usedService = preferredService)
        }
        val sl = sourceLangCode.ifBlank { "auto" }
        val tl = targetLangCode.ifBlank { "fr" }

        val results = MutableList(blocks.size) { "" }
        val missingIndices = mutableListOf<Int>()
        var detectedSrc: String? = null
        var failedCount = 0
        var firstError: String? = null

        blocks.forEachIndexed { index, raw ->
            val key = cacheKey(raw, sl, tl, preferredService)
            val cached = cache[key]
            if (cached != null) {
                results[index] = cached.first
                if (detectedSrc == null && !cached.second.isNullOrBlank()) {
                    detectedSrc = cached.second
                }
            } else if (raw.isBlank() || isPureNumberOrSymbol(raw)) {
                results[index] = raw
            } else {
                missingIndices.add(index)
            }
        }

        if (missingIndices.isEmpty()) {
            return@withContext ScreenTranslationResult(
                translations = results,
                detectedSourceCode = detectedSrc,
                usedService = preferredService
            )
        }

        val chunkedIndices = missingIndices.chunked(6)
        for (chunk in chunkedIndices) {
            coroutineScope {
                val jobs = chunk.map { idx ->
                    async {
                        val original = blocks[idx]
                        val clean = original.trim()
                        val outcome = if (clean.isEmpty()) {
                            TranslationEngineOutcome.Success("")
                        } else {
                            engineExecutor.translate(clean, sl, tl, preferredService)
                        }
                        Triple(idx, original, outcome)
                    }
                }
                jobs.awaitAll().forEach { (idx, original, outcome) ->
                    when (outcome) {
                        is TranslationEngineOutcome.Success -> {
                            val text = outcome.text.ifBlank { original }
                            results[idx] = text
                            if (detectedSrc == null && !outcome.detectedSourceCode.isNullOrBlank()) {
                                detectedSrc = outcome.detectedSourceCode
                            }
                            cache[cacheKey(original, sl, tl, preferredService)] = text to outcome.detectedSourceCode
                        }
                        is TranslationEngineOutcome.Failure -> {
                            results[idx] = original
                            failedCount++
                            if (firstError == null) {
                                firstError = outcome.reason
                            }
                        }
                    }
                }
            }
        }

        val errorMessage = if (failedCount > 0) {
            val detail = firstError?.takeIf { it.isNotBlank() } ?: "service indisponible"
            if (failedCount == missingIndices.size) {
                "${preferredService.displayName} : $detail (aucun basculement vers un autre moteur)."
            } else {
                "${preferredService.displayName} : $failedCount bloc(s) non traduit(s) — $detail (aucun basculement)."
            }
        } else {
            null
        }

        ScreenTranslationResult(
            translations = results,
            detectedSourceCode = detectedSrc,
            errorMessage = errorMessage,
            failedCount = failedCount,
            usedService = preferredService
        )
    }

    private fun callGoogleTranslate(
        text: String,
        sourceLang: String,
        targetLang: String
    ): TranslationEngineOutcome {
        return try {
            val q = URLEncoder.encode(text, "UTF-8")
            val urlStr =
                "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sourceLang&tl=$targetLang&dt=t&dt=ld&dj=1&q=$q"
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 8000
                useCaches = false
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36"
                )
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return TranslationEngineOutcome.Failure("échec HTTP $code")
            }
            val body = readBody(conn)
            conn.disconnect()

            val root = JSONObject(body)
            val sentences = root.optJSONArray("sentences")
                ?: return TranslationEngineOutcome.Failure("réponse invalide")
            val sb = StringBuilder()
            for (i in 0 until sentences.length()) {
                val item = sentences.optJSONObject(i) ?: continue
                sb.append(item.optString("trans", ""))
            }
            val translated = sb.toString().trim()
            if (translated.isBlank()) {
                return TranslationEngineOutcome.Failure("traduction vide")
            }
            val detected = root.optString("src").takeIf { it.isNotBlank() && it != "auto" }
            TranslationEngineOutcome.Success(translated, detected)
        } catch (e: Exception) {
            TranslationEngineOutcome.Failure(e.message?.take(60) ?: "erreur réseau")
        }
    }

    private fun callDeepL(
        text: String,
        sourceLang: String,
        targetLang: String
    ): TranslationEngineOutcome {
        return try {
            val id = (System.currentTimeMillis() % 1_000_000L) + 1000L
            val src = if (sourceLang == "auto") "auto" else sourceLang.uppercase()
            val tgt = targetLang.uppercase()

            val payload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("method", "LMT_handle_jobs")
                put("id", id)
                put(
                    "params",
                    JSONObject().apply {
                        put(
                            "jobs",
                            JSONArray().put(
                                JSONObject().apply {
                                    put("kind", "default")
                                    put("sentences", JSONArray().put(JSONObject().put("text", text).put("id", 1).put("prefix", "")))
                                    put("raw_en_context_before", JSONArray())
                                    put("raw_en_context_after", JSONArray())
                                    put("preferred_num_beams", 1)
                                }
                            )
                        )
                        put(
                            "lang",
                            JSONObject().apply {
                                put("preference", JSONObject().put("weight", JSONObject()).put("default", "default"))
                                put("source_lang_user_selected", src)
                                put("target_lang", tgt)
                            }
                        )
                        put("priority", 1)
                        put("commonJobParams", JSONObject().put("mode", "translate").put("browserType", 1))
                        put("timestamp", System.currentTimeMillis())
                    }
                )
            }

            val conn = (URL("https://www2.deepl.com/jsonrpc?method=LMT_handle_jobs").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 6000
                readTimeout = 8000
                useCaches = false
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Origin", "https://www.deepl.com")
                setRequestProperty("Referer", "https://www.deepl.com/")
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36"
                )
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                val hint = if (code == 429 || code == 456 || code == 403) {
                    "HTTP $code (limitation ou accès refusé par DeepL)"
                } else {
                    "HTTP $code"
                }
                return TranslationEngineOutcome.Failure(hint)
            }

            val body = readBody(conn)
            conn.disconnect()

            val root = JSONObject(body)
            val result = root.optJSONObject("result")
                ?: return TranslationEngineOutcome.Failure("réponse DeepL invalide")
            val translations = result.optJSONArray("translations")
                ?: return TranslationEngineOutcome.Failure("aucune traduction retournée")
            val firstTranslation = translations.optJSONObject(0)
            val beams = firstTranslation?.optJSONArray("beams")
            val translated = beams
                ?.optJSONObject(0)
                ?.optJSONArray("sentences")
                ?.optJSONObject(0)
                ?.optString("text", "")
                ?.trim()
                .orEmpty()
            if (translated.isBlank()) {
                return TranslationEngineOutcome.Failure("traduction DeepL vide")
            }
            val detected = result.optString("source_lang").lowercase().takeIf { it.isNotBlank() && it != "auto" }
            TranslationEngineOutcome.Success(translated, detected)
        } catch (e: Exception) {
            TranslationEngineOutcome.Failure(e.message?.take(60) ?: "erreur réseau")
        }
    }

    private fun callBingTranslator(
        text: String,
        sourceLang: String,
        targetLang: String
    ): TranslationEngineOutcome {
        return try {
            val from = if (sourceLang == "auto") "auto-detect" else sourceLang
            val formBody = buildString {
                append("fromLang=").append(URLEncoder.encode(from, "UTF-8"))
                append("&to=").append(URLEncoder.encode(targetLang, "UTF-8"))
                append("&text=").append(URLEncoder.encode(text, "UTF-8"))
            }
            val conn = (URL("https://www.bing.com/ttranslatev3?isVertical=1").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 6000
                readTimeout = 8000
                useCaches = false
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                setRequestProperty("Origin", "https://www.bing.com")
                setRequestProperty("Referer", "https://www.bing.com/translator")
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36"
                )
            }
            conn.outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                val hint = if (code == 401 || code == 403 || code == 429) {
                    "HTTP $code (accès refusé ou limité par Bing)"
                } else {
                    "HTTP $code"
                }
                return TranslationEngineOutcome.Failure(hint)
            }
            val body = readBody(conn)
            conn.disconnect()

            val arr = JSONArray(body)
            val first = arr.optJSONObject(0)
                ?: return TranslationEngineOutcome.Failure("réponse Bing invalide")
            val translated = first.optJSONArray("translations")
                ?.optJSONObject(0)
                ?.optString("text", "")
                ?.trim()
                .orEmpty()
            if (translated.isBlank()) {
                return TranslationEngineOutcome.Failure("traduction Bing vide")
            }
            val detected = first.optJSONObject("detectedLanguage")
                ?.optString("language")
                ?.takeIf { it.isNotBlank() && it != "auto-detect" }
            TranslationEngineOutcome.Success(translated, detected)
        } catch (e: Exception) {
            TranslationEngineOutcome.Failure(e.message?.take(60) ?: "erreur réseau")
        }
    }

    private fun callLibreTranslate(
        text: String,
        sourceLang: String,
        targetLang: String
    ): TranslationEngineOutcome {
        return try {
            val conn = (URL("https://libretranslate.de/translate").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 5500
                readTimeout = 7500
                setRequestProperty("Content-Type", "application/json")
            }
            val payload = JSONObject().apply {
                put("q", text)
                put("source", sourceLang)
                put("target", targetLang)
                put("format", "text")
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                val hint = if (code == 400 || code == 403 || code == 429) {
                    "HTTP $code (clé API requise ou quota dépassé)"
                } else {
                    "HTTP $code"
                }
                return TranslationEngineOutcome.Failure(hint)
            }
            val body = readBody(conn)
            conn.disconnect()
            val json = JSONObject(body)
            val translated = json.optString("translatedText", "").trim()
            if (translated.isBlank()) {
                return TranslationEngineOutcome.Failure("traduction LibreTranslate vide")
            }
            val detected = json.optJSONObject("detectedLanguage")?.optString("language")
                ?.takeIf { it.isNotBlank() }
            TranslationEngineOutcome.Success(translated, detected)
        } catch (e: Exception) {
            TranslationEngineOutcome.Failure(e.message?.take(60) ?: "erreur réseau")
        }
    }

    private fun readBody(conn: HttpURLConnection): String {
        return BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
            it.readText()
        }
    }

    private fun isPureNumberOrSymbol(text: String): Boolean {
        return text.trim().all { it.isDigit() || it.isWhitespace() || it in ".,:%$€£¥+-/():;!?#&@" }
    }

    private fun cacheKey(
        text: String,
        sl: String,
        tl: String,
        service: TranslationService
    ): String = "${service.name}|$sl|$tl|${text.trim()}"
}
