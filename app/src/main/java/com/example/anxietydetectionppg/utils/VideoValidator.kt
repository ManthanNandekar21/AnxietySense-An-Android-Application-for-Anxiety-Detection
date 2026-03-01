package com.example.anxietydetectionppg.utils

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log

/**
 * Validates video files for PPG analysis
 */
class VideoValidator(private val context: Context) {

    companion object {
        private const val TAG = "VideoValidator"
        const val MIN_DURATION_SECONDS = 10
        const val MAX_DURATION_SECONDS = 80
        const val MIN_FPS = 20.0
        const val MAX_FPS = 60.0
    }

    /**
     * Validate video for PPG analysis
     */
    fun validateVideo(videoUri: Uri): ValidationResult {
        val retriever = MediaMetadataRetriever()

        return try {
            retriever.setDataSource(context, videoUri)

            // Check duration
            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val durationMs = durationStr?.toLong() ?: 0L
            val durationSeconds = durationMs / 1000.0

            if (durationSeconds < MIN_DURATION_SECONDS) {
                return ValidationResult(false, "Video too short ($durationSeconds seconds). Need at least $MIN_DURATION_SECONDS seconds.")
            }

            if (durationSeconds > MAX_DURATION_SECONDS) {
                return ValidationResult(false, "Video too long ($durationSeconds seconds). Maximum $MAX_DURATION_SECONDS seconds recommended.")
            }

            // Check FPS
            val fps = extractFPS(retriever, durationMs)
            if (fps < MIN_FPS) {
                return ValidationResult(false, "Video FPS too low ($fps). Need at least $MIN_FPS FPS.")
            }

            if (fps > MAX_FPS) {
                return ValidationResult(false, "Video FPS too high ($fps). Maximum $MAX_FPS FPS recommended.")
            }

            // Check resolution (optional)
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0
            Log.d(TAG, "Video validated: ${durationSeconds}s, ${fps}FPS, rotation: $rotation°")

            ValidationResult(true, "Video validated successfully")

        } catch (e: Exception) {
            Log.e(TAG, "Video validation error: ${e.message}")
            ValidationResult(false, "Invalid video file: ${e.message}")
        } finally {
            retriever.release()
        }
    }

    private fun extractFPS(retriever: MediaMetadataRetriever, durationMs: Long): Double {
        return try {
            val fpsStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
            fpsStr?.toDouble() ?: 30.0 // Default to 30 FPS
        } catch (e: Exception) {
            30.0 // Default to 30 FPS on error
        }
    }

    data class ValidationResult(val isValid: Boolean, val message: String)
}