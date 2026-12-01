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
        val raw = BitmapFactory.decodeFile(sourcePath)
            ?: throw IllegalStateException("Could not decode captured page image.")
        val upright = applyExifRotation(sourcePath, raw)
        val scaled = scaleDownIfNeeded(upright, maxDimension = 1600)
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
        bookFolderId: String
    ): String = withContext(Dispatchers.IO) {
        val tempFile = File(context.cacheDir, "import_${UUID.randomUUID()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(tempFile).use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("Unable to read selected photo.")
        val result = processAndSaveBitmap(
            context = context,
            sourcePath = tempFile.absolutePath,
            bookFolderId = bookFolderId,
            autoCrop = true,
            enhanceClarity = true
        )
        tempFile.delete()
        result
    }

    suspend fun rotateSavedImage(path: String, degrees: Int = 90): String = withContext(Dispatchers.IO) {
        val bmp = BitmapFactory.decodeFile(path) ?: return@withContext path
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
        FileOutputStream(path).use { fos ->
            rotated.compress(Bitmap.CompressFormat.JPEG, 92, fos)
        }
        if (rotated !== bmp) rotated.recycle()
        bmp.recycle()
        path
    }

    fun loadScaledBitmap(path: String, maxDimension: Int = 1280): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sampleSize = 1
        while (opts.outWidth / sampleSize > maxDimension || opts.outHeight / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeFile(path, decodeOpts)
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
     * Automatically trims dark/unnecessary desk borders around bright paper page edges.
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
            return luma > 135 && maxDiff < 65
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
     * Enhances textbook ink contrast & page clarity for easier reading and Gemini Vision accuracy.
     */
    private fun enhanceDocumentClarity(bitmap: Bitmap): Bitmap {
        val output = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val contrast = 1.18f
        val brightness = -10f
        val cm = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, brightness,
                0f, contrast, 0f, 0f, brightness,
                0f, 0f, contrast, 0f, brightness,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val paint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(bitmap, 0f, 0f, paint)
        return output
    }
}
