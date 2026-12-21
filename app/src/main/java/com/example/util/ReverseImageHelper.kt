package com.example.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.min

/**
 * Helper to prepare the actual cropped JPEG image for real reverse image search
 * inside the embedded WebView (injecting the real image File via DataTransfer into
 * the engine's <input type="file"> upload element, never substituting a text description).
 */
object ReverseImageHelper {

    /**
     * Reads [imagePath], scales down safely if huge (max 1024px side) for fast upload,
     * and returns a clean Base64 string representing the JPEG bytes.
     */
    suspend fun encodeImageToBase64(imagePath: String?): String? = withContext(Dispatchers.IO) {
        if (imagePath.isNullOrBlank()) return@withContext null
        val file = File(imagePath)
        if (!file.exists()) return@withContext null

        var decoded: Bitmap? = null
        var scaled: Bitmap? = null
        return@withContext try {
            decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return@withContext null
            val maxDim = 1024
            val longest = maxOf(decoded.width, decoded.height).coerceAtLeast(1)
            val targetBitmap = if (longest > maxDim) {
                val ratio = maxDim.toFloat() / longest.toFloat()
                val newW = (decoded.width * ratio).toInt().coerceAtLeast(64)
                val newH = (decoded.height * ratio).toInt().coerceAtLeast(64)
                scaled = Bitmap.createScaledBitmap(decoded, newW, newH, true)
                scaled
            } else {
                decoded
            }

            val baos = ByteArrayOutputStream()
            targetBitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        } finally {
            if (scaled != null && scaled !== decoded && !scaled.isRecycled) scaled.recycle()
            if (decoded != null && !decoded.isRecycled) decoded.recycle()
        }
    }

    /**
     * Builds a safe JS script that constructs a genuine image/jpeg File object from Base64,
     * populates the page's <input type="file"> via DataTransfer, fires input/change events,
     * and submits the enclosing form on traditional engines (e.g. TinEye).
     * Retries briefly via interval so SPAs (Google Lens, Bing Visual, Yandex) that mount
     * their file input lazily also receive the image automatically.
     */
    fun buildAutoUploadScript(base64Jpeg: String): String {
        val safeB64 = base64Jpeg.replace("'", "").replace("\n", "").replace("\r", "")
        return """
            (function() {
                if (window.__cercleAutoUploaded) return 'already';
                var b64 = '$safeB64';
                function makeFile() {
                    var bin = atob(b64);
                    var len = bin.length;
                    var bytes = new Uint8Array(len);
                    for (var i = 0; i < len; i++) {
                        bytes[i] = bin.charCodeAt(i);
                    }
                    return new File([bytes], 'cercle_selection.jpg', { type: 'image/jpeg' });
                }
                function tryAttach() {
                    if (window.__cercleAutoUploaded) return true;
                    var inputs = document.querySelectorAll('input[type="file"]');
                    var target = null;
                    for (var i = 0; i < inputs.length; i++) {
                        var accept = (inputs[i].getAttribute('accept') || '').toLowerCase();
                        if (!accept || accept.indexOf('image') >= 0 || accept.indexOf('*') >= 0) {
                            target = inputs[i];
                            break;
                        }
                    }
                    if (!target) return false;
                    try {
                        var dt = new DataTransfer();
                        dt.items.add(makeFile());
                        target.files = dt.files;
                        target.dispatchEvent(new Event('input', { bubbles: true }));
                        target.dispatchEvent(new Event('change', { bubbles: true }));
                        window.__cercleAutoUploaded = true;
                        var host = (window.location.hostname || '').toLowerCase();
                        if (target.form && host.indexOf('tineye') >= 0) {
                            setTimeout(function() {
                                try { target.form.submit(); } catch (e) {}
                            }, 250);
                        }
                        return true;
                    } catch (e) {
                        return false;
                    }
                }
                if (tryAttach()) return 'uploaded';
                var attempts = 0;
                var timer = setInterval(function() {
                    attempts++;
                    if (tryAttach() || attempts >= 16) {
                        clearInterval(timer);
                    }
                }, 400);
                return 'waiting';
            })();
        """.trimIndent()
    }

    /**
     * For engines where an upload icon/button must be clicked to mount the file input,
     * attempts a gentle click only once before [buildAutoUploadScript] attaches the image.
     */
    fun buildTriggerUploadDialogHintScript(): String = """
        (function() {
            var inputs = document.querySelectorAll('input[type="file"]');
            if (inputs.length > 0) return 'has_input';
            var buttons = document.querySelectorAll('button, [role="button"], label');
            for (var i = 0; i < buttons.length; i++) {
                var txt = ((buttons[i].innerText || '') + ' ' + (buttons[i].getAttribute('aria-label') || '')).toLowerCase();
                if (txt.indexOf('upload') >= 0 || txt.indexOf('importer') >= 0 || txt.indexOf('image') >= 0) {
                    if (txt.indexOf('lens') >= 0 || txt.indexOf('upload') >= 0 || txt.indexOf('importer') >= 0) {
                        try { buttons[i].click(); return 'clicked'; } catch (e) {}
                    }
                }
            }
            return 'none';
        })();
    """.trimIndent()

    fun formatUploadSizeKb(imagePath: String?): Int {
        if (imagePath.isNullOrBlank()) return 0
        val file = File(imagePath)
        if (!file.exists()) return 0
        return min(99999, (file.length() / 1024L).toInt().coerceAtLeast(1))
    }
}
