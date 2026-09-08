package com.uprasenjeet.logpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.util.Log
import android.view.Choreographer
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentLinkedQueue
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
        val colonIndex: Int = -1,
        val prefix: String? = null,
        val message: String? = null
    )

    inner class LogEngine : Engine(), SharedPreferences.OnSharedPreferenceChangeListener {

        private val logStreamer = LogStreamer(applicationContext)
        private val handler = Handler(Looper.getMainLooper())
        private var isVisible = false
        private var lastTime = SystemClock.uptimeMillis()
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

        // Cached preference filters
        private var filterLvlChar = 'V'
        private var exclusionTags = emptyList<String>()
        private var inclusionTags = emptyList<String>()

        // Cache for Matrix Rain trail colors
        private lateinit var trailColors: IntArray

        // Battery / Power saving states
        private var isBatteryLow = false
        private var isBatterySaverMode = false
        private var isBatteryLowOrSaving = false

        // Theme colors for Matrix mode
        private var colorPrimary = Color.rgb(0, 235, 0)       // Main text color
        private var colorTrail = Color.rgb(0, 180, 0)        // Digital rain trail
        private var colorHighlight = Color.rgb(210, 255, 210)  // Highlight / Head color

        // Reusable Paints
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        private val bgPaint = Paint().apply {
            color = Color.BLACK
        }
        private val rainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        private val scanlinePaint = Paint().apply {
            color = Color.argb(35, 0, 0, 0)
            strokeWidth = 2f
        }
        private val bannerBgPaint = Paint().apply {
            color = Color.argb(200, 15, 15, 15)
        }
        private val bannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 170, 0)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        // Cached Vibrator service
        private var cachedVibrator: android.os.Vibrator? = null

        // Font Caching State
        private var lastLoadedFontUri: String? = null

        // Auto-Resume Timer (10 seconds)
        private val autoResumeRunnable = Runnable {
            if (isPaused) {
                isPaused = false
                val bottomMargin = lineHeight * 2
                val totalHeight = displayLines.size * lineHeight
                targetScrollY = maxOf(0f, totalHeight - screenHeight + bottomMargin)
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
        private val logsHistory = ArrayList<LogLine>()
        private val displayLines = ArrayList<DisplayLine>()
        private val maxDisplayLines = 1000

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

        private var lastDrawTime = 0L

        private val frameCallback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (isVisible && isAnimating) {
                    val now = SystemClock.uptimeMillis()
                    val targetDelay = if (isBatteryLowOrSaving) 40L else 20L
                    
                    if (now - lastDrawTime >= targetDelay) {
                        try {
                            updatePhysics()
                            drawFrame()
                            lastDrawTime = now
                        } catch (e: Exception) {
                            Log.e("LogWallpaper", "Error in frame loop", e)
                        }
                    }
                    if (isVisible && isAnimating) {
                        Choreographer.getInstance().postFrameCallback(this)
                    }
                } else {
                    isAnimating = false
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setTouchEventsEnabled(true)

            // Cache vibrator service
            cachedVibrator = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = this@LogWallpaperService.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager
                    vm?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    this@LogWallpaperService.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
                }
            } catch (e: Exception) {
                null
            }

            gestureDetector = GestureDetector(this@LogWallpaperService, object : GestureDetector.SimpleOnGestureListener() {
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    isPaused = !isPaused
                    if (!isPaused) {
                        handler.removeCallbacks(autoResumeRunnable)
                        val bottomMargin = lineHeight * 2
                        val totalHeight = displayLines.size * lineHeight
                        targetScrollY = maxOf(0f, totalHeight - screenHeight + bottomMargin)
                    } else {
                        targetScrollY = currentScrollY
                        scheduleAutoResume()
                    }
                    startAnimationIfNeeded()
                    return true
                }

                override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                    val maxScroll = maxOf(0f, displayLines.size * lineHeight - screenHeight)
                    targetScrollY = (targetScrollY + distanceY).coerceIn(0f, maxScroll)
                    currentScrollY = targetScrollY
                    isPaused = true
                    scheduleAutoResume()
                    startAnimationIfNeeded()
                    return true
                }
            })
            
            // Set up preferences
            prefs = this@LogWallpaperService.getSharedPreferences("${this@LogWallpaperService.packageName}_preferences", Context.MODE_PRIVATE)
            prefs.registerOnSharedPreferenceChangeListener(this)
            loadPreferences()

            // Setup callback for new logs
            logStreamer.onLogAdded = { logLine ->
                handler.post {
                    appendLogToDisplay(logLine)
                }
            }

            // Register battery and power saver receiver
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                }
            }
            val stickyBattery = this@LogWallpaperService.registerReceiver(powerReceiver, filter)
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
            isAnimating = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            logStreamer.stop()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.isVisible = visible
            if (visible) {
                lastTime = SystemClock.uptimeMillis()
                logStreamer.start()
                
                if (displayLines.isEmpty()) {
                    syncLogs()
                }

                startAnimationIfNeeded()
            } else {
                isAnimating = false
                Choreographer.getInstance().removeFrameCallback(frameCallback)
                logStreamer.stop()
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            screenWidth = width
            screenHeight = height

            updateFrameRate()
            recalculateLayout()
            initializeMatrixRain()

            // Ensure animation is running after surface is ready
            if (isVisible) {
                startAnimationIfNeeded()
            }
        }

        private fun startAnimationIfNeeded() {
            if (!isAnimating) {
                isAnimating = true
                lastTime = SystemClock.uptimeMillis()
                Choreographer.getInstance().postFrameCallback(frameCallback)
            }
        }

        private fun checkBatterySaverState() {
            val pm = this@LogWallpaperService.getSystemService(Context.POWER_SERVICE) as PowerManager
            isBatterySaverMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                pm.isPowerSaveMode
            } else false
            
            val newState = (isBatteryLow || isBatterySaverMode) && isBatterySaverEnabled
            if (newState != isBatteryLowOrSaving) {
                isBatteryLowOrSaving = newState
                updateFrameRate()
            }
        }

        private fun updateFrameRate() {
            val rate = if (isBatteryLowOrSaving) 30f else 120f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                try {
                    surfaceHolder.surface.setFrameRate(rate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
                } catch (e: Exception) {
                    // ignore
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

            // Custom font loading via SAF URI (offloaded to background thread to avoid main-thread I/O)
            if (customFontUri != lastLoadedFontUri) {
                lastLoadedFontUri = customFontUri
                if (customFontUri.isNotEmpty()) {
                    val fontUriToLoad = customFontUri
                    Thread {
                        try {
                            val uri = Uri.parse(fontUriToLoad)
                            val inputStream = contentResolver.openInputStream(uri)
                            if (inputStream != null) {
                                val tempFile = File(cacheDir, "custom_font.ttf")
                                inputStream.use { input ->
                                    FileOutputStream(tempFile).use { output ->
                                        input.copyTo(output)
                                    }
                                }
                                val customTypeface = Typeface.createFromFile(tempFile)
                                handler.post {
                                    textPaint.typeface = customTypeface
                                    rainPaint.typeface = customTypeface
                                    bannerPaint.typeface = Typeface.create(customTypeface, Typeface.BOLD)
                                    recalculateLayout()
                                }
                            } else {
                                handler.post {
                                    val defaultFont = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                                    textPaint.typeface = defaultFont
                                    rainPaint.typeface = defaultFont
                                    bannerPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                                }
                            }
                        } catch (e: Exception) {
                            Log.e("LogWallpaperService", "Failed to load custom font asynchronously from $fontUriToLoad", e)
                            handler.post {
                                val defaultFont = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                                textPaint.typeface = defaultFont
                                rainPaint.typeface = defaultFont
                                bannerPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                            }
                        }
                    }.start()
                } else {
                    val defaultFont = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                    textPaint.typeface = defaultFont
                    rainPaint.typeface = defaultFont
                    bannerPaint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                }
            }

            // Cache filters to avoid prefs lookup on each log entry
            val filterLvlStr = prefs.getString("key_filter_level", "V") ?: "V"
            filterLvlChar = if (filterLvlStr.isNotEmpty()) filterLvlStr[0] else 'V'

            val tagsStr = prefs.getString("key_filter_tags", "") ?: ""
            if (tagsStr.isNotEmpty()) {
                val tagList = tagsStr.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                exclusionTags = tagList.filter { it.startsWith("-") }.map { it.substring(1) }
                inclusionTags = tagList.filter { !it.startsWith("-") }
            } else {
                exclusionTags = emptyList()
                inclusionTags = emptyList()
            }

            // Convert textSize (sp) to pixels
            val scale = resources.displayMetrics.scaledDensity
            val textSizePx = textSizeSp * scale
            
            textPaint.textSize = textSizePx
            rainPaint.textSize = textSizePx
            
            updateMatrixColors()

            // Precompute Matrix Rain trail colors and alphas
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

            checkBatterySaverState()
            recalculateLayout()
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
                else -> { // "green"
                    colorPrimary = Color.rgb(0, 235, 0)
                    colorTrail = Color.rgb(0, 180, 0)
                    colorHighlight = Color.rgb(210, 255, 210)
                }
            }
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            handler.post {
                loadPreferences()
                syncLogs()
            }
        }

        private fun recalculateLayout() {
            if (screenWidth <= 0 || screenHeight <= 0) return

            charWidth = textPaint.measureText("A")
            lineHeight = textPaint.fontSpacing

            val margin = charWidth * 2
            val drawableWidth = screenWidth - margin
            maxCharsPerLine = (drawableWidth / charWidth).toInt().coerceAtLeast(10)

            syncLogs()
        }

        private fun getSeverityIndex(lvl: Char): Int {
            return when (lvl) {
                'V' -> 0
                'D' -> 1
                'I' -> 2
                'W' -> 3
                'E' -> 4
                'F', 'A' -> 5
                else -> 0
            }
        }

        private fun passesFilter(log: LogLine): Boolean {
            // 1. Level filter
            if (getSeverityIndex(log.level) < getSeverityIndex(filterLvlChar)) {
                return false
            }

            // 2. Tag filter
            if (exclusionTags.isNotEmpty() && exclusionTags.any { it.equals(log.tag, ignoreCase = true) }) {
                return false
            }
            if (inclusionTags.isNotEmpty() && !inclusionTags.any { it.equals(log.tag, ignoreCase = true) }) {
                return false
            }
            return true
        }

        private fun syncLogs() {
            displayLines.clear()
            logsHistory.clear()

            val rawList = logStreamer.getRawLogs()
            for (log in rawList) {
                logsHistory.add(log)
                if (passesFilter(log)) {
                    val wrapped = wrapLog(log)
                    displayLines.addAll(wrapped)
                }
            }

            while (displayLines.size > maxDisplayLines) {
                displayLines.removeAt(0)
            }

            val bottomMargin = lineHeight * 2
            val totalHeight = displayLines.size * lineHeight
            targetScrollY = maxOf(0f, totalHeight - screenHeight + bottomMargin)
            currentScrollY = targetScrollY
        }

        private fun triggerHapticAlert(level: Char) {
            if (!isVisible || !isHapticsEnabled) return
            if (level != 'E' && level != 'F' && level != 'W') return
            val vibrator = cachedVibrator ?: return
            try {
                if (vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val amplitude = if (level == 'F' || level == 'E') android.os.VibrationEffect.DEFAULT_AMPLITUDE else 100
                        val duration = if (level == 'F') 60L else 35L
                        vibrator.vibrate(android.os.VibrationEffect.createOneShot(duration, amplitude))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(35)
                    }
                }
            } catch (e: Exception) {
                // Ignore hardware or permission errors
            }
        }

        private fun appendLogToDisplay(logLine: LogLine) {
            logsHistory.add(logLine)
            if (logsHistory.size > 500) {
                logsHistory.removeAt(0)
            }

            if (passesFilter(logLine)) {
                triggerHapticAlert(logLine.level)
                val wrapped = wrapLog(logLine)
                displayLines.addAll(wrapped)

                while (displayLines.size > maxDisplayLines) {
                    displayLines.removeAt(0)
                }

                if (!isPaused) {
                    val bottomMargin = lineHeight * 2
                    val totalHeight = displayLines.size * lineHeight
                    targetScrollY = maxOf(0f, totalHeight - screenHeight + bottomMargin)

                    if (isVisible) {
                        startAnimationIfNeeded()
                    } else {
                        currentScrollY = targetScrollY
                    }
                }
            }
        }

        private fun wrapLog(log: LogLine): List<DisplayLine> {
            val text = if (showTimestamp) {
                val time = if (log.timestamp.isNotEmpty()) log.timestamp else getCurrentTimeStr()
                "[$time] ${log.level}/${log.tag}: ${log.message}"
            } else {
                "${log.level}/${log.tag}: ${log.message}"
            }
            
            val isHighlighted = highlightKeyword.isNotEmpty() && text.contains(highlightKeyword, ignoreCase = true)
            val tagColor = getLogLevelColor(log.level)
            
            return wrapText(text, maxCharsPerLine).map { wrappedText ->
                val colonIndex = wrappedText.indexOf(": ")
                val prefix = if (colonIndex != -1) wrappedText.substring(0, colonIndex + 2) else null
                val message = if (colonIndex != -1) wrappedText.substring(colonIndex + 2) else null
                
                DisplayLine(
                    level = log.level,
                    text = wrappedText,
                    isHighlighted = isHighlighted,
                    tagColor = tagColor,
                    colonIndex = colonIndex,
                    prefix = prefix,
                    message = message
                )
            }
        }

        private fun getCurrentTimeStr(): String {
            val millis = System.currentTimeMillis()
            val secs = (millis / 1000) % 60
            val mins = (millis / (1000 * 60)) % 60
            val hrs = (millis / (1000 * 60 * 60)) % 24
            return String.format("%02d:%02d:%02d", hrs, mins, secs)
        }

        private fun wrapText(text: String, maxChars: Int): List<String> {
            if (text.isEmpty()) return listOf("")
            val chunks = ArrayList<String>()
            var idx = 0
            while (idx < text.length) {
                var end = idx + maxChars
                if (end >= text.length) {
                    chunks.add(text.substring(idx))
                    break
                }
                
                var spaceIdx = -1
                for (j in (end - 1) downTo (end - 8).coerceAtLeast(idx + 4)) {
                    if (text[j] == ' ') {
                        spaceIdx = j
                        break
                    }
                }
                
                if (spaceIdx != -1) {
                    chunks.add(text.substring(idx, spaceIdx))
                    idx = spaceIdx + 1
                } else {
                    chunks.add(text.substring(idx, end))
                    idx = end
                }
            }
            return chunks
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

        private fun updatePhysics() {
            val now = SystemClock.uptimeMillis()
            val dt = ((now - lastTime).coerceAtMost(50) / 1000f)
            lastTime = now

            // Continuous scroll catch-up physics
            val lag = targetScrollY - currentScrollY
            val isScrolling = !isPaused && lag > 0.1f
            if (isScrolling) {
                // Keep a steady visual pace even if a massive burst of logs arrives.
                // Cap at 15 lines per second (scaled by user preference).
                val maxSpeed = 15f * lineHeight * scrollSpeedMultiplier
                val minSpeed = 5f * lineHeight * scrollSpeedMultiplier
                
                // Speed up slightly if falling behind, but NEVER exceed maxSpeed
                val desiredSpeed = maxOf(minSpeed, lag * 2.5f * scrollSpeedMultiplier)
                val speed = minOf(desiredSpeed, maxSpeed)
                
                currentScrollY += speed * dt
                if (currentScrollY > targetScrollY) {
                    currentScrollY = targetScrollY
                }
            } else if (!isPaused) {
                currentScrollY = targetScrollY
            }

            // Update matrix rain columns and flicker characters in active columns
            val isMatrixRainAnimating = theme == "matrix" && isMatrixRainEnabled
            if (isMatrixRainAnimating) {
                if (numRainColumns > 0 && ::rainChars.isInitialized) {
                    for (i in 0 until numRainColumns) {
                        rainY[i] += rainSpeeds[i] * dt
                        val totalTrailHeight = rainChars[i].size * lineHeight
                        if (rainY[i] > screenHeight + totalTrailHeight) {
                            rainY[i] = -random.nextFloat() * 300f - 50f
                            rainSpeeds[i] = random.nextFloat() * 200f + 80f
                            fillRainChars(i)
                        } else {
                            val chars = rainChars[i]
                            for (idx in chars.indices) {
                                if (random.nextFloat() < 0.03f) {
                                    chars[idx] = getSpecialMatrixChar()
                                }
                            }
                        }
                    }
                }
            }

            // If not scrolling and matrix rain is disabled, stop the animation loop to save power!
            if (!isScrolling && !isMatrixRainAnimating) {
                isAnimating = false
            }
        }

        private fun drawFrame() {
            // Don't draw if surface isn't ready
            if (screenWidth <= 0 || screenHeight <= 0) return

            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    // 1. Draw background
                    canvas.drawRect(0f, 0f, screenWidth.toFloat(), screenHeight.toFloat(), bgPaint)

                    // 2. Draw matrix background rain
                    if (theme == "matrix" && isMatrixRainEnabled) {
                        if (numRainColumns > 0 && ::rainChars.isInitialized) {
                            drawMatrixRain(canvas)
                        }
                    }

                    // 3. Draw logs
                    if (lineHeight > 0f) {
                        drawLogs(canvas)
                    }

                    // 4. Draw paused status banner
                    if (isPaused) {
                        bannerPaint.textSize = textPaint.textSize * 1.1f
                        canvas.drawRect(0f, 0f, screenWidth.toFloat(), lineHeight * 2.2f, bannerBgPaint)
                        canvas.drawText("[PAUSED - DOUBLE TAP TO RESUME]", charWidth, lineHeight * 1.5f, bannerPaint)
                    }

                    // 5. Draw CRT scanlines overlay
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
            var y = 0f
            while (y < screenHeight) {
                canvas.drawLine(0f, y, screenWidth.toFloat(), y, scanlinePaint)
                y += 4f
            }
        }

        private fun drawMatrixRain(canvas: Canvas) {
            val colWidth = charWidth * 2.5f
            for (col in 0 until numRainColumns) {
                val x = col * colWidth + charWidth * 0.5f
                val yStart = rainY[col]
                
                val chars = rainChars[col]
                val length = chars.size

                for (idx in 0 until length) {
                    val charY = yStart - (idx * lineHeight)
                    
                    if (charY < -lineHeight || charY > screenHeight + lineHeight) continue

                    // Apply precomputed color with opacity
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

            for (i in startLineIdx..endLineIdx) {
                val line = displayLines[i]
                val y = (i * lineHeight) - currentScrollY + lineHeight

                if (y < -lineHeight || y > screenHeight + lineHeight) continue

                if (theme == "matrix") {
                    val fadeFactor = (y / (screenHeight * 0.35f)).coerceIn(0.15f, 1.0f)
                    val isRecentLine = i >= displayLines.size - 2
                    
                    if (line.isHighlighted) {
                        textPaint.color = Color.rgb(255, 215, 0) // Gold keyword highlight
                        textPaint.alpha = 255
                    } else if (isRecentLine) {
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

                        val prefixWidth = prefix.length * charWidth
                        textPaint.color = if (line.isHighlighted) {
                            Color.rgb(255, 0, 128) // Hot Pink console highlight
                        } else if (line.level == 'E' || line.level == 'F' || line.level == 'W') {
                            line.tagColor
                        } else {
                            Color.rgb(230, 230, 230)
                        }
                        canvas.drawText(message, startX + prefixWidth, y, textPaint)
                    } else {
                        textPaint.color = if (line.isHighlighted) Color.rgb(255, 0, 128) else line.tagColor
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
                'F' -> Color.rgb(204, 0, 204)
                else -> Color.rgb(220, 220, 220)
            }
        }
    }
}
