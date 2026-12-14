package com.jagadeesh.cameraspot

import android.Manifest
import android.annotation.SuppressLint
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.app.Activity
import android.app.AlertDialog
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
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.SeekBar
import android.widget.ImageView
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.CameraSelector
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.activity.ComponentActivity
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@ExperimentalGetImage
@ExperimentalCamera2Interop
class MainActivity : ComponentActivity() {
    private lateinit var controller: LifecycleCameraController
    private lateinit var preview: PreviewView
    private lateinit var shutter: Button
    private lateinit var modeLabel: TextView
    private lateinit var photoModeButton: TextView
    private lateinit var videoModeButton: TextView
    private lateinit var proModeButton: TextView
    private lateinit var photoProfileButton: TextView
    private var detailPhotoProfile = true
    private var smartHdrEnabled = false
    private var nightModeEnabled = false
    private lateinit var hdrButton: TextView
    private lateinit var nightButton: TextView
    private var videoMode = false
    private var recording = false
    private var flashOn = false
    private var proMode = false
    private var manualIso = 0
    private var manualExposureNs = 0L
    private var manualFocusDistance = 0f
    private var gridEnabled = false
    private var timerSeconds = 0
    private var exposureIndex = 0
    private var flashModeIndex = 0
    private val flashModes = listOf("Auto", "On", "Off", "Torch")
    private var aspectIndex = 0
    private val aspectModes = listOf("4:3", "16:9", "1:1")
    private var recordingStartedAt = 0L
    private var recordingTicker: Runnable? = null
    private var recentUri: Uri? = null
    private var recentMime = "image/*"
    private var barcodeAnalyzer: BarcodeAnalyzer? = null
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private lateinit var barcodePill: TextView
    private lateinit var recordingPill: TextView
    private lateinit var focusRing: FocusRingView
    private lateinit var thumbnail: ImageView
    private lateinit var gridOverlay: View
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recordingHandle: androidx.camera.video.Recording? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera()
        else showPermissionRecovery(
            "Camera access is needed for the live preview and photo capture. You can retry or enable it in Settings."
        )
    }

    private val legacyStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) toast("Legacy storage permission denied. Saving may fail on Android 9 and older.")
    }

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) beginVideoRecording(withAudio = true)
        else AlertDialog.Builder(this)
            .setTitle("Microphone permission denied")
            .setMessage("Video can still be recorded without sound.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Record silently") { _, _ -> beginVideoRecording(withAudio = false) }
            .show()
    }

    private val scannerLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scan = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pdf = scan?.pdf
            if (pdf != null) saveScannedPdf(pdf.uri, pdf.pageCount)
            else toast("Scan finished, but no PDF was returned")
        } else {
            toast("Document scan cancelled")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildCameraUi()
        requestCameraPermissions()
    }

    private fun buildCameraUi() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val cameraLayer = FrameLayout(this)
        preview = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        }
        cameraLayer.addView(preview, FrameLayout.LayoutParams(-1, -1))
        gridOverlay = object : View(this) {
            private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(125,255,255,255); strokeWidth = dp(1).toFloat() }
            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                if (!gridEnabled) return
                val x = width / 3f; val y = height / 3f
                for (i in 1..2) { canvas.drawLine(x*i,0f,x*i,height.toFloat(),linePaint); canvas.drawLine(0f,y*i,width.toFloat(),y*i,linePaint) }
            }
        }
        cameraLayer.addView(gridOverlay, FrameLayout.LayoutParams(-1,-1))
        focusRing = FocusRingView(this)
        cameraLayer.addView(focusRing, FrameLayout.LayoutParams(-1,-1))
        preview.setOnTouchListener { _, event -> if (event.action == MotionEvent.ACTION_UP) focusAt(event.x,event.y); true }
        root.addView(cameraLayer, FrameLayout.LayoutParams(-1,-1))

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14),dp(7),dp(8),dp(7))
            background = glassSurface(dp(28), 82)
            elevation = dp(12).toFloat()
        }
        topBar.addView(TextView(this).apply {
            text = "CAMERA SPOT"; textSize = 11f; letterSpacing = .18f
            setTextColor(Color.WHITE); gravity = Gravity.CENTER_VERTICAL
            setShadowLayer(5f,0f,1f,Color.BLACK)
        }, LinearLayout.LayoutParams(0,dp(44),1f))
        listOf(
            glassControl("⚡") { cycleFlashMode() },
            glassControl("▦") { toggleGrid() },
            glassControl("↻") { switchCamera() }
        ).forEachIndexed { index, view ->
            val lp = LinearLayout.LayoutParams(dp(42),dp(42))
            if(index>0) lp.marginStart = dp(7)
            topBar.addView(view,lp)
        }
        root.addView(topBar,FrameLayout.LayoutParams(-1,-2,Gravity.TOP).apply {
            setMargins(dp(14),dp(8),dp(14),0)
        })

        val utilityRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8),dp(7),dp(8),dp(7))
            background = glassSurface(dp(25), 70)
            elevation = dp(10).toFloat()
        }
        hdrButton = glassControl("HDR Auto") { toggleSmartHdr() }
        nightButton = glassControl("Night Off") { toggleNightMode() }
        photoProfileButton = glassControl("Detail") { cyclePhotoProfile() }
        listOf(hdrButton,nightButton,glassControl("Timer") { cycleTimer() },photoProfileButton).forEachIndexed { index, view ->
            val lp=LinearLayout.LayoutParams(0,dp(40),1f)
            if(index>0) lp.marginStart=dp(6)
            utilityRow.addView(view,lp)
        }
        root.addView(utilityRow,FrameLayout.LayoutParams(-1,-2,Gravity.TOP).apply {
            setMargins(dp(14),dp(66),dp(14),0)
        })

        recordingPill = TextView(this).apply {
            text="● 00:00";textSize=12f;setTextColor(Color.WHITE);gravity=Gravity.CENTER
            setPadding(dp(15),dp(9),dp(15),dp(9))
            background=glassSurface(dp(24),180)
            visibility=View.GONE
        }
        root.addView(recordingPill,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin=dp(124) })

        val zoomRow=LinearLayout(this).apply {
            gravity=Gravity.CENTER;setPadding(dp(8),dp(7),dp(8),dp(7))
            background=glassSurface(dp(30),105);elevation=dp(12).toFloat()
        }
        listOf(1f,1.5f,2f,3f).forEachIndexed { index,ratio ->
            val chip=glassControl(if(ratio%1f==0f) "${ratio.toInt()}×" else "${ratio}×") { setZoomRatio(ratio) }
            val lp=LinearLayout.LayoutParams(dp(48),dp(40))
            if(index>0)lp.marginStart=dp(5)
            zoomRow.addView(chip,lp)
        }
        root.addView(zoomRow,FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin=dp(280) })

        val bottomPanel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER
            setPadding(dp(16),dp(15),dp(16),dp(17))
            background=glassSurface(dp(34),155)
            elevation=dp(20).toFloat()
        }
        val modeRow=LinearLayout(this).apply { gravity=Gravity.CENTER;setPadding(0,0,0,dp(14)) }
        photoModeButton=modeControl("PHOTO",true) { setMode(false) }
        videoModeButton=modeControl("VIDEO",false) { setMode(true) }
        proModeButton=modeControl("PRO",false) { setProMode() }
        val modes=listOf(photoModeButton,videoModeButton,proModeButton,modeControl("SCAN",false) { startDocumentScanner() })
        modes.forEachIndexed { index,view ->
            val lp=LinearLayout.LayoutParams(0,dp(42),1f)
            if(index>0)lp.marginStart=dp(5)
            modeRow.addView(view,lp)
        }
        bottomPanel.addView(modeRow)

        val exposureRow=LinearLayout(this).apply { gravity=Gravity.CENTER;setPadding(dp(4),0,dp(4),dp(13)) }
        exposureRow.addView(TextView(this).apply {
            text="−";textSize=19f;setTextColor(Color.WHITE);gravity=Gravity.CENTER
            setOnClickListener { adjustExposure(-1) }
        },LinearLayout.LayoutParams(dp(32),dp(34)))
        val exposure=SeekBar(this).apply {
            max=24;progress=12;contentDescription="Exposure compensation"
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar:SeekBar?,progress:Int,fromUser:Boolean){if(fromUser)setExposureFromSlider(progress)}
                override fun onStartTrackingTouch(seekBar:SeekBar?){}
                override fun onStopTrackingTouch(seekBar:SeekBar?){}
            })
        }
        exposureRow.addView(exposure,LinearLayout.LayoutParams(0,dp(34),1f))
        exposureRow.addView(TextView(this).apply {
            text="+";textSize=19f;setTextColor(Color.WHITE);gravity=Gravity.CENTER
            setOnClickListener { adjustExposure(1) }
        },LinearLayout.LayoutParams(dp(32),dp(34)))
        bottomPanel.addView(exposureRow)

        val captureRow=LinearLayout(this).apply { gravity=Gravity.CENTER;orientation=LinearLayout.HORIZONTAL }
        thumbnail=ImageView(this).apply {
            scaleType=ImageView.ScaleType.CENTER_CROP
            setBackground(glassSurface(dp(15),115));contentDescription="Recent capture"
            setOnClickListener { openRecentCapture() }
        }
        captureRow.addView(thumbnail,LinearLayout.LayoutParams(dp(52),dp(52)))
        shutter=Button(this).apply {
            text="";textSize=24f;isAllCaps=false;stateListAnimator=null;setTextColor(Color.BLACK)
            background=android.graphics.drawable.GradientDrawable().apply {
                shape=android.graphics.drawable.GradientDrawable.OVAL;setColor(Color.WHITE)
                setStroke(dp(5),Color.argb(95,255,255,255))
            }
            elevation=dp(8).toFloat();contentDescription="Capture photo"
            setOnClickListener {
                shutter.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                if(videoMode)toggleRecording() else capturePhoto()
            }
        }
        captureRow.addView(shutter,LinearLayout.LayoutParams(dp(76),dp(76)).apply { setMargins(dp(34),0,dp(34),0) })
        captureRow.addView(glassControl("▣") { openGallery() },LinearLayout.LayoutParams(dp(52),dp(52)))
        bottomPanel.addView(captureRow)
        root.addView(bottomPanel,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM).apply {
            setMargins(dp(14),0,dp(14),dp(10))
        })

        barcodePill=glassControl("QR detected") {}
        barcodePill.visibility=View.GONE
        root.addView(barcodePill,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM).apply {
            setMargins(dp(14),0,dp(14),dp(250))
        })

        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _,insets ->
            val bars=insets.getInsets(WindowInsetsCompat.Type.systemBars())
            (topBar.layoutParams as FrameLayout.LayoutParams).apply { topMargin=bars.top+dp(8) }.also { topBar.layoutParams=it }
            (utilityRow.layoutParams as FrameLayout.LayoutParams).apply { topMargin=bars.top+dp(66) }.also { utilityRow.layoutParams=it }
            (bottomPanel.layoutParams as FrameLayout.LayoutParams).apply { bottomMargin=bars.bottom+dp(10) }.also { bottomPanel.layoutParams=it }
            root.post {
                val floatMargin=bottomPanel.height+bars.bottom+dp(26)
                (zoomRow.layoutParams as FrameLayout.LayoutParams).apply { bottomMargin=floatMargin }.also { zoomRow.layoutParams=it }
                (barcodePill.layoutParams as FrameLayout.LayoutParams).apply { bottomMargin=floatMargin }.also { barcodePill.layoutParams=it }
            }
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun roundedBackground(
        color: Int, radius: Int, strokeColor: Int? = null, strokeWidth: Int = 1
    ): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color); cornerRadius=radius.toFloat()
            if(strokeColor!=null)setStroke(dp(strokeWidth),strokeColor)
        }

    private fun glassSurface(radius:Int, opacity:Int=92): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.argb((opacity+28).coerceAtMost(210),255,255,255),
                Color.argb(opacity.coerceAtMost(190),75,82,94),
                Color.argb((opacity+12).coerceAtMost(205),18,21,28)
            )
        ).apply {
            cornerRadius=dp(radius).toFloat()
            setStroke(dp(1),Color.argb(105,255,255,255))
        }

    private fun glassControl(label:String,action:()->Unit):TextView =
        TextView(this).apply {
            text=label;textSize=12f;gravity=Gravity.CENTER
            setTextColor(Color.WHITE);isClickable=true;isFocusable=true
            minWidth=dp(42);minHeight=dp(40);setPadding(dp(8),dp(7),dp(8),dp(7))
            background=glassSurface(dp(20),105)
            elevation=dp(4).toFloat()
            setOnClickListener { action() }
        }

    private fun modeControl(label:String,selected:Boolean,action:()->Unit):TextView =
        TextView(this).apply {
            text=label;textSize=10f;letterSpacing=.12f;gravity=Gravity.CENTER
            setTextColor(if(selected)Color.WHITE else Color.argb(190,235,238,242))
            isClickable=true;isFocusable=true;setPadding(dp(9),dp(10),dp(9),dp(10))
            background=if(selected)glassSurface(dp(19),125) else roundedBackground(Color.argb(24,255,255,255),dp(19),Color.argb(35,255,255,255))
            setOnClickListener { action() }
        }

    private fun updateModeSelection() {
        if(!::photoModeButton.isInitialized)return
        val active=when { proMode->proModeButton;videoMode->videoModeButton;else->photoModeButton }
        listOf(photoModeButton,videoModeButton,proModeButton).forEach { button ->
            val selected=button===active
            button.setTextColor(if(selected)Color.WHITE else Color.argb(190,235,238,242))
            button.background=if(selected)glassSurface(dp(19),125) else roundedBackground(Color.argb(24,255,255,255),dp(19),Color.argb(35,255,255,255))
        }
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
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun showPermissionRecovery(message: String) {
        AlertDialog.Builder(this)
            .setTitle("Camera permission needed")
            .setMessage(message)
            .setNegativeButton("Not now", null)
            .setNeutralButton("Settings") { _, _ ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", packageName, null)
                })
            }
            .setPositiveButton("Try again") { _, _ ->
                permissionLauncher.launch(Manifest.permission.CAMERA)
            }
            .show()
    }

    private fun startCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        try {
            controller = LifecycleCameraController(this)
            controller.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            controller.setEnabledUseCases(CameraController.IMAGE_CAPTURE or CameraController.VIDEO_CAPTURE or CameraController.IMAGE_ANALYSIS)
            controller.imageCaptureMode = androidx.camera.core.ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            preview.controller = controller
            controller.bindToLifecycle(this)
            applyPhotoQualityProfile()
            barcodeAnalyzer = BarcodeAnalyzer { value -> runOnUiThread { showBarcodeResult(value) } }
            controller.setImageAnalysisAnalyzer(analysisExecutor, barcodeAnalyzer!!)
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            ) {
                legacyStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        } catch (error: Exception) {
            toast("Camera could not start: ${error.localizedMessage ?: "Check camera availability"}")
        }
    }

    override fun onResume() {
        super.onResume()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED &&
            !::controller.isInitialized
        ) startCamera()
    }

    private fun capturePhoto() {
        if (!::controller.isInitialized) return
        if (timerSeconds > 0) {
            runCaptureCountdown(timerSeconds)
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
                    recentUri = result.savedUri
                    recentMime = "image/*"
                    result.savedUri?.let { thumbnail.setImageURI(it) }
                    shutter.animate().alpha(0.35f).setDuration(70).withEndAction {
                        shutter.animate().alpha(1f).setDuration(150).start()
                    }.start()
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
            stopRecordingTicker()
            shutter.text = "●"
            modeLabel.text = "VIDEO"
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        beginVideoRecording(withAudio = true)
    }

    @SuppressLint("MissingPermission")
    private fun beginVideoRecording(withAudio: Boolean) {
        if (!::controller.isInitialized || recording) return
        val audioAllowed = withAudio && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "CameraSpot_$stamp.mp4")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/CameraSpot")
        }
        val output = androidx.camera.video.MediaStoreOutputOptions.Builder(
            contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).build()
        val audio = androidx.camera.view.video.AudioConfig.create(audioAllowed)
        recordingHandle = controller.startRecording(output, audio, ContextCompat.getMainExecutor(this)) { event ->
            if (event is androidx.camera.video.VideoRecordEvent.Finalize) {
                recording = false
                stopRecordingTicker()
                shutter.text = "●"
                modeLabel.text = "VIDEO"
                if (!event.hasError()) {
                    recentUri = event.outputResults.outputUri
                    recentMime = "video/*"
                    if (recentUri != null) thumbnail.setImageResource(android.R.drawable.ic_media_play)
                    toast("Video saved")
                } else toast("Video recording failed")
            }
        }
        recording = true
        recordingStartedAt = System.currentTimeMillis()
        recordingPill.visibility = View.VISIBLE
        startRecordingTicker()
        shutter.text = "■"
        modeLabel.text = "RECORDING"
    }

    private fun setMode(video: Boolean) {
        if (recording) return
        if (proMode) resetManualControls()
        videoMode = video
        proMode = false
        modeLabel.text = if (video) "VIDEO" else "PHOTO"
        updateModeSelection()
        barcodePill.visibility = View.GONE
        shutter.contentDescription = if (video) "Start video recording" else "Capture photo"
        shutter.text = "●"
    }

    private fun setProMode() {
        if (recording) return
        videoMode = false
        proMode = true
        modeLabel.text = "PRO"
        updateModeSelection()
        barcodePill.visibility = View.GONE
        shutter.contentDescription = "Capture photo in Pro mode"
        shutter.text = "●"
        showProControls()
    }

    /**
     * Opens real Camera2 manual controls. Unsupported capabilities are shown as
     * unavailable instead of presenting controls that cannot affect the sensor.
     */
    private fun showProControls() {
        if (!::controller.isInitialized) {
            toast("Camera is starting")
            return
        }
        val cameraInfo = controller.cameraInfo ?: run {
            toast("Camera information unavailable")
            return
        }
        val camera2Info = Camera2CameraInfo.from(cameraInfo)
        val capabilities = camera2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
        val manualSensor = capabilities?.contains(
            CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR
        ) == true
        val isoRange = if (manualSensor) camera2Info.getCameraCharacteristic(
            CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE
        ) else null
        val exposureRange = if (manualSensor) camera2Info.getCameraCharacteristic(
            CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE
        ) else null
        val minimumFocus = camera2Info.getCameraCharacteristic(
            CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE
        ) ?: 0f

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val summary = TextView(this).apply {
            text = if (manualSensor && isoRange != null && exposureRange != null) {
                "MANUAL SENSOR AVAILABLE  •  ISO ${isoRange.lower}–${isoRange.upper}"
            } else {
                "MANUAL SENSOR NOT EXPOSED BY THIS CAMERA"
            }
            textSize = 12f
            setTextColor(if (manualSensor) Color.rgb(120, 220, 170) else Color.rgb(255, 190, 110))
            setPadding(0, 0, 0, dp(12))
        }
        content.addView(summary)

        val isoDefault = (if (manualIso > 0) manualIso else 400).let {
            if (isoRange != null) it.coerceIn(isoRange.lower, isoRange.upper) else it
        }
        val exposureDefault = if (manualExposureNs > 0L) manualExposureNs else 10_000_000L
        val focusDefault = manualFocusDistance.coerceIn(0f, minimumFocus)

        val isoLabel = addProSlider(
            content, "ISO", if (isoRange != null) "${isoDefault}" else "Unavailable",
            1000, if (isoRange != null) ((isoDefault - isoRange.lower) * 1000 /
                (isoRange.upper - isoRange.lower).coerceAtLeast(1)) else 0,
            isoRange != null
        )
        val exposureLabel = addProSlider(
            content, "SHUTTER", formatExposure(exposureDefault),
            1000, exposureProgress(exposureDefault, exposureRange),
            exposureRange != null
        )
        val focusLabel = addProSlider(
            content, "MANUAL FOCUS", formatFocus(focusDefault),
            100, if (minimumFocus > 0f) ((focusDefault / minimumFocus) * 100).toInt() else 0,
            minimumFocus > 0f
        )

        val isoSeek = content.getChildAt(1) as LinearLayout
        val exposureSeek = content.getChildAt(2) as LinearLayout
        val focusSeek = content.getChildAt(3) as LinearLayout
        val isoBar = isoSeek.getChildAt(1) as android.widget.SeekBar
        val exposureBar = exposureSeek.getChildAt(1) as android.widget.SeekBar
        val focusBar = focusSeek.getChildAt(1) as android.widget.SeekBar

        isoBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && isoRange != null) {
                    val value = isoRange.lower + (isoRange.upper - isoRange.lower) * progress / 1000
                    isoLabel.text = value.toString()
                }
            }
            override fun onStartTrackingTouch(bar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(bar: android.widget.SeekBar?) {}
        })
        exposureBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) exposureLabel.text = formatExposure(exposureFromProgress(progress, exposureRange) ?: exposureDefault)
            }
            override fun onStartTrackingTouch(bar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(bar: android.widget.SeekBar?) {}
        })
        focusBar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) focusLabel.text = formatFocus(minimumFocus * progress / 100f)
            }
            override fun onStartTrackingTouch(bar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(bar: android.widget.SeekBar?) {}
        })

        AlertDialog.Builder(this)
            .setTitle("PRO  /  MANUAL")
            .setView(content)
            .setNegativeButton("Close", null)
            .setNeutralButton("AUTO") { _, _ -> resetManualControls() }
            .setPositiveButton("APPLY") { _, _ ->
                if (isoRange == null || exposureRange == null) {
                    toast("Manual ISO and shutter are not supported by this camera")
                } else {
                    manualIso = isoRange.lower + (isoRange.upper - isoRange.lower) * isoBar.progress / 1000
                    manualExposureNs = exposureFromProgress(exposureBar.progress, exposureRange) ?: exposureDefault
                    manualFocusDistance = if (minimumFocus > 0f) minimumFocus * focusBar.progress / 100f else 0f
                    applyManualControls(manualIso, manualExposureNs, manualFocusDistance, minimumFocus > 0f)
                }
            }
            .show()
    }

    private fun addProSlider(
        parent: LinearLayout,
        title: String,
        initialValue: String,
        max: Int,
        progress: Int,
        enabled: Boolean
    ): TextView {
        val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val heading = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        heading.addView(TextView(this).apply {
            text = title
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(Color.LTGRAY)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        val value = TextView(this).apply {
            text = initialValue
            textSize = 14f
            setTextColor(Color.WHITE)
        }
        heading.addView(value)
        row.addView(heading)
        val seek = android.widget.SeekBar(this).apply {
            this.max = max
            this.progress = progress.coerceIn(0, max)
            isEnabled = enabled
        }
        row.addView(seek)
        parent.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })
        return value
    }

    private fun exposureProgress(value: Long, range: android.util.Range<Long>?): Int {
        if (range == null || range.lower <= 0L || range.upper <= range.lower) return 0
        val fraction = ((kotlin.math.ln(value.coerceIn(range.lower, range.upper).toDouble()) -
            kotlin.math.ln(range.lower.toDouble())) /
            (kotlin.math.ln(range.upper.toDouble()) - kotlin.math.ln(range.lower.toDouble())))
        return (fraction * 1000).toInt().coerceIn(0, 1000)
    }

    private fun exposureFromProgress(progress: Int, range: android.util.Range<Long>?): Long? {
        if (range == null || range.lower <= 0L || range.upper <= range.lower) return null
        val fraction = progress.coerceIn(0, 1000) / 1000.0
        return kotlin.math.exp(kotlin.math.ln(range.lower.toDouble()) +
            fraction * (kotlin.math.ln(range.upper.toDouble()) - kotlin.math.ln(range.lower.toDouble()))).toLong()
    }

    private fun formatExposure(nanos: Long): String {
        if (nanos <= 0L) return "Auto"
        val seconds = nanos / 1_000_000_000.0
        return if (seconds >= 1.0) String.format(Locale.US, "%.1fs", seconds)
        else "1/" + String.format(Locale.US, "%.0f", 1.0 / seconds)
    }

    private fun formatFocus(diopters: Float): String =
        if (diopters <= 0.001f) "∞" else String.format(Locale.US, "%.2f D", diopters)

    private fun applyManualControls(iso: Int, exposureNs: Long, focusDiopters: Float, manualFocus: Boolean) {
        val cameraControl = controller.cameraControl ?: return
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            .setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            .setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, exposureNs)
        if (manualFocus) {
            options.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                .setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusDiopters)
        }
        val future = Camera2CameraControl.from(cameraControl).setCaptureRequestOptions(options.build())
        future.addListener({
            try {
                future.get()
                toast("Manual exposure applied")
            } catch (error: Exception) {
                toast("Manual controls rejected: ${error.cause?.localizedMessage ?: error.localizedMessage}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun resetManualControls() {
        val cameraControl = controller.cameraControl ?: return
        val options = CaptureRequestOptions.Builder()
            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            .build()
        val future = Camera2CameraControl.from(cameraControl).setCaptureRequestOptions(options)
        future.addListener({
            try {
                future.get()
                manualIso = 0
                manualExposureNs = 0L
                manualFocusDistance = 0f
                applyPhotoQualityProfile()
                applySceneProfile()
                toast("Automatic exposure restored")
            } catch (error: Exception) {
                toast("Could not restore auto exposure")
            }
        }, ContextCompat.getMainExecutor(this))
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
        if (recording) {
            toast("Stop recording before switching cameras")
            return
        }
        if (proMode) resetManualControls()
        proMode = false
        val nextSelector = if (controller.cameraSelector == CameraSelector.DEFAULT_BACK_CAMERA)
            CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        try {
            controller.cameraSelector = nextSelector
            flashOn = false
        } catch (error: Exception) {
            toast("Camera switch unavailable: ${error.localizedMessage ?: "Lens not supported"}")
        }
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
            .addOnFailureListener { error ->
                AlertDialog.Builder(this)
                    .setTitle("Document scanner unavailable")
                    .setMessage("Google Play services may need an update or the scanner module may need to download. Check your connection and try again. Details: ${error.localizedMessage ?: "Unknown error"}")
                    .setPositiveButton("OK", null)
                    .show()
            }
    }

    private fun saveScannedPdf(sourceUri: Uri, pageCount: Int) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "CameraSpot_Scan_$stamp.pdf"
        try {
            val input = contentResolver.openInputStream(sourceUri)
                ?: throw IllegalStateException("Scanner did not provide a readable PDF")
            var savedUri: Uri
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/CameraSpot")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val destination = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Could not create PDF in Downloads")
                input.use { source ->
                    contentResolver.openOutputStream(destination)?.use { output -> source.copyTo(output) }
                        ?: throw IllegalStateException("Could not write PDF")
                }
                val ready = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                contentResolver.update(destination, ready, null, null)
                savedUri = destination
            } else {
                val folder = java.io.File(getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS), "CameraSpot")
                if (!folder.exists() && !folder.mkdirs()) throw IllegalStateException("Could not create PDF folder")
                val file = java.io.File(folder, fileName)
                input.use { source -> file.outputStream().use { output -> source.copyTo(output) } }
                savedUri = Uri.fromFile(file)
            }
            recentUri = savedUri
            recentMime = "application/pdf"
            thumbnail.setImageResource(android.R.drawable.ic_menu_save)
            showPdfActions(savedUri, fileName, pageCount)
            toast("PDF saved ($pageCount pages)")
        } catch (error: Exception) {
            toast("PDF save failed: ${error.localizedMessage ?: "Unknown error"}")
        }
    }

    private fun focusAt(x: Float, y: Float) {
        if (!::controller.isInitialized) return
        val point = preview.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, TimeUnit.SECONDS).build()
        controller.cameraControl?.startFocusAndMetering(action)
        focusRing.showAt(x, y)
    }

    private fun setExposureFromSlider(progress: Int) {
        if (!::controller.isInitialized) return
        val state = controller.cameraInfo?.exposureState ?: return
        val range = state.exposureCompensationRange
        val index = range.lower + ((range.upper - range.lower) * progress / 24)
        exposureIndex = index
        controller.cameraControl?.setExposureCompensationIndex(index)
    }

    /**
     * Requests the camera HAL's own still-image processing modes.
     * Only keys advertised by this camera are sent, so unsupported Boltt Ace
     * camera features are never faked or forced.
     */
private fun toggleSmartHdr() {
        if (!::controller.isInitialized) return
        if (nightModeEnabled) nightModeEnabled = false
        smartHdrEnabled = !smartHdrEnabled
        applySceneProfile()
    }

    private fun toggleNightMode() {
        if (!::controller.isInitialized) return
        if (smartHdrEnabled) smartHdrEnabled = false
        nightModeEnabled = !nightModeEnabled
        applySceneProfile()
    }

    /** Uses only Camera2 scene modes explicitly advertised by the active lens. */
    private fun applySceneProfile() {
        if (!::controller.isInitialized) return
        try {
            val info = Camera2CameraInfo.from(controller.cameraInfo ?: return)
            val modes = info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES)?.toSet() ?: emptySet()
            val requested = when {
                smartHdrEnabled -> CaptureRequest.CONTROL_SCENE_MODE_HDR
                nightModeEnabled -> CaptureRequest.CONTROL_SCENE_MODE_NIGHT
                else -> CaptureRequest.CONTROL_SCENE_MODE_DISABLED
            }
            if (requested != CaptureRequest.CONTROL_SCENE_MODE_DISABLED && requested !in modes) {
                smartHdrEnabled = false; nightModeEnabled = false
                hdrButton.text = "HDR Auto"; nightButton.text = "Night Off"
                toast("This lens does not expose that hardware scene mode")
                return
            }
            val options = CaptureRequestOptions.Builder()
            if (requested == CaptureRequest.CONTROL_SCENE_MODE_DISABLED) {
                options.setCaptureRequestOption(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                options.setCaptureRequestOption(CaptureRequest.CONTROL_SCENE_MODE, CaptureRequest.CONTROL_SCENE_MODE_DISABLED)
            } else {
                options.setCaptureRequestOption(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_USE_SCENE_MODE)
                options.setCaptureRequestOption(CaptureRequest.CONTROL_SCENE_MODE, requested)
            }
            val future = Camera2CameraControl.from(controller.cameraControl ?: return).setCaptureRequestOptions(options.build())
            future.addListener({
                try {
                    future.get()
                    hdrButton.text = if (smartHdrEnabled) "HDR On" else "HDR Auto"
                    nightButton.text = if (nightModeEnabled) "Night On" else "Night Off"
                    toast(when { smartHdrEnabled -> "Camera HDR scene mode enabled"; nightModeEnabled -> "Camera night scene mode enabled"; else -> "Automatic scene mode restored" })
                } catch (_: Exception) { toast("Camera did not accept this scene profile") }
            }, ContextCompat.getMainExecutor(this))
        } catch (_: Exception) {
            smartHdrEnabled = false; nightModeEnabled = false
            toast("Scene modes unavailable on this camera")
        }
    }

        private fun cyclePhotoProfile() {
        detailPhotoProfile = !detailPhotoProfile
        if (::photoProfileButton.isInitialized) {
            photoProfileButton.text = if (detailPhotoProfile) "Detail" else "Balanced"
        }
        applyPhotoQualityProfile()
    }

    private fun applyPhotoQualityProfile() {
        if (!::controller.isInitialized) return
        val cameraInfo = controller.cameraInfo ?: return
        try {
            val cameraId = Camera2CameraInfo.from(cameraInfo).cameraId
            val manager = getSystemService(android.hardware.camera2.CameraManager::class.java)
            val characteristics = manager.getCameraCharacteristics(cameraId)
            val supportedNames = characteristics.availableCaptureRequestKeys
                ?.map { it.name }
                ?.toSet()
                ?: emptySet()
            val options = CaptureRequestOptions.Builder()
            var applied = 0

            fun <T : Any> setIfSupported(key: CaptureRequest.Key<T>, value: T) {
                if (key.name in supportedNames) {
                    options.setCaptureRequestOption(key, value)
                    applied++
                }
            }

            val qualityMode = if (detailPhotoProfile) {
                CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY
            } else {
                CaptureRequest.NOISE_REDUCTION_MODE_FAST
            }
            val edgeMode = if (detailPhotoProfile) {
                CaptureRequest.EDGE_MODE_HIGH_QUALITY
            } else {
                CaptureRequest.EDGE_MODE_FAST
            }
            val hotPixelMode = if (detailPhotoProfile) {
                CaptureRequest.HOT_PIXEL_MODE_HIGH_QUALITY
            } else {
                CaptureRequest.HOT_PIXEL_MODE_FAST
            }
            val aberrationMode = if (detailPhotoProfile) {
                CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_HIGH_QUALITY
            } else {
                CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE_FAST
            }

            setIfSupported(CaptureRequest.NOISE_REDUCTION_MODE, qualityMode)
            setIfSupported(CaptureRequest.EDGE_MODE, edgeMode)
            setIfSupported(CaptureRequest.HOT_PIXEL_MODE, hotPixelMode)
            setIfSupported(CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE, aberrationMode)

            if (applied == 0) {
                toast("This camera does not expose extra photo-processing controls")
                return
            }
            val future = Camera2CameraControl.from(controller.cameraControl ?: return)
                .setCaptureRequestOptions(options.build())
            future.addListener({
                try {
                    future.get()
                    toast(if (detailPhotoProfile) "Detail photo profile applied" else "Balanced photo profile applied")
                } catch (_: Exception) {
                    toast("Camera rejected the photo profile; automatic processing remains active")
                }
            }, ContextCompat.getMainExecutor(this))
        } catch (_: Exception) {
            toast("Photo profile unavailable on this camera")
        }
    }

    private fun cycleAspectRatio() {
        aspectIndex = (aspectIndex + 1) % aspectModes.size
        toast("Aspect ratio: ${aspectModes[aspectIndex]} (applies to capture framing where supported)")
    }

    private fun runCaptureCountdown(seconds: Int) {
        var remaining = seconds
        val tick = object : Runnable {
            override fun run() {
                if (remaining <= 0) { capturePhotoNow(); return }
                toast("Photo in $remaining")
                remaining--
                mainHandler.postDelayed(this, 1000)
            }
        }
        mainHandler.post(tick)
    }

    private fun startRecordingTicker() {
        val tick = object : Runnable {
            override fun run() {
                if (!recording) return
                val seconds = ((System.currentTimeMillis() - recordingStartedAt) / 1000).toInt()
                recordingPill.text = "● ${String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)}"
                recordingPill.animate().alpha(if (recordingPill.alpha > 0.7f) 0.55f else 1f).setDuration(550).start()
                mainHandler.postDelayed(this, 1000)
            }
        }
        recordingTicker = tick
        mainHandler.post(tick)
    }

    private fun stopRecordingTicker() {
        recordingTicker?.let { mainHandler.removeCallbacks(it) }
        recordingTicker = null
        if (::recordingPill.isInitialized) recordingPill.visibility = View.GONE
    }

    private fun showBarcodeResult(value: String) {
        if (videoMode || recording || !::barcodePill.isInitialized) return
        barcodePill.text = if (value.length > 34) value.take(31) + "…" else value
        barcodePill.visibility = View.VISIBLE
        barcodePill.setOnClickListener {
            val menu = android.widget.PopupMenu(this, barcodePill)
            menu.menu.add("Copy").setOnMenuItemClickListener {
                val clipboard = getSystemService(android.content.ClipboardManager::class.java)
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("QR code", value))
                toast("Copied")
                true
            }
            menu.menu.add("Open").setOnMenuItemClickListener {
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(value))) }
                catch (_: Exception) { toast("No app can open this code") }
                true
            }
            menu.show()
        }
    }

    private fun openRecentCapture() {
        val uri = recentUri ?: run { openGallery(); return }
        try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, recentMime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
        catch (_: Exception) { shareRecent(uri) }
    }

    private fun shareRecent(uri: Uri) {
        val intent = Intent(Intent.ACTION_SEND).apply { type = recentMime; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        startActivity(Intent.createChooser(intent, "Share capture"))
    }

    private fun showPdfActions(uri: Uri, initialName: String, pageCount: Int) {
        val nameInput = android.widget.EditText(this).apply { setText(initialName.removeSuffix(".pdf")) }
        AlertDialog.Builder(this).setTitle("PDF ready · $pageCount pages")
            .setMessage("Rename your scan, preview it, or share it now.")
            .setView(nameInput)
            .setNeutralButton("Preview") { _, _ ->
                recentUri = uri; recentMime = "application/pdf"
                try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                catch (_: Exception) { shareRecent(uri) }
            }
            .setNegativeButton("Share") { _, _ -> recentUri = uri; recentMime = "application/pdf"; shareRecent(uri) }
            .setPositiveButton("Save name") { _, _ ->
                val name = nameInput.text.toString().trim().ifBlank { initialName.removeSuffix(".pdf") } + ".pdf"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) }, null, null)
                recentUri = uri; recentMime = "application/pdf"
                thumbnail.setImageResource(android.R.drawable.ic_menu_save)
                toast("Saved as $name")
            }.show()
    }

    private fun cycleFlashMode() {
        if (!::controller.isInitialized) return
        flashModeIndex = (flashModeIndex + 1) % flashModes.size
        val mode = flashModes[flashModeIndex]
        if (mode == "Torch") controller.enableTorch(true) else {
            controller.enableTorch(false)
            controller.imageCaptureFlashMode = when (mode) {
                "Auto" -> androidx.camera.core.ImageCapture.FLASH_MODE_AUTO
                "On" -> androidx.camera.core.ImageCapture.FLASH_MODE_ON
                else -> androidx.camera.core.ImageCapture.FLASH_MODE_OFF
            }
        }
        toast("Flash: $mode")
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
        mainHandler.removeCallbacksAndMessages(null)
        if (recording) recordingHandle?.stop()
        if (::preview.isInitialized) preview.controller = null
        try { controller.clearImageAnalysisAnalyzer() } catch (_: Exception) {}
        barcodeAnalyzer?.close()
        analysisExecutor.shutdown()
        super.onDestroy()
    }
}
