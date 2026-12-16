package com.uprasenjeet.logpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapShader
import androidx.core.graphics.createBitmap
import androidx.core.graphics.set
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.util.TypedValue
import android.view.Choreographer
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import androidx.core.content.edit
import androidx.core.net.toUri
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.random.Random

class LogWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine {
        return LogEngine()
    }

    data class DisplayLine(
        val level: Char,
        val text: String,
        val isHighlighted: Boolean = false,
        val tagColor: Int = Color.WHITE,
        val prefix: String? = null,
        val message: String? = null,
        val prefixWidth: Float = 0f
    )

    inner class LogEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {

        private val logStreamer = LogStreamer(applicationContext)
        private val handler = Handler(Looper.getMainLooper())
        private val fontLoaderExecutor = Executors.newSingleThreadExecutor()
        private val fontLoadGeneration = AtomicInteger(0)
        private val timeFormatter = SimpleDateFormat("HH:mm:ss", Locale.US)
        private val reusableDate = Date()
        private var lastTimeSec = -1L
        private var cachedTimeStr = ""

        private var isVisible = false
        private var lastUpdateTimeNanos = 0L
        private var isPaused = false
        private lateinit var gestureDetector: GestureDetector

        // Shared preferences for customization
        private lateinit var prefs: SharedPreferences

        // Rendering configuration (loaded from prefs)
        private var theme = "matrix" // "matrix" or "colorful"
        private var matrixColor = "green" // "green", "red", "amber", "blue"
        private var highlightKeyword = ""
        private var isBatterySaverEnabled = true
        private var textSizeSp = 12f
        private var scrollSpeedMultiplier = 1.0f
        private var isMatrixRainEnabled = true
        private var showTimestamp = true
        private var isCrtEnabled = false
        private var customFontUri = ""
        private var isHapticsEnabled = true

        // Cached preference filter
        private var filterSpec = LogFilterSpec()

        // Cache for Matrix Rain trail colors
        private var cachedTrailMatrixColor: String? = null
        private lateinit var trailColors: IntArray

        // Battery / Power saving / Thermal states
        private var isBatteryLow = false
        private var isBatterySaverMode = false
        @Volatile
        private var isThermalThrottled = false
        private var isBatteryLowOrSaving = false
        private var cachedPowerManager: PowerManager? = null
        private var thermalListener: Any? = null

        // Theme colors for Matrix mode
        private var colorPrimary = Color.rgb(0, 235, 0)       // Main text color
        private var colorTrail = Color.rgb(0, 180, 0)        // Digital rain trail
        private var colorHighlight = Color.rgb(210, 255, 210)  // Highlight / Head color

        // Reusable Paints
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        private val rainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        private val scanlinePaint = Paint()
        private var crtBitmap: Bitmap? = null
        private val bannerBgPaint = Paint().apply {
            color = Color.argb(200, 15, 15, 15)
        }
        private val bannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 170, 0)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        // Cached paused banner text (refreshed at most once per second)
        private var cachedPausedBanner = "[PAUSED - DOUBLE TAP TO RESUME]"
        private var lastBannerUpdateMs = 0L

        // Cached Vibrator service & haptic rate limiting
        private var cachedVibrator: Vibrator? = null
        private var lastHapticTimeMs = 0L

        // Font Caching State
        private var lastLoadedFontUri: String? = null

        // Batched log intake queue
        private val pendingLogs = ConcurrentLinkedQueue<LogLine>()
        private val hasPendingDrain = AtomicBoolean(false)
        private val drainLogsRunnable = object : Runnable {
            override fun run() {
                hasPendingDrain.set(false)
                var addedAny = false
                var highestHapticLevel = ' '
                var processed = 0
                while (processed < 256) {
                    val log = pendingLogs.poll() ?: break
                    processed++
                    if (passesFilter(log)) {
                        when (log.level) {
                            'F', 'A' -> highestHapticLevel = 'F'
                            'E' -> if (highestHapticLevel != 'F') highestHapticLevel = 'E'
                            'W' -> if (highestHapticLevel == ' ') highestHapticLevel = 'W'
                        }
                        appendWrappedLog(log)
                        addedAny = true
                    }
                }
                if (!pendingLogs.isEmpty() && hasPendingDrain.compareAndSet(false, true)) {
                    handler.post(this)
                }
                if (addedAny) {
                    trimDisplayLines()
                    if (highestHapticLevel != ' ') {
                        triggerHapticAlert(highestHapticLevel)
                    }
                    if (!isPaused) {
                        targetScrollY = computeBottomScrollY()
                        if (isVisible) {
                            startAnimationIfNeeded()
                        } else {
                            currentScrollY = targetScrollY
                        }
                    }
                }
            }
        }

        // Auto-Resume Timer (10 seconds)
        private val autoResumeRunnable = Runnable {
            if (isPaused) {
                isPaused = false
                targetScrollY = computeBottomScrollY()
                startAnimationIfNeeded()
            }
        }

        private fun scheduleAutoResume() {
            handler.removeCallbacks(autoResumeRunnable)
            if (isPaused) {
                handler.postDelayed(autoResumeRunnable, 10_000L)
            }
        }

        // Screen dimensions & calculations
        private var screenWidth = 0
        private var screenHeight = 0
        private var maxCharsPerLine = 40
        private var lineHeight = 0f
        private var charWidth = 0f

        // Log buffers
        private val maxDisplayLines = 1000
        private val displayLines = ArrayDeque<DisplayLine>(maxDisplayLines + 16)

        // Smooth scrolling state
        private var currentScrollY = 0f
        private var targetScrollY = 0f

        // Matrix digital rain state
        private var numRainColumns = 0
        private lateinit var rainY: FloatArray
        private lateinit var rainSpeeds: FloatArray
        private lateinit var rainChars: Array<CharArray>
        private val random = Random(System.currentTimeMillis())

        // BroadcastReceiver to monitor battery and power saver modes
        private val powerReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_BATTERY_CHANGED -> updateBatteryStatus(intent)
                    PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> checkBatterySaverState()
                }
            }
        }

        private fun updateBatteryStatus(intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val pct = if (scale > 0) (level * 100f / scale) else 100f
            isBatteryLow = pct <= 20f
            checkBatterySaverState()
        }

        private var isAnimating = false
        private var lastDrawTimeNanos = -1L

        private val frameCallback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!isVisible || !isAnimating) {
                    isAnimating = false
                    updateFrameRate(0f)
                    return
                }

                val targetDelayNanos = if (isBatteryLowOrSaving) 32_000_000L else 15_000_000L
                val elapsedSinceDraw = if (lastDrawTimeNanos < 0L) targetDelayNanos else frameTimeNanos - lastDrawTimeNanos

                if (elapsedSinceDraw >= targetDelayNanos) {
                    lastDrawTimeNanos = frameTimeNanos
                    try {
                        updatePhysics(frameTimeNanos)
                        drawFrame(frameTimeNanos)
                    } catch (e: Exception) {
                        Log.e("LogWallpaper", "Error in frame loop", e)
                    }
                }

                if (isVisible && isAnimating) {
                    val remainingMs = ((targetDelayNanos - (frameTimeNanos - lastDrawTimeNanos)) / 1_000_000L).coerceAtLeast(0L)
                    if (remainingMs > 8L) {
                        Choreographer.getInstance().postFrameCallbackDelayed(this, remainingMs - 4L)
                    } else {
                        Choreographer.getInstance().postFrameCallback(this)
                    }
                } else {
                    updateFrameRate(0f)
                }
            }
        }

        private fun computeBottomScrollY(): Float {
            val bottomMargin = lineHeight * 2
            val totalHeight = displayLines.size * lineHeight
            return maxOf(0f, totalHeight - screenHeight + bottomMargin)
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)

            cachedVibrator = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = this@LogWallpaperService.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vm?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    this@LogWallpaperService.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
            } catch (e: Exception) {
                null
            }

            cachedPowerManager = this@LogWallpaperService.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cachedPowerManager?.let { pm ->
                    isThermalThrottled = pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
                    val listener = PowerManager.OnThermalStatusChangedListener { status ->
                        val throttled = status >= PowerManager.THERMAL_STATUS_SEVERE
                        if (throttled != isThermalThrottled) {
                            isThermalThrottled = throttled
                            checkBatterySaverState()
                        }
                    }
                    thermalListener = listener
                    pm.addThermalStatusListener({ runnable -> handler.post(runnable) }, listener)
                }
            }

            gestureDetector = GestureDetector(this@LogWallpaperService, object : GestureDetector.SimpleOnGestureListener() {
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    isPaused = !isPaused
                    if (!isPaused) {
                        handler.removeCallbacks(autoResumeRunnable)
                        targetScrollY = computeBottomScrollY()
                    } else {
                        lastBannerUpdateMs = 0L
                        targetScrollY = currentScrollY
                        scheduleAutoResume()
                    }
                    startAnimationIfNeeded()
                    return true
                }

                override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                    val maxScroll = computeBottomScrollY()
                    targetScrollY = (targetScrollY + distanceY).coerceIn(0f, maxScroll)
                    currentScrollY = targetScrollY
                    if (!isPaused) {
                        lastBannerUpdateMs = 0L
                    }
                    isPaused = true
                    scheduleAutoResume()
                    startAnimationIfNeeded()
                    return true
                }
            })

            prefs = this@LogWallpaperService.getSharedPreferences("${this@LogWallpaperService.packageName}_preferences", Context.MODE_PRIVATE)
            prefs.registerOnSharedPreferenceChangeListener(this)
            loadPreferences()

            logStreamer.onLogAdded = { logLine ->
                pendingLogs.add(logLine)
                if (hasPendingDrain.compareAndSet(false, true)) {
                    handler.post(drainLogsRunnable)
                }
            }

            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
            }
            val stickyBattery = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                this@LogWallpaperService.registerReceiver(powerReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                this@LogWallpaperService.registerReceiver(powerReceiver, filter)
            }
            updateBatteryStatus(stickyBattery)
        }

        override fun onTouchEvent(event: MotionEvent) {
            super.onTouchEvent(event)
            gestureDetector.onTouchEvent(event)
        }

        override fun onDestroy() {
            super.onDestroy()
            prefs.unregisterOnSharedPreferenceChangeListener(this)
            try {
                this@LogWallpaperService.unregisterReceiver(powerReceiver)
            } catch (e: Exception) {
                // ignore
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val listener = thermalListener as? PowerManager.OnThermalStatusChangedListener
                if (listener != null) {
                    try {
                        cachedPowerManager?.removeThermalStatusListener(listener)
                    } catch (e: Exception) {
                        // ignore
                    }
                }
                thermalListener = null
            }
            isAnimating = false
            handler.removeCallbacksAndMessages(null)
            pendingLogs.clear()
            hasPendingDrain.set(false)
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            logStreamer.onLogAdded = null
            logStreamer.stop()
            fontLoaderExecutor.shutdownNow()
            crtBitmap?.recycle()
            crtBitmap = null
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.isVisible = visible
            if (visible) {
                lastUpdateTimeNanos = -1L
                lastDrawTimeNanos = -1L
                logStreamer.start()

                if (displayLines.isEmpty()) {
                    syncLogs()
                }
                if (isPaused) {
                    scheduleAutoResume()
                }

                startAnimationIfNeeded()
            } else {
                isAnimating = false
                handler.removeCallbacks(autoResumeRunnable)
                Choreographer.getInstance().removeFrameCallback(frameCallback)
                updateFrameRate(0f)
                logStreamer.stop()
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            screenWidth = width
            screenHeight = height

            if (isVisible) {
                updateFrameRate()
            } else {
                updateFrameRate(0f)
            }
            recalculateLayout()
            initializeMatrixRain()

            if (isVisible) {
                startAnimationIfNeeded()
            }
        }

        private fun startAnimationIfNeeded() {
            if (isVisible && !isAnimating) {
                isAnimating = true
                lastUpdateTimeNanos = -1L
                lastDrawTimeNanos = -1L
                updateFrameRate()
                Choreographer.getInstance().postFrameCallback(frameCallback)
            }
        }

        private fun checkBatterySaverState() {
            val pm = cachedPowerManager ?: (this@LogWallpaperService.getSystemService(Context.POWER_SERVICE) as? PowerManager)
                ?.also { cachedPowerManager = it }
            isBatterySaverMode = pm?.isPowerSaveMode == true

            val newState = ((isBatteryLow || isBatterySaverMode) && isBatterySaverEnabled) || isThermalThrottled
            if (newState != isBatteryLowOrSaving) {
                isBatteryLowOrSaving = newState
                if (isAnimating) {
                    updateFrameRate()
                }
            }
        }

        private fun updateFrameRate(overrideRate: Float? = null) {
            val rate = overrideRate ?: if (isBatteryLowOrSaving) 30f else 60f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    surfaceHolder.surface.setFrameRate(rate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                } catch (e: Exception) {
                    // ignore
                }
            }
        }

        private fun applyTypeface(base: Typeface, bold: Typeface) {
            textPaint.typeface = base
            rainPaint.typeface = base
            bannerPaint.typeface = bold
        }

        private fun applyDefaultTypeface() {
            applyTypeface(
                Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL),
                Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            )
        }

        private fun clearStaleCustomFontUri(failedUri: String) {
            if (customFontUri == failedUri) {
                customFontUri = ""
                lastLoadedFontUri = ""
                prefs.edit { remove("key_custom_font_uri") }
            }
        }

        private fun fallbackToDefaultFont(generation: Int, failedUri: String) {
            handler.post {
                if (fontLoadGeneration.get() == generation) {
                    clearStaleCustomFontUri(failedUri)
                    applyDefaultTypeface()
                    recalculateLayout()
                    startAnimationIfNeeded()
                }
            }
        }

        private fun loadPreferences() {
            theme = prefs.getString("key_theme", "matrix") ?: "matrix"
            matrixColor = prefs.getString("key_matrix_color", "green") ?: "green"
            highlightKeyword = prefs.getString("key_highlight_keyword", "") ?: ""
            isBatterySaverEnabled = prefs.getBoolean("key_battery_saver_enabled", true)
            textSizeSp = prefs.getFloat("key_text_size", 12f)
            scrollSpeedMultiplier = prefs.getFloat("key_scroll_speed", 1.0f)
            isMatrixRainEnabled = prefs.getBoolean("key_matrix_rain", true)
            showTimestamp = prefs.getBoolean("key_show_timestamp", true)
            isCrtEnabled = prefs.getBoolean("key_crt_scanlines", false)
            customFontUri = prefs.getString("key_custom_font_uri", "") ?: ""
            isHapticsEnabled = prefs.getBoolean("key_haptics_enabled", true)

            if (customFontUri != lastLoadedFontUri) {
                lastLoadedFontUri = customFontUri
                val generation = fontLoadGeneration.incrementAndGet()
                val fontUriToLoad = customFontUri

                if (fontUriToLoad.isNotEmpty()) {
                    fontLoaderExecutor.execute {
                        try {
                            val uri = fontUriToLoad.toUri()
                            val inputStream = contentResolver.openInputStream(uri)
                            if (inputStream != null) {
                                val tempFile = File(cacheDir, "custom_font.ttf")
                                inputStream.use { input ->
                                    FileOutputStream(tempFile).use { output ->
                                        input.copyTo(output)
                                    }
                                }
                                val customTypeface = Typeface.createFromFile(tempFile)
                                val boldTypeface = Typeface.create(customTypeface, Typeface.BOLD)
                                handler.post {
                                    if (fontLoadGeneration.get() == generation && customFontUri == fontUriToLoad) {
                                        applyTypeface(customTypeface, boldTypeface)
                                        recalculateLayout()
                                        startAnimationIfNeeded()
                                    }
                                }
                            } else {
                                fallbackToDefaultFont(generation, fontUriToLoad)
                            }
                        } catch (e: Exception) {
                            Log.e("LogWallpaperService", "Failed to load custom font asynchronously from $fontUriToLoad", e)
                            fallbackToDefaultFont(generation, fontUriToLoad)
                        }
                    }
                } else {
                    applyDefaultTypeface()
                }
            }

            val filterLvlStr = prefs.getString("key_filter_level", "V") ?: "V"
            val tagsStr = prefs.getString("key_filter_tags", "") ?: ""
            filterSpec = LogFilterSpec.parse(filterLvlStr, tagsStr)

            val textSizePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                textSizeSp,
                resources.displayMetrics
            )
            textPaint.textSize = textSizePx
            rainPaint.textSize = textSizePx

            updateMatrixColors()

            if (cachedTrailMatrixColor != matrixColor || !::trailColors.isInitialized) {
                cachedTrailMatrixColor = matrixColor
                val trailLength = 20
                trailColors = IntArray(trailLength) { idx ->
                    val progress = idx.toFloat() / trailLength.toFloat()
                    val opacity = (1.0f - progress) * 0.18f
                    if (idx == 0) {
                        val alpha = (opacity * 255 * 3).toInt().coerceIn(0, 255)
                        Color.argb(alpha, Color.red(colorHighlight), Color.green(colorHighlight), Color.blue(colorHighlight))
                    } else {
                        val alpha = (opacity * 255).toInt().coerceIn(0, 255)
                        Color.argb(alpha, Color.red(colorTrail), Color.green(colorTrail), Color.blue(colorTrail))
                    }
                }
            }

            if (isCrtEnabled) {
                ensureCrtShader()
            }

            checkBatterySaverState()
            recalculateMetrics()
        }

        private fun updateMatrixColors() {
            when (matrixColor) {
                "red" -> {
                    colorPrimary = Color.rgb(255, 40, 40)
                    colorTrail = Color.rgb(180, 0, 0)
                    colorHighlight = Color.rgb(255, 210, 210)
                }
                "amber" -> {
                    colorPrimary = Color.rgb(255, 176, 0)
                    colorTrail = Color.rgb(180, 110, 0)
                    colorHighlight = Color.rgb(255, 235, 200)
                }
                "blue" -> {
                    colorPrimary = Color.rgb(0, 150, 255)
                    colorTrail = Color.rgb(0, 80, 180)
                    colorHighlight = Color.rgb(210, 235, 255)
                }
                else -> {
                    colorPrimary = Color.rgb(0, 235, 0)
                    colorTrail = Color.rgb(0, 180, 0)
                    colorHighlight = Color.rgb(210, 255, 210)
                }
            }
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            handler.post {
                loadPreferences()
                val needsSync = key == null || key in LOG_SYNC_PREF_KEYS
                if (needsSync) {
                    syncLogs()
                }
                if (isVisible) {
                    startAnimationIfNeeded()
                }
            }
        }

        private fun recalculateMetrics() {
            if (screenWidth <= 0 || screenHeight <= 0) return

            charWidth = textPaint.measureText("A").coerceAtLeast(1f)
            lineHeight = textPaint.fontSpacing
            bannerPaint.textSize = textPaint.textSize * 1.05f

            val margin = charWidth * 2
            val drawableWidth = screenWidth - margin
            maxCharsPerLine = (drawableWidth / charWidth).toInt().coerceAtLeast(10)
        }

        private fun recalculateLayout() {
            recalculateMetrics()
            if (screenWidth > 0 && screenHeight > 0) {
                syncLogs()
            }
        }

        private fun passesFilter(log: LogLine): Boolean {
            return filterSpec.matches(log.level, log.tag)
        }

        private fun syncLogs() {
            handler.removeCallbacks(drainLogsRunnable)
            pendingLogs.clear()
            hasPendingDrain.set(false)
            displayLines.clear()

            val rawList = logStreamer.getRawLogs()
            for (log in rawList) {
                if (passesFilter(log)) {
                    appendWrappedLog(log)
                }
            }
            trimDisplayLines()

            if (!isPaused) {
                targetScrollY = computeBottomScrollY()
                currentScrollY = targetScrollY
            }
        }

        private fun triggerHapticAlert(level: Char) {
            if (!isVisible || !isHapticsEnabled) return
            if (level != 'E' && level != 'F' && level != 'W') return
            val now = SystemClock.uptimeMillis()
            if (now - lastHapticTimeMs < 300L) return
            val vibrator = cachedVibrator ?: return
            try {
                if (vibrator.hasVibrator()) {
                    lastHapticTimeMs = now
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val amplitude = if (level == 'F' || level == 'E') VibrationEffect.DEFAULT_AMPLITUDE else 100
                        val duration = if (level == 'F') 60L else 35L
                        vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(35)
                    }
                }
            } catch (e: Exception) {
                // Ignore hardware or permission errors
            }
        }

        private fun appendWrappedLog(log: LogLine) {
            val text = if (showTimestamp) {
                val time = if (log.timestamp.isNotEmpty()) log.timestamp else getCurrentTimeStr()
                "[$time] ${log.level}/${log.tag}: ${log.message}"
            } else {
                "${log.level}/${log.tag}: ${log.message}"
            }

            val isHighlighted = highlightKeyword.isNotEmpty() && text.contains(highlightKeyword, ignoreCase = true)
            val tagColor = getLogLevelColor(log.level)
            val splitPrefix = theme != "matrix"

            val wrapped = wrapText(text, maxCharsPerLine)
            for (index in wrapped.indices) {
                val wrappedText = wrapped[index]
                val colonIndex = if (splitPrefix && index == 0) wrappedText.indexOf(": ") else -1
                val prefix = if (colonIndex != -1) wrappedText.substring(0, colonIndex + 2) else null
                val message = if (colonIndex != -1) wrappedText.substring(colonIndex + 2) else null
                val prefixWidth = if (prefix != null) textPaint.measureText(prefix) else 0f

                displayLines.addLast(
                    DisplayLine(
                        level = log.level,
                        text = wrappedText,
                        isHighlighted = isHighlighted,
                        tagColor = tagColor,
                        prefix = prefix,
                        message = message,
                        prefixWidth = prefixWidth
                    )
                )
            }
        }

        private fun trimDisplayLines() {
            while (displayLines.size > maxDisplayLines) {
                displayLines.removeFirst()
            }
        }

        private fun getCurrentTimeStr(): String {
            val nowMs = System.currentTimeMillis()
            val nowSec = nowMs / 1000L
            if (nowSec != lastTimeSec) {
                lastTimeSec = nowSec
                reusableDate.time = nowMs
                cachedTimeStr = timeFormatter.format(reusableDate)
            }
            return cachedTimeStr
        }

        private fun initializeMatrixRain() {
            if (screenWidth <= 0) return

            val colWidth = charWidth * 2.5f
            numRainColumns = (screenWidth / colWidth).toInt().coerceAtLeast(1)

            rainY = FloatArray(numRainColumns)
            rainSpeeds = FloatArray(numRainColumns)
            rainChars = Array(numRainColumns) { CharArray(20) }

            for (i in 0 until numRainColumns) {
                rainY[i] = random.nextFloat() * screenHeight * -1f
                rainSpeeds[i] = random.nextFloat() * 150f + 100f
                fillRainChars(i)
            }
        }

        private fun getSpecialMatrixChar(): Char {
            return if (random.nextBoolean()) {
                (0xFF66 + random.nextInt(55)).toChar()
            } else {
                (0x16A0 + random.nextInt(70)).toChar()
            }
        }

        private fun fillRainChars(col: Int) {
            for (i in 0 until rainChars[col].size) {
                rainChars[col][i] = getSpecialMatrixChar()
            }
        }

        private fun updatePhysics(frameTimeNanos: Long) {
            val dt = if (lastUpdateTimeNanos < 0L) {
                0.016f
            } else {
                ((frameTimeNanos - lastUpdateTimeNanos).coerceIn(0L, 50_000_000L) / 1_000_000_000f)
            }
            lastUpdateTimeNanos = frameTimeNanos

            val lag = targetScrollY - currentScrollY
            val isScrolling = !isPaused && lag > 0.1f
            if (isScrolling) {
                val maxSpeed = 15f * lineHeight * scrollSpeedMultiplier
                val minSpeed = 5f * lineHeight * scrollSpeedMultiplier

                val desiredSpeed = maxOf(minSpeed, lag * 2.5f * scrollSpeedMultiplier)
                val speed = minOf(desiredSpeed, maxSpeed)

                currentScrollY += speed * dt
                if (currentScrollY > targetScrollY) {
                    currentScrollY = targetScrollY
                }
            } else if (!isPaused) {
                currentScrollY = targetScrollY
            }

            val isMatrixRainAnimating = theme == "matrix" && isMatrixRainEnabled && !isBatteryLowOrSaving
            if (isMatrixRainAnimating) {
                if (numRainColumns > 0 && ::rainChars.isInitialized && lineHeight > 0f) {
                    val minVisibleY = -lineHeight
                    val maxVisibleY = screenHeight + lineHeight
                    val invLineHeight = 1f / lineHeight
                    for (i in 0 until numRainColumns) {
                        val yStart = rainY[i] + rainSpeeds[i] * dt
                        rainY[i] = yStart
                        val chars = rainChars[i]
                        val totalTrailHeight = chars.size * lineHeight
                        if (yStart > screenHeight + totalTrailHeight) {
                            rainY[i] = -random.nextFloat() * 300f - 50f
                            rainSpeeds[i] = random.nextFloat() * 200f + 80f
                            fillRainChars(i)
                        } else if (yStart >= minVisibleY) {
                            val firstIdx = floor(((yStart - maxVisibleY) * invLineHeight).toDouble()).toInt().coerceAtLeast(0)
                            val lastIdx = ceil(((yStart - minVisibleY) * invLineHeight).toDouble()).toInt().coerceAtMost(chars.size - 1)
                            for (idx in firstIdx..lastIdx) {
                                if (random.nextFloat() < 0.03f) {
                                    chars[idx] = getSpecialMatrixChar()
                                }
                            }
                        }
                    }
                }
            }

            if (!isScrolling && !isMatrixRainAnimating) {
                isAnimating = false
            }
        }

        private fun ensureCrtShader() {
            if (crtBitmap != null) return
            val bmp = createBitmap(2, 4)
            val scanColor = Color.argb(35, 0, 0, 0)
            bmp[0, 0] = scanColor
            bmp[1, 0] = scanColor
            bmp[0, 1] = scanColor
            bmp[1, 1] = scanColor
            crtBitmap = bmp
            scanlinePaint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }

        private fun drawFrame(frameTimeNanos: Long) {
            if (screenWidth <= 0 || screenHeight <= 0) return

            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    holder.lockHardwareCanvas()
                } else {
                    holder.lockCanvas()
                }
                if (canvas != null) {
                    canvas.drawColor(Color.BLACK)

                    if (theme == "matrix" && isMatrixRainEnabled && !isBatteryLowOrSaving) {
                        if (numRainColumns > 0 && ::rainChars.isInitialized) {
                            drawMatrixRain(canvas)
                        }
                    }

                    if (lineHeight > 0f) {
                        drawLogs(canvas)
                    }

                    if (isPaused) {
                        val nowMs = frameTimeNanos / 1_000_000L
                        if (lastBannerUpdateMs == 0L || nowMs - lastBannerUpdateMs >= 1000L) {
                            lastBannerUpdateMs = nowMs
                            val errPerMin = logStreamer.analyticsTracker.getErrorsPerMinute()
                            val warnPerMin = logStreamer.analyticsTracker.getWarningsPerMinute()
                            cachedPausedBanner = if (errPerMin > 0 || warnPerMin > 0) {
                                "[PAUSED - DOUBLE TAP TO RESUME]  E:${errPerMin}/m W:${warnPerMin}/m"
                            } else {
                                "[PAUSED - DOUBLE TAP TO RESUME]"
                            }
                        }
                        canvas.drawRect(0f, 0f, screenWidth.toFloat(), lineHeight * 2.2f, bannerBgPaint)
                        canvas.drawText(cachedPausedBanner, charWidth, lineHeight * 1.5f, bannerPaint)
                    }

                    drawCrtOverlay(canvas)
                }
            } catch (e: Exception) {
                Log.e("LogWallpaperService", "Error drawing wallpaper frame", e)
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas)
                    } catch (e: Exception) {
                        // ignore
                    }
                }
            }
        }

        private fun drawCrtOverlay(canvas: Canvas) {
            if (!isCrtEnabled || screenWidth <= 0 || screenHeight <= 0) return
            ensureCrtShader()
            canvas.drawRect(0f, 0f, screenWidth.toFloat(), screenHeight.toFloat(), scanlinePaint)
        }

        private fun drawMatrixRain(canvas: Canvas) {
            if (lineHeight <= 0f) return
            val colWidth = charWidth * 2.5f
            val minVisibleY = -lineHeight
            val maxVisibleY = screenHeight + lineHeight
            val invLineHeight = 1f / lineHeight
            val halfCharWidth = charWidth * 0.5f

            for (col in 0 until numRainColumns) {
                val yStart = rainY[col]
                if (yStart < minVisibleY) continue

                val chars = rainChars[col]
                val length = chars.size
                val tailY = yStart - (length - 1) * lineHeight
                if (tailY > maxVisibleY) continue

                val x = col * colWidth + halfCharWidth
                val firstIdx = floor(((yStart - maxVisibleY) * invLineHeight).toDouble()).toInt().coerceAtLeast(0)
                val lastIdx = ceil(((yStart - minVisibleY) * invLineHeight).toDouble()).toInt().coerceAtMost(length - 1)

                for (idx in firstIdx..lastIdx) {
                    val charY = yStart - (idx * lineHeight)
                    if (idx < trailColors.size) {
                        rainPaint.color = trailColors[idx]
                    }
                    canvas.drawText(chars, idx, 1, x, charY, rainPaint)
                }
            }
        }

        private fun drawLogs(canvas: Canvas) {
            if (displayLines.isEmpty()) return

            val startX = charWidth
            val startLineIdx = (currentScrollY / lineHeight).toInt().coerceIn(0, displayLines.size - 1)
            val endLineIdx = ((currentScrollY + screenHeight) / lineHeight).toInt().coerceIn(0, displayLines.size - 1)
            val isMatrixMode = theme == "matrix"
            val invFadeZone = if (isMatrixMode && screenHeight > 0) 1f / (screenHeight * 0.35f) else 0f
            val recentThreshold = displayLines.size - 2

            for (i in startLineIdx..endLineIdx) {
                val line = displayLines[i]
                val y = (i * lineHeight) - currentScrollY + lineHeight

                if (y < -lineHeight || y > screenHeight + lineHeight) continue

                if (isMatrixMode) {
                    val fadeFactor = (y * invFadeZone).coerceIn(0.15f, 1.0f)

                    if (line.isHighlighted) {
                        textPaint.color = COLOR_MATRIX_HIGHLIGHT
                        textPaint.alpha = 255
                    } else if (i >= recentThreshold) {
                        textPaint.color = colorHighlight
                        textPaint.alpha = 255
                    } else {
                        textPaint.color = colorPrimary
                        textPaint.alpha = (fadeFactor * 255).toInt().coerceIn(0, 255)
                    }

                    canvas.drawText(line.text, startX, y, textPaint)
                } else {
                    val prefix = line.prefix
                    val message = line.message

                    if (prefix != null && message != null) {
                        textPaint.color = line.tagColor
                        textPaint.alpha = 255
                        canvas.drawText(prefix, startX, y, textPaint)

                        val prefixWidth = if (line.prefixWidth > 0f) line.prefixWidth else textPaint.measureText(prefix)
                        textPaint.color = if (line.isHighlighted) {
                            COLOR_CONSOLE_HIGHLIGHT
                        } else if (line.level == 'E' || line.level == 'F' || line.level == 'W') {
                            line.tagColor
                        } else {
                            COLOR_CONSOLE_TEXT
                        }
                        canvas.drawText(message, startX + prefixWidth, y, textPaint)
                    } else {
                        textPaint.color = if (line.isHighlighted) COLOR_CONSOLE_HIGHLIGHT else line.tagColor
                        textPaint.alpha = 255
                        canvas.drawText(line.text, startX, y, textPaint)
                    }
                }
            }
        }

        private fun getLogLevelColor(level: Char): Int {
            return when (level) {
                'V' -> Color.rgb(136, 136, 136)
                'D' -> Color.rgb(0, 150, 255)
                'I' -> Color.rgb(0, 204, 102)
                'W' -> Color.rgb(255, 170, 0)
                'E' -> Color.rgb(255, 51, 51)
                'F', 'A' -> Color.rgb(204, 0, 204)
                else -> Color.rgb(220, 220, 220)
            }
        }
    }

    companion object {
        private val COLOR_MATRIX_HIGHLIGHT = Color.rgb(255, 215, 0)
        private val COLOR_CONSOLE_HIGHLIGHT = Color.rgb(255, 0, 128)
        private val COLOR_CONSOLE_TEXT = Color.rgb(230, 230, 230)

        private val LOG_SYNC_PREF_KEYS = setOf(
            "key_theme",
            "key_matrix_color",
            "key_highlight_keyword",
            "key_text_size",
            "key_show_timestamp",
            "key_filter_level",
            "key_filter_tags"
        )
    }
}
