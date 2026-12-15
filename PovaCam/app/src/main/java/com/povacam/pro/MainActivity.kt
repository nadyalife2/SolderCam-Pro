package com.povacam.pro

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.RggbChannelVector
import android.media.Image
import android.media.ImageReader
import android.media.MediaActionSound
import android.media.MediaRecorder
import android.net.Uri
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.Range
import android.util.Size
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var glView: GLSurfaceView
    private lateinit var gridView: GridOverlayView
    private lateinit var shutterFlashView: View
    private lateinit var thumbView: ImageView
    private lateinit var thumbProgress: android.widget.ProgressBar
    private lateinit var renderer: CameraGlRenderer
    private lateinit var statusText: TextView
    private lateinit var countdownText: TextView
    private lateinit var shutterBtn: Button
    private lateinit var pauseBtn: Button
    private lateinit var modeBtn: Button
    private lateinit var profileBtn: Button
    private lateinit var zoomBtn: Button
    private lateinit var nightBtn: Button
    private lateinit var resBtn: Button
    private lateinit var gridBtn: Button
    private lateinit var proBtn: Button
    private lateinit var peakBtn: Button
    private lateinit var flashBtn: Button
    private lateinit var timerBtn: Button
    private lateinit var flipBtn: Button
    private lateinit var zebraBtn: Button
    private lateinit var wmBtn: Button
    private lateinit var wbBtn: Button
    private lateinit var drawerBtn: Button
    private lateinit var drawerPanel: LinearLayout
    private lateinit var proPanel: LinearLayout
    private lateinit var proInfoText: TextView

    private var previewSurfaceTexture: SurfaceTexture? = null
    private var previewSurface: Surface? = null

    private lateinit var cameraManager: CameraManager
    private lateinit var sensorManager: SensorManager
    private var gravitySensor: Sensor? = null
    private var gyroSensor: Sensor? = null
    @Volatile private var currentGyroOmega = 0f
    private var aeTargetFpsRange = Range(24, 30)
    private lateinit var qrBanner: LinearLayout
    private lateinit var qrTextView: TextView
    private lateinit var qrActionBtn: Button
    @Volatile private var lastQrScanMs = 0L
    @Volatile private var isScanningQr = false
    private val qrReader = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
    }
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private val burstLock = Any()

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var cameraId = "0"
    private var sensorOrientation = 90
    private var activeArraySize = Rect(0, 0, 4096, 3072)
    private var availableYuvSizes: List<Size> = listOf(Size(4096, 3072))
    private var yuvSizeIndex = 0
    private var yuvSize = Size(4096, 3072)
    private var aeStep = 0.5f
    private var aeRange = Range(-6, 6)
    private var minFocusDist = 10f
    private var isoRange = Range(100, 3200)
    private var expRange = Range(250_000L, 500_000_000L)

    private var captureMode = 0 // 0=PHOTO, 1=VIDEO, 2=PANO
    private var isRecording = false
    private var isPaused = false
    private var recSeconds = 0
    private var isCapturingBurst = false
    private var isPanoCapturing = false
    private var isNightMode = false
    private var isGridEnabled = true
    private var isProMode = false
    private var isPeakingEnabled = false
    private var isZebraEnabled = false
    private var isWatermarkEnabled = true
    private var isFrontCamera = false
    private var hasFlash = true
    private var isDrawerOpen = false
    private var pendingCameraSwitch = false
    private var flashMode = 0 // 0=OFF, 1=AUTO, 2=ON, 3=TORCH
    private var timerSeconds = 0 // 0, 3, 5, 10
    private var evCompSteps = 0
    private var manualFocusDist = 0f
    private var manualIso = 200
    private var manualExposureNs = 16_666_666L
    private var wbPresetIndex = 0
    private var zoomMode = 0
    private var currentZoom = 1.0f
    private var maxZoom = 10.0f
    private var isMacroMode = false
    private var targetBurstCount = 3
    private var currentProfile = ColorProfile.LEICA_CLASSIC

    private var touchStartY = 0f
    private var isSwipingEv = false
    private lateinit var scaleDetector: ScaleGestureDetector

    private var mediaRecorder: MediaRecorder? = null
    private var videoUri: Uri? = null
    private var lastSavedUri: Uri? = null
    private val actionSound = MediaActionSound()
    private val burstImages = CopyOnWriteArrayList<Image>()

    private val recTimerRunnable = object : Runnable {
        override fun run() {
            if (isRecording && !isPaused) {
                recSeconds++
                val m = recSeconds / 60
                val s = recSeconds % 60
                updateStatus(String.format(Locale.US, "● REC %02d:%02d | 40M | %s", m, s, currentProfile.label))
            }
            if (isRecording) mainHandler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        gravitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        gyroSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        buildHudUi()

        if (hasPermissions()) {
            initCameraThread()
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO),
                101
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildHudUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                isMacroMode = false
                currentZoom = (currentZoom * detector.scaleFactor).coerceIn(1.0f, maxZoom)
                zoomBtn.text = String.format(Locale.US, "%.1fx", currentZoom)
                applyZoomLive()
                return true
            }
        })

        glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            renderer = CameraGlRenderer { st ->
                previewSurfaceTexture = st
                st.setOnFrameAvailableListener { requestRender() }
                runOnUiThread { if (hasPermissions()) openCamera() }
            }
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            setOnTouchListener { v, event ->
                scaleDetector.onTouchEvent(event)
                if (event.pointerCount == 1 && !scaleDetector.isInProgress) {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            touchStartY = event.y
                            isSwipingEv = false
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dy = touchStartY - event.y
                            val touchSlop = max(android.view.ViewConfiguration.get(this@MainActivity).scaledTouchSlop.toFloat(), 24f)
                if (abs(dy) > touchSlop) {
                                isSwipingEv = true
                                val delta = (dy / 120f).roundToInt()
                                if (delta != 0) {
                                    evCompSteps = (evCompSteps + delta).coerceIn(aeRange.lower, aeRange.upper)
                                    touchStartY = event.y
                                    applyZoomLive()
                                    updateStatus(String.format(Locale.US, "EV %+.1f", evCompSteps * aeStep))
                                }
                            }
                        }
                        MotionEvent.ACTION_UP -> {
                            if (!isSwipingEv) {
                                triggerTapToFocus(event.x, event.y, v.width, v.height)
                            }
                        }
                    }
                }
                true
            }
        }
        root.addView(glView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        gridView = GridOverlayView(this)
        root.addView(gridView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        shutterFlashView = View(this).apply {
            setBackgroundColor(Color.WHITE)
            alpha = 0f
            visibility = View.GONE
        }
        root.addView(shutterFlashView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        countdownText = TextView(this).apply {
            textSize = 72f
            setTextColor(Color.parseColor("#FFB300"))
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        root.addView(countdownText, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val topContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#99000000"))
        }
        statusText = TextView(this).apply {
            text = "POVASCAM | HELIO G99 | INIT"
            setTextColor(Color.parseColor("#E0E0E0"))
            textSize = 11f
            setPadding(24, 12, 24, 6)
        }
        topContainer.addView(statusText)

        val mainTopRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(8, 2, 8, 8) }
        val miniLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(4, 0, 4, 0) }

        flashBtn = makeMiniButton("⚡ Выкл") { cycleFlash() }
        zoomBtn = makeMiniButton("1x") { cycleZoomMacro() }
        flipBtn = makeMiniButton("🔄") { flipCamera() }
        drawerBtn = makeMiniButton("☰ Режимы") { toggleDrawer() }

        mainTopRow.addView(flashBtn, miniLp)
        mainTopRow.addView(zoomBtn, miniLp)
        mainTopRow.addView(flipBtn, miniLp)
        mainTopRow.addView(drawerBtn, miniLp)
        topContainer.addView(mainTopRow)

        drawerPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#CC111111"))
            setPadding(8, 6, 8, 10)
        }
        val dRow1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 2, 0, 4) }
        val dRow2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 2, 0, 2) }

        resBtn = makeMiniButton("12МП") { cycleResolution() }
        nightBtn = makeMiniButton("🌙 Ночь") { toggleNightMode() }
        gridBtn = makeMiniButton("⊞ Сетка") { toggleGrid() }
        proBtn = makeMiniButton("АВТО") { toggleProMode() }
        peakBtn = makeMiniButton("🎯 Контур") { togglePeaking() }
        timerBtn = makeMiniButton("⏱ Выкл") { cycleTimer() }
        zebraBtn = makeMiniButton("🦓 Зебра") { toggleZebra() }
        wmBtn = makeMiniButton("🏷 Рамка") { toggleWatermark() }

        dRow1.addView(resBtn, miniLp); dRow1.addView(nightBtn, miniLp); dRow1.addView(gridBtn, miniLp); dRow1.addView(proBtn, miniLp)
        dRow2.addView(peakBtn, miniLp); dRow2.addView(timerBtn, miniLp); dRow2.addView(zebraBtn, miniLp); dRow2.addView(wmBtn, miniLp)

        drawerPanel.addView(dRow1)
        drawerPanel.addView(dRow2)
        topContainer.addView(drawerPanel)
        root.addView(topContainer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        val bottomContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#AA000000"))
        }

        proPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(24, 10, 24, 6)
        }
        proInfoText = TextView(this).apply {
            text = "MF: 0.0 | 1/60s | ISO 200 | 5500K"
            setTextColor(Color.parseColor("#FFB300"))
            textSize = 11f
        }
        proPanel.addView(proInfoText)
        proPanel.addView(makeProSlider("MF") { prog -> manualFocusDist = (prog / 100f) * minFocusDist; updateProPreview() })
        proPanel.addView(makeProSlider("SHUTTER") { prog ->
            val minExp = max(250_000L, expRange.lower)
            val maxExp = min(500_000_000L, expRange.upper)
            manualExposureNs = (minExp * Math.pow(maxExp.toDouble() / minExp, prog / 100.0)).toLong()
            updateProPreview()
        })
        proPanel.addView(makeProSlider("ISO") { prog ->
            manualIso = isoRange.lower + ((isoRange.upper - isoRange.lower) * prog / 100)
            updateProPreview()
        })
        wbBtn = makeMiniButton("WB: 5500K SUN") { cycleWbPreset() }
        proPanel.addView(wbBtn)
        bottomContainer.addView(proPanel)

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(16, 14, 16, 28)
        }
        modeBtn = Button(this).apply { text = "📷 Фото"; setTextColor(Color.WHITE); setBackgroundColor(Color.parseColor("#222222")); setOnClickListener { cycleMode() } }
        shutterBtn = Button(this).apply { text = "●"; textSize = 20f; setTextColor(Color.BLACK); setBackgroundColor(Color.parseColor("#FFB300")); setOnClickListener { onShutterPressed() } }
        pauseBtn = Button(this).apply { text = "⏸ Пауза"; setTextColor(Color.WHITE); setBackgroundColor(Color.parseColor("#444444")); visibility = View.GONE; setOnClickListener { togglePauseVideo() } }
        profileBtn = Button(this).apply { text = currentProfile.label; setTextColor(Color.WHITE); setBackgroundColor(Color.parseColor("#222222")); setOnClickListener { cycleProfile() } }

        val btnLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(8, 0, 8, 0) }
        val thumbPx = (52 * resources.displayMetrics.density).toInt()
        thumbView = ImageView(this).apply {
            setBackgroundColor(Color.parseColor("#333333"))
            scaleType = ImageView.ScaleType.CENTER_CROP
            setOnClickListener {
                lastSavedUri?.let { uri ->
                    startActivity(
                        Intent(Intent.ACTION_VIEW)
                            .setDataAndType(uri, "image/*")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    )
                }
            }
        }
        val thumbLp = LinearLayout.LayoutParams(thumbPx, thumbPx).apply { setMargins(8, 0, 8, 0) }
        val thumbFrame = FrameLayout(this)
        thumbProgress = android.widget.ProgressBar(this).apply { visibility = View.GONE }
        thumbFrame.addView(thumbView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val pSize = (28 * resources.displayMetrics.density).toInt()
        thumbFrame.addView(thumbProgress, FrameLayout.LayoutParams(pSize, pSize, Gravity.CENTER))
        bottomBar.addView(thumbFrame, thumbLp)
        bottomBar.addView(modeBtn, btnLp)
        bottomBar.addView(shutterBtn, btnLp)
        bottomBar.addView(pauseBtn, btnLp)
        bottomBar.addView(profileBtn, btnLp)
        qrTextView = TextView(this).apply { setTextColor(Color.WHITE); textSize = 12f; maxLines = 2; setPadding(16, 8, 16, 8) }
        qrActionBtn = Button(this).apply { text = "Открыть"; textSize = 11f; setTextColor(Color.BLACK); setBackgroundColor(Color.parseColor("#FFB300")) }
        qrBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.argb(210, 20, 20, 20))
            setPadding(16, 8, 16, 8)
            visibility = View.GONE
            addView(qrTextView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(qrActionBtn)
        }
        bottomContainer.addView(qrBanner)
        bottomContainer.addView(bottomBar)

        root.addView(bottomContainer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        setContentView(root)
    }

    private fun makeMiniButton(label: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 10f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#2A2A2A"))
            setPadding(2, 2, 2, 2)
            setOnClickListener { onClick() }
        }
    }

    private fun hasPermissions(): Boolean {
        val cam = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        return cam && mic
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 && hasPermissions()) {
            initCameraThread()
            if (previewSurfaceTexture != null) openCamera()
        } else {
            Toast.makeText(this, "Camera & Audio permissions required", Toast.LENGTH_LONG).show()
        }
    }

    private fun initCameraThread() {
        if (cameraThread == null) {
            cameraThread = HandlerThread("PovaCamThread").apply { start() }
            cameraHandler = Handler(cameraThread!!.looper)
        }
    }

    @SuppressLint("MissingPermission")
    private fun openCamera() {
        if (cameraDevice != null) return
        val chars = cameraManager.getCameraCharacteristics(cameraId)
        isFrontCamera = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) ?: !isFrontCamera
        renderer.isFrontCamera = isFrontCamera
        if (!hasFlash) {
            flashMode = 0
            runOnUiThread { flashBtn.text = "⚡ Выкл" }
        }
        sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        activeArraySize = chars.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: Rect(0, 0, 4096, 3072)
        aeRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE) ?: Range(-6, 6)
        val fpsRanges = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        aeTargetFpsRange = fpsRanges?.firstOrNull { it.lower >= 24 && it.upper <= 30 }
            ?: fpsRanges?.firstOrNull { it.lower >= 24 }
            ?: Range(24, 30)
        aeStep = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0.5f
        minFocusDist = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 10f
        maxZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)?.coerceAtMost(10.0f) ?: 10.0f
        isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE) ?: Range(100, 3200)
        expRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE) ?: Range(250_000L, 500_000_000L)

        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val allYuv = map?.getOutputSizes(ImageFormat.YUV_420_888)?.sortedByDescending { it.width * it.height } ?: listOf(Size(4096, 3072))
        availableYuvSizes = allYuv.filter { it.width >= 1280 }.ifEmpty { allYuv }.take(3)
        yuvSizeIndex = 0
        yuvSize = availableYuvSizes[0]
        resBtn.text = "${(yuvSize.width * yuvSize.height / 1_000_000f).roundToInt()}MP"

        setupImageReader()

        try {
            cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    Log.i("PovaCam", "Opened camera $cameraId front=$isFrontCamera orientation=$sensorOrientation flash=$hasFlash")
                    startPreviewSession()
                }
                override fun onDisconnected(camera: CameraDevice) { camera.close(); cameraDevice = null }
                override fun onClosed(camera: CameraDevice) {
                    cameraDevice = null
                    if (pendingCameraSwitch) {
                        pendingCameraSwitch = false
                        runOnUiThread { openCamera() }
                    }
                }
                override fun onError(camera: CameraDevice, error: Int) { camera.close(); cameraDevice = null; updateStatus("CAM ERR: $error") }
            }, cameraHandler)
        } catch (e: CameraAccessException) {
            updateStatus("Камера недоступна: ${e.message}")
        } catch (e: SecurityException) {
            updateStatus("Камера недоступна: ${e.message}")
        }
    }

    private fun setupImageReader() {
        imageReader?.close()
        imageReader = ImageReader.newInstance(yuvSize.width, yuvSize.height, ImageFormat.YUV_420_888, 8).apply {
            setOnImageAvailableListener({ reader ->
                val img = try { reader.acquireNextImage() } catch (_: IllegalStateException) { null } ?: return@setOnImageAvailableListener
                val snapshot = synchronized(burstLock) {
                    if (!isCapturingBurst) {
                        val now = SystemClock.elapsedRealtime()
                        if (!isScanningQr && now - lastQrScanMs >= 500L) {
                            lastQrScanMs = now
                            isScanningQr = true
                            scanQrFromImage(img)
                        } else {
                            img.close()
                        }
                        return@setOnImageAvailableListener
                    }
                    burstImages.add(img)
                    if (burstImages.size >= targetBurstCount) {
                        val snap = burstImages.take(targetBurstCount)
                        burstImages.clear()
                        isCapturingBurst = false
                        snap
                    } else null
                }
                if (snapshot != null) {
                    if (isPanoCapturing) {
                        isPanoCapturing = false
                        processPano(snapshot)
                    } else {
                        processBurst(snapshot)
                    }
                }
            }, cameraHandler)
        }
    }

    private fun currentCropRect(): Rect {
        val w = activeArraySize.width()
        val h = activeArraySize.height()
        val z = currentZoom.coerceIn(1.0f, maxZoom)
        val cropW = (w / z).toInt()
        val cropH = (h / z).toInt()
        val dx = (w - cropW) / 2
        val dy = (h - cropH) / 2
        return Rect(dx, dy, dx + cropW, dy + cropH)
    }

    private fun applyZoomLive() {
        val cam = cameraDevice ?: return
        val session = captureSession ?: return
        val pSurface = previewSurface ?: return
        val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(pSurface)
            applyCommonParams(this)
        }
        session.setRepeatingRequest(req.build(), null, cameraHandler)
    }

    private fun applyCommonParams(builder: CaptureRequest.Builder) {
        builder.set(CaptureRequest.SCALER_CROP_REGION, currentCropRect())
        builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, aeTargetFpsRange)
        builder.set(
            CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE,
            if (captureMode == 1) CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_ON
            else CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF
        )
        if (hasFlash) {
            when (flashMode) {
                1 -> {
                    builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH)
                    builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
                }
                2 -> {
                    builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH)
                    builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_SINGLE)
                }
                3 -> {
                    builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                    builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
                }
                else -> {
                    builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                    builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF)
                }
            }
        }
        if (isProMode) {
            builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, manualFocusDist)
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            builder.set(CaptureRequest.SENSOR_EXPOSURE_TIME, manualExposureNs)
            builder.set(CaptureRequest.SENSOR_SENSITIVITY, manualIso)
            builder.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF)
            builder.set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
            builder.set(CaptureRequest.COLOR_CORRECTION_GAINS, wbGainsForPreset(wbPresetIndex))
        } else {
            builder.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, evCompSteps)
            builder.set(
                CaptureRequest.CONTROL_AF_MODE,
                if (isMacroMode) CaptureRequest.CONTROL_AF_MODE_MACRO else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
        }
    }

    private fun startPreviewSession() {
        val cam = cameraDevice ?: return
        val st = previewSurfaceTexture ?: return
        st.setDefaultBufferSize(1920, 1080)
        previewSurface?.release()
        previewSurface = Surface(st)

        val targets = mutableListOf(previewSurface!!)
        if (captureMode != 1) {
            imageReader?.surface?.let { targets.add(it) }
        } else if (isRecording) {
            mediaRecorder?.surface?.let { targets.add(it) }
        }

        cam.createCaptureSession(targets, object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (cameraDevice == null) return
                captureSession = session
                val template = if (captureMode == 1 && isRecording) CameraDevice.TEMPLATE_RECORD else CameraDevice.TEMPLATE_PREVIEW
                val req = cam.createCaptureRequest(template).apply {
                    previewSurface?.let { addTarget(it) }
                    if (captureMode == 1 && isRecording) mediaRecorder?.surface?.let { addTarget(it) }
                    applyCommonParams(this)
                }
                try {
                    session.setRepeatingRequest(req.build(), null, cameraHandler)
                    updateHudStatus()
                } catch (_: IllegalStateException) {
                } catch (_: android.hardware.camera2.CameraAccessException) {
                }
            }
            override fun onConfigureFailed(session: CameraCaptureSession) { updateStatus("SESSION CONFIG FAILED") }
        }, cameraHandler)
    }

    private fun triggerTapToFocus(x: Float, y: Float, viewW: Int, viewH: Int) {
        val cam = cameraDevice ?: return
        val session = captureSession ?: return
        val pSurface = previewSurface ?: return
        val nx = (y / max(1, viewH)).coerceIn(0f, 1f)
        val ny = (1f - x / max(1, viewW)).coerceIn(0f, 1f)
        val cx = (nx * activeArraySize.width()).toInt()
        val cy = (ny * activeArraySize.height()).toInt()
        val half = 150
        val rect = Rect(max(0, cx - half), max(0, cy - half), min(activeArraySize.width(), cx + half), min(activeArraySize.height(), cy + half))
        val metering = arrayOf(MeteringRectangle(rect, MeteringRectangle.METERING_WEIGHT_MAX))

        val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(pSurface)
            applyCommonParams(this)
            set(CaptureRequest.CONTROL_AF_REGIONS, metering)
            set(CaptureRequest.CONTROL_AE_REGIONS, metering)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
            set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START)
        }
        session.capture(req.build(), null, cameraHandler)
        updateStatus("AF LOCKED @ (${(x / viewW * 100).toInt()}%, ${(y / viewH * 100).toInt()}%)")
        mainHandler.postDelayed({
            val c = cameraDevice ?: return@postDelayed
            val s = captureSession ?: return@postDelayed
            val ps = previewSurface ?: return@postDelayed
            if (isProMode) return@postDelayed
            try {
                val resetReq = c.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(ps)
                    applyCommonParams(this)
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                    set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_CANCEL)
                }.build()
                s.setRepeatingRequest(resetReq, null, cameraHandler)
            } catch (_: Exception) {}
        }, 2500L)
    }

    private fun makeProSlider(label: String, onProgress: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val tv = TextView(this).apply { text = label; setTextColor(Color.WHITE); textSize = 10f; width = 130 }
        val sb = SeekBar(this).apply {
            max = 100; progress = 30
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) { if (fromUser) onProgress(progress) }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        row.addView(tv)
        row.addView(sb, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun toggleProMode() {
        isProMode = !isProMode
        proBtn.text = if (isProMode) "ПРО" else "АВТО"
        proBtn.setBackgroundColor(Color.parseColor(if (isProMode) "#FFB300" else "#2A2A2A"))
        proBtn.setTextColor(if (isProMode) Color.BLACK else Color.WHITE)
        proPanel.visibility = if (isProMode) View.VISIBLE else View.GONE
        startPreviewSession()
    }

    private fun togglePeaking() {
        isPeakingEnabled = !isPeakingEnabled
        renderer.focusPeakingEnabled = isPeakingEnabled
        peakBtn.setBackgroundColor(Color.parseColor(if (isPeakingEnabled) "#2E7D32" else "#2A2A2A"))
        glView.requestRender()
    }

    private fun toggleZebra() {
        isZebraEnabled = !isZebraEnabled
        renderer.zebraEnabled = isZebraEnabled
        zebraBtn.setBackgroundColor(Color.parseColor(if (isZebraEnabled) "#C62828" else "#2A2A2A"))
        glView.requestRender()
    }

    private fun toggleWatermark() {
        isWatermarkEnabled = !isWatermarkEnabled
        wmBtn.text = if (isWatermarkEnabled) "🏷 Рамка" else "🏷 Выкл"
    }

    private fun cycleFlash() {
        if (!hasFlash) {
            flashMode = 0
            flashBtn.text = "⚡ Выкл"
            return
        }
        flashMode = (flashMode + 1) % 4
        flashBtn.text = arrayOf("⚡ Выкл", "⚡ Авто", "⚡ Вкл", "🔦 Фонарь")[flashMode]
        applyZoomLive()
    }

    private fun cycleTimer() {
        val opts = intArrayOf(0, 3, 5, 10)
        val idx = (opts.indexOf(timerSeconds) + 1) % opts.size
        timerSeconds = opts[idx]
        timerBtn.text = if (timerSeconds == 0) "⏱ Выкл" else "⏱ ${timerSeconds}с"
    }

    private fun toggleDrawer() {
        isDrawerOpen = !isDrawerOpen
        drawerPanel.visibility = if (isDrawerOpen) View.VISIBLE else View.GONE
        drawerBtn.setBackgroundColor(Color.parseColor(if (isDrawerOpen) "#FFB300" else "#2A2A2A"))
        drawerBtn.setTextColor(if (isDrawerOpen) Color.BLACK else Color.WHITE)
    }

    private fun flipCamera() {
        if (isRecording || pendingCameraSwitch) return
        cameraId = if (cameraId == "0") "1" else "0"
        captureSession?.close()
        captureSession = null
        val dev = cameraDevice
        if (dev != null) {
            pendingCameraSwitch = true
            dev.close()
        } else {
            openCamera()
        }
    }

    private fun cycleWbPreset() {
        wbPresetIndex = (wbPresetIndex + 1) % 4
        wbBtn.text = arrayOf("WB: 5500K SUN", "WB: 6500K CLOUD", "WB: 3200K TUNG", "WB: 4500K FLUOR")[wbPresetIndex]
        updateProPreview()
    }

    private fun wbGainsForPreset(idx: Int): RggbChannelVector = when (idx) {
        1 -> RggbChannelVector(2.15f, 1.0f, 1.0f, 1.45f)
        2 -> RggbChannelVector(1.35f, 1.0f, 1.0f, 2.35f)
        3 -> RggbChannelVector(1.65f, 1.0f, 1.0f, 1.85f)
        else -> RggbChannelVector(1.90f, 1.0f, 1.0f, 1.60f)
    }

    private fun updateProPreview() {
        val denom = max(1L, (1_000_000_000L / max(1L, manualExposureNs)))
        val wbShort = arrayOf("5500K", "6500K", "3200K", "4500K")[wbPresetIndex]
        proInfoText.text = String.format(Locale.US, "MF: %.1f | 1/%ds | ISO %d | %s", manualFocusDist, denom, manualIso, wbShort)
        applyZoomLive()
    }

    private fun cycleResolution() {
        if (isRecording || isCapturingBurst || availableYuvSizes.size <= 1) return
        yuvSizeIndex = (yuvSizeIndex + 1) % availableYuvSizes.size
        yuvSize = availableYuvSizes[yuvSizeIndex]
        resBtn.text = "${(yuvSize.width * yuvSize.height / 1_000_000f).roundToInt()}MP"
        setupImageReader()
        startPreviewSession()
    }

    private fun toggleNightMode() {
        isNightMode = !isNightMode
        nightBtn.setBackgroundColor(Color.parseColor(if (isNightMode) "#1565C0" else "#2A2A2A"))
        updateHudStatus()
    }

    private fun cycleZoomMacro() {
        zoomMode = (zoomMode + 1) % 5
        when (zoomMode) {
            0 -> { currentZoom = 1.0f; isMacroMode = false; zoomBtn.text = "1x" }
            1 -> { currentZoom = 2.0f; isMacroMode = false; zoomBtn.text = "2x" }
            2 -> { currentZoom = 5.0f; isMacroMode = false; zoomBtn.text = "5x" }
            3 -> { currentZoom = maxZoom; isMacroMode = false; zoomBtn.text = "${maxZoom.toInt()}x" }
            4 -> { currentZoom = 1.5f; isMacroMode = true; zoomBtn.text = "MACRO" }
        }
        applyZoomLive()
    }

    private fun toggleGrid() {
        isGridEnabled = !isGridEnabled
        gridView.visibility = if (isGridEnabled) View.VISIBLE else View.GONE
    }

    private fun cycleMode() {
        if (isRecording) return
        captureMode = (captureMode + 1) % 3
        modeBtn.text = arrayOf("📷 Фото", "🎬 Видео", "🌄 Пано")[captureMode]
        shutterBtn.text = when (captureMode) {
            1 -> "● Запись"
            2 -> "🌄 Пано"
            else -> "●"
        }
        shutterBtn.setBackgroundColor(Color.parseColor(if (captureMode == 1) "#D32F2F" else "#FFB300"))
        startPreviewSession()
    }

    private fun cycleProfile() {
        val all = ColorProfile.values()
        currentProfile = all[(currentProfile.ordinal + 1) % all.size]
        renderer.activeProfile = currentProfile
        profileBtn.text = currentProfile.label
        glView.requestRender()
        updateHudStatus()
    }

    private fun onShutterPressed() {
        if (captureMode == 1) {
            if (isRecording) stopVideoRecording() else startVideoRecording()
            return
        }
        if (timerSeconds > 0) {
            countdownText.visibility = View.VISIBLE
            object : CountDownTimer(timerSeconds * 1000L, 1000L) {
                override fun onTick(millisUntilFinished: Long) {
                    countdownText.text = ((millisUntilFinished / 1000L) + 1).toString()
                }
                override fun onFinish() {
                    countdownText.visibility = View.GONE
                    if (captureMode == 2) capturePanorama() else waitGyroAndCapture()
                }
            }.start()
        } else {
            if (captureMode == 2) capturePanorama() else waitGyroAndCapture()
        }
    }

    private fun waitGyroAndCapture() {
        if (gyroSensor == null || currentGyroOmega < 0.08f) {
            captureHdrBurst()
            return
        }
        val start = SystemClock.elapsedRealtime()
        fun check() {
            if (currentGyroOmega < 0.08f || SystemClock.elapsedRealtime() - start >= 250L) {
                captureHdrBurst()
            } else {
                mainHandler.postDelayed({ check() }, 20L)
            }
        }
        mainHandler.postDelayed({ check() }, 20L)
    }

    private fun capturePanorama() {
        if (isCapturingBurst) return
        val cam = cameraDevice ?: return
        val session = captureSession ?: return
        val yuvSurface = imageReader?.surface ?: return
        isCapturingBurst = true
        isPanoCapturing = true
        targetBurstCount = 4
        burstImages.clear()
        triggerShutterFeedback()
        updateStatus("📸 СЪЁМКА ПАНОРАМЫ...")
        for (i in 0 until 4) {
            mainHandler.postDelayed({
                val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(yuvSurface)
                    applyCommonParams(this)
                }.build()
                session.capture(req, null, cameraHandler)
            }, i * 450L)
        }
    }

    private fun captureHdrBurst() {
        if (isCapturingBurst) return
        val cam = cameraDevice ?: return
        val session = captureSession ?: return
        val yuvSurface = imageReader?.surface ?: return

        isCapturingBurst = true
        isPanoCapturing = false
        burstImages.clear()
        triggerShutterFeedback()
        val evList = if (isNightMode) listOf(-1.0f, 0f, 0f, 0.5f, 1.0f) else listOf(-2.0f, -0.5f, 0.5f)
        targetBurstCount = evList.size
        updateStatus("📸 СЪЁМКА...")

        val expScales = if (isNightMode) listOf(0.5, 1.0, 1.0, 1.3, 1.6) else listOf(0.5, 1.0, 1.5)
        val requests = evList.mapIndexed { idx, ev ->
            val comp = (ev / aeStep).roundToInt().coerceIn(aeRange.lower, aeRange.upper)
            cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(yuvSurface)
                applyCommonParams(this)
                set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_OFF)
                set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
                if (isProMode) {
                    val exp = (manualExposureNs * expScales[idx]).toLong().coerceIn(expRange.lower, expRange.upper)
                    set(CaptureRequest.SENSOR_EXPOSURE_TIME, exp)
                } else {
                    set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, comp)
                    if (idx == evList.lastIndex) {
                        set(CaptureRequest.SENSOR_EXPOSURE_TIME, min(40_000_000L, expRange.upper))
                    }
                }
            }.build()
        }

        session.captureBurst(requests, object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {}
        }, cameraHandler)
    }

    private fun triggerShutterFeedback() {
        actionSound.play(MediaActionSound.SHUTTER_CLICK)
        runOnUiThread {
            shutterFlashView.visibility = View.VISIBLE
            shutterFlashView.alpha = 0.65f
            shutterFlashView.animate().alpha(0f).setDuration(120).withEndAction {
                shutterFlashView.visibility = View.GONE
            }.start()
        }
    }

    private fun updateThumbnail(uri: Uri) {
        lastSavedUri = uri
        CoroutineScope(Dispatchers.IO).launch {
            val opts = BitmapFactory.Options().apply { inSampleSize = 8 }
            val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            withContext(Dispatchers.Main) {
                if (bmp != null) thumbView.setImageBitmap(bmp)
            }
        }
    }

    private fun processBurst(images: List<Image>) {
        runOnUiThread { thumbProgress.visibility = View.VISIBLE }
        updateStatus("⚙ СВЕДЕНИЕ ${images.size}x YUV...")
        val meta = "ISO $manualIso  |  1/${max(1L, 1_000_000_000L / max(1L, manualExposureNs))}s  |  ${yuvSize.width}x${yuvSize.height}"
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val (savedName, uri) = BurstProcessor.processAndSave(applicationContext, images, currentProfile, sensorOrientation, isWatermarkEnabled, meta, isFrontCamera)
                withContext(Dispatchers.Main) {
                    thumbProgress.visibility = View.GONE
                    updateThumbnail(uri)
                    updateStatus("✅ ГОТОВО: $savedName")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    thumbProgress.visibility = View.GONE
                    updateStatus("ERR: ${e.message}")
                }
            }
        }
    }

    private fun processPano(images: List<Image>) {
        runOnUiThread { thumbProgress.visibility = View.VISIBLE }
        updateStatus("⚙ СВЕДЕНИЕ ПАНОРАМЫ...")
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val (savedName, uri) = BurstProcessor.savePanorama(applicationContext, images, currentProfile, sensorOrientation)
                withContext(Dispatchers.Main) {
                    thumbProgress.visibility = View.GONE
                    updateThumbnail(uri)
                    updateStatus("✅ ГОТОВО: $savedName")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    thumbProgress.visibility = View.GONE
                    updateStatus("ERR: ${e.message}")
                }
            }
        }
    }

    private fun startVideoRecording() {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "POVA_VID_${ts}_${currentProfile.label}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/PovaCam")
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
        videoUri = uri
        val pfd = contentResolver.openFileDescriptor(uri, "rw") ?: return

        mediaRecorder = MediaRecorder(this).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setOutputFile(pfd.fileDescriptor)
            setVideoEncodingBitRate(40_000_000)
            setVideoFrameRate(30)
            setVideoSize(1920, 1080)
            setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setOrientationHint(sensorOrientation)
            prepare()
        }

        isRecording = true
        isPaused = false
        recSeconds = 0
        shutterBtn.text = "■ Стоп"
        pauseBtn.visibility = View.VISIBLE
        pauseBtn.text = "⏸ Пауза"
        startPreviewSession()
        actionSound.play(MediaActionSound.START_VIDEO_RECORDING)
        mediaRecorder?.start()
        mainHandler.post(recTimerRunnable)
    }

    private fun togglePauseVideo() {
        if (!isRecording) return
        if (isPaused) {
            mediaRecorder?.resume()
            isPaused = false
            pauseBtn.text = "⏸ Пауза"
        } else {
            mediaRecorder?.pause()
            isPaused = true
            pauseBtn.text = "▶ Далее"
            updateStatus("ПАУЗА ${recSeconds / 60}:${String.format("%02d", recSeconds % 60)}")
        }
    }

    private fun stopVideoRecording() {
        isRecording = false
        isPaused = false
        mainHandler.removeCallbacks(recTimerRunnable)
        try { mediaRecorder?.stop() } catch (_: Exception) {}
        actionSound.play(MediaActionSound.STOP_VIDEO_RECORDING)
        mediaRecorder?.release()
        mediaRecorder = null
        shutterBtn.text = "● Запись"
        pauseBtn.visibility = View.GONE
        startPreviewSession()
        updateStatus("VIDEO SAVED (40 Mbps)")
    }

    private fun updateHudStatus() {
        val mode = when (captureMode) { 1 -> "VIDEO 40M"; 2 -> "PANO"; else -> "${yuvSize.width}x${yuvSize.height}" }
        val extra = if (isNightMode) " | NIGHT" else ""
        updateStatus("$mode$extra | ${currentProfile.label}")
    }

    private fun updateStatus(msg: String) { runOnUiThread { statusText.text = msg } }

    override fun onResume() {
        super.onResume()
        glView.onResume()
        gravitySensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        gyroSensor?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        if (hasPermissions()) {
            initCameraThread()
        }
    }

    override fun onPause() {
        super.onPause()
        glView.onPause()
        sensorManager.unregisterListener(this)
        pendingCameraSwitch = false
        if (isRecording) stopVideoRecording()
        synchronized(burstLock) {
            isCapturingBurst = false
            isPanoCapturing = false
            burstImages.forEach { runCatching { it.close() } }
            burstImages.clear()
        }
        captureSession?.close(); captureSession = null
        cameraDevice?.close(); cameraDevice = null
        imageReader?.close(); imageReader = null
        previewSurface?.release(); previewSurface = null
        renderer.release()
        previewSurfaceTexture = null
        cameraThread?.quitSafely()
        cameraThread = null
        cameraHandler = null
    }

    private fun scanQrFromImage(img: Image) {
        CoroutineScope(Dispatchers.Default).launch {
            var qrText: String? = null
            try {
                val yPlane = img.planes[0]
                val w = img.width
                val h = img.height
                val cropSize = min(w, h) / 2
                val left = (w - cropSize) / 2
                val top = (h - cropSize) / 2
                val data = ByteArray(w * h)
                val buf = yPlane.buffer
                val stride = yPlane.rowStride
                if (stride == w) {
                    buf.rewind()
                    buf.get(data)
                } else {
                    for (r in 0 until h) {
                        buf.position(r * stride)
                        buf.get(data, r * w, w)
                    }
                }
                val source = PlanarYUVLuminanceSource(data, w, h, left, top, cropSize, cropSize, false)
                val bitmap = BinaryBitmap(HybridBinarizer(source))
                qrText = qrReader.decodeWithState(bitmap).text
            } catch (_: Exception) {
            } finally {
                qrReader.reset()
                try { img.close() } catch (_: Exception) {}
                isScanningQr = false
            }
            if (!qrText.isNullOrEmpty()) {
                val text = qrText
                withContext(Dispatchers.Main) { showQrBanner(text) }
            }
        }
    }

    private fun showQrBanner(text: String) {
        qrTextView.text = text
        val isUrl = text.startsWith("http://", ignoreCase = true) || text.startsWith("https://", ignoreCase = true)
        qrActionBtn.text = if (isUrl) "Открыть" else "Копировать"
        qrActionBtn.setOnClickListener {
            if (isUrl) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(text)))
            } else {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("QR", text))
                Toast.makeText(this, "Скопировано", Toast.LENGTH_SHORT).show()
            }
            qrBanner.visibility = View.GONE
        }
        qrBanner.visibility = View.VISIBLE
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type == Sensor.TYPE_GRAVITY) {
            val angle = Math.toDegrees(atan2(event.values[0].toDouble(), event.values[1].toDouble())).toFloat()
            gridView.horizonAngle = angle
            gridView.invalidate()
        } else if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
            val gx = event.values[0]
            val gy = event.values[1]
            val gz = event.values[2]
            currentGyroOmega = kotlin.math.sqrt(gx * gx + gy * gy + gz * gz)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private class GridOverlayView(context: Context) : View(context) {
        var horizonAngle = 0f
        private val paint = Paint().apply { color = Color.argb(65, 255, 255, 255); strokeWidth = 2f }
        private val levelPaint = Paint().apply { strokeWidth = 4f }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            canvas.drawLine(w / 3f, 0f, w / 3f, h, paint)
            canvas.drawLine(w * 2f / 3f, 0f, w * 2f / 3f, h, paint)
            canvas.drawLine(0f, h / 3f, w, h / 3f, paint)
            canvas.drawLine(0f, h * 2f / 3f, w, h * 2f / 3f, paint)

            levelPaint.color = if (abs(horizonAngle) < 1.5f) Color.GREEN else Color.argb(180, 255, 255, 255)
            canvas.save()
            canvas.rotate(-horizonAngle, w / 2f, h / 2f)
            canvas.drawLine(w / 2f - 100f, h / 2f, w / 2f + 100f, h / 2f, levelPaint)
            canvas.restore()
        }
    }
}
