package com.pisces312.streamclip.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.spring.SpringSpec
import com.pisces312.streamclip.ui.spring.SpringValue
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.ui.squircle.lc
import kotlin.math.abs

/**
 * 晴空蓝渐变开关。
 *
 * 设计稿：`.toggle-track { 46×26, radius 999, bg #E2E8F0, padding 3 }
 * .toggle-track.active { linear-gradient(135deg,#2563EB,#0EA5E9) }
 * .toggle-thumb { 20×20 圆, #FFF, shadow 0 2px 6px rgba(15,23,42,.18),
 * transition transform .2s cubic-bezier(.34,1.56,.64,1) }`
 *
 * ## 手感
 * thumb 位移与轨道颜色由同一个弹簧进度驱动（[SpringSpec.BOUNCY]，带过冲），
 * 与 CSS `cubic-bezier(.34,1.56,.64,1)` 的过冲回弹一致；动画途中再次点击会连续打断。
 */
class LcSwitch @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val trackW = 46f.dp
    private val trackH = 26f.dp
    private val padding = 3f.dp
    private val thumbSize = 20f.dp
    private val trackRadius = trackH / 2f
    private val thumbRadius = thumbSize / 2f

    private val trackRect = RectF()
    private val thumbRect = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val colorOff = context.lc(R.color.lc_switch_off)
    private val colorOnStart = context.lc(R.color.lc_blue)
    private val colorOnEnd = context.lc(R.color.lc_sky)

    private var gradientShader: Shader? = null

    /** 开关进度：0 = 关，1 = 开（弹簧驱动，可过冲）。 */
    private val progress = SpringValue(0f) { invalidate() }

    /** 当前是否开启。 */
    var isChecked: Boolean = false
        private set

    /** 状态变化回调。 */
    var onCheckedChange: ((Boolean) -> Unit)? = null

    init {
        isClickable = true
        isFocusable = true
        thumbPaint.color = context.lc(R.color.lc_card)
        thumbShadowPaint.color = 0x2E0F172A
        thumbShadowPaint.maskFilter =
            android.graphics.BlurMaskFilter(3f.dp, android.graphics.BlurMaskFilter.Blur.NORMAL)
        setOnClickListener { toggle() }
    }

    /** 切换状态（带弹簧动画）。 */
    fun toggle() {
        setChecked(!isChecked, animate = true)
    }

    /**
     * 设置状态。
     *
     * @param animate  是否播放弹簧动画；动画途中调用会连续打断
     * @param notify   是否触发 [onCheckedChange]
     */
    fun setChecked(checked: Boolean, animate: Boolean = true, notify: Boolean = true) {
        if (isChecked == checked && !progress.isRunning) return
        isChecked = checked
        val target = if (checked) 1f else 0f
        if (animate) {
            progress.to(target, SpringSpec.BOUNCY)
        } else {
            progress.set(target)
        }
        if (notify) onCheckedChange?.invoke(checked)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(trackW.toInt(), widthMeasureSpec),
            resolveSize(trackH.toInt(), heightMeasureSpec)
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val left = (w - trackW) / 2f
        val top = (h - trackH) / 2f
        trackRect.set(left, top, left + trackW, top + trackH)
        gradientShader = LinearGradient(
            trackRect.left, trackRect.top, trackRect.right, trackRect.bottom,
            colorOnStart, colorOnEnd, Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val p = progress.value
        val clamped = p.coerceIn(0f, 1f)

        // ---- 轨道：关 = 云絮灰，开 = 晴空渐变；中间用 alpha 交叉淡化 ----
        trackPaint.shader = null
        trackPaint.color = colorOff
        canvas.drawRoundRect(trackRect, trackRadius, trackRadius, trackPaint)

        val shader = gradientShader
        if (shader != null && clamped > 0.001f) {
            trackPaint.shader = shader
            trackPaint.alpha = (255 * clamped).toInt()
            canvas.drawRoundRect(trackRect, trackRadius, trackRadius, trackPaint)
            trackPaint.alpha = 255
        }

        // ---- 滑块：随弹簧进度移动（允许过冲） ----
        val travel = trackW - padding * 2f - thumbSize
        val cx = trackRect.left + padding + thumbRadius + travel * p
        val cy = trackRect.centerY()
        thumbRect.set(cx - thumbRadius, cy - thumbRadius, cx + thumbRadius, cy + thumbRadius)

        canvas.drawCircle(cx, cy + 1f.dp, thumbRadius, thumbShadowPaint)
        canvas.drawCircle(cx, cy, thumbRadius, thumbPaint)
    }

    // ===================== 手势：点击 + 水平拖拽 =====================

    private val dragSlop by lazy { android.view.ViewConfiguration.get(context).scaledTouchSlop }
    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private var dragStartProgress = 0f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                dragging = false
                dragStartProgress = progress.value
                // 先不让父容器（ScrollView）抢事件，等判定方向后再说
                parent?.requestDisallowInterceptTouchEvent(true)
                progress.stop()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    val dx = abs(event.x - downX)
                    val dy = abs(event.y - downY)
                    // 垂直方向优先：让父容器接管滚动，否则整页滑不动（表现为"卡死"）
                    if (dy > dx && dy > dragSlop) {
                        parent?.requestDisallowInterceptTouchEvent(false)
                        return false
                    }
                    if (dx > dragSlop) dragging = true
                }
                if (dragging) {
                    val travel = trackW - padding * 2f - thumbSize
                    if (travel > 0f) {
                        progress.set((dragStartProgress + (event.x - downX) / travel).coerceIn(0f, 1f))
                    }
                    return true
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (dragging) {
                    // 拖拽结束：按松手位置吸附（过半即开）
                    setChecked(progress.value > 0.5f, animate = true)
                    dragging = false
                    return true
                }
                // 未拖动 → 当作点击（只在这里触发一次，避免双触发）
                performClick()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (dragging) setChecked(progress.value > 0.5f, animate = true)
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        progress.stop()
    }
}
