package com.example.hypercc

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.math.abs
import kotlin.math.max

/**
 * Satu panel (shade) yang terapung di atas skrin: tetingkap overlay + blur latar + animasi/seret.
 * Kandungan: Quick Settings, Notifications, atau kedua-duanya (mod satu panel).
 */
class PanelHost(
    private val svc: ControlCenterService, private val wm: WindowManager, initialKind: Int,
    private val backdrop: Bitmap? = null,
    private val startEditing: Boolean = false
) {

    var kind: Int = initialKind
        private set

    private val prefs = Prefs(svc)
    private val pal = Palette.build(svc, prefs)
    private val handler = Handler(Looper.getMainLooper())

    private val screenH: Int = if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.height()
    else svc.resources.displayMetrics.heightPixels
    private val statusH: Int
    private val navH: Int
    private val hyperFullScreen: Boolean = prefs.panelStyle == 1

    private var qs: QuickSettingsUi? = null
    private var notifs: NotificationsUi? = null
    private var scroller: ScrollView? = null
    private var contentSlot: LinearLayout? = null
    private var maxContentH = 0
    private var pageChanging = false

    // Blur: API 31+ uses GPU RenderEffect / window blur; API 30 (Android 11) uses fast StackBlur on scaled screenshot.
    private var currentBackdrop: Bitmap? = backdrop
    private val blurEnabled = prefs.blur > 0
    private val useBackdrop = blurEnabled && Build.VERSION.SDK_INT >= 30 && backdrop != null
    private val windowBlur: Boolean = blurEnabled && !useBackdrop &&
        Build.VERSION.SDK_INT >= 31 && runCatching { wm.isCrossWindowBlurEnabled }.getOrDefault(false)
    private var blurOk: Boolean = useBackdrop || windowBlur
    private var backdropView: ImageView? = null
    private val maxBlur = (prefs.blur / 100f * 150f).toInt()
    private val scrimMax: Float
        get() = if (blurOk) {
            if (hyperFullScreen) (if (pal.dark) .12f else .05f) else (if (pal.dark) .22f else .10f)
        } else (if (pal.dark) .58f else .36f)
    private val cardAlpha: Float
        get() = (prefs.opacity / 100f).let { if (blurOk) it else max(it, .88f) }

    private val root = DragRoot(svc)
    private val card = FrameLayout(svc)
    private lateinit var lp: WindowManager.LayoutParams

    private var cardH = 0
    private var ready = false
    private var progress = 0f
    private var anim: ValueAnimator? = null
    private var pending: (() -> Unit)? = null
    private var destroyed = false
    private var closeBase = 0f

    /** true semasa pengguna sedang menyeret panel. */
    var dragging = false
        private set

    private val tick = object : Runnable {
        override fun run() {
            val active = qs ?: return
            active.refresh()
            handler.postDelayed(this, 1000)
        }
    }

    init {
        val res = svc.resources
        val id = res.getIdentifier("status_bar_height", "dimen", "android")
        statusH = if (id > 0) res.getDimensionPixelSize(id) else 28.dp
        val navId = res.getIdentifier("navigation_bar_height", "dimen", "android")
        navH = if (navId > 0) res.getDimensionPixelSize(navId) else 24.dp

        val handleH = if (hyperFullScreen) 18.dp else 30.dp
        maxContentH = if (hyperFullScreen) screenH - statusH - navH - 22.dp
            else (screenH * 0.92f).toInt() - statusH - 10.dp - 6.dp - handleH
        val outer = LinearLayout(svc).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(if (hyperFullScreen) 10.dp else 16.dp,
                statusH + if (hyperFullScreen) 8.dp else 10.dp,
                if (hyperFullScreen) 10.dp else 16.dp,
                if (hyperFullScreen) navH else 6.dp)
        }
        val content = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL }
        contentSlot = content
        outer.addView(content, if (hyperFullScreen) LinearLayout.LayoutParams(-1, 0, 1f)
            else LinearLayout.LayoutParams(-1, -2))
        renderPanelContent()

        // HyperOS fills the display; retain only a compact bottom gesture indicator.
        val handle = FrameLayout(svc)
        handle.addView(View(svc).apply {
            background = rounded(withAlpha(if (hyperFullScreen) android.graphics.Color.WHITE else pal.onVariant, .65f), 2.dpf)
        }, FrameLayout.LayoutParams(if (hyperFullScreen) 58.dp else 36.dp, 4.dp, Gravity.CENTER))
        outer.addView(handle, LinearLayout.LayoutParams(-1, handleH))

        card.background = panelCardBg()
        card.addView(outer, FrameLayout.LayoutParams(-1, if (hyperFullScreen) -1 else -2))
        if (useBackdrop && backdrop != null) {
            installBackdropView(backdrop, progress)
        }
        root.addView(card, FrameLayout.LayoutParams(-1, if (hyperFullScreen) -1 else -2, Gravity.TOP))
        card.visibility = View.INVISIBLE

        card.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val h = bottom - top
            if (h > 0) {
                cardH = h
                if (!ready) { ready = true; card.visibility = View.VISIBLE }
                applyProgress(progress)
                pending?.let { pending = null; it() }
            }
        }
    }

    private fun panelCardBg(): android.graphics.drawable.Drawable {
        if (hyperFullScreen) {
            if (blurOk) {
                val frac = ((prefs.opacity - 40).coerceIn(0, 60) / 60f)
                val veilAlpha = if (pal.dark) 0.08f + frac * 0.24f else 0.08f + frac * 0.22f
                val veilBase = if (pal.dark) 0xFF0A0C12.toInt() else 0xFFF4F6FA.toInt()
                return rounded(withAlpha(veilBase, veilAlpha), 0f)
            }
            return rounded(withAlpha(pal.surface, max(cardAlpha, .90f)), 0f)
        }
        return cornerShape(withAlpha(pal.surface, cardAlpha), 0f, 0f, 32.dpf, 32.dpf)
    }

    fun applyBackdrop(bmp: Bitmap) {
        if (destroyed || prefs.blur <= 0) {
            runCatching { bmp.recycle() }
            return
        }
        blurOk = true
        card.background = panelCardBg()
        installBackdropView(bmp, progress)
    }

    private fun installBackdropView(rawBmp: Bitmap, initialAlpha: Float) {
        val displayBmp = if (Build.VERSION.SDK_INT >= 31) {
            rawBmp
        } else {
            val r1 = (prefs.blur / 100f * 20f).toInt().coerceIn(2, 20)
            val r2 = (prefs.blur / 100f * 14f).toInt().coerceIn(1, 14)
            val firstPass = fastStackBlur(rawBmp, r1)
            if (r2 >= 2) fastStackBlur(firstPass, r2) else firstPass
        }
        if (displayBmp !== currentBackdrop) {
            currentBackdrop?.let { old -> if (old !== rawBmp) runCatching { old.recycle() } }
            currentBackdrop = displayBmp
        }
        val iv = backdropView ?: ImageView(svc).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            scaleX = 1.04f
            scaleY = 1.04f
            backdropView = this
            root.addView(this, 0, FrameLayout.LayoutParams(-1, -1))
        }
        iv.setImageBitmap(displayBmp)
        if (Build.VERSION.SDK_INT >= 31) {
            val r = (prefs.blur / 100f * 60f).coerceAtLeast(1f)
            iv.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP))
        }
        iv.alpha = initialAlpha
        root.setBackgroundColor(Color.argb((progress * scrimMax * 255f).toInt(), 0, 0, 0))
    }

    private fun renderPanelContent() {
        val slot = contentSlot ?: return
        qs?.dispose()
        notifs?.dispose()
        qs = null
        notifs = null
        scroller = null
        slot.removeAllViews()

        val switchToNotif: (() -> Unit)? = if (!prefs.singlePanel) ({ switchPage(ControlCenterService.NOTIF, 1) }) else null
        val switchToQs: (() -> Unit)? = if (!prefs.singlePanel) ({ switchPage(ControlCenterService.QS, -1) }) else null

        when (kind) {
            ControlCenterService.QS -> {
                val q = QuickSettingsUi(svc, pal, prefs, svc.tiles, startEditing, switchToNotif)
                qs = q
                val sv = panelScroller(maxContentH)
                sv.addView(q.view, ViewGroup.LayoutParams(-1, -2))
                slot.addView(sv, LinearLayout.LayoutParams(-1, if (hyperFullScreen) -1 else -2))
                scroller = sv
            }
            ControlCenterService.NOTIF -> {
                val n = NotificationsUi(svc, pal, prefs, switchToQs)
                notifs = n
                slot.addView(n.header)
                val sv = panelScroller(maxContentH - 72.dp)
                sv.addView(n.listView, ViewGroup.LayoutParams(-1, -2))
                slot.addView(sv, LinearLayout.LayoutParams(-1, if (hyperFullScreen) 0 else -2).apply {
                    if (hyperFullScreen) weight = 1f
                })
                scroller = sv
            }
            else -> {
                val q = QuickSettingsUi(svc, pal, prefs, svc.tiles, startEditing)
                val n = NotificationsUi(svc, pal, prefs)
                qs = q
                notifs = n
                val inner = LinearLayout(svc).apply { orientation = LinearLayout.VERTICAL }
                inner.addView(q.view, LinearLayout.LayoutParams(-1, -2))
                inner.addView(n.header, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 20.dp })
                inner.addView(n.listView, LinearLayout.LayoutParams(-1, -2))
                val sv = panelScroller(maxContentH)
                sv.addView(inner, ViewGroup.LayoutParams(-1, -2))
                slot.addView(sv, LinearLayout.LayoutParams(-1, if (hyperFullScreen) -1 else -2))
                scroller = sv
            }
        }
    }


    private fun panelScroller(maxHeight: Int): ScrollView = if (hyperFullScreen) {
        ScrollView(svc).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            isFillViewport = true
        }
    } else MaxHeightScrollView(svc, maxHeight)

    @Suppress("DEPRECATION")
    fun attach(): Boolean {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
        if (windowBlur) flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT
        )
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (runCatching { wm.addView(root, lp) }.isFailure) { destroyed = true; return false }
        qs?.refresh()
        notifs?.start()
        if (qs != null) handler.postDelayed(tick, 1000)
        return true
    }

    // ---------- Seret & animasi ----------

    /** Dipanggil semasa jari menyeret dari tepi atas. [dy] = jarak seret ke bawah dalam px. */
    fun drag(dy: Float) {
        dragging = true
        val span = if (cardH > 0) cardH * 0.45f else screenH * 0.3f
        applyProgress(dy / span)
    }

    fun release(vy: Float, cancelled: Boolean) {
        dragging = false
        val open = when {
            // Sistem (status bar) boleh "mencuri" sentuhan dan hantar CANCEL selepas gerak leret ke bawah sudah
            // bermula. Itu tetap niat membuka panel, jadi buka (bukan tutup).
            cancelled -> true
            vy > 400.dp -> true
            vy < -600.dp -> false
            else -> progress > 0.25f
        }
        if (open) open() else close(true)
    }

    fun open() = whenReady { animateTo(1f, null) }

    /** Tunjuk panel terus (tanpa animasi), dipakai bila panel dibuka semula selepas tukar tema/warna. */
    fun showNow() = whenReady { applyProgress(1f) }

    /** Leret mendatar menukar halaman QS/Notifications tanpa menutup shade. */
    private fun switchPage(targetKind: Int, direction: Int) {
        if (destroyed || pageChanging || kind == ControlCenterService.BOTH || targetKind == kind) return
        pageChanging = true
        dragging = true
        val width = root.width.takeIf { it > 0 } ?: svc.resources.displayMetrics.widthPixels
        card.animate().cancel()
        card.animate()
            .translationX(direction * width.toFloat())
            .setDuration(155)
            .withEndAction {
                kind = targetKind
                renderPanelContent()
                qs?.refresh()
                notifs?.start()
                handler.removeCallbacks(tick)
                if (qs != null) handler.postDelayed(tick, 1000)
                card.translationX = -direction * width.toFloat()
                card.requestLayout()
                card.post {
                    card.animate()
                        .translationX(0f)
                        .setDuration(205)
                        .withEndAction {
                            pageChanging = false
                            dragging = false
                        }
                        .start()
                }
            }
            .start()
    }

    fun close(animate: Boolean = true) {
        if (destroyed) return
        if (!animate || !ready) { destroy(); return }
        animateTo(0f) { destroy() }
    }

    private fun whenReady(block: () -> Unit) { if (ready) block() else pending = block }

    private fun animateTo(target: Float, end: (() -> Unit)?) {
        anim?.cancel()
        val from = progress
        if (from == target) { end?.invoke(); return }
        anim = ValueAnimator.ofFloat(from, target).apply {
            duration = (320 * abs(target - from)).toLong().coerceIn(140L, 320L)
            interpolator = if (target >= 1f) DecelerateInterpolator(1.7f) else AccelerateDecelerateInterpolator()
            addUpdateListener { applyProgress(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(a: Animator) { cancelled = true }
                override fun onAnimationEnd(a: Animator) { if (!cancelled) end?.invoke() }
            })
            start()
        }
    }

    private fun applyProgress(p: Float) {
        progress = p.coerceIn(0f, 1f)
        if (!ready) return
        card.translationY = -(1f - progress) * cardH
        root.setBackgroundColor(Color.argb((progress * scrimMax * 255f).toInt(), 0, 0, 0))
        backdropView?.alpha = progress
        if (windowBlur) {
            val r = ((progress * maxBlur).toInt() / 4) * 4
            if (r != lp.blurBehindRadius) {
                lp.blurBehindRadius = r
                runCatching { wm.updateViewLayout(root, lp) }
            }
        }
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        anim?.cancel()
        handler.removeCallbacksAndMessages(null)
        qs?.dispose()
        notifs?.dispose()
        runCatching { wm.removeViewImmediate(root) }
        backdropView?.setImageDrawable(null)
        val prevBackdrop = currentBackdrop
        currentBackdrop = null
        prevBackdrop?.let { runCatching { it.recycle() } }
        backdrop?.let { b -> if (b !== prevBackdrop) runCatching { b.recycle() } }
        svc.onPanelClosed(this)
    }

    /** Akar tetingkap: tutup menegak, dan tukar halaman dengan leretan mendatar. */
    private inner class DragRoot(ctx: Context) : FrameLayout(ctx) {
        private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var closing = false
        private var horizontal = false
        private var downOnNotificationCard = false
        private var downOnSlider = false
        private var tracker: VelocityTracker? = null

        private fun canStartClose(e: MotionEvent): Boolean {
            if (downOnSlider) return false
            val up = downY - e.rawY
            val dx = abs(downX - e.rawX)
            if (qs?.isEditing == true || qs?.isShowingDetails == true) return false
            val activeScroll = qs?.activeScroller ?: scroller
            // Jangan tutup semasa senarai masih boleh ditatal ke bawah; tutup apabila di hujung kandungan.
            return up > slop && up > dx && !(activeScroll?.canScrollVertically(1) ?: false)
        }

        private fun isDownOnView(rawX: Float, rawY: Float, match: (View) -> Boolean): Boolean {
            fun contains(v: View): Boolean {
                if (match(v)) {
                    val location = IntArray(2)
                    v.getLocationOnScreen(location)
                    return rawX >= location[0] && rawX <= location[0] + v.width &&
                        rawY >= location[1] && rawY <= location[1] + v.height
                }
                if (v is ViewGroup) {
                    for (i in v.childCount - 1 downTo 0) {
                        if (contains(v.getChildAt(i))) return true
                    }
                }
                return false
            }
            return contains(card)
        }

        private fun canStartHorizontal(e: MotionEvent): Boolean {
            if (downOnSlider || downOnNotificationCard) return false
            if (kind == ControlCenterService.BOTH || qs?.isEditing == true || qs?.isShowingDetails == true) return false
            val dx = e.rawX - downX
            val dy = e.rawY - downY
            return abs(dx) > slop * 1.25f && abs(dx) > abs(dy) * 1.35f
        }

        private fun beginHorizontal(e: MotionEvent) {
            horizontal = true
            dragging = true
            card.animate().cancel()
            tracker?.recycle()
            tracker = VelocityTracker.obtain().also { it.addMovement(e) }
            parent?.requestDisallowInterceptTouchEvent(true)
        }

        private fun startClose(e: MotionEvent) {
            closing = true
            dragging = true
            anim?.cancel()
            closeBase = e.rawY
            tracker?.recycle()
            tracker = VelocityTracker.obtain().also { it.addMovement(e) }
            parent?.requestDisallowInterceptTouchEvent(true)
        }

        private fun finishClose(up: Boolean) {
            tracker?.computeCurrentVelocity(1000)
            val vy = tracker?.yVelocity ?: 0f
            tracker?.recycle(); tracker = null
            closing = false
            dragging = false
            val shouldClose = when {
                !up -> progress < 0.5f
                vy < -600.dp -> true
                vy > 600.dp -> false
                else -> progress < 0.65f
            }
            if (shouldClose) close(true) else open()
        }

        private fun finishHorizontal(up: Boolean) {
            tracker?.computeCurrentVelocity(1000)
            val vx = tracker?.xVelocity ?: 0f
            tracker?.recycle(); tracker = null
            horizontal = false
            dragging = false
            val dx = (lastTouchX - downX)
            val threshold = max(72.dp.toFloat(), root.width * 0.18f)
            val accepted = up && (abs(dx) >= threshold || (abs(vx) >= 650.dp && abs(dx) > slop))
            val direction = if (dx < 0) -1 else 1
            val target = when {
                accepted && kind == ControlCenterService.QS && direction > 0 -> ControlCenterService.NOTIF
                accepted && kind == ControlCenterService.NOTIF && direction < 0 -> ControlCenterService.QS
                else -> null
            }
            if (target != null) switchPage(target, direction)
            else card.animate().translationX(0f).setDuration(170).start()
        }

        private var lastTouchX = 0f

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    lastTouchX = e.rawX
                    closing = false
                    horizontal = false
                    downOnNotificationCard = isDownOnView(e.rawX, e.rawY) { it is SwipeCard }
                    downOnSlider = isDownOnView(e.rawX, e.rawY) { it is M3Slider || it is M3VerticalSlider }
                }
                MotionEvent.ACTION_MOVE -> {
                    lastTouchX = e.rawX
                    if (!closing && !horizontal && canStartHorizontal(e)) {
                        beginHorizontal(e)
                        return true
                    }
                    if (!closing && !horizontal && canStartClose(e)) {
                        startClose(e)
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    downOnNotificationCard = false
                    downOnSlider = false
                }
            }
            return false
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    lastTouchX = e.rawX
                    closing = false
                    horizontal = false
                }
                MotionEvent.ACTION_MOVE -> {
                    lastTouchX = e.rawX
                    if (!closing && !horizontal && canStartHorizontal(e)) beginHorizontal(e)
                    if (!closing && !horizontal && canStartClose(e)) startClose(e)
                    if (horizontal) {
                        tracker?.addMovement(e)
                        val dx = e.rawX - downX
                        card.translationX = (dx * 0.72f).coerceIn(-root.width * 0.72f, root.width * 0.72f)
                    } else if (closing) {
                        tracker?.addMovement(e)
                        applyProgress(1f - (closeBase - e.rawY) / max(cardH, 1))
                    }
                }
                MotionEvent.ACTION_UP -> {
                    lastTouchX = e.rawX
                    tracker?.addMovement(e)
                    if (horizontal) finishHorizontal(true)
                    else if (closing) finishClose(true)
                    else if (e.y > card.bottom + card.translationY && abs(e.rawY - downY) < slop * 2) close(true)
                    downOnNotificationCard = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    lastTouchX = e.rawX
                    tracker?.addMovement(e)
                    if (horizontal) finishHorizontal(false)
                    else if (closing) finishClose(false)
                    downOnNotificationCard = false
                }
            }
            return true
        }
    }

    /** Fast Kotlin StackBlur for Android 11 (API 30) where RenderEffect is unavailable. */
    private fun fastStackBlur(sentBitmap: Bitmap, radius: Int): Bitmap {
        val bitmap = sentBitmap.copy(Bitmap.Config.ARGB_8888, true)
        if (radius < 1) return bitmap
        val w = bitmap.width
        val h = bitmap.height
        val pix = IntArray(w * h)
        bitmap.getPixels(pix, 0, w, 0, 0, w, h)
        val wm = w - 1
        val hm = h - 1
        val wh = w * h
        val div = radius + radius + 1
        val r = IntArray(wh)
        val g = IntArray(wh)
        val b = IntArray(wh)
        var rsum: Int; var gsum: Int; var bsum: Int
        var x: Int; var y: Int; var i: Int; var p: Int; var yp: Int; var yi: Int; var yw: Int
        val vmin = IntArray(max(w, h))
        var divsum = (div + 1) shr 1
        divsum *= divsum
        val dv = IntArray(256 * divsum)
        i = 0
        while (i < 256 * divsum) { dv[i] = i / divsum; i++ }
        yi = 0; yw = 0
        val stack = Array(div) { IntArray(3) }
        var stackpointer: Int; var stackstart: Int
        var sir: IntArray; var rbs: Int
        val r1 = radius + 1
        var routsum: Int; var goutsum: Int; var boutsum: Int
        var rinsum: Int; var ginsum: Int; var binsum: Int

        y = 0
        while (y < h) {
            rinsum = 0; ginsum = 0; binsum = 0; routsum = 0; goutsum = 0; boutsum = 0; rsum = 0; gsum = 0; bsum = 0
            i = -radius
            while (i <= radius) {
                p = pix[yi + minOf(wm, maxOf(i, 0))]
                sir = stack[i + radius]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                rbs = r1 - abs(i)
                rsum += sir[0] * rbs; gsum += sir[1] * rbs; bsum += sir[2] * rbs
                if (i > 0) { rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2] }
                else { routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2] }
                i++
            }
            stackpointer = radius
            x = 0
            while (x < w) {
                r[yi] = dv[rsum]; g[yi] = dv[gsum]; b[yi] = dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (y == 0) vmin[x] = minOf(x + radius + 1, wm)
                p = pix[yw + vmin[x]]
                sir[0] = (p and 0xff0000) shr 16; sir[1] = (p and 0x00ff00) shr 8; sir[2] = p and 0x0000ff
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer % div]
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2]
                yi++; x++
            }
            yw += w; y++
        }
        x = 0
        while (x < w) {
            rinsum = 0; ginsum = 0; binsum = 0; routsum = 0; goutsum = 0; boutsum = 0; rsum = 0; gsum = 0; bsum = 0
            yp = -radius * w
            i = -radius
            while (i <= radius) {
                yi = maxOf(0, yp) + x
                sir = stack[i + radius]
                sir[0] = r[yi]; sir[1] = g[yi]; sir[2] = b[yi]
                rbs = r1 - abs(i)
                rsum += r[yi] * rbs; gsum += g[yi] * rbs; bsum += b[yi] * rbs
                if (i > 0) { rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2] }
                else { routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2] }
                if (i < hm) yp += w
                i++
            }
            yi = x; stackpointer = radius
            y = 0
            while (y < h) {
                pix[yi] = (-0x1000000 and pix[yi]) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                stackstart = stackpointer - radius + div
                sir = stack[stackstart % div]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (x == 0) vmin[y] = minOf(y + r1, hm) * w
                p = x + vmin[y]
                sir[0] = r[p]; sir[1] = g[p]; sir[2] = b[p]
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                sir = stack[stackpointer]
                routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                rinsum -= sir[0]; ginsum -= sir[1]; binsum -= sir[2]
                yi += w; y++
            }
            x++
        }
        bitmap.setPixels(pix, 0, w, 0, 0, w, h)
        return bitmap
    }
}
