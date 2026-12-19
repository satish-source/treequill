package dev.treequill.app.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dev.treequill.app.data.CertificateDto
import dev.treequill.app.data.PlantingRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

object PdfAndExportHelper {
    private val COLOR_FOREST = Color.parseColor("#163020")
    private val COLOR_ACCENT = Color.parseColor("#2E6F40")
    private val COLOR_PAPER = Color.parseColor("#FAF9F6")
    private val COLOR_TEXT = Color.parseColor("#1A211C")
    private val COLOR_MUTED = Color.parseColor("#4B584F")

    suspend fun createAndShareCertificatePdf(
        context: Context,
        cert: CertificateDto,
        siteUrl: String
    ): File = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        // A4 landscape (842 x 595 pt)
        val pageInfo = PdfDocument.PageInfo.Builder(842, 595, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        drawCertificate(canvas, cert, siteUrl)
        doc.finishPage(page)

        val bytes = ByteArrayOutputStream().use { out ->
            doc.writeTo(out)
            doc.close()
            out.toByteArray()
        }

        val fileName = "treequill-certificate-${cert.code}.pdf"
        saveToDownloadsBestEffort(context, fileName, "application/pdf", bytes)
        writeCacheShareFile(context, fileName, bytes)
    }

    suspend fun createAndShareTreeTagPdf(
        context: Context,
        planting: PlantingRecord,
        siteUrl: String
    ): File = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        // Compact printable QR stake tag card (420 x 595 pt)
        val pageInfo = PdfDocument.PageInfo.Builder(420, 595, 1).create()
        val page = doc.startPage(pageInfo)
        drawTreeTag(page.canvas, planting, siteUrl)
        doc.finishPage(page)

        val bytes = ByteArrayOutputStream().use { out ->
            doc.writeTo(out)
            doc.close()
            out.toByteArray()
        }

        val slug = planting.displaySpeciesName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(24).ifEmpty { "tree" }
        val fileName = "treequill-qr-tag-$slug.pdf"
        saveToDownloadsBestEffort(context, fileName, "application/pdf", bytes)
        writeCacheShareFile(context, fileName, bytes)
    }

    suspend fun createAndShareTextExport(
        context: Context,
        fileName: String,
        mimeType: String,
        content: String
    ): File = withContext(Dispatchers.IO) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        saveToDownloadsBestEffort(context, fileName, mimeType, bytes)
        writeCacheShareFile(context, fileName, bytes)
    }

    fun shareFile(context: Context, file: File, mimeType: String, title: String) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun drawCertificate(canvas: Canvas, cert: CertificateDto, siteUrl: String) {
        val bgPaint = Paint().apply { color = COLOR_PAPER }
        canvas.drawRect(0f, 0f, 842f, 595f, bgPaint)

        val outerBorder = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = COLOR_FOREST
        }
        canvas.drawRect(28f, 28f, 814f, 567f, outerBorder)

        val innerBorder = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
            color = COLOR_ACCENT
        }
        canvas.drawRect(38f, 38f, 804f, 557f, innerBorder)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            textSize = 14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("TREEQUILL", 68f, 92f, brandPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_FOREST
            textSize = 32f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText("Certificate of Tree Planting Record", 68f, 148f, titlePaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 14f
        }
        canvas.drawText("This certificate records photo-verified planting entries logged in Treequill for:", 68f, 198f, labelPaint)

        val recipientPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = 28f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText(cert.recipientName.take(44), 68f, 248f, recipientPaint)

        val metricPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_FOREST
            textSize = 20f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(
            "${cert.treeCountSnapshot} Verified Trees   |   ${cert.speciesCountSnapshot} Species",
            68f,
            312f,
            metricPaint
        )

        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 12f
        }
        canvas.drawText("Verification Code: ${cert.code}", 68f, 380f, metaPaint)
        canvas.drawText("Issued Date: ${cert.issuedAt.take(10)}", 68f, 402f, metaPaint)
        val verifyUrl = "${siteUrl.trimEnd('/')}/verify?code=${cert.code}"
        canvas.drawText("Verify online: $verifyUrl", 68f, 424f, metaPaint)
        canvas.drawText("Note: Records reflect user-logged plantings with proof photos; not a carbon offset credit.", 68f, 520f, metaPaint)

        renderQrBitmap(verifyUrl, 130)?.let { qr ->
            canvas.drawBitmap(qr, 636f, 360f, null)
            qr.recycle()
        }
    }

    private fun drawTreeTag(canvas: Canvas, planting: PlantingRecord, siteUrl: String) {
        val bgPaint = Paint().apply { color = COLOR_PAPER }
        canvas.drawRect(0f, 0f, 420f, 595f, bgPaint)

        val border = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = COLOR_FOREST
        }
        canvas.drawRect(24f, 24f, 396f, 571f, border)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            textSize = 13f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("TREEQUILL FIELD STAKE TAG", 48f, 70f, brandPaint)

        val speciesPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_FOREST
            textSize = 24f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        canvas.drawText(planting.displaySpeciesName.take(28), 48f, 114f, speciesPaint)

        val infoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_TEXT
            textSize = 13f
        }
        canvas.drawText("Trees: ${planting.treesCount}   |   Stage: ${planting.condition.label}", 48f, 152f, infoPaint)
        canvas.drawText("Planted: ${planting.plantingDate}", 48f, 176f, infoPaint)
        canvas.drawText("Guard: ${planting.protectionType.label}", 48f, 200f, infoPaint)
        if (!planting.locationName.isNullOrBlank()) {
            canvas.drawText("Site: ${planting.locationName.take(36)}", 48f, 224f, infoPaint)
        }
        val verifyUrl = "${siteUrl.trimEnd('/')}/verify?tree=${planting.id}"
        renderQrBitmap(verifyUrl, 210)?.let { qr ->
            canvas.drawBitmap(qr, 105f, 268f, null)
            qr.recycle()
        }

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 11f
        }
        canvas.drawText("Scan QR to verify planting & growth stage timeline", 64f, 512f, footerPaint)
    }

    private fun renderQrBitmap(content: String, sizePx: Int): Bitmap? {
        return try {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix[x, y]) COLOR_FOREST else COLOR_PAPER)
                }
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun writeCacheShareFile(context: Context, fileName: String, bytes: ByteArray): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName)
        FileOutputStream(file).use { it.write(bytes) }
        return file
    }

    private fun saveToDownloadsBestEffort(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        try {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Treequill")
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
            resolver.openOutputStream(itemUri)?.use { it.write(bytes) }
        } catch (_: Exception) {
            // Share sheet fallback still shares cache file cleanly
        }
    }
}
