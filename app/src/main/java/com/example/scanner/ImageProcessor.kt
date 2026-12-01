package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs

object ImageProcessor {

    suspend fun processAndSaveBitmap(
        context: Context,
        sourcePath: String,
        bookFolderId: String,
        autoCrop: Boolean = true,
        enhanceClarity: Boolean = true
    ): String = withContext(Dispatchers.IO) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourcePath, opts)
        var sampleSize = 1
        while (opts.outWidth / sampleSize > 2400 || opts.outHeight / sampleSize > 2400) {
            sampleSize *= 2
        }
        val raw = BitmapFactory.decodeFile(sourcePath, BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }) ?: throw IllegalStateException("Could not decode captured page image.")

        val upright = applyExifRotation(sourcePath, raw)
        val scaled = scaleDownIfNeeded(upright, maxDimension = 1800)
        val cropped = if (autoCrop) autoDetectAndCropPage(scaled) else scaled
        val enhanced = if (enhanceClarity) enhanceDocumentClarity(cropped) else cropped

        val outDir = File(context.filesDir, "scanned_books/$bookFolderId").apply { mkdirs() }
        val outFile = File(outDir, "page_${UUID.randomUUID().toString().take(8)}.jpg")
        FileOutputStream(outFile).use { fos ->
            enhanced.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        if (enhanced !== cropped && !enhanced.isRecycled) enhanced.recycle()
        if (cropped !== scaled && !cropped.isRecycled) cropped.recycle()
        if (scaled !== upright && !scaled.isRecycled) scaled.recycle()
        if (upright !== raw && !upright.isRecycled) upright.recycle()
        outFile.absolutePath
    }

    suspend fun importFromUriAndSave(
        context: Context,
        uri: Uri,
        bookFolderId: String,
        autoCrop: Boolean = true,
        enhanceClarity: Boolean = true
    ): String = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "import_${UUID.randomUUID()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(tempFile).use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("Unable to read selected photo.")
        try {
            processAndSaveBitmap(
                context = context,
                sourcePath = tempFile.absolutePath,
                bookFolderId = bookFolderId,
                autoCrop = autoCrop,
                enhanceClarity = enhanceClarity
            )
        } finally {
            tempFile.delete()
        }
    }

    suspend fun rotateSavedImage(path: String, degrees: Int = 90): String = withContext(Dispatchers.IO) {
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0) return@withContext path
        val bmp = BitmapFactory.decodeFile(path) ?: return@withContext path
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        FileOutputStream(path).use { fos ->
            rotated.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        if (rotated !== bmp) rotated.recycle()
        bmp.recycle()
        path
    }

    fun loadScaledBitmap(path: String, maxDimension: Int = 1600): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sampleSize = 1
        while (opts.outWidth / sampleSize > maxDimension || opts.outHeight / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(path, decodeOpts) ?: return null
        val finalBmp = scaleDownIfNeeded(decoded, maxDimension)
        if (finalBmp !== decoded && !decoded.isRecycled) {
            decoded.recycle()
        }
        return finalBmp
    }

    fun computeFileSignature(path: String): String {
        val f = File(path)
        return "${f.length()}_${f.lastModified()}"
    }

    /**
     * Quick local check to catch pitch-dark or completely uniform/blank images before hitting Gemini.
     * Returns a user-facing issue message if unusable, or null if acceptable.
     */
    fun assessImageClarity(bitmap: Bitmap): String? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 120 || h < 120) {
            return "The captured image is too small. Please retake a full photo of the textbook page."
        }
        val stepX = (w / 40).coerceAtLeast(1)
        val stepY = (h / 40).coerceAtLeast(1)
        var sumLuma = 0.0
        var sumDiff = 0.0
        var count = 0
        var prevLuma = -1.0

        for (y in h / 10 until (9 * h) / 10 step stepY) {
            for (x in w / 10 until (9 * w) / 10 step stepX) {
                val p = bitmap.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val luma = 0.299 * r + 0.587 * g + 0.114 * b
                sumLuma += luma
                if (prevLuma >= 0.0) {
                    sumDiff += abs(luma - prevLuma)
                }
                prevLuma = luma
                count++
            }
        }
        if (count == 0) return null
        val avgLuma = sumLuma / count
        val avgEdge = sumDiff / count
        if (avgLuma < 28.0) {
            return "The photo is too dark to read printed text. Please use better lighting and retake."
        }
        if (avgEdge < 2.2) {
            return "No clear printed text detected (image looks blank or very blurry). Please retake a sharp photo."
        }
        return null
    }

    private fun applyExifRotation(path: String, bitmap: Bitmap): Bitmap {
        val exif = try { ExifInterface(path) } catch (_: Exception) { return bitmap }
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
        val angle = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (angle == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(angle) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDimension && h <= maxDimension) return bitmap
        val ratio = minOf(maxDimension.toFloat() / w, maxDimension.toFloat() / h)
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    /**
     * Automatically trims dark/unnecessary desk borders around paper page edges.
     */
    private fun autoDetectAndCropPage(bitmap: Bitmap): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 200 || h < 200) return bitmap

        val stepX = (w / 48).coerceAtLeast(1)
        val stepY = (h / 48).coerceAtLeast(1)

        fun isPaperPixel(pixel: Int): Boolean {
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            val luma = (0.299 * r + 0.587 * g + 0.114 * b)
            val maxDiff = maxOf(abs(r - g), abs(g - b), abs(r - b))
            return luma > 130 && maxDiff < 70
        }

        var top = 0
        for (y in 0 until h / 4 step stepY) {
            var bright = 0
            var total = 0
            for (x in w / 6 until (5 * w) / 6 step stepX) {
                total++
                if (isPaperPixel(bitmap.getPixel(x, y))) bright++
            }
            if (total > 0 && bright.toFloat() / total > 0.45f) {
                top = (y - stepY).coerceAtLeast(0)
                break
            }
        }

        var bottom = h
        for (y in h - 1 downTo (3 * h) / 4 step stepY) {
            var bright = 0
            var total = 0
            for (x in w / 6 until (5 * w) / 6 step stepX) {
                total++
                if (isPaperPixel(bitmap.getPixel(x, y))) bright++
            }
            if (total > 0 && bright.toFloat() / total > 0.45f) {
                bottom = (y + stepY).coerceAtMost(h)
                break
            }
        }

        var left = 0
        for (x in 0 until w / 4 step stepX) {
            var bright = 0
            var total = 0
            for (y in h / 6 until (5 * h) / 6 step stepY) {
                total++
                if (isPaperPixel(bitmap.getPixel(x, y))) bright++
            }
            if (total > 0 && bright.toFloat() / total > 0.45f) {
                left = (x - stepX).coerceAtLeast(0)
                break
            }
        }

        var right = w
        for (x in w - 1 downTo (3 * w) / 4 step stepX) {
            var bright = 0
            var total = 0
            for (y in h / 6 until (5 * h) / 6 step stepY) {
                total++
                if (isPaperPixel(bitmap.getPixel(x, y))) bright++
            }
            if (total > 0 && bright.toFloat() / total > 0.45f) {
                right = (x + stepX).coerceAtMost(w)
                break
            }
        }

        val cropW = right - left
        val cropH = bottom - top
        if (cropW < w * 0.55f || cropH < h * 0.55f) return bitmap
        return Bitmap.createBitmap(bitmap, left, top, cropW, cropH)
    }

    /**
     * Gentle clarity enhancement that sharpens ink contrast without washing out small printed text.
     */
    private fun enhanceDocumentClarity(bitmap: Bitmap): Bitmap {
        val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val contrast = 1.08f
        val brightness = -2f
        val cm = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, brightness,
                0f, contrast, 0f, 0f, brightness,
                0f, 0f, contrast, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        return output
    }
}
