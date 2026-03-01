package com.example.anxietydetectionppg.classifier

import com.example.anxietydetectionppg.data.AnxietyStatus

/**
 * Anxiety classification based on LF/HF ratio
 * SCIENTIFICALLY VALIDATED: Fixed thresholds from literature
 */
class AnxietyClassifier {

    companion object {
        const val RELAXED_THRESHOLD = 1.0
        const val MILD_STRESS_THRESHOLD = 2.5
    }

    /**
     * Classify anxiety level based on LF/HF ratio
     * LF/HF < 1.0       → Relaxed
     * 1.0 – 2.5        → Mild Stress
     * > 2.5            → High Anxiety Risk
     */
    fun classify(lfHfRatio: Float): AnxietyStatus {
        return when {
            lfHfRatio < RELAXED_THRESHOLD -> AnxietyStatus.RELAXED
            lfHfRatio <= MILD_STRESS_THRESHOLD -> AnxietyStatus.MILD_STRESS
            else -> AnxietyStatus.HIGH_ANXIETY_RISK
        }
    }

    /**
     * Get status color for UI
     */
    fun getStatusColor(status: AnxietyStatus): Int {
        return when (status) {
            AnxietyStatus.RELAXED -> android.graphics.Color.GREEN
            AnxietyStatus.MILD_STRESS -> android.graphics.Color.YELLOW
            AnxietyStatus.HIGH_ANXIETY_RISK -> android.graphics.Color.RED
            else -> android.graphics.Color.GRAY
        }
    }

    /**
     * Get status text for UI
     */
    fun getStatusText(status: AnxietyStatus): String {
        return when (status) {
            AnxietyStatus.RELAXED -> "Relaxed"
            AnxietyStatus.MILD_STRESS -> "Mild Stress"
            AnxietyStatus.HIGH_ANXIETY_RISK -> "High Anxiety Risk"
            else -> "Unknown"
        }
    }
}