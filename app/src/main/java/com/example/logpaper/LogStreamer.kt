package com.example.logpaper

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.ConcurrentLinkedQueue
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

class LogStreamer(private val context: Context) {
    private var logcatProcess: Process? = null
    private var logcatThread: Thread? = null
    private var simulationThread: Thread? = null
    private var isRunning = false

    // Raw log lines history (thread-safe)
    private val rawLogs = ConcurrentLinkedQueue<LogLine>()
    private val maxRawLogs = 500

    // Callback when a new log line is added
    var onLogAdded: ((LogLine) -> Unit)? = null

    private val random = Random(System.currentTimeMillis())

    private val simulatedTags = listOf(
        "ActivityManager", "PackageManager", "WindowManager", "WifiService", 
        "BatteryService", "PowerManagerService", "dalvikvm", "Kernel", 
        "SystemUI", "Sensors", "BluetoothAdapter", "NotificationService", "AudioService"
    )

    private val simulatedMessages = mapOf(
        "ActivityManager" to listOf(
            "Start proc %d:com.google.android.apps.maps/u0a123 for service...",
            "Activity paused: com.android.launcher3/.Launcher",
            "Activity resumed: com.example.logpaper/.MainActivity",
            "Killing %d:com.android.chrome/u0a95 (adj 905): empty #17",
            "Reported process state changed: active PID=%d",
            "ANR in com.example.sluggishapp (time outbound: 5000ms)"
        ),
        "PackageManager" to listOf(
            "Querying compiler stats for com.example.logpaper",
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
            "JIT compiled com.example.logpaper.LogWallpaperService.draw (1200 bytes)",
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
            "EnqueueNotificationInternal: pkg=com.example.logpaper, id=%d",
            "Cancelling notification from pkg=com.whatsapp, id=%d"
        ),
        "AudioService" to listOf(
            "adjustStreamVolume: streamType=%d, direction=1, flags=0",
            "setSpeakerphoneOn: false, PID=%d",
            "Routing audio output to: Built-in Speaker"
        )
    )

    init {
        rawLogs.add(LogLine('I', "LogPaper", "Initializing LogPaper Service..."))
        rawLogs.add(LogLine('I', "LogPaper", "Checking system environment..."))
        // Pre-fill with 60 simulated logs so it looks like a busy hacker phone immediately
        for (i in 1..60) {
            val tag = simulatedTags[random.nextInt(simulatedTags.size)]
            val messages = simulatedMessages[tag] ?: listOf("System update ping")
            var rawMsg = messages[random.nextInt(messages.size)]
            
            val val1 = random.nextInt(100, 15000)
            val val2 = random.nextInt(10, 100)
            val val3 = random.nextInt(100, 2000)
            
            val msg = try {
                if (rawMsg.contains("%d") && rawMsg.contains("%%")) {
                    rawMsg.replace("%%", "%").replace("%d", val1.toString())
                } else if (rawMsg.contains("%d")) {
                    rawMsg.format(val1)
                } else if (rawMsg.contains("%dmA")) {
                    rawMsg.format(val3)
                } else {
                    rawMsg
                }
            } catch (e: Exception) {
                rawMsg
            }
            
            val levelRand = random.nextFloat()
            val level = when {
                levelRand < 0.40f -> 'D'
                levelRand < 0.75f -> 'I'
                levelRand < 0.90f -> 'V'
                levelRand < 0.97f -> 'W'
                levelRand < 0.99f -> 'E'
                else -> 'F'
            }
            rawLogs.add(LogLine(level, tag, msg))
        }
    }



    private val logLevels = listOf('V', 'D', 'I', 'W', 'E', 'F')

    @Synchronized
    fun start() {
        if (isRunning) return
        isRunning = true

        // Start reading actual logcat
        val newLogcatThread = Thread {
            readLogcat()
        }
        logcatThread = newLogcatThread
        newLogcatThread.name = "LogcatReaderThread"
        newLogcatThread.start()

        // Start simulation engine to inject simulated logs
        val newSimThread = Thread {
            runSimulation()
        }
        simulationThread = newSimThread
        newSimThread.name = "LogSimulationThread"
        newSimThread.start()
    }

    @Synchronized
    fun stop() {
        if (!isRunning) return
        isRunning = false

        logcatProcess?.destroy()
        logcatProcess = null

        logcatThread?.interrupt()
        logcatThread = null

        simulationThread?.interrupt()
        simulationThread = null
    }

    fun getRawLogs(): List<LogLine> {
        return rawLogs.toList()
    }

    private fun addLog(log: LogLine) {
        rawLogs.add(log)
        while (rawLogs.size > maxRawLogs) {
            rawLogs.poll()
        }
        onLogAdded?.invoke(log)
    }

    private fun readLogcat() {
        val currentThread = Thread.currentThread()
        try {
            // Run logcat in brief format, reading only recent history on startup and continuing to stream
            val builder = ProcessBuilder("logcat", "-v", "brief", "-T", "50")
            val proc = builder.start()
            
            synchronized(this) {
                if (currentThread == logcatThread) {
                    logcatProcess = proc
                } else {
                    proc.destroy()
                    return
                }
            }
            
            val reader = BufferedReader(InputStreamReader(proc.inputStream))
            var line = reader.readLine()
            
            while (currentThread == logcatThread && line != null) {
                val parsed = parseBriefLog(line)
                if (parsed != null) {
                    addLog(parsed)
                }
                line = reader.readLine()
            }
        } catch (e: Exception) {
            if (currentThread == logcatThread) {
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

    private fun parseBriefLog(line: String): LogLine? {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return null
        
        if (trimmed.contains("LogPaper") || trimmed.contains("LogStreamer")) {
            if (!trimmed.contains("render") && !trimmed.contains("draw") && !trimmed.contains("fps")) {
                // Keep startup logs
            } else {
                return null
            }
        }

        try {
            if (trimmed.length > 2 && trimmed[1] == '/' && trimmed[0] in logLevels) {
                val level = trimmed[0]
                val remainder = trimmed.substring(2)
                
                val colonIdx = remainder.indexOf(':')
                if (colonIdx != -1) {
                    var tagWithPid = remainder.substring(0, colonIdx).trim()
                    
                    val parenIdx = tagWithPid.indexOf('(')
                    val tag = if (parenIdx != -1) tagWithPid.substring(0, parenIdx).trim() else tagWithPid
                    
                    val message = remainder.substring(colonIdx + 1).trim()
                    return LogLine(level, tag, message)
                }
            }
        } catch (e: Exception) {
            // Fallback
        }
        
        return LogLine('I', "System", trimmed)
    }

    private fun runSimulation() {
        val currentThread = Thread.currentThread()
        SystemClock.sleep(2500)
        
        while (currentThread == simulationThread) {
            val recentLogsCount = rawLogs.size
            val isFallback = recentLogsCount < 15
            
            // Fast simulation for hacker feel
            val delay = random.nextLong(50, 300)
            
            try {
                SystemClock.sleep(delay)
            } catch (e: InterruptedException) {
                break
            }

            if (currentThread != simulationThread) break

            val tag = simulatedTags[random.nextInt(simulatedTags.size)]
            val messages = simulatedMessages[tag] ?: listOf("System update ping")
            var rawMsg = messages[random.nextInt(messages.size)]
            
            val val1 = random.nextInt(100, 15000)
            val val2 = random.nextInt(10, 100)
            val val3 = random.nextInt(100, 2000)
            
            val msg = try {
                if (rawMsg.contains("%d") && rawMsg.contains("%%")) {
                    rawMsg.replace("%%", "%").replace("%d", val1.toString())
                } else if (rawMsg.contains("%d")) {
                    rawMsg.format(val1)
                } else if (rawMsg.contains("%dmA")) {
                    rawMsg.format(val3)
                } else {
                    rawMsg
                }
            } catch (e: Exception) {
                rawMsg
            }
            
            val levelRand = random.nextFloat()
            val level = when {
                levelRand < 0.40f -> 'D'
                levelRand < 0.75f -> 'I'
                levelRand < 0.90f -> 'V'
                levelRand < 0.97f -> 'W'
                levelRand < 0.99f -> 'E'
                else -> 'F'
            }
            
            addLog(LogLine(level, tag, msg))
        }
    }
}
