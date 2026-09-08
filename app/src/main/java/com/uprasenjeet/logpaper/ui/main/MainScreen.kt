package com.uprasenjeet.logpaper.ui.main

import android.Manifest
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily as ComposeFontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uprasenjeet.logpaper.R
import com.uprasenjeet.logpaper.LogWallpaperService
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val GoogleSans = ComposeFontFamily(
    Font(R.font.googlesans_regular)
)

val ActualMonospace = ComposeFontFamily.Monospace

object FontFamily {
    val Monospace = ActualMonospace
    val SansSerif = GoogleSans
    val Default = ComposeFontFamily.Default
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val prefs = remember {
        context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)
    }

    // Settings States
    var selectedTheme by remember { mutableStateOf(prefs.getString("key_theme", "matrix") ?: "matrix") }
    var selectedMatrixColor by remember { mutableStateOf(prefs.getString("key_matrix_color", "green") ?: "green") }
    var filterLevel by remember { mutableStateOf(prefs.getString("key_filter_level", "V") ?: "V") }
    var filterTags by remember { mutableStateOf(prefs.getString("key_filter_tags", "") ?: "") }
    var highlightKeyword by remember { mutableStateOf(prefs.getString("key_highlight_keyword", "") ?: "") }
    var isBatterySaverEnabled by remember { mutableStateOf(prefs.getBoolean("key_battery_saver_enabled", true)) }
    
    var textSize by remember { mutableStateOf(prefs.getFloat("key_text_size", 12f)) }
    var scrollSpeed by remember { mutableStateOf(prefs.getFloat("key_scroll_speed", 1.0f)) }
    var isMatrixRainEnabled by remember { mutableStateOf(prefs.getBoolean("key_matrix_rain", true)) }
    var showTimestamp by remember { mutableStateOf(prefs.getBoolean("key_show_timestamp", true)) }
    var isCrtEnabled by remember { mutableStateOf(prefs.getBoolean("key_crt_scanlines", false)) }
    var customFontUri by remember { mutableStateOf(prefs.getString("key_custom_font_uri", "") ?: "") }
    var isHapticsEnabled by remember { mutableStateOf(prefs.getBoolean("key_haptics_enabled", true)) }

    // Navigation Tab
    var currentTab by remember { mutableStateOf("home") }

    // App/System States
    var isWallpaperActive by remember { mutableStateOf(false) }
    var isPermissionGranted by remember { mutableStateOf(false) }

    // Helper to update system states
    fun updateSystemStates() {
        val wm = context.getSystemService(Context.WALLPAPER_SERVICE) as WallpaperManager
        val info = wm.wallpaperInfo
        isWallpaperActive = info != null && info.packageName == context.packageName
        isPermissionGranted = context.checkSelfPermission(Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        while (true) {
            updateSystemStates()
            delay(1500)
        }
    }

    // Save preferences when they change
    fun savePref(key: String, value: Any) {
        val editor = prefs.edit()
        when (value) {
            is String -> editor.putString(key, value)
            is Float -> editor.putFloat(key, value)
            is Boolean -> editor.putBoolean(key, value)
        }
        editor.apply()
    }

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
                // ignore if permission unsupported
            }
            customFontUri = it.toString()
            savePref("key_custom_font_uri", it.toString())
            Toast.makeText(context, "Custom font updated!", Toast.LENGTH_SHORT).show()
        }
    }

    // Design aesthetics variables based on theme
    val isMatrix = selectedTheme == "matrix"
    val accentColor = if (isMatrix) {
        when (selectedMatrixColor) {
            "red" -> Color(0xFFFF2A2A)     // Crimson Red
            "amber" -> Color(0xFFFFB000)   // Amber Orange
            "blue" -> Color(0xFF00AAFF)    // Cobalt Blue
            else -> Color(0xFF39FF14)      // Classic Matrix Green
        }
    } else {
        Color.White // Clean Crisp White for console theme
    }

    val themeBg = if (isMatrix) Color(0xFF070B07) else Color(0xFF121214)
    val cardBg = if (isMatrix) Color(0xFF0E140E) else Color(0xFF1D1D23)
    val textColor = if (isMatrix) {
        when (selectedMatrixColor) {
            "red" -> Color(0xFFFF8888)
            "amber" -> Color(0xFFFFCC88)
            "blue" -> Color(0xFF88CCFF)
            else -> Color(0xFF88FF88)
        }
    } else {
        Color(0xFFE2E2E8)
    }
    val buttonBg = if (isMatrix) Color(0xFF152A15) else Color(0xFF263A4D)
    val surfaceBorder = accentColor.copy(alpha = 0.24f)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "LOGPAPER",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                            fontSize = 20.sp
                        )
                        BlinkingCursor(color = accentColor)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = themeBg,
                    titleContentColor = accentColor
                )
            )
        },
        containerColor = themeBg
    ) { paddingValues ->
        Box(
            modifier = modifier
                .padding(paddingValues)
                .fillMaxSize()
                .background(themeBg)
        ) {
            Crossfade(
                targetState = currentTab,
                animationSpec = tween(300),
                modifier = Modifier.fillMaxSize(),
                label = "tab_fade"
            ) { tab ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 16.dp,
                            bottom = if (tab == "home") 16.dp else 96.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (tab == "home") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "LIVE WALLPAPER CONTROL",
                                fontFamily = ActualMonospace,
                                fontWeight = FontWeight.Bold,
                                color = accentColor,
                                fontSize = 12.sp,
                                letterSpacing = 0.8.sp
                            )
                            Text(
                                text = "Choose a visual style, then preview the log stream before applying it.",
                                fontFamily = FontFamily.SansSerif,
                                color = textColor.copy(alpha = 0.72f),
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                        }

                        // 1. Wallpaper Activation Status Card
                        Card(
                            colors = CardDefaults.cardColors(containerColor = cardBg),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, surfaceBorder, RoundedCornerShape(16.dp)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                horizontalAlignment = Alignment.Start,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Start,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    PulsingIndicator(isActive = isWallpaperActive, activeColor = accentColor)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isWallpaperActive) "WALLPAPER STATUS: ACTIVE" else "WALLPAPER STATUS: INACTIVE",
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isWallpaperActive) accentColor else Color.Gray,
                                        fontSize = 14.sp
                                    )
                                }

                                Text(
                                    text = if (isWallpaperActive) "Your phone is displaying the current LogPaper configuration." else "Apply LogPaper to see this configuration on your home screen.",
                                    fontFamily = FontFamily.SansSerif,
                                    color = textColor.copy(alpha = 0.70f),
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp
                                )

                                Button(
                                    onClick = {
                                        try {
                                            val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                                                putExtra(
                                                    WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                                                    ComponentName(context, LogWallpaperService::class.java)
                                                )
                                            }
                                            context.startActivity(intent)
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "Could not open wallpaper picker", Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = buttonBg),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, accentColor, RoundedCornerShape(8.dp)),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        text = if (isWallpaperActive) "CONFIGURE LIVE WALLPAPER" else "SET AS LIVE WALLPAPER",
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = accentColor,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }

                        // 2. Theme Selection Cards
                        Text(
                            text = "VISUAL STYLE",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                            fontSize = 12.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ThemeSelectionCard(
                                title = "Matrix Digital",
                                subtitle = "Neon code streams",
                                isSelected = selectedTheme == "matrix",
                                themeColor = accentColor,
                                cardColor = cardBg,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    selectedTheme = "matrix"
                                    savePref("key_theme", "matrix")
                                }
                            )

                            ThemeSelectionCard(
                                title = "Vibrant Console",
                                subtitle = "Color-coded log levels",
                                isSelected = selectedTheme == "colorful",
                                themeColor = Color.White,
                                cardColor = cardBg,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    selectedTheme = "colorful"
                                    savePref("key_theme", "colorful")
                                }
                            )
                        }

                        // 3. Matrix Accent Colors Selection (Only visible when Matrix is selected)
                        if (isMatrix) {
                            Text(
                            text = "ACCENT COLOR",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = accentColor,
                                fontSize = 12.sp
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                MatrixColorDot("green", Color(0xFF39FF14), selectedMatrixColor) {
                                    selectedMatrixColor = "green"
                                    savePref("key_matrix_color", "green")
                                }
                                MatrixColorDot("red", Color(0xFFFF2A2A), selectedMatrixColor) {
                                    selectedMatrixColor = "red"
                                    savePref("key_matrix_color", "red")
                                }
                                MatrixColorDot("amber", Color(0xFFFFB000), selectedMatrixColor) {
                                    selectedMatrixColor = "amber"
                                    savePref("key_matrix_color", "amber")
                                }
                                MatrixColorDot("blue", Color(0xFF00AAFF), selectedMatrixColor) {
                                    selectedMatrixColor = "blue"
                                    savePref("key_matrix_color", "blue")
                                }
                            }
                        }

                        Text(
                            text = "LIVE PREVIEW",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                            fontSize = 12.sp
                        )

                        PreviewTerminal(
                            themeType = selectedTheme,
                            matrixColorKey = selectedMatrixColor,
                            textSizeSp = textSize,
                            isMatrixRainEnabled = isMatrixRainEnabled && isMatrix,
                            showTimestamp = showTimestamp,
                            filterLevelKey = filterLevel,
                            filterTagsKey = filterTags,
                            highlightKeywordKey = highlightKeyword,
                            cardBg = cardBg,
                            accentColor = accentColor
                        )
                    } else {
                        // 4. Customize Options Card
                        Card(
                            colors = CardDefaults.cardColors(containerColor = cardBg),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, surfaceBorder, RoundedCornerShape(16.dp)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Text(
                                    text = "APPEARANCE & MOTION",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor,
                                    fontSize = 13.sp
                                )

                                // Text Size Slider
                                Column {
                                    Text(
                                        text = "Text size  •  ${textSize.toInt()} sp",
                                        fontFamily = FontFamily.Monospace,
                                        color = textColor,
                                        fontSize = 12.sp
                                    )
                                    Slider(
                                        value = textSize,
                                        onValueChange = {
                                            textSize = it
                                            savePref("key_text_size", it)
                                        },
                                        valueRange = 8f..20f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = accentColor,
                                            activeTrackColor = accentColor,
                                            inactiveTrackColor = accentColor.copy(alpha = 0.2f)
                                        )
                                    )
                                }

                                // Scroll Speed Slider
                                Column {
                                    Text(
                                        text = "Scroll speed  •  ${String.format(Locale.US, "%.1fx", scrollSpeed)}",
                                        fontFamily = FontFamily.Monospace,
                                        color = textColor,
                                        fontSize = 12.sp
                                    )
                                    Slider(
                                        value = scrollSpeed,
                                        onValueChange = {
                                            scrollSpeed = it
                                            savePref("key_scroll_speed", it)
                                        },
                                        valueRange = 0.5f..3.0f,
                                        colors = SliderDefaults.colors(
                                            thumbColor = accentColor,
                                            activeTrackColor = accentColor,
                                            inactiveTrackColor = accentColor.copy(alpha = 0.2f)
                                        )
                                    )
                                }

                                HorizontalDivider(color = accentColor.copy(alpha = 0.2f))

                                // Matrix rain toggle
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Matrix digital rain",
                                            fontFamily = FontFamily.Monospace,
                                            color = if (isMatrix) textColor else textColor.copy(alpha = 0.4f),
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = if (isMatrix) "Add falling characters behind the log stream" else "Available when Matrix Digital is selected",
                                            fontFamily = FontFamily.Monospace,
                                            color = Color.Gray,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Switch(
                                        checked = isMatrixRainEnabled,
                                        onCheckedChange = {
                                            isMatrixRainEnabled = it
                                            savePref("key_matrix_rain", it)
                                        },
                                        enabled = isMatrix,
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = accentColor,
                                            checkedTrackColor = accentColor.copy(alpha = 0.5f)
                                        )
                                    )
                                }

                                // Show Timestamp toggle
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Show timestamps",
                                            fontFamily = FontFamily.Monospace,
                                            color = textColor,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = "Include [HH:MM:SS] in logs",
                                            fontFamily = FontFamily.Monospace,
                                            color = Color.Gray,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Switch(
                                        checked = showTimestamp,
                                        onCheckedChange = {
                                            showTimestamp = it
                                            savePref("key_show_timestamp", it)
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = accentColor,
                                            checkedTrackColor = accentColor.copy(alpha = 0.5f)
                                        )
                                    )
                                }

                                HorizontalDivider(color = accentColor.copy(alpha = 0.2f))

                                // Battery Saver Optimization Toggle
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Battery optimization",
                                            fontFamily = FontFamily.Monospace,
                                            color = textColor,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = "Drops FPS to 30 and disables digital rain when battery <20% or system saver active",
                                            fontFamily = FontFamily.Monospace,
                                            color = Color.Gray,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Switch(
                                        checked = isBatterySaverEnabled,
                                        onCheckedChange = {
                                            isBatterySaverEnabled = it
                                            savePref("key_battery_saver_enabled", it)
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = accentColor,
                                            checkedTrackColor = accentColor.copy(alpha = 0.5f)
                                        )
                                    )
                                }

                                HorizontalDivider(color = accentColor.copy(alpha = 0.2f))

                                // CRT scanlines toggle
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "CRT scanlines",
                                            fontFamily = FontFamily.Monospace,
                                            color = textColor,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = "Simulates retro cathode ray tube monitor scanlines",
                                            fontFamily = FontFamily.Monospace,
                                            color = Color.Gray,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Switch(
                                        checked = isCrtEnabled,
                                        onCheckedChange = {
                                            isCrtEnabled = it
                                            savePref("key_crt_scanlines", it)
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = accentColor,
                                            checkedTrackColor = accentColor.copy(alpha = 0.5f)
                                        )
                                    )
                                }

                                HorizontalDivider(color = accentColor.copy(alpha = 0.2f))

                                // Haptic crash vibration toggle
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Haptic crash vibration",
                                            fontFamily = FontFamily.Monospace,
                                            color = textColor,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            text = "Triggers subtle vibration pulse when Warning, Error, or Fatal log occurs",
                                            fontFamily = FontFamily.Monospace,
                                            color = Color.Gray,
                                            fontSize = 10.sp
                                        )
                                    }
                                    Switch(
                                        checked = isHapticsEnabled,
                                        onCheckedChange = {
                                            isHapticsEnabled = it
                                            savePref("key_haptics_enabled", it)
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = accentColor,
                                            checkedTrackColor = accentColor.copy(alpha = 0.5f)
                                        )
                                    )
                                }

                                HorizontalDivider(color = accentColor.copy(alpha = 0.2f))

                                // Custom Monospace Font Selector
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Custom font typography",
                                        fontFamily = FontFamily.Monospace,
                                        color = textColor,
                                        fontSize = 13.sp
                                    )
                                    Text(
                                        text = "Load custom .ttf or .otf monospace fonts via Storage Access Framework",
                                        fontFamily = FontFamily.SansSerif,
                                        color = textColor.copy(alpha = 0.65f),
                                        fontSize = 11.sp
                                    )

                                    Button(
                                        onClick = {
                                            fontPickerLauncher.launch(arrayOf("font/*", "application/octet-stream", "*/*"))
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = buttonBg),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(1.dp, accentColor.copy(alpha = 0.6f), RoundedCornerShape(8.dp)),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Text(
                                            text = "CHOOSE CUSTOM FONT (.TTF/.OTF)",
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            color = accentColor,
                                            fontSize = 12.sp
                                        )
                                    }

                                    if (customFontUri.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Active: Custom font loaded",
                                                fontFamily = FontFamily.Monospace,
                                                color = accentColor,
                                                fontSize = 11.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(
                                                onClick = {
                                                    customFontUri = ""
                                                    savePref("key_custom_font_uri", "")
                                                    Toast.makeText(context, "Reset to default font", Toast.LENGTH_SHORT).show()
                                                }
                                            ) {
                                                Text(
                                                    text = "RESET TO DEFAULT",
                                                    fontFamily = FontFamily.Monospace,
                                                    color = Color(0xFFFF5252),
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = "Active: Default Monospace",
                                            fontFamily = FontFamily.Monospace,
                                            color = Color.Gray,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }

                        // 5. Filtering and Highlighting Customization Card
                        Card(
                            colors = CardDefaults.cardColors(containerColor = cardBg),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, surfaceBorder, RoundedCornerShape(16.dp)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Text(
                                    text = "FILTER THE STREAM",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor,
                                    fontSize = 13.sp
                                )

                                // Severity Filter Level Chips
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Show this level and above",
                                        fontFamily = FontFamily.Monospace,
                                        color = textColor,
                                        fontSize = 12.sp
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val levels = listOf("V", "D", "I", "W", "E")
                                        levels.forEach { lvl ->
                                            val isSelected = filterLevel == lvl
                                            val chipBg = if (isSelected) Color.White else Color.White.copy(alpha = 0.12f)
                                            val chipTextColor = if (isSelected) Color.Black else Color.White.copy(alpha = 0.7f)
                                            val chipBorderColor = Color.White.copy(alpha = if (isSelected) 0.8f else 0.2f)
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(chipBg)
                                                    .border(1.dp, chipBorderColor, RoundedCornerShape(6.dp))
                                                    .clickable {
                                                        filterLevel = lvl
                                                        savePref("key_filter_level", lvl)
                                                    }
                                                    .padding(vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = when(lvl) {
                                                        "V" -> "VERB"
                                                        "D" -> "DEBG"
                                                        "I" -> "INFO"
                                                        "W" -> "WARN"
                                                        else -> "ERR"
                                                    },
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold,
                                                    color = chipTextColor,
                                                    fontSize = 10.sp
                                                )
                                            }
                                        }
                                    }
                                }

                                // Exclude/Include Tags Filter Field
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Filter by tag",
                                        fontFamily = FontFamily.Monospace,
                                        color = textColor,
                                        fontSize = 12.sp
                                    )
                                    OutlinedTextField(
                                        value = filterTags,
                                        onValueChange = {
                                            filterTags = it
                                            savePref("key_filter_tags", it)
                                        },
                                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, color = Color.White, fontSize = 12.sp),
                                        placeholder = {
                                            Text(
                                                "-SensorHub,-dalvikvm",
                                                fontFamily = FontFamily.Monospace,
                                                color = Color.Gray,
                                                fontSize = 12.sp
                                            )
                                        },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = accentColor,
                                            unfocusedBorderColor = accentColor.copy(alpha = 0.3f),
                                            focusedLabelColor = accentColor
                                        )
                                    )
                                    Text(
                                        text = "Separate tags with commas. Start a tag with - to hide it.",
                                        fontFamily = FontFamily.SansSerif,
                                        color = textColor.copy(alpha = 0.58f),
                                        fontSize = 11.sp
                                    )
                                }

                                // Keyword Highlight Field
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Highlight text",
                                        fontFamily = FontFamily.Monospace,
                                        color = textColor,
                                        fontSize = 12.sp
                                    )
                                    OutlinedTextField(
                                        value = highlightKeyword,
                                        onValueChange = {
                                            highlightKeyword = it
                                            savePref("key_highlight_keyword", it)
                                        },
                                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, color = Color.White, fontSize = 12.sp),
                                        placeholder = {
                                            Text(
                                                "error, crash, failed",
                                                fontFamily = FontFamily.Monospace,
                                                color = Color.Gray,
                                                fontSize = 12.sp
                                            )
                                        },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = accentColor,
                                            unfocusedBorderColor = accentColor.copy(alpha = 0.3f),
                                            focusedLabelColor = accentColor
                                        )
                                    )
                                }
                            }
                        }

                        // 7. ADB System Log Permission Card
                        Card(
                            colors = CardDefaults.cardColors(containerColor = cardBg),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    width = 1.dp,
                                    color = if (isPermissionGranted) Color(0xFF00C853).copy(alpha = 0.4f) else Color(0xFFFFAB00).copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(16.dp)
                                ),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (isPermissionGranted) "[✓]" else "[!]",
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPermissionGranted) Color(0xFF00C853) else Color(0xFFFFAB00),
                                        fontSize = 14.sp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = if (isPermissionGranted) "System logs connected" else "Using a simulated log stream",
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPermissionGranted) Color(0xFF00C853) else Color(0xFFFFAB00),
                                        fontSize = 12.sp
                                    )
                                }

                                if (!isPermissionGranted) {
                                    Text(
                                        text = "Connect real device logs by granting READ_LOGS from a computer. Until then, the wallpaper uses a realistic simulated stream.",
                                        fontFamily = FontFamily.Monospace,
                                        color = textColor.copy(alpha = 0.8f),
                                        fontSize = 11.sp
                                    )

                                    val adbCommand = "adb shell pm grant ${context.packageName} android.permission.READ_LOGS"

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color.Black.copy(alpha = 0.4f))
                                            .border(1.dp, Color.Gray.copy(alpha = 0.3f), RoundedCornerShape(6.dp))
                                            .padding(8.dp)
                                    ) {
                                        Text(
                                            text = adbCommand,
                                            fontFamily = ActualMonospace,
                                            color = Color.LightGray,
                                            fontSize = 10.sp
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            clipboardManager.setText(AnnotatedString(adbCommand))
                                            Toast.makeText(context, "Command copied to clipboard!", Toast.LENGTH_SHORT).show()
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                        modifier = Modifier
                                            .align(Alignment.End)
                                            .border(1.dp, Color(0xFFFFAB00), RoundedCornerShape(6.dp)),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "COPY COMMAND",
                                            fontFamily = FontFamily.Monospace,
                                            color = Color(0xFFFFAB00),
                                            fontSize = 11.sp
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "System log read permission is active. The live wallpaper is reading real system-wide events and displaying them dynamically.",
                                        fontFamily = FontFamily.Monospace,
                                        color = Color(0xFF00C853).copy(alpha = 0.8f),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Floating Navigation Bar (Liquid Glass Aesthetic)
            Box(
                modifier = Modifier
                    .padding(bottom = 24.dp)
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 320.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(56.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.7f)) // Glass base
                    .border(1.dp, Color.White.copy(alpha = 0.15f), CircleShape) // Glass highlight
            ) {
                // Sliding indicator with spring physics
                val targetOffset = if (currentTab == "home") 4.dp else 140.dp
                val animatedOffset by animateDpAsState(
                    targetValue = targetOffset,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "tab_slide"
                )

                val navIndicatorColor = accentColor

                Box(
                    modifier = Modifier
                        .offset(x = animatedOffset, y = 4.dp)
                        .width(136.dp)
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(navIndicatorColor.copy(alpha = 0.2f))
                        .border(1.5.dp, navIndicatorColor, CircleShape)
                )

                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics {
                                role = Role.Tab
                                contentDescription = "Home"
                            }
                            .clickable { currentTab = "home" },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "⌂ HOME",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = if (currentTab == "home") accentColor else Color.Gray,
                            fontSize = 12.sp
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics {
                                role = Role.Tab
                                contentDescription = "Settings"
                            }
                            .clickable { currentTab = "settings" },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "⚙ SETTINGS",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = if (currentTab == "settings") accentColor else Color.Gray,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MatrixColorDot(
    colorName: String,
    color: Color,
    selectedColor: String,
    onClick: () -> Unit
) {
    val isSelected = colorName == selectedColor
    Box(
        modifier = Modifier
            .size(45.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.2f))
            .border(
                width = if (isSelected) 3.dp else 1.dp,
                color = if (isSelected) color else Color.Gray.copy(alpha = 0.4f),
                shape = CircleShape
            )
            .semantics {
                role = Role.RadioButton
                contentDescription = "$colorName color selection${if (isSelected) ", selected" else ""}"
            }
            .clickable { onClick() }
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(color)
        )
    }
}

@Composable
fun PreviewTerminal(
    themeType: String,
    matrixColorKey: String,
    textSizeSp: Float,
    isMatrixRainEnabled: Boolean,
    showTimestamp: Boolean,
    filterLevelKey: String,
    filterTagsKey: String,
    highlightKeywordKey: String,
    cardBg: Color,
    accentColor: Color
) {
    val isMatrix = themeType == "matrix"
    val terminalBg = Color.Black

    val previewLogs = remember { mutableStateListOf<AnnotatedLog>() }
    val mockLogs = remember {
        listOf(
            AnnotatedLog('I', "OSInit", "Booting Android Kernel..."),
            AnnotatedLog('D', "Kernel", "CPU 0 initialized in 12ms"),
            AnnotatedLog('I', "dalvikvm", "Prewarming JIT cache compiler"),
            AnnotatedLog('I', "ActivityManager", "Starting system server processes"),
            AnnotatedLog('V', "SystemUI", "Inflating status bar UI components"),
            AnnotatedLog('I', "WifiService", "WiFi driver initialized successfully"),
            AnnotatedLog('W', "BatteryService", "Battery temperature elevated: 38.2C"),
            AnnotatedLog('E', "PackageManager", "Package signature mismatch for uid 10321"),
            AnnotatedLog('D', "Sensors", "Accelerometer listener registered: delay=200ms"),
            AnnotatedLog('I', "ActivityManager", "Start proc 2891:com.android.phone/u0a11"),
            AnnotatedLog('V', "AudioService", "adjustStreamVolume: streamType=3, dir=0"),
            AnnotatedLog('I', "BluetoothAdapter", "Discovery started successfully"),
            AnnotatedLog('W', "WindowManager", "Window token is invalid for focus transition"),
            AnnotatedLog('E', "AudioService", "SoundPool failed to load audio sample ID 7")
        )
    }

    LaunchedEffect(themeType) {
        previewLogs.clear()
        for (i in 0..4) {
            previewLogs.add(mockLogs[i])
        }
        var nextIdx = 5
        while (true) {
            delay(1500)
            if (previewLogs.size > 28) {
                previewLogs.removeAt(0)
            }
            previewLogs.add(mockLogs[nextIdx % mockLogs.size])
            nextIdx++
        }
    }

    fun getSeverityIndex(lvl: Char): Int {
        return when (lvl) {
            'V' -> 0
            'D' -> 1
            'I' -> 2
            'W' -> 3
            'E' -> 4
            else -> 0
        }
    }

    // Filter logs for preview
    val filteredPreviewLogs = previewLogs.filter { log ->
        // 1. Level filter
        val minLvlChar = if (filterLevelKey.isNotEmpty()) filterLevelKey[0] else 'V'
        val passesLvl = getSeverityIndex(log.level) >= getSeverityIndex(minLvlChar)
        
        // 2. Tag filter
        var passesTag = true
        if (filterTagsKey.isNotEmpty()) {
            val tagList = filterTagsKey.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            if (tagList.isNotEmpty()) {
                val exclusions = tagList.filter { it.startsWith("-") }.map { it.substring(1) }
                val inclusions = tagList.filter { !it.startsWith("-") }
                
                if (exclusions.any { it.equals(log.tag, ignoreCase = true) }) {
                    passesTag = false
                }
                if (inclusions.isNotEmpty() && !inclusions.any { it.equals(log.tag, ignoreCase = true) }) {
                    passesTag = false
                }
            }
        }
        
        passesLvl && passesTag
    }

    // Determine Matrix theme color bindings
    val matrixTextColor = if (isMatrix) {
        when (matrixColorKey) {
            "red" -> Color(0xFFFF2A2A)
            "amber" -> Color(0xFFFFB000)
            "blue" -> Color(0xFF00AAFF)
            else -> Color(0xFF39FF14) // green
        }
    } else Color(0xFF39FF14)

    val matrixHighlightColor = Color(0xFFFFF176) // Gold highlight for preview

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(440.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(terminalBg)
            .border(1.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        if (isMatrix && isMatrixRainEnabled) {
            PreviewMatrixRainOverlay(matrixTextColor)
        }

        // Draw logs (newest at the top)
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Top
        ) {
            val reversedLogs = filteredPreviewLogs.asReversed()
            reversedLogs.forEachIndexed { index, log ->
                val timeStr = if (showTimestamp) {
                    val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                    "[${sdf.format(Date())}] "
                } else ""
                
                val alpha = (1.0f - (index.toFloat() / reversedLogs.size.coerceAtLeast(1).toFloat()) * 0.85f).coerceIn(0.15f, 1.0f)
                val fullText = "$timeStr${log.level}/${log.tag}: ${log.message}"
                val isHighlighted = highlightKeywordKey.isNotEmpty() && fullText.contains(highlightKeywordKey, ignoreCase = true)
                
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(alpha),
                    verticalAlignment = Alignment.Top
                ) {
                    if (isMatrix) {
                        Text(
                            text = fullText,
                            color = if (isHighlighted) matrixHighlightColor else matrixTextColor,
                            fontFamily = ActualMonospace,
                            fontSize = (textSizeSp - 1).coerceAtLeast(8f).sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        val tagColor = getLogLevelColor(log.level)
                        val msgColor = if (isHighlighted) {
                            Color.White
                        } else if (log.level == 'E' || log.level == 'F' || log.level == 'W') {
                            tagColor
                        } else {
                            Color(0xFFDDDDDD)
                        }
                        val annotatedText = buildAnnotatedString {
                            withStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.Bold)) {
                                append("$timeStr${log.level}/${log.tag}: ")
                            }
                            withStyle(SpanStyle(color = msgColor)) {
                                append(log.message)
                            }
                        }
                        Text(
                            text = annotatedText,
                            fontFamily = ActualMonospace,
                            fontSize = (textSizeSp - 1).coerceAtLeast(8f).sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PreviewMatrixRainOverlay(color: Color) {
    val infiniteTransition = rememberInfiniteTransition(label = "rain")
    val translationY by infiniteTransition.animateFloat(
        initialValue = -50f,
        targetValue = 200f,
        animationSpec = infiniteRepeatable(
            animation = tween(3500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rain_fall"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            repeat(6) { index ->
                val offset = (index * 40).toFloat()
                Column(
                    modifier = Modifier
                        .offset(y = ((translationY + offset) % 180f).dp)
                        .alpha(0.08f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("日", color = color, fontFamily = ActualMonospace, fontSize = 10.sp)
                    Text("ハ", color = color, fontFamily = ActualMonospace, fontSize = 10.sp)
                    Text("ミ", color = color, fontFamily = ActualMonospace, fontSize = 10.sp)
                    Text("ヲ", color = color, fontFamily = ActualMonospace, fontSize = 10.sp)
                    Text("ツ", color = color, fontFamily = ActualMonospace, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
fun ThemeSelectionCard(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    themeColor: Color,
    cardColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(cardColor)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) themeColor else Color.Gray.copy(alpha = 0.2f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    fontFamily = ActualMonospace,
                    fontWeight = FontWeight.Bold,
                    color = if (isSelected) themeColor else Color.Gray,
                    fontSize = 13.sp
                )
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .background(themeColor, CircleShape)
                    )
                }
            }
            Text(
                text = subtitle,
                fontFamily = ActualMonospace,
                color = Color.Gray,
                fontSize = 9.sp,
                lineHeight = 12.sp
            )
        }
    }
}

data class AnnotatedLog(
    val level: Char,
    val tag: String,
    val message: String
)

private fun getLogLevelColor(level: Char): Color {
    return when (level) {
        'V' -> Color(0xFF888888)
        'D' -> Color(0xFF00AAFF)
        'I' -> Color(0xFF00E676)
        'W' -> Color(0xFFFFB300)
        'E' -> Color(0xFFFF3D00)
        'F' -> Color(0xFFD500F9)
        else -> Color(0xFFDDDDDD)
    }
}

@Composable
fun BlinkingCursor(color: Color) {
    val infiniteTransition = rememberInfiniteTransition(label = "cursor")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursor_alpha"
    )
    Text(
        text = "_",
        fontFamily = ActualMonospace,
        fontWeight = FontWeight.Bold,
        color = color,
        fontSize = 20.sp,
        modifier = Modifier.alpha(alpha)
    )
}

@Composable
fun PulsingIndicator(isActive: Boolean, activeColor: Color) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val scale by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )
    val color = if (isActive) activeColor else Color.Red
    
    Box(
        modifier = Modifier
            .size(10.dp)
            .background(color.copy(alpha = 0.4f), RoundedCornerShape(50))
            .border(1.dp, color, RoundedCornerShape(50))
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (isActive) scale else 0.8f)
                .background(color, RoundedCornerShape(50))
        )
    }
}
