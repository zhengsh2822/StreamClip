package com.pisces312.streamclip.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.spring.FrameTicker
import com.pisces312.streamclip.ui.spring.SpringFrac
import com.pisces312.streamclip.ui.squircle.SquirclePath
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.ui.squircle.lc
import com.pisces312.streamclip.ui.squircle.textSizePx
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 胶囊导航（**统一组件**）。
 *
 * 顶部模块 tab 与底部悬浮导航**共用这一个 View**，只通过 [dragEnabled] 与
 * [Item.iconRes] 区分形态，因此胶囊、滑块、文字渐变、弹簧物理、按压反馈
 * 全部来自同一份实现，视觉与手感天然一致。
 *
 * ## 两种形态
 * | 用途 | 高度 | items | dragEnabled |
 * |---|---|---|---|
 * | 顶部模块 tab | 43dp | 纯文字 | `true`（按住可拖、松手吸附） |
 * | 底部悬浮导航 | 64dp | 图标 + 文字 | `false`（仅点击） |
 *
 * ## 视觉（两种形态完全相同）
 * - 白色胶囊 + 1px 纯白描边 + 环境阴影
 * - 选中滑块 `#2EAEAEB2`，**半径恒等于滑块高度一半**（永远是胶囊）
 * - 内容颜色按「滑块与该项的距离」连续插值（不是两态跳变）
 *
 * ## 物理（与全局设计规范一致）
 * - 弹簧 ζ≈0.74、240Hz 子步进、可打断改道（[SpringFrac]）
 * - 帧循环统一走 [FrameTicker]
 * - 按压缩放 0.88（仅拖动态）
 * - 果冻变形：0.3s 窗口平均加速度 → `scaleX=1+d, scaleY=1-d`
 *
 * ## 手势（[dragEnabled] = true 时）
 * ```
 * IDLE → DOWN(100ms 长按计时 + 速度追踪) → DRAG(slop 10dp, 抓取偏移)
 *      → UP: 长按未到=点击 / 拖动=吸附最近 + fling 1000dp/s 跨项
 *      → 纵向超 slop → CANCEL 回滚
 * ```
 */
class LcCapsuleNav @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    /** 导航项。[iconRes] 为 null 时只显示文字（顶部形态）。 */
    data class Item(val text: String, val iconRes: Int? = null)

    // ===================== 对外 API =====================

    var items: List<Item> = emptyList()
        set(value) {
            field = value
            selectedIndex = selectedIndex.coerceIn(0, (value.size - 1).coerceAtLeast(0))
            spring.set(selectedIndex.toFloat())
            // 必须在这里重算：Activity 重建时尺寸可能不变，onSizeChanged 不会再次回调，
            // 否则 itemWidth 仍基于旧 items，滑块会偏到相邻一格。
            if (width > 0 && value.isNotEmpty()) {
                itemWidth = (width - innerPad * 2f) / value.size
            }
            buildIcons()
            requestLayout()
            invalidate()
        }

    /** 是否允许按住拖动切换（顶部 tab = true，底部导航 = false）。 */
    var dragEnabled: Boolean = false

    /** 当前选中索引。 */
    var selectedIndex: Int = 0
        private set

    var onSelected: ((Int) -> Unit)? = null

    /** 选中指定项（弹簧滑动 + 触发回调）。 */
    fun select(index: Int) {
        val next = index.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        val changed = next != selectedIndex
        selectedIndex = next
        moveTo(next)
        if (changed) onSelected?.invoke(next)
    }

    /** 滑块动画到指定项，**不触发**回调（用于外部页面切换回写）。 */
    fun animateTo(index: Int) {
        val next = index.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        if (next == selectedIndex) return
        selectedIndex = next
        moveTo(next)
    }

    /** 静默选中（无动画、无回调），仅用于初始化。 */
    fun selectSilently(index: Int) {
        val next = index.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        selectedIndex = next
        spring.set(next.toFloat())
        pressDown = false
        pressStrength = 0f
        deviation = 0f
        invalidate()
    }

    // ===================== 尺寸（由 layout 高度决定） =====================

    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity
    private val innerPad = 3f.dp

    private var navHeight = 43f.dp
    private var thumbRadius = 0f

    // ===================== 画笔 =====================

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.lc(R.color.lc_nav_bg) }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.lc(R.color.lc_nav_stroke)
        style = Paint.Style.STROKE
        strokeWidth = 1f.dp
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.lc(R.color.lc_nav_thumb)
        style = Paint.Style.FILL
    }

    /** 文字画笔（两种形态共用，绘制时按形态切换字号）。 */
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.font_misans) ?: Typeface.DEFAULT
        textAlign = Paint.Align.CENTER
    }

    private val colorActive = context.lc(R.color.lc_blue)
    private val colorInactive = context.lc(R.color.lc_ink_muted)

    private val bgRect = RectF()
    private val thumbRect = RectF()
    private val bgPath = Path()
    private val thumbPath = Path()

    private var itemWidth = 0f
    private var contentTop = 0f
    private var iconSize = 24f.dp
    private val icons = mutableListOf<Drawable?>()

    // ===================== 弹簧（统一组件） =====================

    private val spring = SpringFrac(0f)

    private val ticker = FrameTicker { dt ->
        step(dt)
        invalidate()
        stillAnimating()
    }

    // ===================== 手势状态 =====================

    private enum class Phase { IDLE, DOWN, LONG_PRESS, DRAG }

    private var phase = Phase.IDLE
    private var pressedIndex = 0
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var longPressPosted = false

    private val longPressRunnable = Runnable {
        if (phase != Phase.DOWN) return@Runnable
        phase = Phase.LONG_PRESS
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        // 注意：这里**不要** select(pressedIndex)。
        // 否则滑块会先弹到"按下的标签"，拖动时又从那里重新开始，观感就是
        // "松开后才从抓取标签滑到放下标签"。长按只做触感提示，位置由拖动跟手决定。
    }

    private val sampleX = FloatArray(16)
    private val sampleT = LongArray(16)
    private var sampleCount = 0

    private var dragging = false
    private var dragFollow = 0f
    private var dragTarget = 0f
    private var grabOffset = 0f

    private var pressDown = false
    private var pressStrength = 0f

    private val histX = FloatArray(32)
    private val histT = LongArray(32)
    private var histCount = 0
    private var histHead = 0
    private var deviation = 0f

    // ===================== 常量（全局唯一，两种形态共用） =====================

    private val touchSlop = 10f * density
    private val longPressMs = 100L
    private val flingVelocity = 1000f * density
    private val velocityWindowNanos = 120_000_000L
    private val pressTau = 0.045f
    private val dragTau = 0.006f
    private val jellyWindowNanos = 300_000_000L
    private val jellyMax = 0.12f
    private val jellySens = 0.00007f / density
    private val jellyTau = 0.18f

    init {
        setWillNotDraw(false)
        isClickable = true
        isFocusable = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                // 圆角恒为高度一半 → 精确胶囊形状
                outline.setRoundRect(0, 0, view.width, view.height, view.height / 2f)
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            // 阴影加深：浅底上原来的 8% 阴影几乎看不见，胶囊和背景糊在一起
            elevation = 6f.dp
            outlineSpotShadowColor = context.lc(R.color.lc_nav_shadow_spot)
            outlineAmbientShadowColor = context.lc(R.color.lc_nav_shadow_ambient)
        }
        stateListAnimator = null
    }

    private fun buildIcons() {
        icons.clear()
        items.forEach { item ->
            val id = item.iconRes
            icons.add(if (id == null) null else ContextCompat.getDrawable(context, id)?.mutate())
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = resolveSize(0, widthMeasureSpec)
        val h = resolveSize(navHeight.toInt(), heightMeasureSpec)
        setMeasuredDimension(w, maxOf(h, 1))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        navHeight = h.toFloat()
        contentTop = 0f
        bgRect.set(0f, 0f, w.toFloat(), navHeight)
        // 圆角 = 高度一半 → 全胶囊
        SquirclePath.build(bgPath, bgRect, navHeight / 2f)
        // 滑块半径 = 滑块高度一半 → 全胶囊（永远与胶囊同一套形制）
        thumbRadius = (navHeight - innerPad * 2f) / 2f
        itemWidth = if (items.isEmpty()) w.toFloat() else (w - innerPad * 2f) / items.size
        // 图标固定 24dp（对齐青龙液态玻璃导航），不随高度缩放
    }

    private fun thumbRectFor(frac: Float): RectF {
        // 小胶囊填满 itemWidth，不额外内缩：
        // 之前的 ±1dp 内缩只作用于单侧，导致首末项到大胶囊边距 = innerPad+1dp(4dp)
        // 与上下间距 innerPad(3dp) 不一致，视觉上"右边距比上下宽"。
        // 钳位：弹簧 BOUNCY 允许过冲，越界时不能让几何量溢出大胶囊。
        val f = frac.coerceIn(0f, (items.size - 1).coerceAtLeast(0).toFloat())
        val left = innerPad + f * itemWidth
        val right = left + itemWidth
        thumbRect.set(left, innerPad, right, navHeight - innerPad)
        return thumbRect
    }

    private val currentFrac: Float get() = if (dragging) dragFollow else spring.value

    /** 拖拽时大胶囊的水平跟随偏移（px），松手后弹簧归零。 */
    private var navOffsetX = 0f

    /** 偏移目标：拖拽中按「滑块偏离当前项的程度」给最多 4dp，其余为 0。 */
    private val navOffsetTarget: Float
        get() = if (dragging) {
            (dragFollow - selectedIndex).coerceIn(-1f, 1f) * 6f.dp
        } else 0f

    // ===================== 绘制（两种形态共用同一段代码） =====================

    override fun onDraw(canvas: Canvas) {
        if (items.isEmpty() || itemWidth <= 0f) return
        val frac = currentFrac

        // 1) 白色胶囊 + 1px 纯白描边
        canvas.drawPath(bgPath, bgPaint)
        canvas.drawPath(bgPath, strokePaint)

        // 2) 选中滑块（全胶囊 + 按压 + 果冻）
        SquirclePath.build(thumbPath, thumbRectFor(frac), thumbRadius)
        val press = 1f - 0.12f * pressStrength
        val sx = (1f + deviation).coerceIn(0.7f, 1.3f) * press
        val sy = (1f - deviation).coerceIn(0.7f, 1.3f) * press
        val save = canvas.save()
        // 先裁剪到大胶囊再缩放：按压/果冻让滑块放大时也不会溢出圆角边界
        canvas.clipPath(bgPath)
        canvas.scale(sx, sy, thumbRect.centerX(), thumbRect.centerY())
        canvas.drawPath(thumbPath, thumbPaint)
        canvas.restore()

        // 3) 内容：有图标走「图标 + 文字」，否则纯文字
        val hasIcon = items.any { it.iconRes != null }
        if (hasIcon) drawIconItems(canvas, frac) else drawTextItems(canvas, frac)
    }

    /** 顶部形态：纯文字，颜色连续插值，超宽自动缩字号。 */
    private fun drawTextItems(canvas: Canvas, frac: Float) {
        // Canvas 绘制用 px（textSizePx 内部已乘 scaledDensity），字号取全局 Token
        val baseSize = context.textSizePx(R.dimen.text_body)
        val minSize = context.textSizePx(R.dimen.text_caption)
        val avail = itemWidth - 8f.dp
        textPaint.textAlign = Paint.Align.CENTER

        for (i in items.indices) {
            val d = abs(frac - i).coerceIn(0f, 1f)
            textPaint.color = lerpColor(colorActive, colorInactive, d)

            var label: CharSequence = items[i].text
            textPaint.textSize = baseSize
            var w = textPaint.measureText(label, 0, label.length)
            if (w > avail && avail > 0f) {
                val scaled = (baseSize * avail / w).coerceAtLeast(minSize)
                textPaint.textSize = scaled
                w = textPaint.measureText(label, 0, label.length)
                if (w > avail) {
                    label = TextUtils.ellipsize(label, textPaint, avail, TextUtils.TruncateAt.END)
                }
            }

            val fm = textPaint.fontMetrics
            val baseline = navHeight / 2f - (fm.ascent + fm.descent) / 2f
            val cx = bgRect.left + innerPad + itemWidth * i + itemWidth / 2f
            canvas.drawText(label, 0, label.length, cx, baseline, textPaint)
        }
    }

    /** 底部形态：图标在上、文字在下，颜色连续插值。 */
    private fun drawIconItems(canvas: Canvas, frac: Float) {
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = context.textSizePx(R.dimen.text_caption)
        val fm = textPaint.fontMetrics
        val gap = 4f.dp

        // 正确的垂直排版：先算出「图标 + 间距 + 文字」的总高，再整体居中。
        // 旧公式分别从中心往上/往下算图标中心与基线，两者会**重叠**，所以怎么调 gap 都显挤。
        val textHeight = textPaint.textSize * 1.18f
        val contentHeight = iconSize + gap + textHeight
        val contentTop = (navHeight - contentHeight) / 2f

        val iconCenterY = contentTop + iconSize / 2f
        val textBaseline = contentTop + iconSize + gap + textHeight / 2f -
            (fm.ascent + fm.descent) / 2f

        for (i in items.indices) {
            val d = abs(frac - i).coerceIn(0f, 1f)
            val color = lerpColor(colorActive, colorInactive, d)
            val cx = bgRect.left + innerPad + itemWidth * i + itemWidth / 2f

            icons.getOrNull(i)?.let { icon ->
                DrawableCompat.setTint(icon, color)
                val half = iconSize / 2f
                icon.setBounds(
                    (cx - half).roundToInt(),
                    (iconCenterY - half).roundToInt(),
                    (cx + half).roundToInt(),
                    (iconCenterY + half).roundToInt()
                )
                icon.draw(canvas)
            }

            textPaint.color = color
            canvas.drawText(items[i].text, cx, textBaseline, textPaint)
        }
    }

    private fun lerpColor(from: Int, to: Int, t: Float): Int {
        val tr = Color.red(from) + ((Color.red(to) - Color.red(from)) * t).toInt()
        val tg = Color.green(from) + ((Color.green(to) - Color.green(from)) * t).toInt()
        val tb = Color.blue(from) + ((Color.blue(to) - Color.blue(from)) * t).toInt()
        return Color.rgb(tr.coerceIn(0, 255), tg.coerceIn(0, 255), tb.coerceIn(0, 255))
    }

    // ===================== 触摸 =====================

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (items.isEmpty() || itemWidth <= 0f) return false
        if (!dragEnabled) return handleTapOnly(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetGesture()
                phase = Phase.DOWN
                downX = event.x
                downY = event.y
                pressedIndex = (event.x / itemWidth).toInt().coerceIn(0, items.size - 1)
                pressDown = true
                addSample(event.x, event.eventTime * 1_000_000L)
                if (!longPressPosted) {
                    longPressPosted = true
                    postDelayed(longPressRunnable, longPressMs)
                }
                pressIn()
                ticker.start()
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (phase == Phase.IDLE) return true
                val dx = event.x - downX
                val dy = event.y - downY
                addSample(event.x, event.eventTime * 1_000_000L)
                when (phase) {
                    Phase.DOWN -> {
                        if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                            if (abs(dy) > abs(dx)) {
                                rollback(notifyParent = true)
                                return false
                            }
                            enterDrag(event.x)
                            applyFinger(event.x)
                        }
                    }
                    Phase.LONG_PRESS -> if (abs(dx) > touchSlop) {
                        enterDrag(event.x)
                        applyFinger(event.x)
                    }
                    Phase.DRAG -> applyFinger(event.x)
                    Phase.IDLE -> {}
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (phase == Phase.IDLE) return true
                val vx = releaseVelocity()
                when (phase) {
                    Phase.LONG_PRESS -> select(pressedIndex)
                    Phase.DRAG -> {
                        val from = dragFollow
                        var next = from.roundToInt()
                        if (abs(vx) >= flingVelocity) next += if (vx > 0) 1 else -1
                        selectedIndex = next.coerceIn(0, items.size - 1)
                        // 关键：拖拽期间只更新 dragFollow，spring.value 还停在起始位置。
                        // 若不先接管，松手瞬间会先"跳回起点"再弹向目标 ——
                        // 这正是"松开后才从抓取标签滑到放下标签"的观感来源。
                        spring.set(from)
                        spring.to(selectedIndex.toFloat())
                        ticker.start()
                        onSelected?.invoke(selectedIndex)
                    }
                    Phase.DOWN -> select(pressedIndex)
                    Phase.IDLE -> {}
                }
                resetGesture()
                pressOut()
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (phase != Phase.IDLE) rollback(notifyParent = false)
                pressOut()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** 底部形态：仅点击。不参与拖动、长按、按压果冻（滑块只跟弹簧走）。 */
    private fun handleTapOnly(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downTime = android.os.SystemClock.elapsedRealtime()
                // 拦住外层 ViewPager：按住底部导航横滑不应翻页，也不应拖动滑块
                parent?.requestDisallowInterceptTouchEvent(true)
                // 仅整体轻微缩放作为按压反馈，不触碰滑块状态
                animate().scaleX(0.985f).scaleY(0.985f).setDuration(90).start()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                // 底部导航不支持按住拖拽：移动一律忽略
                return true
            }
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                animate().scaleX(1f).scaleY(1f).setDuration(220)
                    .setInterpolator(android.view.animation.OvershootInterpolator(1.5f))
                    .start()
                if (abs(event.x - downX) < 24f.dp) {
                    val idx = ((event.x - innerPad) / itemWidth).toInt()
                        .coerceIn(0, items.size - 1)
                    select(idx)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                return true
            }
        }
        return true
    }

    private fun enterDrag(x: Float) {
        removeLongPress()
        phase = Phase.DRAG
        dragging = true
        spring.cancel()
        dragFollow = spring.value
        grabOffset = dragFollow - ((x - innerPad) / itemWidth)
        dragTarget = dragFollow
        parent?.requestDisallowInterceptTouchEvent(true)
        ticker.start()
    }

    private fun applyFinger(x: Float) {
        val raw = (x - innerPad) / itemWidth + grabOffset
        val clamped = raw.coerceIn(0f, (items.size - 1).toFloat())
        // 磁性吸附：落在某个标签附近（< 0.18 格）时轻微咬合，
        // 这样"拖到目标标签"有明确落位感，松手后直接归位该标签。
        val nearest = clamped.roundToInt().toFloat()
        val dist = abs(clamped - nearest)
        dragTarget = if (dist < 0.18f) {
            clamped + (nearest - clamped) * (1f - dist / 0.18f) * 0.6f
        } else {
            clamped
        }
    }

    private fun rollback(notifyParent: Boolean) {
        val from = if (dragging) dragFollow else spring.value
        resetGesture()
        spring.set(from)
        spring.to(selectedIndex.toFloat(), inheritVelocity = false)
        ticker.start()
        invalidate()
        if (notifyParent) parent?.requestDisallowInterceptTouchEvent(false)
    }

    private fun resetGesture() {
        removeLongPress()
        phase = Phase.IDLE
        dragging = false
        pressDown = false
        sampleCount = 0
        parent?.requestDisallowInterceptTouchEvent(false)
    }

    private fun removeLongPress() {
        if (longPressPosted) {
            removeCallbacks(longPressRunnable)
            longPressPosted = false
        }
    }

    /** 按压弹性反馈：按下轻缩，松手 overshoot 回弹（两种形态通用）。 */
    private fun pressIn() {
        animate().cancel()
        animate().scaleX(0.972f).scaleY(0.972f).setDuration(90).start()
    }

    private fun pressOut() {
        animate().cancel()
        animate().scaleX(1f).scaleY(1f)
            .setDuration(240)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.6f))
            .start()
    }

    private fun moveTo(index: Int) {
        spring.to(index.toFloat())
        ticker.start()
    }

    // ===================== 速度采样 =====================

    private fun addSample(x: Float, tNanos: Long) {
        if (sampleCount >= sampleX.size) {
            System.arraycopy(sampleX, 1, sampleX, 0, sampleCount - 1)
            System.arraycopy(sampleT, 1, sampleT, 0, sampleCount - 1)
            sampleCount--
        }
        sampleX[sampleCount] = x
        sampleT[sampleCount] = tNanos
        sampleCount++

        val cutoff = tNanos - velocityWindowNanos
        var drop = 0
        while (drop < sampleCount - 1 && sampleT[drop] < cutoff) drop++
        if (drop > 0) {
            System.arraycopy(sampleX, drop, sampleX, 0, sampleCount - drop)
            System.arraycopy(sampleT, drop, sampleT, 0, sampleCount - drop)
            sampleCount -= drop
        }
    }

    private fun releaseVelocity(): Float {
        if (sampleCount < 2) return 0f
        val dt = (sampleT[sampleCount - 1] - sampleT[0]) / 1_000_000_000f
        if (dt <= 0f) return 0f
        return (sampleX[sampleCount - 1] - sampleX[0]) / dt
    }

    // ===================== 逐帧 =====================

    private fun stillAnimating(): Boolean =
        spring.isRunning || dragging || pressStrength > 0.001f || pressDown ||
            abs(deviation) > 0.0005f || abs(navOffsetX) > 0.3f

    private fun step(dt: Float) {
        spring.step(dt)

        val pressTarget = if (pressDown) 1f else 0f
        pressStrength += (pressTarget - pressStrength) * (1f - kotlin.math.exp(-dt / pressTau))

        if (dragging) {
            dragFollow += (dragTarget - dragFollow) * (1f - kotlin.math.exp(-dt / dragTau))
        }

        // 大胶囊跟随：拖拽时整块轻微平移，松手弹簧回中。
        // 必须用 View 的 translationX 而不是 canvas.translate：
        // 后者平移的是绘制内容，超出 View 自身 bounds 的部分会被裁掉（滑块右侧被切）。
        navOffsetX += (navOffsetTarget - navOffsetX) * (1f - kotlin.math.exp(-dt / 0.028f))
        translationX = navOffsetX

        // 果冻
        val samplePx = bgRect.left + innerPad + currentFrac * itemWidth
        pushHist(samplePx, android.os.SystemClock.elapsedRealtimeNanos())
        val raw = (averageAcceleration() * jellySens).coerceIn(-jellyMax, jellyMax)
        deviation += (raw - deviation) * minOf(dt / jellyTau, 1f)

        if (!spring.isRunning && !dragging && pressStrength < 0.001f &&
            abs(deviation) < 0.0005f && abs(navOffsetX) < 0.3f
        ) {
            pressStrength = 0f
            deviation = 0f
            navOffsetX = 0f
            histCount = 0
        }
    }

    private fun pushHist(x: Float, tNanos: Long) {
        histX[histHead] = x
        histT[histHead] = tNanos
        histHead = (histHead + 1) % histX.size
        if (histCount < histX.size) histCount++

        val oldestIdx = if (histCount < histX.size) 0 else histHead
        var dropped = 0
        while (histCount > 3 &&
            histT[(oldestIdx + dropped) % histX.size] < tNanos - jellyWindowNanos
        ) dropped++
        if (dropped > 0) {
            histHead = (histHead + dropped) % histX.size
            histCount -= dropped
        }
    }

    private fun histAt(i: Int): Int = ((histHead - histCount + i) + histX.size * 2) % histX.size

    private fun averageAcceleration(): Float {
        if (histCount < 3) return 0f
        var total = 0f
        var cnt = 0
        var prevV = Float.NaN
        var prevT = 0L
        for (i in 1 until histCount) {
            val a = histAt(i - 1)
            val b = histAt(i)
            val dt = (histT[b] - histT[a]) / 1_000_000_000f
            if (dt <= 0f) continue
            val v = (histX[b] - histX[a]) / dt
            val midT = (histT[b] + histT[a]) / 2
            if (!prevV.isNaN()) {
                val dd = (midT - prevT) / 1_000_000_000f
                if (dd > 0f) {
                    total += (v - prevV) / dd
                    cnt++
                }
            }
            prevV = v
            prevT = midT
        }
        return if (cnt == 0) 0f else total / cnt
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeLongPress()
        ticker.stop()
    }
}
