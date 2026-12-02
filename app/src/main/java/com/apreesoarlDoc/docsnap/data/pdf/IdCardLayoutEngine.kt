package com.apreesoarlDoc.docsnap.data.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.min

/**
 * Places Front and Back scans of an ID Card / Passport / Driver's License
 * onto a single printable A4 PDF page (595 x 842 pt) with balanced margins.
 */
class IdCardLayoutEngine(private val context: Context) {

    suspend fun createTwoSidedA4Pdf(
        frontUri: Uri,
        backUri: Uri,
        outputFile: File
    ): PdfOperationResult = withContext(Dispatchers.IO) {
        val tempOutput = File(outputFile.parentFile, "${outputFile.name}.tmp")
        var frontBitmap: Bitmap? = null
        var backBitmap: Bitmap? = null

        try {
            outputFile.parentFile?.mkdirs()

            frontBitmap = decodeSampledBitmap(frontUri, MAX_IMAGE_DIM_PX)
                ?: return@withContext PdfOperationResult.Failure(
                    PdfErrorType.FILE_NOT_FOUND,
                    "Could not read front side image."
                )
            backBitmap = decodeSampledBitmap(backUri, MAX_IMAGE_DIM_PX)
                ?: return@withContext PdfOperationResult.Failure(
                    PdfErrorType.FILE_NOT_FOUND,
                    "Could not read back side image."
                )

            PDDocument().use { doc ->
                val a4 = PDRectangle.A4 // 595.28 x 841.89 pt
                val page = PDPage(a4)
                doc.addPage(page)

                val pageWidth = a4.width
                val pageHeight = a4.height
                val marginX = 56f
                val marginY = 56f
                val slotGap = 36f
                val maxSlotWidth = pageWidth - (marginX * 2f)
                val maxSlotHeight = (pageHeight - (marginY * 2f) - slotGap) / 2f

                val frontImage = JPEGFactory.createFromImage(doc, frontBitmap, 0.88f)
                val backImage = JPEGFactory.createFromImage(doc, backBitmap, 0.88f)

                val frontRect = fitCentered(
                    imgW = frontBitmap.width.toFloat(),
                    imgH = frontBitmap.height.toFloat(),
                    boxX = marginX,
                    boxY = pageHeight - marginY - maxSlotHeight,
                    boxW = maxSlotWidth,
                    boxH = maxSlotHeight
                )

                val backRect = fitCentered(
                    imgW = backBitmap.width.toFloat(),
                    imgH = backBitmap.height.toFloat(),
                    boxX = marginX,
                    boxY = marginY,
                    boxW = maxSlotWidth,
                    boxH = maxSlotHeight
                )

                PDPageContentStream(doc, page).use { stream ->
                    stream.drawImage(
                        frontImage,
                        frontRect.x,
                        frontRect.y,
                        frontRect.width,
                        frontRect.height
                    )

                    // Subtle dashed-style center divider line for cutting/alignment
                    val midY = pageHeight / 2f
                    stream.setStrokingColor(190, 196, 204)
                    stream.setLineWidth(0.75f)
                    stream.setLineDashPattern(floatArrayOf(6f, 6f), 0f)
                    stream.moveTo(marginX, midY)
                    stream.lineTo(pageWidth - marginX, midY)
                    stream.stroke()

                    stream.drawImage(
                        backImage,
                        backRect.x,
                        backRect.y,
                        backRect.width,
                        backRect.height
                    )
                }

                doc.save(tempOutput)
            }

            if (outputFile.exists()) outputFile.delete()
            if (!tempOutput.renameTo(outputFile)) {
                tempOutput.copyTo(outputFile, overwrite = true)
                tempOutput.delete()
            }

            PdfOperationResult.Success(
                outputFile = outputFile,
                pageCount = 1,
                sizeBytes = outputFile.length()
            )
        } catch (e: OutOfMemoryError) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.OUT_OF_MEMORY,
                "Out of memory while composing ID card PDF."
            )
        } catch (e: IOException) {
            tempOutput.delete()
            PdfOperationResult.Failure(
                PdfErrorType.IO_ERROR,
                e.localizedMessage ?: "Failed to create ID card PDF."
            )
        } finally {
            frontBitmap?.recycle()
            backBitmap?.recycle()
        }
    }

    private fun decodeSampledBitmap(uri: Uri, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: return null

        val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, maxDim)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }

    internal data class PlacedRect(val x: Float, val y: Float, val width: Float, val height: Float)

    companion object {
        private const val MAX_IMAGE_DIM_PX = 1800

        internal fun fitCentered(
            imgW: Float,
            imgH: Float,
            boxX: Float,
            boxY: Float,
            boxW: Float,
            boxH: Float
        ): PlacedRect {
            val scale = min(boxW / imgW.coerceAtLeast(1f), boxH / imgH.coerceAtLeast(1f))
            val drawW = imgW * scale
            val drawH = imgH * scale
            val drawX = boxX + (boxW - drawW) / 2f
            val drawY = boxY + (boxH - drawH) / 2f
            return PlacedRect(drawX, drawY, drawW, drawH)
        }

        internal fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
            var inSampleSize = 1
            while ((width / inSampleSize) > maxDim || (height / inSampleSize) > maxDim) {
                inSampleSize *= 2
            }
            return inSampleSize
        }
    }
}
