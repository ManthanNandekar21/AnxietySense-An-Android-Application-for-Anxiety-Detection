package com.example.anxietydetectionppg.utils

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Checks signal quality for PPG analysis
 */
class SignalQualityChecker {

    companion object {
        const val MIN_SIGNAL_AMPLITUDE = 0.1
        const val MAX_SATURATION_RATIO = 0.9
        const val MIN_VALID_PEAKS = 5
    }

    /**
     * Check for signal saturation (too bright)
     */
    fun checkSaturation(signal: List<Double>): Boolean {
        if (signal.isEmpty()) return false

        val maxValue = signal.maxOrNull() ?: 0.0
        val minValue = signal.minOrNull() ?: 0.0
        val range = maxValue - minValue

        return range < MIN_SIGNAL_AMPLITUDE
    }

    /**
     * Check for motion artifacts (excessive high-frequency content)
     */
    fun checkMotionArtifacts(signal: List<Double>): Boolean {
        if (signal.size < 10) return false

        var highFreqEnergy = 0.0
        var totalEnergy = 0.0

        for (i in 1 until signal.size) {
            val diff = abs(signal[i] - signal[i - 1])
            highFreqEnergy += diff * diff
            totalEnergy += signal[i] * signal[i]
        }

        val ratio = highFreqEnergy / max(totalEnergy, 0.001)
        return ratio > 0.5 // High ratio indicates motion
    }

    /**
     * Calculate overall signal quality score (0-1)
     */
    fun calculateQualityScore(
        signal: List<Double>,
        peaks: List<Int>
    ): Float {
        var score = 0f

        // Amplitude score
        val amplitude = calculateAmplitude(signal)
        if (amplitude > MIN_SIGNAL_AMPLITUDE) {
            score += 0.4f
        }

        // Peak count score
        if (peaks.size >= MIN_VALID_PEAKS) {
            score += 0.4f
        }

        // Consistency score
        if (!checkMotionArtifacts(signal)) {
            score += 0.2f
        }

        return min(max(score, 0f), 1f)
    }

    private fun calculateAmplitude(signal: List<Double>): Double {
        if (signal.isEmpty()) return 0.0
        val maxVal = signal.maxOrNull() ?: 0.0
        val minVal = signal.minOrNull() ?: 0.0
        return maxVal - minVal
    }
}