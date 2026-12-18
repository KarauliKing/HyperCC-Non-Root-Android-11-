package net.adnan120hz.launcher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

private const val APPS_PER_PAGE = 20 // 4 columns x 5 rows, iOS-style

internal class CoordsRef {
    var coords: LayoutCoordinates? = null
    fun windowRect(): Rect? {
        val c = coords ?: return null
        if (!c.isAttached) return null
        val p = c.positionInWindow()
        val s = c.size
        return Rect(p.x.toInt(), p.y.toInt(), (p.x + s.width).toInt(), (p.y + s.height).toInt())
    }
}

@Composable
fun WallpaperBackground(
    modifier: Modifier = Modifier,
    allowTransparentSystem: Boolean = true,
    wallpaperMode: WallpaperMode? = null,
    wallpaperVersion: Int = 0
) {
    val context = LocalContext.current
    val mode = wallpaperMode ?: remember { LauncherStore(context).wallpaperMode }
    val version = if (wallpaperMode != null) wallpaperVersion else remember { LauncherStore(context).wallpaperVersion }
    val customBitmap by produceState<android.graphics.Bitmap?>(
        initialValue = null,
        mode,
        version
    ) {
        value = if (mode == WallpaperMode.CUSTOM) {
            withContext(Dispatchers.IO) { CustomWallpaperStore.loadBitmap(context) }
        } else {
            null
        }
    }

    val customImage = remember(customBitmap) { customBitmap?.asImageBitmap() }

    when {
        mode == WallpaperMode.SYSTEM && allowTransparentSystem -> {
            Box(modifier.background(Color.Transparent))
        }
        mode == WallpaperMode.CUSTOM && customImage != null -> {
            Image(
                bitmap = customImage,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
        }
        else -> {
            Box(
                modifier.background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF8EC5FC), Color(0xFFE0C3FC))
                    )
                )
            )
        }
    }
}

/**
 * Glass backdrop: on API 31+ this draws a copy of the wallpaper layer,
 * blurred with a real RenderEffect (androidx.compose.ui.draw.blur),
 * clipped to [shape] and aligned so the gradient matches the wallpaper
 * behind the element. On API 29-30 (or with glass off) it falls back to
 * a translucent gradient / solid iOS-18 style fill.
 *
 * [blurRadiusDp] overrides the tier blur (already tier-capped by the
 * caller); [tintAlpha] is the white glass tint strength and
 * [tintDarkness] mixes a black shade over it — the manual dock tuning.
 */
@Composable
internal fun GlassBackground(
    shape: RoundedCornerShape,
    glassEnabled: Boolean,
    tier: PerfTier,
    screenHeight: Dp,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
    blurRadiusDp: Float? = null,
    tintAlpha: Float = 0.20f,
    tintDarkness: Float = 0f
) {
    Box(modifier.clip(shape)) {
        when {
            glassEnabled && Build.VERSION.SDK_INT >= 31 -> {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .requiredHeight(screenHeight)
                        .offset(y = bottomInset)
                        .blur((blurRadiusDp ?: tier.blurRadiusDp).dp)
                ) {
                    WallpaperBackground(Modifier.fillMaxSize(), allowTransparentSystem = false)
                }
                Box(
                    Modifier
                        .matchParentSize()
                        .background(Color.White.copy(alpha = tintAlpha))
                )
                if (tintDarkness > 0f) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Color.Black.copy(alpha = tintDarkness * 0.55f)
                            )
                    )
                }
            }
            glassEnabled -> {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.50f),
                                    Color.White.copy(alpha = 0.28f)
                                )
                            )
                        )
                )
                if (tintDarkness > 0f) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Color.Black.copy(alpha = tintDarkness * 0.55f)
                            )
                    )
                }
            }
            else -> {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            lerp(
                                Color(0xFFEDEFF2).copy(alpha = 0.96f),
                                Color.Black.copy(alpha = 0.96f),
                                tintDarkness * 0.35f
                            )
                        )
                )
            }
        }
        Box(
            Modifier
                .matchParentSize()
                .border(
                    1.dp,
                    if (glassEnabled) Color.White.copy(alpha = 0.35f)
                    else Color.Black.copy(alpha = 0.06f),
                    shape
                )
        )
    }
}

/**
 * App icon renderer — Phase 3 priority:
 *  1. user-picked custom image (persistent PNG), if any;
 *  2. hand-drawn pack icon for classified apps (iOS 18 flat /
 *     iOS 26 liquid glass incl. dark variant);
 *  3. the app's original icon, framed with the iOS shape mask and
 *     pack styling (iOS 26 gets a glossy top highlight + edge light).
 *
 * Reports its window bounds for the launch scale-up animation.
 */
@Composable
fun AppIconImage(
    app: AppEntry,
    sizeDp: Dp,
    cfg: IconConfig,
    modifier: Modifier = Modifier,
    onCoords: ((LayoutCoordinates) -> Unit)? = null
) {
    val context = LocalContext.current
    val shape = remember(cfg.shape) { cfg.shape.shape() }
    val customBitmap = remember(app.packageName, cfg.customTick) {
        CustomIconStore.cachedImage(context, app.packageName)
    }
    val kind = cfg.kindByPackage[app.packageName]
    val originalBitmap = remember(app.packageName, kind, customBitmap) {
        if (customBitmap == null && kind == null) {
            IconBitmapCache.getOrCreateImage(app)
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .size(sizeDp)
            .then(
                if (onCoords != null) Modifier.onGloballyPositioned { coords -> onCoords(coords) }
                else Modifier
            )
            .clip(shape)
    ) {
        when {
            customBitmap != null -> {
                Image(
                    bitmap = customBitmap,
                    contentDescription = app.label,
                    modifier = Modifier.matchParentSize()
                )
            }
            kind != null -> {
                PackIcon(
                    kind = kind,
                    style = cfg.style,
                    dark = cfg.dark,
                    modifier = Modifier.matchParentSize(),
                    variant = cfg.effectiveVariant(),
                    tintArgb = cfg.tintArgb
                )
            }
            else -> {
                if (originalBitmap != null) {
                    val cf = when (cfg.effectiveVariant()) {
                        IconVariant.CLEAR ->
                            androidx.compose.ui.graphics.ColorFilter.tint(
                                Color.White.copy(alpha = 0.92f),
                                androidx.compose.ui.graphics.BlendMode.SrcIn
                            )
                        IconVariant.TINTED ->
                            androidx.compose.ui.graphics.ColorFilter.tint(
                                Color(cfg.tintArgb),
                                androidx.compose.ui.graphics.BlendMode.SrcIn
                            )
                        else -> null
                    }
                    Image(
                        bitmap = originalBitmap,
                        contentDescription = app.label,
                        modifier = Modifier.matchParentSize(),
                        colorFilter = cf
                    )
                }
            }
        }
        // iOS 26 pack treatment over framed original / custom icons cached via drawWithCache.
        if (cfg.style == IconStyle.IOS26 && kind == null) {
            Spacer(
                Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val grad = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = if (cfg.dark) 0.20f else 0.30f),
                                Color.White.copy(alpha = 0.06f),
                                Color.Transparent
                            )
                        )
                        onDrawBehind { drawRect(grad) }
                    }
                    .border(
                        1.dp,
                        Color.White.copy(alpha = if (cfg.dark) 0.30f else 0.55f),
                        shape
                    )
            )
        }
    }
}

@Composable
fun AppIconCell(
    app: AppEntry,
    cfg: IconConfig,
    rootView: View,
    animStyle: AnimStyle,
    onIconLongPress: (AppEntry) -> Unit,
    onSelfClick: () -> Unit = {},
    iconSize: Dp = 58.dp,
    editing: Boolean = false,
    hidden: Boolean = false,
    onCellCoords: ((LayoutCoordinates) -> Unit)? = null
) {
    val context = LocalContext.current
    val coordsRef = remember(app.packageName) { CoordsRef() }
    val jiggleAngle = remember(app.packageName, editing) {
        if (!editing) null else {
            val phase = (app.packageName.hashCode() and 0x7fffffff) % 1000 / 1000f
            Animatable(-1.1f + phase * 0.4f)
        }
    }
    LaunchedEffect(jiggleAngle) {
        val anim = jiggleAngle ?: return@LaunchedEffect
        while (true) {
            anim.animateTo(
                -anim.value,
                animationSpec = tween(
                    durationMillis = 110 + (anim.value.hashCode() % 30).absoluteValue,
                    easing = androidx.compose.animation.core.LinearEasing
                )
            )
        }
    }
    val isOutgoing = animStyle == AnimStyle.IOS26 &&
        OutgoingLaunch.activePackage == app.packageName
    val pressScale = if (isOutgoing) 0.86f else 1f
    val outgoingAlpha = if (isOutgoing) 0f else 1f
    val landing = animStyle == AnimStyle.IOS26 &&
        OutgoingLaunch.landingPackage == app.packageName
    val landingScale = remember(landing) { Animatable(if (landing) 1.22f else 1f) }
    LaunchedEffect(landing) {
        if (landing) {
            landingScale.animateTo(
                1f,
                spring(
                    dampingRatio = 0.45f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }
    val isSelf = app.packageName == context.packageName
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onCellCoords != null) Modifier.onGloballyPositioned { coords -> onCellCoords(coords) }
                else Modifier
            )
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = !hidden) {
                if (editing) {
                    onIconLongPress(app)
                } else if (isSelf) {
                    onSelfClick()
                } else {
                    launchApp(context, app.packageName, rootView, coordsRef.windowRect())
                }
            }
            .graphicsLayer {
                alpha = if (hidden) 0f else 1f
            }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppIconImage(
            app = app,
            sizeDp = iconSize,
            cfg = cfg,
            modifier = Modifier.graphicsLayer {
                val combined = pressScale * landingScale.value
                scaleX = combined
                scaleY = combined
                alpha = if (hidden) 0f else outgoingAlpha
                jiggleAngle?.let { rotationZ = it.value }
            },
            onCoords = { coordsRef.coords = it }
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = app.label,
            fontSize = 11.sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = TextStyle(
                shadow = Shadow(
                    Color.Black.copy(alpha = 0.35f),
                    Offset(0f, 1f),
                    0f
                )
            )
        )
    }
}

private data class HomePageContent(
    val widgets: List<HomeWidgetType>,
    val apps: List<AppEntry>
)

private data class DragSession(
    val pkg: String,
    val app: AppEntry,
    val pointerRootPos: Offset,
    val pointerWindowPos: Offset,
    val didDrag: Boolean = false,
    val edgeDir: Int = 0
)

private fun pageCapacity(homePageIdx: Int, widgets: List<HomeWidgetType>): Int =
    if (widgets.chunked(2).getOrNull(homePageIdx)?.isNotEmpty() == true) 12 else APPS_PER_PAGE

private fun packPackagesIntoPages(
    packages: List<String>,
    widgets: List<HomeWidgetType>
): List<List<String>> {
    val widgetChunks = widgets.chunked(2)
    val pages = mutableListOf<List<String>>()
    var idx = 0
    var pageIdx = 0
    while (idx < packages.size || pageIdx < widgetChunks.size) {
        val cap = pageCapacity(pageIdx, widgets)
        val slice = if (idx < packages.size) {
            packages.subList(idx, minOf(idx + cap, packages.size)).toList()
        } else {
            emptyList()
        }
        idx += slice.size
        pages.add(slice)
        pageIdx++
    }
    if (pages.isEmpty()) pages.add(emptyList())
    return pages
}

private fun normalizePagesPackages(
    rawPages: List<List<String>>,
    validPackages: Set<String>,
    widgets: List<HomeWidgetType>
): List<List<String>> {
    val seen = HashSet<String>()
    val result = rawPages.map { page ->
        page.filter { pkg -> pkg in validPackages && seen.add(pkg) }.toMutableList()
    }.toMutableList()
    val minPages = maxOf(1, widgets.chunked(2).size)
    while (result.size < minPages) result.add(mutableListOf())

    var i = 0
    while (i < result.size) {
        val cap = pageCapacity(i, widgets)
        if (result[i].size > cap) {
            val overflow = result[i].subList(cap, result[i].size).toList()
            result[i] = result[i].subList(0, cap).toMutableList()
            if (i + 1 >= result.size) result.add(mutableListOf())
            result[i + 1].addAll(0, overflow)
        }
        i++
    }
    return result.map { it.toList() }
}

private fun reorderAppInPage(
    pages: List<List<String>>,
    pageIdx: Int,
    pkg: String,
    targetSlot: Int
): List<List<String>> {
    if (pageIdx !in pages.indices) return pages
    val mutable = pages.map { it.toMutableList() }.toMutableList()
    val page = mutable[pageIdx]
    val oldIdx = page.indexOf(pkg)
    if (oldIdx < 0) return pages
    val clamped = targetSlot.coerceIn(0, page.lastIndex)
    if (oldIdx == clamped) return pages
    page.removeAt(oldIdx)
    page.add(clamped, pkg)
    return mutable.map { it.toList() }
}

private fun moveAppToTargetPage(
    pages: List<List<String>>,
    pkg: String,
    targetPageIdx: Int,
    targetSlot: Int?,
    widgets: List<HomeWidgetType>,
    validPackages: Set<String>
): Pair<List<List<String>>, Int> {
    val mutable = pages.map { page ->
        page.filter { it != pkg }.toMutableList()
    }.toMutableList()
    val safeTarget = targetPageIdx.coerceAtLeast(0)
    while (mutable.size <= safeTarget) mutable.add(mutableListOf())
    val dest = mutable[safeTarget]
    val insertIdx = targetSlot?.coerceIn(0, dest.size) ?: dest.size
    dest.add(insertIdx, pkg)
    val normalized = normalizePagesPackages(mutable, validPackages, widgets)
    val landedPage = normalized.indexOfFirst { pkg in it }.let { if (it >= 0) it else safeTarget }
    return normalized to landedPage
}

@Composable
private fun AppPage(
    pageIdx: Int,
    pageWidgets: List<HomeWidgetType>,
    pageApps: List<AppEntry>,
    cfg: IconConfig,
    glassEnabled: Boolean,
    clockUse24Hour: Boolean,
    widgetPhotoVersion: Int,
    onPickWidgetPhoto: () -> Unit,
    onOpenControlCenter: () -> Unit,
    rootView: View,
    animStyle: AnimStyle,
    onLongPressHome: () -> Unit,
    onIconLongPress: (AppEntry) -> Unit,
    onSelfClick: () -> Unit,
    editing: Boolean = false,
    draggedPkg: String? = null,
    onRegisterSlot: (Int, Int, LayoutCoordinates, AppEntry) -> Unit = { _, _, _, _ -> },
    onClearExtraSlots: (Int, Int) -> Unit = { _, _ -> },
    onExitEdit: () -> Unit = {}
) {
    LaunchedEffect(pageIdx, pageApps.size) {
        onClearExtraSlots(pageIdx, pageApps.size)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val widthDp = maxWidth
        val iconSize = when {
            widthDp < 340.dp -> 50.dp
            widthDp > 430.dp -> 64.dp
            else -> 58.dp
        }
        val rowSpacing = when {
            maxHeight < 560.dp -> 10.dp
            maxHeight > 760.dp -> 20.dp
            else -> 18.dp
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(editing) {
                    detectTapGestures(
                        onLongPress = { onLongPressHome() },
                        onTap = { if (editing) onExitEdit() }
                    )
                }
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 16.dp, top = if (editing) 88.dp else 48.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(rowSpacing)
        ) {
            if (pageWidgets.isNotEmpty()) {
                HomeWidgetRow(
                    widgets = pageWidgets,
                    glassEnabled = glassEnabled,
                    clockUse24Hour = clockUse24Hour,
                    widgetPhotoVersion = widgetPhotoVersion,
                    onPickWidgetPhoto = onPickWidgetPhoto,
                    onOpenControlCenter = onOpenControlCenter
                )
            }
            if (pageApps.isEmpty() && pageWidgets.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 60.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color.Black.copy(alpha = 0.25f))
                        .border(1.dp, Color.White.copy(alpha = 0.30f), RoundedCornerShape(22.dp))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Page ${pageIdx + 1} (Empty)",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Long-press & drag any app here, or select Move to Page ${pageIdx + 1}.",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.82f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                val rows = remember(pageApps) { pageApps.chunked(4) }
                rows.forEachIndexed { rowIdx, rowApps ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowApps.forEachIndexed { colIdx, app ->
                            key(app.packageName) {
                                val slotIdx = rowIdx * 4 + colIdx
                                Box(modifier = Modifier.weight(1f)) {
                                    AppIconCell(
                                        app = app,
                                        cfg = cfg,
                                        rootView = rootView,
                                        animStyle = animStyle,
                                        onIconLongPress = onIconLongPress,
                                        onSelfClick = onSelfClick,
                                        iconSize = iconSize,
                                        editing = editing,
                                        hidden = draggedPkg == app.packageName,
                                        onCellCoords = { coords ->
                                            onRegisterSlot(pageIdx, slotIdx, coords, app)
                                        }
                                    )
                                }
                            }
                        }
                        repeat(4 - rowApps.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PageDots(
    searchSelected: Boolean,
    homePageCount: Int,
    currentHomePage: Int,
    onSelectSearch: () -> Unit,
    onSelectHomePage: (Int) -> Unit
) {
    if (homePageCount <= 0) {
        Spacer(modifier = Modifier.height(19.dp))
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .clip(RoundedCornerShape(50))
                .clickable { onSelectSearch() }
                .padding(horizontal = 4.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            val tint = if (searchSelected) Color.White else Color.White.copy(alpha = 0.60f)
            Canvas(modifier = Modifier.size(10.dp)) {
                val r = size.minDimension * 0.34f
                val c = Offset(size.width * 0.42f, size.height * 0.42f)
                drawCircle(color = tint, radius = r, center = c, style = Stroke(width = 1.6.dp.toPx()))
                drawLine(
                    color = tint,
                    start = Offset(c.x + r * 0.7f, c.y + r * 0.7f),
                    end = Offset(size.width * 0.90f, size.height * 0.90f),
                    strokeWidth = 1.6.dp.toPx()
                )
            }
        }
        repeat(homePageCount) { i ->
            val selected = !searchSelected && i == currentHomePage
            val targetWidth = if (selected) 18.dp else 7.dp
            val width by androidx.compose.animation.core.animateDpAsState(
                targetValue = targetWidth,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "pageDot"
            )
            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .width(width)
                    .height(7.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (selected) Color.White
                        else Color.White.copy(alpha = 0.45f)
                    )
                    .clickable { onSelectHomePage(i) }
            )
        }
    }
}

@Composable
private fun PagerBottomChrome(
    pagerState: androidx.compose.foundation.pager.PagerState,
    libraryPageIndex: Int,
    homePageCount: Int,
    glassEnabled: Boolean,
    perfTier: PerfTier,
    screenHeight: Dp,
    onSelectPage: (Int) -> Unit
) {
    val curPage = pagerState.currentPage
    val isLibrary = curPage == libraryPageIndex
    PageDots(
        searchSelected = isLibrary,
        homePageCount = homePageCount,
        currentHomePage = (curPage - 1).coerceAtLeast(0),
        onSelectSearch = { onSelectPage(libraryPageIndex) },
        onSelectHomePage = { homeIdx -> onSelectPage(1 + homeIdx) }
    )
    SearchPill(
        label = if (isLibrary) "Home" else "Search",
        glassEnabled = glassEnabled,
        tier = perfTier,
        screenHeight = screenHeight,
        onClick = { onSelectPage(if (isLibrary) 1 else libraryPageIndex) }
    )
}

@Composable
private fun SearchPill(
    label: String = "Search",
    glassEnabled: Boolean,
    tier: PerfTier,
    screenHeight: Dp,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .clip(shape)
                .clickable { onClick() }
        ) {
            GlassBackground(
                shape = shape,
                glassEnabled = glassEnabled,
                tier = tier,
                screenHeight = screenHeight,
                // pill sits directly above the dock (dock outer height ~106.dp + 6.dp gap)
                bottomInset = 112.dp,
                modifier = Modifier.matchParentSize()
            )
            Text(
                text = label,
                fontSize = 13.sp,
                color = if (glassEnabled) Color.White else Color(0xFF3A3A3C),
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 7.dp)
            )
        }
    }
}

@Composable
private fun GlassDock(
    dockEntries: List<AppEntry?>,
    cfg: IconConfig,
    glassEnabled: Boolean,
    tier: PerfTier,
    screenHeight: Dp,
    blurRadiusDp: Float,
    tintAlpha: Float,
    tintDarkness: Float,
    rootView: View,
    onEmptySlotClick: () -> Unit
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(30.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        GlassBackground(
            shape = shape,
            glassEnabled = glassEnabled,
            tier = tier,
            screenHeight = screenHeight,
            bottomInset = 12.dp,
            modifier = Modifier.matchParentSize(),
            blurRadiusDp = blurRadiusDp,
            tintAlpha = tintAlpha,
            tintDarkness = tintDarkness
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            dockEntries.forEach { entry ->
                if (entry != null) {
                    val coordsRef = remember(entry.packageName) { CoordsRef() }
                    AppIconImage(
                        app = entry,
                        sizeDp = 58.dp,
                        cfg = cfg,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                launchApp(context, entry.packageName, rootView, coordsRef.windowRect())
                            },
                        onCoords = { coordsRef.coords = it }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.18f))
                            .clickable { onEmptySlotClick() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+",
                            fontSize = 24.sp,
                            color = if (glassEnabled) Color.White else Color(0xFF3A3A3C)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HomeScreen(
    dynamicIslandUnlocked: Boolean,
    onDynamicIslandUnlock: () -> Unit
) {
    val context = LocalContext.current
    val rootView = LocalView.current
    val store = remember { LauncherStore(context) }

    var iconStyle by remember { mutableStateOf(store.iconStyle) }
    var glassEnabled by remember { mutableStateOf(store.glassEnabled) }
    var perfTier by remember { mutableStateOf(store.perfTier) }
    var dockPackages by remember { mutableStateOf(store.dockPackages) }
    var ccStyle by remember { mutableStateOf(store.ccStyle) }
    var animStyle by remember { mutableStateOf(store.animStyle) }
    var hideSettingsInLibrary by remember {
        mutableStateOf(store.hideSettingsInLibrary)
    }
    var iconShape by remember { mutableStateOf(store.iconShape) }
    var themeMode by remember { mutableStateOf(store.themeMode) }
    var iconVariant by remember { mutableStateOf(store.iconVariant) }
    var iconTintArgb by remember { mutableStateOf(store.iconTintArgb) }
    var wallpaperMode by remember { mutableStateOf(store.wallpaperMode) }
    var wallpaperVersion by remember { mutableIntStateOf(store.wallpaperVersion) }
    var enabledWidgets by remember { mutableStateOf(store.enabledWidgets) }
    var widgetPhotoVersion by remember { mutableIntStateOf(store.widgetPhotoVersion) }
    var clockUse24Hour by remember { mutableStateOf(store.clockUse24Hour) }
    var hasCustomHome by remember {
        mutableStateOf(store.hasHomePages() || store.hasHomePackages())
    }
    var storedHomePages by remember {
        mutableStateOf(
            when {
                store.hasHomePages() -> store.homePages
                store.hasHomePackages() -> packPackagesIntoPages(store.homePackages, store.enabledWidgets)
                else -> emptyList()
            }
        )
    }
    var dockBlurDp by remember { mutableStateOf(store.dockBlurDp) }
    var dockTintAlpha by remember { mutableStateOf(store.dockTintAlpha) }
    var dockTintDark by remember { mutableStateOf(store.dockTintDark) }
    var customTick by remember { mutableStateOf(0) }
    var appsRefreshTick by remember { mutableIntStateOf(0) }
    var menuApp by remember { mutableStateOf<AppEntry?>(null) }
    var menuFromLibrary by remember { mutableStateOf(false) }
    var pendingCustomPkg by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showControlCenter by remember { mutableStateOf(false) }
    // 0.8.0 jiggle edit mode (iOS long-press behaviour).
    var editingIcons by remember { mutableStateOf(false) }
    var pendingScrollToPagerPage by remember { mutableStateOf<Int?>(null) }

    // ---- Phase 4: iOS lock screen -------------------------------------
    // The overlay service is the primary surface; this in-app layer is
    // the fallback for when the overlay window cannot be drawn. Both
    // render the same LockScreenContent.
    var lockEnabled by remember { mutableStateOf(store.lockEnabled) }
    var lockPrefs by remember { mutableStateOf(store.lockPrefs()) }
    var showLockInApp by remember { mutableStateOf(false) }
    var lockFallbackVisible by remember { mutableStateOf(false) }

    val lockUnlockLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            showLockInApp = false
            lockFallbackVisible = false
        } else {
            // Cancelled/failed: stay locked, offer the swipe-only exit.
            lockFallbackVisible = true
        }
    }

    fun requestLockUnlock() {
        if (lockPrefs.useBiometric && biometricAvailable(context)) {
            lockUnlockLauncher.launch(
                Intent(context, LockUnlockActivity::class.java)
            )
        } else {
            showLockInApp = false
            lockFallbackVisible = false
        }
    }

    /** "Kunci sekarang" (Settings / Control Center): prefer the overlay
     *  window; fall back to the in-app layer when overlay is not granted. */
    fun lockNow() {
        showControlCenter = false
        if (Settings.canDrawOverlays(context)) {
            try {
                context.startService(
                    Intent(context, LockScreenService::class.java)
                        .setAction(LockScreenService.ACTION_SHOW)
                )
            } catch (e: Exception) {
                showLockInApp = true
                lockFallbackVisible = false
            }
        } else {
            showLockInApp = true
            lockFallbackVisible = false
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) {
                    LockScreenRuntime.screenOffPending = true
                }
            }
        }
        context.registerReceiver(
            receiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF)
        )
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Phase 5/6: coming back home = the "close" flight.
                // Name the returning icon so it spring-lands on arrival
                // (0.7.0), then end the outgoing-launch wash so the home
                // surface sharpens back. The system exit window flight is
                // system-owned — README states this limit honestly.
                val outgoing = OutgoingLaunch.activePackage
                if (outgoing != null) {
                    OutgoingLaunch.landingPackage = outgoing
                }
                OutgoingLaunch.activePackage = null
                appsRefreshTick++
                if (LockScreenRuntime.screenOffPending) {
                    LockScreenRuntime.screenOffPending = false
                    // The service (when running) shows the overlay itself.
                    if (lockEnabled && !LockScreenRuntime.serviceRunning) {
                        showLockInApp = true
                        lockFallbackVisible = false
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (e: Exception) {
                // already unregistered
            }
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // The service could not draw its overlay -> show the lock here.
    LaunchedEffect(LockScreenRuntime.showInAppRequest) {
        if (LockScreenRuntime.showInAppRequest) {
            LockScreenRuntime.showInAppRequest = false
            showLockInApp = true
            lockFallbackVisible = false
        }
    }

    // Phase 5: opening any in-app layer also ends an outgoing-launch
    // wash (it normally ends on ON_RESUME after the app flight).
    LaunchedEffect(showSettings, showLockInApp) {
        if (showSettings || showLockInApp) {
            OutgoingLaunch.activePackage = null
        }
    }

    // 0.7.0: the landing spring takes ~0.7s; afterwards forget which
    // icon landed so a later recomposition doesn't replay it.
    LaunchedEffect(OutgoingLaunch.landingPackage) {
        if (OutgoingLaunch.landingPackage != null) {
            kotlinx.coroutines.delay(900)
            OutgoingLaunch.landingPackage = null
        }
    }

    // Bring the lock service back when the launcher opens with the
    // feature switched on (e.g. after the process was killed).
    LaunchedEffect(Unit) {
        if (store.lockEnabled && !LockScreenRuntime.serviceRunning) {
            try {
                context.startService(
                    Intent(context, LockScreenService::class.java)
                )
            } catch (e: Exception) {
                // Platform refused the start; in-app layer still works.
            }
        }
    }

    // ---- Phase 5: update availability --------------------------------
    // Quiet check of this repo's latest GitHub release: at most once a
    // day when the launcher opens (plus manual checks from Settings).
    // A newer version only surfaces as a banner + red dot — no spam,
    // no ads, no tracking. Cached result renders immediately.
    var availableUpdate by remember { mutableStateOf(store.availableVersion) }
    var availableReleaseUrl by remember {
        mutableStateOf(store.availableReleaseUrl)
    }
    var updateChecksEnabled by remember {
        mutableStateOf(store.updateChecksEnabled)
    }
    var lastUpdateCheckMs by remember {
        mutableLongStateOf(store.lastUpdateCheckMs)
    }
    var manualCheckTick by remember { mutableIntStateOf(0) }
    val appVersion = remember { UpdateChecker.currentVersionName(context) }

    // ---- Dynamic Island geometry (0.7.0, user-tunable, LIVE) --------
    var islandScale by remember { mutableStateOf(store.islandScale) }
    var islandWidthFactor by remember {
        mutableStateOf(store.islandWidthFactor)
    }
    var islandOffsetXDp by remember { mutableStateOf(store.islandOffsetXDp) }
    var islandOffsetYDp by remember { mutableStateOf(store.islandOffsetYDp) }

    fun pushIslandRefresh() {
        if (!IslandState.running) return
        // 0.8.0: go through the foreground-service start helper — a
        // plain startService() call is refused from the background on
        // modern Android and the island would silently ignore sliders.
        IslandService.start(context, IslandService.ACTION_REFRESH)
    }

    // 0.8.0 island auto-revive: whenever Home appears and the island is
    // supposed to be on (unlocked + enabled + overlay), make sure the
    // foreground service is actually alive. This is the fix for
    // "dynamic island belum berfungsi" after the system kills us.
    LaunchedEffect(dynamicIslandUnlocked) {
        IslandService.ensureRunning(context, dynamicIslandUnlocked)
    }

    suspend fun runUpdateCheck(manual: Boolean) {
        if (!manual && !store.updateChecksEnabled) return
        val nowMs = System.currentTimeMillis()
        if (!manual &&
            nowMs - store.lastUpdateCheckMs < UpdateChecker.CHECK_INTERVAL_MS
        ) {
            return
        }
        val info = withContext(Dispatchers.IO) { UpdateChecker.fetchLatest() }
        store.lastUpdateCheckMs = System.currentTimeMillis()
        lastUpdateCheckMs = store.lastUpdateCheckMs
        if (info != null) {
            if (UpdateChecker.isNewer(info.versionName, appVersion)) {
                store.availableVersion = info.versionName
                store.availableReleaseUrl = info.htmlUrl
                availableUpdate = info.versionName
                availableReleaseUrl = info.htmlUrl
            } else {
                store.availableVersion = null
                availableUpdate = null
            }
        }
    }

    LaunchedEffect(Unit) { runUpdateCheck(manual = false) }
    LaunchedEffect(manualCheckTick) {
        if (manualCheckTick > 0) runUpdateCheck(manual = true)
    }

    val apps by produceState<List<AppEntry>>(initialValue = emptyList(), appsRefreshTick) {
        value = withContext(Dispatchers.IO) {
            val loaded = loadInstalledApps(context)
            loaded.forEach { entry ->
                CustomIconStore.cachedImage(context, entry.packageName)
                IconBitmapCache.getOrCreateImage(entry)
            }
            loaded
        }
    }

    // Icon kind classification (drawn pack) for installed + dock apps.
    val kindByPackage by produceState<Map<String, IconKind>>(
        initialValue = emptyMap(),
        apps, dockPackages
    ) {
        value = withContext(Dispatchers.IO) {
            IconMap.buildIconKindMap(
                context,
                apps.map { it.packageName } + dockPackages
            )
        }
    }

    val systemDark = isSystemInDarkTheme()
    val iconDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val shadowsEnabled = perfTier != PerfTier.ENTRY
    // GLOBAL GLASS RULE (0.7.0): glass OFF forces the solid iOS 18 icon
    // family even if the user last picked "iOS 26" — iOS 26 without
    // glass anywhere is a bug state, never rendered.
    val renderIconStyle =
        if (!glassEnabled) IconStyle.IOS18 else iconStyle
    // 0.8.0: the iOS 26 appearance (Terang/Gelap/Clear/Tinted) extends
    // the old themeMode — themeMode still drives `dark`; variant picks
    // the Clear/Tinted families. effectiveVariant() in IconConfig maps
    // DARK to the dark pack, so dark follows variant OR themeMode.
    val iconCfg = IconConfig(
        style = renderIconStyle,
        dark = iconDark || iconVariant == IconVariant.DARK,
        shape = iconShape,
        shadowsEnabled = shadowsEnabled,
        kindByPackage = kindByPackage,
        customTick = customTick,
        variant = iconVariant,
        tintArgb = iconTintArgb
    )
    val effectiveDockBlur = (if (dockBlurDp >= 0f) dockBlurDp
        else perfTier.blurRadiusDp).coerceAtMost(blurCapDp(perfTier))

    // System photo picker for custom icons (no storage permission needed).
    val iconPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val pkg = pendingCustomPkg
        pendingCustomPkg = null
        if (uri != null && pkg != null) {
            if (CustomIconStore.saveFromUri(context, pkg, uri)) {
                customTick++
            }
        }
    }

    val wallpaperPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && CustomWallpaperStore.saveFromUri(context, uri)) {
            wallpaperMode = WallpaperMode.CUSTOM
            store.wallpaperMode = WallpaperMode.CUSTOM
            wallpaperVersion++
            store.wallpaperVersion = wallpaperVersion
        }
    }

    val widgetPhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && CustomWidgetPhotoStore.saveFromUri(context, uri)) {
            widgetPhotoVersion++
            store.widgetPhotoVersion = widgetPhotoVersion
            if (HomeWidgetType.PHOTOS !in enabledWidgets) {
                val updated = enabledWidgets + HomeWidgetType.PHOTOS
                enabledWidgets = updated
                store.enabledWidgets = updated
            }
        }
    }

    LaunchedEffect(Unit) {
        if (dockPackages.isEmpty()) {
            val defaults = withContext(Dispatchers.IO) { resolveDefaultDock(context) }
            if (defaults.isNotEmpty()) {
                store.dockPackages = defaults
                dockPackages = defaults
            }
        }
    }

    if (showLockInApp) {
        LockScreenContent(
            cfg = lockPrefs,
            glassStyleIs26 = store.lockGlassStyleIs26(),
            maxBlurDp = blurCapDp(perfTier),
            notifications = LockNotificationStore.items,
            notifAccessGranted = notificationListenerGranted(context),
            showFallback = lockFallbackVisible,
            onRequestUnlock = { requestLockUnlock() },
            onDismissFallback = {
                showLockInApp = false
                lockFallbackVisible = false
            },
            onCameraClick = {
                showLockInApp = false
                lockFallbackVisible = false
                val pkg = "net.adnan120hz.camera26"
                if (isPackageInstalled(context, pkg)) {
                    launchApp(context, pkg, rootView, null)
                } else {
                    try {
                        context.startActivity(
                            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (e: Exception) {
                        // no camera app on this device
                    }
                }
            }
        )
        return
    }

    if (showSettings) {
        SettingsScreen(
            apps = apps,
            iconStyle = renderIconStyle,
            rawIconStyle = iconStyle,
            glassEnabled = glassEnabled,
            perfTier = perfTier,
            dockPackages = dockPackages,
            ccStyle = ccStyle,
            hideSettingsInLibrary = hideSettingsInLibrary,
            iconConfig = iconCfg,
            iconShape = iconShape,
            themeMode = themeMode,
            dockBlurDp = effectiveDockBlur,
            dockBlurMax = blurCapDp(perfTier),
            dockTintAlpha = dockTintAlpha,
            dockTintDark = dockTintDark,
            dynamicIslandUnlocked = dynamicIslandUnlocked,
            onIconStyleChange = { iconStyle = it; store.iconStyle = it },
            onIconShapeChange = { iconShape = it; store.iconShape = it },
            onThemeModeChange = { themeMode = it; store.themeMode = it },
            iconVariant = iconVariant,
            iconTintArgb = iconTintArgb,
            onIconVariantChange = { iconVariant = it; store.iconVariant = it },
            onIconTintChange = { iconTintArgb = it; store.iconTintArgb = it },
            onDockBlurChange = { dockBlurDp = it; store.dockBlurDp = it },
            onDockTintAlphaChange = {
                dockTintAlpha = it; store.dockTintAlpha = it
            },
            onDockTintDarkChange = {
                dockTintDark = it; store.dockTintDark = it
            },
            onResetDockGlass = {
                dockBlurDp = -1f; store.dockBlurDp = -1f
                dockTintAlpha = 0.20f; store.dockTintAlpha = 0.20f
                dockTintDark = 0f; store.dockTintDark = 0f
            },
            onGlassChange = { glassEnabled = it; store.glassEnabled = it },
            onTierChange = { perfTier = it; store.perfTier = it },
            animStyle = animStyle,
            onAnimStyleChange = { animStyle = it; store.animStyle = it },
            updateVersion = if (updateChecksEnabled) availableUpdate else null,
            updateReleaseUrl = availableReleaseUrl,
            appVersion = appVersion,
            updateChecksEnabled = updateChecksEnabled,
            lastUpdateCheckMs = lastUpdateCheckMs,
            onUpdateChecksChange = { enabled ->
                updateChecksEnabled = enabled
                store.updateChecksEnabled = enabled
                if (enabled) manualCheckTick++
            },
            onCheckUpdatesNow = { manualCheckTick++ },
            onDockChange = { updated -> dockPackages = updated; store.dockPackages = updated },
            onResetDock = {
                val defaults = resolveDefaultDock(context)
                dockPackages = defaults
                store.dockPackages = defaults
            },
            onCcStyleChange = { ccStyle = it; store.ccStyle = it },
            onHideSettingsChange = {
                hideSettingsInLibrary = it
                store.hideSettingsInLibrary = it
            },
            onDynamicIslandUnlock = onDynamicIslandUnlock,
            lockEnabled = lockEnabled,
            lockPrefs = lockPrefs,
            lockGlassStyleIs26 = store.lockGlassStyleIs26(),
            onLockEnabledChange = { enabled ->
                lockEnabled = enabled
                store.lockEnabled = enabled
                try {
                    if (enabled) {
                        context.startService(
                            Intent(context, LockScreenService::class.java)
                        )
                    } else {
                        context.stopService(
                            Intent(context, LockScreenService::class.java)
                        )
                    }
                } catch (e: Exception) {
                    // Platform refused; the toggle stays stored and the
                    // in-app layer remains the fallback path.
                }
            },
            onLockPrefsChange = { updated ->
                lockPrefs = updated
                store.saveLockPrefs(updated)
            },
            onLockNow = {
                showSettings = false
                lockNow()
            },
            islandScale = islandScale,
            islandWidthFactor = islandWidthFactor,
            islandOffsetXDp = islandOffsetXDp,
            islandOffsetYDp = islandOffsetYDp,
            onIslandGeometryChange = { scale, width, x, y ->
                islandScale = scale
                islandWidthFactor = width
                islandOffsetXDp = x
                islandOffsetYDp = y
                store.islandScale = scale
                store.islandWidthFactor = width
                store.islandOffsetXDp = x
                store.islandOffsetYDp = y
                pushIslandRefresh()
            },
            onResetIslandGeometry = {
                store.resetIslandGeometry()
                islandScale = store.islandScale
                islandWidthFactor = store.islandWidthFactor
                islandOffsetXDp = store.islandOffsetXDp
                islandOffsetYDp = store.islandOffsetYDp
                pushIslandRefresh()
            },
            onOpenControlCenter = {
                showSettings = false
                showControlCenter = false
                context.packageManager.getLaunchIntentForPackage("com.example.hypercc")?.let {
                    it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(it) }
                }
            },
            wallpaperMode = wallpaperMode,
            onWallpaperModeChange = { mode ->
                wallpaperMode = mode
                store.wallpaperMode = mode
                wallpaperVersion++
                store.wallpaperVersion = wallpaperVersion
            },
            onPickCustomWallpaper = {
                wallpaperPicker.launch(
                    PickVisualMediaRequest(
                        ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                )
            },
            enabledWidgets = enabledWidgets,
            onEnabledWidgetsChange = { updated ->
                enabledWidgets = updated
                store.enabledWidgets = updated
            },
            clockUse24Hour = clockUse24Hour,
            onClockUse24HourChange = { use24 ->
                clockUse24Hour = use24
                store.clockUse24Hour = use24
            },
            onPickWidgetPhoto = {
                widgetPhotoPicker.launch(
                    PickVisualMediaRequest(
                        ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                )
            },
            onAddNewHomePage = {
                val base = if (hasCustomHome) {
                    normalizePagesPackages(storedHomePages, apps.mapTo(HashSet()) { it.packageName }, enabledWidgets)
                } else {
                    packPackagesIntoPages(apps.map { it.packageName }, enabledWidgets)
                }
                val updated = base + listOf(emptyList())
                hasCustomHome = true
                storedHomePages = updated
                store.homePages = updated
                pendingScrollToPagerPage = 1 + updated.lastIndex
                showSettings = false
            },
            onResetHomeLayout = {
                hasCustomHome = false
                storedHomePages = emptyList()
                store.clearHomePackages()
            },
            onBack = { showSettings = false }
        )
        return
    }

    val systemSettingsPkg = remember { resolveSystemSettingsPackage(context) }
    val libraryApps = remember(apps, hideSettingsInLibrary, systemSettingsPkg) {
        if (hideSettingsInLibrary && systemSettingsPkg != null) {
            apps.filter { it.packageName != systemSettingsPkg }
        } else {
            apps
        }
    }

    val appByPkg = remember(apps) { apps.associateBy { it.packageName } }
    val validAppPackages = remember(apps) { apps.mapTo(HashSet()) { it.packageName } }

    val normalizedPagesPkg = remember(apps, storedHomePages, hasCustomHome, enabledWidgets) {
        if (apps.isEmpty()) {
            listOf(emptyList())
        } else if (!hasCustomHome) {
            packPackagesIntoPages(apps.map { it.packageName }, enabledWidgets)
        } else {
            normalizePagesPackages(storedHomePages, validAppPackages, enabledWidgets)
        }
    }

    val homePackageSet = remember(normalizedPagesPkg) {
        normalizedPagesPkg.flatten().toHashSet()
    }

    val resolvedHomePages = remember(normalizedPagesPkg, appByPkg, enabledWidgets) {
        val widgetChunks = enabledWidgets.chunked(2)
        normalizedPagesPkg.mapIndexed { idx, pkgList ->
            HomePageContent(
                widgets = widgetChunks.getOrNull(idx) ?: emptyList(),
                apps = pkgList.mapNotNull { appByPkg[it] }
            )
        }
    }

    fun saveHomePages(updated: List<List<String>>) {
        val normalized = normalizePagesPackages(updated, validAppPackages, enabledWidgets)
        hasCustomHome = true
        storedHomePages = normalized
        store.homePages = normalized
        store.homePackages = normalized.flatten()
    }

    // Pager index 0 = Left-side App Search & Library; index 1..N = Home Screen Pages 1..N
    val libraryPageIndex = 0
    val pagerState = rememberPagerState(
        initialPage = 1,
        pageCount = { 1 + resolvedHomePages.size }
    )
    val scope = rememberCoroutineScope()

    LaunchedEffect(resolvedHomePages.size, pendingScrollToPagerPage) {
        val target = pendingScrollToPagerPage ?: return@LaunchedEffect
        if (target in 0..resolvedHomePages.size) {
            pagerState.animateScrollToPage(target)
            pendingScrollToPagerPage = null
        }
    }

    LaunchedEffect(HomeNavSignal.homeReturnTick) {
        if (HomeNavSignal.homeReturnTick > 0) {
            editingIcons = false
            menuApp = null
            showSettings = false
            showControlCenter = false
            if (pagerState.pageCount > 1 && pagerState.currentPage != 1) {
                pagerState.animateScrollToPage(1)
            }
        }
    }

    val dockEntries = remember(dockPackages, apps) {
        val entries = dockPackages.map { pkg ->
            apps.firstOrNull { it.packageName == pkg } ?: loadAppEntry(context, pkg)
        }
        (entries + List(4) { null }).take(4)
    }

    // ---- Phase 5: outgoing-launch progress ---------------------------
    // 0 = home at rest, 1 = the launched app has fully flown open.
    // In the iOS 26 fluid style the whole home surface (wallpaper +
    // icons) progressively blurs behind the opening window, like the
    // reference: driven by a spring so the wash eases in with physics
    // instead of a stiff linear ramp, and washed back out on return.
    // iOS 18 keeps the classic crisp zoom — no blur, short tween.
    // Blur is a real GPU RenderEffect (Modifier.blur, API 31+); below
    // that the layer only fades slightly. Radius is tier-scaled (and
    // capped per tier) so smooth frames always outrank the effect.
    val fluidActive = animStyle == AnimStyle.IOS26 &&
        OutgoingLaunch.activePackage != null
    val launchProgress by animateFloatAsState(
        targetValue = if (fluidActive) 1f else 0f,
        animationSpec = if (fluidActive) {
            spring(
                dampingRatio = 0.85f,
                stiffness = Spring.StiffnessMediumLow
            )
        } else {
            tween(durationMillis = 220)
        },
        label = "launchProgress"
    )

    val density = LocalDensity.current
    val rootCoordsRef = remember { CoordsRef() }
    var dragSession by remember { mutableStateOf<DragSession?>(null) }
    val slotCoordsByPage = remember {
        HashMap<Int, MutableMap<Int, Pair<LayoutCoordinates, AppEntry>>>()
    }

    LaunchedEffect(dragSession?.pkg, dragSession?.edgeDir, pagerState.currentPage) {
        val session = dragSession ?: return@LaunchedEffect
        if (session.edgeDir == 0) return@LaunchedEffect
        kotlinx.coroutines.delay(460)
        val curHomeIdx = pagerState.currentPage - 1
        if (curHomeIdx < 0) return@LaunchedEffect
        val targetHomeIdx = curHomeIdx + session.edgeDir
        val canFlip = if (session.edgeDir < 0) {
            curHomeIdx > 0
        } else {
            targetHomeIdx < normalizedPagesPkg.size ||
                (curHomeIdx == normalizedPagesPkg.lastIndex &&
                    normalizedPagesPkg[curHomeIdx].size > 1)
        }
        if (canFlip) {
            val (updated, landedPage) = moveAppToTargetPage(
                pages = normalizedPagesPkg,
                pkg = session.pkg,
                targetPageIdx = targetHomeIdx.coerceAtLeast(0),
                targetSlot = null,
                widgets = enabledWidgets,
                validPackages = validAppPackages
            )
            saveHomePages(updated)
            pendingScrollToPagerPage = 1 + landedPage
        }
    }

    val latestHomePageIdx by rememberUpdatedState(pagerState.currentPage - 1)
    val latestPagesPkg by rememberUpdatedState(normalizedPagesPkg)
    val latestValidPkgs by rememberUpdatedState(validAppPackages)
    val latestWidgets by rememberUpdatedState(enabledWidgets)
    val latestEditing by rememberUpdatedState(editingIcons)
    val latestAllowDrag by rememberUpdatedState(
        !showSettings && !showControlCenter && !showLockInApp && menuApp == null
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootCoordsRef.coords = coords
            }
    ) {
        val screenHeight = maxHeight
        val latestRootWidthPx by rememberUpdatedState(with(density) { maxWidth.toPx() })
        val dragMinMovePx = with(density) { 14.dp.toPx() }
        val edgeZonePx = with(density) { 46.dp.toPx() }

        Box(
            Modifier
                .matchParentSize()
                .then(
                    if (launchProgress > 0.01f && Build.VERSION.SDK_INT >= 31) {
                        Modifier.blur((launchProgress * launchBlurRadiusDp(perfTier)).dp)
                    } else {
                        Modifier
                    }
                )
                .graphicsLayer {
                    // iOS feel: the whole home surface also pulls back
                    // slightly (zoom-out) behind the opening window.
                    val pullBack = 1f - launchProgress * 0.055f
                    scaleX = pullBack
                    scaleY = pullBack
                    alpha = 1f - launchProgress * 0.10f
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial
                            )
                            val homeIdx = latestHomePageIdx
                            if (!latestAllowDrag || homeIdx < 0) continue

                            val rootOffset = rootCoordsRef.coords?.takeIf { it.isAttached }?.positionInWindow() ?: Offset.Zero
                            val downWindowPos = rootOffset + down.position
                            val pageSlots = slotCoordsByPage[homeIdx] ?: continue
                            val hit = pageSlots.entries.firstOrNull { (_, pair) ->
                                val c = pair.first
                                if (!c.isAttached) return@firstOrNull false
                                val p = c.positionInWindow()
                                val s = c.size
                                downWindowPos.x >= p.x && downWindowPos.x <= p.x + s.width &&
                                    downWindowPos.y >= p.y && downWindowPos.y <= p.y + s.height
                            }?.value ?: continue

                            val touchedApp = hit.second
                            val startPos = down.position
                            val downId = down.id
                            val holdMs = if (latestEditing) 170L else 420L

                            val early = withTimeoutOrNull(holdMs) {
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Initial)
                                    val ch = ev.changes.firstOrNull { it.id == downId }
                                        ?: ev.changes.firstOrNull()
                                    if (ch == null || !ch.pressed) return@withTimeoutOrNull "UP"
                                    if ((ch.position - startPos).getDistance() > viewConfiguration.touchSlop) {
                                        return@withTimeoutOrNull "MOVED"
                                    }
                                }
                            }
                            if (early != null) continue

                            rootView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            var didDrag = false
                            dragSession = DragSession(
                                pkg = touchedApp.packageName,
                                app = touchedApp,
                                pointerRootPos = startPos,
                                pointerWindowPos = downWindowPos,
                                didDrag = false,
                                edgeDir = 0
                            )

                            while (true) {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                val ch = ev.changes.firstOrNull { it.id == downId }
                                    ?: ev.changes.firstOrNull()
                                if (ch == null) break
                                ch.consume()
                                if (!ch.pressed) break

                                val curPos = ch.position
                                val curRootOffset = rootCoordsRef.coords?.takeIf { it.isAttached }?.positionInWindow() ?: rootOffset
                                val curWindowPos = curRootOffset + curPos
                                if (!didDrag && (curPos - startPos).getDistance() >= dragMinMovePx) {
                                    didDrag = true
                                }
                                val activeHomeIdx = latestHomePageIdx
                                val edgeDir = when {
                                    activeHomeIdx > 0 && curPos.x < edgeZonePx -> -1
                                    activeHomeIdx >= 0 && curPos.x > latestRootWidthPx - edgeZonePx -> 1
                                    else -> 0
                                }
                                dragSession = dragSession?.copy(
                                    pointerRootPos = curPos,
                                    pointerWindowPos = curWindowPos,
                                    didDrag = didDrag,
                                    edgeDir = edgeDir
                                )

                                if (didDrag && activeHomeIdx >= 0) {
                                    val curSlots = slotCoordsByPage[activeHomeIdx]
                                    val targetSlot = curSlots?.entries?.firstOrNull { (_, pair) ->
                                        val c = pair.first
                                        if (!c.isAttached) return@firstOrNull false
                                        val p = c.positionInWindow()
                                        val s = c.size
                                        curWindowPos.x >= p.x && curWindowPos.x <= p.x + s.width &&
                                            curWindowPos.y >= p.y && curWindowPos.y <= p.y + s.height
                                    }?.key
                                    if (targetSlot != null) {
                                        val curPages = latestPagesPkg
                                        if (activeHomeIdx in curPages.indices &&
                                            touchedApp.packageName in curPages[activeHomeIdx]
                                        ) {
                                            val updated = reorderAppInPage(
                                                curPages,
                                                activeHomeIdx,
                                                touchedApp.packageName,
                                                targetSlot
                                            )
                                            if (updated != curPages) {
                                                saveHomePages(updated)
                                            }
                                        } else {
                                            val (updated, _) = moveAppToTargetPage(
                                                pages = curPages,
                                                pkg = touchedApp.packageName,
                                                targetPageIdx = activeHomeIdx,
                                                targetSlot = targetSlot,
                                                widgets = latestWidgets,
                                                validPackages = latestValidPkgs
                                            )
                                            saveHomePages(updated)
                                        }
                                    }
                                }
                            }

                            val finalSession = dragSession
                            dragSession = null
                            editingIcons = true
                            if (finalSession != null && !finalSession.didDrag) {
                                menuFromLibrary = false
                                menuApp = finalSession.app
                            }
                        }
                    }
                }
        ) {
        WallpaperBackground(
            modifier = Modifier.fillMaxSize(),
            allowTransparentSystem = true,
            wallpaperMode = wallpaperMode,
            wallpaperVersion = wallpaperVersion
        )
        Column(modifier = Modifier.fillMaxSize()) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                key = { it },
                userScrollEnabled = dragSession == null,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                if (page == libraryPageIndex) {
                    AppLibraryScreen(
                        apps = libraryApps,
                        cfg = iconCfg,
                        dynamicIslandUnlocked = dynamicIslandUnlocked,
                        updateAvailable = availableUpdate != null,
                        homePackageSet = homePackageSet,
                        onAddToHome = { app ->
                            val (updated, _) = moveAppToTargetPage(
                                pages = normalizedPagesPkg,
                                pkg = app.packageName,
                                targetPageIdx = 0,
                                targetSlot = null,
                                widgets = enabledWidgets,
                                validPackages = validAppPackages
                            )
                            saveHomePages(updated)
                        },
                        onOpenSettings = { showSettings = true },
                        onIconLongPress = { app ->
                            menuFromLibrary = true
                            menuApp = app
                        }
                    )
                } else {
                    val homeIdx = page - 1
                    val content = resolvedHomePages.getOrElse(homeIdx) {
                        HomePageContent(emptyList(), emptyList())
                    }
                    AppPage(
                        pageIdx = homeIdx,
                        pageWidgets = content.widgets,
                        pageApps = content.apps,
                        cfg = iconCfg,
                        glassEnabled = glassEnabled,
                        clockUse24Hour = clockUse24Hour,
                        widgetPhotoVersion = widgetPhotoVersion,
                        onPickWidgetPhoto = {
                            widgetPhotoPicker.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        },
                        onOpenControlCenter = {
                            context.packageManager.getLaunchIntentForPackage("com.example.hypercc")?.let {
                                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                runCatching { context.startActivity(it) }
                            }
                        },
                        rootView = rootView,
                        animStyle = animStyle,
                        onLongPressHome = { showSettings = true },
                        onIconLongPress = { app ->
                            menuFromLibrary = false
                            menuApp = app
                        },
                        onSelfClick = { showSettings = true },
                        editing = editingIcons,
                        draggedPkg = dragSession?.pkg,
                        onRegisterSlot = { pIdx, sIdx, coords, appEntry ->
                            slotCoordsByPage.getOrPut(pIdx) { mutableMapOf() }[sIdx] =
                                coords to appEntry
                        },
                        onClearExtraSlots = { pIdx, count ->
                            slotCoordsByPage[pIdx]?.keys?.removeAll { it >= count }
                        },
                        onExitEdit = { editingIcons = false }
                    )
                }
            }

            PagerBottomChrome(
                pagerState = pagerState,
                libraryPageIndex = libraryPageIndex,
                homePageCount = resolvedHomePages.size,
                glassEnabled = glassEnabled,
                perfTier = perfTier,
                screenHeight = screenHeight,
                onSelectPage = { target ->
                    scope.launch { pagerState.animateScrollToPage(target) }
                }
            )

            GlassDock(
                dockEntries = dockEntries,
                cfg = iconCfg,
                glassEnabled = glassEnabled,
                tier = perfTier,
                screenHeight = screenHeight,
                blurRadiusDp = effectiveDockBlur,
                tintAlpha = dockTintAlpha,
                tintDarkness = dockTintDark,
                rootView = rootView,
                onEmptySlotClick = { showSettings = true }
            )
        }
        }

        // Top edit-mode bar: + Page / Delete Empty Page / Done
        if (editingIcons && pagerState.currentPage >= 1 && dragSession == null && !showSettings && !showControlCenter) {
            val curHomeIdx = pagerState.currentPage - 1
            val canDeleteEmptyPage = curHomeIdx in normalizedPagesPkg.indices &&
                normalizedPagesPkg[curHomeIdx].isEmpty() &&
                normalizedPagesPkg.size > 1
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .zIndex(5f)
                    .padding(top = 42.dp, start = 16.dp, end = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(50))
                            .clickable {
                                val newPages = normalizedPagesPkg + listOf(emptyList())
                                saveHomePages(newPages)
                                pendingScrollToPagerPage = 1 + newPages.lastIndex
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "+ Page",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                    if (canDeleteEmptyPage) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFFFF3B30).copy(alpha = 0.80f))
                                .clickable {
                                    val updated = normalizedPagesPkg.toMutableList().apply {
                                        removeAt(curHomeIdx)
                                    }
                                    saveHomePages(updated)
                                    val targetPager = (1 + (curHomeIdx - 1).coerceAtLeast(0))
                                        .coerceAtMost(updated.size)
                                    pendingScrollToPagerPage = targetPager
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = "Remove Page",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.90f))
                        .clickable { editingIcons = false }
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "Done",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.Black
                    )
                }
            }
        }

        // Floating dragged icon following the finger across slots & pages.
        dragSession?.let { session ->
            val iconPx = with(density) { 64.dp.toPx() }
            Column(
                modifier = Modifier
                    .zIndex(20f)
                    .offset {
                        IntOffset(
                            (session.pointerRootPos.x - iconPx / 2f).roundToInt(),
                            (session.pointerRootPos.y - iconPx / 2f).roundToInt()
                        )
                    }
                    .graphicsLayer {
                        scaleX = 1.16f
                        scaleY = 1.16f
                        alpha = 0.95f
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AppIconImage(app = session.app, sizeDp = 60.dp, cfg = iconCfg)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = session.app.label,
                    fontSize = 11.sp,
                    color = Color.White,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Launcher's built-in Control Center (Version 0.8.0) is permanently disabled so HyperCC handles Control Center exclusively.

        // Icon long-press context menu: direct move to page / drag edit / remove / custom icon / settings.
        menuApp?.let { app ->
            val hasCustom = remember(app.packageName, customTick) {
                CustomIconStore.has(context, app.packageName)
            }
            val onHome = app.packageName in homePackageSet
            val currentPageIdx = normalizedPagesPkg.indexOfFirst { app.packageName in it }
            val canUninstall = remember(app.packageName) {
                app.packageName != context.packageName && runCatching {
                    val ai = context.packageManager.getApplicationInfo(app.packageName, 0)
                    (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
                        (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                }.getOrDefault(false)
            }
            IconContextMenu(
                app = app,
                cfg = iconCfg,
                glass = glassEnabled,
                hasCustom = hasCustom,
                isOnHome = onHome,
                canUninstall = canUninstall,
                pageCount = normalizedPagesPkg.size,
                currentPageIdx = currentPageIdx,
                onDismiss = { menuApp = null },
                onStartDragMode = {
                    editingIcons = true
                    menuApp = null
                },
                onMoveToPage = { targetHomePageIdx ->
                    val (updated, landedPage) = moveAppToTargetPage(
                        pages = normalizedPagesPkg,
                        pkg = app.packageName,
                        targetPageIdx = targetHomePageIdx,
                        targetSlot = null,
                        widgets = enabledWidgets,
                        validPackages = validAppPackages
                    )
                    saveHomePages(updated)
                    menuApp = null
                    pendingScrollToPagerPage = 1 + landedPage
                },
                onRemoveFromHome = {
                    val updated = normalizedPagesPkg.map { page ->
                        page.filter { it != app.packageName }
                    }
                    saveHomePages(updated)
                    menuApp = null
                },
                onAppInfo = {
                    menuApp = null
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", app.packageName, null)
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
                onUninstall = {
                    menuApp = null
                    runCatching {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_DELETE,
                                Uri.fromParts("package", app.packageName, null)
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
                onChangeIcon = {
                    pendingCustomPkg = app.packageName
                    menuApp = null
                    iconPicker.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                },
                onResetIcon = {
                    CustomIconStore.clear(context, app.packageName)
                    customTick++
                    menuApp = null
                },
                onOpenSettings = {
                    menuApp = null
                    showSettings = true
                }
            )
        }
    }
}

@Composable
private fun IconContextMenu(
    app: AppEntry,
    cfg: IconConfig,
    glass: Boolean,
    hasCustom: Boolean,
    isOnHome: Boolean,
    canUninstall: Boolean,
    pageCount: Int,
    currentPageIdx: Int,
    onDismiss: () -> Unit,
    onStartDragMode: () -> Unit,
    onMoveToPage: (Int) -> Unit,
    onRemoveFromHome: () -> Unit,
    onAppInfo: () -> Unit,
    onUninstall: () -> Unit,
    onChangeIcon: () -> Unit,
    onResetIcon: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    if (glass) Brush.verticalGradient(
                        listOf(
                            Color(0xFF2B3448).copy(alpha = 0.92f),
                            Color(0xFF171D2B).copy(alpha = 0.94f)
                        )
                    ) else Brush.verticalGradient(
                        listOf(Color(0xFFF2F2F7), Color(0xFFF2F2F7))
                    )
                )
                .then(
                    if (glass) {
                        Modifier.border(
                            1.dp, Color.White.copy(alpha = 0.35f),
                            RoundedCornerShape(24.dp)
                        )
                    } else {
                        Modifier
                    }
                )
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AppIconImage(app = app, sizeDp = 64.dp, cfg = cfg)
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = app.label,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (glass) Color.White else Color.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = if (isOnHome) "Move to Page (or long-press & drag)" else "Add to Home Page",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (glass) Color.White.copy(alpha = 0.78f) else Color(0xFF6E6E73),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(pageCount) { pIdx ->
                    val isCurrent = isOnHome && pIdx == currentPageIdx
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isCurrent) Color(0xFF007AFF)
                                else if (glass) Color.White.copy(alpha = 0.20f)
                                else Color.White
                            )
                            .clickable(enabled = !isCurrent) { onMoveToPage(pIdx) }
                            .padding(horizontal = 11.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Page ${pIdx + 1}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isCurrent || glass) Color.White else Color(0xFF1C1C1E)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (glass) Color(0xFF34C759).copy(alpha = 0.85f)
                            else Color(0xFF34C759)
                        )
                        .clickable { onMoveToPage(pageCount) }
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "+ New Page",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            if (isOnHome) {
                MenuRow("✋  Edit Home Screen (Drag Icons)", glass, onStartDragMode)
                MenuRow("➖  Remove from Home Screen", glass, onRemoveFromHome)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (glass) Color.White.copy(alpha = 0.18f) else Color.White)
                        .clickable { onAppInfo() }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "ℹ  App Info",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (glass) Color.White else Color(0xFF1C1C1E),
                        maxLines = 1
                    )
                }
                if (canUninstall) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFFF3B30).copy(alpha = if (glass) 0.78f else 0.90f))
                            .clickable { onUninstall() }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "🗑 Uninstall",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            MenuRow("🖼  Change Icon from Gallery", glass, onChangeIcon)
            if (hasCustom) {
                MenuRow("↩  Reset to Default Icon", glass, onResetIcon)
            }
            MenuRow("⚙  Launcher Settings", glass, onOpenSettings)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Done",
                fontSize = 15.sp,
                color = Color(0xFF007AFF),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onDismiss() }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun MenuRow(label: String, glass: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        fontSize = 15.sp,
        color = if (glass) Color.White else Color(0xFF1C1C1E),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (glass) Color.White.copy(alpha = 0.18f)
                else Color.White
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 13.dp)
    )
    Spacer(modifier = Modifier.height(8.dp))
}
