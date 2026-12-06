package com.pisces312.streamclip.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.pisces312.streamclip.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 自定义截取进度条
 * 显示 [ 和 ] 两个可拖动标记，支持点击跳转
 */
class TrimSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface OnRangeChangeListener {
        fun onRangeChanged(startSec: Int, endSec: Int, fromUser: Boolean, draggingEnd: Boolean)
    }

    private var listener: OnRangeChangeListener? = null
    private var isDragging = false

    // 视频总时长（秒）
    var durationSec: Int = 0
        set(value) {
            field = max(0, value)
            if (endSec > field) endSec = field
            if (startSec > endSec) startSec = endSec
            invalidate()
        }

    // 开始/结束时间（秒）
    var startSec: Int = 0
        private set
    var endSec: Int = 0
        private set

    // 圆形拖拽手柄（设计稿：白色圆点 + 柔和阴影）
    private val thumbRadius = dpToPx(11f)
    private val thumbShadowRadius = dpToPx(4f)
    private val thumbShadowDy = dpToPx(1.5f)
    private val trackHeight = dpToPx(4f)
    private val touchSlop = thumbRadius + dpToPx(10f)

    /**
     * 轨道左右内缩量 = 手柄半径 + 1dp（留给 1dp 描边）。
     *
     * 关键：轨道不能铺满 View 宽度。手柄圆心落在轨道端点上，若端点就在 View 边界，
     * 首秒 / 末秒的圆会有一半画到 View 外被裁掉（真机表现为"两端手柄各少一半"）。
     */
    private val thumbInset = thumbRadius + dpToPx(1f)

    // 颜色（跟随深浅色主题）
    private val trackBackgroundColor = ContextCompat.getColor(context, R.color.lc_inset)
    private val selectedTrackColor = ContextCompat.getColor(context, R.color.lc_blue)
    private val thumbFillColor = ContextCompat.getColor(context, R.color.white)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackRect = RectF()
    private val selectedRect = RectF()

    // 当前拖动的标记：0=无, 1=开始, 2=结束
    private var draggingMarker = 0

    init {
        // setShadowLayer 在硬件加速下会被忽略，这里开启软件层（View 很小，开销可忽略）
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        isClickable = true
    }

    fun setOnRangeChangeListener(l: OnRangeChangeListener?) {
        listener = l
    }

    fun setRange(start: Int, end: Int) {
        startSec = max(0, min(start, durationSec))
        endSec = max(startSec, min(end, durationSec))
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateRects()
    }

    private fun updateRects() {
        val centerY = height / 2f
        val trackTop = centerY - trackHeight / 2
        val trackBottom = centerY + trackHeight / 2

        // 轨道按手柄半径内缩，首尾手柄才能完整落在 View 内
        trackRect.set(
            trackStart(),
            trackTop,
            trackEnd(),
            trackBottom
        )

        if (durationSec > 0) {
            val startX = secToX(startSec)
            val endX = secToX(endSec)
            selectedRect.set(startX, trackTop, endX, trackBottom)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (durationSec <= 0) return

        updateRects()

        // 画背景轨道
        paint.color = trackBackgroundColor
        canvas.drawRoundRect(trackRect, trackHeight / 2, trackHeight / 2, paint)

        // 画选中区域
        paint.color = selectedTrackColor
        canvas.drawRoundRect(selectedRect, trackHeight / 2, trackHeight / 2, paint)

        // 画开始标记 [
        val startX = secToX(startSec)
        drawMarker(canvas, startX, true)

        // 画结束标记 ]
        val endX = secToX(endSec)
        drawMarker(canvas, endX, false)
    }

    private fun drawMarker(canvas: Canvas, x: Float, isStart: Boolean) {
        val cy = height / 2f

        // 白色圆形手柄 + 柔和投影（设计稿效果）
        paint.style = Paint.Style.FILL
        paint.color = thumbFillColor
        paint.setShadowLayer(thumbShadowRadius, 0f, thumbShadowDy, 0x38000000)
        canvas.drawCircle(x, cy, thumbRadius, paint)
        paint.clearShadowLayer()

        // 极淡描边，避免白圆在浅底上"糊掉"
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = dpToPx(1f)
        paint.color = 0x14000000
        canvas.drawCircle(x, cy, thumbRadius, paint)

        paint.style = Paint.Style.FILL
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.x
                val startX = secToX(startSec)
                val endX = secToX(endSec)

                // 判断是否点击了标记
                draggingMarker = when {
                    abs(x - startX) < touchSlop -> 1
                    abs(x - endX) < touchSlop -> 2
                    else -> 0
                }

                if (draggingMarker == 0) {
                    // 点击轨道，seek 到该位置
                    val sec = xToSec(x)
                    // 判断离哪个标记更近，移动那个标记
                    if (abs(sec - startSec) < abs(sec - endSec)) {
                        startSec = max(0, min(sec, endSec - 1))
                        draggingMarker = 1
                    } else {
                        endSec = max(startSec + 1, min(sec, durationSec))
                        draggingMarker = 2
                    }
                    notifyListener(true)
                    invalidate()
                }
                isDragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggingMarker == 0) return false
                val sec = xToSec(event.x)
                when (draggingMarker) {
                    1 -> startSec = max(0, min(sec, endSec - 1))
                    2 -> endSec = max(startSec + 1, min(sec, durationSec))
                }
                notifyListener(true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                draggingMarker = 0
                isDragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** 轨道左端点（含手柄半径内缩）。 */
    private fun trackStart(): Float = paddingLeft + thumbInset

    /** 轨道右端点（含手柄半径内缩）。 */
    private fun trackEnd(): Float = (width - paddingRight - thumbInset)
        .coerceAtLeast(paddingLeft + thumbInset)

    private fun secToX(sec: Int): Float {
        if (durationSec <= 0) return trackStart()
        val availableWidth = trackEnd() - trackStart()
        val ratio = sec.toFloat() / durationSec
        return trackStart() + ratio * availableWidth
    }

    private fun xToSec(x: Float): Int {
        if (durationSec <= 0) return 0
        val availableWidth = trackEnd() - trackStart()
        if (availableWidth <= 0f) return 0
        val ratio = ((x - trackStart()) / availableWidth).coerceIn(0f, 1f)
        return (ratio * durationSec).toInt()
    }

    private fun notifyListener(fromUser: Boolean) {
        listener?.onRangeChanged(startSec, endSec, fromUser, draggingMarker == 2)
    }

    private fun dpToPx(dp: Float): Float {
        return dp * resources.displayMetrics.density
    }
}
