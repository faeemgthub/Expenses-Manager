package com.example.domain

import android.content.Context
import android.net.Uri
import com.example.data.CategoryRuleEntity
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * On-device ML Kit Receipt OCR helper. Processes images selected via the zero-permission
 * Android Photo Picker locally on-device to extract total amount, merchant, date, and category.
 * Note: Google ML Kit's bundled runtime may send anonymous usage metrics to Google; this is
 * disclosed to the user in-app alongside the Scan button and under More -> About.
 */
object ReceiptOcrHelper {

    data class OcrResult(
        val rawText: String,
        val parsed: MoneyUtils.ParsedReceipt
    )

    suspend fun scanReceiptFromUri(
        context: Context,
        uri: Uri,
        rules: List<CategoryRuleEntity>
    ): Result<OcrResult> = suspendCancellableCoroutine { cont ->
        try {
            val image = InputImage.fromFilePath(context, uri)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(image)
                .addOnSuccessListener { visionText ->
                    val raw = visionText.text.orEmpty().trim()
                    recognizer.close()
                    if (raw.isBlank()) {
                        if (cont.isActive) cont.resume(Result.failure(IllegalStateException("No readable text found on receipt")))
                    } else {
                        val parsed = MoneyUtils.parseReceiptText(raw, rules)
                        if (cont.isActive) cont.resume(Result.success(OcrResult(raw, parsed)))
                    }
                }
                .addOnFailureListener { err ->
                    recognizer.close()
                    if (cont.isActive) cont.resume(Result.failure(err))
                }
        } catch (e: Exception) {
            if (cont.isActive) cont.resume(Result.failure(e))
        }
    }
}
