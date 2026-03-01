package com.example.anxietydetectionppg.signal

import android.media.Image
import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import kotlin.math.abs

/**
 * PPG Processor with Python algorithm implementation
 * Includes finger detection and 3-second countdown
 */
class PPGProcessor(
    private val onFrameProcessed: (Double, Int, Int) -> Unit,
    private val onAnalysisComplete: (List<Double>) -> Unit,
    private val onFingerDetectionUpdate: (Boolean, String) -> Unit,
    private val onCountdownUpdate: (Int) -> Unit
) : ImageAnalysis.Analyzer {

    companion object {
        private const val TAG = "PythonPPGProcessor"
        const val REQUIRED_SAMPLES = 900 // 30 seconds at 30 FPS
        private const val COUNTDOWN_SECONDS = 3
        private const val STABLE_FRAMES_REQUIRED = 15

        // Finger detection thresholds
        private const val MIN_FINGER_BRIGHTNESS = 40
        private const val MAX_FINGER_BRIGHTNESS = 120
        private const val MIN_COVERAGE_PERCENT = 70
        private const val STABILITY_THRESHOLD = 15
        private const val ROI_PERCENTAGE = 0.5 // Center 50% of frame
    }

    private val redSignal = mutableListOf<Double>()
    private var frameCount = 0
    private var isProcessing = false
    private var lastLogTime = 0L
    private var measurementStartTime = 0L

    // Finger detection state
    private var consecutiveStableFrames = 0
    private var isFingerDetected = false
    private var isCountdownActive = false
    private var countdownRemaining = COUNTDOWN_SECONDS
    private var lastCountdownUpdateTime = 0L
    private val brightnessHistory = mutableListOf<Int>()

    // Metrics
    private var coveragePercentage = 0
    private var averageBrightness = 0
    private var brightnessStability = 0

    override fun analyze(image: ImageProxy) {
        // Quick exit if already processing complete measurement
        if (isProcessing && frameCount >= REQUIRED_SAMPLES) {
            image.close()
            return
        }

        CoroutineScope(Dispatchers.Default).launch {
            try {
                // Extract brightness info for finger detection
                val brightnessInfo = analyzeFingerCoverage(image)

                // Check finger placement
                val isFingerCovered = checkFingerCoverage(brightnessInfo)

                // Update finger detection status
                updateFingerDetectionStatus(isFingerCovered, brightnessInfo)

                // Start countdown if finger detected and stable
                if (isFingerCovered && !isCountdownActive && !isProcessing) {
                    startCountdown()
                }

                // Update countdown if active
                if (isCountdownActive) {
                    updateCountdown()
                }

                // If countdown finished and finger still detected, start measurement
                if (!isCountdownActive && isFingerDetected && !isProcessing) {
                    startMeasurement(image)
                }

                // If measurement started, collect signal
                if (isProcessing && frameCount < REQUIRED_SAMPLES) {
                    collectSignalData(image)
                }

            } catch (e: Exception) {
                Log.e(TAG, "Error processing frame: ${e.message}")
                onFingerDetectionUpdate(false, "Processing error")
            } finally {
                image.close()
            }
        }
    }

    /**
     * Analyze finger coverage in the image
     */
    private fun analyzeFingerCoverage(image: ImageProxy): FingerCoverageInfo {
        val imageObj: Image = image.image ?: return FingerCoverageInfo(0, 0, 0)

        val width = image.width
        val height = image.height

        // Define center ROI (50% of the frame)
        val roiWidth = (width * ROI_PERCENTAGE).toInt()
        val roiHeight = (height * ROI_PERCENTAGE).toInt()
        val roiXStart = (width - roiWidth) / 2
        val roiYStart = (height - roiHeight) / 2
        val roiXEnd = roiXStart + roiWidth
        val roiYEnd = roiYStart + roiHeight

        val plane = imageObj.planes[0] // Y plane
        val buffer: ByteBuffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride

        var totalBrightness = 0
        var pixelCount = 0
        var coveredPixels = 0
        val brightnessList = mutableListOf<Int>()

        // Sample grid in ROI
        val step = 3
        for (y in roiYStart until roiYEnd step step) {
            for (x in roiXStart until roiXEnd step step) {
                val index = y * rowStride + x * pixelStride
                if (index < buffer.capacity()) {
                    val brightness = buffer.get(index).toInt() and 0xFF
                    brightnessList.add(brightness)
                    totalBrightness += brightness
                    pixelCount++

                    if (brightness in MIN_FINGER_BRIGHTNESS..MAX_FINGER_BRIGHTNESS) {
                        coveredPixels++
                    }
                }
            }
        }

        if (pixelCount == 0) return FingerCoverageInfo(0, 0, 0)

        val avgBrightness = totalBrightness / pixelCount
        val coverage = (coveredPixels.toFloat() / pixelCount * 100).toInt()

        // Calculate brightness stability
        val brightnessStd = if (brightnessList.size > 1) {
            val mean = brightnessList.average()
            val variance = brightnessList.map { (it - mean) * (it - mean) }.average()
            kotlin.math.sqrt(variance).toInt()
        } else {
            0
        }

        return FingerCoverageInfo(avgBrightness, coverage, brightnessStd)
    }

    /**
     * Check if finger is properly covering camera
     */
    private fun checkFingerCoverage(info: FingerCoverageInfo): Boolean {
        val hasEnoughCoverage = info.coveragePercentage >= MIN_COVERAGE_PERCENT
        val hasGoodBrightness = info.averageBrightness in MIN_FINGER_BRIGHTNESS..MAX_FINGER_BRIGHTNESS
        val isStable = info.brightnessStability < STABILITY_THRESHOLD

        return hasEnoughCoverage && hasGoodBrightness && isStable
    }

    /**
     * Update finger detection status and UI
     */
    private fun updateFingerDetectionStatus(isCovered: Boolean, info: FingerCoverageInfo) {
        coveragePercentage = info.coveragePercentage
        averageBrightness = info.averageBrightness
        brightnessStability = info.brightnessStability

        if (isCovered) {
            consecutiveStableFrames++

            if (consecutiveStableFrames >= STABLE_FRAMES_REQUIRED) {
                if (!isFingerDetected) {
                    isFingerDetected = true
                    Log.d(TAG, "✅ Finger detected and stable! Coverage: $coveragePercentage%, Brightness: $averageBrightness")
                }

                val message = when {
                    isCountdownActive -> "✅ Finger stable - Starting in $countdownRemaining..."
                    isProcessing -> "✅ Measuring... Keep steady!"
                    else -> "✅ Finger properly placed (Coverage: $coveragePercentage%)"
                }

                CoroutineScope(Dispatchers.Main).launch {
                    onFingerDetectionUpdate(true, message)
                }
            } else {
                val message = "📱 Adjust finger position ($consecutiveStableFrames/$STABLE_FRAMES_REQUIRED)"
                CoroutineScope(Dispatchers.Main).launch {
                    onFingerDetectionUpdate(false, message)
                }
            }
        } else {
            consecutiveStableFrames = 0
            isFingerDetected = false

            val message = when {
                averageBrightness < MIN_FINGER_BRIGHTNESS -> "📱 Too dark - Move finger"
                averageBrightness > MAX_FINGER_BRIGHTNESS -> "📱 Too bright - Cover completely"
                coveragePercentage < MIN_COVERAGE_PERCENT -> "📱 Cover camera completely"
                brightnessStability >= STABILITY_THRESHOLD -> "📱 Hold finger steady"
                else -> "📱 Place finger over camera"
            }

            CoroutineScope(Dispatchers.Main).launch {
                onFingerDetectionUpdate(false, message)
            }

            if (isCountdownActive) {
                isCountdownActive = false
                countdownRemaining = COUNTDOWN_SECONDS
                Log.d(TAG, "Countdown cancelled - Finger removed")
            }
        }

        if (frameCount % 30 == 0) {
            Log.d(TAG, "Coverage: $coveragePercentage%, Brightness: $averageBrightness, Stable: $consecutiveStableFrames")
        }
    }

    /**
     * Start 3-second countdown
     */
    private fun startCountdown() {
        isCountdownActive = true
        countdownRemaining = COUNTDOWN_SECONDS
        lastCountdownUpdateTime = System.currentTimeMillis()

        Log.d(TAG, "✅ Starting ${COUNTDOWN_SECONDS}-second countdown...")

        CoroutineScope(Dispatchers.Main).launch {
            onCountdownUpdate(countdownRemaining)
        }
    }

    /**
     * Update countdown timer
     */
    private fun updateCountdown() {
        val currentTime = System.currentTimeMillis()
        val elapsedSeconds = ((currentTime - lastCountdownUpdateTime) / 1000).toInt()

        if (elapsedSeconds >= 1) {
            countdownRemaining--
            lastCountdownUpdateTime = currentTime

            CoroutineScope(Dispatchers.Main).launch {
                onCountdownUpdate(countdownRemaining)
            }

            Log.d(TAG, "Countdown: $countdownRemaining...")

            if (countdownRemaining <= 0) {
                isCountdownActive = false
                Log.d(TAG, "✅ Countdown complete! Starting measurement...")

                CoroutineScope(Dispatchers.Main).launch {
                    onCountdownUpdate(0)
                }
            }
        }
    }

    /**
     * Start PPG measurement
     */
    private fun startMeasurement(image: ImageProxy) {
        isProcessing = true
        measurementStartTime = System.currentTimeMillis()

        Log.d(TAG, "🚀 Measurement started at ${System.currentTimeMillis()}")

        CoroutineScope(Dispatchers.Main).launch {
            onFingerDetectionUpdate(true, "✅ Measurement started! Keep finger steady.")
        }
    }

    /**
     * Collect signal data during measurement
     */
    private fun collectSignalData(image: ImageProxy) {
        val redValue = extractRedChannelPython(image)
        redSignal.add(redValue)
        frameCount++

        CoroutineScope(Dispatchers.Main).launch {
            onFrameProcessed(redValue, frameCount, REQUIRED_SAMPLES)
        }

        val currentTime = System.currentTimeMillis()
        if (currentTime - lastLogTime > 3000) {
            val progress = (frameCount.toFloat() / REQUIRED_SAMPLES * 100).toInt()
            val elapsedSeconds = (currentTime - measurementStartTime) / 1000
            val remainingSeconds = (REQUIRED_SAMPLES - frameCount) / 30

            Log.d(TAG, "📊 Measurement: $progress% ($frameCount/$REQUIRED_SAMPLES) - ${elapsedSeconds}s elapsed, ${remainingSeconds}s left")
            lastLogTime = currentTime
        }

        if (frameCount >= REQUIRED_SAMPLES) {
            Log.d(TAG, "✅ Collected ${redSignal.size} red channel samples")

            val normalizedSignal = normalizeSignalPython(redSignal.toList())

            CoroutineScope(Dispatchers.Main).launch {
                onAnalysisComplete(normalizedSignal)
            }
        }
    }

    /**
     * Python algorithm: Extract RED channel from center ROI (33%-66%)
     */
    private fun extractRedChannelPython(image: ImageProxy): Double {
        val imageObj: Image = image.image ?: return 0.0

        val width = image.width
        val height = image.height

        // Python algorithm ROI: center 33%-66% region
        val roiYStart = height / 3
        val roiYEnd = height * 2 / 3
        val roiXStart = width / 3
        val roiXEnd = width * 2 / 3

        val plane = imageObj.planes[0]
        val buffer: ByteBuffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride

        var sum = 0.0
        var pixelCount = 0

        for (y in roiYStart until roiYEnd step 3) {
            for (x in roiXStart until roiXEnd step 3) {
                val index = y * rowStride + x * pixelStride
                if (index < buffer.capacity()) {
                    val pixelValue = buffer.get(index).toInt() and 0xFF
                    sum += pixelValue.toDouble()
                    pixelCount++
                }
            }
        }

        return if (pixelCount > 0) sum / pixelCount else 0.0
    }

    /**
     * Python algorithm: Normalize signal
     */
    private fun normalizeSignalPython(signal: List<Double>): List<Double> {
        if (signal.isEmpty()) return emptyList()

        val mean = signal.average()
        val zeroMean = signal.map { it - mean }

        val maxAbs = zeroMean.maxOfOrNull { kotlin.math.abs(it) } ?: 1.0
        return if (maxAbs > 0) {
            zeroMean.map { it / maxAbs }
        } else {
            zeroMean
        }
    }

    /**
     * Skip countdown for testing
     */
    fun skipCountdown() {
        if (isFingerDetected && isCountdownActive) {
            isCountdownActive = false
            countdownRemaining = 0
            Log.d(TAG, "Countdown skipped manually")

            CoroutineScope(Dispatchers.Main).launch {
                onCountdownUpdate(0)
                onFingerDetectionUpdate(true, "✅ Countdown skipped - Starting measurement!")
            }
        }
    }

    /**
     * Reset processor state
     */
    fun reset() {
        redSignal.clear()
        frameCount = 0
        isProcessing = false
        isFingerDetected = false
        isCountdownActive = false
        countdownRemaining = COUNTDOWN_SECONDS
        consecutiveStableFrames = 0
        measurementStartTime = 0L
        lastLogTime = 0L
        coveragePercentage = 0
        averageBrightness = 0
        brightnessStability = 0
        brightnessHistory.clear()

        Log.d(TAG, "Python PPG Processor reset")
    }

    /**
     * Get detection info
     */
    fun getDetectionInfo(): String {
        return "Coverage: $coveragePercentage%, Brightness: $averageBrightness, Stable: $consecutiveStableFrames/$STABLE_FRAMES_REQUIRED"
    }

    fun isCountdownActive(): Boolean = isCountdownActive
    fun isFingerDetected(): Boolean = isFingerDetected
    fun getCurrentFrameCount(): Int = frameCount
}

/**
 * Data class for finger coverage information
 */
private data class FingerCoverageInfo(
    val averageBrightness: Int,
    val coveragePercentage: Int,
    val brightnessStability: Int
)