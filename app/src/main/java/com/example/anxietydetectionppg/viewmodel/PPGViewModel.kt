package com.example.anxietydetectionppg.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.anxietydetectionppg.classifier.AnxietyClassifier
import com.example.anxietydetectionppg.data.SessionResult
import com.example.anxietydetectionppg.signal.BandpassFilter
import com.example.anxietydetectionppg.signal.OptimizedVideoFrameExtractor
import com.example.anxietydetectionppg.signal.PeakDetector
import com.example.anxietydetectionppg.signal.WelchPSDCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.sqrt
import android.os.SystemClock

class PPGViewModel : ViewModel() {

    companion object {
        private const val TAG = "PPGViewModel"
    }

    private val classifier = AnxietyClassifier()
    private val welchCalculator = WelchPSDCalculator()

    private val _processingState = MutableLiveData<ProcessingState>(ProcessingState.IDLE)
    val processingState: LiveData<ProcessingState> = _processingState

    private val _frameCount = MutableLiveData<Pair<Int, Int>>(Pair(0, 900))
    val frameCount: LiveData<Pair<Int, Int>> = _frameCount

    private val _analysisResult = MutableLiveData<SessionResult>(SessionResult())
    val analysisResult: LiveData<SessionResult> = _analysisResult

    private val _signalQuality = MutableLiveData<Float>(0f)
    val signalQuality: LiveData<Float> = _signalQuality

    sealed class ProcessingState {
        object IDLE : ProcessingState()
        object PROCESSING : ProcessingState()
        data class ERROR(val message: String) : ProcessingState()
        object COMPLETE : ProcessingState()
    }

    fun updateFrameCount(current: Int, total: Int) {
        _frameCount.postValue(Pair(current, total))
    }

    // ==================== PYTHON ALGORITHM - IMPROVED ====================

    /**
     * Process signal using Python exact algorithm
     */
    fun processSignal(
        rawSignal: List<Double>,
        samplingRate: Double = 30.0
    ) {
        viewModelScope.launch {
            _processingState.postValue(ProcessingState.PROCESSING)

            try {
                // Validate signal first
                if (!validateSignal(rawSignal)) {
                    throw IllegalArgumentException("Invalid signal detected. Please ensure good finger contact and proper lighting.")
                }

                val result = withContext(Dispatchers.Default) {
                    performPythonExactAnalysis(rawSignal, samplingRate, isFromVideo = false)
                }

                _analysisResult.postValue(result)
                _processingState.postValue(ProcessingState.COMPLETE)

                Log.d(TAG, "Python algorithm completed. BPM=${result.bpm}, LF/HF=${result.lfHfRatio}")

            } catch (e: Exception) {
                Log.e(TAG, "Error in Python algorithm: ${e.message}", e)
                _processingState.postValue(ProcessingState.ERROR(e.message ?: "Processing failed"))
            }
        }
    }

    /**
     * Python EXACT algorithm implementation with video/live differentiation
     */
    private fun performPythonExactAnalysis(
        redAvgValues: List<Double>, // Raw red channel values
        fps: Double,
        isFromVideo: Boolean = false
    ): SessionResult {
        Log.d(TAG, "Python Algorithm: ${redAvgValues.size} samples at ${fps}Hz (Video: $isFromVideo)")
        val startTime = System.currentTimeMillis()

        // ===== STEP 1: Python signal preprocessing =====
        val redSignal = processRawSignal(redAvgValues)

        // ===== STEP 2: Bandpass filter (0.8-3.0 Hz, order=4) =====
        Log.d(TAG, "Applying bandpass filter...")
        val filter = BandpassFilter(fps)
        val filteredSignal = filter.filter(redSignal)
        Log.d(TAG, "Filter applied: ${filteredSignal.size} samples")

        // ===== STEP 3: Create time array =====
        val times = List(redAvgValues.size) { i -> i / fps }

        // ===== STEP 4: Peak detection =====
        Log.d(TAG, "Detecting peaks...")
        val peakDetector = PeakDetector(fps)

        // Use different parameters for video vs live
        val peaks = if (isFromVideo) {
            // Video signals might be weaker, use more sensitive detection
            detectPeaksForVideo(filteredSignal, fps)
        } else {
            // Live camera - use standard detection
            peakDetector.detectPeaksPython(filteredSignal)
        }

        Log.d(TAG, "Peaks detected: ${peaks.size} (video: $isFromVideo)")

        if (peaks.size < 5) {
            // Try alternative detection for weak signals
            val altPeaks = detectPeaksAlternative(filteredSignal, fps)
            if (altPeaks.size >= 5) {
                return processWithPeaks(altPeaks, times, filteredSignal, redAvgValues, fps, isFromVideo)
            }
            throw IllegalArgumentException("Insufficient peaks detected (${peaks.size}). Need at least 5.")
        }

        return processWithPeaks(peaks, times, filteredSignal, redAvgValues, fps, isFromVideo)
    }

    /**
     * Process raw signal (Python preprocessing)
     */
    private fun processRawSignal(signal: List<Double>): List<Double> {
        if (signal.isEmpty()) return emptyList()

        // Python: red_signal = red_signal - np.mean(red_signal)
        val mean = signal.average()
        val zeroMean = signal.map { it - mean }

        // Python: red_signal = red_signal / np.max(np.abs(red_signal))
        val maxAbs = zeroMean.maxOfOrNull { kotlin.math.abs(it) } ?: 1.0
        return if (maxAbs > 0) {
            zeroMean.map { it / maxAbs }
        } else {
            zeroMean
        }
    }

    /**
     * Detect peaks for video (more sensitive)
     */
    private fun detectPeaksForVideo(signal: List<Double>, fps: Double): List<Int> {
        val peakDetector = PeakDetector(fps)

        // Try multiple detection methods for video
        val peaks1 = peakDetector.detectPeaksPython(signal)

        // If not enough peaks, try with relaxed parameters
        if (peaks1.size >= 5) return peaks1

        // Alternative: threshold-based detection
        return detectPeaksAlternative(signal, fps)
    }

    /**
     * Alternative peak detection for weak signals
     */
    private fun detectPeaksAlternative(signal: List<Double>, fps: Double): List<Int> {
        val peaks = mutableListOf<Int>()
        val threshold = signal.average()

        // Simple threshold-based detection
        for (i in 1 until signal.size - 1) {
            if (signal[i] > threshold &&
                signal[i] > signal[i - 1] &&
                signal[i] > signal[i + 1]) {
                // Ensure minimum distance (0.4 seconds)
                if (peaks.isEmpty() || (i - peaks.last()) >= (fps * 0.4).toInt()) {
                    peaks.add(i)
                }
            }
        }

        Log.d(TAG, "Alternative peaks detected: ${peaks.size}")
        return peaks
    }

    /**
     * Process with detected peaks
     */
    private fun processWithPeaks(
        peaks: List<Int>,
        times: List<Double>,
        filteredSignal: List<Double>,
        rawSignal: List<Double>,
        fps: Double,
        isFromVideo: Boolean
    ): SessionResult {
        // ===== STEP 5: Calculate heart rate =====
        val duration = times.last() - times.first()
        val bpm = if (duration > 0) (peaks.size / duration) * 60.0 else 0.0
        Log.d(TAG, "BPM calculated: $bpm")

        // ===== STEP 6: Calculate RR intervals =====
        val peakDetector = PeakDetector(fps)
        val rrIntervals = peakDetector.calculateRRIntervalsPython(peaks, times)
        Log.d(TAG, "RR intervals: ${rrIntervals.size}")

        // ===== STEP 7: HRV Time Domain Metrics =====
        val rmssd = peakDetector.calculateRMSSDPython(rrIntervals)
        val sdnn = peakDetector.calculateSDNNPython(rrIntervals)
        val rmssdMs = rmssd * 1000
        Log.d(TAG, "HRV: RMSSD=${rmssdMs}ms, SDNN=${sdnn}s")

        // ===== STEP 8: Frequency Domain Analysis =====
        var lfHfRatio = 0f
        var anxietyStatus = com.example.anxietydetectionppg.data.AnxietyStatus.UNKNOWN

        if (rrIntervals.size >= 5) {
            val peakTimes = peaks.map { times[it] }

            // Interpolate to 4Hz
            val (interpTimes, interpRR) = welchCalculator.interpolateRRIntervalsPython(
                rrIntervals,
                peakTimes
            )

            if (interpRR.size >= 64) {
                // Welch PSD
                val (frequencies, psd) = welchCalculator.calculateWelchPSD(interpRR)

                // Calculate LF/HF ratio
                lfHfRatio = welchCalculator.calculateLFHFRatioPython(frequencies, psd).toFloat()
                Log.d(TAG, "LF/HF ratio: $lfHfRatio")

                // Anxiety classification
                anxietyStatus = classifier.classify(lfHfRatio)
            }
        }

        // ===== STEP 9: Signal Quality =====
        val qualityScore = calculateSignalQuality(filteredSignal, peaks, isFromVideo)
        _signalQuality.postValue(qualityScore)

        val startTime = System.currentTimeMillis()
        val processingTime = System.currentTimeMillis() - startTime
        Log.d(TAG, "Total processing time: ${processingTime}ms")

        return SessionResult(
            bpm = bpm.toFloat(),
            rmssdMs = rmssdMs.toFloat(),
            sdnn = sdnn.toFloat(),
            lfHfRatio = lfHfRatio,
            anxietyStatus = anxietyStatus,
            signalQuality = qualityScore,
            recordingDuration = (rawSignal.size / fps).toLong(),
            rrIntervals = rrIntervals,
            rawSignal = rawSignal.takeLast(100),
            filteredSignal = filteredSignal.takeLast(100),
            peakIndices = peaks
        )
    }

    /**
     * Calculate signal quality
     */
    private fun calculateSignalQuality(
        filteredSignal: List<Double>,
        peaks: List<Int>,
        isFromVideo: Boolean = false
    ): Float {
        var score = 0f

        // Peak count
        if (peaks.size >= 10) score += 0.5f
        else if (peaks.size >= 5) score += 0.3f
        else if (peaks.size >= 3) score += 0.1f

        // Signal amplitude
        val maxVal = filteredSignal.maxOrNull() ?: 0.0
        val minVal = filteredSignal.minOrNull() ?: 0.0
        val amplitude = maxVal - minVal

        if (amplitude > 0.5) score += 0.3f
        else if (amplitude > 0.2) score += 0.2f
        else if (amplitude > 0.1) score += 0.1f

        // Peak regularity
        if (peaks.size >= 3) {
            val intervals = mutableListOf<Double>()
            for (i in 1 until peaks.size) {
                intervals.add((peaks[i] - peaks[i-1]).toDouble())
            }
            val meanInterval = intervals.average()
            val variance = intervals.map { (it - meanInterval) * (it - meanInterval) }.average()
            val stdDev = sqrt(variance)
            val cv = stdDev / meanInterval // Coefficient of variation

            if (cv < 0.2) score += 0.2f
            else if (cv < 0.3) score += 0.1f
        }

        // Video signals might have lower quality, adjust expectations
        val adjustedScore = if (isFromVideo) score * 1.1f else score

        return adjustedScore.coerceIn(0f, 1f)
    }

    // ==================== SIGNAL VALIDATION ====================

    /**
     * Validate signal before processing
     */
    private fun validateSignal(signal: List<Double>): Boolean {
        if (signal.size < 100) {
            Log.w(TAG, "Signal too short: ${signal.size} samples")
            return false
        }

        // Check if signal has variation (not constant)
        val mean = signal.average()
        val variance = signal.map { (it - mean) * (it - mean) }.average()

        if (variance < 0.001) {
            Log.w(TAG, "Signal variance too low: $variance (constant signal)")
            return false
        }

        // Check signal range
        val minVal = signal.minOrNull() ?: 0.0
        val maxVal = signal.maxOrNull() ?: 0.0
        val range = maxVal - minVal

        if (range < 0.1) {
            Log.w(TAG, "Signal range too small: $range")
            return false
        }

        return true
    }

    // ==================== VIDEO PROCESSING ====================

    /**
     * Process video using Python algorithm with better error handling
     */
    fun processVideoPython(videoUri: Uri, context: Context) {
        viewModelScope.launch {
            _processingState.postValue(ProcessingState.PROCESSING)

            try {
                val videoProcessor = OptimizedVideoFrameExtractor(context)

                // Check if video can be processed
                if (!videoProcessor.canProcessVideo(videoUri)) {
                    throw IllegalArgumentException("Video is too short or invalid. Need at least 10 seconds.")
                }

                // Extract red channel signal
                val (redSignal, fps) = withContext(Dispatchers.IO) {
                    videoProcessor.extractRedChannelSignalFast(videoUri)
                }

                if (redSignal.isEmpty() || redSignal.size < 150) {
                    throw IllegalArgumentException("Could not extract sufficient signal from video (${redSignal.size} frames). Ensure finger covers camera completely.")
                }

                // Validate video signal
                if (!validateVideoSignal(redSignal)) {
                    throw IllegalArgumentException("Video doesn't contain valid PPG signal. Ensure good lighting and steady finger position.")
                }

                // Process with Python algorithm (mark as from video)
                val result = withContext(Dispatchers.Default) {
                    performPythonExactAnalysis(redSignal, fps, isFromVideo = true)
                }

                _analysisResult.postValue(result)
                _processingState.postValue(ProcessingState.COMPLETE)

                Log.d(TAG, "Video processing completed. BPM=${result.bpm}, LF/HF=${result.lfHfRatio}")

            } catch (e: Exception) {
                Log.e(TAG, "Video processing error: ${e.message}", e)
                _processingState.postValue(ProcessingState.ERROR("Video processing failed: ${e.message}"))
            }
        }
    }

    /**
     * Validate video signal
     */
    private fun validateVideoSignal(signal: List<Double>): Boolean {
        if (signal.size < 150) return false

        // Check for pulse-like variation
        val mean = signal.average()
        val variance = signal.map { (it - mean) * (it - mean) }.average()

        // Video signals might have lower variance
        return variance > 0.0005
    }

    // ==================== FAST VIDEO PROCESSING ====================

    /**
     * Process video quickly (under 1 minute)
     */
    fun processVideoFast(videoUri: Uri, context: Context) {
        viewModelScope.launch {
            _processingState.postValue(ProcessingState.PROCESSING)

            try {
                val videoProcessor = OptimizedVideoFrameExtractor(context)

                // Check if video can be processed quickly
                if (!videoProcessor.canProcessVideo(videoUri)) {
                    throw IllegalArgumentException("Video is too long or too short for fast processing. Please use 10-120 second videos.")
                }

                // Extract red channel signal
                val (redSignal, fps) = withContext(Dispatchers.IO) {
                    videoProcessor.extractRedChannelSignalFast(videoUri)
                }

                if (redSignal.isEmpty()) {
                    throw IllegalArgumentException("No PPG signal detected in video.")
                }

                // Validate signal quickly
                if (!hasValidSignalFast(redSignal)) {
                    throw IllegalArgumentException("Video doesn't contain valid finger pulse signal.")
                }

                // Process with optimized parameters
                val result = withContext(Dispatchers.Default) {
                    performFastAnalysis(redSignal, fps)
                }

                _analysisResult.postValue(result)
                _processingState.postValue(ProcessingState.COMPLETE)
                val startTime = System.currentTimeMillis()
                Log.d(TAG, "FAST processing completed in ${System.currentTimeMillis() - startTime}ms")

            } catch (e: Exception) {
                Log.e(TAG, "Fast video processing error: ${e.message}")
                _processingState.postValue(ProcessingState.ERROR("Processing failed: ${e.message}"))
            }
        }
    }

    /**
     * FAST: Simplified analysis for speed
     */
    private fun performFastAnalysis(
        rawSignal: List<Double>,
        samplingRate: Double
    ): SessionResult {
        Log.d(TAG, "FAST Analysis: ${rawSignal.size} samples at ${samplingRate}Hz")

        // 1. Simple filtering
        val filteredSignal = simpleBandpassFilter(rawSignal, samplingRate)

        // 2. Fast peak detection
        val minPeakDistance = (samplingRate / 2.0).toInt() // More relaxed for speed
        val peaks = detectPeaksFast(filteredSignal, minPeakDistance)

        if (peaks.size < 3) {
            throw IllegalArgumentException("Not enough heartbeats detected (${peaks.size}).")
        }

        // 3. Calculate BPM quickly
        val times = List(rawSignal.size) { i -> i / samplingRate }
        val duration = times.last() - times.first()
        val bpm = if (duration > 0) (peaks.size / duration) * 60.0 else 0.0

        // 4. Simple HRV calculation (skip frequency analysis for speed)
        val rrIntervals = calculateRRIntervalsFast(peaks, times)
        val rmssd = if (rrIntervals.size >= 2) calculateRMSSD(rrIntervals) else 0.0
        val sdnn = if (rrIntervals.isNotEmpty()) calculateSDNN(rrIntervals) else 0.0

        // 5. Simple anxiety estimation based on HRV
        val anxietyStatus = estimateAnxietyFromHRV(rmssd, sdnn)

        // 6. Signal quality (simplified)
        val qualityScore = calculateQualityScoreFast(filteredSignal, peaks)

        return SessionResult(
            bpm = bpm.toFloat(),
            rmssdMs = (rmssd * 1000).toFloat(),
            sdnn = sdnn.toFloat(),
            lfHfRatio = 0f, // Skip for speed
            anxietyStatus = anxietyStatus,
            signalQuality = qualityScore,
            recordingDuration = (rawSignal.size / samplingRate).toLong(),
            rrIntervals = rrIntervals,
            rawSignal = emptyList(), // Skip for memory
            filteredSignal = emptyList(), // Skip for memory
            peakIndices = peaks
        )
    }

    /**
     * FAST: Simple bandpass filter
     */
    private fun simpleBandpassFilter(signal: List<Double>, samplingRate: Double): List<Double> {
        if (signal.size < 10) return signal

        val result = mutableListOf<Double>()

        // Simple moving average high-pass
        var prev = signal[0]
        for (i in 1 until signal.size) {
            val filtered = 0.8 * prev + 0.2 * signal[i]
            result.add(filtered)
            prev = filtered
        }

        return result
    }

    /**
     * FAST: Simple peak detection
     */
    private fun detectPeaksFast(signal: List<Double>, minDistance: Int): List<Int> {
        val peaks = mutableListOf<Int>()

        for (i in 1 until signal.size - 1) {
            if (signal[i] > signal[i - 1] && signal[i] > signal[i + 1]) {
                if (peaks.isEmpty() || (i - peaks.last()) >= minDistance) {
                    peaks.add(i)
                }
            }
        }

        return peaks.take(30) // Limit to 30 peaks for speed
    }

    /**
     * FAST: Calculate RR intervals
     */
    private fun calculateRRIntervalsFast(peaks: List<Int>, times: List<Double>): List<Double> {
        val intervals = mutableListOf<Double>()

        for (i in 1 until peaks.size) {
            if (peaks[i] < times.size && peaks[i-1] < times.size) {
                val interval = times[peaks[i]] - times[peaks[i-1]]
                if (interval in 0.4..1.5) { // Physiological range
                    intervals.add(interval)
                }
            }
        }

        return intervals
    }

    /**
     * FAST: Check if signal is valid
     */
    private fun hasValidSignalFast(signal: List<Double>): Boolean {
        if (signal.size < 50) return false

        val mean = signal.average()
        var variance = 0.0
        for (value in signal) {
            val diff = value - mean
            variance += diff * diff
        }
        variance /= signal.size

        return variance > 0.001
    }

    /**
     * FAST: Estimate anxiety from HRV (simplified)
     */
    private fun estimateAnxietyFromHRV(rmssd: Double, sdnn: Double): com.example.anxietydetectionppg.data.AnxietyStatus {
        val hrvScore = rmssd * 1000 // Convert to ms

        return when {
            hrvScore > 50 -> com.example.anxietydetectionppg.data.AnxietyStatus.RELAXED
            hrvScore > 30 -> com.example.anxietydetectionppg.data.AnxietyStatus.MILD_STRESS
            else -> com.example.anxietydetectionppg.data.AnxietyStatus.HIGH_ANXIETY_RISK
        }
    }

    /**
     * FAST: Calculate quality score
     */
    private fun calculateQualityScoreFast(signal: List<Double>, peaks: List<Int>): Float {
        var score = 0f

        if (peaks.size >= 5) score += 0.6f
        if (peaks.size >= 10) score += 0.4f

        return score.coerceIn(0f, 1f)
    }

    // ==================== UTILITY METHODS ====================

    /**
     * Calculate RMSSD
     */
    private fun calculateRMSSD(rrIntervals: List<Double>): Double {
        if (rrIntervals.size < 2) return 0.0

        var sumSquaredDiffs = 0.0
        for (i in 1 until rrIntervals.size) {
            val diff = rrIntervals[i] - rrIntervals[i - 1]
            sumSquaredDiffs += diff * diff
        }

        return sqrt(sumSquaredDiffs / (rrIntervals.size - 1))
    }

    /**
     * Calculate SDNN
     */
    private fun calculateSDNN(rrIntervals: List<Double>): Double {
        if (rrIntervals.isEmpty()) return 0.0

        val mean = rrIntervals.average()
        val variance = rrIntervals.map { (it - mean) * (it - mean) }.average()

        return sqrt(variance)
    }

    // ==================== GETTERS ====================

    fun getCurrentResult(): SessionResult? = _analysisResult.value

    fun reset() {
        _processingState.value = ProcessingState.IDLE
        _frameCount.value = Pair(0, 900)
        _signalQuality.value = 0f
        _analysisResult.value = SessionResult()
    }
}