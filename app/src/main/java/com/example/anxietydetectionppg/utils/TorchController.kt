package com.example.anxietydetectionppg.utils

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.util.Log

/**
 * Controls camera torch/flashlight with proper error handling
 */
class TorchController(private val context: Context) {

    companion object {
        private const val TAG = "TorchController"
    }

    private var torchEnabled = false

    fun enableTorch() {
        try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = getRearCameraId(cameraManager)

            if (cameraId.isNotEmpty()) {
                cameraManager.setTorchMode(cameraId, true)
                torchEnabled = true
                Log.d(TAG, "Torch enabled for camera: $cameraId")
            } else {
                Log.e(TAG, "No rear camera found")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enable torch: ${e.message}")
            e.printStackTrace()
        }
    }

    fun disableTorch() {
        try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = getRearCameraId(cameraManager)

            if (cameraId.isNotEmpty()) {
                cameraManager.setTorchMode(cameraId, false)
                torchEnabled = false
                Log.d(TAG, "Torch disabled for camera: $cameraId")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to disable torch: ${e.message}")
        }
    }

    fun isTorchEnabled(): Boolean = torchEnabled

    private fun getRearCameraId(cameraManager: CameraManager): String {
        return try {
            cameraManager.cameraIdList.firstOrNull { id ->
                val characteristics = cameraManager.getCameraCharacteristics(id)
                val lensFacing = characteristics.get(CameraCharacteristics.LENS_FACING)
                lensFacing == CameraCharacteristics.LENS_FACING_BACK
            } ?: cameraManager.cameraIdList.firstOrNull() ?: ""
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get camera ID: ${e.message}")
            ""
        }
    }
}