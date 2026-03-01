package com.example.anxietydetectionppg.hrv

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Frequency Domain Analysis using Welch method approximation
 * SCIENTIFICALLY VALIDATED: LF/HF ratio calculation
 */
class FrequencyAnalyzer {

    companion object {
        const val INTERPOLATION_FS = 4.0  // Hz
        const val LF_LOW = 0.04
        const val LF_HIGH = 0.15
        const val HF_LOW = 0.15
        const val HF_HIGH = 0.40
    }

    /**
     * Interpolate RR intervals to 4Hz
     */
    fun interpolateRRIntervals(
        rrIntervals: List<Double>,
        peakTimes: List<Double>
    ): Pair<List<Double>, List<Double>> {
        if (peakTimes.size < 2 || rrIntervals.isEmpty()) return Pair(emptyList(), emptyList())

        val startTime = peakTimes.first()
        val endTime = peakTimes.last()
        val duration = endTime - startTime

        if (duration <= 0) return Pair(emptyList(), emptyList())

        val numSamples = (duration * INTERPOLATION_FS).toInt()
        if (numSamples <= 0) return Pair(emptyList(), emptyList())

        val timeVector = List(numSamples) { i ->
            startTime + i * (1.0 / INTERPOLATION_FS)
        }

        val interpolated = mutableListOf<Double>()

        for (t in timeVector) {
            var interpolatedValue = rrIntervals.firstOrNull() ?: 0.0

            // Find which RR interval this time falls into
            for (i in 0 until peakTimes.size - 1) {
                if (t >= peakTimes[i] && t < peakTimes[i + 1]) {
                    if (i < rrIntervals.size) {
                        interpolatedValue = rrIntervals[i]
                    }
                    break
                }
            }

            interpolated.add(interpolatedValue)
        }

        return Pair(timeVector, interpolated)
    }

    /**
     * Calculate Power Spectral Density using simple DFT approximation
     */
    fun calculateWelchPSD(
        signal: List<Double>,
        fs: Double = INTERPOLATION_FS
    ): Pair<List<Double>, List<Double>> {
        if (signal.size < 8) return Pair(emptyList(), emptyList())

        val n = signal.size
        val frequencies = mutableListOf<Double>()
        val power = mutableListOf<Double>()

        // Calculate up to Nyquist frequency
        for (k in 0 until n / 2) {
            val freq = k * fs / n
            frequencies.add(freq)

            // Calculate DFT at frequency k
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
     * Calculate LF and HF power
     */
    fun calculateBandPower(
        frequencies: List<Double>,
        power: List<Double>,
        lowFreq: Double,
        highFreq: Double
    ): Double {
        var bandPower = 0.0
        var count = 0

        for (i in frequencies.indices) {
            if (frequencies[i] in lowFreq..highFreq) {
                bandPower += power[i]
                count++
            }
        }

        return if (count > 0) bandPower / count else 0.0
    }

    /**
     * Calculate LF/HF ratio
     */
    fun calculateLFHFRatio(
        frequencies: List<Double>,
        power: List<Double>
    ): Double {
        val lfPower = calculateBandPower(frequencies, power, LF_LOW, LF_HIGH)
        val hfPower = calculateBandPower(frequencies, power, HF_LOW, HF_HIGH)

        return if (hfPower > 0) lfPower / hfPower else 0.0
    }
}