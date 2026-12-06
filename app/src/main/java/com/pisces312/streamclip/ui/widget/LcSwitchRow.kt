package com.pisces312.streamclip.ui.widget

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatTextView
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.ui.squircle.lc
import com.pisces312.streamclip.ui.squircle.use
import com.pisces312.streamclip.ui.squircle.textSizeSp

/**
 * 设置开关行：左侧标题 + 辅助说明，右侧晴空蓝渐变开关。
 *
 * 设计稿：
 * ```
 * <div class="px-4 py-3 flex items-center justify-between gap-3">
 *   <div>
 *     <div class="text-xs font-semibold text-slate-800">使用原视频所在目录</div>
 *     <div class="text-[11px] text-slate-400">输出到与原视频相同的文件夹</div>
 *   </div>
 *   <div class="toggle-track">...</div>
 * </div>
 * ```
 *
 * 多个 [LcSwitchRow] 放进 [LcCard] 并在行间插入 [LcDivider]，即构成设计规范要求的
 * 「Bento 分组卡」。
 */
class LcSwitchRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val textGroup = LinearLayout(context)
    private val titleView = AppCompatTextView(context)
    private val descView = AppCompatTextView(context)

    /** 晴空蓝渐变开关。 */
    val switch: LcSwitch = LcSwitch(context)

    /** 行标题。 */
    var label: CharSequence?
        get() = titleView.text
        set(value) { titleView.text = value }

    /** 辅助说明。 */
    var description: CharSequence?
        get() = descView.text
        set(value) {
            descView.text = value
            descView.visibility = if (value.isNullOrEmpty()) GONE else VISIBLE
        }

    init {
        val h = 16f.dp.toInt()
        val v = 12f.dp.toInt()
        setPadding(h, v, h, v)
        minimumHeight = 52f.dp.toInt()

        textGroup.orientation = LinearLayout.VERTICAL
        textGroup.gravity = Gravity.CENTER_VERTICAL
        val textLp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        textLp.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        textGroup.layoutParams = textLp

        titleView.apply {
            textSize = context.textSizeSp(R.dimen.text_body)
            setTextColor(context.lc(R.color.lc_ink_primary))
            typeface = android.graphics.Typeface.create(typeface, android.graphics.Typeface.BOLD)
            includeFontPadding = false
        }
        textGroup.addView(titleView)

        descView.apply {
            textSize = context.textSizeSp(R.dimen.text_caption)
            setTextColor(context.lc(R.color.lc_ink_muted))
            includeFontPadding = false
            visibility = GONE
        }
        textGroup.addView(descView)

        addView(textGroup)

        val switchLp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        switchLp.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        switch.layoutParams = switchLp
        addView(switch)

        context.obtainStyledAttributes(attrs, R.styleable.LcSwitchRow).use { ta ->
            label = ta.getString(R.styleable.LcSwitchRow_lcLabel)
            description = ta.getString(R.styleable.LcSwitchRow_lcDescription)
            switch.setChecked(ta.getBoolean(R.styleable.LcSwitchRow_lcChecked, false), animate = false)
        }
    }
}
