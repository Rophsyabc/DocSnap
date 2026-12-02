package com.apreesoarlDoc.docsnap.data.scanner

import android.content.Context
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface ScannerModuleState {
    data object Checking : ScannerModuleState
    data object ReadyOffline : ScannerModuleState
    data object Downloading : ScannerModuleState
    data class Unavailable(val reason: String) : ScannerModuleState
}

/**
 * Pre-warms Google Play Services ML Kit Document Scanner and Text Recognition modules
 * via ModuleInstall API so offline scanning and OCR work without first-run errors.
 */
class ModuleInstallPrewarmer(private val context: Context) {

    private val _state = MutableStateFlow<ScannerModuleState>(ScannerModuleState.Checking)
    val state: StateFlow<ScannerModuleState> = _state.asStateFlow()

    fun prewarm() {
        val options = GmsDocumentScannerOptions.Builder()
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .setResultFormats(
                GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                GmsDocumentScannerOptions.RESULT_FORMAT_PDF
            )
            .build()

        val scannerClient = GmsDocumentScanning.getClient(options)
        val ocrClient = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val moduleInstallClient = ModuleInstall.getClient(context)

        moduleInstallClient.areModulesAvailable(scannerClient, ocrClient)
            .addOnSuccessListener { availability ->
                if (availability.areModulesAvailable()) {
                    _state.value = ScannerModuleState.ReadyOffline
                } else {
                    _state.value = ScannerModuleState.Downloading
                    val request = ModuleInstallRequest.newBuilder()
                        .addApi(scannerClient)
                        .addApi(ocrClient)
                        .build()
                    moduleInstallClient.installModules(request)
                        .addOnSuccessListener { installResponse ->
                            _state.value = if (installResponse.areModulesAlreadyInstalled()) {
                                ScannerModuleState.ReadyOffline
                            } else {
                                ScannerModuleState.Downloading
                            }
                        }
                        .addOnFailureListener { error ->
                            _state.value = ScannerModuleState.Unavailable(
                                error.localizedMessage ?: "Connect once to download the offline scanner & OCR engines."
                            )
                        }
                }
            }
            .addOnFailureListener { error ->
                _state.value = ScannerModuleState.Unavailable(
                    error.localizedMessage ?: "Google Play Services unavailable on this device."
                )
            }
    }
}
