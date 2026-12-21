package com.example.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.CookieManager
import com.example.data.model.ImageSearchEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

sealed class ReverseSearchResult {
    data class RedirectUrl(val url: String) : ReverseSearchResult()
    data class HtmlContent(val baseUrl: String, val html: String) : ReverseSearchResult()
    data class FallbackUploadPage(val url: String, val reason: String) : ReverseSearchResult()
}

/**
 * Enhanced real HTTP multipart reverse image search uploader.
 * - Sends real Chromium mobile headers + CookieManager session sync (including Google EU consent cookies)
 * - Follows redirects up to 4 hops while capturing Set-Cookie headers for WebView hydration
 * - Properly handles Google Lens v3 (`vsrid` / `lens.google.com/search` / `google.com/search`),
 *   Bing Visual Search (`sbiupload` / `bcid` / `detailv2`), Yandex Images (`cbir_id`), and TinEye
 * - Never substitutes a text description for the real image pixels!
 */
object ReverseImageSearchClient {

    private const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

    private const val GOOGLE_CONSENT_COOKIES =
        "SOCS=CAESHAgBEhJnd3NfMjAyNDA4MTUtMF9SQzIaAmZyIAEaBgiA_LyaBg; CONSENT=PENDING+987"

    suspend fun uploadImage(
        imagePath: String?,
        engine: ImageSearchEngine
    ): ReverseSearchResult = withContext(Dispatchers.IO) {
        val jpegBytes = loadOptimizedJpegBytes(imagePath)
            ?: return@withContext ReverseSearchResult.FallbackUploadPage(
                url = engine.uploadUrl,
                reason = "Image temporaire introuvable"
            )

        when (engine) {
            ImageSearchEngine.GOOGLE_LENS -> uploadToGoogleLens(jpegBytes)
            ImageSearchEngine.BING_VISUAL -> uploadToBingVisual(jpegBytes)
            ImageSearchEngine.YANDEX_IMAGES -> uploadToYandex(jpegBytes)
            ImageSearchEngine.TINEYE -> uploadToTinEye(jpegBytes)
        }
    }

    private fun uploadToGoogleLens(jpegBytes: ByteArray): ReverseSearchResult {
        seedGoogleConsentCookies()
        val ts = System.currentTimeMillis()
        val endpoints = listOf(
            "https://lens.google.com/v3/upload?hl=fr&re=df&st=$ts&vpw=412&vph=915&ep=subb",
            "https://lens.google.com/v3/upload?hl=fr&st=$ts"
        )

        for (endpoint in endpoints) {
            try {
                val boundary = "----CercleLens${UUID.randomUUID().toString().replace("-", "")}"
                val cookieHeader = mergedCookieHeader("https://lens.google.com/", GOOGLE_CONSENT_COOKIES)
                val conn = openMultipartPost(
                    urlStr = endpoint,
                    origin = "https://lens.google.com",
                    referer = "https://lens.google.com/",
                    boundary = boundary,
                    cookieHeader = cookieHeader,
                    accept = "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8"
                )

                DataOutputStream(conn.outputStream).use { out ->
                    writeTextPart(out, boundary, "image_content", "")
                    writeFilePart(out, boundary, "encoded_image", "cercle_selection.jpg", "image/jpeg", jpegBytes)
                    out.writeBytes("--$boundary--\r\n")
                    out.flush()
                }

                val code = conn.responseCode
                syncResponseCookies(endpoint, conn)
                val location = conn.getHeaderField("Location")

                if (code in 300..399 && !location.isNullOrBlank()) {
                    conn.disconnect()
                    val resolved = resolveUrl("https://lens.google.com", location)
                    if (!resolved.contains("consent.google.com", ignoreCase = true)) {
                        val finalUrl = followRedirectToResults(resolved)
                        return ReverseSearchResult.RedirectUrl(finalUrl)
                    }
                    continue
                }

                val html = readResponseText(conn, code)
                conn.disconnect()

                // Try extracting real Lens/Google visual search redirect URL from HTML / JS
                extractGoogleLensRedirectUrl(html)?.let { found ->
                    return ReverseSearchResult.RedirectUrl(found)
                }

                if (code in 200..299 && html.length > 6000 && !html.contains("consent.google.com", ignoreCase = true)) {
                    return ReverseSearchResult.HtmlContent("https://lens.google.com/", html)
                }
            } catch (_: Exception) {
                // Try next endpoint
            }
        }

        return ReverseSearchResult.FallbackUploadPage(
            url = ImageSearchEngine.GOOGLE_LENS.uploadUrl,
            reason = "Google Lens Web a demandé une vérification — ouvrez directement dans l’app Google Lens pour un résultat instantané."
        )
    }

    private fun extractGoogleLensRedirectUrl(html: String): String? {
        if (html.isBlank()) return null
        val patterns = listOf(
            Regex("""https://lens\.google\.com/search\?[^"'\s<>\\]+"""),
            Regex("""https://www\.google\.com/search\?[^"'\s<>\\]*vsrid=[^"'\s<>\\]+"""),
            Regex("""content=["']\d+;\s*url=([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""window\.location(?:\.href)?\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        )
        for (regex in patterns) {
            val match = regex.find(html) ?: continue
            val raw = (match.groupValues.getOrNull(1)?.takeIf { it.isNotBlank() } ?: match.value)
                .replace("\\u003d", "=")
                .replace("\\u0026", "&")
                .replace("\\/", "/")
                .replace("&amp;", "&")
                .trim()
            val resolved = resolveUrl("https://lens.google.com", raw)
            if (resolved.startsWith("https://") &&
                !resolved.contains("consent.google.com", ignoreCase = true) &&
                (resolved.contains("lens.google.com/search") ||
                    resolved.contains("vsrid=") ||
                    resolved.contains("google.com/search"))
            ) {
                return resolved
            }
        }
        return null
    }

    private fun uploadToBingVisual(jpegBytes: ByteArray): ReverseSearchResult {
        val endpoints = listOf(
            "https://www.bing.com/images/search?view=detailv2&iss=sbiupload&FORM=SBIHMP&sbifnm=cercle_selection.jpg&cc=fr&setlang=fr",
            "https://www.bing.com/images/vsasync?FORM=SBIHMP&iss=sbiupload&view=detailv2&cc=fr&setlang=fr"
        )

        for (endpoint in endpoints) {
            try {
                val boundary = "----CercleBing${UUID.randomUUID().toString().replace("-", "")}"
                val cookieHeader = mergedCookieHeader("https://www.bing.com/", null)
                val conn = openMultipartPost(
                    urlStr = endpoint,
                    origin = "https://www.bing.com",
                    referer = "https://www.bing.com/visualsearch",
                    boundary = boundary,
                    cookieHeader = cookieHeader,
                    accept = "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
                )

                DataOutputStream(conn.outputStream).use { out ->
                    writeTextPart(out, boundary, "cbir", "sbi")
                    writeTextPart(out, boundary, "cbirPage", "sbi")
                    writeTextPart(out, boundary, "imgurl", "")
                    writeFilePart(out, boundary, "imageBin", "cercle_selection.jpg", "image/jpeg", jpegBytes)
                    out.writeBytes("--$boundary--\r\n")
                    out.flush()
                }

                val code = conn.responseCode
                syncResponseCookies(endpoint, conn)
                val location = conn.getHeaderField("Location")

                if (code in 300..399 && !location.isNullOrBlank()) {
                    conn.disconnect()
                    val resolved = resolveUrl("https://www.bing.com", location)
                    return ReverseSearchResult.RedirectUrl(resolved)
                }

                val html = readResponseText(conn, code)
                conn.disconnect()

                // Look for direct bcid / insights redirect URL inside Bing's response
                extractBingVisualRedirectUrl(html)?.let { found ->
                    return ReverseSearchResult.RedirectUrl(found)
                }

                if (code in 200..299 && html.length > 4500 &&
                    (html.contains("ins_exp", ignoreCase = true) ||
                        html.contains("imgpt", ignoreCase = true) ||
                        html.contains("b_algo", ignoreCase = true) ||
                        html.contains("bcid", ignoreCase = true) ||
                        html.contains("insights", ignoreCase = true))
                ) {
                    return ReverseSearchResult.HtmlContent("https://www.bing.com/", html)
                }
            } catch (_: Exception) {
                // Try next endpoint
            }
        }

        return ReverseSearchResult.FallbackUploadPage(
            url = ImageSearchEngine.BING_VISUAL.uploadUrl,
            reason = "Bing Visual Search n’a pas répondu directement — tentative dans la page intégrée."
        )
    }

    private fun extractBingVisualRedirectUrl(html: String): String? {
        if (html.isBlank()) return null
        val bcidRegex = Regex("""[?&]bcid=([A-Za-z0-9._-]+)""")
        val bcid = bcidRegex.find(html)?.groupValues?.getOrNull(1)
        if (!bcid.isNullOrBlank()) {
            return "https://www.bing.com/images/search?view=detailv2&iss=sbi&FORM=SBIHMP&bcid=${URLEncoder.encode(bcid, "UTF-8")}&setlang=fr&cc=fr"
        }
        val redirectRegex = Regex("""https://www\.bing\.com/images/search\?[^"'\s<>\\]*(?:bcid=|sbi|insightsToken=)[^"'\s<>\\]+""")
        val match = redirectRegex.find(html)?.value
            ?.replace("\\u0026", "&")
            ?.replace("&amp;", "&")
        return match?.takeIf { it.startsWith("https://") }
    }

    private fun uploadToYandex(jpegBytes: ByteArray): ReverseSearchResult {
        return try {
            val endpoint =
                "https://yandex.com/images/search?rpt=imageview&format=json&request=%7B%22blocks%22%3A%5B%7B%22block%22%3A%22cbir-uploader__get-cbir-id%22%7D%5D%7D"
            val boundary = "----CercleYandex${UUID.randomUUID().toString().replace("-", "")}"
            val conn = openMultipartPost(
                urlStr = endpoint,
                origin = "https://yandex.com",
                referer = "https://yandex.com/images/",
                boundary = boundary,
                cookieHeader = mergedCookieHeader("https://yandex.com/", null),
                accept = "application/json,text/html,*/*"
            )

            DataOutputStream(conn.outputStream).use { out ->
                writeFilePart(out, boundary, "upfile", "cercle_selection.jpg", "image/jpeg", jpegBytes)
                out.writeBytes("--$boundary--\r\n")
                out.flush()
            }

            val code = conn.responseCode
            syncResponseCookies(endpoint, conn)
            val location = conn.getHeaderField("Location")
            if (code in 300..399 && !location.isNullOrBlank()) {
                conn.disconnect()
                return ReverseSearchResult.RedirectUrl(resolveUrl("https://yandex.com", location))
            }

            val body = readResponseText(conn, code)
            conn.disconnect()

            if (code in 200..299 && body.trimStart().startsWith("{")) {
                val blocks = JSONObject(body).optJSONArray("blocks")
                val params = blocks?.optJSONObject(0)?.optJSONObject("params")
                val cbirId = params?.optString("cbirId").orEmpty()
                val originalUrl = params?.optString("url").orEmpty()
                if (cbirId.isNotBlank()) {
                    val resultUrl = if (originalUrl.isNotBlank()) {
                        "https://yandex.com/images/search?rpt=imageview&cbir_id=$cbirId&url=${URLEncoder.encode(originalUrl, "UTF-8")}"
                    } else {
                        "https://yandex.com/images/search?rpt=imageview&cbir_id=$cbirId"
                    }
                    return ReverseSearchResult.RedirectUrl(resultUrl)
                }
            }

            ReverseSearchResult.FallbackUploadPage(
                url = ImageSearchEngine.YANDEX_IMAGES.uploadUrl,
                reason = "Envoi automatique Yandex indisponible."
            )
        } catch (_: Exception) {
            ReverseSearchResult.FallbackUploadPage(
                url = ImageSearchEngine.YANDEX_IMAGES.uploadUrl,
                reason = "Connexion Yandex Images impossible."
            )
        }
    }

    private fun uploadToTinEye(jpegBytes: ByteArray): ReverseSearchResult {
        return try {
            val endpoint = "https://tineye.com/search"
            val boundary = "----CercleTinEye${UUID.randomUUID().toString().replace("-", "")}"
            val conn = openMultipartPost(
                urlStr = endpoint,
                origin = "https://tineye.com",
                referer = "https://tineye.com/",
                boundary = boundary,
                cookieHeader = mergedCookieHeader("https://tineye.com/", null),
                accept = "text/html,application/xhtml+xml,*/*"
            )

            DataOutputStream(conn.outputStream).use { out ->
                writeFilePart(out, boundary, "image", "cercle_selection.jpg", "image/jpeg", jpegBytes)
                out.writeBytes("--$boundary--\r\n")
                out.flush()
            }

            val code = conn.responseCode
            syncResponseCookies(endpoint, conn)
            val location = conn.getHeaderField("Location")
            if (code in 300..399 && !location.isNullOrBlank()) {
                conn.disconnect()
                return ReverseSearchResult.RedirectUrl(resolveUrl("https://tineye.com", location))
            }

            val body = readResponseText(conn, code)
            conn.disconnect()

            if (code in 200..299 && body.length > 2000) {
                return ReverseSearchResult.HtmlContent("https://tineye.com/", body)
            }

            ReverseSearchResult.FallbackUploadPage(
                url = ImageSearchEngine.TINEYE.uploadUrl,
                reason = "Envoi automatique TinEye indisponible."
            )
        } catch (_: Exception) {
            ReverseSearchResult.FallbackUploadPage(
                url = ImageSearchEngine.TINEYE.uploadUrl,
                reason = "Connexion TinEye impossible."
            )
        }
    }

    private fun followRedirectToResults(startUrl: String): String {
        var current = startUrl
        repeat(3) {
            try {
                val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", MOBILE_UA)
                    setRequestProperty("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8")
                    mergedCookieHeader(current, if (current.contains("google.")) GOOGLE_CONSENT_COOKIES else null)
                        ?.let { setRequestProperty("Cookie", it) }
                }
                val code = conn.responseCode
                syncResponseCookies(current, conn)
                val next = conn.getHeaderField("Location")
                conn.disconnect()
                if (code in 300..399 && !next.isNullOrBlank()) {
                    val base = try {
                        val u = URL(current)
                        "${u.protocol}://${u.host}"
                    } catch (_: Exception) {
                        "https://www.google.com"
                    }
                    val resolved = resolveUrl(base, next)
                    if (resolved.contains("consent.google.com", ignoreCase = true)) {
                        return current
                    }
                    current = resolved
                } else {
                    return current
                }
            } catch (_: Exception) {
                return current
            }
        }
        return current
    }

    private fun openMultipartPost(
        urlStr: String,
        origin: String,
        referer: String,
        boundary: String,
        cookieHeader: String?,
        accept: String
    ): HttpURLConnection {
        return (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            doInput = true
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout = 18_000
            setRequestProperty("User-Agent", MOBILE_UA)
            setRequestProperty("Accept", accept)
            setRequestProperty("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.8")
            setRequestProperty("Origin", origin)
            setRequestProperty("Referer", referer)
            setRequestProperty("sec-ch-ua", "\"Chromium\";v=\"128\", \"Not;A=Brand\";v=\"24\", \"Google Chrome\";v=\"128\"")
            setRequestProperty("sec-ch-ua-mobile", "?1")
            setRequestProperty("sec-ch-ua-platform", "\"Android\"")
            setRequestProperty("Sec-Fetch-Dest", "document")
            setRequestProperty("Sec-Fetch-Mode", "navigate")
            setRequestProperty("Sec-Fetch-Site", "same-origin")
            if (!cookieHeader.isNullOrBlank()) {
                setRequestProperty("Cookie", cookieHeader)
            }
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
    }

    private fun seedGoogleConsentCookies() {
        try {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            cm.setCookie(
                "https://lens.google.com/",
                "SOCS=CAESHAgBEhJnd3NfMjAyNDA4MTUtMF9SQzIaAmZyIAEaBgiA_LyaBg; Path=/; Domain=.google.com; Secure"
            )
            cm.setCookie(
                "https://www.google.com/",
                "SOCS=CAESHAgBEhJnd3NfMjAyNDA4MTUtMF9SQzIaAmZyIAEaBgiA_LyaBg; Path=/; Domain=.google.com; Secure"
            )
            cm.flush()
        } catch (_: Exception) {
            // Safe ignore in unit tests / restricted WebView states
        }
    }

    private fun syncResponseCookies(url: String, conn: HttpURLConnection) {
        try {
            val cm = CookieManager.getInstance()
            val headers = conn.headerFields ?: return
            headers.forEach { (key, values) ->
                if (key.equals("Set-Cookie", ignoreCase = true)) {
                    values.forEach { cookie ->
                        if (!cookie.isNullOrBlank()) cm.setCookie(url, cookie)
                    }
                }
            }
            cm.flush()
        } catch (_: Exception) {
            // Safe ignore
        }
    }

    private fun mergedCookieHeader(url: String, extra: String?): String? {
        val existing = try {
            CookieManager.getInstance().getCookie(url)
        } catch (_: Exception) {
            null
        }
        return listOfNotNull(
            existing?.takeIf { it.isNotBlank() },
            extra?.takeIf { it.isNotBlank() }
        ).joinToString("; ").ifBlank { null }
    }

    private fun readResponseText(conn: HttpURLConnection, code: Int): String {
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        return stream?.let {
            BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
        }.orEmpty()
    }

    private fun writeTextPart(
        out: DataOutputStream,
        boundary: String,
        name: String,
        value: String
    ) {
        out.writeBytes("--$boundary\r\n")
        out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
        out.writeBytes("$value\r\n")
    }

    private fun writeFilePart(
        out: DataOutputStream,
        boundary: String,
        fieldName: String,
        fileName: String,
        contentType: String,
        bytes: ByteArray
    ) {
        out.writeBytes("--$boundary\r\n")
        out.writeBytes("Content-Disposition: form-data; name=\"$fieldName\"; filename=\"$fileName\"\r\n")
        out.writeBytes("Content-Type: $contentType\r\n\r\n")
        out.write(bytes)
        out.writeBytes("\r\n")
    }

    private fun resolveUrl(base: String, location: String): String {
        return when {
            location.startsWith("http://") || location.startsWith("https://") -> location
            location.startsWith("//") -> "https:$location"
            location.startsWith("/") -> "$base$location"
            else -> "$base/$location"
        }
    }

    private fun loadOptimizedJpegBytes(imagePath: String?): ByteArray? {
        if (imagePath.isNullOrBlank()) return null
        val file = File(imagePath)
        if (!file.exists()) return null

        var decoded: Bitmap? = null
        var resized: Bitmap? = null
        return try {
            decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val longest = maxOf(decoded.width, decoded.height).coerceAtLeast(1)
            val shortest = minOf(decoded.width, decoded.height).coerceAtLeast(1)
            val target = when {
                longest > 1400 -> {
                    val ratio = 1400f / longest
                    resized = Bitmap.createScaledBitmap(
                        decoded,
                        (decoded.width * ratio).toInt().coerceAtLeast(120),
                        (decoded.height * ratio).toInt().coerceAtLeast(120),
                        true
                    )
                    resized
                }
                shortest < 400 -> {
                    val ratio = 400f / shortest
                    resized = Bitmap.createScaledBitmap(
                        decoded,
                        (decoded.width * ratio).toInt().coerceAtMost(1400),
                        (decoded.height * ratio).toInt().coerceAtMost(1400),
                        true
                    )
                    resized
                }
                else -> decoded
            }
            val baos = ByteArrayOutputStream()
            target.compress(Bitmap.CompressFormat.JPEG, 94, baos)
            baos.toByteArray()
        } catch (_: Exception) {
            null
        } finally {
            if (resized != null && resized !== decoded && !resized.isRecycled) resized.recycle()
            if (decoded != null && !decoded.isRecycled) decoded.recycle()
        }
    }
}
