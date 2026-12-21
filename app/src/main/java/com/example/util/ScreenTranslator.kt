package com.example.util

import com.example.data.model.ScreenTextElement
import com.example.data.model.TranslationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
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
    val detectedSourceCode: String? = null
)

/**
 * High-accuracy full-screen translator using Google Translate dj=1 JSON (with detected
 * source language), LibreTranslate, and MyMemory fallbacks.
 * Includes an in-memory session cache and parallel per-block translation so complex
 * screens translate cleanly without delimiter corruption.
 */
object ScreenTranslator {

    private val cache = ConcurrentHashMap<String, Pair<String, String?>>()

    suspend fun translateBlocks(
        blocks: List<String>,
        sourceLangCode: String,
        targetLangCode: String,
        preferredService: TranslationService
    ): ScreenTranslationResult = withContext(Dispatchers.IO) {
        if (blocks.isEmpty()) return@withContext ScreenTranslationResult(emptyList())
        val sl = sourceLangCode.ifBlank { "auto" }
        val tl = targetLangCode.ifBlank { "fr" }

        val results = MutableList(blocks.size) { "" }
        val missingIndices = mutableListOf<Int>()
        var detectedSrc: String? = null

        // Check in-memory cache first for instant switching / show-original toggling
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
            return@withContext ScreenTranslationResult(results, detectedSrc)
        }

        // Fast path: translate missing blocks in small parallel batches (zero delimiter corruption!)
        val chunkedIndices = missingIndices.chunked(6)
        for (chunk in chunkedIndices) {
            coroutineScope {
                val jobs = chunk.map { idx ->
                    async {
                        val original = blocks[idx]
                        val translatedPair = translateSingle(original, sl, tl, preferredService)
                        Triple(idx, original, translatedPair)
                    }
                }
                jobs.awaitAll().forEach { (idx, original, pair) ->
                    val text = pair.first.ifBlank { original }
                    results[idx] = text
                    if (detectedSrc == null && !pair.second.isNullOrBlank()) {
                        detectedSrc = pair.second
                    }
                    if (text != original || pair.second != null) {
                        cache[cacheKey(original, sl, tl, preferredService)] = text to pair.second
                    }
                }
            }
        }

        ScreenTranslationResult(
            translations = results,
            detectedSourceCode = detectedSrc
        )
    }

    private fun translateSingle(
        text: String,
        sourceLang: String,
        targetLang: String,
        preferredService: TranslationService
    ): Pair<String, String?> {
        val clean = text.trim()
        if (clean.isEmpty()) return "" to null

        val primary = when (preferredService) {
            TranslationService.LIBRE_TRANSLATE ->
                tryLibreTranslate(clean, sourceLang, targetLang)
                    ?: tryGtxJson(clean, sourceLang, targetLang)
            else ->
                tryGtxJson(clean, sourceLang, targetLang)
                    ?: tryMyMemory(clean, sourceLang, targetLang)
        }

        return primary ?: (tryMyMemory(clean, sourceLang, targetLang) ?: (clean to null))
    }

    /**
     * Uses dj=1 structured JSON response which reliably joins multi-sentence blocks
     * and returns the detected source language code ("src").
     */
    private fun tryGtxJson(
        text: String,
        sourceLang: String,
        targetLang: String
    ): Pair<String, String?>? {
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
                return null
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            conn.disconnect()

            val root = JSONObject(body)
            val sentences = root.optJSONArray("sentences") ?: return null
            val sb = StringBuilder()
            for (i in 0 until sentences.length()) {
                val item = sentences.optJSONObject(i) ?: continue
                sb.append(item.optString("trans", ""))
            }
            val translated = sb.toString().trim()
            if (translated.isBlank()) return null
            val detected = root.optString("src").takeIf { it.isNotBlank() && it != "auto" }
            translated to detected
        } catch (_: Exception) {
            null
        }
    }

    private fun tryLibreTranslate(
        text: String,
        sourceLang: String,
        targetLang: String
    ): Pair<String, String?>? {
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
                return null
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            conn.disconnect()
            val json = JSONObject(body)
            val translated = json.optString("translatedText", "").trim()
            if (translated.isBlank()) return null
            val detected = json.optJSONObject("detectedLanguage")?.optString("language")
                ?.takeIf { it.isNotBlank() }
            translated to detected
        } catch (_: Exception) {
            null
        }
    }

    private fun tryMyMemory(
        text: String,
        sourceLang: String,
        targetLang: String
    ): Pair<String, String?>? {
        return try {
            val sl = if (sourceLang == "auto") "en" else sourceLang
            if (sl == targetLang) return text to sl
            val q = URLEncoder.encode(text, "UTF-8")
            val urlStr = "https://api.mymemory.translated.net/get?q=$q&langpair=$sl|$targetLang"
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5500
                readTimeout = 7500
                useCaches = false
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return null
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            conn.disconnect()
            val translated = JSONObject(body)
                .optJSONObject("responseData")
                ?.optString("translatedText", "")
                ?.trim()
                .orEmpty()
            if (translated.isBlank()) null else (translated to sl)
        } catch (_: Exception) {
            null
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
