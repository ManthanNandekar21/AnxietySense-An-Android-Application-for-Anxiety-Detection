package com.example.anxietydetectionppg.signal

import android.util.Log
import kotlin.math.abs

/**
 * Peak detection for PPG signal with Python algorithm
 */
class PeakDetector(private val samplingRate: Double) {

    companion object {
        private const val TAG = "PeakDetector"
    }

    /**
     * Python exact method: find_peaks(filtered_signal, distance=int(fps / 2.5))
     */
    fun detectPeaksPython(filteredSignal: List<Double>): List<Int> {
        if (filteredSignal.size < 10) return emptyList()

        val peaks = mutableListOf<Int>()
        val minDistance = (samplingRate / 2.5).toInt() // Python exact: fps/2.5

        // Find local maxima (Python find_peaks logic)
        for (i in 1 until filteredSignal.size - 1) {
            // Check if it's a local maximum
            if (filteredSignal[i] > filteredSignal[i - 1] &&
                filteredSignal[i] > filteredSignal[i + 1]) {

                // Check distance from previous peak
                if (peaks.isEmpty() || (i - peaks.last()) >= minDistance) {
                    peaks.add(i)
                } else {
                    // If peaks are too close, keep the higher one
                    val lastPeak = peaks.last()
                    if (filteredSignal[i] > filteredSignal[lastPeak]) {
                        peaks[peaks.size - 1] = i
                    }
                }
            }
        }

        Log.d(TAG, "Python peaks detected: ${peaks.size} with distance $minDistance")
        return peaks
    }

    /**
     * Python exact method: np.diff(times[peaks])
     */
    fun calculateRRIntervalsPython(peaks: List<Int>, times: List<Double>): List<Double> {
        if (peaks.size < 2) return emptyList()

        val rrIntervals = mutableListOf<Double>()
        for (i in 1 until peaks.size) {
            if (peaks[i] < times.size && peaks[i-1] < times.size) {
                val interval = times[peaks[i]] - times[peaks[i-1]]
                // Apply physiological constraints
                if (interval in 0.4..1.5) { // 40-150 BPM
                    rrIntervals.add(interval)
                }
            }
        }

        Log.d(TAG, "RR intervals calculated: ${rrIntervals.size}")
        return rrIntervals
    }

    /**
     * Python exact method: Calculate RMSSD
     */
    fun calculateRMSSDPython(rrIntervals: List<Double>): Double {
        if (rrIntervals.size < 2) return 0.0

        var sumSquaredDiffs = 0.0
        for (i in 1 until rrIntervals.size) {
            val diff = rrIntervals[i] - rrIntervals[i - 1]
            sumSquaredDiffs += diff * diff
        }

        return kotlin.math.sqrt(sumSquaredDiffs / (rrIntervals.size - 1))
    }

    /**
     * Python exact method: Calculate SDNN
     */
    fun calculateSDNNPython(rrIntervals: List<Double>): Double {
        if (rrIntervals.isEmpty()) return 0.0

        val mean = rrIntervals.average()
        val variance = rrIntervals.map { (it - mean) * (it - mean) }.average()

        return kotlin.math.sqrt(variance)
    }
}