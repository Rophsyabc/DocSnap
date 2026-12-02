package com.apreesoarlDoc.docsnap.ui.scanner

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_PDF
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.apreesoarlDoc.docsnap.ui.util.findActivity

/**
 * Production wrapper around Google's ML Kit Document Scanner:
 * - Uses stable play-services-mlkit-document-scanner:16.0.0
 * - Safe Activity unwrapping
 * - Explicit failure callback (handles <1.7 GB RAM or uncached offline first-run)
 */
@Composable
fun rememberDocScannerLauncher(
    pageLimit: Int = 30,
    includePdf: Boolean = true,
    onPdfResult: (pdfUri: Uri, pageCount: Int, pageJpegs: List<Uri>) -> Unit = { _, _, _ -> },
    onJpegPagesResult: (pageJpegs: List<Uri>) -> Unit = {},
    onError: (String) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    val scannerOptions = remember(pageLimit, includePdf) {
        GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(pageLimit)
            .apply {
                if (includePdf) {
                    setResultFormats(RESULT_FORMAT_JPEG, RESULT_FORMAT_PDF)
                } else {
                    setResultFormats(RESULT_FORMAT_JPEG)
                }
            }
            .setScannerMode(SCANNER_MODE_FULL)
            .build()
    }

    val scanner = remember(scannerOptions) { GmsDocumentScanning.getClient(scannerOptions) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        if (activityResult.resultCode == Activity.RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(activityResult.data)
            val jpegUris = scanResult?.pages?.mapNotNull { it.imageUri }.orEmpty()
            val pdf = scanResult?.pdf
            if (pdf != null) {
                onPdfResult(pdf.uri, pdf.pageCount, jpegUris)
            } else if (jpegUris.isNotEmpty()) {
                onJpegPagesResult(jpegUris)
            } else {
                onError("No scanned pages were returned.")
            }
        }
    }

    return remember(activity, scanner, launcher) {
        {
            val hostActivity = activity
            if (hostActivity == null) {
                onError("Unable to open scanner from this screen.")
            } else {
                scanner.getStartScanIntent(hostActivity)
                    .addOnSuccessListener { intentSender ->
                        launcher.launch(IntentSenderRequest.Builder(intentSender).build())
                    }
                    .addOnFailureListener { exc ->
                        onError(
                            exc.localizedMessage
                                ?: "Scanner unavailable. Ensure Google Play Services is updated and device has >=1.7 GB RAM."
                        )
                    }
            }
        }
    }
}
