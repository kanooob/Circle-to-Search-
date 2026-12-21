package com.example.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import com.example.data.model.ScreenTextElement
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min

/**
 * 100% on-device OCR helper backed by ML Kit Text Recognition (bundled Latin model).
 * No images or extracted text ever leave the device for OCR.
 */
object OcrHelper {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /**
     * Recognizes visible text lines on [bitmap] and maps their bounding boxes into
     * normalized [0..1] viewport coordinates matching Compose's ContentScale.Crop transform.
     */
    suspend fun recognizeTextElements(
        bitmap: Bitmap,
        viewportWidth: Float,
        viewportHeight: Float
    ): List<ScreenTextElement> = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext emptyList()
        }
        val visionText = processBitmap(bitmap) ?: return@withContext emptyList()
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        val vw = viewportWidth.coerceAtLeast(1f)
        val vh = viewportHeight.coerceAtLeast(1f)

        val scale = max(vw / bw, vh / bh)
        val offsetX = (vw - bw * scale) / 2f
        val offsetY = (vh - bh * scale) / 2f

        val result = mutableListOf<ScreenTextElement>()
        var idx = 0
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val txt = line.text.trim()
                val box = line.boundingBox ?: continue
                if (txt.isEmpty()) continue

                val left = ((box.left * scale + offsetX) / vw).coerceIn(0f, 1f)
                val top = ((box.top * scale + offsetY) / vh).coerceIn(0f, 1f)
                val right = ((box.right * scale + offsetX) / vw).coerceIn(0f, 1f)
                val bottom = ((box.bottom * scale + offsetY) / vh).coerceIn(0f, 1f)

                if (right - left > 0.015f && bottom - top > 0.01f) {
                    result.add(
                        ScreenTextElement(
                            id = "ocr_${idx++}",
                            text = txt,
                            bounds = RectF(left, top, right, bottom),
                            isNormalized = true
                        )
                    )
                }
            }
        }
        result
    }

    /**
     * Groups contiguous OCR lines into paragraph/heading blocks so full-screen translation
     * translates complete sentences with proper grammar rather than broken wrapped lines.
     */
    suspend fun recognizeTranslationBlocks(
        bitmap: Bitmap,
        viewportWidth: Float,
        viewportHeight: Float
    ): List<ScreenTextElement> = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext emptyList()
        }
        val visionText = processBitmap(bitmap) ?: return@withContext emptyList()
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        val vw = viewportWidth.coerceAtLeast(1f)
        val vh = viewportHeight.coerceAtLeast(1f)

        val scale = max(vw / bw, vh / bh)
        val offsetX = (vw - bw * scale) / 2f
        val offsetY = (vh - bh * scale) / 2f

        val result = mutableListOf<ScreenTextElement>()
        var idx = 0

        for (block in visionText.textBlocks) {
            val validLines = block.lines.filter { it.text.trim().isNotEmpty() && it.boundingBox != null }
            if (validLines.isEmpty()) continue

            // Split a block if there is a wide vertical gap or large font-height shift (e.g. heading vs body)
            val subGroups = mutableListOf<MutableList<Text.Line>>()
            for (line in validLines.sortedBy { it.boundingBox!!.top }) {
                val box = line.boundingBox!!
                val lastGroup = subGroups.lastOrNull()
                if (lastGroup == null) {
                    subGroups.add(mutableListOf(line))
                } else {
                    val prev = lastGroup.last().boundingBox!!
                    val prevH = prev.height().toFloat().coerceAtLeast(1f)
                    val currH = box.height().toFloat().coerceAtLeast(1f)
                    val gap = (box.top - prev.bottom).toFloat()
                    val sizeRatio = max(prevH, currH) / min(prevH, currH)
                    val sameParagraph = gap < prevH * 1.15f && sizeRatio < 1.48f
                    if (sameParagraph) {
                        lastGroup.add(line)
                    } else {
                        subGroups.add(mutableListOf(line))
                    }
                }
            }

            for (group in subGroups) {
                val joinedText = group.joinToString(" ") { line ->
                    val t = line.text.trim()
                    if (t.endsWith("-") && t.length > 2) t.dropLast(1) else t
                }.replace(Regex("""\s+"""), " ").trim()
                if (joinedText.length < 2) continue

                var minL = Int.MAX_VALUE
                var minT = Int.MAX_VALUE
                var maxR = Int.MIN_VALUE
                var maxB = Int.MIN_VALUE
                group.forEach { l ->
                    val b = l.boundingBox ?: return@forEach
                    if (b.left < minL) minL = b.left
                    if (b.top < minT) minT = b.top
                    if (b.right > maxR) maxR = b.right
                    if (b.bottom > maxB) maxB = b.bottom
                }

                val left = ((minL * scale + offsetX) / vw).coerceIn(0f, 1f)
                val top = ((minT * scale + offsetY) / vh).coerceIn(0f, 1f)
                val right = ((maxR * scale + offsetX) / vw).coerceIn(0f, 1f)
                val bottom = ((maxB * scale + offsetY) / vh).coerceIn(0f, 1f)

                if (right - left > 0.015f && bottom - top > 0.012f) {
                    result.add(
                        ScreenTextElement(
                            id = "blk_${idx++}",
                            text = joinedText,
                            bounds = RectF(left, top, right, bottom),
                            isNormalized = true
                        )
                    )
                }
            }
        }
        deduplicateElements(result)
    }

    /**
     * Merges/removes overlapping elements (e.g. Accessibility nodes duplicating ML Kit OCR blocks).
     */
    fun deduplicateElements(elements: List<ScreenTextElement>): List<ScreenTextElement> {
        if (elements.size <= 1) return elements
        val kept = mutableListOf<ScreenTextElement>()
        // Prefer richer OCR blocks (longer clean text) first
        val sorted = elements.sortedByDescending { it.text.length }
        for (candidate in sorted) {
            val overlaps = kept.any { existing ->
                intersectionRatio(existing.bounds, candidate.bounds) > 0.42f
            }
            if (!overlaps) {
                kept.add(candidate)
            }
        }
        return kept.sortedWith(compareBy({ it.bounds.top }, { it.bounds.left }))
    }

    private fun intersectionRatio(a: RectF, b: RectF): Float {
        val left = max(a.left, b.left)
        val top = max(a.top, b.top)
        val right = min(a.right, b.right)
        val bottom = min(a.bottom, b.bottom)
        if (right <= left || bottom <= top) return 0f
        val interArea = (right - left) * (bottom - top)
        val areaA = (a.width() * a.height()).coerceAtLeast(1e-6f)
        val areaB = (b.width() * b.height()).coerceAtLeast(1e-6f)
        return interArea / min(areaA, areaB)
    }

    /**
     * Reads text directly from a cropped JPEG file saved in cache.
     */
    suspend fun recognizeTextInFile(imagePath: String?): String = withContext(Dispatchers.IO) {
        if (imagePath.isNullOrBlank()) return@withContext ""
        val file = File(imagePath)
        if (!file.exists()) return@withContext ""
        val bitmap = try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (_: Exception) {
            null
        } ?: return@withContext ""

        try {
            val visionText = processBitmap(bitmap)
            visionText?.text
                ?.lines()
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.joinToString(" ")
                ?.take(320)
                .orEmpty()
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private suspend fun processBitmap(bitmap: Bitmap): Text? =
        suspendCancellableCoroutine { cont ->
            try {
                val image = InputImage.fromBitmap(bitmap, 0)
                recognizer.process(image)
                    .addOnSuccessListener { text ->
                        if (cont.isActive) cont.resume(text)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
}
