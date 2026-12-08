package com.jagadeesh.cameraspot

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var controller: LifecycleCameraController
    private lateinit var preview: PreviewView
    private lateinit var shutter: Button
    private lateinit var modeLabel: TextView
    private var videoMode = false
    private var recording = false
    private var flashOn = false
    private var recordingHandle: androidx.camera.video.Recording? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.CAMERA] == true) startCamera()
        else toast("Camera permission is required")
    }

    private val scannerLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scan = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pdf = scan?.pdf
            if (pdf != null) toast("PDF scanned: ${pdf.pageCount} page(s)")
            else toast("Scan completed")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildCameraUi()
        requestCameraPermissions()
    }

    private fun buildCameraUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(18, 12, 18, 12)
            setBackgroundColor(Color.rgb(12, 12, 14))
        }
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brand.addView(TextView(this).apply {
            text = "CAMERA SPOT NXT"
            textSize = 17f
            setTextColor(Color.WHITE)
            letterSpacing = 0.08f
        })
        brand.addView(TextView(this).apply {
            text = "jaggu_11"
            textSize = 11f
            setTextColor(Color.LTGRAY)
            letterSpacing = 0.16f
        })
        header.addView(brand, LinearLayout.LayoutParams(0, 52, 1f))
        header.addView(actionButton("⚡") { toggleFlash() })
        header.addView(actionButton("↻") { switchCamera() })
        root.addView(header)

        val cameraFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        preview = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        cameraFrame.addView(preview, FrameLayout.LayoutParams(-1, -1))
        val zoomRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(8, 8, 8, 8)
        }
        listOf("1×", "2×", "4×").forEachIndexed { index, label ->
            zoomRow.addView(actionButton(label) { setZoom(index) })
        }
        cameraFrame.addView(zoomRow, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        root.addView(cameraFrame, LinearLayout.LayoutParams(-1, 0, 1f))

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(14, 14, 14, 22)
            setBackgroundColor(Color.rgb(12, 12, 14))
        }
        modeLabel = TextView(this).apply {
            text = "PHOTO"
            textSize = 13f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 12)
        }
        controls.addView(modeLabel)
        val modeRow = LinearLayout(this).apply { gravity = Gravity.CENTER }
        modeRow.addView(actionButton("PHOTO") { setMode(false) })
        modeRow.addView(actionButton("VIDEO") { setMode(true) })
        controls.addView(modeRow)
        shutter = Button(this).apply {
            text = "●"
            textSize = 28f
            setTextColor(Color.WHITE)
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(225, 45, 65)))
            contentDescription = "Capture photo"
            setOnClickListener { if (videoMode) toggleRecording() else capturePhoto() }
        }
        val shutterRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, 10, 0, 4)
        }
        shutterRow.addView(actionButton("▣ Gallery") { openGallery() })
        shutterRow.addView(shutter, LinearLayout.LayoutParams(84, 68))
        shutterRow.addView(actionButton("▤ Scan") { startDocumentScanner() })
        controls.addView(shutterRow)
        root.addView(controls)
        setContentView(root)
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 12f
        isAllCaps = false
        setTextColor(Color.WHITE)
        setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(42, 42, 48)))
        setOnClickListener { action() }
    }

    private fun requestCameraPermissions() {
        val needed = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT <= 32 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            needed.add(Manifest.permission.RECORD_AUDIO)
        if (needed.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }) startCamera()
        else permissionLauncher.launch(needed.toTypedArray())
    }

    private fun startCamera() {
        controller = LifecycleCameraController(this)
        controller.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        controller.setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.VIDEO_CAPTURE)
        controller.imageCaptureMode = androidx.camera.core.ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
        preview.controller = controller
        controller.bindToLifecycle(this)
    }

    private fun capturePhoto() {
        if (!::controller.isInitialized) return
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "CameraSpot_$stamp.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/CameraSpot")
        }
        val options = androidx.camera.core.ImageCapture.OutputFileOptions.Builder(
            contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ).build()
        controller.takePicture(options, ContextCompat.getMainExecutor(this),
            object : androidx.camera.core.ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: androidx.camera.core.ImageCapture.OutputFileResults) {
                    toast("Photo saved")
                }
                override fun onError(error: androidx.camera.core.ImageCaptureException) {
                    toast("Photo failed: ${error.message}")
                }
            })
    }

    private fun toggleRecording() {
        if (!::controller.isInitialized) return
        if (recording) {
            recordingHandle?.stop()
            recordingHandle = null
            recording = false
            shutter.text = "●"
            modeLabel.text = "VIDEO"
            return
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "CameraSpot_$stamp.mp4")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/CameraSpot")
        }
        val output = androidx.camera.video.MediaStoreOutputOptions.Builder(
            contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).build()
        val audio = androidx.camera.video.AudioConfig.create(
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
        recordingHandle = controller.startRecording(output, audio, ContextCompat.getMainExecutor(this)) { event ->
            if (event is androidx.camera.video.VideoRecordEvent.Finalize) {
                recording = false
                shutter.text = "●"
                modeLabel.text = "VIDEO"
                if (!event.hasError()) toast("Video saved")
                else toast("Video recording failed")
            }
        }
        recording = true
        shutter.text = "■"
        modeLabel.text = "RECORDING"
    }

    private fun setMode(video: Boolean) {
        if (recording) return
        videoMode = video
        modeLabel.text = if (video) "VIDEO" else "PHOTO"
        shutter.contentDescription = if (video) "Start video recording" else "Capture photo"
        shutter.text = "●"
    }

    private fun toggleFlash() {
        if (!::controller.isInitialized) return
        flashOn = !flashOn
        controller.enableTorch(flashOn)
        toast(if (flashOn) "Flash on" else "Flash off")
    }

    private fun switchCamera() {
        if (!::controller.isInitialized) return
        controller.cameraSelector = if (controller.cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA)
            CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
    }

    private fun setZoom(index: Int) {
        if (!::controller.isInitialized) return
        val ratio = listOf(1f, 2f, 4f)[index]
        controller.setZoomRatio(ratio)
    }

    private fun startDocumentScanner() {
        val options = GmsDocumentScannerOptions.Builder()
            .setCaptureMode(GmsDocumentScannerOptions.CAPTURE_MODE_MANUAL)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .setGalleryImportAllowed(true)
            .setPageLimit(50)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF, GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(this)
            .addOnSuccessListener { sender ->
                scannerLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }
            .addOnFailureListener { error -> toast("Scanner unavailable: ${error.localizedMessage}") }
    }

    private fun openGallery() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { startActivity(intent) }
        catch (_: Exception) {
            startActivity(Intent(Intent.ACTION_GET_CONTENT).apply { type = "*/*" })
        }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        if (recording) recordingHandle?.stop()
        super.onDestroy()
    }
}
