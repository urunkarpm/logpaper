package com.uprasenjeet.logpaper

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.uprasenjeet.logpaper.data.ErrorAnalyticsTracker
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.random.Random

data class LogLine(
    val level: Char,
    val tag: String,
    val message: String,
    val timestamp: String = ""
) {
    override fun toString(): String {
        return "$level/$tag: $message"
    }
}

class LogStreamer(
    private val context: Context,
    private val hasReadLogsPermission: () -> Boolean = {
        context.checkSelfPermission(Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED
    }
) {
    val analyticsTracker = ErrorAnalyticsTracker()
    private var logcatProcess: Process? = null
    private var logcatThread: Thread? = null
    private var simulationThread: Thread? = null
    private var isRunning = false
    private var hasStartedLogcatOnce = false
    private var lastRawLogcatLine: String? = null

    // Raw log lines history (thread-safe circular buffer)
    private val rawLogsLock = Any()
    private val maxRawLogs = 500
    private val rawLogs = ArrayDeque<LogLine>(maxRawLogs + 1)

    // Callback when a new log line is added
    @Volatile
    var onLogAdded: ((LogLine) -> Unit)? = null

    private val random = Random(System.currentTimeMillis())

    init {
        enqueueRawLog(LogLine('I', "LogPaper", "Initializing LogPaper Service..."))
        enqueueRawLog(LogLine('I', "LogPaper", "Checking system environment..."))
        if (!hasReadLogsPermission()) {
            for (i in 1..60) {
                enqueueRawLog(generateSimulatedLog())
            }
        }
    }

    internal fun generateSimulatedLog(): LogLine {
        val tag = simulatedTags[random.nextInt(simulatedTags.size)]
        val messages = simulatedMessages[tag] ?: listOf("System update ping")
        val rawMsg = messages[random.nextInt(messages.size)]

        val val1 = random.nextInt(100, 15000)
        val val2 = random.nextInt(100, 5000)
        val val3 = random.nextInt(100, 2000)

        val msg = formatSimulatedMessage(rawMsg, val1, val2, val3)

        val levelRand = random.nextFloat()
        val level = when {
            levelRand < 0.40f -> 'D'
            levelRand < 0.75f -> 'I'
            levelRand < 0.90f -> 'V'
            levelRand < 0.97f -> 'W'
            levelRand < 0.99f -> 'E'
            else -> 'F'
        }
        return LogLine(level, tag, msg)
    }

    @Synchronized
    fun start() {
        if (isRunning) return
        isRunning = true

        val readLogsGranted = hasReadLogsPermission()
        val tailCount = if (hasStartedLogcatOnce) "1" else "50"
        hasStartedLogcatOnce = true

        val newLogcatThread = Thread({ readLogcat(tailCount) }, "LogcatReaderThread")
        logcatThread = newLogcatThread
        newLogcatThread.start()

        if (!readLogsGranted) {
            val newSimThread = Thread({ runSimulation() }, "LogSimulationThread")
            simulationThread = newSimThread
            newSimThread.start()
        }
    }

    @Synchronized
    fun stop() {
        if (!isRunning) return
        isRunning = false

        logcatProcess?.let { proc ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                proc.destroyForcibly()
            } else {
                proc.destroy()
            }
        }
        logcatProcess = null

        logcatThread?.interrupt()
        logcatThread = null

        simulationThread?.interrupt()
        simulationThread = null
    }

    fun getRawLogs(): List<LogLine> {
        synchronized(rawLogsLock) {
            return rawLogs.toList()
        }
    }

    private fun enqueueRawLog(log: LogLine) {
        synchronized(rawLogsLock) {
            if (rawLogs.size >= maxRawLogs) {
                rawLogs.removeFirst()
            }
            rawLogs.addLast(log)
        }
    }

    private fun addLog(log: LogLine) {
        analyticsTracker.track(log.level)
        enqueueRawLog(log)
        onLogAdded?.invoke(log)
    }

    private fun readLogcat(tailCount: String) {
        val currentThread = Thread.currentThread()
        val isResume = tailCount == "1"
        var skipDuplicateBoundary = isResume
        try {
            val builder = ProcessBuilder("logcat", "-v", "brief", "-T", tailCount)
            val proc = builder.start()

            synchronized(this) {
                if (currentThread == logcatThread && isRunning) {
                    logcatProcess = proc
                } else {
                    proc.destroy()
                    return
                }
            }

            BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                var line = reader.readLine()
                while (currentThread == logcatThread && isRunning && line != null) {
                    if (skipDuplicateBoundary) {
                        skipDuplicateBoundary = false
                        if (line == lastRawLogcatLine) {
                            line = reader.readLine()
                            continue
                        }
                    }
                    lastRawLogcatLine = line
                    val parsed = parseBriefLog(line)
                    if (parsed != null) {
                        addLog(parsed)
                    }
                    line = reader.readLine()
                }
            }
        } catch (e: Exception) {
            if (currentThread == logcatThread && isRunning) {
                addLog(LogLine('E', "LogPaper", "Failed to stream logcat: ${e.message}"))
                Log.e("LogStreamer", "Error reading logcat", e)
            }
        } finally {
            synchronized(this) {
                if (currentThread == logcatThread) {
                    logcatProcess?.destroy()
                    logcatProcess = null
                }
            }
        }
    }

    private fun runSimulation() {
        val currentThread = Thread.currentThread()
        try {
            Thread.sleep(2500)
        } catch (e: InterruptedException) {
            return
        }

        while (currentThread == simulationThread && isRunning) {
            val delay = random.nextLong(50, 300)
            try {
                Thread.sleep(delay)
            } catch (e: InterruptedException) {
                break
            }

            if (currentThread != simulationThread || !isRunning) break
            addLog(generateSimulatedLog())
        }
    }

    companion object {
        private val LOG_LEVELS = setOf('V', 'D', 'I', 'W', 'E', 'F', 'A')

        private val simulatedTags = listOf(
            "ActivityManager", "PackageManager", "WindowManager", "WifiService",
            "BatteryService", "PowerManagerService", "dalvikvm", "Kernel",
            "SystemUI", "Sensors", "BluetoothAdapter", "NotificationService", "AudioService"
        )

        private val simulatedMessages = mapOf(
            "ActivityManager" to listOf(
                "Start proc %d:com.google.android.apps.maps/u0a123 for service...",
                "Activity paused: com.android.launcher3/.Launcher",
                "Activity resumed: com.uprasenjeet.logpaper/.MainActivity",
                "Killing %d:com.android.chrome/u0a95 (adj 905): empty #17",
                "Reported process state changed: active PID=%d",
                "ANR in com.example.sluggishapp (time outbound: 5000ms)"
            ),
            "PackageManager" to listOf(
                "Querying compiler stats for com.uprasenjeet.logpaper",
                "Resolved intent: Intent { act=android.intent.action.MAIN cat=[android.intent.category.LAUNCHER] ... }",
                "Package com.example.newapp installed successfully",
                "Updating package signatures for uid %d"
            ),
            "WifiService" to listOf(
                "getConnectionInfo: RSSI=%d, SSID=\"Intranet_5G\", BSSID=00:11:22:33:44:55",
                "setWifiEnabled: true, PID=%d",
                "Connection state changed: CONNECTED",
                "RSSI polling triggered: signal level = %d/4"
            ),
            "BatteryService" to listOf(
                "update battery status: level=%d, temp=310, status=3",
                "Battery low warning: capacity left %d%%",
                "Charger connected: type=AC, current=%dmA"
            ),
            "dalvikvm" to listOf(
                "GC_CONCURRENT freed %dK, 12%% free 9543K/10240K, paused 2ms+3ms",
                "JIT compiled com.uprasenjeet.logpaper.LogWallpaperService.draw (1200 bytes)",
                "Growing heap (total allocated 23M) by %dKB"
            ),
            "Kernel" to listOf(
                "[ %d.120531] wlan: [1544:I :WDA] wda_rx_packet_cb: Rx packet received, size=64",
                "[ %d.256891] cpu_latency_accuracy: active_latency=120, target=100",
                "[ %d.902341] binder: %d:%d transaction failed 29189/0, status -22",
                "[ %d.004128] thermal_zone0: temp=39500 (39.5 C)"
            ),
            "WindowManager" to listOf(
                "Layout passes complete: visible windows=%d",
                "relayoutWindow: com.android.launcher3/com.android.launcher3.uioverrides.QuickstepLauncher",
                "Keyguard visibility changed: isShowing=false"
            ),
            "PowerManagerService" to listOf(
                "Screen turned on, reason=USER_ACTIVITY",
                "Go to sleep: reason=timeout, duration=%d ms",
                "Adjusting brightness override: %d"
            ),
            "SystemUI" to listOf(
                "Updating notification icons: active count=%d",
                "StatusBarState changed to SHADE",
                "QuickSettings: updating tile states"
            ),
            "Sensors" to listOf(
                "SensorHub: Registering sensor: Accelerometer, delay=%dms",
                "SensorEvent: value=[0.02, 9.81, -0.15]",
                "Gravity sensor active: state=RUNNING"
            ),
            "BluetoothAdapter" to listOf(
                "Adapter state changed: STATE_OFF -> STATE_ON",
                "Scanning started with scanMode=%d",
                "Connected to remote device 00:AA:BB:CC:DD:EE"
            ),
            "NotificationService" to listOf(
                "EnqueueNotificationInternal: pkg=com.uprasenjeet.logpaper, id=%d",
                "Cancelling notification from pkg=com.whatsapp, id=%d"
            ),
            "AudioService" to listOf(
                "adjustStreamVolume: streamType=%d, direction=1, flags=0",
                "setSpeakerphoneOn: false, PID=%d",
                "Routing audio output to: Built-in Speaker"
            )
        )

        internal fun formatSimulatedMessage(template: String, v1: Int, v2: Int, v3: Int): String {
            var idx = template.indexOf('%')
            if (idx == -1) return template

            val sb = StringBuilder(template.length + 16)
            var cursor = 0
            var argIndex = 0
            while (idx != -1 && idx + 1 < template.length) {
                val spec = template[idx + 1]
                when (spec) {
                    'd' -> {
                        sb.append(template, cursor, idx)
                        when (argIndex) {
                            0 -> sb.append(v1)
                            1 -> sb.append(v2)
                            else -> sb.append(v3)
                        }
                        argIndex++
                        cursor = idx + 2
                    }
                    '%' -> {
                        sb.append(template, cursor, idx)
                        sb.append('%')
                        cursor = idx + 2
                    }
                    else -> {
                        sb.append(template, cursor, idx + 1)
                        cursor = idx + 1
                    }
                }
                idx = template.indexOf('%', cursor)
            }
            sb.append(template, cursor, template.length)
            return sb.toString()
        }

        internal fun parseBriefLog(line: String): LogLine? {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return null

            if ((trimmed.contains("LogPaper") || trimmed.contains("LogStreamer")) &&
                (trimmed.contains("render") || trimmed.contains("draw") || trimmed.contains("fps"))
            ) {
                return null
            }

            if (trimmed.length > 2 && trimmed[1] == '/' && trimmed[0] in LOG_LEVELS) {
                val level = trimmed[0]
                val colonIdx = trimmed.indexOf(':', startIndex = 2)
                if (colonIdx != -1) {
                    var tagStart = 2
                    while (tagStart < colonIdx && trimmed[tagStart] <= ' ') {
                        tagStart++
                    }
                    var tagEnd = colonIdx
                    val parenIdx = trimmed.indexOf('(', startIndex = tagStart)
                    if (parenIdx != -1 && parenIdx < colonIdx) {
                        tagEnd = parenIdx
                    }
                    while (tagEnd > tagStart && trimmed[tagEnd - 1] <= ' ') {
                        tagEnd--
                    }
                    var msgStart = colonIdx + 1
                    while (msgStart < trimmed.length && trimmed[msgStart] <= ' ') {
                        msgStart++
                    }
                    val tag = trimmed.substring(tagStart, tagEnd)
                    val message = trimmed.substring(msgStart)
                    return LogLine(level, tag, message)
                }
            }

            return LogLine('I', "System", trimmed)
        }
    }
}
