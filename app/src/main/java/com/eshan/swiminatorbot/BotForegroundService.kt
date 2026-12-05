package com.eshan.swiminatorbot

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BotForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "swiminator_bot_channel"
        const val NOTIF_ID = 101
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val EXTRA_START_STEP = "start_step"
        const val EXTRA_TAKE_PROFIT = "take_profit"
        const val EXTRA_STOP_LOSS = "stop_loss"
        const val EXTRA_DRY_RUN = "dry_run"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var botJob: Job? = null

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private var calibOverlayView: View? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var screenWidth = 1280
    private var screenHeight = 720
    private var screenDensity = 320

    private val engine = MartingaleEngine()
    private var isRunning = false
    private var dryRun = false
    private var startStep = 1

    private lateinit var tvStats: TextView
    private lateinit var tvLog: TextView
    private lateinit var btnStartPause: Button

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        updateScreenMetrics()
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification("Floating controller active"))
        showOverlayController()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent != null) {
            startStep = intent.getIntExtra(EXTRA_START_STEP, 1)
            dryRun = intent.getBooleanExtra(EXTRA_DRY_RUN, false)
            val tp = intent.getDoubleExtra(EXTRA_TAKE_PROFIT, Double.NaN)
            val sl = intent.getDoubleExtra(EXTRA_STOP_LOSS, Double.NaN)
            engine.takeProfit = if (tp.isNaN()) null else tp
            engine.stopLoss = if (sl.isNaN()) null else sl
            engine.resetSession(startStep)

            val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(EXTRA_RESULT_DATA)
            }

            if (resultCode == Activity.RESULT_OK && resultData != null) {
                setupMediaProjection(resultCode, resultData)
            }
            refreshOverlayUi("Ready (${if (dryRun) "DRY RUN" else "LIVE"})")
        }
        return START_NOT_STICKY
    }

    private fun updateScreenMetrics() {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        screenDensity = metrics.densityDpi
    }

    private fun setupMediaProjection(resultCode: Int, data: Intent) {
        val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection?.stop()
        virtualDisplay?.release()
        imageReader?.close()

        mediaProjection = mpManager.getMediaProjection(resultCode, data)
        imageReader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "SwiminatorCapture",
            screenWidth,
            screenHeight,
            screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            null
        )
    }

    private fun captureFrame(): Bitmap? {
        val image = imageReader?.acquireLatestImage() ?: return null
        return try {
            val planes = image.planes
            val buffer = planes[0].buffer
            val pixelStride = planes[0].pixelStride
            val rowStride = planes[0].rowStride
            val rowPadding = rowStride - pixelStride * screenWidth

            val rawBitmap = Bitmap.createBitmap(
                screenWidth + rowPadding / pixelStride,
                screenHeight,
                Bitmap.Config.ARGB_8888
            )
            rawBitmap.copyPixelsFromBuffer(buffer)
            if (rowPadding == 0) {
                rawBitmap
            } else {
                val cropped = Bitmap.createBitmap(rawBitmap, 0, 0, screenWidth, screenHeight)
                rawBitmap.recycle()
                cropped
            }
        } catch (e: Exception) {
            null
        } finally {
            image.close()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOverlayController() {
        val inflater = LayoutInflater.from(this)
        overlayView = inflater.inflate(R.layout.overlay_controller, null)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 30
            y = 120
        }

        val root = overlayView!!
        tvStats = root.findViewById(R.id.tvOverlayStats)
        tvLog = root.findViewById(R.id.tvOverlayLog)
        btnStartPause = root.findViewById(R.id.btnOverlayStartPause)
        val btnCalibrate = root.findViewById<Button>(R.id.btnOverlayCalibrate)
        val btnReset = root.findViewById<Button>(R.id.btnOverlayReset)
        val btnClose = root.findViewById<TextView>(R.id.btnOverlayClose)
        val dragHandle = root.findViewById<TextView>(R.id.tvDragHandle)

        // Draggable floating window
        var initX = 0
        var initY = 0
        var initTouchX = 0f
        var initTouchY = 0f
        dragHandle.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    initTouchX = event.rawX
                    initTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (event.rawX - initTouchX).toInt()
                    params.y = initY + (event.rawY - initTouchY).toInt()
                    windowManager.updateViewLayout(root, params)
                    true
                }
                else -> false
            }
        }

        btnStartPause.setOnClickListener {
            if (isRunning) {
                stopBotLoop("Paused by user")
            } else {
                startBotLoop()
            }
        }

        btnCalibrate.setOnClickListener {
            if (isRunning) stopBotLoop("Paused for calibration")
            startInteractiveCalibration()
        }

        btnReset.setOnClickListener {
            stopBotLoop("Reset to Step $startStep")
            engine.resetSession(startStep)
            refreshOverlayUi("Reset complete")
        }

        btnClose.setOnClickListener {
            stopSelf()
        }

        windowManager.addView(root, params)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun startInteractiveCalibration() {
        if (calibOverlayView != null) return
        updateScreenMetrics()

        val prompts = listOf(
            "Step 1/8: Tap Box 1 (Top-Left) AMOUNT INPUT box",
            "Step 2/8: Tap Box 1 (Top-Left) BET NOW button",
            "Step 3/8: Tap Box 2 (Top-Right) AMOUNT INPUT box",
            "Step 4/8: Tap Box 2 (Top-Right) BET NOW button",
            "Step 5/8: Tap Box 3 (Bottom-Left) AMOUNT INPUT box",
            "Step 6/8: Tap Box 3 (Bottom-Left) BET NOW button",
            "Step 7/8: Tap Box 4 (Bottom-Right) AMOUNT INPUT box",
            "Step 8/8: Tap Box 4 (Bottom-Right) BET NOW button"
        )
        val taps = mutableListOf<Pair<Int, Int>>()

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val fullParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )

        val banner = TextView(this).apply {
            setBackgroundColor(Color.parseColor("#88000000"))
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 18f
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            setPadding(24, 60, 24, 24)
            text = prompts[0]
        }

        banner.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                val tx = event.rawX.toInt()
                val ty = event.rawY.toInt()
                taps.add(tx to ty)

                if (taps.size < prompts.size) {
                    banner.text = prompts[taps.size]
                } else {
                    val boxes = (0 until 4).map { idx ->
                        val inPt = taps[idx * 2]
                        val btnPt = taps[idx * 2 + 1]
                        CalibrationStore.buildBoxFromTapPoints(
                            boxId = idx + 1,
                            inputX = inPt.first,
                            inputY = inPt.second,
                            buttonX = btnPt.first,
                            buttonY = btnPt.second,
                            screenWidth = screenWidth,
                            screenHeight = screenHeight
                        )
                    }
                    CalibrationStore.save(this, boxes)
                    windowManager.removeView(banner)
                    calibOverlayView = null
                    refreshOverlayUi("Calibration saved (4 boxes)!")
                    Toast.makeText(this, "All 4 boxes calibrated!", Toast.LENGTH_SHORT).show()
                }
                true
            } else {
                false
            }
        }

        calibOverlayView = banner
        windowManager.addView(banner, fullParams)
    }

    private fun startBotLoop() {
        val boxes = CalibrationStore.load(this)
        if (boxes == null || boxes.size != 4) {
            refreshOverlayUi("Please tap CALIBRATE first!")
            return
        }
        val accService = BotAccessibilityService.instance
        if (accService == null && !dryRun) {
            refreshOverlayUi("Enable Accessibility Service first!")
            return
        }
        if (imageReader == null) {
            refreshOverlayUi("Screen capture not active. Restart app.")
            return
        }

        isRunning = true
        btnStartPause.text = "PAUSE"
        btnStartPause.setBackgroundColor(Color.parseColor("#DC2626"))

        botJob = serviceScope.launch {
            val lastTypedAmounts = mutableMapOf<Int, Double>()

            while (isActive && isRunning && !engine.stopped) {
                val stepNum = engine.currentStepNumber
                val totalBet = engine.currentBet
                val allocations = engine.currentAllocations()
                val boxesUsed = boxes.take(allocations.size)

                refreshOverlayUi("Waiting BET NOW | Boxes: $allocations")

                // 1. Wait until all required boxes show blue BET NOW
                while (isActive && isRunning) {
                    val frame = captureFrame()
                    if (frame != null) {
                        val allReady = boxesUsed.all { VisionDetector.isBoxBetNow(frame, it) }
                        frame.recycle()
                        if (allReady) break
                    }
                    delay(60L)
                }
                if (!isActive || !isRunning) break

                // 2. Type amounts & tap BET NOW
                if (!dryRun && accService != null) {
                    var inputSuccess = true
                    for ((box, amt) in boxesUsed.zip(allocations)) {
                        if (lastTypedAmounts[box.boxId] == amt) continue
                        val ok = accService.setBoxAmount(box, amt)
                        if (!ok) {
                            inputSuccess = false
                            break
                        }
                        lastTypedAmounts[box.boxId] = amt
                    }
                    if (!inputSuccess) {
                        lastTypedAmounts.clear()
                        refreshOverlayUi("Input failed, retrying...")
                        delay(400L)
                        continue
                    }

                    for (box in boxesUsed) {
                        accService.tap(box.buttonX, box.buttonY, 35L)
                        if (boxesUsed.size > 1) delay(40L)
                    }

                    // Confirm Box 1 accepted bet
                    var accepted = false
                    val deadline = System.currentTimeMillis() + 2500L
                    while (System.currentTimeMillis() < deadline && isActive && isRunning) {
                        val chk = captureFrame()
                        if (chk != null) {
                            val leftBetNow = !VisionDetector.isBoxBetNow(chk, boxesUsed[0])
                            chk.recycle()
                            if (leftBetNow) {
                                accepted = true
                                break
                            }
                        }
                        delay(60L)
                    }
                    if (!accepted) {
                        lastTypedAmounts.clear()
                        refreshOverlayUi("Bet missed window, retrying...")
                        delay(250L)
                        continue
                    }
                    refreshOverlayUi("Bet placed ($totalBet)! Watching round...")
                } else {
                    refreshOverlayUi("[DRY-RUN] Simulated bet $allocations")
                    delay(1200L)
                }

                // 3. Monitor round until boxes return to blue BET NOW
                var redLossSeen = false
                var wonSeen = false
                val roundStart = System.currentTimeMillis()

                while (isActive && isRunning && (System.currentTimeMillis() - roundStart) < 180_000L) {
                    val live = captureFrame()
                    if (live != null) {
                        if (boxesUsed.any { VisionDetector.isBoxSwamAwayRed(live, it) }) {
                            if (!redLossSeen) {
                                redLossSeen = true
                                refreshOverlayUi("SWAM AWAY! (Loss detected)")
                            }
                        }
                        if (boxesUsed.any { VisionDetector.isBoxYouWon(live, it) }) {
                            if (!wonSeen) {
                                wonSeen = true
                                refreshOverlayUi("YOU WON banner detected!")
                            }
                        }
                        val finished = (System.currentTimeMillis() - roundStart) > 900L &&
                                boxesUsed.all { VisionDetector.isBoxBetNow(live, it) }
                        live.recycle()
                        if (finished) break
                    }
                    delay(60L)
                }
                if (!isActive || !isRunning) break

                // 4. Record outcome (same rule: Red SWAM AWAY => LOSS; otherwise => WIN)
                val isWin = !redLossSeen
                if (isWin) {
                    engine.recordWin(5.0)
                    appendCsvLog(engine.totalRounds, stepNum, totalBet, allocations, "WIN", engine.netProfit)
                    refreshOverlayUi("WIN! Reset -> Step 1 ($1)")
                } else {
                    engine.recordLoss()
                    appendCsvLog(engine.totalRounds, stepNum, totalBet, allocations, "LOSS", engine.netProfit)
                    if (engine.stopped) {
                        stopBotLoop(engine.stopReason)
                        break
                    } else {
                        refreshOverlayUi("LOSS! Next -> Step ${engine.currentStepNumber} ($${engine.currentBet})")
                    }
                }
            }
        }
    }

    private fun stopBotLoop(reason: String) {
        isRunning = false
        botJob?.cancel()
        serviceScope.launch(Dispatchers.Main) {
            btnStartPause.text = "START"
            btnStartPause.setBackgroundColor(Color.parseColor("#16A34A"))
            refreshOverlayUi(reason)
        }
    }

    private fun refreshOverlayUi(logMsg: String) {
        serviceScope.launch(Dispatchers.Main) {
            if (::tvStats.isInitialized) {
                val sign = if (engine.netProfit >= 0) "+" else ""
                tvStats.text = "R:${engine.totalRounds} | Step ${engine.currentStepNumber}/${engine.steps.size} ($${engine.currentBet.toInt()}) | Net: $sign$${engine.netProfit}"
                tvLog.text = logMsg
            }
        }
    }

    private fun appendCsvLog(
        round: Int,
        step: Int,
        bet: Double,
        allocs: List<Double>,
        result: String,
        net: Double
    ) {
        try {
            val dir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: filesDir
            val file = File(dir, "trades_log.csv")
            if (!file.exists()) {
                file.appendText("timestamp,round,step,total_bet,allocations,result,net_profit,mode" + System.lineSeparator())
            }
            val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val allocStr = allocs.joinToString("+") { it.toInt().toString() }
            val mode = if (dryRun) "DRY_RUN" else "LIVE"
            file.appendText("$ts,$round,$step,$bet,$allocStr,$result,$net,$mode" + System.lineSeparator())
        } catch (_: Exception) {
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Swiminator Bot Service",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Swiminator Auto-Trade Bot")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        isRunning = false
        botJob?.cancel()
        serviceScope.cancel()
        mediaProjection?.stop()
        virtualDisplay?.release()
        imageReader?.close()
        overlayView?.let { windowManager.removeView(it) }
        calibOverlayView?.let { windowManager.removeView(it) }
        super.onDestroy()
    }
}
