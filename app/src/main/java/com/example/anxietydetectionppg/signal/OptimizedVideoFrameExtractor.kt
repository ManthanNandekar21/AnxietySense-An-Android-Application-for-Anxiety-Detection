package com.example.anxietydetectionppg.signal

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import kotlin.math.min

/**
 * FIXED: Video Frame Extractor - Proper frame extraction
 */
class OptimizedVideoFrameExtractor(private val context: Context) {

    companion object {
        private const val TAG = "FastVideoExtractor"
        private const val TARGET_DURATION_SECONDS = 20 // Process 20 seconds
        private const val TARGET_FPS = 30.0 // Keep 30 FPS for better signal
        private const val MIN_FRAMES = 150 // Minimum frames needed
    }

    /**
     * FIXED: Extract red channel signal with better frame extraction
     */
    fun extractRedChannelSignalFast(videoUri: Uri): Pair<List<Double>, Double> {
        Log.d(TAG, "Starting improved video processing...")
        val startTime = System.currentTimeMillis()

        val redSignal = mutableListOf<Double>()
        val retriever = MediaMetadataRetriever()

        try {
            retriever.setDataSource(context, videoUri)

            // Get video duration
            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val durationMs = durationStr?.toLong() ?: 30000L

            // Get video FPS
            val originalFps = getVideoFPS(retriever)
            Log.d(TAG, "Video: ${durationMs/1000}s, ${originalFps}FPS")

            // Process first 20 seconds only
            val processingMs = minOf(durationMs, TARGET_DURATION_SECONDS * 1000L)

            if (processingMs < 10000L) { // Need at least 10 seconds
                throw IllegalArgumentException("Video too short (${processingMs/1000}s). Need at least 10 seconds.")
            }

            // Calculate frame interval
            val frameIntervalMs = (1000 / originalFps).toLong()

            // Extract frames
            var currentTimeMs = 0L
            var frameCount = 0
            val maxFrames = (processingMs * originalFps / 1000).toInt()

            Log.d(TAG, "Processing up to $maxFrames frames")

            // Use getFrameAtTime instead of getScaledFrameAtTime for better quality
            while (currentTimeMs < processingMs && frameCount < maxFrames) {
                val timeUs = currentTimeMs * 1000L

                val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)

                if (frame != null) {
                    // Extract red channel properly
                    val redValue = extractRedFromBitmapOptimized(frame)
                    redSignal.add(redValue)
                    frameCount++

                    // Log progress every 50 frames
                    if (frameCount % 50 == 0) {
                        val elapsed = System.currentTimeMillis() - startTime
                        Log.d(TAG, "Extracted $frameCount frames in ${elapsed}ms")
                    }
                }

                currentTimeMs += frameIntervalMs
            }

            Log.d(TAG, "Extracted $frameCount frames in ${System.currentTimeMillis() - startTime}ms")

            if (frameCount < MIN_FRAMES) {
                throw IllegalArgumentException("Insufficient frames extracted ($frameCount). Need at least $MIN_FRAMES frames.")
            }

        } catch (e: Exception) {
            Log.e(TAG, "Error extracting video: ${e.message}", e)
            throw e
        } finally {
            retriever.release()
        }

        // Process the signal
        val processedSignal = processExtractedSignal(redSignal)

        return Pair(processedSignal, TARGET_FPS)
    }

    /**
     * Get video FPS reliably
     */
    private fun getVideoFPS(retriever: MediaMetadataRetriever): Double {
        return try {
            // Try multiple methods to get FPS
            val fpsStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
            fpsStr?.toDouble() ?: 30.0
        } catch (e: Exception) {
            30.0 // Default
        }
    }

    /**
     * IMPROVED: Extract red channel from bitmap
     */
    private fun extractRedFromBitmapOptimized(bitmap: Bitmap): Double {
        val width = bitmap.width
        val height = bitmap.height

        // Use center region for better signal (25%-75%)
        val roiYStart = height / 4
        val roiYEnd = height * 3 / 4
        val roiXStart = width / 4
        val roiXEnd = width * 3 / 4

        var sum = 0.0
        var pixelCount = 0

        // Sample every 4th pixel for balance between speed and accuracy
        for (y in roiYStart until roiYEnd step 4) {
            for (x in roiXStart until roiXEnd step 4) {
                if (x < width && y < height) {
                    val pixel = bitmap.getPixel(x, y)
                    // Extract RED channel
                    val red = (pixel shr 16) and 0xFF
                    sum += red.toDouble()
                    pixelCount++
                }
            }
        }

        return if (pixelCount > 0) sum / pixelCount else 0.0
    }

    /**
     * Process extracted signal to improve quality
     */
    private fun processExtractedSignal(signal: List<Double>): List<Double> {
        if (signal.size < 10) return signal

        // 1. Remove outliers
        val cleaned = removeOutliers(signal)

        // 2. Apply moving average
        val smoothed = applyMovingAverage(cleaned, windowSize = 5)

        // 3. Normalize (like Python algorithm)
        return normalizeSignal(smoothed)
    }

    /**
     * Remove extreme outliers
     */
    private fun removeOutliers(signal: List<Double>): List<Double> {
        if (signal.size < 10) return signal

        val mean = signal.average()
        val stdDev = calculateStdDev(signal, mean)

        return signal.filter { value ->
            kotlin.math.abs(value - mean) < 3 * stdDev
        }
    }

    /**
     * Apply moving average filter
     */
    private fun applyMovingAverage(signal: List<Double>, windowSize: Int): List<Double> {
        val result = mutableListOf<Double>()
        val halfWindow = windowSize / 2

        for (i in signal.indices) {
            var sum = 0.0
            var count = 0

            for (j in -halfWindow..halfWindow) {
                val index = i + j
                if (index in signal.indices) {
                    sum += signal[index]
                    count++
                }
            }

            result.add(if (count > 0) sum / count else signal[i])
        }

        return result
    }

    /**
     * Normalize signal (Python algorithm style)
     */
    private fun normalizeSignal(signal: List<Double>): List<Double> {
        if (signal.isEmpty()) return emptyList()

        // Remove mean
        val mean = signal.average()
        val zeroMean = signal.map { it - mean }

        // Normalize to [-1, 1]
        val maxAbs = zeroMean.maxOfOrNull { kotlin.math.abs(it) } ?: 1.0
        return if (maxAbs > 0.001) {
            zeroMean.map { it / maxAbs }
        } else {
            zeroMean
        }
    }

    /**
     * Calculate standard deviation
     */
    private fun calculateStdDev(signal: List<Double>, mean: Double): Double {
        val variance = signal.map { (it - mean) * (it - mean) }.average()
        return kotlin.math.sqrt(variance)
    }

    /**
     * Validate video for processing
     */
    fun canProcessVideo(videoUri: Uri): Boolean {
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, videoUri)

            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val durationMs = durationStr?.toLong() ?: 0L

            retriever.release()

            durationMs >= 10000L // At least 10 seconds
        } catch (e: Exception) {
            false
        }
    }
}