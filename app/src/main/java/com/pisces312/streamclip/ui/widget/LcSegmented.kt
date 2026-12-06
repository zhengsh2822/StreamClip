package com.pisces312.streamclip.ui.widget

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatTextView
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.spring.SpringSpec
import com.pisces312.streamclip.ui.spring.SpringValue
import com.pisces312.streamclip.ui.squircle.LcTokens
import com.pisces312.streamclip.ui.squircle.applySquircle
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.ui.squircle.lc
import com.pisces312.streamclip.ui.squircle.raiseAbove
import com.pisces312.streamclip.ui.squircle.textSizeSp

/**
 * 浅底分段控制器：**默认态白底 + 选中态浅灰滑块 + 晴空蓝选中文字**，
 * 与顶部胶囊导航（[LcCapsuleNav]）同一套配色逻辑，深浅主题自动跟随。
 *
 * 设计稿：
 * ```
 * 轨道（默认态）：白（深色 #23262E，比画布亮一档）
 * 滑块（选中态）：浅灰（深色 #3D444F，比轨道再亮一档）
 * 选中文字：晴空蓝；未选中：雾岩灰
 * ```
 *
 * ## 手感
 * 滑块位置与宽度由弹簧驱动（[SpringSpec.SNAPPY]），切换带轻微过冲；
 * 连续快速切换时**动画可被打断**，滑块从当前位置直接转向新目标，不会跳变。
 *
 * ## 用法
 * ```kotlin
 * segmented.setItems(listOf("硬编码 · 极速省电", "软编码 · 极致画质"))
 * segmented.selectedIndex = 0
 * segmented.onSelected = { index -> /* ... */ }
 * ```
 */
class LcSegmented @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val slider = View(context)
    private val labelRow = LinearLayout(context)
    private val labels = mutableListOf<AppCompatTextView>()

    private var sliderX = SpringValue(0f) { v -> slider.translationX = v }
    private var sliderW = SpringValue(0f) { v ->
        val lp = slider.layoutParams
        val w = v.toInt().coerceAtLeast(0)
        if (lp != null && lp.width != w) {
            lp.width = w
            slider.layoutParams = lp
        }
    }

    private var initialized = false

    /** 当前选中项索引。 */
    var selectedIndex: Int = 0
        private set

    /** 选中变化回调。 */
    var onSelected: ((Int) -> Unit)? = null

    init {
        val pad = 4f.dp.toInt()
        setPadding(pad, pad, pad, pad)
        // 轨道 = 默认态：白底（深色比画布亮一档）+ 1px 描边 + 轻阴影，
        // 浅色主题下也能和 #F4F4F4 画布拉开层次（对齐顶部胶囊导航的浮起感）
        applySquircle(
            radius = LcTokens.RADIUS_INSET.dp,
            fillColor = context.lc(R.color.lc_segment_track),
            strokeColor = context.lc(R.color.lc_border),
            strokeWidth = 1f.dp,
            shadowColor = 0x140F172A,
            shadowBlur = 6f.dp,
            shadowDy = 1f.dp
        )

        // 滑块 = 选中态：浅灰（深色为比轨道亮一档的灰），与默认态清晰区分
        slider.layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT)
        slider.applySquircle(
            radius = LcTokens.RADIUS_INSET.dp - 2f.dp,
            fillColor = context.lc(R.color.lc_segment_thumb)
        )
        addView(slider)

        labelRow.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        labelRow.orientation = LinearLayout.HORIZONTAL
        // 关键：滑块带 1dp elevation，文字层必须抬到它之上，否则白色滑块会盖住文字
        labelRow.raiseAbove(2f.dp)
        addView(labelRow)
    }

    /** 设置分段项。 */
    fun setItems(items: List<CharSequence>) {
        labelRow.removeAllViews()
        labels.clear()
        items.forEachIndexed { index, text ->
            val tv = AppCompatTextView(context).apply {
                this.text = text
                textSize = context.textSizeSp(R.dimen.text_body)
                gravity = Gravity.CENTER
                isAllCaps = false
                includeFontPadding = false
                typeface = Typeface.create(typeface, Typeface.BOLD)
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener { select(index, animate = true) }
            }
            labels.add(tv)
            labelRow.addView(tv)
        }
        selectedIndex = selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        applyLabelColors()
        post { syncSlider(animate = false) }
    }

    /** 选中指定项。 */
    fun select(index: Int, animate: Boolean = true, notify: Boolean = true) {
        if (index !in labels.indices) return
        val changed = index != selectedIndex
        selectedIndex = index
        applyLabelColors()
        syncSlider(animate)
        if (changed && notify) onSelected?.invoke(index)
    }

    private fun applyLabelColors() {
        labels.forEachIndexed { i, tv ->
            tv.setTextColor(
                context.lc(if (i == selectedIndex) R.color.lc_blue else R.color.lc_ink_secondary)
            )
        }
    }

    private fun syncSlider(animate: Boolean) {
        val target = labels.getOrNull(selectedIndex) ?: return
        if (target.width <= 0) {
            post { syncSlider(animate) }
            return
        }
        val x = target.left.toFloat()
        val w = target.width.toFloat()
        if (!initialized || !animate) {
            initialized = true
            sliderX.set(x)
            sliderW.set(w)
        } else {
            sliderX.to(x, SpringSpec.SNAPPY)
            sliderW.to(w, SpringSpec.SNAPPY)
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed || !initialized) {
            post { syncSlider(animate = false) }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        sliderX.stop()
        sliderW.stop()
    }
}
