package com.example.anxietydetectionppg.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Size
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.AspectRatio
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.example.anxietydetectionppg.R
import com.example.anxietydetectionppg.databinding.FragmentCameraBinding
import com.example.anxietydetectionppg.signal.PPGProcessor
import com.example.anxietydetectionppg.utils.PermissionUtils
import com.example.anxietydetectionppg.viewmodel.PPGViewModel
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class CameraFragment : Fragment() {

    private var _binding: FragmentCameraBinding? = null
    private val binding get() = _binding!!

    private val viewModel: PPGViewModel by activityViewModels()

    private lateinit var cameraExecutor: ExecutorService
    private var ppgProcessor: PPGProcessor? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var currentCameraControl: androidx.camera.core.CameraControl? = null

    private val handler = Handler(Looper.getMainLooper())
    private var measurementStartTime: Long = 0

    // Python algorithm constants
    companion object {
        private const val TAG = "CameraFragment"
        private const val REQUIRED_FRAMES = 900 // 30 seconds at 30 FPS
        private const val TARGET_FPS = 30.0
        private const val MIN_FRAMES = 450 // Minimum 15 seconds
        private const val COUNTDOWN_SECONDS = 3
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCameraBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        cameraExecutor = Executors.newSingleThreadExecutor()

        setupObservers()
        setupUI()

        if (!PermissionUtils.checkCameraPermission(requireActivity())) {
            PermissionUtils.requestCameraPermission(requireActivity())
        } else {
            handler.postDelayed({
                startCamera()
            }, 500)
        }
    }

    private fun setupUI() {
        binding.btnRetry.setOnClickListener {
            resetMeasurement()
        }

        binding.btnSkipCountdown.setOnClickListener {
            skipCountdown()
        }

        binding.btnSkipCountdown.visibility = View.GONE
        binding.countdownContainer.visibility = View.GONE
    }

    private fun setupObservers() {
        viewModel.frameCount.observe(viewLifecycleOwner) { (current, total) ->
            val progress = (current.toFloat() / total * 100).toInt()
            binding.progressBar.progress = progress

            val remainingSeconds = (total - current) / 30
            binding.tvProgress.text = "Time remaining: ${remainingSeconds}s"

            if (measurementStartTime > 0) {
                val elapsedSeconds = (System.currentTimeMillis() - measurementStartTime) / 1000
                Log.d(TAG, "Python Algorithm: $current/$total frames (${elapsedSeconds}s)")
            }

            if (current >= total) {
                binding.tvStatus.text = "Processing ..."
            }
        }

        viewModel.processingState.observe(viewLifecycleOwner) { state ->
            when (state) {
                is PPGViewModel.ProcessingState.PROCESSING -> {
                    binding.tvStatus.text = "Processing ..."
                    binding.btnRetry.visibility = View.GONE
                    binding.btnSkipCountdown.visibility = View.GONE
                }
                is PPGViewModel.ProcessingState.COMPLETE -> {
                    Log.d(TAG, "Python algorithm processing complete!")

                    disableTorch()
                    cameraProvider?.unbindAll()

                    // Navigate to results
                    if (isAdded) {
                        handler.postDelayed({
                            findNavController().navigate(R.id.action_cameraFragment_to_resultFragment)
                        }, 1000)
                    }
                }
                is PPGViewModel.ProcessingState.ERROR -> {
                    binding.tvStatus.text = "Error: ${state.message}"
                    binding.tvWarning.text = state.message
                    binding.tvWarning.visibility = View.VISIBLE
                    binding.btnRetry.visibility = View.VISIBLE
                    disableTorch()
                }
                else -> {}
            }
        }
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(requireContext())

        cameraProviderFuture.addListener({
            try {
                val cameraProvider = cameraProviderFuture.get()
                this.cameraProvider = cameraProvider

                val preview = Preview.Builder()
                    .build()
                    .also {
                        it.setSurfaceProvider(binding.previewView.surfaceProvider)
                    }

                // Use the new way to set resolution - use ResolutionSelector
                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    // Use ResolutionSelector instead of setTargetAspectRatio
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .build()
                    )
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()

                // Create PPG processor with finger detection and countdown
                ppgProcessor = PPGProcessor(
                    onFrameProcessed = { brightness, current, total ->
                        // Update progress on main thread
                        viewModel.updateFrameCount(current, total)

                        if (current % 100 == 0) {
                            Log.d(TAG, "Python Algorithm: Processed $current/$total frames")
                        }
                    },
                    onAnalysisComplete = { redChannelSignal ->
                        Log.d(TAG, "Python Algorithm: Collected ${redChannelSignal.size} samples")

                        lifecycleScope.launch {
                            if (redChannelSignal.size >= MIN_FRAMES) {
                                Log.d(TAG, "Starting Python exact algorithm analysis...")
                                viewModel.processSignal(redChannelSignal, TARGET_FPS)
                            } else {
                                Log.e(TAG, "Insufficient frames: ${redChannelSignal.size}")
                                binding.tvStatus.text = "Measurement failed. Need at least 15 seconds."
                                binding.btnRetry.visibility = View.VISIBLE
                                disableTorch()
                            }
                        }
                    },
                    onFingerDetectionUpdate = { isValid, message ->
                        // Update finger detection status
                        handler.post {
                            binding.tvValidationStatus.text = message
                            binding.tvValidationStatus.setTextColor(
                                if (isValid) resources.getColor(R.color.green, null)
                                else resources.getColor(R.color.danger, null)
                            )

                            binding.tvValidationStatus.visibility = View.VISIBLE

                            if (isValid) {
                                binding.tvStatus.text = "Finger detected! Keep steady..."
                                binding.tvWarning.visibility = View.GONE
                            } else {
                                binding.tvStatus.text = "Place finger over camera"
                                binding.tvWarning.text = message
                                binding.tvWarning.visibility = View.VISIBLE
                            }
                        }
                    },
                    onCountdownUpdate = { remainingSeconds ->
                        // Update countdown
                        handler.post {
                            if (remainingSeconds > 0) {
                                showCountdown(remainingSeconds)
                            } else if (remainingSeconds == 0) {
                                hideCountdown()
                                measurementStartTime = System.currentTimeMillis()
                                binding.tvStatus.text = "✅ Measuring... Keep finger steady!"
                                binding.tvWarning.visibility = View.GONE
                                binding.tvValidationStatus.text = "✅ Measuring blood flow..."
                            }
                        }
                    }
                )

                imageAnalysis.setAnalyzer(cameraExecutor, ppgProcessor!!)

                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                try {
                    cameraProvider.unbindAll()

                    val camera = cameraProvider.bindToLifecycle(
                        viewLifecycleOwner,
                        cameraSelector,
                        preview,
                        imageAnalysis
                    )

                    // Store the camera control for torch operations
                    currentCameraControl = camera.cameraControl

                    // Enable torch for better PPG signal
                    enableTorch()

                    // Show initial instructions
                    handler.postDelayed({
                        binding.tvStatus.text = "Place finger over camera and flash"
                        binding.tvWarning.text = "Cover camera completely with fingertip and keep steady"
                        binding.tvWarning.visibility = View.VISIBLE
                        binding.tvValidationStatus.text = "Waiting for finger placement..."
                        binding.tvValidationStatus.visibility = View.VISIBLE

                        Log.d(TAG, "Camera started. Waiting for finger...")
                    }, 1000)

                } catch (exc: Exception) {
                    Log.e(TAG, "Use case binding failed", exc)
                    binding.tvStatus.text = "Camera error: ${exc.message}"
                    binding.btnRetry.visibility = View.VISIBLE
                }

            } catch (exc: Exception) {
                Log.e(TAG, "Camera initialization failed", exc)
                binding.tvStatus.text = "Failed to initialize camera"
                binding.btnRetry.visibility = View.VISIBLE
            }
        }, ContextCompat.getMainExecutor(requireContext()))
    }

    private fun showCountdown(seconds: Int) {
        binding.countdownContainer.visibility = View.VISIBLE
        binding.countdownText.text = seconds.toString()

        when (seconds) {
            3 -> {
                binding.countdownText.setTextColor(ContextCompat.getColor(requireContext(), R.color.yellow))
                binding.tvStatus.text = "Get ready..."
            }
            2 -> {
                binding.countdownText.setTextColor(ContextCompat.getColor(requireContext(), R.color.orange))
                binding.tvStatus.text = "Steady..."
            }
            1 -> {
                binding.countdownText.setTextColor(ContextCompat.getColor(requireContext(), R.color.green))
                binding.tvStatus.text = "Starting measurement..."
            }
        }

        binding.btnSkipCountdown.visibility = View.VISIBLE
    }

    private fun hideCountdown() {
        binding.countdownContainer.visibility = View.GONE
        binding.btnSkipCountdown.visibility = View.GONE
    }

    private fun skipCountdown() {
        ppgProcessor?.skipCountdown()
        hideCountdown()
        measurementStartTime = System.currentTimeMillis()
        binding.tvStatus.text = "✅ Measurement started (skipped countdown)"
        binding.tvWarning.text = "Keep finger steady!"
        binding.tvWarning.visibility = View.VISIBLE
        binding.tvValidationStatus.text = "✅ Measuring blood flow..."
        Log.d(TAG, "Countdown skipped by user")
    }

    private fun enableTorch() {
        try {
            currentCameraControl?.enableTorch(true)
            Log.d(TAG, "Torch enabled via CameraX")
            binding.tvStatus.text = "Torch ON"
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enable torch via CameraX: ${e.message}")
            binding.tvWarning.text = "Please turn on flashlight manually for better results"
            binding.tvWarning.visibility = View.VISIBLE
        }
    }

    private fun disableTorch() {
        try {
            currentCameraControl?.enableTorch(false)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to disable torch via CameraX: ${e.message}")
        } finally {
            currentCameraControl = null
        }

        Log.d(TAG, "Torch disabled")
    }

    private fun resetMeasurement() {
        ppgProcessor?.reset()
        viewModel.reset()
        measurementStartTime = 0
        binding.btnRetry.visibility = View.GONE
        binding.btnSkipCountdown.visibility = View.GONE
        binding.tvWarning.visibility = View.GONE
        binding.tvValidationStatus.visibility = View.GONE
        binding.countdownContainer.visibility = View.GONE
        binding.tvStatus.text = "Ready for Python algorithm measurement"
        binding.progressBar.progress = 0
        binding.tvProgress.text = "30s"

        cameraProvider?.unbindAll()
        startCamera()
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == PermissionUtils.CAMERA_PERMISSION_REQUEST_CODE) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                handler.postDelayed({
                    startCamera()
                }, 500)
            } else {
                binding.tvStatus.text = "Camera permission required for Python algorithm"
                binding.btnRetry.visibility = View.VISIBLE
            }
        }
    }

    override fun onPause() {
        super.onPause()
        disableTorch()
    }

    override fun onDestroy() {
        super.onDestroy()
        disableTorch()
        cameraExecutor.shutdown()
        handler.removeCallbacksAndMessages(null)
        _binding = null
    }
}