# LogPaper Advanced Features Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement interactive touch gestures, CRT retro visual engine, SAF custom font selector, and haptic crash alerts with error analytics for LogPaper live wallpaper.

**Architecture:** Extend `LogWallpaperService.LogEngine` with gesture detection and CRT scanline Canvas rendering. Add `ErrorAnalyticsTracker` to `LogStreamer` for rolling error metrics. Expose SAF font picking and theme customization options in `MainScreen`.

**Tech Stack:** Kotlin, Android WallpaperService, Jetpack Compose, Material 3, Canvas API, Android Vibrator/VibratorManager, Storage Access Framework (SAF).

**Spec:** `docs/superpowers/specs/2026-09-08-logpaper-advanced-features-design.md`

## Global Constraints
- Target SDK: 36 | Min SDK: 24
- Monospace Typography: Must use `ComposeFontFamily.Monospace` for log columns
- Queue Operations: $O(1)$ lock-free queue size maintenance with `AtomicInteger`
- Locale Formatting: Must explicitly pass `Locale.US` to `String.format`

---

### Task 1: Rolling Error Analytics Tracker & Unit Tests

**Files:**
- Create: `app/src/main/java/com/uprasenjeet/logpaper/data/ErrorAnalyticsTracker.kt`
- Create: `app/src/test/java/com/uprasenjeet/logpaper/data/ErrorAnalyticsTrackerTest.kt`
- Modify: `app/src/main/java/com/uprasenjeet/logpaper/LogStreamer.kt`

**Interfaces:**
- Consumes: `LogLine(level: Char, tag: String, message: String)`
- Produces: `ErrorAnalyticsTracker.getErrorsPerMinute(): Int`, `ErrorAnalyticsTracker.getWarningsPerMinute(): Int`

- [ ] **Step 1: Write failing unit test for ErrorAnalyticsTracker**

```kotlin
package com.uprasenjeet.logpaper.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorAnalyticsTrackerTest {

    @Test
    fun testTrackErrorsAndWarnings() {
        val tracker = ErrorAnalyticsTracker()
        tracker.track('E')
        tracker.track('E')
        tracker.track('W')
        tracker.track('I')

        assertEquals(2, tracker.getErrorsPerMinute())
        assertEquals(1, tracker.getWarningsPerMinute())
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `.\gradlew.bat test`
Expected: FAIL with Unresolved reference `ErrorAnalyticsTracker`

- [ ] **Step 3: Implement ErrorAnalyticsTracker**

```kotlin
package com.uprasenjeet.logpaper.data

import java.util.concurrent.ConcurrentLinkedQueue

class ErrorAnalyticsTracker {
    private val timestampsE = ConcurrentLinkedQueue<Long>()
    private val timestampsW = ConcurrentLinkedQueue<Long>()

    fun track(level: Char) {
        val now = System.currentTimeMillis()
        when (level) {
            'E', 'F' -> timestampsE.add(now)
            'W' -> timestampsW.add(now)
        }
        cleanOld(now)
    }

    private fun cleanOld(now: Long) {
        val threshold = now - 60_000L
        while ((timestampsE.peek() ?: Long.MAX_VALUE) < threshold) {
            timestampsE.poll()
        }
        while ((timestampsW.peek() ?: Long.MAX_VALUE) < threshold) {
            timestampsW.poll()
        }
    }

    fun getErrorsPerMinute(): Int {
        cleanOld(System.currentTimeMillis())
        return timestampsE.size
    }

    fun getWarningsPerMinute(): Int {
        cleanOld(System.currentTimeMillis())
        return timestampsW.size
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `.\gradlew.bat test`
Expected: PASS

- [ ] **Step 5: Integrate ErrorAnalyticsTracker into LogStreamer**

In `LogStreamer.kt`:
```kotlin
val analyticsTracker = com.uprasenjeet.logpaper.data.ErrorAnalyticsTracker()

private fun addLog(log: LogLine) {
    analyticsTracker.track(log.level)
    rawLogs.add(log)
    // ...
}
```

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/uprasenjeet/logpaper/data/ErrorAnalyticsTracker.kt app/src/test/java/com/uprasenjeet/logpaper/data/ErrorAnalyticsTrackerTest.kt app/src/main/java/com/uprasenjeet/logpaper/LogStreamer.kt
git commit -m "feat: add rolling error analytics tracker with unit tests"
```

---

### Task 2: Interactive Touch Gestures & History Inspection

**Files:**
- Modify: `app/src/main/java/com/uprasenjeet/logpaper/LogWallpaperService.kt`

**Interfaces:**
- Consumes: Android `MotionEvent`, `WallpaperService.Engine.setTouchEventsEnabled(true)`
- Produces: `isPaused` state toggle, manual history scroll offsets, paused banner canvas rendering

- [ ] **Step 1: Enable touch events and add GestureDetector to LogEngine**

In `LogWallpaperService.kt`:
```kotlin
private var isPaused = false
private lateinit var gestureDetector: android.view.GestureDetector

override fun onCreate(surfaceHolder: SurfaceHolder) {
    super.onCreate(surfaceHolder)
    setTouchEventsEnabled(true)
    
    gestureDetector = android.view.GestureDetector(this@LogWallpaperService, object : android.view.GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
            isPaused = !isPaused
            return true
        }

        override fun onScroll(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            targetScrollY = (targetScrollY + distanceY).coerceIn(0f, maxOf(0f, displayLines.size * lineHeight - screenHeight))
            isPaused = true
            return true
        }
    })
}

override fun onTouchEvent(event: android.view.MotionEvent) {
    gestureDetector.onTouchEvent(event)
}
```

- [ ] **Step 2: Add visual paused banner on wallpaper Canvas**

In `LogWallpaperService.drawFrame()`:
```kotlin
if (isPaused) {
    val bannerPaint = Paint().apply {
        color = Color.argb(180, 255, 170, 0)
        textSize = 14 * resources.displayMetrics.scaledDensity
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    canvas.drawText("[PAUSED - DOUBLE TAP TO RESUME]", charWidth, lineHeight * 1.5f, bannerPaint)
}
```

- [ ] **Step 3: Verify compilation**

Run: `.\gradlew.bat compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/uprasenjeet/logpaper/LogWallpaperService.kt
git commit -m "feat: add double-tap pause and drag-scroll history gestures"
```

---

### Task 3: CRT Retro Engine & Custom Theme/Font Picker

**Files:**
- Modify: `app/src/main/java/com/uprasenjeet/logpaper/LogWallpaperService.kt`
- Modify: `app/src/main/java/com/uprasenjeet/logpaper/ui/main/MainScreen.kt`

**Interfaces:**
- Consumes: Storage Access Framework file URIs (`key_custom_font_uri`), scanline overlay state (`key_crt_scanlines`)
- Produces: CRT scanlines Canvas overlay, custom `Typeface` loading

- [ ] **Step 1: Add CRT Scanlines rendering in LogWallpaperService**

In `LogWallpaperService.kt`:
```kotlin
private var isCrtEnabled = false

private fun drawCrtOverlay(canvas: Canvas) {
    val scanlinePaint = Paint().apply {
        color = Color.argb(30, 0, 0, 0)
        strokeWidth = 2f
    }
    var y = 0f
    while (y < screenHeight) {
        canvas.drawLine(0f, y, screenWidth.toFloat(), y, scanlinePaint)
        y += 4f
    }
}
```

- [ ] **Step 2: Add SAF Custom Font Selector in MainScreen**

In `MainScreen.kt`:
```kotlin
val fontPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
) { uri ->
    uri?.let {
        context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        savePref("key_custom_font_uri", it.toString())
    }
}
```

- [ ] **Step 3: Verify compilation & tests**

Run: `.\gradlew.bat assembleDebug test`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/uprasenjeet/logpaper/LogWallpaperService.kt app/src/main/java/com/uprasenjeet/logpaper/ui/main/MainScreen.kt
git commit -m "feat: add CRT scanline overlay and SAF custom font picker"
```

---

### Task 4: Haptic Crash Alerts & Integration Verification

**Files:**
- Modify: `app/src/main/java/com/uprasenjeet/logpaper/LogWallpaperService.kt`

**Interfaces:**
- Consumes: Log severity `'W'`, `'E'`, `'F'` events
- Produces: System haptic vibration pulse via `Vibrator` / `VibratorManager`

- [ ] **Step 1: Add Haptic Alert trigger on Error/Fatal logs**

In `LogWallpaperService.kt`:
```kotlin
private fun triggerHapticAlert(level: Char) {
    if (!isVisible) return
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(40)
            }
        }
    } catch (e: Exception) {
        // Ignore permission or hardware issues
    }
}
```

- [ ] **Step 2: Run full build and test suite**

Run: `.\gradlew.bat assembleDebug test compileDebugAndroidTestKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add app/src/main/java/com/uprasenjeet/logpaper/LogWallpaperService.kt
git commit -m "feat: add haptic crash alert vibrations for error log events"
```
