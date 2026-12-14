package com.gastosapp.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

/**
 * Extracts text 100% locally from shared image or PDF URIs:
 * - PDF: tries native text extraction via PDFBox first (lazy-initialized); falls back to
 *   PdfRenderer + ML Kit OCR if the PDF is rasterized.
 * - Images: runs bundled ML Kit Text Recognition and sorts lines by visual row/column order.
 */
class ReceiptTextExtractor(private val context: Context) {

    @Volatile
    private var pdfBoxInitialized = false

    private val textRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun extractText(uri: Uri, mimeTypeHint: String?): String = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("No se pudo leer el archivo compartido")

        val isPdf = isPdfFile(uri, mimeTypeHint, bytes)
        if (isPdf) {
            extractFromPdf(bytes)
        } else {
            extractFromImageBytes(bytes)
        }
    }

    private fun isPdfFile(uri: Uri, mimeTypeHint: String?, bytes: ByteArray): Boolean {
        val resolvedMime = mimeTypeHint ?: context.contentResolver.getType(uri)
        if (resolvedMime.equals("application/pdf", ignoreCase = true)) return true
        if (bytes.size >= 4 &&
            bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()
        ) {
            return true
        }
        return false
    }

    private suspend fun extractFromPdf(bytes: ByteArray): String {
        val directText = runCatching {
            if (!pdfBoxInitialized) {
                synchronized(this) {
                    if (!pdfBoxInitialized) {
                        PDFBoxResourceLoader.init(context.applicationContext)
                        pdfBoxInitialized = true
                    }
                }
            }
            PDDocument.load(ByteArrayInputStream(bytes)).use { document ->
                PDFTextStripper().getText(document)
            }
        }.getOrNull()?.trim().orEmpty()

        if (directText.length >= 25) {
            return directText
        }

        // Rasterized PDF fallback: render pages via PdfRenderer and run ML Kit OCR.
        val tempFile = File.createTempFile("receipt_", ".pdf", context.cacheDir)
        return try {
            tempFile.writeBytes(bytes)
            ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount == 0) return ""
                    val pageTexts = mutableListOf<String>()
                    val maxPages = minOf(renderer.pageCount, 2)
                    for (index in 0 until maxPages) {
                        renderer.openPage(index).use { page ->
                            val scale = 2
                            val bitmap = Bitmap.createBitmap(
                                page.width * scale,
                                page.height * scale,
                                Bitmap.Config.ARGB_8888
                            )
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            try {
                                pageTexts.add(recognizeBitmapText(bitmap))
                            } finally {
                                bitmap.recycle()
                            }
                        }
                    }
                    pageTexts.joinToString("\n")
                }
            }
        } finally {
            tempFile.delete()
        }
    }

    private suspend fun extractFromImageBytes(bytes: ByteArray): String {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)

        val maxDim = 2200
        var sampleSize = 1
        while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
            ?: throw IllegalStateException("No se pudo decodificar la imagen")

        return try {
            recognizeBitmapText(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private suspend fun recognizeBitmapText(bitmap: Bitmap): String {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val result: Text = suspendCancellableCoroutine { cont ->
            textRecognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    if (cont.isActive) cont.resume(visionText)
                }
                .addOnFailureListener { exc ->
                    if (cont.isActive) cont.resumeWithException(exc)
                }
        }
        return sortLinesVisually(result)
    }

    /**
     * Orders ML Kit lines top-to-bottom (grouping lines on roughly the same Y baseline
     * left-to-right) so label/value columns stay coherent for pure-Kotlin regex parsers.
     */
    private fun sortLinesVisually(visionText: Text): String {
        val allLines = visionText.textBlocks.flatMap { it.lines }
        if (allLines.isEmpty()) return visionText.text

        val sorted = allLines.sortedWith(
            Comparator { a, b ->
                val boxA = a.boundingBox
                val boxB = b.boundingBox
                if (boxA == null || boxB == null) return@Comparator 0
                val yTolerance = maxOf(10, minOf(boxA.height(), boxB.height()) / 2)
                if (abs(boxA.top - boxB.top) <= yTolerance) {
                    boxA.left.compareTo(boxB.left)
                } else {
                    boxA.top.compareTo(boxB.top)
                }
            }
        )

        val rows = mutableListOf<MutableList<Text.Line>>()
        for (line in sorted) {
            val box = line.boundingBox
            val lastRow = rows.lastOrNull()
            val refBox = lastRow?.firstOrNull()?.boundingBox
            val yTolerance = if (box != null && refBox != null) {
                maxOf(10, minOf(box.height(), refBox.height()) / 2)
            } else {
                12
            }
            if (lastRow != null && box != null && refBox != null && abs(box.top - refBox.top) <= yTolerance) {
                lastRow.add(line)
            } else {
                rows.add(mutableListOf(line))
            }
        }

        return rows.joinToString("\n") { row ->
            row.sortedBy { it.boundingBox?.left ?: 0 }.joinToString(" ") { it.text }
        }
    }
}
