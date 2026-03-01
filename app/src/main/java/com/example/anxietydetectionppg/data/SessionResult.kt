package com.example.anxietydetectionppg.data

import java.util.Date

/**
 * Data class to store the complete analysis results
 */
data class SessionResult(
    val timestamp: Date = Date(),
    val bpm: Float = 0f,
    val rmssdMs: Float = 0f,
    val sdnn: Float = 0f,
    val lfHfRatio: Float = 0f,
    val anxietyStatus: AnxietyStatus = AnxietyStatus.UNKNOWN,
    val signalQuality: Float = 0f,
    val recordingDuration: Long = 0,
    val rrIntervals: List<Double> = emptyList(),
    val rawSignal: List<Double> = emptyList(),
    val filteredSignal: List<Double> = emptyList(),
    val peakIndices: List<Int> = emptyList()
)

enum class AnxietyStatus {
    UNKNOWN,
    RELAXED,
    MILD_STRESS,
    HIGH_ANXIETY_RISK
}