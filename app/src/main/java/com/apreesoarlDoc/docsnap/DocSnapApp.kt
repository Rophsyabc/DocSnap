package com.apreesoarlDoc.docsnap

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.apreesoarlDoc.docsnap.data.pdf.IdCardLayoutEngine
import com.apreesoarlDoc.docsnap.data.pdf.PdfCompressEngine
import com.apreesoarlDoc.docsnap.data.pdf.PdfMergeEngine
import com.apreesoarlDoc.docsnap.data.pdf.PdfOcrEngine
import com.apreesoarlDoc.docsnap.data.pdf.PdfPageOrganizerEngine
import com.apreesoarlDoc.docsnap.data.pdf.PdfProtectEngine
import com.apreesoarlDoc.docsnap.data.pdf.PdfSignatureEngine
import com.apreesoarlDoc.docsnap.data.repository.DocumentRepository
import com.apreesoarlDoc.docsnap.data.repository.SignatureRepository
import com.apreesoarlDoc.docsnap.data.scanner.ModuleInstallPrewarmer
import com.apreesoarlDoc.docsnap.monetization.AdManager
import com.apreesoarlDoc.docsnap.monetization.BillingManager
import com.apreesoarlDoc.docsnap.monetization.QuotaManager

private val Context.quotaDataStore: DataStore<Preferences> by preferencesDataStore(name = "docsnap_quota")

class AppContainer(context: Context) {
    val mergeEngine = PdfMergeEngine()
    val compressEngine = PdfCompressEngine()
    val idCardLayoutEngine = IdCardLayoutEngine(context)
    val signatureEngine = PdfSignatureEngine()
    val pageOrganizerEngine = PdfPageOrganizerEngine()
    val protectEngine = PdfProtectEngine()
    val ocrEngine = PdfOcrEngine()

    val documentRepository = DocumentRepository(context, mergeEngine)
    val signatureRepository = SignatureRepository(context)
    val scannerPrewarmer = ModuleInstallPrewarmer(context)

    val quotaManager = QuotaManager(context.quotaDataStore)
    val billingManager = BillingManager(context)
    val adManager = AdManager(context)
}

class DocSnapApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        container = AppContainer(applicationContext).apply {
            billingManager.initialize()
            adManager.initialize()
            scannerPrewarmer.prewarm()
        }
    }
}
