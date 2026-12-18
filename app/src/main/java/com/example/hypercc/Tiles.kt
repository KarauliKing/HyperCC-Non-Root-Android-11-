package com.example.hypercc

import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.AudioManager
import android.nfc.NfcAdapter
import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast

/** Senarai tile yang tersedia (digunakan oleh panel dan oleh skrin tetapan). */
object TileCatalog {
    class Meta(val id: String, val label: String, val icon: Int, val defaultOn: Boolean)

    val all = listOf(
        Meta("internet", "Internet", R.drawable.ic_wifi, true),
        Meta("bluetooth", "Bluetooth", R.drawable.ic_bluetooth, true),
        Meta("dnd", "Do Not Disturb", R.drawable.ic_dnd, true),
        Meta("flashlight", "Flashlight", R.drawable.ic_flashlight, true),
        Meta("rotate", "Auto-rotate", R.drawable.ic_rotate, true),
        Meta("battery", "Battery Saver", R.drawable.ic_battery_saver, true),
        Meta("dark", "Dark theme", R.drawable.ic_dark_mode, true),
        Meta("airplane", "Airplane mode", R.drawable.ic_airplane, true),
        Meta("location", "Location", R.drawable.ic_location, true),
        Meta("data", "Mobile data", R.drawable.ic_data, true),
        Meta("camera_off", "Camera off", R.drawable.ic_camera_off, false),
        Meta("mic_off", "Mic off", R.drawable.ic_mic_off, false),
        Meta("nfc", "NFC", R.drawable.ic_nfc, true),
        Meta("sound", "Sound mode", R.drawable.ic_volume, true),
        Meta("invert", "Color inversion", R.drawable.ic_invert, true),
        Meta("screenshot", "Screenshot", R.drawable.ic_screenshot, true),
        Meta("screen_record", "Screen record", R.drawable.ic_screen_record, true),
        Meta("lock", "Lock screen", R.drawable.ic_lock, true),
        Meta("power", "Power menu", R.drawable.ic_power, true),
    )

    fun meta(id: String) = all.firstOrNull { it.id == id }

    data class RecorderTarget(val intent: Intent, val isService: Boolean, val packageName: String)

    private val KNOWN_RECORDER_ACTIONS = listOf(
        "coloros.intent.action.SCREEN_RECORDER",
        "oplus.intent.action.SCREEN_RECORDER",
        "miui.intent.action.SCREEN_RECORDER",
        "com.samsung.android.app.screenrecorder.RECORDING",
        "com.transsion.screenrecorder.action.START_RECORD",
        "com.transsion.screenrecorder.START",
        "android.intent.action.SCREEN_RECORDING"
    )

    private val KNOWN_RECORDER_PACKAGES = listOf(
        "com.coloros.screenrecorder",
        "com.oplus.screenrecorder",
        "com.transsion.screenrecorder",
        "com.rlk.screenrecorder",
        "com.miui.screenrecorder",
        "com.samsung.android.app.screenrecorder",
        "com.vivo.screenrecorder",
        "com.oneplus.screenrecorder",
        "com.asus.screenrecorder",
        "com.huawei.screenrecorder",
        "com.hihonor.screenrecorder"
    )

    private fun canAccess(ctx: Context, permission: String?): Boolean =
        permission.isNullOrEmpty() || ctx.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Resolves an exported, unprivileged activity or service for the device's built-in screen recorder, if callable. */
    fun findBuiltInScreenRecorder(ctx: Context): RecorderTarget? {
        val pm = ctx.packageManager
        for (action in KNOWN_RECORDER_ACTIONS) {
            val svcIntent = Intent(action)
            val sInfo = runCatching { pm.resolveService(svcIntent, 0) }.getOrNull()?.serviceInfo
            if (sInfo != null && sInfo.exported && canAccess(ctx, sInfo.permission)) {
                svcIntent.component = ComponentName(sInfo.packageName, sInfo.name)
                return RecorderTarget(svcIntent, isService = true, packageName = sInfo.packageName)
            }
            val actIntent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val aInfo = runCatching { pm.resolveActivity(actIntent, 0) }.getOrNull()?.activityInfo
            if (aInfo != null && aInfo.exported && canAccess(ctx, aInfo.permission)) {
                actIntent.component = ComponentName(aInfo.packageName, aInfo.name)
                return RecorderTarget(actIntent, isService = false, packageName = aInfo.packageName)
            }
        }

        val candidatePackages = linkedSetOf<String>().apply {
            addAll(KNOWN_RECORDER_PACKAGES)
            runCatching {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(0)
                    .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) != 0 || (it.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0 }
                    .filter { it.packageName.contains("screenrecord", ignoreCase = true) }
                    .forEach { add(it.packageName) }
            }
        }

        for (pkg in candidatePackages) {
            val launch = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (launch != null) {
                val resolved = runCatching { pm.resolveActivity(launch, 0) }.getOrNull()?.activityInfo
                if (resolved != null && resolved.exported && canAccess(ctx, resolved.permission)) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    return RecorderTarget(launch, isService = false, packageName = pkg)
                }
            }
            val pkgInfo = runCatching {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES)
            }.getOrNull() ?: continue
            val exportedAct = pkgInfo.activities
                ?.filter { it.exported && canAccess(ctx, it.permission) && nameScore(it.name) > 0 }
                ?.sortedByDescending { nameScore(it.name) }
                ?.firstOrNull()
            if (exportedAct != null) {
                val intent = Intent().setComponent(ComponentName(pkg, exportedAct.name))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return RecorderTarget(intent, isService = false, packageName = pkg)
            }
            val exportedSvc = pkgInfo.services
                ?.filter { it.exported && canAccess(ctx, it.permission) && nameScore(it.name) > 0 }
                ?.sortedByDescending { nameScore(it.name) }
                ?.firstOrNull()
            if (exportedSvc != null) {
                val intent = Intent().setComponent(ComponentName(pkg, exportedSvc.name))
                return RecorderTarget(intent, isService = true, packageName = pkg)
            }
        }

        val sysUi = Intent().setComponent(
            ComponentName("com.android.systemui", "com.android.systemui.screenrecord.ScreenRecordDialog")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val sysUiInfo = runCatching { pm.resolveActivity(sysUi, 0) }.getOrNull()?.activityInfo
        if (sysUiInfo != null && sysUiInfo.exported && canAccess(ctx, sysUiInfo.permission)) {
            return RecorderTarget(sysUi, isService = false, packageName = "com.android.systemui")
        }
        return null
    }

    private fun nameScore(name: String): Int = when {
        name.contains("setting", ignoreCase = true) || name.contains("pref", ignoreCase = true) -> 0
        name.contains("record", ignoreCase = true) || name.contains("float", ignoreCase = true) -> 3
        name.contains("main", ignoreCase = true) || name.contains("home", ignoreCase = true) -> 2
        else -> 1
    }

    fun launchBuiltInScreenRecorder(ctx: Context, target: RecorderTarget): Boolean {
        return runCatching {
            if (target.isService) {
                if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(target.intent)
                else ctx.startService(target.intent)
            } else {
                ctx.startActivity(target.intent)
            }
            true
        }.getOrDefault(false)
    }

    fun supportsTile(ctx: Context, id: String): Boolean = when (id) {
        "nfc" -> runCatching {
            ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_NFC) &&
                NfcAdapter.getDefaultAdapter(ctx) != null
        }.getOrDefault(false)
        "screen_record" -> Build.VERSION.SDK_INT >= 29 ||
            runCatching { findBuiltInScreenRecorder(ctx) != null }.getOrDefault(false)
        else -> true
    }
}

class TileSpec(
    val meta: TileCatalog.Meta,
    val isOn: () -> Boolean,
    val onTap: () -> Unit,
    val onLong: () -> Unit,
    val subtitle: (Boolean) -> String = { if (it) "On" else "Off" }
)

/** Logik setiap tile. Toggle sebenar guna Shizuku; tanpa Shizuku, buka halaman tetapan berkaitan. */
class Tiles(private val svc: ControlCenterService) {
    private val cr get() = svc.contentResolver
    private val cm = svc.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private var torchId: String? = null
    @Volatile private var torchOn = false

    private val torchCb = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchId) torchOn = enabled
        }
    }

    fun start() {
        torchId = runCatching {
            cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        }.getOrNull()
        runCatching { cm.registerTorchCallback(torchCb, Handler(Looper.getMainLooper())) }
    }

    fun stop() { runCatching { cm.unregisterTorchCallback(torchCb) } }

    private fun hasSecureSettings() =
        svc.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun toggleWifiDirect(): Boolean {
        @Suppress("DEPRECATION")
        return runCatching { wifi.setWifiEnabled(!wifi.isWifiEnabled) }.getOrDefault(false)
    }

    private fun toggleBluetoothDirect(): Boolean {
        @Suppress("DEPRECATION")
        val adapter = (svc.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter ?: return false
        @Suppress("DEPRECATION")
        return runCatching { if (adapter.isEnabled) adapter.disable() else adapter.enable() }.getOrDefault(false)
    }

    private fun toggleBatterySaverDirect(): Boolean {
        if (!hasSecureSettings()) return false
        val on = (svc.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
        return runCatching { Settings.Global.putInt(cr, "low_power", if (on) 0 else 1) }.getOrDefault(false)
    }

    private fun toggleLocationDirect(): Boolean {
        if (!hasSecureSettings()) return false
        val enabled = svc.getSystemService(LocationManager::class.java).isLocationEnabled
        @Suppress("DEPRECATION")
        return runCatching {
            Settings.Secure.putInt(cr, Settings.Secure.LOCATION_MODE, if (enabled) 0 else Settings.Secure.LOCATION_MODE_HIGH_ACCURACY)
        }.getOrDefault(false)
    }

    private fun toggleDarkDirect(): Boolean {
        if (!hasSecureSettings()) return false
        val isDark = Palette.isSystemDark(svc)
        val ok = runCatching { Settings.Secure.putInt(cr, "ui_night_mode", if (isDark) 1 else 2) }.getOrDefault(false)
        if (!ok) return false
        val ui = svc.getSystemService(Context.UI_MODE_SERVICE) as android.app.UiModeManager
        runCatching { ui.nightMode = if (isDark) android.app.UiModeManager.MODE_NIGHT_NO else android.app.UiModeManager.MODE_NIGHT_YES }
        return true
    }

    private fun toggleInvertDirect(): Boolean {
        if (!hasSecureSettings()) return false
        val on = Settings.Secure.getInt(cr, "accessibility_display_inversion_enabled", 0) == 1
        return runCatching { Settings.Secure.putInt(cr, "accessibility_display_inversion_enabled", if (on) 0 else 1) }.getOrDefault(false)
    }

    private fun isMobileDataEnabled(): Boolean {
        val tm = svc.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
        val byTm = runCatching {
            if (Build.VERSION.SDK_INT >= 26) tm?.isDataEnabled else null
        }.getOrNull()
        return byTm ?: (globalInt("mobile_data") == 1)
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun toggleMobileDataDirect(): Boolean {
        val tm = svc.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager ?: return false
        val cur = isMobileDataEnabled()
        return runCatching {
            if (Build.VERSION.SDK_INT >= 26) {
                tm.isDataEnabled = !cur
            } else {
                val m = tm.javaClass.getDeclaredMethod("setDataEnabled", Boolean::class.javaPrimitiveType)
                m.invoke(tm, !cur)
            }
            true
        }.getOrDefault(false)
    }

    fun openMobileDataSettings() {
        svc.closePanel(false)
        val candidates = listOf(
            Settings.ACTION_DATA_ROAMING_SETTINGS,
            Settings.ACTION_DATA_USAGE_SETTINGS,
            Settings.ACTION_WIRELESS_SETTINGS
        )
        for (act in candidates) {
            val intent = android.content.Intent(act).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching { svc.startActivity(intent); true }.getOrDefault(false)
            if (ok) return
        }
        svc.openSettings(Settings.ACTION_SETTINGS)
    }

    private val wifi get() = svc.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val nm get() = svc.getSystemService(NotificationManager::class.java)

    private fun btOn() = runCatching {
        (svc.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.isEnabled == true
    }.getOrDefault(false)

    private fun globalInt(key: String) = Settings.Global.getInt(cr, key, 0)

    private val specs: List<TileSpec> by lazy {
        listOf(
            TileSpec(TileCatalog.meta("internet")!!,
                isOn = { wifi.isWifiEnabled },
                onTap = {
                    if (!toggleWifiDirect()) {
                        if (Build.VERSION.SDK_INT >= 29) svc.openSettings(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                        else svc.openSettings(Settings.ACTION_WIFI_SETTINGS)
                    }
                },
                onLong = { svc.openSettings(Settings.ACTION_WIFI_SETTINGS) }),

            TileSpec(TileCatalog.meta("bluetooth")!!,
                isOn = { btOn() },
                onTap = {
                    if (!toggleBluetoothDirect()) svc.openSettings(Settings.ACTION_BLUETOOTH_SETTINGS)
                },
                onLong = { svc.openSettings(Settings.ACTION_BLUETOOTH_SETTINGS) }),

            TileSpec(TileCatalog.meta("dnd")!!,
                isOn = {
                    val f = nm.currentInterruptionFilter
                    f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
                },
                onTap = {
                    if (!nm.isNotificationPolicyAccessGranted) {
                        svc.openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    } else {
                        val all = nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
                        nm.setInterruptionFilter(
                            if (all) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                            else NotificationManager.INTERRUPTION_FILTER_ALL
                        )
                    }
                },
                onLong = { svc.openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) }),

            TileSpec(TileCatalog.meta("flashlight")!!,
                isOn = { torchOn },
                onTap = { torchId?.let { id -> runCatching { cm.setTorchMode(id, !torchOn) } } },
                onLong = {}),

            TileSpec(TileCatalog.meta("rotate")!!,
                isOn = { Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0) == 1 },
                onTap = {
                    if (!Settings.System.canWrite(svc)) {
                        svc.openSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS, "package:${svc.packageName}")
                    } else {
                        val cur = Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0)
                        Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, if (cur == 1) 0 else 1)
                    }
                },
                onLong = { svc.openSettings(Settings.ACTION_DISPLAY_SETTINGS) }),

            TileSpec(TileCatalog.meta("battery")!!,
                isOn = { (svc.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode },
                onTap = {
                    if (!toggleBatterySaverDirect()) svc.openSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                },
                onLong = { svc.openSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS) }),

            TileSpec(TileCatalog.meta("dark")!!,
                isOn = { Palette.isSystemDark(svc) },
                onTap = {
                    if (!toggleDarkDirect()) svc.openSettings(Settings.ACTION_DISPLAY_SETTINGS)
                },
                onLong = { svc.openSettings(Settings.ACTION_DISPLAY_SETTINGS) }),

            TileSpec(TileCatalog.meta("airplane")!!,
                isOn = { globalInt(Settings.Global.AIRPLANE_MODE_ON) == 1 },
                onTap = { svc.openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS) },
                onLong = { svc.openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS) }),

            TileSpec(TileCatalog.meta("location")!!,
                isOn = { svc.getSystemService(LocationManager::class.java).isLocationEnabled },
                onTap = {
                    if (!toggleLocationDirect()) svc.openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                },
                onLong = { svc.openSettings(Settings.ACTION_LOCATION_SOURCE_SETTINGS) }),

            TileSpec(TileCatalog.meta("data")!!,
                isOn = { isMobileDataEnabled() },
                onTap = {
                    if (!toggleMobileDataDirect()) openMobileDataSettings()
                },
                onLong = { openMobileDataSettings() }),

            // ---- Privasi: sekat akses camera / mikrofon untuk semua app (Android 12+, perlu Shizuku) ----
            TileSpec(TileCatalog.meta("camera_off")!!,
                isOn = { Prefs(svc).camBlocked },
                onTap = { toggleSensor("camera") },
                onLong = { svc.openSettings(Settings.ACTION_PRIVACY_SETTINGS) },
                subtitle = { if (it) "Blocked" else "Allowed" }),

            TileSpec(TileCatalog.meta("mic_off")!!,
                isOn = { Prefs(svc).micBlocked },
                onTap = { toggleSensor("microphone") },
                onLong = { svc.openSettings(Settings.ACTION_PRIVACY_SETTINGS) },
                subtitle = { if (it) "Blocked" else "Allowed" }),

            TileSpec(TileCatalog.meta("nfc")!!,
                isOn = { nfcOn() },
                onTap = { svc.openSettings(Settings.ACTION_NFC_SETTINGS) },
                onLong = { svc.openSettings(Settings.ACTION_NFC_SETTINGS) }),

            TileSpec(TileCatalog.meta("sound")!!,
                isOn = { audio.ringerMode != AudioManager.RINGER_MODE_NORMAL },
                onTap = {
                    // Normal -> Getar -> Senyap -> Normal. Android requires DND access to change this.
                    if (!nm.isNotificationPolicyAccessGranted) {
                        svc.openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                    } else {
                        val next = when (audio.ringerMode) {
                            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
                            else -> AudioManager.RINGER_MODE_NORMAL
                        }
                        runCatching { audio.ringerMode = next }
                    }
                },
                onLong = { svc.openSettings(Settings.ACTION_SOUND_SETTINGS) },
                subtitle = {
                    when (audio.ringerMode) {
                        AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                        AudioManager.RINGER_MODE_SILENT -> "Silent"
                        else -> "Sound"
                    }
                }),

            TileSpec(TileCatalog.meta("invert")!!,
                isOn = { Settings.Secure.getInt(cr, "accessibility_display_inversion_enabled", 0) == 1 },
                onTap = {
                    if (!toggleInvertDirect()) svc.openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                },
                onLong = { svc.openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS) }),

            TileSpec(TileCatalog.meta("screenshot")!!,
                isOn = { false },
                onTap = {
                    // Tutup panel dulu supaya panel tak ikut masuk dalam tangkapan skrin.
                    svc.closePanel(false)
                    if (Build.VERSION.SDK_INT >= 28) {
                        Handler(Looper.getMainLooper()).postDelayed(
                            { svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) }, 450)
                    }
                },
                onLong = {},
                subtitle = { "Tap" }),

            TileSpec(TileCatalog.meta("screen_record")!!,
                isOn = { ScreenRecordService.isRecording },
                onTap = {
                    if (ScreenRecordService.isRecording) {
                        ScreenRecordService.stop(svc)
                        svc.closePanel(false)
                    } else {
                        val target = TileCatalog.findBuiltInScreenRecorder(svc)
                        svc.closePanel(false)
                        Handler(Looper.getMainLooper()).postDelayed({
                            val oemLaunched = target != null && TileCatalog.launchBuiltInScreenRecorder(svc, target)
                            if (!oemLaunched) {
                                ScreenRecordActivity.launch(svc)
                            }
                        }, 260)
                    }
                },
                onLong = {
                    val target = TileCatalog.findBuiltInScreenRecorder(svc)
                    val pkg = target?.packageName?.takeIf { it.isNotBlank() } ?: svc.packageName
                    svc.openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$pkg")
                },
                subtitle = { if (it) "Recording" else "Record" }),

            TileSpec(TileCatalog.meta("lock")!!,
                isOn = { false },
                onTap = {
                    svc.closePanel(false)
                    if (Build.VERSION.SDK_INT >= 28) svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
                },
                onLong = {},
                subtitle = { "Tap" }),

            TileSpec(TileCatalog.meta("power")!!,
                isOn = { false },
                onTap = {
                    svc.closePanel(false)
                    Handler(Looper.getMainLooper()).postDelayed(
                        { svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG) }, 250)
                },
                onLong = {},
                subtitle = { "Tap" }),
        )
    }

    private val audio get() = svc.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private fun nfcOn() = runCatching { NfcAdapter.getDefaultAdapter(svc)?.isEnabled == true }.getOrDefault(false)

    /** Sekat/benarkan camera atau mikrofon seluruh sistem. Perlu Shizuku + Android 12+. */
    private fun toggleSensor(sensor: String) {
        val prefs = Prefs(svc)
        if (!ShizukuHelper.ready() || Build.VERSION.SDK_INT < 31) {
            svc.openSettings(Settings.ACTION_PRIVACY_SETTINGS)
            return
        }
        val blocked = if (sensor == "camera") prefs.camBlocked else prefs.micBlocked
        val verb = if (blocked) "disable" else "enable"   // "enable" = hidupkan sekatan privasi
        ShizukuHelper.run("cmd sensor_privacy $verb \$(am get-current-user) $sensor")
        if (sensor == "camera") prefs.camBlocked = !blocked else prefs.micBlocked = !blocked
    }

    /**
     * Jalankan perubahan daripada helaian HyperOS sendiri. Tidak membuka skrin Settings Android.
     * false bermaksud Android memerlukan akses istimewa/kebenaran yang belum tersedia.
     */
    fun toggleForDetails(spec: TileSpec): Boolean {
        val id = spec.meta.id
        return when (id) {
            "internet" -> toggleWifiDirect()
            "bluetooth" -> toggleBluetoothDirect()
            "dnd" -> {
                if (!nm.isNotificationPolicyAccessGranted) false else {
                    val all = nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
                    nm.setInterruptionFilter(if (all) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
                    true
                }
            }
            "flashlight" -> {
                val idTorch = torchId ?: return false
                runCatching { cm.setTorchMode(idTorch, !torchOn) }.isSuccess
            }
            "rotate" -> {
                if (!Settings.System.canWrite(svc)) false else {
                    val cur = Settings.System.getInt(cr, Settings.System.ACCELEROMETER_ROTATION, 0)
                    Settings.System.putInt(cr, Settings.System.ACCELEROMETER_ROTATION, if (cur == 1) 0 else 1)
                    true
                }
            }
            "battery" -> toggleBatterySaverDirect()
            "dark" -> toggleDarkDirect()
            "airplane" -> { svc.openSettings(Settings.ACTION_AIRPLANE_MODE_SETTINGS); true }
            "location" -> toggleLocationDirect()
            "data" -> {
                if (toggleMobileDataDirect()) true else { openMobileDataSettings(); true }
            }
            "camera_off" -> toggleSensorDirect("camera")
            "mic_off" -> toggleSensorDirect("microphone")
            "nfc" -> { svc.openSettings(Settings.ACTION_NFC_SETTINGS); true }
            "sound" -> {
                if (!nm.isNotificationPolicyAccessGranted) false else {
                    val next = when (audio.ringerMode) {
                        AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                        AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
                        else -> AudioManager.RINGER_MODE_NORMAL
                    }
                    runCatching { audio.ringerMode = next }.isSuccess
                }
            }
            "invert" -> toggleInvertDirect()
            "screenshot", "screen_record", "lock", "power" -> { spec.onTap(); true }
            else -> false
        }
    }

    fun detailAccessHint(id: String): String = when (id) {
        "battery", "dark", "location", "invert" -> "Grant WRITE_SECURE_SETTINGS via ADB once to toggle directly without Shizuku."
        "rotate" -> "Allow HyperCC to modify system settings, then try again."
        "dnd", "sound" -> "Allow Do Not Disturb access for HyperCC, then try again."
        else -> "Open system settings for this control."
    }

    private fun toggleSensorDirect(sensor: String): Boolean {
        if (!ShizukuHelper.ready() || Build.VERSION.SDK_INT < 31) return false
        val prefs = Prefs(svc)
        val blocked = if (sensor == "camera") prefs.camBlocked else prefs.micBlocked
        ShizukuHelper.run("cmd sensor_privacy ${if (blocked) "disable" else "enable"} \$(am get-current-user) $sensor")
        if (sensor == "camera") prefs.camBlocked = !blocked else prefs.micBlocked = !blocked
        return true
    }

    /** Tile yang dihidupkan pengguna, mengikut susunan pilihan. */
    fun allSpecs(): List<TileSpec> = specs

    fun enabled(prefs: Prefs): List<TileSpec> =
        prefs.tileOrder()
            .filter { prefs.tileEnabled(it) && TileCatalog.supportsTile(svc, it) }
            .mapNotNull { id -> specs.firstOrNull { it.meta.id == id } }
}
