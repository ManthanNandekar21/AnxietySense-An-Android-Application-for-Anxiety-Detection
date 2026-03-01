package com.example.anxietydetectionppg.hrv

import kotlin.math.pow
import kotlin.math.sqrt

/**
 * HRV Time Domain Analysis
 * SCIENTIFICALLY VALIDATED: RMSSD and SDNN calculation
 */
class HRVAnalyzer {

    /**
     * Calculate RMSSD (Root Mean Square of Successive Differences)
     */
    fun calculateRMSSD(rrIntervals: List<Double>): Double {
        if (rrIntervals.size < 2) return 0.0

        var sumSquaredDiffs = 0.0
        for (i in 1 until rrIntervals.size) {
            val diff = rrIntervals[i] - rrIntervals[i - 1]
            sumSquaredDiffs += diff.pow(2)
        }

        return sqrt(sumSquaredDiffs / (rrIntervals.size - 1))
    }

    /**
     * Calculate SDNN (Standard Deviation of NN intervals)
     */
    fun calculateSDNN(rrIntervals: List<Double>): Double {
        if (rrIntervals.isEmpty()) return 0.0

        val mean = rrIntervals.average()
        val variance = rrIntervals.map { (it - mean).pow(2) }.average()

        return sqrt(variance)
    }

    /**
     * Calculate heart rate from RR intervals
     */
    fun calculateBPM(rrIntervals: List<Double>): Double {
        if (rrIntervals.isEmpty()) return 0.0

        val meanRR = rrIntervals.average()
        return 60.0 / meanRR
    }
}