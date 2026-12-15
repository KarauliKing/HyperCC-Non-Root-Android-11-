# HyperCC Non-Root Android 11+ (Shizuku-Free Edition)

An open-source, **Shizuku-free** fork/modification of **HyperCC** (credit to the original HyperCC developer for the AOSP + HyperOS Control Center & Notification shade foundation) optimized to work cleanly on **non-root Android 11+** phones (tested on **Infinix X689 / Helio G85** Stock ROM) without triggering banking/UPI payment app checks.

> **Why Shizuku-Free?**
> Running Shizuku on Android causes some banking and UPI payment apps (e.g., PhonePe, Navi, BHIM) to flag or block usage. This build removes the `dev.rikka.shizuku` dependency completely and uses standard Android APIs + a one-time `WRITE_SECURE_SETTINGS` ADB grant instead.

---

## Key Improvements in This Edition (`v2.7`)

- **100% Shizuku-Free Controls:**
  - **Wi-Fi** direct toggle (`targetSdk 28` compatibility)
  - **Bluetooth** direct toggle (`BLUETOOTH_ADMIN` / `BluetoothAdapter`)
  - **Battery Saver, Location, Dark Theme, Color Inversion** direct 1-tap toggles via `WRITE_SECURE_SETTINGS`
  - **Flashlight, DND, Auto-rotate, Sound Mode, Screenshot, Lock Screen, Power Menu**
- **Fixed HyperOS Control Center Sliders & Taps:**
  - Vertical **Brightness** and **Media Volume** sliders call `requestDisallowInterceptTouchEvent(true)` and are excluded from vertical close/horizontal page drag interception — smooth dragging without accidentally closing the panel.
  - Single-tap on tiles in HyperOS mode toggles controls directly; long-press opens the custom detail sheet.
- **SmartIsland / Dynamic Island Coexistence Fix:**
  - Top-edge gesture triggers are split into **Left (37%)** and **Right (37%)** strips, leaving the center notch area pass-through so **SmartIsland** taps never conflict.
  - `handleSystemUi()` only takes over Stock SystemUI shade within `1200ms` of an actual downward drag on the edge trigger — preventing incoming heads-up notifications from auto-opening the Control Panel even when SmartIsland is turned OFF.
- **Auto Hardware Cleanup:**
  - Automatically hides the **NFC** tile on phones without NFC hardware (`FEATURE_NFC` + `NfcAdapter` check).
- **Mobile Data Quick Switch:**
  - Tries direct toggle where permitted by Android, and on locked non-root Android 11 opens the exact SIM / Mobile Network switch screen (`ACTION_DATA_ROAMING_SETTINGS` / `ACTION_DATA_USAGE_SETTINGS`) instead of Carrier Operator search.

---

## Companion Open-Source Setup Kit (Included in Releases & `setup-kit/`)

Along with `HyperCC.apk`, this repository's Releases / `setup-kit/` archive your complete **non-root iOS/HyperOS Android 11+ setup**:
- `HyperCC.apk` (`v2.7` Shizuku-free build)
- `SmartIsland-v7.6.0.apk` (Dynamic Island overlay)
- `Launcher-iOS.apk` (iOS-style Home Launcher + Glass Dock)
- `Restore-Infinix-iOS-Setup.ps1` / `restore_device_setup.sh` / `debloat_safe.sh` (1-click ADB restore & safe debloat scripts)
- `iOS18-AppleOS-XTheme-DIY.zth` + iOS 18 wallpapers

---

## One-Time ADB Setup (No Root Required)

After installing `HyperCC.apk` on your Android 11+ phone:

1. Enable **Developer Options → USB Debugging** on your phone and connect via USB.
2. Run these ADB commands from your PC:

```bash
adb shell pm grant com.example.hypercc android.permission.WRITE_SECURE_SETTINGS
adb shell pm grant com.example.hypercc android.permission.ACCESS_FINE_LOCATION
adb shell appops set com.example.hypercc WRITE_SETTINGS allow
adb shell appops set com.example.hypercc RUN_ANY_IN_BACKGROUND allow
adb shell cmd notification allow_listener com.example.hypercc/com.example.hypercc.HyperNotificationListener
adb shell cmd notification allow_dnd com.example.hypercc
adb shell dumpsys deviceidle whitelist +com.example.hypercc
```

3. Open **HyperCC** → Enable **Accessibility Service** (and optionally select **HyperOS** under *Control Center style*).
4. Disconnect USB — `WRITE_SECURE_SETTINGS` persists across reboots cleanly with zero Shizuku or root!

*(If you also install **SmartIsland**, avoid clobbering Accessibility services by enabling both in Settings → Accessibility.)*

---

## Building from Source

- **GitHub Actions:** `.github/workflows/build.yml` builds `app-debug.apk` automatically using JDK 17, Android SDK 34, and Gradle 8.7.
- **Windows Local Build:** Run `build.bat` (or `powershell -ExecutionPolicy Bypass -File .\build.ps1`).

---

## Credits

- Original **HyperCC** architecture and UI by the original HyperCC developer.
- Shizuku-free non-root Android 11+ adaptations, slider/tap fixes, SmartIsland dual-mode edge trigger, NFC hardware filtering, and backup kit integration customized for universal non-root Android 11+ compatibility.
