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
import dev.treequill.app.data.ProfileDto
import dev.treequill.app.data.UserAnalyticsDto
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

    suspend fun createAndShareImpactReportPdf(
        context: Context,
        profile: ProfileDto?,
        analytics: UserAnalyticsDto?,
        plantings: List<PlantingRecord>,
        siteUrl: String
    ): File = withContext(Dispatchers.IO) {
        val doc = PdfDocument()
        // A4 portrait (595 x 842 pt)
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        drawImpactReport(page.canvas, profile, analytics, plantings, siteUrl)
        doc.finishPage(page)

        val bytes = ByteArrayOutputStream().use { out ->
            doc.writeTo(out)
            doc.close()
            out.toByteArray()
        }

        val slug = (profile?.username ?: "steward").replace(Regex("[^a-zA-Z0-9_-]"), "").take(20).ifEmpty { "steward" }
        val fileName = "treequill-impact-report-$slug.pdf"
        saveToDownloadsBestEffort(context, fileName, "application/pdf", bytes)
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

    private fun drawImpactReport(
        canvas: Canvas,
        profile: ProfileDto?,
        analytics: UserAnalyticsDto?,
        plantings: List<PlantingRecord>,
        siteUrl: String
    ) {
        canvas.drawRect(0f, 0f, 595f, 842f, Paint().apply { color = COLOR_PAPER })
        canvas.drawRect(24f, 24f, 571f, 818f, Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            color = COLOR_FOREST
        })

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ACCENT
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("TREEQUILL PRO IMPACT REPORT", 44f, 64f, brandPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_FOREST
            textSize = 24f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val stewardName = profile?.displayName?.takeIf { it.isNotBlank() } ?: profile?.username ?: "Treequill Steward"
        canvas.drawText(stewardName.take(36), 44f, 96f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 12f
        }
        val handle = profile?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }.orEmpty()
        val loc = profile?.location?.takeIf { it.isNotBlank() }?.let { "  •  $it" }.orEmpty()
        canvas.drawText("$handle$loc  •  Generated ${java.time.LocalDate.now()}", 44f, 118f, subPaint)

        val totalVerified = analytics?.totalTrees ?: plantings.sumOf { it.acceptedTreesCount.toLong() }
        val totalRecords = analytics?.totalRecords ?: plantings.count { it.plantingPhotos.isNotEmpty() }
        val speciesCount = analytics?.uniqueSpecies ?: plantings.map { it.displaySpeciesName }.distinct().size
        val survival = analytics?.checkedSurvivalRate?.let { String.format(java.util.Locale.US, "%.1f%%", it) } ?: "—"
        val co2Text = if (analytics != null && totalVerified > 0) {
            "${analytics.estimatedAnnualCo2KgLow.toInt()}-${analytics.estimatedAnnualCo2KgHigh.toInt()} kg/yr"
        } else {
            "0 kg/yr"
        }

        val boxPaint = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
            color = Color.parseColor("#CBD5CE")
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_MUTED; textSize = 11f }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_FOREST
            textSize = 20f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }

        val kpis = listOf(
            "Verified Trees" to totalVerified.toString(),
            "Verified Sites" to totalRecords.toString(),
            "Survival Rate" to survival,
            "Est. Annual CO2" to co2Text
        )
        kpis.forEachIndexed { idx, (label, value) ->
            val col = idx % 2
            val row = idx / 2
            val left = 44f + col * 260f
            val top = 142f + row * 78f
            canvas.drawRect(left, top, left + 245f, top + 66f, boxPaint)
            canvas.drawText(label, left + 12f, top + 22f, labelPaint)
            canvas.drawText(value, left + 12f, top + 48f, valuePaint)
        }

        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_FOREST
            textSize = 15f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText("Top Planted Species ($speciesCount total species)", 44f, 330f, sectionPaint)

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TEXT; textSize = 12f }
        val topSpecies = analytics?.bySpecies?.take(7).orEmpty()
        var y = 356f
        if (topSpecies.isEmpty()) {
            canvas.drawText("Upload planting proof photos to populate verified species breakdown.", 44f, y, subPaint)
            y += 24f
        } else {
            val maxT = (topSpecies.maxOfOrNull { it.trees } ?: 1).coerceAtLeast(1)
            val barBg = Paint().apply { color = Color.parseColor("#E3EAE5") }
            val barFill = Paint().apply { color = COLOR_ACCENT }
            topSpecies.forEach { sp ->
                canvas.drawText("${sp.name.take(28)} (${sp.trees})", 44f, y, bodyPaint)
                val barWidth = (sp.trees.toFloat() / maxT.toFloat()) * 260f
                canvas.drawRect(280f, y - 10f, 540f, y, barBg)
                canvas.drawRect(280f, y - 10f, 280f + barWidth, y, barFill)
                y += 24f
            }
        }

        y = maxOf(y + 18f, 545f)
        canvas.drawText("Recent Logged Sites", 44f, y, sectionPaint)
        y += 22f
        plantings.take(6).forEach { p ->
            val line = "${p.plantingDate}  •  ${p.displaySpeciesName.take(22)} (${p.treesCount})  •  ${p.locationName?.take(22) ?: "Site"}"
            canvas.drawText(line, 44f, y, bodyPaint)
            y += 18f
        }

        val profileUrl = if (!profile?.username.isNullOrBlank() && profile?.isProfilePublic == true) {
            "${siteUrl.trimEnd('/')}/u/${profile.username}"
        } else {
            siteUrl.trimEnd('/')
        }
        renderQrBitmap(profileUrl, 96)?.let { qr ->
            canvas.drawBitmap(qr, 452f, 690f, null)
            qr.recycle()
        }
        canvas.drawText("Verify online: $profileUrl", 44f, 764f, subPaint)
        canvas.drawText("Note: CO2 figures are annual estimates for non-offset impact tracking.", 44f, 784f, subPaint)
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
