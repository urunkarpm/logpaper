# <img src="logo.png" width="48" height="48" valign="middle"/> LogPaper

LogPaper is a highly customisable Android Live Wallpaper that transforms your device's home screen into a futuristic "hacker's terminal". It streams real-time Android system logs (or fast simulated system logs if permissions are restricted) with a continuous Matrix digital rain effect overlay.

<img width="320" height="700" alt="lopgpapergif" src="https://github.com/user-attachments/assets/928af709-f23c-46a1-841a-348343f5c8db" />

## Features

- 📟 **Hacker Terminal Style:** Displays system and simulated Android logs scrolling dynamically.
- ⚙️ **Smooth Pacing Physics:** Automatically throttles visual scroll speeds (up to 15 lines/sec) during log bursts to keep text readable.
- 💚 **Continuous Matrix Overlay:** The iconic Matrix digital rain animates on top of a deep dark background, remaining active even during battery saver mode.
- 🛠️ **Configurable settings:**
  - Adjust log scroll speeds.
  - Toggle Matrix rain background.
  - Filter logs by log levels (`Verbose`, `Debug`, `Info`, `Warning`, `Error`, `Fatal`).
  - Modify font sizes for readability.
- 🔑 **Signed Builds:** Out-of-the-box configuration to build and sign debug/release APKs.

## Installation & Setup

1. **Download the APK:** Head over to the [Releases](https://github.com/urunkarpm/logpaper/releases) page and download `app-release.apk`.
2. **Install via ADB:**
   ```bash
   adb install -r app-release.apk
   ```
3. **Grant Logcat Permissions (Optional):**
   To stream actual real-time system logs instead of simulated ones, grant the `READ_LOGS` permission using the following command (note it is `permission`, not `permissions`):
   ```bash
   adb shell pm grant com.uprasenjeet.logpaper android.permission.READ_LOGS
   ```
4. **Apply the Wallpaper:**
   - Open the **LogPaper** app on your device.
   - Tap **Set Live Wallpaper** to configure and apply the Live Wallpaper.

## Development

### Release signing

Release credentials are kept outside version control. Copy `keystore.properties.example` to
`keystore.properties`, then set the keystore path, alias, and passwords. Keep both the keystore
and this properties file private and backed up securely.

To build the Play Store upload artifact:

```bash
./gradlew bundleRelease
```

The signed Android App Bundle is generated at
`app/build/outputs/bundle/release/app-release.aab`.
