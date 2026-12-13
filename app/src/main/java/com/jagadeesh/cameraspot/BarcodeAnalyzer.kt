package com.jagadeesh.cameraspot

import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.atomic.AtomicBoolean

/** Lightweight ML Kit analyzer. ImageProxy ownership remains with this analyzer. */
class BarcodeAnalyzer(
    private val onDetected: (String) -> Unit
) : ImageAnalysis.Analyzer {
    private val scanner = BarcodeScanning.getClient()
    private val busy = AtomicBoolean(false)
    @Volatile private var lastValue: String? = null

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(image: ImageProxy) {
        val mediaImage = image.image
        if (mediaImage == null || !busy.compareAndSet(false, true)) {
            image.close()
            return
        }
        val input = InputImage.fromMediaImage(mediaImage, image.imageInfo.rotationDegrees)
        scanner.process(input)
            .addOnSuccessListener { codes ->
                val value = codes.firstNotNullOfOrNull { code ->
                    code.rawValue?.takeIf { it.isNotBlank() }
                }
                if (value != null && value != lastValue) {
                    lastValue = value
                    onDetected(value)
                }
            }
            .addOnCompleteListener {
                busy.set(false)
                image.close()
            }
    }

    fun reset() { lastValue = null }
    fun close() { scanner.close() }
}
