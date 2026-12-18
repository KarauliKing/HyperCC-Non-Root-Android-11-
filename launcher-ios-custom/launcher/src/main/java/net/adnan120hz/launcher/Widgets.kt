package net.adnan120hz.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.MediaStore
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Six authentic iOS-style 2x2 Home Screen widgets rendered cleanly above app rows. */
@Composable
fun HomeWidgetRow(
    widgets: List<HomeWidgetType>,
    glassEnabled: Boolean,
    clockUse24Hour: Boolean,
    widgetPhotoVersion: Int,
    onPickWidgetPhoto: () -> Unit,
    onOpenControlCenter: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        widgets.take(2).forEach { type ->
            HomeWidgetCard(
                type = type,
                glassEnabled = glassEnabled,
                clockUse24Hour = clockUse24Hour,
                widgetPhotoVersion = widgetPhotoVersion,
                onPickWidgetPhoto = onPickWidgetPhoto,
                onOpenControlCenter = onOpenControlCenter,
                modifier = Modifier
                    .weight(1f)
                    .height(148.dp)
            )
        }
        if (widgets.size == 1) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun HomeWidgetCard(
    type: HomeWidgetType,
    glassEnabled: Boolean,
    clockUse24Hour: Boolean,
    widgetPhotoVersion: Int,
    onPickWidgetPhoto: () -> Unit,
    onOpenControlCenter: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(24.dp)
    val baseBg = if (glassEnabled) Color(0xFF1C1C1E).copy(alpha = 0.62f) else Color(0xFF1C1C1E).copy(alpha = 0.90f)
    val borderCol = if (glassEnabled) Color.White.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.14f)

    Box(
        modifier = modifier
            .clip(shape)
            .background(baseBg)
            .border(1.dp, borderCol, shape)
    ) {
        when (type) {
            HomeWidgetType.CLOCK -> ClockIosWidget(clockUse24Hour)
            HomeWidgetType.CALENDAR -> CalendarIosWidget()
            HomeWidgetType.BATTERY -> BatteryIosWidget()
            HomeWidgetType.MUSIC -> MusicIosWidget()
            HomeWidgetType.PHOTOS -> PhotosIosWidget(widgetPhotoVersion, onPickWidgetPhoto)
            HomeWidgetType.STATUS -> DeviceStatusIosWidget(onOpenControlCenter)
        }
    }
}

@Composable
private fun ClockIosWidget(clockUse24Hour: Boolean) {
    val context = LocalContext.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val cal = remember(nowMs) { Calendar.getInstance().apply { timeInMillis = nowMs } }
    val hr = cal.get(Calendar.HOUR)
    val min = cal.get(Calendar.MINUTE)
    val sec = cal.get(Calendar.SECOND)
    val timeStr = remember(nowMs / 1000L, clockUse24Hour) {
        SimpleDateFormat(if (clockUse24Hour) "HH:mm" else "h:mm", Locale.getDefault()).format(Date(nowMs))
    }
    val amPmStr = remember(nowMs / 1000L, clockUse24Hour) {
        if (clockUse24Hour) "24H"
        else SimpleDateFormat("a", Locale.getDefault()).format(Date(nowMs)).uppercase()
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .clickable {
                runCatching {
                    context.startActivity(
                        Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(Color(0xFF111113))
                .border(1.5.dp, Color.White.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f
                for (i in 0 until 12) {
                    val a = (i * 30.0) * PI / 180.0
                    val inner = r * 0.80f
                    drawLine(
                        color = Color.White.copy(alpha = if (i % 3 == 0) 0.9f else 0.4f),
                        start = Offset(c.x + inner * sin(a).toFloat(), c.y - inner * cos(a).toFloat()),
                        end = Offset(c.x + r * sin(a).toFloat(), c.y - r * cos(a).toFloat()),
                        strokeWidth = if (i % 3 == 0) 2.2f else 1.3f,
                        cap = StrokeCap.Round
                    )
                }
                val hAng = ((hr + min / 60f) * 30f) * PI / 180.0
                val mAng = ((min + sec / 60f) * 6f) * PI / 180.0
                val sAng = (sec * 6f) * PI / 180.0
                drawLine(
                    color = Color.White,
                    start = c,
                    end = Offset(c.x + (r * 0.48f) * sin(hAng).toFloat(), c.y - (r * 0.48f) * cos(hAng).toFloat()),
                    strokeWidth = 4.5f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color.White,
                    start = c,
                    end = Offset(c.x + (r * 0.72f) * sin(mAng).toFloat(), c.y - (r * 0.72f) * cos(mAng).toFloat()),
                    strokeWidth = 3.2f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = Color(0xFFFF9F0A),
                    start = c,
                    end = Offset(c.x + (r * 0.80f) * sin(sAng).toFloat(), c.y - (r * 0.80f) * cos(sAng).toFloat()),
                    strokeWidth = 1.8f,
                    cap = StrokeCap.Round
                )
                drawCircle(color = Color(0xFFFF9F0A), radius = 4f, center = c)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = timeStr,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
            Text(
                text = amPmStr,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.72f)
            )
        }
    }
}

@Composable
private fun CalendarIosWidget() {
    val context = LocalContext.current
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(60_000L)
        }
    }
    val date = remember(nowMs) { Date(nowMs) }
    val dayName = remember(nowMs) { SimpleDateFormat("EEEE", Locale.getDefault()).format(date).uppercase() }
    val dayNum = remember(nowMs) { SimpleDateFormat("d", Locale.getDefault()).format(date) }
    val monthName = remember(nowMs) { SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(date) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White.copy(alpha = 0.94f))
            .clickable {
                runCatching {
                    context.startActivity(
                        Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = dayName,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFFF3B30),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = dayNum,
            fontSize = 44.sp,
            fontWeight = FontWeight.Light,
            color = Color(0xFF1C1C1E),
            lineHeight = 46.sp
        )
        Text(
            text = monthName,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF6E6E73),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BatteryIosWidget() {
    val context = LocalContext.current
    var pct by remember { mutableIntStateOf(readBatteryLevel(context)) }
    var charging by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val recv = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val lv = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val sc = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (lv >= 0 && sc > 0) pct = (lv * 100 / sc).coerceIn(0, 100)
                val st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
            }
        }
        val sticky = context.registerReceiver(recv, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        sticky?.let {
            val lv = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val sc = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (lv >= 0 && sc > 0) pct = (lv * 100 / sc).coerceIn(0, 100)
            val st = it.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        }
        onDispose { runCatching { context.unregisterReceiver(recv) } }
    }

    val ringColor = when {
        charging -> Color(0xFF30D158)
        pct <= 20 -> Color(0xFFFF453A)
        else -> Color(0xFF34C759)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clickable {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(60.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = Stroke(width = 14f, cap = StrokeCap.Round)
                    drawArc(
                        color = Color.White.copy(alpha = 0.16f),
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = stroke
                    )
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = 360f * (pct / 100f),
                        useCenter = false,
                        style = stroke
                    )
                }
                Text(
                    text = if (charging) "⚡" else "📱",
                    fontSize = 18.sp
                )
            }
            Text(
                text = "$pct%",
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
        Column {
            Text(
                text = android.os.Build.MODEL ?: "Phone",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (charging) "Charging" else "Battery level",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.70f)
            )
        }
    }
}

@Composable
private fun MusicIosWidget() {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500L)
            tick++
        }
    }
    val ctrl = remember(tick) { activeMediaController(context) }
    val meta = remember(ctrl, tick) { ctrl?.metadata }
    val state = remember(ctrl, tick) { ctrl?.playbackState?.state }
    val playing = state == PlaybackState.STATE_PLAYING
    val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
        ?: if (notificationListenerGranted(context)) "Not Playing" else "Allow Notif Access"
    val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "Music"
    val art = remember(meta) {
        meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFFFA2D48).copy(alpha = 0.85f), Color(0xFF7B2CBF).copy(alpha = 0.85f))
                )
            )
            .clickable {
                ctrl?.sessionActivity?.let { runCatching { it.send() } }
            }
            .padding(12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (art != null) {
                        Image(
                            bitmap = art.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text("♫", fontSize = 20.sp, color = Color.White)
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = artist,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "⏮",
                    fontSize = 18.sp,
                    color = Color.White,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { ctrl?.transportControls?.skipToPrevious(); tick++ }
                        .padding(6.dp)
                )
                Text(
                    text = if (playing) "⏸" else "▶",
                    fontSize = 20.sp,
                    color = Color.White,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            if (playing) ctrl?.transportControls?.pause()
                            else ctrl?.transportControls?.play()
                            tick++
                        }
                        .padding(6.dp)
                )
                Text(
                    text = "⏭",
                    fontSize = 18.sp,
                    color = Color.White,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { ctrl?.transportControls?.skipToNext(); tick++ }
                        .padding(6.dp)
                )
            }
        }
    }
}

@Composable
private fun PhotosIosWidget(
    widgetPhotoVersion: Int,
    onPickWidgetPhoto: () -> Unit
) {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(initialValue = null, widgetPhotoVersion) {
        value = withContext(Dispatchers.IO) { CustomWidgetPhotoStore.loadBitmap(context) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable {
                if (bmp == null) {
                    onPickWidgetPhoto()
                } else {
                    val opened = runCatching {
                        context.startActivity(
                            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        true
                    }.getOrDefault(false)
                    if (!opened) onPickWidgetPhoto()
                }
            }
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp!!.asImageBitmap(),
                contentDescription = "Photos Widget",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Photos",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF4FACFE), Color(0xFF00F2FE)))
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("🖼", fontSize = 28.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Tap to Pick Photo",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun DeviceStatusIosWidget(onOpenControlCenter: () -> Unit) {
    val context = LocalContext.current
    val netLabel = remember { readNetworkSummary(context) }
    val storageFree = remember { readFreeStorageGb() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .clickable { onOpenControlCenter() }
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0A84FF)),
                contentAlignment = Alignment.Center
            ) {
                Text("⚡", fontSize = 14.sp, color = Color.White)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Quick Status",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
        }
        Column {
            Text(
                text = netLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "$storageFree GB Free",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.72f)
            )
        }
        Text(
            text = "Open Control Center ›",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF64D2FF)
        )
    }
}

private fun readBatteryLevel(context: Context): Int = runCatching {
    val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
}.getOrDefault(0)

private fun readNetworkSummary(context: Context): String = runCatching {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val caps = cm.getNetworkCapabilities(cm.activeNetwork)
    when {
        caps == null -> "Offline"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
            @Suppress("DEPRECATION")
            val ssid = (context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                .connectionInfo?.ssid?.removePrefix("\"")?.removeSuffix("\"")
            if (!ssid.isNullOrBlank() && ssid != "<unknown ssid>") ssid else "Wi-Fi Connected"
        }
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
        else -> "Connected"
    }
}.getOrDefault("Connected")

private fun readFreeStorageGb(): String = runCatching {
    val sf = StatFs(Environment.getDataDirectory().path)
    val freeGb = sf.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
    String.format(Locale.US, "%.1f", freeGb)
}.getOrDefault("--")
