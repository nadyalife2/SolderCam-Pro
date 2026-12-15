package com.soldercam.pro

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.*
import android.hardware.input.InputManager
import android.media.ImageReader
import android.media.MediaRecorder
import android.os.*
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.soldercam.pro.databinding.ActivityMainBinding
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity(), InputManager.InputDeviceListener {

    private lateinit var binding: ActivityMainBinding
    private lateinit var cameraManager: CameraManager
    private lateinit var inputManager: InputManager
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private lateinit var previewRequestBuilder: CaptureRequest.Builder
    private var recordRequestBuilder: CaptureRequest.Builder? = null

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var mainCameraId: String = "0"
    private var cameraCharacteristics: CameraCharacteristics? = null
    private var minFocusDistance: Float = 10.0f
    private var hasFlash = false
    private var isTorchOn = false
    private var isRecording = false
    private var mediaRecorder: MediaRecorder? = null
    private var rawImageReader: ImageReader? = null

    private var isRawSensorMode = true
    private var isAeAwbLocked = false
    private var isCpuBoostEnabled = false
    private var mouseConnected = false
    private val ioExecutor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Автоматический подъем Termux / роутера кластера в фоне при старте приложения
        ClusterNodeManager.autoStartLocalTermuxIfDown(this)

        cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        inputManager = getSystemService(Context.INPUT_SERVICE) as InputManager
        setupListeners()
        setupMouseIntegration()
    }

    private fun setupListeners() {
        // Ползунок ручного микрофокуса
        binding.sliderFocus.addOnChangeListener { _, value, _ ->
            binding.tvFocusLabel.text = String.format("MF: %.2f dpt", value)
            updateManualFocus(value)
        }

        // Подсветка / Фонарик (Torch)
        binding.btnTorch.setOnClickListener {
            toggleTorch()
        }

        // Кнопка включения/выключения чистого сенсора (без шумодава и шарпенинга)
        binding.btnRawProcessing.setOnClickListener {
            isRawSensorMode = !isRawSensorMode
            if (isRawSensorMode) {
                binding.btnRawProcessing.text = "RAW сенсор: ВКЛ"
                binding.btnRawProcessing.setTextColor(getColor(R.color.neon_green))
            } else {
                binding.btnRawProcessing.text = "Сток"
                binding.btnRawProcessing.setTextColor(getColor(R.color.white))
            }
            applySensorSettings()
        }

        // Блокировка экспозиции и баланса белого (припой не меняет цвет)
        binding.btnLockExposure.setOnClickListener {
            toggleAeAwbLock()
        }

        // Съемка несжатого RAW DNG кадра для макро-инспекции
        binding.btnCaptureDng.setOnClickListener {
            captureRawDng()
        }

        // Диагностика аккумулятора OnePlus Nord N10 5G (долгое удержание — сервисное меню Termux)
        binding.btnBatteryDiag.setOnLongClickListener {
            ClusterNodeManager.showCleanTermuxDialog(this)
            true
        }

        binding.btnBatteryDiag.setOnClickListener {
            startActivity(android.content.Intent(this, BatteryDiagnosticsActivity::class.java))
        }

        // Журнал багов, крашей и тестов
        binding.btnBugTracker.setOnClickListener {
            startActivity(android.content.Intent(this, BugTrackerActivity::class.java))
        }

        // Программный переключатель разгона процессора (Helio X20 / Qualcomm)
        setupCpuBoostButton()

        // Кнопка мгновенной деактивации и выгрузки Termux / сервисов кластера
        binding.btnStopCluster.setOnClickListener {
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("🛑 Деактивация Termux & Кластера")
                .setMessage("Выгрузить все фоновые процессы Termux, остановить роутер, вернуть энергосбережение и освободить память?")
                .setPositiveButton("Остановить") { _, _ ->
                    Toast.makeText(this, "⏳ Выгружаю службы Termux...", Toast.LENGTH_SHORT).show()
                    ClusterNodeManager.cleanLocalDevice(this, "clean_stop") { success, msg ->
                        runOnUiThread {
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                }
                .setNegativeButton("Отмена", null)
                .show()
        }

        // Запись видео 30 Mbps
        binding.fabRecord.setOnClickListener {
            toggleRecording()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            binding.btnTorch.tooltipText = "Вкл/Выкл подсветку (или ПКМ на экране)"
            binding.btnRawProcessing.tooltipText = "Отключить шумодав и шарпенинг ISP"
            binding.btnLockExposure.tooltipText = "Зафиксировать экспозицию и баланс белого (или бок. кнопка Вперёд)"
            binding.btnCaptureDng.tooltipText = "Сделать несжатый снимок RAW DNG (или СКМ на экране)"
            binding.fabRecord.tooltipText = "Старт/Стоп записи видео (или бок. кнопка Назад)"
            binding.btnBatteryDiag.tooltipText = "Тест АКБ · Удерживайте для сервисного меню Termux"
            binding.btnCpuBoost.tooltipText = "Вкл/Выкл разгон процессора и снятие троттлинга"
            binding.btnStopCluster.tooltipText = "Быстро выгрузить Termux и службы кластера"
        }
    }

    private fun setupCpuBoostButton() {
        // Инициализируем текущее состояние ядра в фоне
        kotlin.concurrent.thread {
            val active = ClusterNodeManager.isCpuBoostActive()
            runOnUiThread {
                isCpuBoostEnabled = active
                updateCpuBoostButtonUi()
            }
        }

        binding.btnCpuBoost.setOnClickListener {
            val targetState = !isCpuBoostEnabled
            binding.btnCpuBoost.isEnabled = false
            Toast.makeText(this, if (targetState) "🚀 Включаю разгон CPU..." else "❄️ Возвращаю режим Сток...", Toast.LENGTH_SHORT).show()
            ClusterNodeManager.setCpuBoost(targetState) { success, msg ->
                runOnUiThread {
                    binding.btnCpuBoost.isEnabled = true
                    if (success) {
                        isCpuBoostEnabled = targetState
                        updateCpuBoostButtonUi()
                    }
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun updateCpuBoostButtonUi() {
        if (isCpuBoostEnabled) {
            binding.btnCpuBoost.text = "🚀 Разгон: ВКЛ"
            binding.btnCpuBoost.setTextColor(getColor(R.color.neon_green))
        } else {
            binding.btnCpuBoost.text = "❄️ Сток: ЭКО"
            binding.btnCpuBoost.setTextColor(getColor(R.color.white))
        }
    }

    private fun toggleTorch() {
        if (!hasFlash) {
            Toast.makeText(this, "Вспышка недоступна на текущем модуле камеры", Toast.LENGTH_SHORT).show()
            return
        }
        isTorchOn = !isTorchOn
        updateTorchButtonUi()
        applyTorchState()
    }

    private fun updateTorchButtonUi() {
        runOnUiThread {
            if (isTorchOn) {
                binding.btnTorch.text = "Свет: ВКЛ"
                binding.btnTorch.setTextColor(0xFFFFB74D.toInt())
            } else {
                binding.btnTorch.text = "Свет: ВЫКЛ"
                binding.btnTorch.setTextColor(getColor(R.color.white))
            }
        }
    }

    private fun toggleAeAwbLock() {
        isAeAwbLocked = !isAeAwbLocked
        runOnUiThread {
            if (isAeAwbLocked) {
                binding.btnLockExposure.text = "AE/AWB: ЛОК"
                binding.btnLockExposure.setTextColor(getColor(R.color.neon_green))
            } else {
                binding.btnLockExposure.text = "AE/AWB: АВТО"
                binding.btnLockExposure.setTextColor(getColor(R.color.white))
            }
        }
        applyExposureLock()
    }

    private fun toggleRecording() {
        if (isRecording) {
            stopRecording()
        } else {
            startRecording()
        }
    }

    // --- Интеграция USB/Bluetooth мыши (Plug-and-Play) ---

    @SuppressLint("ClickableViewAccessibility")
    private fun setupMouseIntegration() {
        // Колесо мыши и доп. кнопки прямо на области видоискателя (без тряски телефона руками)
        binding.textureView.setOnGenericMotionListener { _, event ->
            handleMouseGenericMotion(event)
        }

        // Отслеживание нажатий кнопок мыши (ПКМ / СКМ / Боковые)
        binding.textureView.setOnTouchListener { _, event ->
            if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
                if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_BUTTON_PRESS) {
                    return@setOnTouchListener handleMouseButtonPress(event.buttonState)
                }
            }
            false
        }

        refreshMousePresence(showToast = false)
    }

    private fun handleMouseGenericMotion(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_MOUSE)) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_SCROLL -> {
                val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                if (vScroll != 0f) {
                    adjustFocusByWheel(vScroll)
                    return true
                }
            }
            MotionEvent.ACTION_BUTTON_PRESS -> {
                return handleMouseButtonPress(event.actionButton)
            }
        }
        return false
    }

    private fun handleMouseButtonPress(buttonMask: Int): Boolean {
        return when {
            (buttonMask and MotionEvent.BUTTON_SECONDARY) != 0 -> {
                toggleTorch()
                true
            }
            (buttonMask and MotionEvent.BUTTON_TERTIARY) != 0 -> {
                captureRawDng()
                true
            }
            (buttonMask and MotionEvent.BUTTON_FORWARD) != 0 -> {
                toggleAeAwbLock()
                true
            }
            (buttonMask and MotionEvent.BUTTON_BACK) != 0 -> {
                toggleRecording()
                true
            }
            else -> false
        }
    }

    private fun adjustFocusByWheel(vScroll: Float) {
        val slider = binding.sliderFocus
        val step = 0.15f
        val newValue = (slider.value + (if (vScroll > 0f) step else -step))
            .coerceIn(slider.valueFrom, slider.valueTo)
        val snapped = (Math.round(newValue / 0.05f) * 0.05f).coerceIn(slider.valueFrom, slider.valueTo)
        if (snapped != slider.value) {
            slider.value = snapped
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Некоторые USB/BT мыши шлют KEYCODE_BACK при нажатии ПКМ или боковой кнопки "Назад"
        if (event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    toggleTorch()
                }
                return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_FORWARD) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    toggleAeAwbLock()
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun hasConnectedMouse(): Boolean {
        return inputManager.inputDeviceIds.any { id ->
            val dev = inputManager.getInputDevice(id) ?: return@any false
            dev.supportsSource(InputDevice.SOURCE_MOUSE) && !dev.isVirtual
        }
    }

    private fun refreshMousePresence(showToast: Boolean) {
        val connected = hasConnectedMouse()
        val changed = connected != mouseConnected
        mouseConnected = connected
        runOnUiThread {
            binding.tvMouseStatus.visibility = if (connected) View.VISIBLE else View.GONE
            if (showToast && changed) {
                val msg = if (connected) {
                    "Мышь подключена: Колесо=Фокус, ПКМ=Свет, СКМ=DNG"
                } else {
                    "Мышь отключена"
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onInputDeviceAdded(deviceId: Int) {
        refreshMousePresence(showToast = true)
    }

    override fun onInputDeviceRemoved(deviceId: Int) {
        refreshMousePresence(showToast = true)
    }

    override fun onInputDeviceChanged(deviceId: Int) {
        refreshMousePresence(showToast = false)
    }

    private fun startBackgroundThread() {
        backgroundThread = HandlerThread("Camera2Background").also { it.start() }
        backgroundHandler = Handler(backgroundThread!!.looper)
    }

    private fun stopBackgroundThread() {
        backgroundThread?.quitSafely()
        try {
            backgroundThread?.join()
            backgroundThread = null
            backgroundHandler = null
        } catch (e: InterruptedException) {
            e.printStackTrace()
        }
    }

    private val surfaceTextureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            openCamera()
        }
        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100) {
            val cameraGranted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (cameraGranted) {
                if (binding.textureView.isAvailable) {
                    openCamera()
                } else {
                    binding.textureView.surfaceTextureListener = surfaceTextureListener
                }
            } else {
                Toast.makeText(this, "Требуется разрешение камеры для работы", Toast.LENGTH_LONG).show()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun openCamera() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO), 100)
            return
        }

        try {
            for (id in cameraManager.cameraIdList) {
                val chars = cameraManager.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    mainCameraId = id
                    cameraCharacteristics = chars
                    minFocusDistance = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 10.0f
                    hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true

                    setupRawReader(chars)

                    runOnUiThread {
                        val maxFocus = if (minFocusDistance > 0f) minFocusDistance else 10.0f
                        binding.sliderFocus.value = 0.0f
                        binding.sliderFocus.valueFrom = 0.0f
                        binding.sliderFocus.valueTo = maxFocus
                        binding.sliderFocus.value = (maxFocus * 0.7f).coerceIn(0f, maxFocus)
                    }
                    break
                }
            }

            cameraManager.openCamera(mainCameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    startPreviewSession()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                }
            }, backgroundHandler)

        } catch (e: Exception) {
            Log.e("SolderCam", "Ошибка открытия камеры: ${e.message}")
        }
    }

    private fun setupRawReader(chars: CameraCharacteristics) {
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val rawSizes = map?.getOutputSizes(ImageFormat.RAW_SENSOR)
        if (!rawSizes.isNullOrEmpty()) {
            val safeRawSize = rawSizes.filter { it.width * it.height <= 16_000_000 }.maxByOrNull { it.width * it.height }
                ?: rawSizes.minByOrNull { it.width * it.height }
                ?: rawSizes[0]
            rawImageReader = ImageReader.newInstance(
                safeRawSize.width,
                safeRawSize.height,
                ImageFormat.RAW_SENSOR,
                1
            )
            rawImageReader?.setOnImageAvailableListener({ reader ->
                val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                ioExecutor.execute {
                    saveDng(image)
                }
            }, backgroundHandler)
        }
    }

    private fun startPreviewSession() {
        val texture = binding.textureView.surfaceTexture ?: return
        texture.setDefaultBufferSize(1920, 1080)
        val previewSurface = Surface(texture)

        try {
            recordRequestBuilder = null
            previewRequestBuilder = cameraDevice!!.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW)
            previewRequestBuilder.addTarget(previewSurface)

            applyCommonRequestParams(previewRequestBuilder)

            val surfaces = mutableListOf(previewSurface)
            rawImageReader?.surface?.let { surfaces.add(it) }

            cameraDevice!!.createCaptureSession(
                surfaces,
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        captureSession = session
                        applyRepeating()
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        Log.e("SolderCam", "Конфигурация превью завершилась ошибкой")
                    }
                },
                backgroundHandler
            )
        } catch (e: Exception) {
            Log.e("SolderCam", "Ошибка создания сессии", e)
        }
    }

    private fun applyCommonRequestParams(builder: CaptureRequest.Builder) {
        if (isRawSensorMode) {
            builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_OFF)
            builder.set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
            builder.set(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_FAST)
        } else {
            builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_HIGH_QUALITY)
        }
        builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
        builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, binding.sliderFocus.value)
        builder.set(CaptureRequest.CONTROL_AE_LOCK, isAeAwbLocked)
        builder.set(CaptureRequest.CONTROL_AWB_LOCK, isAeAwbLocked)
        if (hasFlash) {
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (isTorchOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
        }
    }

    private fun activeBuilder(): CaptureRequest.Builder? {
        return if (isRecording && recordRequestBuilder != null) {
            recordRequestBuilder
        } else if (::previewRequestBuilder.isInitialized) {
            previewRequestBuilder
        } else {
            null
        }
    }

    private fun applySensorSettings() {
        val builder = activeBuilder() ?: return
        if (isRawSensorMode) {
            // Отключаем размытие/шумодав ISP процессора Qualcomm
            builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_OFF)
            // Отключаем ореолы искусственного шарпенинга
            builder.set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
            // Ровная тональная кривая (без клиппинга бликов от припоя)
            builder.set(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_FAST)
        } else {
            builder.set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_HIGH_QUALITY)
            builder.set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_HIGH_QUALITY)
        }
        applyRepeating()
    }

    private fun updateManualFocus(focusDistance: Float) {
        val builder = activeBuilder() ?: return
        builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
        builder.set(CaptureRequest.LENS_FOCUS_DISTANCE, focusDistance)
        applyRepeating()
    }

    private fun applyExposureLock() {
        val builder = activeBuilder() ?: return
        builder.set(CaptureRequest.CONTROL_AE_LOCK, isAeAwbLocked)
        builder.set(CaptureRequest.CONTROL_AWB_LOCK, isAeAwbLocked)
        applyRepeating()
    }

    private fun applyTorchState() {
        val builder = activeBuilder() ?: return
        if (hasFlash) {
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (isTorchOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
            applyRepeating()
        }
    }

    private fun applyRepeating() {
        val session = captureSession ?: return
        val builder = activeBuilder() ?: return
        try {
            session.setRepeatingRequest(builder.build(), null, backgroundHandler)
            BugTracker.currentCameraInfo = "OV64B активна | Фокус: ${String.format("%.2f", binding.sliderFocus.value)} dpt | Свет: $isTorchOn | Сенсор: $isRawSensorMode | AE/AWB Lock: $isAeAwbLocked"
        } catch (e: Exception) {
            Log.e("SolderCam", "Ошибка обновления запроса", e)
        }
    }

    private fun captureRawDng() {
        val device = cameraDevice ?: return
        val readerSurface = rawImageReader?.surface ?: run {
            Toast.makeText(this, "RAW формат не поддерживается данным потоком", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val captureBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE)
            captureBuilder.addTarget(readerSurface)
            captureBuilder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            captureBuilder.set(CaptureRequest.LENS_FOCUS_DISTANCE, binding.sliderFocus.value)

            captureSession?.capture(captureBuilder.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    session: CameraCaptureSession,
                    request: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    lastCaptureResult = result
                }
            }, backgroundHandler)

            Toast.makeText(this, "Снимок RAW сохранен!", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Log.e("SolderCam", "Ошибка съемки RAW", e)
        }
    }

    private var lastCaptureResult: TotalCaptureResult? = null

    private fun saveDng(image: android.media.Image) {
        val result = lastCaptureResult
        val chars = cameraCharacteristics
        if (result == null || chars == null) {
            image.close()
            return
        }

        try {
            val targetDir = getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: filesDir
            val dngFile = File(targetDir, "SOLDER_${System.currentTimeMillis()}.dng")
            val dngCreator = DngCreator(chars, result)
            dngCreator.use { creator ->
                FileOutputStream(dngFile).use { outStream ->
                    creator.writeImage(outStream, image)
                }
            }
            Log.d("SolderCam", "DNG сохранен: ${dngFile.absolutePath}")
            runOnUiThread {
                Toast.makeText(this, "RAW сохранен: ${dngFile.name}", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Log.e("SolderCam", "Ошибка записи DNG", e)
        } finally {
            image.close()
        }
    }

    private fun startRecording() {
        try {
            val moviesDir = getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir
            val videoFile = File(moviesDir, "SOLDER_${System.currentTimeMillis()}.mp4")
            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(videoFile.absolutePath)
                setVideoEncodingBitRate(30_000_000) // 30 Mbps
                setVideoFrameRate(30)
                setVideoSize(1920, 1080)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                prepare()
            }

            val recorderSurface = mediaRecorder?.surface
            val texture = binding.textureView.surfaceTexture
            if (recorderSurface != null && texture != null && cameraDevice != null) {
                val previewSurface = Surface(texture)
                val surfaces = listOf(previewSurface, recorderSurface)

                cameraDevice?.createCaptureSession(surfaces, object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        captureSession = session
                        try {
                            val recordRequest = cameraDevice?.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)?.apply {
                                addTarget(previewSurface)
                                addTarget(recorderSurface)
                                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                                applyCommonRequestParams(this)
                            }
                            recordRequestBuilder = recordRequest
                            recordRequest?.let { session.setRepeatingRequest(it.build(), null, backgroundHandler) }
                            mediaRecorder?.start()
                            isRecording = true
                            runOnUiThread {
                                binding.tvStatus.text = "REC\n30 Mbps"
                                binding.fabRecord.setImageResource(android.R.drawable.ic_media_pause)
                                Toast.makeText(this@MainActivity, "Запись запущена", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Exception) {
                            Log.e("SolderCam", "Ошибка запуска записи", e)
                            stopRecording()
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        runOnUiThread {
                            Toast.makeText(this@MainActivity, "Ошибка конфигурации видеопотока", Toast.LENGTH_SHORT).show()
                        }
                    }
                }, backgroundHandler)
            }
        } catch (e: Exception) {
            Log.e("SolderCam", "Ошибка MediaRecorder", e)
            Toast.makeText(this, "Сбой записи: ${e.message}", Toast.LENGTH_SHORT).show()
            isRecording = false
        }
    }

    private fun stopRecording() {
        if (!isRecording && mediaRecorder == null) return
        try {
            mediaRecorder?.apply {
                try {
                    stop()
                } catch (e: Exception) {
                    Log.w("SolderCam", "Исключение при остановке MediaRecorder: ${e.message}")
                }
                reset()
                release()
            }
            mediaRecorder = null
            startPreviewSession()
        } catch (e: Exception) {
            Log.e("SolderCam", "Сбой освобождения рекордера", e)
        } finally {
            isRecording = false
            runOnUiThread {
                binding.tvStatus.text = "СТОП\nГотов"
                binding.fabRecord.setImageResource(android.R.drawable.ic_media_play)
                Toast.makeText(this, "Видео сохранено в папку Movies", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        inputManager.registerInputDeviceListener(this, null)
        refreshMousePresence(showToast = false)
        startBackgroundThread()
        if (binding.textureView.isAvailable) {
            openCamera()
        } else {
            binding.textureView.surfaceTextureListener = surfaceTextureListener
        }
    }

    override fun onPause() {
        inputManager.unregisterInputDeviceListener(this)
        if (isTorchOn) {
            isTorchOn = false
            updateTorchButtonUi()
        }
        if (isRecording) {
            stopRecording()
        }
        recordRequestBuilder = null
        captureSession?.close()
        captureSession = null
        cameraDevice?.close()
        cameraDevice = null
        rawImageReader?.close()
        rawImageReader = null
        stopBackgroundThread()
        super.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        ioExecutor.shutdown()
    }
}
