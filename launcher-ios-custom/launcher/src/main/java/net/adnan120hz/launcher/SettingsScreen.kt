package net.adnan120hz.launcher

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SettingsScreen(
    apps: List<AppEntry>,
    iconStyle: IconStyle,
    rawIconStyle: IconStyle,
    glassEnabled: Boolean,
    perfTier: PerfTier,
    dockPackages: List<String>,
    ccStyle: CcStyle,
    hideSettingsInLibrary: Boolean,
    iconConfig: IconConfig,
    iconShape: IconShapeType,
    themeMode: ThemeMode,
    dockBlurDp: Float,
    dockBlurMax: Float,
    dockTintAlpha: Float,
    dockTintDark: Float,
    dynamicIslandUnlocked: Boolean,
    onIconStyleChange: (IconStyle) -> Unit,
    onIconShapeChange: (IconShapeType) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    iconVariant: IconVariant = IconVariant.LIGHT,
    iconTintArgb: Int = 0xFF0A84FF.toInt(),
    onIconVariantChange: (IconVariant) -> Unit = {},
    onIconTintChange: (Int) -> Unit = {},
    onDockBlurChange: (Float) -> Unit,
    onDockTintAlphaChange: (Float) -> Unit,
    onDockTintDarkChange: (Float) -> Unit,
    onResetDockGlass: () -> Unit,
    onGlassChange: (Boolean) -> Unit,
    onTierChange: (PerfTier) -> Unit,
    onDockChange: (List<String>) -> Unit,
    onResetDock: () -> Unit,
    onCcStyleChange: (CcStyle) -> Unit,
    onHideSettingsChange: (Boolean) -> Unit,
    onDynamicIslandUnlock: () -> Unit,
    animStyle: AnimStyle,
    onAnimStyleChange: (AnimStyle) -> Unit,
    updateVersion: String?,
    updateReleaseUrl: String,
    appVersion: String,
    updateChecksEnabled: Boolean,
    lastUpdateCheckMs: Long,
    onUpdateChecksChange: (Boolean) -> Unit,
    onCheckUpdatesNow: () -> Unit,
    lockEnabled: Boolean,
    lockPrefs: LockPrefs,
    lockGlassStyleIs26: Boolean,
    onLockEnabledChange: (Boolean) -> Unit,
    onLockPrefsChange: (LockPrefs) -> Unit,
    onLockNow: () -> Unit,
    islandScale: Float,
    islandWidthFactor: Float,
    islandOffsetXDp: Float,
    islandOffsetYDp: Float,
    onIslandGeometryChange: (Float, Float, Float, Float) -> Unit,
    onResetIslandGeometry: () -> Unit,
    onOpenControlCenter: () -> Unit,
    wallpaperMode: WallpaperMode = WallpaperMode.SYSTEM,
    onWallpaperModeChange: (WallpaperMode) -> Unit = {},
    onPickCustomWallpaper: () -> Unit = {},
    enabledWidgets: List<HomeWidgetType> = emptyList(),
    onEnabledWidgetsChange: (List<HomeWidgetType>) -> Unit = {},
    clockUse24Hour: Boolean = false,
    onClockUse24HourChange: (Boolean) -> Unit = {},
    onPickWidgetPhoto: () -> Unit = {},
    onAddNewHomePage: () -> Unit = {},
    onResetHomeLayout: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var pickerSlot by remember { mutableStateOf<Int?>(null) }
    var permTick by remember { mutableIntStateOf(0) }
    val overlayGranted = remember(permTick) {
        Settings.canDrawOverlays(context)
    }
    val islandRunning = remember(permTick) { IslandState.running }

    // 0.7.0 app-UI surface rule: Liquid Glass ON -> frosted glass plates
    // over the wallpaper gradient; OFF -> flat solid iOS 18 settings.
    Box(modifier = Modifier.fillMaxSize()) {
        if (glassEnabled) {
            WallpaperBackground(Modifier.fillMaxSize(), allowTransparentSystem = false)
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xFFF2F2F7).copy(alpha = 0.78f))
            )
        }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (glassEnabled) Modifier
                else Modifier.background(Color(0xFFF2F2F7))
            )
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "‹ Back",
                fontSize = 16.sp,
                color = Color(0xFF007AFF),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        if (pickerSlot != null) pickerSlot = null else onBack()
                    }
                    .padding(6.dp)
            )
            Spacer(modifier = Modifier.padding(horizontal = 6.dp))
            Text(
                text = if (pickerSlot != null) "Choose Dock App"
                else "Launcher Settings",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Black
            )
            if (updateVersion != null) {
                Spacer(modifier = Modifier.size(8.dp))
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFFF3B30))
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))

        // 0.8.0: the Dynamic Island gets its own page now (it was buried in
        // this card before); the main list only carries the doorway row.
        var showIslandPage by remember { mutableStateOf(false) }

        val slot = pickerSlot
        if (showIslandPage) {
            DynamicIslandScreen(
                unlocked = dynamicIslandUnlocked,
                onUnlock = onDynamicIslandUnlock,
                islandEnabled = remember(permTick) {
                    LauncherStore(context).islandEnabled
                },
                onIslandEnabledChange = { enabled ->
                    val s = LauncherStore(context)
                    s.islandEnabled = enabled
                    if (enabled) {
                        IslandService.start(context)
                    } else {
                        IslandService.stop(context)
                    }
                    permTick++
                },
                islandScale = islandScale,
                islandWidthFactor = islandWidthFactor,
                islandOffsetXDp = islandOffsetXDp,
                islandOffsetYDp = islandOffsetYDp,
                onIslandGeometryChange = onIslandGeometryChange,
                onResetIslandGeometry = onResetIslandGeometry,
                glassEnabled = glassEnabled,
                onBack = { showIslandPage = false }
            )
        } else if (slot != null) {
            Text(
                text = "Tap an app to fill Slot ${slot + 1}:",
                fontSize = 13.sp,
                color = Color(0xFF6E6E73)
            )
            Spacer(modifier = Modifier.height(8.dp))
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(apps) { app ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val updated = dockPackages.toMutableList()
                                while (updated.size < 4) updated.add("")
                                updated[slot] = app.packageName
                                onDockChange(updated.filter { it.isNotBlank() })
                                pickerSlot = null
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconImage(
                            app = app,
                            sizeDp = 40.dp,
                            cfg = iconConfig
                        )
                        Spacer(modifier = Modifier.padding(horizontal = 6.dp))
                        Text(text = app.label, fontSize = 15.sp, color = Color.Black)
                    }
                }
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                if (updateVersion != null) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF007AFF))
                                .clickable {
                                    context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(updateReleaseUrl)
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White)
                            )
                            Spacer(modifier = Modifier.size(10.dp))
                            Text(
                                text = "Version $updateVersion available — " +
                                    "tap to update",
                                fontSize = 14.sp,
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            Text(text = "›", fontSize = 18.sp, color = Color.White)
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
                item {
                    SettingsCard(glassEnabled) {
                        SectionTitle("Home Wallpaper")
                        WallpaperMode.entries.forEach { mode ->
                            RadioRow(
                                label = mode.label,
                                selected = wallpaperMode == mode,
                                onClick = { onWallpaperModeChange(mode) }
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onPickCustomWallpaper,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Choose Photo", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    onWallpaperModeChange(WallpaperMode.SYSTEM)
                                    runCatching {
                                        context.startActivity(
                                            Intent.createChooser(
                                                Intent(Intent.ACTION_SET_WALLPAPER),
                                                "Set Wallpaper"
                                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("System", maxLines = 1)
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Uses your phone's System Wallpaper (Gallery / Photos / Live Wallpaper) by default, or pick a custom photo above.",
                            fontSize = 12.sp,
                            color = Color(0xFF6E6E73)
                        )
                    }
                    Spacer(modifier = Modifier.height(20.dp))

                    SettingsCard(glassEnabled) {
                        SectionTitle("iOS Widgets (Home Screen)")
                        val orderedAll = enabledWidgets + HomeWidgetType.entries.filter { it !in enabledWidgets }
                        orderedAll.forEach { w ->
                            val isOn = w in enabledWidgets
                            val activeIdx = enabledWidgets.indexOf(w)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = w.label,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.Black
                                    )
                                    Text(
                                        text = w.subtitle,
                                        fontSize = 11.5.sp,
                                        color = Color(0xFF6E6E73)
                                    )
                                }
                                if (isOn) {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFFE5E5EA).copy(alpha = 0.7f))
                                            .clickable(enabled = activeIdx > 0) {
                                                val list = enabledWidgets.toMutableList()
                                                list[activeIdx] = list[activeIdx - 1].also {
                                                    list[activeIdx - 1] = list[activeIdx]
                                                }
                                                onEnabledWidgetsChange(list)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "▲",
                                            fontSize = 12.sp,
                                            color = if (activeIdx > 0) Color(0xFF007AFF) else Color(0xFFA0A0A5)
                                        )
                                    }
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFFE5E5EA).copy(alpha = 0.7f))
                                            .clickable(enabled = activeIdx < enabledWidgets.lastIndex) {
                                                val list = enabledWidgets.toMutableList()
                                                list[activeIdx] = list[activeIdx + 1].also {
                                                    list[activeIdx + 1] = list[activeIdx]
                                                }
                                                onEnabledWidgetsChange(list)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "▼",
                                            fontSize = 12.sp,
                                            color = if (activeIdx < enabledWidgets.lastIndex) Color(0xFF007AFF) else Color(0xFFA0A0A5)
                                        )
                                    }
                                    Spacer(modifier = Modifier.size(8.dp))
                                }
                                Switch(
                                    checked = isOn,
                                    onCheckedChange = { checked ->
                                        val next = if (checked) {
                                            if (w in enabledWidgets) enabledWidgets else enabledWidgets + w
                                        } else {
                                            enabledWidgets.filterNot { it == w }
                                        }
                                        onEnabledWidgetsChange(next)
                                    }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        SectionTitle("Clock Widget Time Format")
                        RadioRow(
                            label = "12-Hour (AM / PM)",
                            selected = !clockUse24Hour,
                            onClick = { onClockUse24HourChange(false) }
                        )
                        RadioRow(
                            label = "24-Hour (HH:mm)",
                            selected = clockUse24Hour,
                            onClick = { onClockUse24HourChange(true) }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onPickWidgetPhoto,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Choose Photo for Photos Widget")
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "2 widgets fit side-by-side at the top of your Home page cleanly above app icons.",
                            fontSize = 12.sp,
                            color = Color(0xFF6E6E73)
                        )
                    }
                    Spacer(modifier = Modifier.height(20.dp))

                    SettingsCard(glassEnabled) {
                    SectionTitle("Icon Style")
                    IconStyle.entries.forEach { style ->
                        RadioRow(
                            label = style.label,
                            selected = rawIconStyle == style,
                            onClick = { onIconStyleChange(style) }
                        )
                    }
                    Text(
                        text = "Custom hand-drawn iOS 18 / iOS 26 icon pack for common apps (Phone, Camera, Gallery, Clock, etc.). Other apps keep their own icon framed inside an iOS shape mask.",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    if (!glassEnabled) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Style note: Liquid Glass is OFF, so icons display in solid iOS 18 style. Enable Liquid Glass below to unlock iOS 26 glass style.",
                            fontSize = 12.sp,
                            color = Color(0xFF6E6E73)
                        )
                    }
                    }
                    Spacer(modifier = Modifier.height(20.dp))

                    SettingsCard(glassEnabled) {
                    SectionTitle("Icon Shape")
                    IconShapeType.entries.forEach { shapeType ->
                        RadioRow(
                            label = shapeType.label,
                            selected = iconShape == shapeType,
                            onClick = { onIconShapeChange(shapeType) }
                        )
                    }
                    Text(
                        text = "Applies to all icons: pack artwork, framed app icons, and custom gallery icons.",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    Spacer(modifier = Modifier.height(20.dp))

                    }
                    SettingsCard(glassEnabled) {
                    SectionTitle("Icon Appearance (iOS 26)")
                    IconVariant.entries.forEach { variant ->
                        RadioRow(
                            label = variant.label,
                            selected = iconVariant == variant,
                            onClick = { onIconVariantChange(variant) }
                        )
                    }
                    if (iconVariant == IconVariant.TINTED) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Tint color:",
                            fontSize = 13.sp,
                            color = Color.Black
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row {
                            ICON_TINT_SWATCHES.forEach { argb ->
                                Box(
                                    modifier = Modifier
                                        .padding(end = 8.dp)
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(argb))
                                        .border(
                                            if (iconTintArgb == argb) 2.5.dp
                                            else 1.dp,
                                            if (iconTintArgb == argb)
                                                Color(0xFF0A84FF)
                                            else Color.White.copy(alpha = 0.5f),
                                            RoundedCornerShape(50)
                                        )
                                        .clickable { onIconTintChange(argb) }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Text(
                        text = "Four iOS 26 icon styles just like iPhone: Light (full color), Dark (dark pack), Clear (monochrome glass), and Tinted (single custom tint). \"Follow System\" below automatically switches Light/Dark variants.",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    ThemeMode.entries.forEach { mode ->
                        RadioRow(
                            label = mode.label,
                            selected = themeMode == mode,
                            onClick = { onThemeModeChange(mode) }
                        )
                    }
                    Text(
                        text = "\"Follow System\" tracks your Android dark/light theme using iOS 26 dark palette icons.",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    Spacer(modifier = Modifier.height(20.dp))

                    }
                    SettingsCard(glassEnabled) {
                    SectionTitle("Liquid Glass")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Glass blur effect on dock & panels",
                            fontSize = 15.sp,
                            color = Color.Black,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = glassEnabled,
                            onCheckedChange = { onGlassChange(it) }
                        )
                    }
                    Text(
                        text = "Off = solid iOS 18 look (uses slightly less battery).",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    Spacer(modifier = Modifier.height(20.dp))

                    }
                    SettingsCard(glassEnabled) {
                    SectionTitle("App Animation Style")
                    AnimStyle.entries.forEach { style ->
                        RadioRow(
                            label = style.label,
                            selected = animStyle == style,
                            onClick = { onAnimStyleChange(style) }
                        )
                    }
                    Text(
                        text = "iOS 18 = classic icon zoom. iOS 26 (Fluid) = spring-physics launch, icon bounce feedback, and progressive home backdrop blur (GPU blur on Android 12+; smooth fade on Android 10–11).",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    Spacer(modifier = Modifier.height(20.dp))

                    }
                    SettingsCard(glassEnabled) {
                    SectionTitle("Dock Glass")
                    Text(
                        text = "Live preview — adjust sliders to update the dock immediately:",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    DockGlassPreview(
                        glassEnabled = glassEnabled,
                        perfTier = perfTier,
                        iconStyle = iconStyle,
                        iconDark = iconConfig.dark,
                        iconShape = iconShape,
                        blurDp = dockBlurDp,
                        tintAlpha = dockTintAlpha,
                        tintDark = dockTintDark,
                        iconVariant = iconVariant,
                        iconTintArgb = iconTintArgb
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    SliderRow(
                        label = "Dock glass blur",
                        valueText = "${dockBlurDp.toInt()}dp (tier max ${dockBlurMax.toInt()}dp)",
                        value = dockBlurDp,
                        valueRange = 0f..dockBlurMax,
                        enabled = glassEnabled,
                        onValueChange = { onDockBlurChange(it) }
                    )
                    SliderRow(
                        label = "Glass white tint",
                        valueText = "${(dockTintAlpha * 100).toInt()}%",
                        value = dockTintAlpha,
                        valueRange = 0f..0.6f,
                        enabled = glassEnabled,
                        onValueChange = { onDockTintAlphaChange(it) }
                    )
                    SliderRow(
                        label = "Dock tint darkness",
                        valueText = "${(dockTintDark * 100).toInt()}%",
                        value = dockTintDark,
                        valueRange = 0f..1f,
                        enabled = glassEnabled,
                        onValueChange = { onDockTintDarkChange(it) }
                    )
                    Text(
                        text = "Useful after changing wallpaper: tune dock blur and tint live within your Performance tier limit.",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = { onResetDockGlass() }) {
                        Text("Reset dock glass to tier default")
                    }
                    Spacer(modifier = Modifier.height(20.dp))

                    }
                    SettingsCard(glassEnabled) {
                    SectionTitle("Performance")
                    PerfTier.entries.forEach { tier ->
                        RadioRow(
                            label = "${tier.label} — blur radius ${tier.blurRadiusDp.toInt()}dp",
                            selected = perfTier == tier,
                            onClick = { onTierChange(tier) }
                        )
                    }
                    Text(
                        text = "Entry reduces blur radius & disables drop shadows for smooth frames on entry-level devices.",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    Spacer(modifier = Modifier.height(20.dp))

                    }
                    SettingsCard(glassEnabled) {
                    SectionTitle("Dock Apps")
                    }
                }
                items(4) { slotIndex ->
                    SettingsCard(glassEnabled) {
                    val pkg = dockPackages.getOrNull(slotIndex)
                    val entry = remember(pkg, apps) {
                        pkg?.let {
                            apps.firstOrNull { a -> a.packageName == it }
                                ?: loadAppEntry(context, it)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { pickerSlot = slotIndex }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (entry != null) {
                            AppIconImage(
                                app = entry,
                                sizeDp = 40.dp,
                                cfg = iconConfig
                            )
                            Spacer(modifier = Modifier.padding(horizontal = 6.dp))
                            Text(
                                text = "Slot ${slotIndex + 1}: ${entry.label}",
                                fontSize = 15.sp,
                                color = Color.Black,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Text(
                                text = "Slot ${slotIndex + 1}: (empty — tap to choose)",
                                fontSize = 15.sp,
                                color = Color(0xFF6E6E73),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(text = "›", fontSize = 18.sp, color = Color(0xFF6E6E73))
                    }
                    }
                }
                item {
                    Spacer(modifier = Modifier.height(20.dp))

                    SettingsCard(glassEnabled) {
                    SectionTitle("Control Center")
                    Text(
                        text = "Built-in launcher Control Center is disabled. HyperCC handles your Control Center and Notification shade cleanly.",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = { onOpenControlCenter() }) {
                        Text("Open HyperCC")
                    }
                    }
                    Spacer(modifier = Modifier.height(20.dp))

                    SettingsCard(glassEnabled) {
                    SectionTitle("App Library")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Hide system Settings from App Library",
                            fontSize = 15.sp,
                            color = Color.Black,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = hideSettingsInLibrary,
                            onCheckedChange = { onHideSettingsChange(it) }
                        )
                    }
                    Text(
                        text = "Only hides your phone's built-in Settings icon from App Library list. Your Settings app remains untouched.",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    }
                }
                item {
                    Spacer(modifier = Modifier.height(20.dp))

                    SettingsCard(glassEnabled) {
                    SectionTitle("Dynamic Island")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showIslandPage = true }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Dynamic Island",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.Black
                            )
                            Text(
                                text = when {
                                    !dynamicIslandUnlocked ->
                                        "Locked — special feature, tap to open"
                                    !islandRunning ->
                                        "Off — tap to open Island settings"
                                    else -> "Active — tap to adjust & test"
                                },
                                fontSize = 12.sp,
                                color = Color(0xFF6E6E73)
                            )
                        }
                        Text(
                            text = "›",
                            fontSize = 22.sp,
                            color = Color(0xFF6E6E73)
                        )
                    }
                    }
                }
                item {
                    Spacer(modifier = Modifier.height(20.dp))

                    SettingsCard(glassEnabled) {
                    SectionTitle("App Updates")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Check for updates automatically",
                            fontSize = 15.sp,
                            color = Color.Black,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = updateChecksEnabled,
                            onCheckedChange = { onUpdateChecksChange(it) }
                        )
                    }
                    Text(
                        text = "Quietly checks GitHub releases at most once per day when opening the launcher. Shows a banner if a newer version is available. Zero ads, zero tracking.",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Installed version: $appVersion" +
                            if (updateVersion != null)
                                " — version $updateVersion is available above"
                            else "",
                        fontSize = 13.sp,
                        color = Color.Black
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (lastUpdateCheckMs > 0L)
                            "Last checked: " + java.text.SimpleDateFormat(
                                "dd MMM yyyy, HH:mm",
                                java.util.Locale.getDefault()
                            ).format(java.util.Date(lastUpdateCheckMs))
                        else
                            "Last checked: never",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(onClick = { onCheckUpdatesNow() }) {
                        Text("Check now")
                    }
                    }
                }
                item {
                    Spacer(modifier = Modifier.height(12.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { onAddNewHomePage() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("➕ Add New Home Page", maxLines = 1)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onResetDock() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reset Dock", maxLines = 1, fontSize = 13.sp)
                        }
                        OutlinedButton(
                            onClick = { onResetHomeLayout() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Reset Home", maxLines = 1, fontSize = 13.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    Text(
                        text = "iOS Launcher for Android — Developer: Adnan.120hz",
                        fontSize = 12.sp,
                        color = Color(0xFF6E6E73)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Customized & Maintained by @karauli01king",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF007AFF)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
    }
}

/** Frosted-glass group card (0.7.0): Liquid Glass ON -> translucent
 *  white plate with bright rim over the wallpaper gradient; OFF -> the
 *  classic solid white iOS 18 settings group. Text inside stays dark,
 *  readable on both. */
@Composable
internal fun SettingsCard(
    glass: Boolean,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (glass) Color.White.copy(alpha = 0.78f)
                else Color.White
            )
            .then(
                if (glass) {
                    Modifier.border(
                        1.dp, Color.White.copy(alpha = 0.55f), shape
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        content()
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = Color(0xFF6E6E73),
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.padding(horizontal = 4.dp))
        Text(text = label, fontSize = 15.sp, color = Color.Black)
    }
}

/** Phase 4 — Lock screen settings: enable, permissions, live preview,
 *  and the full clock/glass customization. All changes persist through
 *  Home (LauncherStore) and preview live as the controls move. */
@Composable
private fun LockSettingsBlock(
    lockEnabled: Boolean,
    lockPrefs: LockPrefs,
    lockGlassStyleIs26: Boolean,
    onLockEnabledChange: (Boolean) -> Unit,
    onLockPrefsChange: (LockPrefs) -> Unit,
    onLockNow: () -> Unit
) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val overlayGranted = remember(tick) { Settings.canDrawOverlays(context) }
    val serviceRunning = remember(tick) { LockScreenRuntime.serviceRunning }
    val notifGranted = remember(tick) {
        notificationListenerGranted(context)
    }
    val bioAvailable = remember(tick) { biometricAvailable(context) }

    SectionTitle("iOS Lock Screen")
    Text(
        text = "Android limit notice: third-party apps cannot replace the system lock screen. This screen is an iOS-style display layer shown right AFTER your device security lock (PIN/pattern/fingerprint) is unlocked — your Android security remains intact.",
        fontSize = 12.sp,
        color = Color(0xFF6E6E73)
    )
    Spacer(modifier = Modifier.height(12.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Enable iOS Lock Screen",
            fontSize = 15.sp,
            color = Color.Black,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = lockEnabled,
            onCheckedChange = { onLockEnabledChange(it); tick++ }
        )
    }
    Text(
        text = "Service: " + if (serviceRunning) "active" else "off" +
            " · Display over other apps: " +
            if (overlayGranted) "granted ✓" else "not granted",
        fontSize = 12.sp,
        color = Color(0xFF6E6E73)
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row {
        if (!overlayGranted) {
            OutlinedButton(onClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                tick++
            }) {
                Text("Allow overlay")
            }
            Spacer(modifier = Modifier.padding(horizontal = 6.dp))
        }
        OutlinedButton(onClick = { onLockNow() }) {
            Text("Lock now")
        }
        Spacer(modifier = Modifier.padding(horizontal = 6.dp))
        OutlinedButton(onClick = { tick++ }) {
            Text("Refresh status")
        }
    }
    Text(
        text = "Without overlay permission, Lock Screen renders as an in-launcher layer (still shown after screen turns off & wakes).",
        fontSize = 12.sp,
        color = Color(0xFF6E6E73)
    )
    Spacer(modifier = Modifier.height(12.dp))

    Text(
        text = "Lock screen notifications: " +
            if (notifGranted) "access granted ✓"
            else "access not granted",
        fontSize = 14.sp,
        color = Color.Black
    )
    if (!notifGranted) {
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(onClick = {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            tick++
        }) {
            Text("Allow notification access")
        }
    }
    Spacer(modifier = Modifier.height(16.dp))

    Text(
        text = "Live preview — sliders update immediately:",
        fontSize = 12.sp,
        color = Color(0xFF6E6E73)
    )
    Spacer(modifier = Modifier.height(8.dp))
    LockPreview(cfg = lockPrefs, glassStyleIs26 = lockGlassStyleIs26)
    Spacer(modifier = Modifier.height(16.dp))

    SliderRow(
        label = "Clock size",
        valueText = "${(lockPrefs.clockScale * 100).toInt()}%",
        value = lockPrefs.clockScale,
        valueRange = 0.7f..1.4f,
        enabled = true,
        onValueChange = {
            onLockPrefsChange(lockPrefs.copy(clockScale = it))
        }
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Extended clock (taller & wider)",
            fontSize = 14.sp,
            color = Color.Black,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = lockPrefs.clockExtended,
            onCheckedChange = {
                onLockPrefsChange(lockPrefs.copy(clockExtended = it))
            }
        )
    }
    Spacer(modifier = Modifier.height(8.dp))

    Text(
        text = "Clock color",
        fontSize = 14.sp,
        color = Color.Black
    )
    Spacer(modifier = Modifier.height(8.dp))
    LockColorEditor(
        colorArgb = lockPrefs.clockColorArgb,
        onColorChange = {
            onLockPrefsChange(lockPrefs.copy(clockColorArgb = it))
        }
    )
    Spacer(modifier = Modifier.height(8.dp))

    SliderRow(
        label = "Clock font weight",
        valueText = "${lockPrefs.clockWeight}",
        value = lockPrefs.clockWeight.toFloat(),
        valueRange = 200f..900f,
        enabled = true,
        onValueChange = {
            val snapped = (it / 100).toInt() * 100
            onLockPrefsChange(lockPrefs.copy(clockWeight = snapped))
        }
    )
    SliderRow(
        label = "Wallpaper blur behind clock",
        valueText = "${lockPrefs.wallpaperBlurDp.toInt()}dp (tier capped)",
        value = lockPrefs.wallpaperBlurDp,
        valueRange = 0f..40f,
        enabled = true,
        onValueChange = {
            onLockPrefsChange(lockPrefs.copy(wallpaperBlurDp = it))
        }
    )
    SliderRow(
        label = "Lock Liquid Glass intensity",
        valueText = "${(lockPrefs.glassIntensity * 100).toInt()}%",
        value = lockPrefs.glassIntensity,
        valueRange = 0f..1f,
        enabled = lockGlassStyleIs26,
        onValueChange = {
            onLockPrefsChange(lockPrefs.copy(glassIntensity = it))
        }
    )
    Text(
        text = if (lockGlassStyleIs26) {
            "Lock card style follows global iOS 26 Liquid Glass."
        } else {
            "Lock card style is currently solid iOS 18 (Liquid Glass off or iOS 18 style active) — glass slider disabled."
        },
        fontSize = 12.sp,
        color = Color(0xFF6E6E73)
    )
    Spacer(modifier = Modifier.height(8.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Unlock with fingerprint / face",
            fontSize = 14.sp,
            color = Color.Black,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = lockPrefs.useBiometric,
            onCheckedChange = {
                onLockPrefsChange(lockPrefs.copy(useBiometric = it))
            }
        )
    }
    Text(
        text = if (bioAvailable) {
            "Swiping up on the iOS Lock Screen prompts fingerprint/face to dismiss this display layer."
        } else {
            "No fingerprint/face enrolled on this phone — simply swipe up to unlock."
        },
        fontSize = 12.sp,
        color = Color(0xFF6E6E73)
    )
}

/** Clock color picker: preset swatches + a simple HSV slider trio. */
@Composable
private fun LockColorEditor(
    colorArgb: Int,
    onColorChange: (Int) -> Unit
) {
    val swatches = listOf(
        "White" to 0xFFFFFFFF.toInt(),
        "Black" to 0xFF111111.toInt(),
        "Yellow" to 0xFFFFD60A.toInt(),
        "Blue" to 0xFF0A84FF.toInt(),
        "Green" to 0xFF30D158.toInt(),
        "Pink" to 0xFFFF6482.toInt(),
        "Purple" to 0xFFBF5AF2.toInt()
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        swatches.forEach { (_, argb) ->
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(argb))
                    .border(
                        width = if (argb == colorArgb) 3.dp else 1.dp,
                        color = if (argb == colorArgb) {
                            Color(0xFF007AFF)
                        } else {
                            Color.Black.copy(alpha = 0.25f)
                        },
                        shape = RoundedCornerShape(50)
                    )
                    .clickable { onColorChange(argb) }
            )
        }
    }
    Spacer(modifier = Modifier.height(10.dp))

    val baseHsv = remember(colorArgb) {
        FloatArray(3).also {
            android.graphics.Color.colorToHSV(colorArgb, it)
        }
    }
    var hue by remember(colorArgb) { mutableStateOf(baseHsv[0]) }
    var sat by remember(colorArgb) { mutableStateOf(baseHsv[1]) }
    var value by remember(colorArgb) { mutableStateOf(baseHsv[2]) }
    fun applyHsv() {
        onColorChange(
            android.graphics.Color.HSVToColor(
                floatArrayOf(hue, sat, value)
            )
        )
    }
    SliderRow(
        label = "Hue",
        valueText = "${hue.toInt()}°",
        value = hue,
        valueRange = 0f..360f,
        enabled = true,
        onValueChange = { hue = it; applyHsv() }
    )
    SliderRow(
        label = "Saturation",
        valueText = "${(sat * 100).toInt()}%",
        value = sat,
        valueRange = 0f..1f,
        enabled = true,
        onValueChange = { sat = it; applyHsv() }
    )
    SliderRow(
        label = "Brightness",
        valueText = "${(value * 100).toInt()}%",
        value = value,
        valueRange = 0f..1f,
        enabled = true,
        onValueChange = { value = it; applyHsv() }
    )
}

@Composable
internal fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = Color.Black,
            modifier = Modifier.weight(1f)
        )
        Text(text = valueText, fontSize = 12.sp, color = Color(0xFF6E6E73))
    }
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Live dock preview: the real glass renderer driven by the slider
 *  values, so the user sees the dock change while dragging. */
@Composable
private fun DockGlassPreview(
    glassEnabled: Boolean,
    perfTier: PerfTier,
    iconStyle: IconStyle,
    iconDark: Boolean,
    iconShape: IconShapeType,
    blurDp: Float,
    tintAlpha: Float,
    tintDark: Float,
    iconVariant: IconVariant = IconVariant.LIGHT,
    iconTintArgb: Int = 0xFF0A84FF.toInt()
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(104.dp)
            .clip(shape)
    ) {
        GlassBackground(
            shape = shape,
            glassEnabled = glassEnabled,
            tier = perfTier,
            screenHeight = 300.dp,
            bottomInset = 0.dp,
            modifier = Modifier.matchParentSize(),
            blurRadiusDp = blurDp,
            tintAlpha = tintAlpha,
            tintDarkness = tintDark
        )
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 30.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(
                IconKind.PHONE,
                IconKind.MESSAGES,
                IconKind.CAMERA,
                IconKind.GALLERY
            ).forEach { kind ->
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .shadow(6.dp, iconShape.shape())
                        .clip(iconShape.shape())
                ) {
                    PackIcon(
                        kind = kind,
                        style = iconStyle,
                        dark = iconDark,
                        modifier = Modifier.matchParentSize(),
                        variant = iconVariant,
                        tintArgb = iconTintArgb
                    )
                }
            }
        }
    }
}
