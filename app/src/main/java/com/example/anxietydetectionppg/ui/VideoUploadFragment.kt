package com.example.anxietydetectionppg.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import com.example.anxietydetectionppg.R
import com.example.anxietydetectionppg.databinding.FragmentVideoUploadBinding
import com.example.anxietydetectionppg.signal.OptimizedVideoFrameExtractor
import com.example.anxietydetectionppg.viewmodel.PPGViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VideoUploadFragment : Fragment() {

    private var _binding: FragmentVideoUploadBinding? = null
    private val binding get() = _binding!!
    private val viewModel: PPGViewModel by activityViewModels()

    private var selectedVideoUri: Uri? = null
    private lateinit var videoExtractor: OptimizedVideoFrameExtractor
    private var processingStartTime = 0L

    // Permission request launcher
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            selectVideoFromGallery()
        } else {
            binding.tvStatus.text = "Permission denied. Cannot select video."
            binding.tvStatus.setTextColor(resources.getColor(R.color.danger))
        }
    }

    // Video picker launcher
    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                handleVideoSelection(uri)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentVideoUploadBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Initialize OPTIMIZED video extractor
        videoExtractor = OptimizedVideoFrameExtractor(requireContext())

        setupObservers()

        binding.btnSelectVideo.setOnClickListener {
            checkStoragePermission()
        }

        binding.btnProcess.setOnClickListener {
            selectedVideoUri?.let { uri ->
                processVideoFast(uri)
            } ?: run {
                binding.tvStatus.text = "Please select a video first"
                binding.tvStatus.setTextColor(resources.getColor(R.color.warning))
            }
        }

        binding.btnBack.setOnClickListener {
            findNavController().popBackStack()
        }
    }

    private fun setupObservers() {
        viewModel.processingState.observe(viewLifecycleOwner) { state ->
            when (state) {
                is PPGViewModel.ProcessingState.PROCESSING -> {
                    binding.progressBar.visibility = View.VISIBLE
                    binding.tvStatus.text = "FAST Processing video..."
                    binding.tvProcessingDetails.text = "This should take little time"
                    binding.btnProcess.isEnabled = false
                    binding.btnSelectVideo.isEnabled = false
                    binding.tvProcessingDetails.visibility = View.VISIBLE
                    processingStartTime = System.currentTimeMillis()
                }
                is PPGViewModel.ProcessingState.COMPLETE -> {
                    val processingTime = System.currentTimeMillis() - processingStartTime
                    binding.progressBar.visibility = View.GONE
                    binding.tvStatus.text = "✓ Processing complete in ${processingTime/1000}s!"
                    binding.tvProcessingDetails.text = "Navigating to results..."
                    binding.tvProcessingDetails.visibility = View.VISIBLE

                    // Navigate to results quickly
                    CoroutineScope(Dispatchers.Main).launch {
                        kotlinx.coroutines.delay(500)
                        if (isAdded) {
                            findNavController().navigate(R.id.action_videoUploadFragment_to_resultFragment)
                        }
                    }
                }
                is PPGViewModel.ProcessingState.ERROR -> {
                    val processingTime = System.currentTimeMillis() - processingStartTime
                    binding.progressBar.visibility = View.GONE
                    binding.tvStatus.text = "Error: ${state.message}"
                    binding.tvStatus.setTextColor(resources.getColor(R.color.danger))
                    binding.tvProcessingDetails.text = "Processing time: ${processingTime/1000}s"
                    binding.btnProcess.isEnabled = true
                    binding.btnSelectVideo.isEnabled = true
                }
                else -> {
                    binding.progressBar.visibility = View.GONE
                }
            }
        }
    }

    private fun checkStoragePermission() {
        val permission = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

        if (ContextCompat.checkSelfPermission(requireContext(), permission) == PackageManager.PERMISSION_GRANTED) {
            selectVideoFromGallery()
        } else {
            requestPermissionLauncher.launch(permission)
        }
    }

    private fun selectVideoFromGallery() {
        val intent = Intent(Intent.ACTION_PICK, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        intent.type = "video/*"
        intent.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/mp4", "video/avi", "video/mov", "video/mkv"))
        pickVideoLauncher.launch(intent)
    }

    private fun handleVideoSelection(uri: Uri) {
        selectedVideoUri = uri
        val fileName = getFileName(uri)
        binding.tvVideoInfo.text = "Selected: $fileName"

        // Check if video can be processed quickly
        val canProcessFast = videoExtractor.canProcessVideo(uri)


        binding.tvVideoDetails.text = if (canProcessFast) {
            """
            ✓ Video ready for FAST processing
            ✓ Fast and lightweight processing  
            ✓ Optimized for speed
            
            Privacy note:
            • Processing is performed on-device
            • No video data is stored
            """.trimIndent()
        } else {
            """
            ⚠ Video may take longer to process
            • Keep videos under 2 minutes
            • 10-120 seconds recommended
            • MP4 format works fastest
            """.trimIndent()
        }

        binding.btnProcess.isEnabled = true
        binding.tvStatus.text = if (canProcessFast) "Ready for FAST processing" else "Ready to process"
        binding.tvStatus.setTextColor(resources.getColor(R.color.text_primary))
    }

    // Update the processVideoFast method:
    private fun processVideoFast(uri: Uri) {
        Log.d("VideoUploadFragment", "Starting Python algorithm video processing...")

        binding.btnProcess.isEnabled = false
        binding.btnSelectVideo.isEnabled = false
        binding.progressBar.visibility = View.VISIBLE
        binding.tvProcessingDetails.text = "Processing with Python algorithm..."
        binding.tvProcessingDetails.visibility = View.VISIBLE
        processingStartTime = System.currentTimeMillis()

        // Use Python algorithm for video processing
        viewModel.processVideoPython(uri, requireContext())
    }

    private fun getFileName(uri: Uri): String {
        return try {
            var result: String? = null
            if (uri.scheme == "content") {
                requireContext().contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val displayNameIndex = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                        if (displayNameIndex != -1) {
                            result = cursor.getString(displayNameIndex)
                        }
                    }
                }
            }

            result ?: uri.lastPathSegment ?: "video_file"
        } catch (e: Exception) {
            "video_file"
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}