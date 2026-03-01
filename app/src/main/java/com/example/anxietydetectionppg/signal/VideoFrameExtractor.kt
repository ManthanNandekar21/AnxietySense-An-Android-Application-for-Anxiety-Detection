package com.example.anxietydetectionppg.signal

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import kotlin.math.min

/**
 * OPTIMIZED Video Frame Extractor - Processes video in under 1 minute
 * Uses sampling and direct YUV processing for speed
 */
class VideoFrameExtractor(private val context: Context) {

    companion object {
        private const val TAG = "FastVideoExtractor"
        private const val TARGET_DURATION_SECONDS = 20 // Only need 20 seconds
        private const val TARGET_FPS = 15.0 // Downsample to 15 FPS
        private const val MAX_PROCESSING_TIME_MS = 45000L // Max 45 seconds processing
    }

    /**
     * FAST: Extract red channel signal from video (under 1 minute)
     */
    fun extractRedChannelSignalFast(videoUri: Uri): Pair<List<Double>, Double> {
        Log.d(TAG, "Starting FAST video processing...")
        val startTime = System.currentTimeMillis()

        val redSignal = mutableListOf<Double>()
        val retriever = MediaMetadataRetriever()
        var durationMs = 0L
        var originalFps = 30.0

        try {
            retriever.setDataSource(context, videoUri)

            // Get video metadata quickly
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 30000L
            originalFps = getVideoFPSFast(retriever, durationMs)

            Log.d(TAG, "Video: ${durationMs/1000}s, ${originalFps}FPS")

            // Limit to first 20 seconds max for faster processing
            val processingMs = minOf(durationMs, TARGET_DURATION_SECONDS * 1000L)

            if (processingMs < 10000L) { // Minimum 10 seconds
                throw IllegalArgumentException("Video too short (${processingMs/1000}s). Need at least 10 seconds.")
            }

            // Calculate frame interval for target FPS
            val targetFrameIntervalMs = (1000 / TARGET_FPS).toLong()

            // Process frames at regular intervals (downsampling)
            var currentTimeMs = 0L
            var frameCount = 0
            val maxFrames = (processingMs / targetFrameIntervalMs).toInt()

            Log.d(TAG, "Processing $maxFrames frames (downsampled from ${(processingMs * originalFps / 1000).toInt()})")

            while (currentTimeMs < processingMs &&
                frameCount < maxFrames &&
                (System.currentTimeMillis() - startTime) < MAX_PROCESSING_TIME_MS) {

                val timeUs = currentTimeMs * 1000L

                // Get frame at specific time using getFrameAtTime
                val frame = retriever.getFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST
                )

                if (frame != null) {
                    // Scale down the bitmap for faster processing
                    val scaledFrame = scaleBitmap(frame, 160, 120)
                    // FAST: Extract red channel from scaled frame
                    val redValue = extractRedFromBitmapFast(scaledFrame)
                    redSignal.add(redValue)
                    frameCount++

                    // Recycle the original bitmap to save memory
                    frame.recycle()
                }

                currentTimeMs += targetFrameIntervalMs

                // Log progress every 20 frames
                if (frameCount % 20 == 0) {
                    val elapsed = System.currentTimeMillis() - startTime
                    Log.d(TAG, "Processed $frameCount/$maxFrames frames in ${elapsed}ms")
                }
            }

            Log.d(TAG, "Successfully extracted $frameCount frames in ${System.currentTimeMillis() - startTime}ms")

            if (frameCount < 50) { // Need at least 50 frames
                throw IllegalArgumentException("Could not extract enough frames ($frameCount). Video might be corrupted.")
            }

        } catch (e: Exception) {
            Log.e(TAG, "Error in fast video processing: ${e.message}", e)
            throw e
        } finally {
            retriever.release()
        }

        val totalTime = System.currentTimeMillis() - startTime
        Log.d(TAG, "Total extraction time: ${totalTime}ms")

        // Normalize signal quickly
        val processedSignal = normalizeSignalFast(redSignal)

        return Pair(processedSignal, TARGET_FPS)
    }

    /**
     * Scale bitmap to smaller size for faster processing
     */
    private fun scaleBitmap(bitmap: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
        return Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
    }

    /**
     * FAST: Get video FPS quickly
     */
    private fun getVideoFPSFast(retriever: MediaMetadataRetriever, durationMs: Long): Double {
        return try {
            val fpsStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
            fpsStr?.toDouble() ?: 30.0
        } catch (e: Exception) {
            30.0 // Default
        }
    }

    /**
     * FAST: Extract red channel from small bitmap
     */
    private fun extractRedFromBitmapFast(bitmap: Bitmap): Double {
        val width = bitmap.width
        val height = bitmap.height

        // Use even smaller ROI for speed
        val roiYStart = height * 4 / 10  // 40%
        val roiYEnd = height * 6 / 10    // 60%
        val roiXStart = width * 4 / 10   // 40%
        val roiXEnd = width * 6 / 10     // 60%

        var sum = 0.0
        var pixelCount = 0

        // OPTIMIZATION: Sample every 5th pixel (5x faster)
        for (y in roiYStart until roiYEnd step 5) {
            for (x in roiXStart until roiXEnd step 5) {
                val pixel = bitmap.getPixel(x, y)
                // Extract RED component (0-255)
                val red = (pixel shr 16) and 0xFF
                sum += red.toDouble()
                pixelCount++
            }
        }

        // Recycle the scaled bitmap
        bitmap.recycle()

        return if (pixelCount > 0) sum / pixelCount else 0.0
    }

    /**
     * FAST: Normalize signal with minimal operations
     */
    private fun normalizeSignalFast(signal: List<Double>): List<Double> {
        if (signal.isEmpty()) return emptyList()

        // Simple mean subtraction
        val mean = calculateMeanFast(signal)
        val zeroMean = signal.map { it - mean }

        // Simple scaling
        val maxVal = zeroMean.maxOrNull() ?: 1.0
        val minVal = zeroMean.minOrNull() ?: 0.0
        val range = maxVal - minVal

        return if (range > 0.001) {
            zeroMean.map { it / range }
        } else {
            zeroMean
        }
    }

    /**
     * FAST: Calculate mean (optimized)
     */
    private fun calculateMeanFast(signal: List<Double>): Double {
        var sum = 0.0
        for (value in signal) {
            sum += value
        }
        return sum / signal.size
    }

    /**
     * Check if video can be processed quickly
     */
    fun canProcessVideoFast(videoUri: Uri): Boolean {
        return try {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, videoUri)

            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val durationMs = durationStr?.toLong() ?: 0L

            retriever.release()

            durationMs in 10000L..120000L // 10 seconds to 2 minutes
        } catch (e: Exception) {
            false
        }
    }
}