package dev.treequill.app.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class SanitizedPhoto(
    val localPath: String,
    val mimeType: String = "image/jpeg",
    val ext: String = "jpg",
    val sizeBytes: Int
)

/**
 * Decodes, auto-orients, resizes (max 1600px), compresses (<= 5 MB), and strips EXIF metadata
 * (including raw phone GPS tags) into persistent app storage for reliable offline & online upload.
 */
object ImageSanitizer {
    private const val MAX_INPUT_BYTES = 20 * 1024 * 1024L
    private const val MAX_UPLOAD_BYTES = 5 * 1024 * 1024
    private const val MAX_DIMENSION = 1600

    suspend fun sanitizeUri(context: Context, uri: Uri): SanitizedPhoto = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val rawBytes = resolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > MAX_INPUT_BYTES) {
                    throw UserFacingException("Selected photo is too large (max 20 MB before automatic compression).")
                }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        } ?: throw UserFacingException("Could not read selected photo from device.")

        sanitizeBytes(context, rawBytes)
    }

    suspend fun sanitizeFile(context: Context, file: File): SanitizedPhoto = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() <= 0L) {
            throw UserFacingException("Captured photo file is empty. Please retake the photo.")
        }
        if (file.length() > MAX_INPUT_BYTES) {
            throw UserFacingException("Selected photo is too large (max 20 MB before automatic compression).")
        }
        sanitizeBytes(context, file.readBytes())
    }

    private fun sanitizeBytes(context: Context, rawBytes: ByteArray): SanitizedPhoto {
        if (rawBytes.isEmpty()) {
            throw UserFacingException("Selected photo is empty. Please take or pick another photo.")
        }

        val orientation = try {
            rawBytes.inputStream().use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw UserFacingException("Could not decode this photo format. Use the in-app camera or a JPEG/PNG/WebP photo.")
        }

        var sampleSize = 1
        while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > MAX_DIMENSION * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: throw UserFacingException("Could not process image in memory. Try retaking the photo.")

        val oriented = applyExifOrientation(decoded, orientation)
        if (oriented !== decoded) decoded.recycle()

        val scaled = scaleDownIfNeeded(oriented)
        if (scaled !== oriented) oriented.recycle()

        val compressedBytes = encodeUnderLimit(scaled)
        scaled.recycle()

        val dir = File(context.filesDir, "proof_photos").apply { mkdirs() }
        val outFile = File(dir, "proof_${UUID.randomUUID()}.jpg")
        FileOutputStream(outFile).use { fos ->
            fos.write(compressedBytes)
        }

        return SanitizedPhoto(
            localPath = outFile.absolutePath,
            mimeType = "image/jpeg",
            ext = "jpg",
            sizeBytes = compressedBytes.size
        )
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap): Bitmap {
        val maxSide = max(bitmap.width, bitmap.height)
        if (maxSide <= MAX_DIMENSION) return bitmap
        val ratio = MAX_DIMENSION.toFloat() / maxSide.toFloat()
        val w = max(1, (bitmap.width * ratio).roundToInt())
        val h = max(1, (bitmap.height * ratio).roundToInt())
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    private fun encodeUnderLimit(bitmap: Bitmap): ByteArray {
        for (quality in listOf(86, 72, 58, 45)) {
            val out = ByteArrayOutputStream()
            val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (ok && out.size() in 1..MAX_UPLOAD_BYTES) {
                return out.toByteArray()
            }
        }
        throw UserFacingException("Processed image still exceeds 5 MB upload limit.")
    }
}
