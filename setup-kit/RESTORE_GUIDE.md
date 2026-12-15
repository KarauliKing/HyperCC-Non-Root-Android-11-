# Infinix X689 & Non-Root Android 11+ — Complete Open-Source iOS/HyperOS Setup Guide

> **Maintained & Tested by `@karauli01king`**

Is folder me aapke phone ka **100% Shizuku-free open-source iOS + HyperOS setup kit** saved hai taaki kabhi bhi phone reset karne ya kisi dusre non-root Android 11+ phone par setup karne me sirf kuch minutes lagein.

## Folder Contents
- `HyperCC.apk` — System-wide **HyperOS/iOS style Control Center** & **Notifications** overlay (`com.example.hypercc`, custom Shizuku-free build `v2.7`: working Brightness/Volume sliders, direct Wi-Fi/Bluetooth/Battery Saver/Location/Dark Theme/Invert toggles via `WRITE_SECURE_SETTINGS`, SmartIsland ON/OFF center-notch pass-through, NFC auto-hidden on non-NFC devices, Mobile Data switch shortcut)
- `SmartIsland-v7.6.0.apk` — Dynamic Island notch overlay (`com.agupta07505.smartisland`)
- `Launcher-iOS.apk` — Patched iOS style Home Screen, glass dock, App Library (`net.adnan120hz.launcher`, **Custom Wallpaper enabled**: System/Gallery Wallpaper + In-App Photo Picker + Default Gradient)
- `iOS18-AppleOS-XTheme-DIY.zth`, `ios18_home_wallpaper.jpg`, `ios18_lock_wallpaper.jpg` — Custom DIY XTheme aur iOS 18 wallpapers
- `hypercc_prefs.xml`, `launcher_prefs.xml` — HyperCC (`HyperOS` style + `Large` 72dp edge) aur Launcher-iOS (`SYSTEM` wallpaper + duplicate notch OFF) saved settings
- `debloat_safe.sh` — Verified XOS safe debloat script (`Gallery`, `imo`, `hoffnung`, `FaceID`, `XOSLauncher`/`XTheme` preserved taaki Gesture Nav aur Recent Apps 100% kaam karein)
- `restore_device_setup.sh` — On-device `WRITE_SECURE_SETTINGS` & runtime permissions, Notification Listeners, DND access, Accessibility services, Default Home, Gesture Navigation, aur `XOSLauncher` quiet-background setup (100% Shizuku-free taaki UPI/payment apps clean chalein)
- `Restore-Infinix-iOS-Setup.ps1` / `Restore-Setup.bat` — 1-click Windows restore script

## Phone Reset ke Baad ya Naye Phone Par Restore Kaise Karein
1. Phone par **Settings > My Phone > Build Number** par 7 baar tap karke **Developer Options** kholein, aur **USB Debugging ON** karein.
2. USB cable connect karke **File Transfer (MTP)** mode select karein.
3. Laptop me **`Restore-Setup.bat`** par double-click karein (ya PowerShell me chalayein):
   ```powershell
   powershell -ExecutionPolicy Bypass -File ".\Restore-Infinix-iOS-Setup.ps1"
   ```
   *(Agar XOS debloat skip karna ho — jaise Infinix ke alawa kisi aur brand ka phone ho — to `-SkipDebloat -SkipTheme` flags ke saath chalayein.)*
4. Setup ke baad phone par bas 2 quick checks:
   - **`Launcher-iOS`**: Onboarding skip karke **Home par long-press > Settings > Dynamic Island > `Island aktif` OFF** kar dein (taaki notch par sirf **Smart Island** rahe).
   - **HyperCC Styles**: Top-right swipe down = Control Center, Top-left swipe down = Notifications, Center notch = SmartIsland.
   - **Lock Screen Wallpaper**: Gallery ya `XTheme > My DIY` se apna pasandida lock screen wallpaper laga lein.
