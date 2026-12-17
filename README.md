# HyperCC Non-Root Android 11+ (Shizuku-Free Edition)

> **Project Curated, Tested & Maintained by [@karauli01king](https://github.com/KarauliKing)**
> *(Original HyperCC app architecture credit goes to the original HyperCC developer.)*

An open-source, **Shizuku-free** edition of **HyperCC** (HyperOS + AOSP Control Center & Notifications overlay) paired with our **custom SmartIsland** (`Sync + Clear + History`) and **Launcher-iOS**, tuned for **non-root Android 11+ phones** (verified on **Infinix HOT 10S / X689** & **Realme Narzo 30A / RMX2193** Stock ROMs, locked bootloader) without triggering banking or UPI payment apps.

---

## Why This Exists?

- **No Shizuku Needed (Banking/UPI Safe):** Apps like PhonePe, GPay, BHIM, and Navi stay happy because `moe.shizuku.privileged.api` is never used. Direct toggles run via Android standard APIs + a one-time `WRITE_SECURE_SETTINGS` ADB grant.
- **Custom SmartIsland (`SmartIsland.apk` — Notification Sync, `✕` Clear & History Tab):**
  - **Dual Notification Sync:** Notifications stay visible in **both** SmartIsland and the System / HyperCC Notification Center (`hideFromNotificationShade = false` by default).
  - **Right-Side `✕` Dismiss Button:** Expanded SmartIsland notifications include a dedicated right-side **`✕`** close button that clears the alert from **both** SmartIsland and the Notification Shade in one tap.
  - **Default-ON Notification History & History Tab:** Automatically logs all incoming notifications (calls, messages, apps) with a dedicated **History** tab inside the SmartIsland app (normal SmartIsland app UI, not shown in the floating pill).
  - Modified GPL-3.0 source files and upstream `LICENSE` are included in [`smartisland-custom/`](smartisland-custom/).
- **Works Smoothly With or Without SmartIsland:**
  - Top-edge swipe trigger is split into **Left (37%)** and **Right (37%)** strips, leaving the center notch area pass-through so **SmartIsland** taps work cleanly.
  - `handleSystemUi()` only intercepts Stock shade within `1200ms` of a real downward swipe on the trigger — so heads-up notifications never auto-open the Control Center even if you turn SmartIsland OFF.
- **Working Vertical Sliders & 1-Tap Tiles in HyperOS Mode:**
  - Smooth Brightness & Media Volume vertical sliders (panel stays open while dragging).
  - Direct 1-tap toggles for Wi-Fi, Bluetooth, Battery Saver, Location, Dark Theme, Flashlight, Auto-rotate, DND, Sound Mode, Color Inversion, Screenshot, Lock Screen, and Power Menu.
- **Smart Hardware Filtering:** Automatically hides **NFC** on phones without NFC hardware, and opens the SIM / Mobile Network toggle screen cleanly on Mobile Data tap.

---

## Quick Downloads (`v2.9` Release)

Go to [**Releases → v2.9 (Latest)**](https://github.com/KarauliKing/HyperCC-Non-Root-Android-11-/releases/tag/v2.9):
- **`HyperCC.apk`** — Shizuku-free Control Center + Notifications overlay
- **`SmartIsland.apk`** — Custom Dynamic Island pill (Notification Center sync, right-side `✕` dismiss for both Island & Shade, default-ON `History` tab)
- **`Launcher-iOS.apk`** — Full-English iOS Home Launcher (System/Custom Wallpaper, 6 iOS Widgets with 12h AM/PM & 24h Clock, Live Analog Clock Icon, Direct Long-Press Drag & Multi-Page `+ Page`, App Info & Uninstall, Left-Side App Search, `@karauli01king` Settings credit)
- **`OpenSource_Apps_Complete_Kit.zip`** — Complete 1-click Windows PC restore pack (includes all 3 APKs, ADB restore scripts, safe debloat script, DIY XTheme, and wallpapers)

---

## Complete Setup Guide (Step-by-Step)

### Method 1: 1-Click Setup Using Windows PC (Easiest)

1. Download **`OpenSource_Apps_Complete_Kit.zip`** from [**Releases v2.9**](https://github.com/KarauliKing/HyperCC-Non-Root-Android-11-/releases/tag/v2.9) and extract it to a folder.
2. On your Android phone:
   - Open **Settings → My Phone → tap Build Number 7 times** to unlock Developer Options.
   - Go to **Settings → System → Developer Options → enable USB Debugging**.
   - *(On some phones like Xiaomi/Infinix/Tecno, also enable **USB Debugging (Security Settings)** if visible.)*
3. Connect your phone to the PC via USB cable (select **File Transfer / MTP** mode and tap **Allow** on the USB Debugging prompt).
4. Inside the extracted folder, double-click **`Restore-Setup.bat`** (or run `Restore-Infinix-iOS-Setup.ps1` in PowerShell). On non-Infinix devices (e.g. Realme / Xiaomi / AOSP), run `.\Restore-Infinix-iOS-Setup.ps1 -SkipDebloat -SkipTheme`.
5. Once complete, disconnect USB and enjoy! *(Permissions stay saved even after reboot.)*

---

### Method 2: Manual Step-by-Step Setup (Any Non-Root Android 11+ Phone)

#### Step 1: Install the APKs
Download from [**Releases v2.9**](https://github.com/KarauliKing/HyperCC-Non-Root-Android-11-/releases/tag/v2.9) and install on your phone:
1. **`HyperCC.apk`** *(Mandatory — Control Center & Notifications)*
2. **`SmartIsland.apk`** *(Optional — Custom Dynamic Island pill with Sync, `✕` Clear & History)*
3. **`Launcher-iOS.apk`** *(Optional — Full-English iOS Launcher with Custom Wallpaper, 6 iOS Widgets, Live Clock Icon, Direct Drag & Multi-Page Home)*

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
adb shell cmd notification allow_listener com.agupta07505.smartisland/com.agupta07505.smartisland.service.SmartIslandNotificationListenerService
adb shell dumpsys deviceidle whitelist +com.agupta07505.smartisland

# 3. (Optional) Bind BOTH Accessibility services together without overriding each other
adb shell settings put secure enabled_accessibility_services com.agupta07505.smartisland/com.agupta07505.smartisland.service.SmartIslandOverlayService:com.example.hypercc/com.example.hypercc.ControlCenterService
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
- **Top-Right corner swipe down:** Opens **HyperOS Control Center** (Wi-Fi, Bluetooth, Flashlight, Battery Saver, Location, Brightness & Media Volume sliders, shortcuts).
- **Top-Left corner swipe down:** Opens **Notifications shade** (swipe left on any card to dismiss).
- **Swipe Left / Right inside panel:** Switches between Quick Settings and Notifications.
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

