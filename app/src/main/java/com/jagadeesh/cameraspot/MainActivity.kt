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
import android.os.Handler
import android.os.Looper
import android.graphics.Canvas
import android.graphics.Paint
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
import androidx.core.view.WindowCompat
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
    private var proMode = false
    private var gridEnabled = false
    private var timerSeconds = 0
    private var exposureIndex = 0
    private lateinit var gridOverlay: View
    private val mainHandler = Handler(Looper.getMainLooper())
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
        // Keep Android's status and navigation bars owned by the system.
        // App content is laid out in the safe area instead of drawing under them.
        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val cameraLayer = FrameLayout(this)
        preview = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        cameraLayer.addView(preview, FrameLayout.LayoutParams(-1, -1))
        gridOverlay = object : View(this) {
            private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(145, 255, 255, 255)
                strokeWidth = dp(1).toFloat()
            }
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                if (!gridEnabled) return
                val thirdW = width / 3f
                val thirdH = height / 3f
                for (i in 1..2) {
                    canvas.drawLine(thirdW * i, 0f, thirdW * i, height.toFloat(), linePaint)
                    canvas.drawLine(0f, thirdH * i, width.toFloat(), thirdH * i, linePaint)
                }
            }
        }.apply { isClickable = false }
        cameraLayer.addView(gridOverlay, FrameLayout.LayoutParams(-1, -1))
        root.addView(cameraLayer, FrameLayout.LayoutParams(-1, -1))

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        brand.addView(TextView(this).apply {
            text = "CAMERA SPOT"
            textSize = 17f
            setTextColor(Color.WHITE)
            letterSpacing = 0.12f
            setShadowLayer(5f, 0f, 1f, Color.BLACK)
        })
        brand.addView(TextView(this).apply {
            text = "NXT  •  jaggu_11"
            textSize = 10f
            setTextColor(Color.LTGRAY)
            letterSpacing = 0.10f
        })
        topBar.addView(brand, LinearLayout.LayoutParams(0, dp(48), 1f))
        topBar.addView(glassControl("⚡") { toggleFlash() })
        topBar.addView(glassControl("↻") { switchCamera() })
        root.addView(topBar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        val zoomRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = roundedBackground(Color.argb(150, 15, 15, 18), dp(28))
        }
        val maxZoom = if (::controller.isInitialized)
            (controller.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f) else 4f
        listOf(1f, 2f, 4f).filter { it <= maxZoom + 0.01f }.forEach { ratio ->
            zoomRow.addView(glassControl(if (ratio == 1f) "1×" else ratio.toInt().toString() + "×") {
                setZoomRatio(ratio)
            }, LinearLayout.LayoutParams(dp(54), dp(38)))
        }
        val zoomParams = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        zoomParams.bottomMargin = dp(222)
        root.addView(zoomRow, zoomParams)

        val bottomPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(15), dp(16), dp(24))
            background = roundedBackground(Color.argb(218, 12, 13, 17), dp(28))
        }
        val modeRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12))
        }
        modeLabel = TextView(this).apply {
            text = "PHOTO"
            textSize = 11f
            letterSpacing = 0.18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(8), dp(18), dp(8))
            background = roundedBackground(Color.argb(65, 255, 255, 255), dp(24))
        }
        modeRow.addView(modeLabel)
        modeRow.addView(glassControl("VIDEO") { setMode(true) })
        modeRow.addView(glassControl("PRO") { setProMode() })
        bottomPanel.addView(modeRow)

        val toolsRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12))
        }
        toolsRow.addView(glassControl("TIMER OFF") { cycleTimer() })
        toolsRow.addView(glassControl("GRID OFF") { toggleGrid() })
        toolsRow.addView(glassControl("EV −") { adjustExposure(-1) })
        toolsRow.addView(glassControl("EV +") { adjustExposure(1) })
        bottomPanel.addView(toolsRow)

        val captureRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            orientation = LinearLayout.HORIZONTAL
        }
        val gallery = glassControl("▣") { openGallery() }
        val scan = glassControl("▤") { startDocumentScanner() }
        captureRow.addView(gallery, LinearLayout.LayoutParams(dp(58), dp(54)))
        shutter = Button(this).apply {
            text = "●"
            textSize = 29f
            setTextColor(Color.WHITE)
            isAllCaps = false
            stateListAnimator = null
            background = roundedBackground(Color.rgb(238, 54, 77), dp(50), Color.WHITE, dp(3))
            contentDescription = "Capture photo"
            setOnClickListener { if (videoMode) toggleRecording() else capturePhoto() }
        }
        val shutterParams = LinearLayout.LayoutParams(dp(76), dp(76))
        shutterParams.setMargins(dp(28), 0, dp(28), 0)
        captureRow.addView(shutter, shutterParams)
        captureRow.addView(scan, LinearLayout.LayoutParams(dp(58), dp(54)))
        bottomPanel.addView(captureRow)
        root.addView(bottomPanel, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        setContentView(root)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun roundedBackground(
        color: Int,
        radius: Int,
        strokeColor: Int? = null,
        strokeWidth: Int = 1
    ): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
            if (strokeColor != null) setStroke(dp(strokeWidth), strokeColor)
        }

    private fun glassControl(label: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            isClickable = true
            isFocusable = true
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = roundedBackground(Color.argb(155, 32, 34, 40), dp(24), Color.argb(75, 255, 255, 255))
            setOnClickListener { action() }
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
        if (timerSeconds > 0) {
            val delay = timerSeconds
            toast("Photo in ${delay} seconds")
            mainHandler.postDelayed({ capturePhotoNow() }, delay * 1000L)
            return
        }
        capturePhotoNow()
    }

    private fun capturePhotoNow() {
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
        val audio = androidx.camera.view.video.AudioConfig.create(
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
        proMode = false
        modeLabel.text = if (video) "VIDEO" else "PHOTO"
        shutter.contentDescription = if (video) "Start video recording" else "Capture photo"
        shutter.text = "●"
    }

    private fun setProMode() {
        if (recording) return
        videoMode = false
        proMode = true
        modeLabel.text = "PRO"
        shutter.contentDescription = "Capture photo in Pro mode"
        shutter.text = "●"
        toast("Pro controls: exposure compensation")
    }

    private fun cycleTimer() {
        timerSeconds = when (timerSeconds) { 0 -> 3; 3 -> 10; else -> 0 }
        toast(if (timerSeconds == 0) "Timer off" else "${timerSeconds} second timer")
    }

    private fun toggleGrid() {
        gridEnabled = !gridEnabled
        if (::gridOverlay.isInitialized) gridOverlay.invalidate()
        toast(if (gridEnabled) "Grid on" else "Grid off")
    }

    private fun adjustExposure(direction: Int) {
        if (!::controller.isInitialized) {
            toast("Camera is starting")
            return
        }
        val info = controller.cameraInfo ?: return
        val state = info.exposureState
        val range = state.exposureCompensationRange
        val next = (exposureIndex + direction).coerceIn(range.lower, range.upper)
        exposureIndex = next
        controller.cameraControl?.setExposureCompensationIndex(next)
        val ev = next * state.exposureCompensationStep.toFloat()
        toast("Exposure ${if (ev >= 0) "+" else ""}${"%.1f".format(Locale.US, ev)} EV")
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

    private fun setZoomRatio(ratio: Float) {
        if (!::controller.isInitialized) return
        val state = controller.cameraInfo?.zoomState?.value ?: return
        val safeRatio = ratio.coerceIn(state.minZoomRatio, state.maxZoomRatio)
        controller.setZoomRatio(safeRatio)
    }

    private fun startDocumentScanner() {
        val options = GmsDocumentScannerOptions.Builder()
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
