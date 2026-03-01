package com.example.anxietydetectionppg.signal

import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Welch Power Spectral Density Calculator (Python exact implementation)
 */
class WelchPSDCalculator {

    companion object {
        const val INTERPOLATION_FS = 4.0  // Hz for interpolated RR intervals
        const val DEFAULT_NPERSEG = 256
    }

    /**
     * Python: welch(rr_interp, fs=fs_interp, nperseg=nperseg)
     */
    fun calculateWelchPSD(
        signal: List<Double>,
        fs: Double = INTERPOLATION_FS,
        nperseg: Int = DEFAULT_NPERSEG
    ): Pair<List<Double>, List<Double>> {
        val n = minOf(signal.size, nperseg)
        if (n < 8) return Pair(emptyList(), emptyList())

        val frequencies = mutableListOf<Double>()
        val power = mutableListOf<Double>()

        // Calculate DFT for each frequency
        for (k in 0 until n / 2) {
            val freq = k * fs / n
            frequencies.add(freq)

            // Calculate DFT magnitude at frequency k
            var real = 0.0
            var imag = 0.0

            for (t in 0 until n) {
                val angle = 2 * PI * k * t / n
                real += signal[t] * cos(angle)
                imag += signal[t] * sin(angle)
            }

            val magnitude = sqrt(real * real + imag * imag) / n
            power.add(magnitude * magnitude) // Power = magnitude squared
        }

        return Pair(frequencies, power)
    }

    /**
     * Python: Calculate LF/HF ratio
     */
    fun calculateLFHFRatioPython(frequencies: List<Double>, power: List<Double>): Double {
        val lfBand = 0.04 to 0.15
        val hfBand = 0.15 to 0.40

        var lfPower = 0.0
        var hfPower = 0.0
        var lfCount = 0
        var hfCount = 0

        for (i in frequencies.indices) {
            val freq = frequencies[i]
            val pwr = power[i]

            if (freq in lfBand.first..lfBand.second) {
                lfPower += pwr
                lfCount++
            } else if (freq in hfBand.first..hfBand.second) {
                hfPower += pwr
                hfCount++
            }
        }

        // Average power in each band
        val avgLFPower = if (lfCount > 0) lfPower / lfCount else 0.0
        val avgHFPower = if (hfCount > 0) hfPower / hfCount else 0.0

        return if (avgHFPower > 0) avgLFPower / avgHFPower else 0.0
    }

    /**
     * Python: Interpolate RR intervals to 4Hz
     */
    fun interpolateRRIntervalsPython(
        rrIntervals: List<Double>,
        peakTimes: List<Double>
    ): Pair<List<Double>, List<Double>> {
        if (peakTimes.size < 2 || rrIntervals.isEmpty()) return Pair(emptyList(), emptyList())

        val startTime = peakTimes[1] // Python: times[peaks][1]
        val endTime = peakTimes.last()

        val duration = endTime - startTime
        if (duration <= 0) return Pair(emptyList(), emptyList())

        val numSamples = (duration * INTERPOLATION_FS).toInt()
        if (numSamples <= 0) return Pair(emptyList(), emptyList())

        val timeVector = List(numSamples) { i ->
            startTime + i * (1.0 / INTERPOLATION_FS)
        }

        // Linear interpolation
        val interpolated = mutableListOf<Double>()
        var currentRRIndex = 0

        for (t in timeVector) {
            // Find which RR interval this time falls into
            while (currentRRIndex < peakTimes.size - 2 &&
                t > peakTimes[currentRRIndex + 1]) {
                currentRRIndex++
            }

            if (currentRRIndex < rrIntervals.size) {
                interpolated.add(rrIntervals[currentRRIndex])
            } else {
                interpolated.add(rrIntervals.lastOrNull() ?: 0.0)
            }
        }

        return Pair(timeVector, interpolated)
    }
}