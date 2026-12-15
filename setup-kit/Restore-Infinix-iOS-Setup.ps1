[CmdletBinding()]
param(
    [string]$AdbPath = "",
    [string]$Serial = "",
    [switch]$SkipDebloat,
    [switch]$SkipTheme
)

$ErrorActionPreference = "Stop"
$KitDir = Split-Path -Parent $MyInvocation.MyCommand.Path

function Resolve-Adb {
    param([string]$Hint)
    if ($Hint -and (Test-Path -LiteralPath $Hint)) { return $Hint }
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $candidates = @(
        "C:\Users\bablu\Downloads\mobile devices\platform-tools\adb.exe",
        "C:\Users\bablu\Downloads\mobile devices\Telegram Desktop\Unbricktool\platform tools R34.0.3\adb.exe"
    )
    foreach ($c in $candidates) {
        if (Test-Path -LiteralPath $c) { return $c }
    }
    throw "adb.exe not found. Pass -AdbPath <path-to-adb.exe>."
}

$adb = Resolve-Adb -Hint $AdbPath
Write-Host "Using ADB: $adb" -ForegroundColor Cyan

function Invoke-Adb {
    param([string[]]$AdbArgs)
    if ($Serial) {
        & $adb -s $Serial @AdbArgs
    } else {
        & $adb @AdbArgs
    }
}

Write-Host "Waiting for USB debugging device..." -ForegroundColor Yellow
Invoke-Adb @("wait-for-device") | Out-Null
$devices = Invoke-Adb @("devices")
$devices | Write-Host

if (-not $SkipDebloat) {
    Write-Host "`n[1/5] Applying safe XOS debloat (preserving Gallery, imo, hoffnung, FaceID, XTheme)..." -ForegroundColor Cyan
    Invoke-Adb @("push", "$KitDir\debloat_safe.sh", "/data/local/tmp/debloat_safe.sh") | Out-Null
    Invoke-Adb @("shell", "sed -i 's/\r$//' /data/local/tmp/debloat_safe.sh; sh /data/local/tmp/debloat_safe.sh")
} else {
    Write-Host "`n[1/5] Skipping XOS debloat (-SkipDebloat)." -ForegroundColor DarkGray
}

Write-Host "`n[2/5] Installing Open-Source APKs..." -ForegroundColor Cyan
$apks = @(
    "SmartIsland-v7.6.0.apk",
    "Launcher-iOS.apk",
    "HyperCC.apk"
)
foreach ($apk in $apks) {
    $path = Join-Path $KitDir $apk
    if (Test-Path -LiteralPath $path) {
        Write-Host "  Installing $apk..."
        Invoke-Adb @("install", "-r", "-d", $path)
    } else {
        Write-Warning "Missing APK: $path"
    }
}

if (-not $SkipTheme) {
    Write-Host "`n[3/5] Pushing iOS 18 XTheme DIY & Wallpapers..." -ForegroundColor Cyan
    Invoke-Adb @("shell", "mkdir -p /sdcard/Android/data/com.transsion.XOSLauncher/files/.EasyDIY/Edit /sdcard/Pictures/iOS18_Wallpapers") | Out-Null
    Invoke-Adb @("push", "$KitDir\iOS18-AppleOS-XTheme-DIY.zth", "/sdcard/Android/data/com.transsion.XOSLauncher/files/.EasyDIY/Edit/20261213170018.zth") | Out-Null
    Invoke-Adb @("push", "$KitDir\ios18_home_wallpaper.jpg", "/sdcard/Pictures/iOS18_Wallpapers/ios18_home_wallpaper.jpg") | Out-Null
    Invoke-Adb @("push", "$KitDir\ios18_lock_wallpaper.jpg", "/sdcard/Pictures/iOS18_Wallpapers/ios18_lock_wallpaper.jpg") | Out-Null
    Write-Host "  Theme & wallpapers pushed. (Note: Open XTheme > My DIY once if you want to re-apply lock wallpaper visually.)"
} else {
    Write-Host "`n[3/5] Skipping XTheme & wallpapers (-SkipTheme)." -ForegroundColor DarkGray
}

Write-Host "`n[4/5] Restoring HyperCC HyperOS prefs, permissions, listeners, overlays & Gesture Nav..." -ForegroundColor Cyan
Invoke-Adb @("push", "$KitDir\hypercc_prefs.xml", "/data/local/tmp/hypercc_prefs.xml") | Out-Null
if (Test-Path -LiteralPath "$KitDir\launcher_prefs.xml") {
    Invoke-Adb @("push", "$KitDir\launcher_prefs.xml", "/data/local/tmp/launcher_prefs.xml") | Out-Null
}
Invoke-Adb @("push", "$KitDir\restore_device_setup.sh", "/data/local/tmp/restore_device_setup.sh") | Out-Null
Invoke-Adb @("shell", "sed -i 's/\r$//' /data/local/tmp/restore_device_setup.sh; sh /data/local/tmp/restore_device_setup.sh")

Write-Host "`n[5/5] Cleaning temporary files on phone..." -ForegroundColor Cyan
Invoke-Adb @("shell", "rm -f /data/local/tmp/debloat_safe.sh /data/local/tmp/restore_device_setup.sh /data/local/tmp/hypercc_prefs.xml /data/local/tmp/launcher_prefs.xml")

Write-Host "`n==========================================" -ForegroundColor Green
Write-Host " RESTORE COMPLETE!" -ForegroundColor Green
Write-Host "==========================================" -ForegroundColor Green
Write-Host "Optional quick taps on phone after first Launcher-iOS setup:" -ForegroundColor Yellow
Write-Host " 1. Long-press Home > Settings > Dynamic Island > turn OFF 'Island aktif' (Smart Island handles the notch)."
Write-Host " 2. Open XTheme > My DIY (or Settings > Display & brightness) to re-apply ios18_lock_wallpaper.jpg on Lock Screen."
Write-Host " 3. Top-right swipe down = HyperCC HyperOS Control Center | Top-left swipe = Notifications."
