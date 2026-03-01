package com.example.anxietydetectionppg.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.example.anxietydetectionppg.R
import com.example.anxietydetectionppg.databinding.FragmentInstructionsBinding

class InstructionsFragment : Fragment() {

    private var _binding: FragmentInstructionsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentInstructionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnStart.setOnClickListener {
            // Live camera measurement
            findNavController().navigate(R.id.action_instructionsFragment_to_cameraFragment)
        }

        // ADD THIS: Button for video upload
        binding.btnVideoUpload.setOnClickListener {
            // Navigate to video upload fragment
            findNavController().navigate(R.id.action_instructionsFragment_to_videoUploadFragment)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}