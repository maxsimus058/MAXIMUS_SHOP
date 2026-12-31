package com.maximus.shop.receipt

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.maximus.shop.data.GroceryDictionary
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

data class ParsedReceipt(
    val detectedStore: String = "",
    val detectedTotal: Double? = null,
    val detectedDiscount: Double? = null,
    val rawText: String = "",
    val candidateAmounts: List<Double> = emptyList()
)

object ReceiptScanner {

    suspend fun scanReceipt(context: Context, imageUri: Uri): ParsedReceipt {
        return try {
            val image = InputImage.fromFilePath(context, imageUri)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val text = suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { result -> cont.resume(result.text) }
                    .addOnFailureListener { cont.resume("") }
            }
            recognizer.close()
            parseOcrText(text)
        } catch (_: Exception) {
            ParsedReceipt()
        }
    }

    fun parseOcrText(raw: String): ParsedReceipt {
        if (raw.isBlank()) return ParsedReceipt()
        val store = GroceryDictionary.detectStoreName(raw)

        val moneyRegex = Regex("(\\d{1,4}[.,]\\d{2})")
        val allAmounts = mutableListOf<Double>()
        var bestTotal: Double? = null
        var bestDiscount: Double? = null

        val lines = raw.lines()
        for (line in lines) {
            val lower = line.lowercase()
            val matches = moneyRegex.findAll(line).mapNotNull {
                it.groupValues[1].replace(",", ".").toDoubleOrNull()
            }.toList()

            allAmounts.addAll(matches)

            if (matches.isNotEmpty()) {
                val maxOnLine = matches.maxOrNull() ?: continue
                if (lower.contains("total") || lower.contains("sum") || lower.contains("pay") ||
                    lower.contains("to pay") || lower.contains("סה")
                ) {
                    if (bestTotal == null || maxOnLine > bestTotal) {
                        bestTotal = maxOnLine
                    }
                }
                if (lower.contains("discount") || lower.contains("save") || lower.contains("club") ||
                    lower.contains("coupon") || lower.contains("promo") || lower.contains("הנחה")
                ) {
                    if (maxOnLine > 0.0) {
                        bestDiscount = (bestDiscount ?: 0.0) + maxOnLine
                    }
                }
                // Check negative amounts like -12.50
                if (Regex("-\\s*\\d{1,4}[.,]\\d{2}").containsMatchIn(line)) {
                    val disc = Regex("-\\s*(\\d{1,4}[.,]\\d{2})").find(line)
                        ?.groupValues?.get(1)?.replace(",", ".")?.toDoubleOrNull()
                    if (disc != null && disc > 0.0) {
                        bestDiscount = (bestDiscount ?: 0.0) + disc
                    }
                }
            }
        }

        val reasonableAmounts = allAmounts.filter { it in 0.5..5000.0 }.distinct().sortedDescending()
        if (bestTotal == null && reasonableAmounts.isNotEmpty()) {
            bestTotal = reasonableAmounts.first()
        }

        return ParsedReceipt(
            detectedStore = store,
            detectedTotal = bestTotal,
            detectedDiscount = bestDiscount?.takeIf { it > 0.0 },
            rawText = raw.take(800),
            candidateAmounts = reasonableAmounts.take(6)
        )
    }
}
