# Infinix X689 (Android 11) — Open-Source iOS Setup Backup & Restore Kit

Is folder mein aapke phone ka **complete open-source iOS-style setup backup** saved hai taaki kabhi bhi phone reset karne ke baad ek command se wapas restore kiya ja sake.

## Folder Contents
- `Launcher-iOS.apk` — iOS 26 / iOS 18 style Home Screen, glass dock, App Library (`net.adnan120hz.launcher`)
- `HyperCC.apk` — System-wide **HyperOS/iOS style Control Center** & **Notifications** overlay (`com.example.hypercc`, custom Shizuku-free build `v2.6-x689`: working Brightness/Volume sliders aur direct Wi-Fi/Bluetooth/Battery Saver/Location toggles via `WRITE_SECURE_SETTINGS`, bina payment apps trigger kiye)
- `SmartIsland-v7.6.0.apk` — Dynamic Island notch overlay (`com.agupta07505.smartisland`)
- `iOS18-AppleOS-XTheme-DIY.zth`, `ios18_home_wallpaper.jpg`, `ios18_lock_wallpaper.jpg` — Custom DIY XTheme aur iOS 18 wallpapers
- `hypercc_prefs.xml` — HyperCC saved settings (`HyperOS` panel style + `Large` 72dp edge swipe area)
- `debloat_safe.sh` — Verified XOS safe debloat script (`Gallery`, `imo`, `hoffnung`, `FaceID`, `XTheme` preserved; `faceidsub` aur `smartpanel` disabled)
- `restore_device_setup.sh` — On-device `WRITE_SECURE_SETTINGS` & runtime permissions, Notification Listeners, DND access, Accessibility services, Default Home, aur Gesture Navigation setup (100% Shizuku-free taaki UPI/payment apps clean chalein)
- `Restore-Infinix-iOS-Setup.ps1` — 1-click PowerShell restore script

## Phone Reset ke Baad Restore Kaise Karein
1. Phone par **Developer Options > USB Debugging** (aur agar `INJECT_EVENTS` / Security settings option dikhe to woh) **ON** karein, aur USB cable connect karke **File Transfer** mode select karein.
2. Laptop mein PowerShell open karke is folder mein run karein:
   ```powershell
   powershell -ExecutionPolicy Bypass -File "C:\Users\bablu\Downloads\infinix hot 10s working module with test\OpenSource_Apps\Restore-Infinix-iOS-Setup.ps1"
   ```
   *(Agar debloat skip karna ho to `-SkipDebloat` flag add kar sakte hain.)*
3. Script finish hone ke baad phone par bas 2 quick checks:
   - **`Launcher-iOS`**: Agar onboarding screen aaye to skip/complete karke **Settings > Dynamic Island > `Island aktif` OFF** kar dein (taaki notch par sirf **Smart Island** rahe).
   - **Lock Screen Wallpaper**: Gallery/Files ya `XTheme > My DIY` se `/sdcard/Pictures/iOS18_Wallpapers/ios18_lock_wallpaper.jpg` ko Lock Screen par set kar lein.
