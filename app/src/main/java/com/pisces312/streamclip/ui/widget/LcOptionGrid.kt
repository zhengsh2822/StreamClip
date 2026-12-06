package com.pisces312.streamclip.ui.widget

import android.content.Context
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.Gravity
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatTextView
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.squircle.LcTokens
import com.pisces312.streamclip.ui.squircle.SquircleDrawable
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.ui.squircle.lc
import com.pisces312.streamclip.ui.squircle.textSizeSp

/**
 * N 格直选胶囊组。
 *
 * 设计稿（提取音频页导出格式）：
 * ```
 * .grid-cols-4.gap-2
 *   button.active { bg-blue-600 text-white shadow-sm rounded-xl }
 *   button        { bg-[#EEF2F8] text-slate-600 rounded-xl }
 * ```
 *
 * 与 [LcSegmented] 的区别：本组件是**多格直选**（选中项为实心晴空蓝），
 * [LcSegmented] 是**分段滑块**（选中项为纯白浮层卡）。两者按场景选用。
 *
 * ## 用法
 * ```kotlin
 * formatGrid.setOptions(listOf("AAC", "MP3", "FLAC", "WAV"))
 * formatGrid.selectedIndex = 0
 * formatGrid.onSelected = { index -> /* ... */ }
 * ```
 */
class LcOptionGrid @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val items = mutableListOf<AppCompatTextView>()

    /** 当前选中项索引。 */
    var selectedIndex: Int = 0
        private set

    /** 选中变化回调。 */
    var onSelected: ((Int) -> Unit)? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    /** 设置选项。 */
    fun setOptions(options: List<CharSequence>) {
        removeAllViews()
        items.clear()
        options.forEachIndexed { index, text ->
            val tv = AppCompatTextView(context).apply {
                this.text = text
                textSize = context.textSizeSp(R.dimen.text_body)
                gravity = Gravity.CENTER
                isAllCaps = false
                includeFontPadding = false
                typeface = Typeface.create(typeface, Typeface.BOLD)
                maxLines = 1
                val h = 8f.dp.toInt()
                setPadding(h, 0, h, 0)
                minHeight = 40f.dp.toInt()
                layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (index > 0) marginStart = 8f.dp.toInt()
                }
                isClickable = true
                isFocusable = true
                setOnClickListener { select(index) }
            }
            items.add(tv)
            addView(tv)
        }
        selectedIndex = selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
        applyStyles()
    }

    /** 选中指定项。 */
    fun select(index: Int, notify: Boolean = true) {
        if (index !in items.indices) return
        val changed = index != selectedIndex
        selectedIndex = index
        applyStyles()
        if (changed && notify) onSelected?.invoke(index)
    }

    private fun applyStyles() {
        items.forEachIndexed { i, tv ->
            val active = i == selectedIndex
            tv.setTextColor(
                context.lc(if (active) R.color.lc_ink_on_accent else R.color.lc_ink_secondary)
            )
            tv.background = SquircleDrawable(
                context.lc(if (active) R.color.lc_blue else R.color.lc_inset),
                LcTokens.RADIUS_INSET.dp
            )
        }
    }
}
