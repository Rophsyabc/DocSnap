package com.apreesoarlDoc.docsnap.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Persists the user's reusable transparent PNG signature locally on-device.
 */
class SignatureRepository(context: Context) {

    private val signaturesDir = File(context.filesDir, "signatures").apply { mkdirs() }
    private val defaultSignatureFile = File(signaturesDir, "default_signature.png")

    suspend fun saveSignature(bitmap: Bitmap): File = withContext(Dispatchers.IO) {
        val tmp = File(signaturesDir, "default_signature.png.tmp")
        FileOutputStream(tmp).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        if (defaultSignatureFile.exists()) defaultSignatureFile.delete()
        if (!tmp.renameTo(defaultSignatureFile)) {
            tmp.copyTo(defaultSignatureFile, overwrite = true)
            tmp.delete()
        }
        defaultSignatureFile
    }

    suspend fun loadSavedSignature(): Bitmap? = withContext(Dispatchers.IO) {
        if (!defaultSignatureFile.exists()) return@withContext null
        runCatching { BitmapFactory.decodeFile(defaultSignatureFile.absolutePath) }.getOrNull()
    }

    fun hasSavedSignature(): Boolean = defaultSignatureFile.exists() && defaultSignatureFile.length() > 0L
}
