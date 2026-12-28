package com.offlineqr.notepad.scanner

import android.annotation.SuppressLint
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage

data class DetectedBarcode(
    val rawValue: String,
    val formatLabel: String
)

class BarcodeAnalyzer(
    private val isPausedProvider: () -> Boolean,
    private val onBarcodeDetected: (DetectedBarcode) -> Unit
) : ImageAnalysis.Analyzer {

    private val options = BarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
        .build()

    private val scanner = BarcodeScanning.getClient(options)

    @Volatile
    private var lastValue: String? = null

    @Volatile
    private var lastEmitTimeMs: Long = 0L

    @SuppressLint("UnsafeOptInUsageError")
    override fun analyze(imageProxy: ImageProxy) {
        if (isPausedProvider()) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        scanner.process(inputImage)
            .addOnSuccessListener { barcodes ->
                val barcode = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() } ?: return@addOnSuccessListener
                val value = barcode.rawValue?.trim() ?: return@addOnSuccessListener
                val now = System.currentTimeMillis()
                val sameValueCooldown = value == lastValue && (now - lastEmitTimeMs) < 2600L
                val rapidScanCooldown = value != lastValue && (now - lastEmitTimeMs) < 650L

                if (!sameValueCooldown && !rapidScanCooldown) {
                    lastValue = value
                    lastEmitTimeMs = now
                    onBarcodeDetected(
                        DetectedBarcode(
                            rawValue = value,
                            formatLabel = formatToBengaliLabel(barcode.format)
                        )
                    )
                }
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    fun resetCooldown() {
        lastValue = null
        lastEmitTimeMs = 0L
    }

    fun close() {
        scanner.close()
    }

    companion object {
        fun formatToBengaliLabel(format: Int): String = when (format) {
            Barcode.FORMAT_QR_CODE -> "QR কোড"
            Barcode.FORMAT_EAN_13 -> "বারকোড (EAN-13)"
            Barcode.FORMAT_EAN_8 -> "বারকোড (EAN-8)"
            Barcode.FORMAT_UPC_A -> "বারকোড (UPC-A)"
            Barcode.FORMAT_UPC_E -> "বারকোড (UPC-E)"
            Barcode.FORMAT_CODE_128 -> "বারকোড (Code 128)"
            Barcode.FORMAT_CODE_39 -> "বারকোড (Code 39)"
            Barcode.FORMAT_CODE_93 -> "বারকোড (Code 93)"
            Barcode.FORMAT_CODABAR -> "বারকোড (Codabar)"
            Barcode.FORMAT_ITF -> "বারকোড (ITF)"
            Barcode.FORMAT_PDF417 -> "PDF417 কোড"
            Barcode.FORMAT_AZTEC -> "Aztec কোড"
            Barcode.FORMAT_DATA_MATRIX -> "Data Matrix"
            else -> "বারকোড"
        }
    }
}
