package com.example.anxietydetectionppg.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.example.anxietydetectionppg.R
import com.example.anxietydetectionppg.databinding.FragmentResultBinding
import com.example.anxietydetectionppg.data.AnxietyStatus
import com.example.anxietydetectionppg.viewmodel.PPGViewModel
import java.text.SimpleDateFormat
import java.util.Locale
import android.widget.Toast

class ResultFragment : Fragment() {

    private var _binding: FragmentResultBinding? = null
    private val binding get() = _binding!!

    // CRITICAL: Use activityViewModels() to share ViewModel with CameraFragment
    private val viewModel: PPGViewModel by activityViewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentResultBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.d("ResultFragment", "ResultFragment created")

        // Initialize with default values
        binding.tvTimestamp.text = "Measured at: --:--:--"
        binding.tvBpm.text = "Heart Rate: -- BPM"
        binding.tvRmssd.text = "RMSSD: -- ms"
        binding.tvSdnn.text = "SDNN: -- s"
        binding.tvLfHf.text = "LF/HF Ratio: --"
        binding.tvStatus.text = "Processing..."
        binding.tvQuality.text = "Signal Quality: --%"
        binding.tvSuggestion.text = "Processing your results..."
        binding.tvDisclaimer.text = "This app is for informational purposes only. Not a medical device. Consult a healthcare professional for medical advice."

        // Initially hide suggestion card
        binding.suggestionCard.visibility = View.GONE

        // Set initial colors
        binding.tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
        binding.tvQuality.setTextColor(Color.GRAY)

        // Make sure results card is visible
        binding.resultsCard.visibility = View.VISIBLE

        // CRITICAL: Check for existing data immediately
        viewModel.getCurrentResult()?.let { result ->
            Log.d("ResultFragment", "Found existing result: BPM=${result.bpm}")
            if (result.bpm > 0) {
                updateUI(result)
            }
        }

        // Observe LiveData for updates
        viewModel.analysisResult.observe(viewLifecycleOwner) { result ->
            Log.d("ResultFragment", "LiveData updated: BPM=${result.bpm}, LF/HF=${result.lfHfRatio}")
            if (result.bpm > 0) {
                updateUI(result)
            } else {
                binding.tvStatus.text = "Processing data..."
                binding.tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
            }
        }

        // Also observe processing state for debugging
        viewModel.processingState.observe(viewLifecycleOwner) { state ->
            Log.d("ResultFragment", "Processing state: $state")
            when (state) {
                is PPGViewModel.ProcessingState.COMPLETE -> {
                    Log.d("ResultFragment", "Processing COMPLETE state received")
                    // Data should already be in analysisResult LiveData
                }
                is PPGViewModel.ProcessingState.ERROR -> {
                    binding.tvStatus.text = "Error: ${state.message}"
                    binding.tvStatus.setTextColor(Color.RED)
                }
                else -> {}
            }
        }

        binding.btnRetry.setOnClickListener {
            Log.d("ResultFragment", "Retry button clicked")
            viewModel.reset()
            findNavController().popBackStack()
        }

        binding.btnFinish.setOnClickListener {
            Log.d("ResultFragment", "Finish button clicked")
            requireActivity().finish()
        }

        // Share button click listener
        binding.btnShare.setOnClickListener {
            shareResultsToClipboard()
        }

        // DEBUG: Log ViewModel hash to ensure sharing
        Log.d("ResultFragment", "ViewModel instance hash: ${viewModel.hashCode()}")
    }

    private fun updateUI(result: com.example.anxietydetectionppg.data.SessionResult) {
        Log.d("ResultFragment", "Updating UI with: BPM=${result.bpm}, LF/HF=${result.lfHfRatio}, Status=${result.anxietyStatus}")

        try {
            if (!isAdded) {
                Log.e("ResultFragment", "Fragment not attached, skipping UI update")
                return
            }

            // Make sure results card is visible
            binding.resultsCard.visibility = View.VISIBLE

            // Format timestamp
            val dateFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
            binding.tvTimestamp.text = "Measured at: ${dateFormat.format(result.timestamp)}"

            // Display metrics
            binding.tvBpm.text = getString(R.string.result_bpm, result.bpm)
            binding.tvRmssd.text = getString(R.string.result_rmssd, result.rmssdMs)
            binding.tvSdnn.text = getString(R.string.result_sdnn, result.sdnn)
            binding.tvLfHf.text = getString(R.string.result_lf_hf, result.lfHfRatio)

            // Display anxiety status
            val (statusText, statusEmoji) = when (result.anxietyStatus) {
                AnxietyStatus.RELAXED -> Pair(getString(R.string.status_relaxed), "😊")
                AnxietyStatus.MILD_STRESS -> Pair(getString(R.string.status_mild_stress), "😐")
                AnxietyStatus.HIGH_ANXIETY_RISK -> Pair(getString(R.string.status_high_anxiety), "😰")
                else -> Pair("Unknown", "❓")
            }

            val statusColor = when (result.anxietyStatus) {
                AnxietyStatus.RELAXED -> ContextCompat.getColor(requireContext(), R.color.success)
                AnxietyStatus.MILD_STRESS -> ContextCompat.getColor(requireContext(), R.color.warning)
                AnxietyStatus.HIGH_ANXIETY_RISK -> ContextCompat.getColor(requireContext(), R.color.danger)
                else -> ContextCompat.getColor(requireContext(), R.color.text_secondary)
            }

            binding.tvStatus.text = "$statusEmoji ${getString(R.string.result_status, statusText)}"
            binding.tvStatus.setTextColor(statusColor)

            // Update anxiety relief suggestions based on status
            updateAnxietySuggestions(result.anxietyStatus)

            // Signal quality indicator
            val qualityPercent = (result.signalQuality * 100).toInt()
            binding.tvQuality.text = "Signal Quality: $qualityPercent%"

            // Update quality indicator color
            val qualityColor = when {
                qualityPercent >= 70 -> Color.GREEN
                qualityPercent >= 40 -> Color.YELLOW
                else -> Color.RED
            }
            binding.tvQuality.setTextColor(qualityColor)

            Log.d("ResultFragment", "UI updated successfully!")

        } catch (e: Exception) {
            Log.e("ResultFragment", "Error updating UI: ${e.message}", e)
            binding.tvStatus.text = "Error displaying results"
            binding.tvStatus.setTextColor(Color.RED)
        }
    }

    private fun updateAnxietySuggestions(anxietyStatus: AnxietyStatus) {
        binding.suggestionCard.visibility = View.VISIBLE

        // Use surface color for background
        binding.suggestionCard.setCardBackgroundColor(
            ContextCompat.getColor(requireContext(), R.color.surface)
        )

        when (anxietyStatus) {
            AnxietyStatus.MILD_STRESS -> {
                binding.tvSuggestionTitle.text = "Mild Stress Detected"
                binding.tvSuggestion.text = """
                • Deep breathing: Inhale 4s, hold 4s, exhale 6s
                • Short walk or light movement
                • Drink water
                • Write one concern down
                • Listen to calming music
                
                These small steps can help reduce stress quickly!
            """.trimIndent()
            }

            AnxietyStatus.HIGH_ANXIETY_RISK -> {
                binding.tvSuggestionTitle.text = "High Anxiety Risk"
                binding.tvSuggestion.text = """
                If symptoms feel overwhelming, seek professional help.               
                Try now:
                • Breathing: Inhale 5s, hold 4s, exhale 7s
                • Cold water on face
                • Distract yourself with a simple task
                • Call someone you trus
                Long-term:
                • Therapy or counseling
                • Daily relaxation practice
            """.trimIndent()
            }

            AnxietyStatus.RELAXED -> {
                binding.tvSuggestionTitle.text = "You're Relaxed!"
                binding.tvSuggestion.text = """
                Great job 😊 maintaining a relaxed state!       
                • Regular mindfulness
                • 7–9 hours sleep
                • Balanced meals
                • Physical activity
                • Digital breaks
                
                Prevention is key to maintaining mental wellness!
            """.trimIndent()
            }

            else -> {
                binding.suggestionCard.visibility = View.GONE
            }
        }
    }



    private fun shareResultsToClipboard() {
        val result = viewModel.getCurrentResult() ?: run {
            Toast.makeText(requireContext(), "No results to share", Toast.LENGTH_SHORT).show()
            return
        }

        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val timestamp = dateFormat.format(result.timestamp)

        val statusText = when (result.anxietyStatus) {
            AnxietyStatus.RELAXED -> "😊 Relaxed"
            AnxietyStatus.MILD_STRESS -> "😐 Mild Stress"
            AnxietyStatus.HIGH_ANXIETY_RISK -> "😰 High Anxiety Risk"
            else -> "Unknown"
        }

        val shareText = """
            🌟 Anxiety Detection PPG Results 🌟
            
            📅 Measured at: $timestamp
            ❤️ Heart Rate: ${result.bpm} BPM
            📊 RMSSD: ${result.rmssdMs} ms
            📈 SDNN: ${result.sdnn} ms
            ⚖️ LF/HF Ratio: ${result.lfHfRatio}
            🎯 Status: $statusText
            📶 Signal Quality: ${(result.signalQuality * 100).toInt()}%
            
            💡 Generated by AnxietySense- Anxiety Detection App
            
            Disclaimer: This is for informational purposes only. Not a medical device.
        """.trimIndent()

        val clipboardManager = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Anxiety Detection Results", shareText)
        clipboardManager.setPrimaryClip(clip)

        Toast.makeText(requireContext(), "Results copied to clipboard!", Toast.LENGTH_SHORT).show()

        // Optional: You could also implement sharing via other apps
        /*
        val shareIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, shareText)
            type = "text/plain"
        }
        startActivity(Intent.createChooser(shareIntent, "Share Results"))
        */
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
