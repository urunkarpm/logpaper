# LogPaper Advanced Features Architectural Design Spec

> **Date:** 2026-09-08  
> **Status:** APPROVED  
> **Target Package:** `com.uprasenjeet.logpaper`  
> **Scope:** Touch Gestures, CRT Retro Visual Effects, Custom Theme/Font Engine, Haptic Alerts & Error Analytics

---

## 1. Overview & Goals

LogPaper currently streams live/simulated Android logs as a live wallpaper with basic Matrix and Console visual styles. This specification defines the architecture for three major feature additions:

1. **Interactive Touch Gestures & Log Pause/Inspection:** Double-tap on home screen to pause/resume streaming, drag to scroll back up and inspect log history.
2. **CRT Retro Engine & Custom Theme/Font System:** CRT scanlines, vignette phosphor glow, custom color pickers, and user `.ttf`/`.otf` font file importing via Storage Access Framework (SAF).
3. **Haptic Crash Alerts & Error Analytics:** Haptic pulses on Warning/Error/Fatal log events, and real-time log event velocity tracking.

---

## 2. Architecture & Subsystems

```
┌────────────────────────────────────────────────────────────────────────┐
│                          MainActivity & UI                             │
│       (MainScreen.kt - Custom Theme Pickers, SAF Font Selector)       │
└──────────────────────────────────┬─────────────────────────────────────┘
                                   │ SharedPrefs / Storage URIs
┌──────────────────────────────────▼─────────────────────────────────────┐
│                       LogWallpaperService                              │
├──────────────────────────────────┬─────────────────────────────────────┤
│  LogEngine (WallpaperEngine)     │  Graphics & Effect Subsystems       │
│  ├── setTouchEventsEnabled(true) │  ├── CrtEffectRenderer (Scanlines)  │
│  ├── GestureDetector             │  ├── CustomFontLoader (.ttf/.otf)   │
│  └── HapticAlertManager          │  └── ThemeColorPalette              │
└──────────────────────────────────┴─────────────────────────────────────┘
                                   ▲
                                   │ Log Events / Callbacks
┌──────────────────────────────────┴─────────────────────────────────────┐
│                          LogStreamer                                   │
│  ├── AtomicInteger O(1) Queue                                          │
│  └── ErrorAnalyticsTracker (Errors/min, Warnings/min)                  │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 3. Subsystem Detailed Design

### 3.1 Touch Gestures & History Inspection (`LogWallpaperService.kt`)
- **Touch Event Enablement:** In `LogWallpaperService.LogEngine.onCreate()`, call `setTouchEventsEnabled(true)`.
- **Gesture Detection:** Instantiate `GestureDetector` with custom `SimpleOnGestureListener`:
  - `onDoubleTap()`: Toggles `isPaused` state.
  - `onScroll()`: Updates `targetScrollY` manually, enabling the user to drag up/down through history.
- **Visual Feedback:** When `isPaused == true`, render a subtle `[PAUSED - DOUBLE TAP TO RESUME]` top banner on the wallpaper canvas using high-contrast highlight paint.
- **Auto-Resume Timer:** If paused by user touch, start a 10-second inactivity timer that auto-resumes live streaming if no further gestures occur.

### 3.2 CRT Retro Engine & Custom Fonts (`LogWallpaperService.kt` & `MainScreen.kt`)
- **CRT Scanlines Renderer:**
  - Pre-allocate a full-screen scanline overlay paint with horizontal striped shader or drawn line loops (`y += 4.dp`).
  - Render with adjustable opacity (~10%-20%) toggled via `key_crt_scanlines_enabled`.
- **CRT Phosphor Vignette:**
  - Use `RadialGradient` from screen center to edges to simulate CRT curved glass luminance falloff.
- **Custom Font Loader:**
  - Add Storage Access Framework picker in `MainScreen.kt` using `rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument())`.
  - Persist selected file URI in `SharedPreferences` (`key_custom_font_uri`).
  - In `LogWallpaperService`, read font file stream / copy to cache directory, then instantiate `Typeface.createFromFile(...)` for `textPaint`.
- **Custom Theme Colors:**
  - Expose preferences for `key_color_bg`, `key_color_text`, `key_color_highlight`, and `key_color_rain`.

### 3.3 Haptic Alerts & Error Analytics (`LogStreamer.kt` & `LogWallpaperService.kt`)
- **Haptic Feedback:**
  - Instantiate `Vibrator` / `VibratorManager` in `LogWallpaperService`.
  - On receiving `'E'`, `'W'`, or `'F'` logs while wallpaper is visible, trigger `VibrationEffect.createPredefined(EFFECT_CLICK)` or custom duration pulse.
- **Log Analytics Tracking:**
  - Add `ErrorAnalyticsTracker` inside `LogStreamer.kt` to compute rolling 60-second error rates (`errorsPerMinute`, `warningsPerMinute`).
  - Expose metrics to `MainScreen.kt` preview terminal and optional wallpaper header overlay.

---

## 4. Verification & Testing Strategy

1. **Unit Tests:**
   - Test `ErrorAnalyticsTracker` rolling window counter accuracy.
   - Test preference migration and fallback font loading when URI is invalid.
2. **Instrumented Tests:**
   - Run `.\gradlew.bat compileDebugAndroidTestKotlin` and `.\gradlew.bat test`.
3. **Build & Package:**
   - Verify zero regression via `.\gradlew.bat assembleDebug`.
