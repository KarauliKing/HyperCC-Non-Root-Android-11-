# HyperCC Non-Root Android 11+ (Shizuku-Free Edition)

> **Project Curated, Tested & Maintained by [@karauli01king](https://github.com/KarauliKing)**
> *(Original HyperCC app architecture credit goes to the original HyperCC developer.)*

An open-source, **Shizuku-free** edition of **HyperCC** (HyperOS + AOSP Control Center & Notifications overlay) paired with our **custom SmartIsland** (`Sync + Clear + History + Internet Speed`) and **Launcher-iOS**, tuned for **non-root Android 11+ phones** (verified on **Infinix HOT 10S / X689**, **Realme Narzo 30A / RMX2193**, & **Android 11 Emulator**, locked bootloader) without triggering banking or UPI payment apps.

---

## Why This Exists?

- **No Shizuku Needed (Banking/UPI Safe):** Apps like PhonePe, GPay, BHIM, and Navi stay happy because `moe.shizuku.privileged.api` is never used. Direct toggles run via Android standard APIs + a one-time `WRITE_SECURE_SETTINGS` ADB grant.
- **Upgraded HyperCC v3.0 (`HyperCC.apk`):**
  - **Frosted Gaussian Blur & Stock-Height Edge Triggers:** 2-pass blurred glass backdrop with Blur Strength (`65%` default) & Opacity sliders; split **Left (37%)** / **Right (37%)** stock-height top triggers keep **SmartIsland** center notch taps unobstructed.
  - **Working Vertical Sliders, Tile Animations & New Modes:** Brightness **Auto/Manual (`A`/`M`)** pill, single **3-mode Volume badge** (`N` Normal -> `M` Mute -> `S` Silent), per-tile tap animations + Lottie animations, and **100% (Default)** scaled **Size sliders** (`60%..140%`).
  - **Built-in + Fallback Screen Recorder Tile:** Launches callable OEM screen recorder when permitted, or falls back to HyperCC's own `MediaProjection` H.264 `.mp4` recorder (`Movies/HyperCC`).
  - **Intuitive Swipe Navigation & Notification Actions:** `QS` swipe right -> `Notifications`, `Notifications` swipe left -> `QS`, notification card swipe left = clear, swipe right = **`Clear` + `Notification Settings`** buttons.
  - **Smart Hardware & Trigger Filtering:** Automatically hides **NFC** on phones without NFC, and `handleSystemUi()` only intercepts stock shade within `1200ms` of a real edge drag.
- **Custom SmartIsland v3.0 (`SmartIsland.apk` — Notification Sync, `✕` Clear, History & Speed):**
  - **Dual Notification Sync & Right-Side `✕` Clear:** Alerts stay in **both** SmartIsland and Notification Center; right-side **`✕`** clears both at once.
  - **Default-ON Notification History Tab:** Records incoming calls, messages, and app alerts inside SmartIsland's **History** tab.
  - **In-App Internet Speed Controls (`Idle widgets`):** Optional **Show internet speed** & **Hide speed arrow** switches (both OFF by default, app-only), automatic offline hiding when Wi-Fi & Data are OFF, and compact pill speed display.
- **Launcher-iOS (`Launcher-iOS.apk`):** Smooth Home scrolling, portrait lock, permanent removal of the built-in `Version 0.8.0` bottom Control Center overlay, Custom Wallpaper, 6 iOS Widgets (`12h`/`24h`), live analog Clock icon, multi-page Home, App Info & Uninstall, and Left-Side App Search.
  - Modified GPL-3.0 SmartIsland files (`smartisland-custom/`) and Launcher customizations (`launcher-ios-custom/`) are included alongside HyperCC source.

---

## Quick Downloads (`v3.0` Release)

Go to [**Releases → v3.0 (Latest)**](https://github.com/KarauliKing/HyperCC-Non-Root-Android-11-/releases/tag/v3.0):
- **`HyperCC.apk`** — Shizuku-free Frosted Control Center, Notifications, Animations & Screen Recorder
- **`SmartIsland.apk`** — Custom Dynamic Island pill (Notification Sync, `✕` Clear, `History` tab, Offline-aware Internet Speed)
- **`Launcher-iOS.apk`** — Smooth Portrait iOS Home Launcher (No built-in CC conflict, Custom Wallpaper, 6 iOS Widgets, Live Clock Icon, Multi-Page Home)
- **`OpenSource_Apps_Complete_Kit.zip`** — Complete 1-click Windows PC restore pack (includes all 3 APKs, ADB restore scripts, safe debloat script, DIY XTheme, and wallpapers)

---

## Complete Setup Guide (Step-by-Step)

### Method 1: 1-Click Setup Using Windows PC (Easiest)

1. Download **`OpenSource_Apps_Complete_Kit.zip`** from [**Releases v3.0**](https://github.com/KarauliKing/HyperCC-Non-Root-Android-11-/releases/tag/v3.0) and extract it to a folder.
2. On your Android phone:
   - Open **Settings → My Phone → tap Build Number 7 times** to unlock Developer Options.
   - Go to **Settings → System → Developer Options → enable USB Debugging**.
   - *(On some phones like Xiaomi/Infinix/Tecno, also enable **USB Debugging (Security Settings)** if visible.)*
3. Connect your phone to the PC via USB cable (select **File Transfer / MTP** mode and tap **Allow** on the USB Debugging prompt).
4. Inside the extracted folder, double-click **`Restore-Setup.bat`** (or run `Restore-Infinix-iOS-Setup.ps1` in PowerShell).
5. Once complete, disconnect USB and enjoy! *(Permissions stay saved even after reboot.)*

---

### Method 2: Manual Step-by-Step Setup (Any Non-Root Android 11+ Phone)

#### Step 1: Install the APKs
Download from [**Releases v3.0**](https://github.com/KarauliKing/HyperCC-Non-Root-Android-11-/releases/tag/v3.0) and install on your phone:
1. **`HyperCC.apk`** *(Mandatory — Control Center, Notifications & Screen Recorder)*
2. **`SmartIsland.apk`** *(Optional — Custom Dynamic Island pill with Sync, `✕` Clear, History & Internet Speed)*
3. **`Launcher-iOS.apk`** *(Optional — Portrait iOS Launcher with Custom Wallpaper, 6 iOS Widgets, Live Clock Icon, Direct Drag & Multi-Page Home)*

#### Step 2: Grant One-Time ADB Permissions (PC + Platform-Tools)
Connect your phone with **USB Debugging ON** and run these ADB commands once:

```bash
# 1. Core Shizuku-free permissions for HyperCC
adb shell pm grant com.example.hypercc android.permission.WRITE_SECURE_SETTINGS
adb shell pm grant com.example.hypercc android.permission.ACCESS_FINE_LOCATION
adb shell appops set com.example.hypercc WRITE_SETTINGS allow
adb shell appops set com.example.hypercc RUN_ANY_IN_BACKGROUND allow
adb shell cmd notification allow_listener com.example.hypercc/com.example.hypercc.HyperNotificationListener
adb shell cmd notification allow_dnd com.example.hypercc
adb shell dumpsys deviceidle whitelist +com.example.hypercc

# 2. (Optional) If using SmartIsland
adb shell pm grant com.agupta07505.smartisland android.permission.WRITE_SECURE_SETTINGS
adb shell appops set com.agupta07505.smartisland SYSTEM_ALERT_WINDOW allow
adb shell cmd notification allow_listener com.agupta07505.smartisland/com.agupta07505.smartisland.service.IslandNotificationListener
adb shell dumpsys deviceidle whitelist +com.agupta07505.smartisland

# 3. (Optional) Bind BOTH Accessibility services together without overriding each other
adb shell settings put secure enabled_accessibility_services com.agupta07505.smartisland/com.agupta07505.smartisland.service.IslandAccessibilityService:com.example.hypercc/com.example.hypercc.ControlCenterService
adb shell settings put secure accessibility_enabled 1
```

> **Android 13 / 14 / 15 Note:** If Accessibility or Notification toggle is greyed out during manual setup:
> Go to **Settings → Apps → HyperCC → ⋮ (top-right menu) → Allow restricted settings**.

#### Step 3: App Settings Checklist (On Phone)
1. Open **HyperCC**:
   - Turn ON **Enable HyperCC**
   - Under **Control Center style**, select **HyperOS** (or AOSP if preferred)
   - Keep **Swipe area height** on **Normal** or **Large** (Large works best on notched displays)
   - Verify all 5 setup rows (**Accessibility service**, **Notification access**, **Modify system settings**, **Do Not Disturb access**, **Secure settings (ADB)**) show checkmarks.
2. *(If using Launcher-iOS + SmartIsland)*:
   - Set **Launcher-iOS** as your **Default Home app** (**Settings → Apps → Default apps → Home app**).
   - Long-press Home Screen → **Settings → Dynamic Island → turn OFF `Island aktif`** so there is no duplicate pill overlapping SmartIsland.
   - **Important for Infinix / Transsion Android 11 users:** Do **NOT** disable the stock `com.transsion.XOSLauncher` package! On Android 11, Quickstep Recents (`TouchInteractionService`) and Swipe-Up Home Gesture live inside it. Simply set **Launcher-iOS** as default Home instead.

#### Step 4: How to Use Daily
- **Top-Right corner swipe down:** Opens **HyperOS Control Center** (Wi-Fi, Bluetooth, Flashlight, Battery Saver, Location, Auto/Manual Brightness & 3-mode Mute/Silent/Normal Volume sliders, Screen Record, shortcuts).
- **Top-Left corner swipe down:** Opens **Notifications shade** (swipe left on any card to clear, swipe right to reveal `Clear` and `Notification Settings` buttons).
- **Swipe Left / Right inside panel:** QS swipe right -> `Notifications`; Notifications swipe left -> `QS`.
- **Long-press any tile:** Opens the detailed info/control sheet.
- **Tap Center Notch:** Interacts with **SmartIsland** (if enabled) without triggering HyperCC.
- **Set Custom Wallpaper Anytime:** Open **Launcher Settings** → **Home Wallpaper** and pick **System / Gallery Wallpaper** (matches AI Gallery / Google Photos / Live Wallpaper), **Custom Photo (In-App)** (`Choose Photo`), or **Default iOS Gradient**.
- **6 Built-in iOS Home Widgets + Live Clock Icon:** Open **Launcher Settings** → **iOS Widgets (Home Screen)** to toggle & reorder **Clock** (**12h AM/PM** or **24h** format), **Calendar**, **Battery**, **Music Player**, **Photos Frame**, and **Quick Status** cards directly above Home app icons. The Clock app icon itself (`Clock` / Transsion / ColorOS / Google / AOSP) renders as a live ticking iOS analog clock.
- **Left-Side App Search & Multi-Page Home:** **Home Page 1** stays your main default screen; swipe **right** (left side) for **App Search / App Library**, or swipe **left** for **Page 2 / additional Home pages** (`+ Page` in Edit Mode or **Add New Home Page** in Settings).
- **Direct Drag-and-Drop App Moving + App Info & Uninstall:** Long-press & drag any Home app directly across slots or near screen edges to move freely between Page 1, Page 2, or create a new page — or tap **Page 1 / Page 2 / + New Page** pills, **`ℹ App Info`** (Permissions, Notifications, Storage, Force Stop), or the compact **`🗑 Uninstall`** button (**`+ Home`** in App Library adds removed apps back).

---

## Building From Source

- **GitHub Actions:** `.github/workflows/build.yml` builds `app-debug.apk` automatically on every push/tag using JDK 17, Android SDK 34, and Gradle 8.7.
- **Windows Local Build:** Run `build.bat` (or `powershell -ExecutionPolicy Bypass -File .\build.ps1`).

---

## Credits & Special Mentions

- **Project Initiator, Customizer & Device Tester:** **[@karauli01king](https://github.com/KarauliKing)**
- **Original HyperCC Base App:** Original HyperCC open-source developer
- **Companion Open-Source Apps:** `SmartIsland` (`com.agupta07505.smartisland`) and `Launcher-iOS` (`net.adnan120hz.launcher`)
