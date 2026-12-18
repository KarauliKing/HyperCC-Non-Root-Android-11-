package com.example.hypercc

import android.app.NotificationManager
import android.content.ComponentName
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.content.Context
import android.content.ClipData
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.BounceInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.TextView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.Toast
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieDrawable
import kotlin.math.roundToInt

/** Kandungan panel Quick Settings: jam + tarikh, slider kecerahan, grid tile, slider volum. */
class QuickSettingsUi(
    private val svc: ControlCenterService,
    private val pal: Palette,
    private val prefs: Prefs,
    private val tiles: Tiles,
    startEditing: Boolean = false,
    private val onSwitchToNotif: (() -> Unit)? = null
) {
    val view = android.widget.FrameLayout(svc)
    private val content = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL }
    private var detailOverlay: View? = null
    private val updaters = mutableListOf<() -> Unit>()
    private val handler = Handler(Looper.getMainLooper())
    private var askedWrite = false
    private val body = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL }
    private lateinit var editBtn: ImageView
    private var editing = false
    private var headerStatus: TextView? = null
    private var activeMediaController: MediaController? = null

    /** ScrollView aktif (hanya semasa mod edit) supaya gesture tutup panel tak berebut dengan scroll. */
    var activeScroller: android.widget.ScrollView? = null
        private set

    val isEditing: Boolean get() = editing
    val isShowingDetails: Boolean get() = detailOverlay != null

    /** 100% slider = compact old 80% size (0.80f), range 60%..140% -> 0.48f..1.12f. */
    private val topScale: Float get() = (prefs.topControlsScale.coerceIn(60, 140) / 100f) * 0.80f
    private val tileScale: Float get() = (prefs.toggleTilesScale.coerceIn(60, 140) / 100f) * 0.80f
    private fun sTop(base: Number): Int = (base.toFloat() * topScale).roundToInt().coerceAtLeast(1)
    private fun sTile(base: Number): Int = (base.toFloat() * tileScale).roundToInt().coerceAtLeast(1)
    private fun spTop(base: Float): Float = (base * topScale).coerceIn(7.5f, 24f)
    private fun spTile(base: Float): Float = (base * tileScale).coerceIn(7.5f, 22f)

    private fun frostedCardColor(fallbackSolid: Int): Int {
        if (prefs.blur <= 0) return fallbackSolid
        val frac = (prefs.opacity - 40).coerceIn(0, 60) / 60f
        val alpha = (0.54f + frac * 0.34f).coerceIn(0.54f, 0.88f)
        val base = if (pal.dark) 0xFF1A1C22.toInt() else 0xFFF5F7FA.toInt()
        return withAlpha(base, alpha)
    }

    private fun frostedTrackColor(): Int =
        if (prefs.blur > 0) withAlpha(if (pal.dark) 0xFF181A20.toInt() else 0xFFD9DEE6.toInt(), 0.72f)
        else if (pal.dark) 0xFF121212.toInt() else 0xFFD7DBE2.toInt()

    private fun resolveVolumeMode(am: AudioManager): Int {
        val mediaVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        if (am.isStreamMute(AudioManager.STREAM_MUSIC) || (prefs.volumeMode == 1 && mediaVol == 0)) return 1
        return when (am.ringerMode) {
            AudioManager.RINGER_MODE_VIBRATE -> 2
            AudioManager.RINGER_MODE_SILENT -> if (prefs.volumeMode == 1 || mediaVol == 0) 1 else 2
            else -> if (prefs.volumeMode == 2) 2 else 0
        }
    }

    private fun volumeModeMeta(mode: Int): Triple<String, Int, Boolean> = when (mode) {
        1 -> Triple("M", 0xFFE5484D.toInt(), true)   // Mute
        2 -> Triple("S", 0xFF6B5CE7.toInt(), true)   // Silent / Vibrate
        else -> Triple("N", pal.primary, false)       // Normal / Loud
    }

    private fun cycleVolumeMode(am: AudioManager, nm: NotificationManager) {
        val cur = resolveVolumeMode(am)
        // Normal (0) -> Mute (1) -> Silent (2) -> Normal (0)
        val next = when (cur) {
            0 -> 1
            1 -> 2
            else -> 0
        }
        prefs.volumeMode = next
        when (next) {
            1 -> {
                val vol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                if (vol > 0) prefs.savedMediaVolume = vol
                runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0) }
                runCatching {
                    if (am.getStreamVolume(AudioManager.STREAM_MUSIC) > 0) {
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                    }
                }
                if (nm.isNotificationPolicyAccessGranted) {
                    runCatching { am.ringerMode = AudioManager.RINGER_MODE_SILENT }
                } else {
                    runCatching { am.setStreamVolume(AudioManager.STREAM_RING, 0, 0) }
                }
            }
            2 -> {
                runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) }
                val restore = prefs.savedMediaVolume
                if (restore > 0 && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, restore.coerceIn(1, max), 0) }
                }
                if (nm.isNotificationPolicyAccessGranted) {
                    runCatching { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE }
                } else if (!askedDndToast) {
                    askedDndToast = true
                    Toast.makeText(svc, "Grant Do Not Disturb access for full Silent ringer control", Toast.LENGTH_SHORT).show()
                }
            }
            else -> {
                runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) }
                val restore = prefs.savedMediaVolume
                if (restore > 0 && am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
                    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, restore.coerceIn(1, max), 0) }
                }
                if (nm.isNotificationPolicyAccessGranted) {
                    runCatching { am.ringerMode = AudioManager.RINGER_MODE_NORMAL }
                }
            }
        }
    }

    private var askedDndToast = false

    init { build(); if (startEditing) toggleEdit() }

    fun refresh() {
        updaters.forEach { runCatching { it() } }
        if (prefs.panelStyle == 1) headerStatus?.text = hyperOsStatusLine()
    }

    fun dispose() {
        handler.removeCallbacksAndMessages(null)
        activeMediaController = null
    }

    private fun build() {
        val hyperOs = prefs.panelStyle == 1
        val header = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(if (hyperOs) 2.dp else 8.dp, 0, 0, if (hyperOs) 10.dp else 16.dp)
        }
        val clock = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL }
        if (hyperOs) {
            clock.addView(TextClock(svc).apply {
                format12Hour = "EEE, d MMM"; format24Hour = "EEE, d MMM"
                textSize = 16f; setTextColor(pal.onSurface); includeFontPadding = false
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            })
            headerStatus = svc.text(hyperOsStatusLine(), 11f, pal.onVariant).apply {
                setPadding(1.dp, 4.dp, 0, 0)
                maxLines = 1
            }
            clock.addView(headerStatus)
        } else {
            clock.addView(TextClock(svc).apply {
                format12Hour = "h:mm"; format24Hour = "HH:mm"
                textSize = 40f; setTextColor(pal.onSurface); includeFontPadding = false
                typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            })
            clock.addView(TextClock(svc).apply {
                format12Hour = "EEE, d MMM"; format24Hour = "EEE, d MMM"
                textSize = 14f; setTextColor(pal.onVariant); includeFontPadding = false
                setPadding(2.dp, 6.dp, 0, 0)
            })
        }
        header.addView(clock, LinearLayout.LayoutParams(0, -2, 1f))
        val buttonSize = if (hyperOs) 38.dp else 44.dp
        if (onSwitchToNotif != null) {
            header.addView(iconButton(R.drawable.ic_notifications) { onSwitchToNotif.invoke() },
                LinearLayout.LayoutParams(buttonSize, buttonSize).apply { marginEnd = if (hyperOs) 5.dp else 8.dp })
        }
        editBtn = iconButton(R.drawable.ic_edit) { toggleEdit() }
        header.addView(editBtn, LinearLayout.LayoutParams(buttonSize, buttonSize))
        header.addView(iconButton(R.drawable.ic_settings) { svc.openSettings(Settings.ACTION_SETTINGS) },
            LinearLayout.LayoutParams(buttonSize, buttonSize).apply { marginStart = if (hyperOs) 5.dp else 8.dp })
        content.addView(header, LinearLayout.LayoutParams(-1, -2))
        content.addView(body, LinearLayout.LayoutParams(-1, -2))
        view.addView(content, android.widget.FrameLayout.LayoutParams(-1, -2))
        buildBody()
    }

    private fun toggleEdit() {
        editing = !editing
        editBtn.setImageDrawable(svc.tinted(if (editing) R.drawable.ic_check else R.drawable.ic_edit, pal.onSurface))
        if (editing) buildEditor() else buildBody()
    }

    // ---------- Mod biasa ----------
    private fun buildBody() {
        updaters.clear()
        body.removeAllViews()
        activeScroller = null
        val view = body
        if (prefs.panelStyle == 1) {
            buildHyperOsBody(view)
            return
        }

        // Kawalan brightness dan sound boleh disusun serta disembunyikan melalui Edit.
        val cr = svc.contentResolver
        val am = svc.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = svc.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val sliderHeightDp = sTop(50).coerceIn(26, 76)
        val btnRadius = dpToPx(sliderHeightDp / 2f)
        lateinit var autoBrightBtn: TextView
        val bright = M3Slider(svc, pal, R.drawable.ic_brightness, sliderHeightDp) { v ->
            if (Settings.System.canWrite(svc)) {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (v * 255f).roundToInt().coerceIn(1, 255))
                autoBrightBtn.background = rippleBg(pal.high, btnRadius, withAlpha(pal.onSurface, .14f))
                autoBrightBtn.setTextColor(pal.onVariant)
            } else if (!askedWrite) {
                askedWrite = true
                svc.openSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS, "package:${svc.packageName}")
            }
        }
        autoBrightBtn = svc.text("A", spTop(14f), pal.onVariant, bold = true).apply {
            gravity = Gravity.CENTER
            contentDescription = "Auto brightness mode"
            setOnClickListener {
                if (Settings.System.canWrite(svc)) {
                    val cur = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                    val next = if (cur == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                    } else {
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                    }
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, next)
                    if (prefs.haptics) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    refresh()
                } else if (!askedWrite) {
                    askedWrite = true
                    svc.openSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS, "package:${svc.packageName}")
                }
            }
        }
        val brightRow = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(bright, LinearLayout.LayoutParams(0, -2, 1f))
            addView(autoBrightBtn, LinearLayout.LayoutParams(sliderHeightDp.dp, sliderHeightDp.dp).apply { marginStart = sTop(8).dp })
        }
        lateinit var soundModeBtn: TextView
        val vol = M3Slider(svc, pal, R.drawable.ic_volume, sliderHeightDp) { v ->
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val target = (v * max).roundToInt().coerceIn(0, max)
            if (target > 0) {
                runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) }
                if (prefs.volumeMode == 1) prefs.volumeMode = 0
            }
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            if (target > 0) {
                val (lbl, col, act) = volumeModeMeta(resolveVolumeMode(am))
                soundModeBtn.text = lbl
                soundModeBtn.background = rippleBg(if (act) col else pal.high, btnRadius, withAlpha(pal.onSurface, .14f))
                soundModeBtn.setTextColor(if (act) Color.WHITE else pal.onVariant)
            }
        }
        soundModeBtn = svc.text("N", spTop(14f), pal.onVariant, bold = true).apply {
            gravity = Gravity.CENTER
            contentDescription = "Sound mode: Normal"
            setOnClickListener {
                cycleVolumeMode(am, nm)
                if (prefs.haptics) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                refresh()
            }
        }
        val volRow = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(vol, LinearLayout.LayoutParams(0, -2, 1f))
            addView(soundModeBtn, LinearLayout.LayoutParams(sliderHeightDp.dp, sliderHeightDp.dp).apply { marginStart = sTop(8).dp })
        }
        prefs.controlOrder().filter { prefs.controlEnabled(it) }.forEach { id ->
            val controlView: View = if (id == "brightness") brightRow else volRow
            view.addView(controlView, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = if (id == "sound") sTop(10).dp else 0
                bottomMargin = sTop(6).dp
            })
        }
        updaters += {
            bright.setSystemValue(Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
            val isAuto = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) ==
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
            autoBrightBtn.background = rippleBg(if (isAuto) pal.primary else pal.high, btnRadius, withAlpha(pal.onSurface, .14f))
            autoBrightBtn.setTextColor(if (isAuto) pal.onPrimary else pal.onVariant)
            vol.setSystemValue(am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1))
            val mode = resolveVolumeMode(am)
            val (lbl, col, act) = volumeModeMeta(mode)
            soundModeBtn.text = lbl
            soundModeBtn.contentDescription = when (mode) {
                1 -> "Sound mode: Mute"
                2 -> "Sound mode: Silent"
                else -> "Sound mode: Normal"
            }
            soundModeBtn.background = rippleBg(if (act) col else pal.high, btnRadius, withAlpha(pal.onSurface, .14f))
            soundModeBtn.setTextColor(if (act) Color.WHITE else pal.onVariant)
        }

        // ---- Grid tile ----
        val specs = tiles.enabled(prefs)
        val hyperOs = prefs.panelStyle == 1
        val columns = if (hyperOs) 2 else prefs.tileCols
        val largeH = sTile(if (hyperOs) 76 else 68).dp
        if (columns == 2) {
            specs.chunked(2).forEach { pair ->
                val row = LinearLayout(svc).apply {
                    orientation = LinearLayout.HORIZONTAL
                    clipChildren = false
                }
                pair.forEachIndexed { i, spec ->
                    row.addView(largeTile(spec), LinearLayout.LayoutParams(0, largeH, 1f).apply {
                        if (i == 0) marginEnd = sTile(4).dp else marginStart = sTile(4).dp
                    })
                }
                if (pair.size == 1) row.addView(View(svc), LinearLayout.LayoutParams(0, largeH, 1f).apply { marginStart = sTile(4).dp })
                view.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = sTile(if (hyperOs) 10 else 8).dp })
            }
        } else {
            specs.chunked(4).forEach { group ->
                val row = LinearLayout(svc).apply {
                    orientation = LinearLayout.HORIZONTAL
                    clipChildren = false
                }
                group.forEach { spec -> row.addView(smallTile(spec), LinearLayout.LayoutParams(0, -2, 1f)) }
                repeat(4 - group.size) { row.addView(View(svc), LinearLayout.LayoutParams(0, 1, 1f)) }
                view.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = sTile(12).dp })
            }
        }

        refresh()
    }

    // ---------- HyperOS Control Center ----------
    private fun buildHyperOsBody(target: LinearLayout) {
        val cr = svc.contentResolver
        val am = svc.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val nm = svc.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val mainRowHeight = sTop(82).dp
        val controlCardHeightDp = sTop(184).coerceIn(104, 270)
        val sliderWidthDp = sTop(72).coerceIn(40, 108)
        val tileRowHeight = sTile(80).dp

        val all = tiles.allSpecs()
        // Dua kad rangkaian ialah bahagian utama Control Center HyperOS dan kekal tersedia.
        val mainTiles = listOf("internet", "data").mapNotNull { id ->
            all.firstOrNull { it.meta.id == id }
        }
        val mainIds = mainTiles.map { it.meta.id }.toSet()

        val networkRow = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
        }
        mainTiles.forEachIndexed { index, spec ->
            networkRow.addView(hyperOsMainTile(spec), LinearLayout.LayoutParams(0, mainRowHeight, 1f).apply {
                if (index == 0) marginEnd = sTop(6).dp else marginStart = sTop(6).dp
            })
        }
        target.addView(networkRow, LinearLayout.LayoutParams(-1, mainRowHeight).apply { topMargin = sTop(3).dp })

        val vTrack = frostedTrackColor()
        lateinit var brightness: M3VerticalSlider
        brightness = M3VerticalSlider(
            svc, pal, R.drawable.ic_brightness,
            heightDp = controlCardHeightDp, widthDp = sliderWidthDp,
            fillColor = android.graphics.Color.WHITE,
            trackColor = vTrack,
            activeIconColor = 0xFF777D86.toInt(),
            inactiveIconColor = if (pal.dark) android.graphics.Color.WHITE else pal.onSurface,
            onToggleMode = {
                if (Settings.System.canWrite(svc)) {
                    val cur = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                    val next = if (cur == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                    } else {
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                    }
                    Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, next)
                    if (prefs.haptics) brightness.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    refresh()
                } else if (!askedWrite) {
                    askedWrite = true
                    svc.openSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS, "package:${svc.packageName}")
                }
            }
        ) { value ->
            if (Settings.System.canWrite(svc)) {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, (value * 255f).roundToInt().coerceIn(1, 255))
                brightness.setAutoMode(false)
            } else if (!askedWrite) {
                askedWrite = true
                svc.openSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS, "package:${svc.packageName}")
            }
        }
        lateinit var volume: M3VerticalSlider
        volume = M3VerticalSlider(
            svc, pal, R.drawable.ic_volume,
            heightDp = controlCardHeightDp, widthDp = sliderWidthDp,
            fillColor = android.graphics.Color.WHITE,
            trackColor = vTrack,
            activeIconColor = 0xFF777D86.toInt(),
            inactiveIconColor = if (pal.dark) android.graphics.Color.WHITE else pal.onSurface,
            onToggleMode = {
                cycleVolumeMode(am, nm)
                if (prefs.haptics) volume.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                refresh()
            }
        ) { value ->
            val maxVolume = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val targetVol = (value * maxVolume).roundToInt().coerceIn(0, maxVolume)
            if (targetVol > 0) {
                runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) }
                if (prefs.volumeMode == 1) prefs.volumeMode = 0
                val (lbl, col, act) = volumeModeMeta(resolveVolumeMode(am))
                volume.setBadge(lbl, col, act)
            }
            runCatching {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
            }
        }

        brightness.contentDescription = "Screen brightness"
        volume.contentDescription = "Media volume and sound mode"
        val controlsRow = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mediaControlHeight = controlCardHeightDp.dp
        controlsRow.addView(mediaCard(), LinearLayout.LayoutParams(0, mediaControlHeight, 1f).apply { marginEnd = sTop(7).dp })
        prefs.controlOrder().filter { prefs.controlEnabled(it) }.forEach { id ->
            val slider = if (id == "brightness") brightness else volume
            controlsRow.addView(slider, LinearLayout.LayoutParams(sliderWidthDp.dp, mediaControlHeight).apply { marginStart = sTop(7).dp })
        }
        target.addView(controlsRow, LinearLayout.LayoutParams(-1, mediaControlHeight).apply { topMargin = sTop(14).dp })

        updaters += {
            brightness.setSystemValue(Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
            brightness.setAutoMode(
                Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL) ==
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
            )
            volume.setSystemValue(am.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1))
            val mode = resolveVolumeMode(am)
            val (lbl, col, act) = volumeModeMeta(mode)
            volume.setBadge(lbl, col, act)
        }

        val shortcuts = tiles.enabled(prefs).filterNot { it.meta.id in mainIds }
        shortcuts.chunked(4).forEach { rowSpecs ->
            val row = LinearLayout(svc).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                clipChildren = false
            }
            rowSpecs.forEachIndexed { index, spec ->
                row.addView(hyperOsCircleTile(spec), LinearLayout.LayoutParams(0, tileRowHeight, 1f).apply {
                    if (index > 0) marginStart = sTile(3).dp
                    if (index < rowSpecs.lastIndex) marginEnd = sTile(3).dp
                })
            }
            repeat(4 - rowSpecs.size) {
                row.addView(View(svc), LinearLayout.LayoutParams(0, tileRowHeight, 1f))
            }
            target.addView(row, LinearLayout.LayoutParams(-1, tileRowHeight).apply { topMargin = sTile(7).dp })
        }
        refresh()
    }

    private fun hyperOsStatusLine(): String {
        val network = runCatching {
            val cm = svc.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> "No connection"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi connected"
                caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile network"
                else -> "Connected"
            }
        }.getOrDefault("Connected")
        val battery = runCatching {
            val intent = svc.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra("level", -1) ?: -1
            val scale = intent?.getIntExtra("scale", 100) ?: 100
            if (level >= 0 && scale > 0) "${(level * 100 / scale)}%" else ""
        }.getOrDefault("")
        return listOf(network, battery).filter { it.isNotBlank() }.joinToString("  •  ")
    }


    private fun hyperOsWifiInfo(): Pair<String, String> {
        val wifi = svc.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
        if (!wifi.isWifiEnabled) return "Wi-Fi" to "Off"
        val info = runCatching { wifi.connectionInfo }.getOrNull()
        val ssid = info?.ssid?.removePrefix("\"")?.removeSuffix("\"")
        val connected = info?.supplicantState == android.net.wifi.SupplicantState.COMPLETED &&
            !ssid.isNullOrBlank() && ssid != "<unknown ssid>"
        return if (connected) ssid!! to "Connected" else "Wi-Fi" to "On"
    }

    private fun hyperOsMainTile(spec: TileSpec): View {
        val box = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(sTop(15).dp, 0, sTop(10).dp, 0)
            clipChildren = false
            isClickable = true
            isFocusable = true
        }
        val icon = ImageView(svc).apply { scaleType = ImageView.ScaleType.CENTER_INSIDE }
        val texts = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(sTop(11).dp, 0, 0, 0)
        }
        val displayName = if (spec.meta.id == "internet") "Wi-Fi" else "Mobile data"
        val title = svc.text(displayName, spTop(15.5f), android.graphics.Color.WHITE, medium = true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val subtitle = svc.text("", spTop(12.5f), withAlpha(android.graphics.Color.WHITE, .78f)).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        texts.addView(title)
        texts.addView(subtitle, LinearLayout.LayoutParams(-1, -2).apply { topMargin = sTop(4).dp })
        box.addView(icon, LinearLayout.LayoutParams(sTop(31).dp, sTop(31).dp))
        box.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        wire(box, spec, icon)

        var last: Boolean? = null
        var lastSubtitle = ""
        val cornerR = dpToPx(27f * topScale)
        updaters += {
            val on = stateOf(spec)
            val wifiInfo = if (spec.meta.id == "internet") hyperOsWifiInfo() else null
            val currentTitle = if (spec.meta.id == "internet") wifiInfo?.first ?: "Wi-Fi" else displayName
            val sub = when (spec.meta.id) {
                "internet" -> wifiInfo?.second ?: if (on) "On" else "Off"
                "data" -> if (on) "On" else "Off"
                else -> runCatching { spec.subtitle(on) }.getOrDefault(if (on) "On" else "Off")
            }
            if (on != last || sub != lastSubtitle || title.text != currentTitle) {
                last = on
                lastSubtitle = sub
                title.text = currentTitle
                val activeFill = if (prefs.accent == 0) 0xFF347FF2.toInt() else pal.primary
                val inactiveFill = frostedCardColor(if (pal.dark) 0xFF151515.toInt() else 0xFFE5E8ED.toInt())
                val fg = if (on) android.graphics.Color.WHITE else pal.onSurface
                box.background = rippleBg(if (on) activeFill else inactiveFill, cornerR, withAlpha(fg, .15f))
                icon.setImageDrawable(svc.tinted(spec.meta.icon, fg))
                title.setTextColor(fg)
                subtitle.setTextColor(if (on) withAlpha(fg, .82f) else pal.onVariant)
                subtitle.text = sub
            }
        }
        return box
    }

    private fun hyperOsCircleTile(spec: TileSpec): View {
        val sizePx = sTile(68).dp
        val padPx = sTile(20).dp
        val radiusPx = dpToPx(34f * tileScale)
        val holder = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            clipChildren = false
        }
        val icon = ImageView(svc).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(padPx, padPx, padPx, padPx)
            contentDescription = spec.meta.label
        }
        holder.addView(icon, LinearLayout.LayoutParams(sizePx, sizePx))
        holder.contentDescription = spec.meta.label
        wire(icon, spec, icon)
        var last: Boolean? = null
        updaters += {
            val on = stateOf(spec)
            if (on != last) {
                last = on
                val offFill = frostedCardColor(pal.high)
                icon.background = rippleBg(if (on) pal.primary else offFill, radiusPx,
                    withAlpha(if (on) android.graphics.Color.WHITE else pal.onSurface, .16f))
                icon.setImageDrawable(svc.tinted(spec.meta.icon, if (on) android.graphics.Color.WHITE else pal.onSurface))
            }
        }
        return holder
    }

    private fun mediaCard(): View {
        val cardRadius = dpToPx(23f * topScale)
        val artRadius = dpToPx(9f * topScale)
        val card = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            setPadding(sTop(15).dp, sTop(13).dp, sTop(12).dp, sTop(10).dp)
            background = rippleBg(frostedCardColor(if (pal.dark) 0xFF151515.toInt() else 0xFFE8E9EC.toInt()), cardRadius,
                withAlpha(pal.onSurface, .12f))
        }
        val topRow = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val artwork = ImageView(svc).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageDrawable(svc.tinted(R.drawable.ic_media, if (pal.dark) android.graphics.Color.WHITE else pal.onSurface))
            background = cornerShape(withAlpha(if (pal.dark) 0xFF2B2E36.toInt() else 0xFFD2D5DA.toInt(), if (prefs.blur > 0) 0.78f else 1f),
                artRadius, artRadius, artRadius, artRadius)
            clipToOutline = true
            contentDescription = "Album artwork"
        }
        val artSize = sTop(44).dp
        topRow.addView(artwork, LinearLayout.LayoutParams(artSize, artSize))
        topRow.addView(View(svc), LinearLayout.LayoutParams(0, 1, 1f))
        val eqView = if (prefs.lottieAnimations) {
            LottieAnimationView(svc).apply {
                setAnimation(R.raw.lottie_media_eq)
                repeatCount = LottieDrawable.INFINITE
                visibility = View.INVISIBLE
            }.also { topRow.addView(it, LinearLayout.LayoutParams(sTop(24).dp, sTop(24).dp)) }
        } else null
        card.addView(topRow, LinearLayout.LayoutParams(-1, -2))

        val title = svc.text("Not playing", spTop(14f), pal.onSurface, medium = true).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, sTop(11).dp, 0, 0)
        }
        val subtitle = svc.text(
            if (HyperNotificationListener.isEnabled(svc)) "Start music in any app" else "Enable Notification access for player controls",
            spTop(11.5f), pal.onVariant
        ).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, sTop(4).dp, 0, 0)
        }
        card.addView(title)
        card.addView(subtitle)
        card.addView(View(svc), LinearLayout.LayoutParams(-1, 0, 1f))

        val controls = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun mediaButton(res: Int, description: String, action: () -> Unit): ImageView {
            val button = ImageView(svc).apply {
                setImageDrawable(svc.tinted(res, if (pal.dark) android.graphics.Color.WHITE else pal.onSurface))
                contentDescription = description
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                isClickable = true
                isFocusable = true
                setPadding(sTop(5).dp, sTop(4).dp, sTop(5).dp, sTop(4).dp)
                background = rippleBg(android.graphics.Color.TRANSPARENT, dpToPx(18f * topScale), withAlpha(pal.onSurface, .18f))
                setOnClickListener { action() }
            }
            controls.addView(button, LinearLayout.LayoutParams(0, sTop(36).dp, 1f))
            return button
        }
        val previous = mediaButton(R.drawable.ic_media_previous, "Previous track") {
            runCatching { activeMediaController?.transportControls?.skipToPrevious() }
        }
        val playPause = mediaButton(R.drawable.ic_media_play, "Play or pause") {
            val controller = activeMediaController ?: return@mediaButton
            runCatching {
                val state = controller.playbackState?.state
                if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING) {
                    controller.transportControls.pause()
                } else {
                    controller.transportControls.play()
                }
            }
        }
        val next = mediaButton(R.drawable.ic_media_next, "Next track") {
            runCatching { activeMediaController?.transportControls?.skipToNext() }
        }

        // Simpan butang sebagai tag supaya callback media boleh mengemas kini status ikon.
        playPause.tag = "play"
        card.addView(controls, LinearLayout.LayoutParams(-1, sTop(38).dp).apply { topMargin = sTop(4).dp })

        card.setOnClickListener {
            val controller = activeMediaController
            val launch = controller?.packageName?.let { svc.packageManager.getLaunchIntentForPackage(it) }
            if (launch != null) {
                launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { svc.startActivity(launch) }
            } else if (!HyperNotificationListener.isEnabled(svc)) {
                svc.openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            }
        }

        fun update() = refreshMediaUi(artwork, title, subtitle, playPause, previous, next, eqView)
        // The callback is switched whenever Android changes the active media session.
        updateMediaController()
        updaters += {
            updateMediaController()
            update()
        }
        update()
        return card
    }

    private fun updateMediaController() {
        val next = runCatching {
            val manager = svc.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val sessions = manager.getActiveSessions(ComponentName(svc, HyperNotificationListener::class.java))
            sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull { it.metadata != null }
                ?: sessions.firstOrNull { it.playbackState?.state?.let { state -> state != PlaybackState.STATE_NONE } == true }
        }.getOrNull()
        if (next?.sessionToken == activeMediaController?.sessionToken) return
        activeMediaController = next
    }

    private fun refreshMediaUi(
        artwork: ImageView,
        title: TextView,
        subtitle: TextView,
        playPauseRef: ImageView? = null,
        previousRef: ImageView? = null,
        nextRef: ImageView? = null,
        eqView: LottieAnimationView? = null
    ) {
        val controller = activeMediaController
        val metadata = controller?.metadata
        if (controller == null) {
            title.text = "Not playing"
            subtitle.text = if (HyperNotificationListener.isEnabled(svc)) "Start music in any app" else "Enable Notification access for player controls"
            artwork.setImageDrawable(svc.tinted(R.drawable.ic_media, if (pal.dark) android.graphics.Color.WHITE else pal.onSurface))
            playPauseRef?.setImageDrawable(svc.tinted(R.drawable.ic_media_play, if (pal.dark) android.graphics.Color.WHITE else pal.onSurface))
            playPauseRef?.isEnabled = false
            previousRef?.isEnabled = false
            nextRef?.isEnabled = false
            previousRef?.alpha = .35f
            nextRef?.alpha = .35f
            eqView?.let { if (it.isAnimating) it.pauseAnimation(); it.visibility = View.INVISIBLE }
            return
        }

        val titleText = metadata?.getText(MediaMetadata.METADATA_KEY_TITLE)?.toString()
            ?.takeIf { it.isNotBlank() } ?: appName(controller.packageName)
        val artistText = metadata?.getText(MediaMetadata.METADATA_KEY_ARTIST)?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: metadata?.getText(MediaMetadata.METADATA_KEY_ALBUM)?.toString()?.takeIf { it.isNotBlank() }
            ?: appName(controller.packageName)
        title.text = titleText
        subtitle.text = artistText

        val art = runCatching {
            metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        }.getOrNull()
        if (art != null) artwork.setImageDrawable(BitmapDrawable(svc.resources, art))
        else artwork.setImageDrawable(svc.tinted(R.drawable.ic_media, if (pal.dark) android.graphics.Color.WHITE else pal.onSurface))

        val state = controller.playbackState?.state
        val playing = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING
        eqView?.let {
            if (playing) {
                it.visibility = View.VISIBLE
                if (!it.isAnimating) it.playAnimation()
            } else {
                if (it.isAnimating) it.pauseAnimation()
                it.visibility = View.INVISIBLE
            }
        }
        playPauseRef?.setImageDrawable(svc.tinted(
            if (playing) R.drawable.ic_media_pause else R.drawable.ic_media_play,
            if (pal.dark) android.graphics.Color.WHITE else pal.onSurface
        ))
        val actions = controller.playbackState?.actions ?: 0L
        val canPrevious = (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L
        val canNext = (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L
        previousRef?.isEnabled = canPrevious
        previousRef?.alpha = if (canPrevious) 1f else .35f
        nextRef?.isEnabled = canNext
        nextRef?.alpha = if (canNext) 1f else .35f
        playPauseRef?.isEnabled = true
        playPauseRef?.alpha = 1f
    }

    private fun appName(packageName: String): String = runCatching {
        svc.packageManager.getApplicationLabel(svc.packageManager.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    // ---------- Editor Quick Settings gaya Android ----------
    private fun buildEditor() {
        updaters.clear()
        body.removeAllViews()

        val scroller = MaxHeightScrollView(svc, (svc.resources.displayMetrics.heightPixels * 0.62f).toInt())
        val content = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4.dp, 0, 4.dp, 8.dp)
        }

        content.addView(svc.text("Edit", 22f, pal.onSurface, medium = true).apply {
            setPadding(8.dp, 4.dp, 0, 4.dp)
        })
        content.addView(svc.text("Touch and hold a tile to rearrange it. Wi-Fi and Mobile data stay in the top cards.", 13f, pal.onVariant).apply {
            setPadding(8.dp, 0, 8.dp, 16.dp)
        })

        val activeLabel = svc.text("ACTIVE TILES", 12f, pal.onVariant, medium = true).apply {
            setPadding(8.dp, 8.dp, 0, 8.dp)
        }
        content.addView(activeLabel)
        val activeGrid = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL }
        val availableLabel = svc.text("AVAILABLE TILES", 12f, pal.onVariant, medium = true).apply {
            setPadding(8.dp, 20.dp, 0, 8.dp)
        }
        val availableGrid = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL }

        fun refreshLists() {
            activeGrid.removeAllViews()
            availableGrid.removeAllViews()
            val order = prefs.tileOrder().filterNot { it == "internet" || it == "data" }
            val active = order.filter { prefs.tileEnabled(it) }
            val available = order.filterNot { prefs.tileEnabled(it) }

            fun populate(target: LinearLayout, ids: List<String>, isActive: Boolean) {
                ids.chunked(2).forEach { pair ->
                    val line = LinearLayout(svc).apply { orientation = LinearLayout.HORIZONTAL }
                    pair.forEachIndexed { index, id ->
                        val meta = TileCatalog.meta(id) ?: return@forEachIndexed
                        val card = LinearLayout(svc).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(12.dp, 10.dp, 10.dp, 10.dp)
                            background = rippleBg(pal.container, 18.dpf, withAlpha(pal.onSurface, .10f))
                            isClickable = true
                            isLongClickable = true
                            contentDescription = if (isActive) "${meta.label}, drag to rearrange or remove" else "${meta.label}, drag to add"
                            setOnLongClickListener { v ->
                                val clip = ClipData.newPlainText("tile", id)
                                v.startDragAndDrop(clip, View.DragShadowBuilder(v), id, 0)
                            }
                        }
                        card.addView(ImageView(svc).apply {
                            setImageDrawable(svc.tinted(meta.icon, if (isActive) pal.primary else pal.onVariant))
                        }, LinearLayout.LayoutParams(24.dp, 24.dp))
                        card.addView(svc.text(meta.label, 13f, pal.onSurface, medium = true).apply {
                            maxLines = 2
                            ellipsize = TextUtils.TruncateAt.END
                            setPadding(9.dp, 0, 2.dp, 0)
                        }, LinearLayout.LayoutParams(0, -2, 1f))
                        card.addView(svc.text(if (isActive) "−" else "+", 24f, pal.onVariant, medium = true).apply {
                            gravity = Gravity.CENTER
                            setPadding(5.dp, 0, 2.dp, 0)
                            isClickable = true
                            setOnClickListener {
                                prefs.setTileEnabled(id, !isActive)
                                refreshLists()
                            }
                        }, LinearLayout.LayoutParams(28.dp, 36.dp))
                        line.addView(card, LinearLayout.LayoutParams(0, 64.dp, 1f).apply {
                            if (index == 0) marginEnd = 4.dp else marginStart = 4.dp
                        })
                    }
                    if (pair.size == 1) line.addView(View(svc), LinearLayout.LayoutParams(0, 64.dp, 1f).apply { marginStart = 4.dp })
                    target.addView(line, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 4.dp })
                }
            }

            populate(activeGrid, active, true)
            populate(availableGrid, available, false)
        }

        fun installDropTarget(target: LinearLayout, receivesActive: Boolean) {
            target.setOnDragListener { v, event ->
                when (event.action) {
                    android.view.DragEvent.ACTION_DRAG_STARTED -> true
                    android.view.DragEvent.ACTION_DRAG_ENTERED -> { v.alpha = 0.78f; true }
                    android.view.DragEvent.ACTION_DRAG_EXITED -> { v.alpha = 1f; true }
                    android.view.DragEvent.ACTION_DROP -> {
                        v.alpha = 1f
                        val id = event.localState as? String ?: return@setOnDragListener false
                        if (TileCatalog.meta(id) == null) return@setOnDragListener false
                        if (receivesActive) {
                            prefs.setTileEnabled(id, true)
                            val order = prefs.tileOrder().filterNot { it == "internet" || it == "data" }.toMutableList()
                            order.remove(id)
                            val activeCount = order.count { prefs.tileEnabled(it) }
                            val targetRow = (event.y / 68.dp.toFloat()).toInt().coerceAtLeast(0)
                            val targetColumn = if (event.x >= v.width / 2f) 1 else 0
                            val targetIndex = (targetRow * 2 + targetColumn).coerceIn(0, activeCount)
                            val activeIds = order.filter { prefs.tileEnabled(it) }.toMutableList()
                            activeIds.add(targetIndex.coerceAtMost(activeIds.size), id)
                            val inactiveIds = order.filterNot { prefs.tileEnabled(it) }
                            prefs.setTileOrder(activeIds + inactiveIds)
                        } else {
                            prefs.setTileEnabled(id, false)
                        }
                        refreshLists()
                        true
                    }
                    android.view.DragEvent.ACTION_DRAG_ENDED -> { v.alpha = 1f; true }
                    else -> true
                }
            }
        }
        installDropTarget(activeGrid, true)
        installDropTarget(availableGrid, false)
        content.addView(activeGrid)
        content.addView(availableLabel)
        content.addView(availableGrid)

        content.addView(svc.text("CONTROLS", 12f, pal.onVariant, medium = true).apply {
            setPadding(8.dp, 22.dp, 0, 8.dp)
        })
        content.addView(svc.text("Show, hide, or drag brightness and sound to change their position.", 13f, pal.onVariant).apply {
            setPadding(8.dp, 0, 8.dp, 8.dp)
        })
        val controlsGrid = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL }
        fun refreshControls() {
            controlsGrid.removeAllViews()
            val order = prefs.controlOrder()
            order.chunked(2).forEach { pair ->
                val line = LinearLayout(svc).apply { orientation = LinearLayout.HORIZONTAL }
                pair.forEachIndexed { index, id ->
                    val active = prefs.controlEnabled(id)
                    val isBright = id == "brightness"
                    val label = if (isBright) "Brightness" else "Sound"
                    val icon = if (isBright) R.drawable.ic_brightness else R.drawable.ic_volume
                    val card = LinearLayout(svc).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(12.dp, 10.dp, 10.dp, 10.dp)
                        background = rippleBg(pal.container, 18.dpf, withAlpha(pal.onSurface, .10f))
                        isClickable = true
                        isLongClickable = true
                        contentDescription = "$label, drag to rearrange"
                        setOnLongClickListener { v ->
                            val clip = ClipData.newPlainText("control", id)
                            v.startDragAndDrop(clip, View.DragShadowBuilder(v), id, 0)
                        }
                    }
                    card.addView(ImageView(svc).apply { setImageDrawable(svc.tinted(icon, if (active) pal.primary else pal.onVariant)) }, LinearLayout.LayoutParams(24.dp, 24.dp))
                    card.addView(svc.text(label, 13f, pal.onSurface, medium = true).apply { setPadding(9.dp, 0, 0, 0) }, LinearLayout.LayoutParams(0, -2, 1f))
                    card.addView(svc.text(if (active) "−" else "+", 24f, pal.onVariant, medium = true).apply {
                        gravity = Gravity.CENTER
                        setOnClickListener { prefs.setControlEnabled(id, !active); refreshControls() }
                    }, LinearLayout.LayoutParams(28.dp, 36.dp))
                    line.addView(card, LinearLayout.LayoutParams(0, 60.dp, 1f).apply { if (index == 0) marginEnd = 4.dp else marginStart = 4.dp })
                }
                if (pair.size == 1) line.addView(View(svc), LinearLayout.LayoutParams(0, 60.dp, 1f).apply { marginStart = 4.dp })
                controlsGrid.addView(line, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 4.dp })
            }
        }
        controlsGrid.setOnDragListener { v, event ->
            when (event.action) {
                android.view.DragEvent.ACTION_DRAG_STARTED -> true
                android.view.DragEvent.ACTION_DROP -> {
                    val id = event.localState as? String ?: return@setOnDragListener false
                    if (id !in listOf("brightness", "sound")) return@setOnDragListener false
                    val order = prefs.controlOrder().toMutableList()
                    order.remove(id)
                    val targetIndex = if (event.x >= v.width / 2f) 1 else 0
                    order.add(targetIndex.coerceIn(0, order.size), id)
                    prefs.setControlOrder(order)
                    refreshControls()
                    true
                }
                else -> true
            }
        }
        content.addView(controlsGrid)
        refreshControls()

        content.addView(svc.text("APPEARANCE", 12f, pal.onVariant, medium = true).apply {
            setPadding(8.dp, 22.dp, 0, 8.dp)
        })
        content.addView(appearanceCard())

        scroller.addView(content)
        activeScroller = scroller
        body.addView(scroller, LinearLayout.LayoutParams(-1, -2))

        body.addView(svc.text("More settings", 14f, pal.onPrimaryContainer, medium = true).apply {
            gravity = Gravity.CENTER
            background = rippleBg(pal.primaryContainer, 22.dpf, withAlpha(pal.onPrimaryContainer, .14f))
            isClickable = true
            setOnClickListener { svc.openApp() }
        }, LinearLayout.LayoutParams(-1, 44.dp).apply { topMargin = 10.dp })
        refreshLists()
    }

    private val accents = listOf(
        0xFF4285F4.toInt(), 0xFF00A6A6.toInt(), 0xFF2E9E5B.toInt(), 0xFFD9A400.toInt(),
        0xFFF08C00.toInt(), 0xFFE5484D.toInt(), 0xFFE0489A.toInt(), 0xFF8E5CF7.toInt()
    )

    /** Pilihan rupa di dalam mod edit. Bentuk/saiz tile terus nampak; tema & warna membuka semula panel dalam mod edit. */
    private fun appearanceCard(): View {
        val col = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16.dp, 14.dp, 16.dp, 16.dp)
            background = cornerShape(pal.container, 22.dpf, 22.dpf, 22.dpf, 22.dpf)
        }
        col.addView(tilePreview())
        if (prefs.panelStyle != 1) {
            col.addView(segment("Tile shape", listOf("Dynamic", "Pill", "Rounded"), prefs.tileShape) { prefs.tileShape = it; buildEditor() })
            col.addView(segment("Tile size", listOf("Large", "Small"), if (prefs.tileCols == 4) 1 else 0) {
                prefs.tileCols = if (it == 1) 4 else 2; buildEditor()
            })
        }
        col.addView(segment("Theme", listOf("Auto", "Light", "Dark"), prefs.theme) { prefs.theme = it; svc.reopenEditing() })
        col.addView(svc.text("Accent color", 14f, pal.onSurface).apply { setPadding(0, 14.dp, 0, 8.dp) })
        val row = LinearLayout(svc)
        fun swatch(bg: android.graphics.drawable.Drawable, selected: Boolean, value: Int) {
            val v = ImageView(svc).apply {
                background = bg
                if (selected) { setImageDrawable(svc.tinted(R.drawable.ic_check, android.graphics.Color.WHITE)); setPadding(7.dp, 7.dp, 7.dp, 7.dp) }
                isClickable = true
                setOnClickListener { prefs.accent = value; svc.reopenEditing() }
            }
            row.addView(v, LinearLayout.LayoutParams(36.dp, 36.dp).apply { marginEnd = 10.dp })
        }
        val sweep = android.graphics.drawable.GradientDrawable().apply {
            gradientType = android.graphics.drawable.GradientDrawable.SWEEP_GRADIENT
            shape = android.graphics.drawable.GradientDrawable.OVAL
            colors = intArrayOf(0xFFEA4335.toInt(), 0xFFFBBC05.toInt(), 0xFF34A853.toInt(), 0xFF4285F4.toInt(), 0xFFEA4335.toInt())
        }
        swatch(sweep, prefs.accent == 0, 0)
        accents.forEach { c ->
            swatch(android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(c) }, prefs.accent == c, c)
        }
        col.addView(android.widget.HorizontalScrollView(svc).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        return col
    }

    private fun tilePreview(): View {
        val preview = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 10.dp)
        }
        fun big(name: String, icon: Int, on: Boolean) = LinearLayout(svc).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(14.dp, 0, 8.dp, 0)
            val fill = if (on) pal.primary else pal.container
            val fg = if (on) android.graphics.Color.WHITE else pal.onSurface
            background = rippleBg(fill, 18.dpf, withAlpha(fg, .13f))
            addView(ImageView(svc).apply { setImageDrawable(svc.tinted(icon, fg)) }, LinearLayout.LayoutParams(22.dp, 22.dp))
            addView(svc.text(name, 13f, fg, medium = true).apply { setPadding(10.dp, 0, 0, 0) })
        }
        val network = LinearLayout(svc)
        network.addView(big(if (prefs.panelStyle == 1) "Wi-Fi" else "Internet", R.drawable.ic_wifi, true),
            LinearLayout.LayoutParams(0, 52.dp, 1f).apply { marginEnd = 4.dp })
        network.addView(big(if (prefs.panelStyle == 1) "Mobile data" else "Bluetooth",
            if (prefs.panelStyle == 1) R.drawable.ic_data else R.drawable.ic_bluetooth, false),
            LinearLayout.LayoutParams(0, 52.dp, 1f).apply { marginStart = 4.dp })
        preview.addView(network)

        if (prefs.panelStyle == 1) {
            val circles = LinearLayout(svc).apply { gravity = Gravity.CENTER; setPadding(0, 9.dp, 0, 0) }
            listOf(R.drawable.ic_bluetooth, R.drawable.ic_airplane, R.drawable.ic_dnd, R.drawable.ic_flashlight).forEachIndexed { index, icon ->
                val on = index == 0
                val fg = if (on) android.graphics.Color.WHITE else pal.onSurface
                circles.addView(ImageView(svc).apply {
                    setPadding(13.dp, 13.dp, 13.dp, 13.dp)
                    setImageDrawable(svc.tinted(icon, fg))
                    background = rippleBg(if (on) pal.primary else pal.high, 23.dpf, withAlpha(fg, .14f))
                }, LinearLayout.LayoutParams(46.dp, 46.dp).apply { if (index > 0) marginStart = 9.dp })
            }
            preview.addView(circles)
        } else if (prefs.tileCols == 2) {
            preview.addView(M3Slider(svc, pal, R.drawable.ic_brightness, 44) {}.also { it.setSystemValue(0.6f) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8.dp })
        } else {
            preview.addView(M3Slider(svc, pal, R.drawable.ic_brightness, 44) {}.also { it.setSystemValue(0.6f) },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8.dp })
        }
        return preview
    }

    private fun segment(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit): View {
        val col = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 8.dp, 0, 4.dp) }
        col.addView(svc.text(title, 14f, pal.onSurface))
        val seg = LinearLayout(svc).apply { setPadding(0, 8.dp, 0, 0) }
        options.forEachIndexed { i, o ->
            val sel = i == selected
            seg.addView(svc.text(o, 13f, if (sel) pal.onSecondary else pal.onVariant, medium = true).apply {
                gravity = Gravity.CENTER
                background = rippleBg(if (sel) pal.secondary else pal.high, 18.dpf, withAlpha(pal.onSurface, .12f))
                isClickable = true
                setOnClickListener { if (!sel) onSelect(i) }
            }, LinearLayout.LayoutParams(0, 38.dp, 1f).apply { if (i > 0) marginStart = 6.dp })
        }
        col.addView(seg)
        return col
    }

    private fun arrow(res: Int, enabled: Boolean, onClick: () -> Unit) = ImageView(svc).apply {
        setImageDrawable(svc.tinted(res, pal.onVariant))
        setPadding(8.dp, 8.dp, 8.dp, 8.dp)
        alpha = if (enabled) 1f else 0.25f
        isClickable = enabled
        if (enabled) setOnClickListener { onClick() }
    }

    private fun iconButton(res: Int, onClick: () -> Unit) = ImageView(svc).apply {
        setImageDrawable(svc.tinted(res, pal.onSurface))
        setPadding(11.dp, 11.dp, 11.dp, 11.dp)
        background = rippleBg(pal.container, 22.dpf, withAlpha(pal.onSurface, .14f))
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun wire(v: View, spec: TileSpec, animTarget: View = v) {
        v.isClickable = true
        v.isFocusable = true
        v.setOnClickListener {
            if (prefs.haptics) v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            val becomingOn = !stateOf(spec)
            animateTileTap(spec.meta.id, v, animTarget, becomingOn)
            // Settings-launching and screen-closing tiles wait briefly so the bespoke icon animation plays first.
            if (spec.meta.id == "airplane" || spec.meta.id == "nfc" || spec.meta.id == "screen_record") {
                handler.postDelayed({ runCatching { spec.onTap() } }, 240)
            } else {
                runCatching { spec.onTap() }
            }
            handler.postDelayed({ refresh() }, 180)
            handler.postDelayed({ refresh() }, 700)
        }
        v.setOnLongClickListener {
            if (prefs.panelStyle == 1) showTileDetails(spec) else runCatching { spec.onLong() }
            true
        }
    }

    /** Unique, recognizable micro-animation per toggle tile on tap. */
    private fun animateTileTap(id: String, container: View, icon: View, becomingOn: Boolean) {
        container.animate().cancel()
        icon.animate().cancel()
        icon.translationX = 0f
        icon.translationY = 0f
        icon.rotation = 0f
        icon.rotationY = 0f
        icon.scaleX = 1f
        icon.scaleY = 1f
        icon.alpha = 1f

        if (container !== icon) {
            container.scaleX = 0.94f
            container.scaleY = 0.94f
            container.animate().scaleX(1f).scaleY(1f).setDuration(220)
                .setInterpolator(OvershootInterpolator(1.6f)).start()
        }

        when (id) {
            "airplane" -> {
                // Airplane banks up-right and soars off, then wraps seamlessly back from bottom-left.
                icon.animate()
                    .rotation(-28f)
                    .translationX(20.dpf)
                    .translationY(-20.dpf)
                    .scaleX(1.16f).scaleY(1.16f)
                    .alpha(0f)
                    .setDuration(190)
                    .setInterpolator(AccelerateInterpolator(1.4f))
                    .withEndAction {
                        icon.translationX = -18.dpf
                        icon.translationY = 18.dpf
                        icon.rotation = -12f
                        icon.scaleX = 0.85f
                        icon.scaleY = 0.85f
                        icon.animate()
                            .translationX(0f).translationY(0f).rotation(0f)
                            .scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(240)
                            .setInterpolator(DecelerateInterpolator(1.8f))
                            .start()
                    }
                    .start()
            }
            "bluetooth" -> {
                // 3D Y-axis magnetic spin + overshoot pop
                icon.animate()
                    .rotationY(360f)
                    .scaleX(1.20f).scaleY(1.20f)
                    .setDuration(320)
                    .setInterpolator(OvershootInterpolator(1.5f))
                    .withEndAction {
                        icon.rotationY = 0f
                        icon.animate().scaleX(1f).scaleY(1f).setDuration(130).start()
                    }
                    .start()
            }
            "internet" -> {
                // Wi-Fi signal upward wave hop
                icon.animate()
                    .translationY(-8.dpf)
                    .scaleX(1.22f).scaleY(1.22f)
                    .setDuration(150)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction {
                        icon.animate().translationY(0f).scaleX(1f).scaleY(1f)
                            .setDuration(220)
                            .setInterpolator(BounceInterpolator())
                            .start()
                    }
                    .start()
            }
            "data" -> {
                // Dual up/down traffic snap
                icon.animate()
                    .translationY(-7.dpf).scaleY(1.15f)
                    .setDuration(110)
                    .withEndAction {
                        icon.animate().translationY(5.dpf).scaleY(0.92f).setDuration(110)
                            .withEndAction {
                                icon.animate().translationY(0f).scaleY(1f).setDuration(130)
                                    .setInterpolator(OvershootInterpolator()).start()
                            }.start()
                    }.start()
            }
            "flashlight" -> {
                // Bright flare burst
                icon.animate()
                    .scaleX(1.38f).scaleY(1.38f).alpha(0.55f)
                    .setDuration(130)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction {
                        icon.animate().scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(220).setInterpolator(OvershootInterpolator(2f)).start()
                    }.start()
            }
            "rotate" -> {
                // Full 360 degree screen rotation spin
                val angle = if (becomingOn) 360f else -360f
                icon.animate()
                    .rotation(angle)
                    .scaleX(1.12f).scaleY(1.12f)
                    .setDuration(360)
                    .setInterpolator(OvershootInterpolator(1.2f))
                    .withEndAction {
                        icon.rotation = 0f
                        icon.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
                    }.start()
            }
            "location" -> {
                // Pin lifts and drops with bounce
                icon.animate()
                    .translationY(-10.dpf).scaleX(1.15f).scaleY(1.15f)
                    .setDuration(130)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction {
                        icon.animate().translationY(0f).scaleX(1f).scaleY(1f)
                            .setDuration(320).setInterpolator(BounceInterpolator()).start()
                    }.start()
            }
            "dnd" -> {
                // Moon gentle pendulum sway
                icon.animate().rotation(-24f).scaleX(1.12f).scaleY(1.12f).setDuration(120)
                    .withEndAction {
                        icon.animate().rotation(14f).setDuration(130).withEndAction {
                            icon.animate().rotation(0f).scaleX(1f).scaleY(1f).setDuration(150).start()
                        }.start()
                    }.start()
            }
            "battery" -> {
                // Electric surge double-pulse
                icon.animate().scaleX(1.28f).scaleY(1.28f).rotation(-10f).setDuration(110)
                    .withEndAction {
                        icon.animate().scaleX(0.92f).scaleY(0.92f).rotation(6f).setDuration(100)
                            .withEndAction {
                                icon.animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(140)
                                    .setInterpolator(OvershootInterpolator()).start()
                            }.start()
                    }.start()
            }
            "dark", "invert" -> {
                // Day/night 180 eclipse flip
                icon.animate().rotation(180f).scaleX(1.15f).scaleY(1.15f).setDuration(300)
                    .setInterpolator(OvershootInterpolator(1.3f))
                    .withEndAction {
                        icon.rotation = 0f
                        icon.animate().scaleX(1f).scaleY(1f).setDuration(100).start()
                    }.start()
            }
            "sound" -> {
                // Ringing bell shake
                icon.animate().rotation(-18f).setDuration(65).withEndAction {
                    icon.animate().rotation(18f).setDuration(75).withEndAction {
                        icon.animate().rotation(-12f).setDuration(65).withEndAction {
                            icon.animate().rotation(0f).setDuration(90).start()
                        }.start()
                    }.start()
                }.start()
            }
            "hotspot" -> {
                // Radar wave pulse
                icon.animate().scaleX(1.32f).scaleY(1.32f).alpha(0.75f).setDuration(150).withEndAction {
                    icon.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(210)
                        .setInterpolator(OvershootInterpolator(2.2f)).start()
                }.start()
            }
            "screen_record" -> {
                // Camera lens focus zoom + record blink
                icon.animate().scaleX(1.32f).scaleY(1.32f).alpha(0.45f).setDuration(110).withEndAction {
                    icon.animate().scaleX(0.90f).scaleY(0.90f).alpha(1f).setDuration(90).withEndAction {
                        icon.animate().scaleX(1f).scaleY(1f).setDuration(130)
                            .setInterpolator(OvershootInterpolator(1.8f)).start()
                    }.start()
                }.start()
            }
            else -> {
                // Crisp spring pop for screenshot / lock / power / privacy / nfc
                icon.animate().scaleX(0.80f).scaleY(0.80f).setDuration(90).withEndAction {
                    icon.animate().scaleX(1f).scaleY(1f).setDuration(200)
                        .setInterpolator(OvershootInterpolator(2f)).start()
                }.start()
            }
        }
    }

    /** HyperOS tiles open HyperCC's own detail sheet instead of the stock Settings page. */
    private fun showTileDetails(spec: TileSpec) {
        detailOverlay?.let { view.removeView(it) }
        val overlay = android.widget.FrameLayout(svc).apply {
            setBackgroundColor(0x99000000.toInt())
            isClickable = true
            setOnClickListener { dismissTileDetails() }
        }
        val sheet = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(22.dp, 20.dp, 22.dp, 22.dp)
            background = cornerShape(if (pal.dark) 0xFF202124.toInt() else 0xFFF2F3F5.toInt(), 28.dpf, 28.dpf, 0f, 0f)
            isClickable = true
            elevation = 18.dpf
        }
        val heading = LinearLayout(svc).apply { gravity = Gravity.CENTER_VERTICAL }
        heading.addView(svc.text("‹", 32f, pal.onSurface, light = true).apply {
            gravity = Gravity.CENTER
            setOnClickListener { dismissTileDetails() }
        }, LinearLayout.LayoutParams(44.dp, 44.dp))
        heading.addView(svc.text(spec.meta.label, 21f, pal.onSurface, medium = true),
            LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(svc.text("×", 26f, pal.onVariant).apply {
            gravity = Gravity.CENTER
            setOnClickListener { dismissTileDetails() }
        }, LinearLayout.LayoutParams(40.dp, 44.dp))
        sheet.addView(heading)

        val stateText = svc.text("", 14f, pal.onVariant).apply { setPadding(4.dp, 5.dp, 4.dp, 14.dp) }
        sheet.addView(stateText)

        val action = svc.text("", 15f, android.graphics.Color.WHITE, medium = true).apply {
            gravity = Gravity.CENTER
            background = rippleBg(0xFF347FF2.toInt(), 24.dpf, 0x33FFFFFF)
            setPadding(18.dp, 14.dp, 18.dp, 14.dp)
            isClickable = true
        }
        sheet.addView(action, LinearLayout.LayoutParams(-1, 52.dp).apply { bottomMargin = 14.dp })

        fun updateState() {
            val isOn = stateOf(spec)
            val sub = runCatching { spec.subtitle(isOn) }.getOrDefault(if (isOn) "On" else "Off")
            stateText.text = when (spec.meta.id) {
                "internet" -> "${if (isOn) "Wi-Fi is on" else "Wi-Fi is off"}  ·  $sub"
                "data" -> if (isOn) "Mobile data is on" else "Mobile data is off"
                else -> "$sub  ·  ${if (isOn) "On" else "Off"}"
            }
            action.text = when (spec.meta.id) {
                "screenshot" -> "Take screenshot"
                "screen_record" -> "Start screen recording"
                "lock" -> "Lock device"
                "power" -> "Open power menu"
                else -> if (isOn) "Turn off" else "Turn on"
            }
        }
        action.setOnClickListener {
            val allowed = runCatching { tiles.toggleForDetails(spec) }.getOrDefault(false)
            if (!allowed) {
                stateText.text = tiles.detailAccessHint(spec.meta.id)
            } else {
                stateText.text = "Updating…"
                handler.postDelayed({ updateState(); refresh() }, 450)
            }
        }

        when (spec.meta.id) {
            "internet" -> buildWifiDetails(sheet, stateText)
            "data" -> buildMobileDataDetails(sheet)
            "bluetooth" -> buildBluetoothDetails(sheet)
            else -> {
                val description = when (spec.meta.id) {
                    "dnd" -> "Silence calls and alerts while Do Not Disturb is active."
                    "flashlight" -> "Use the phone's camera flash as a torch."
                    "rotate" -> "Allow the screen to rotate automatically."
                    "battery" -> "Reduce background activity to save battery power."
                    "dark" -> "Use the device's dark appearance."
                    "airplane" -> "Turn wireless radios into airplane mode."
                    "location" -> "Control the device location switch."
                    "camera_off" -> "Block camera access across apps. Requires Shizuku on supported Android versions."
                    "mic_off" -> "Block microphone access across apps. Requires Shizuku on supported Android versions."
                    "nfc" -> "Control NFC for contactless and device connections."
                    "sound" -> "Cycle between sound, vibrate and silent modes."
                    "invert" -> "Invert display colours for accessibility."
                    "screenshot" -> "Capture the current screen after closing this panel."
                    "lock" -> "Lock the device screen."
                    "power" -> "Show the Android power menu."
                    else -> "Control this setting from the HyperCC panel."
                }
                sheet.addView(svc.text(description, 14f, pal.onVariant).apply {
                    setPadding(4.dp, 4.dp, 4.dp, 18.dp)
                })
            }
        }

        updateState()
        overlay.addView(sheet, android.widget.FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
            leftMargin = 8.dp; rightMargin = 8.dp; topMargin = 64.dp
        })
        view.addView(overlay, android.widget.FrameLayout.LayoutParams(-1, -1))
        detailOverlay = overlay
    }

    private fun dismissTileDetails() {
        detailOverlay?.let { view.removeView(it) }
        detailOverlay = null
    }

    private fun detailRow(title: String, subtitle: String, iconRes: Int = R.drawable.ic_wifi): View {
        val row = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(14.dp, 12.dp, 14.dp, 12.dp)
            background = rounded(if (pal.dark) 0xFF2B2C30.toInt() else 0xFFE4E6EA.toInt(), 18.dpf)
        }
        row.addView(ImageView(svc).apply { setImageDrawable(svc.tinted(iconRes, pal.onSurface)) },
            LinearLayout.LayoutParams(24.dp, 24.dp))
        row.addView(LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12.dp, 0, 0, 0)
            addView(svc.text(title, 14f, pal.onSurface, medium = true))
            addView(svc.text(subtitle, 12f, pal.onVariant).apply { setPadding(0, 3.dp, 0, 0) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        return row
    }

    private fun buildWifiDetails(sheet: LinearLayout, stateText: TextView) {
        val wifi = svc.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
        val ssid = runCatching { wifi.connectionInfo?.ssid?.removePrefix("\"")?.removeSuffix("\"") }
            .getOrNull()?.takeIf { it.isNotBlank() && it != "<unknown ssid>" } ?: "Connected network unavailable"
        sheet.addView(svc.text("CURRENT NETWORK", 11f, pal.onVariant, medium = true).apply {
            setPadding(4.dp, 7.dp, 4.dp, 7.dp)
        })
        sheet.addView(detailRow(ssid, if (wifi.isWifiEnabled) "Connected / Wi-Fi enabled" else "Wi-Fi disabled"))
        sheet.addView(svc.text("AVAILABLE NETWORKS", 11f, pal.onVariant, medium = true).apply {
            setPadding(4.dp, 18.dp, 4.dp, 7.dp)
        })
        val results = runCatching { wifi.scanResults.orEmpty().filter { it.SSID.isNotBlank() }.distinctBy { it.SSID }.sortedByDescending { it.level }.take(5) }
            .getOrDefault(emptyList())
        if (results.isEmpty()) {
            sheet.addView(svc.text(
                "Nearby networks will appear here when Android allows Wi-Fi scanning. On Android 13+, grant Nearby Wi-Fi and Location permissions to HyperCC.",
                13f, pal.onVariant
            ).apply { setPadding(4.dp, 4.dp, 4.dp, 12.dp) })
        } else {
            results.forEach { result ->
                val level = android.net.wifi.WifiManager.calculateSignalLevel(result.level, 5)
                sheet.addView(detailRow(result.SSID, "Signal ${level + 1}/5  ·  ${result.frequency} MHz"),
                    LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 4.dp })
            }
        }
        val allowScan = svc.text("Allow nearby Wi-Fi access", 13f, 0xFF347FF2.toInt(), medium = true).apply {
            setPadding(4.dp, 12.dp, 4.dp, 5.dp)
            isClickable = true
            setOnClickListener {
                val intent = android.content.Intent(svc, MainActivity::class.java).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(MainActivity.EXTRA_REQUEST_WIFI_PERMISSIONS, true)
                }
                runCatching { svc.startActivity(intent) }
            }
        }
        sheet.addView(allowScan)
        val refresh = svc.text("Refresh networks", 13f, 0xFF347FF2.toInt(), medium = true).apply {
            setPadding(4.dp, 5.dp, 4.dp, 8.dp)
            isClickable = true
            setOnClickListener {
                val started = runCatching { wifi.startScan() }.getOrDefault(false)
                stateText.text = if (started) "Scanning for nearby networks…" else
                    "Scan unavailable. Check Wi-Fi, Location and Nearby Wi-Fi permission."
                handler.postDelayed({ showTileDetails(tiles.allSpecs().first { it.meta.id == "internet" }) }, 1600)
            }
        }
        sheet.addView(refresh)
    }

    private fun buildMobileDataDetails(sheet: LinearLayout) {
        val cm = svc.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val caps = runCatching { cm.getNetworkCapabilities(cm.activeNetwork) }.getOrNull()
        val carrierState = if (caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) == true)
            "Mobile network is the active connection" else "Mobile network is not active (Wi-Fi or Off)"
        sheet.addView(detailRow("Mobile network", carrierState, R.drawable.ic_data))
        sheet.addView(svc.text(
            "Android 11 blocks non-root apps from switching Mobile data directly. Tap below to open the SIM / Mobile data switch directly.",
            13f, pal.onVariant
        ).apply { setPadding(4.dp, 12.dp, 4.dp, 8.dp) })
        sheet.addView(svc.text("Open Mobile Network switch", 13f, 0xFF347FF2.toInt(), medium = true).apply {
            setPadding(4.dp, 6.dp, 4.dp, 8.dp)
            isClickable = true
            setOnClickListener { tiles.openMobileDataSettings() }
        })
    }

    private fun buildBluetoothDetails(sheet: LinearLayout) {
        val adapter = runCatching { (svc.getSystemService(Context.BLUETOOTH_SERVICE) as android.bluetooth.BluetoothManager).adapter }.getOrNull()
        val state = when (adapter?.state) {
            android.bluetooth.BluetoothAdapter.STATE_ON -> "Bluetooth is on"
            android.bluetooth.BluetoothAdapter.STATE_TURNING_ON -> "Turning on"
            android.bluetooth.BluetoothAdapter.STATE_TURNING_OFF -> "Turning off"
            else -> "Bluetooth is off"
        }
        sheet.addView(detailRow("Bluetooth status", state, R.drawable.ic_bluetooth))
        sheet.addView(svc.text(
            "Pairing and radio control are shown in this HyperCC sheet. Direct radio switching on recent Android versions requires Shizuku.",
            13f, pal.onVariant
        ).apply { setPadding(4.dp, 12.dp, 4.dp, 4.dp) })
    }

    private fun stateOf(spec: TileSpec) = runCatching { spec.isOn() }.getOrDefault(false)

    private fun largeTile(spec: TileSpec): View {
        val hyperOs = prefs.panelStyle == 1
        val h = sTile(if (hyperOs) 76 else 68).dp
        val cornerR = dpToPx(22f * tileScale)
        val box = LinearLayout(svc).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(sTile(if (hyperOs) 16 else 18).dp, 0, sTile(12).dp, 0)
            clipChildren = false
        }
        val icon = ImageView(svc)
        val label = svc.text(spec.meta.label, spTile(if (hyperOs) 15f else 14f), pal.onSurface, medium = true).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }
        val sub = svc.text("", spTile(12f), pal.onVariant).apply { maxLines = 1 }
        val texts = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(sTile(12).dp, 0, 0, 0)
            addView(label)
            addView(sub, LinearLayout.LayoutParams(-2, -2).apply { topMargin = sTile(3).dp })
        }
        box.addView(icon, LinearLayout.LayoutParams(sTile(26).dp, sTile(26).dp))
        box.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        wire(box, spec, icon)

        var last: Boolean? = null
        var lastSub = ""
        updaters += {
            val on = stateOf(spec)
            val st = runCatching { spec.subtitle(on) }.getOrDefault("")
            if (on != last || st != lastSub) {
                last = on
                lastSub = st
                box.background = if (hyperOs) {
                    val fill = if (on) pal.primary else frostedCardColor(pal.container)
                    rippleBg(fill, cornerR, withAlpha(if (on) pal.onPrimary else pal.onSurface, .13f))
                } else tileBackground(pal, prefs.tileShape, on, h)
                icon.setImageDrawable(svc.tinted(spec.meta.icon, if (on) pal.onPrimary else pal.onSurface))
                label.setTextColor(if (on) pal.onPrimary else pal.onSurface)
                sub.setTextColor(if (on) withAlpha(pal.onPrimary, .8f) else pal.onVariant)
                sub.text = spec.subtitle(on)
            }
        }
        return box
    }

    private fun smallTile(spec: TileSpec): View {
        val size = sTile(60).dp
        val pad = sTile(18).dp
        val col = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
        }
        val circle = ImageView(svc).apply { setPadding(pad, pad, pad, pad) }
        val name = svc.text(spec.meta.label, spTile(11f), pal.onVariant).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
        }
        col.addView(circle, LinearLayout.LayoutParams(size, size))
        col.addView(name, LinearLayout.LayoutParams(-2, -2).apply { topMargin = sTile(6).dp })
        wire(circle, spec, circle)

        var last: Boolean? = null
        updaters += {
            val on = stateOf(spec)
            if (on != last) {
                last = on
                circle.background = tileBackground(pal, prefs.tileShape, on, size, circleOnly = true)
                circle.setImageDrawable(svc.tinted(spec.meta.icon, if (on) pal.onPrimary else pal.onSurface))
            }
        }
        return col
    }
}
