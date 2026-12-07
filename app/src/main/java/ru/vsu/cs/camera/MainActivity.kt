package ru.vsu.cs.camera

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.vsu.cs.camera.databinding.ActivityMainBinding
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var binding: ActivityMainBinding
    private var imageCapture: ImageCapture? = null
    private var lastPhoto: Uri? = null

    private val requestCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCamera() else showPermissionButton()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.capture.setOnClickListener {
            if (hasCameraPermission()) takePhoto() else requestCamera.launch(Manifest.permission.CAMERA)
        }
        savedInstanceState?.getString("lastPhoto")?.let { showPhoto(Uri.parse(it)) }
        if (hasCameraPermission()) {
            startCamera()
        } else {
            showPermissionButton()
            if (savedInstanceState == null) requestCamera.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        lastPhoto?.let { outState.putString("lastPhoto", it.toString()) }
        super.onSaveInstanceState(outState)
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun showPermissionButton() {
        binding.capture.setText(R.string.allow_camera)
        binding.capture.isEnabled = true
        binding.status.setText(R.string.camera_permission_needed)
    }

    private fun startCamera() {
        binding.capture.setText(R.string.take_photo)
        binding.capture.isEnabled = false
        binding.status.setText(R.string.starting_camera)
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            if (isDestroyed) return@addListener
            try {
                val provider = providerFuture.get()
                val selector = if (provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                    CameraSelector.DEFAULT_BACK_CAMERA
                } else {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                }
                val preview = Preview.Builder().build()
                preview.setSurfaceProvider(binding.preview.surfaceProvider)
                val capture = ImageCapture.Builder().build()
                provider.bindToLifecycle(this, selector, preview, capture)
                imageCapture = capture
                binding.capture.isEnabled = true
                binding.status.setText(if (lastPhoto == null) R.string.camera_ready else R.string.photo_saved)
            } catch (error: Exception) {
                Log.e("Camera", "Camera initialization failed", error)
                binding.status.setText(R.string.camera_error)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun takePhoto() {
        val capture = imageCapture ?: return
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "IMG_$timestamp.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/SimpleCamera")
        }
        val outputOptions = ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values,
        ).build()

        capture.targetRotation = binding.preview.display?.rotation ?: Surface.ROTATION_0
        binding.capture.isEnabled = false
        binding.status.setText(R.string.taking_photo)
        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    if (isDestroyed) return
                    binding.capture.isEnabled = true
                    binding.status.setText(R.string.photo_saved)
                    output.savedUri?.let(::showPhoto)
                }

                override fun onError(exception: ImageCaptureException) {
                    Log.e("Camera", "Photo capture failed", exception)
                    if (isDestroyed) return
                    binding.capture.isEnabled = true
                    binding.status.setText(R.string.capture_error)
                }
            },
        )
    }

    private fun showPhoto(uri: Uri) {
        lastPhoto = uri
        lifecycleScope.launch {
            val image = withContext(Dispatchers.IO) {
                try {
                    contentResolver.loadThumbnail(uri, Size(320, 320), null)
                } catch (_: IOException) {
                    null
                } catch (_: SecurityException) {
                    null
                }
            }
            if (lastPhoto == uri && image != null) {
                binding.lastPhoto.setImageBitmap(image)
                binding.lastPhoto.visibility = android.view.View.VISIBLE
            }
        }
    }
}
