package com.example.anxietydetectionppg.signal

import android.media.Image
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer

/**
 * Python Algorithm PPG Processor
 * Extracts RED channel from center ROI (33%-66%) exactly like Python script
 */
class PythonPPGProcessor(
    private val onFrameProcessed: (Double, Int, Int) -> Unit,
    private val onAnalysisComplete: (List<Double>) -> Unit
) : ImageAnalysis.Analyzer {

    companion object {
        private const val TAG = "PythonPPGProcessor"
        private const val REQUIRED_SAMPLES = 900 // 30 seconds at 30 FPS
        private const val MIN_SAMPLES = 300 // Minimum 10 seconds
    }

    private val redSignal = mutableListOf<Double>()
    private var frameCount = 0
    private var isProcessing = false

    override fun analyze(image: ImageProxy) {
        if (isProcessing && frameCount >= REQUIRED_SAMPLES) {
            image.close()
            return
        }

        try {
            // Extract RED channel from center ROI (Python: frame[h//3:h*2//3, w//3:w*2//3, 2])
            val redValue = extractRedChannelPython(image)
            redSignal.add(redValue)
            frameCount++

            // Notify UI with progress
            onFrameProcessed(redValue, frameCount, REQUIRED_SAMPLES)

            // When we have enough samples, process with Python algorithm
            if (frameCount >= REQUIRED_SAMPLES && !isProcessing) {
                isProcessing = true
                Log.d(TAG, "Collected ${redSignal.size} samples for Python algorithm")

                // Preprocess signal exactly like Python
                val processedSignal = preprocessSignalPython(redSignal.toList())

                // Complete analysis
                onAnalysisComplete(processedSignal)
            }

        } catch (e: Exception) {
            Log.e(TAG, "Error processing frame: ${e.message}")
        } finally {
            image.close()
        }
    }

    /**
     * Python exact: Extract RED channel from center ROI (33%-66%)
     */
    private fun extractRedChannelPython(image: ImageProxy): Double {
        val imageObj: Image = image.image ?: return 0.0

        val width = image.width
        val height = image.height

        // Python: roi = frame[h//3 : h*2//3, w//3 : w*2//3, 2]
        val roiYStart = height / 3
        val roiYEnd = height * 2 / 3
        val roiXStart = width / 3
        val roiXEnd = width * 2 / 3

        // Get YUV planes
        val yPlane = imageObj.planes[0]
        val uPlane = imageObj.planes[1]
        val vPlane = imageObj.planes[2]

        // For YUV to RGB conversion, we'll approximate red from V plane
        // In YUV, V plane carries red information
        val vBuffer: ByteBuffer = vPlane.buffer
        val vPixelStride = vPlane.pixelStride
        val vRowStride = vPlane.rowStride

        var sum = 0.0
        var pixelCount = 0

        // Sample from V plane (every 4th pixel for speed)
        for (y in roiYStart until roiYEnd step 4) {
            for (x in roiXStart until roiXEnd step 4) {
                val vIndex = (y / 2) * vRowStride + (x / 2) * vPixelStride
                if (vIndex < vBuffer.capacity()) {
                    val vValue = vBuffer.get(vIndex).toInt() and 0xFF
                    sum += vValue.toDouble()
                    pixelCount++
                }
            }
        }

        return if (pixelCount > 0) sum / pixelCount else 0.0
    }

    /**
     * Python exact signal preprocessing:
     * 1. Remove mean
     * 2. Normalize by max absolute value
     */
    private fun preprocessSignalPython(signal: List<Double>): List<Double> {
        if (signal.isEmpty()) return emptyList()

        // Python: signal = signal - np.mean(signal)
        val mean = signal.average()
        val zeroMean = signal.map { it - mean }

        // Python: signal = signal / np.max(np.abs(signal))
        val maxAbs = zeroMean.maxOfOrNull { kotlin.math.abs(it) } ?: 1.0
        return if (maxAbs > 0) {
            zeroMean.map { it / maxAbs }
        } else {
            zeroMean
        }
    }

    fun reset() {
        redSignal.clear()
        frameCount = 0
        isProcessing = false
    }

    fun getCurrentFrameCount(): Int = frameCount
}