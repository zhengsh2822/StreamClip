package com.pisces312.streamclip.ui.widget

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.view.isVisible
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.squircle.SquircleDrawable
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.ui.squircle.lc
import com.pisces312.streamclip.ui.squircle.use
import com.pisces312.streamclip.ui.squircle.textSizeSp

/**
 * 紧凑分组参数行。
 *
 * 设计稿：
 * ```
 * <button class="w-full px-4 py-3 flex items-center justify-between">
 *   <span class="text-xs font-semibold text-slate-700">编码器</span>
 *   <span class="w-4 h-4 rounded-full bg-slate-100 text-slate-400 text-[10px]">i</span>
 *   <span class="text-xs font-medium text-blue-600 bg-blue-50/80 px-2.5 py-0.5 rounded-lg">H.265 硬件</span>
 *   <i data-lucide="chevron-right" class="w-3.5 h-3.5 text-slate-300"></i>
 * </button>
 * ```
 *
 * 多个 [LcParamRow] 放进 [LcCard] 并在行间插入 [LcDivider]，
 * 即构成设计规范要求的「紧凑分组参数列表」。
 *
 * ## 用法
 * ```xml
 * <com.pisces312.streamclip.ui.widget.LcParamRow
 *     android:id="@+id/rowEncoder"
 *     android:layout_width="match_parent"
 *     android:layout_height="wrap_content"
 *     app:lcLabel="编码器"
 *     app:lcValue="H.265 硬件"
 *     app:lcShowInfo="true" />
 * ```
 */
class LcParamRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val leftGroup = LinearLayout(context)
    private val rightGroup = LinearLayout(context)

    private val labelView = AppCompatTextView(context)
    private val infoView = AppCompatTextView(context)
    private val hintView = AppCompatTextView(context)
    private val iconView = ImageView(context)
    private val valueChip = LcChip(context).apply {
        // 值胶囊已移到标题行（与副标题分行），不再受副标题挤压，可显示完整文案。
        // 仅保留单行约束（换行会破坏胶囊形态），超长兜底用省略号。
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val chevron = ImageView(context)

    /** 左侧语义图标（可选）。0 表示不显示。 */
    var iconRes: Int = 0
        set(value) {
            field = value
            if (value != 0) {
                iconView.setImageResource(value)
                iconView.isVisible = true
            } else {
                iconView.isVisible = false
            }
        }

    /** 参数名。 */
    var label: CharSequence?
        get() = labelView.text
        set(value) { labelView.text = value }

    /** 当前值（显示在右侧胶囊）。为空时胶囊整体隐藏。 */
    var value: CharSequence?
        get() = valueChip.text
        set(value) {
            valueChip.text = value
            valueChip.isVisible = !value.isNullOrEmpty()
        }

    /** 辅助说明（显示在参数名下方）。 */
    var hint: CharSequence?
        get() = hintView.text
        set(value) {
            hintView.text = value
            hintView.isVisible = !value.isNullOrEmpty()
        }

    /** 是否显示 i 提示圆点。 */
    var showInfo: Boolean = false
        set(value) {
            field = value
            infoView.isVisible = value
        }

    /** 是否显示右侧箭头。 */
    var showChevron: Boolean = true
        set(value) {
            field = value
            chevron.isVisible = value
        }

    init {
        val h = 16f.dp.toInt()
        val v = 12f.dp.toInt()
        setPadding(h, v, h, v)
        isClickable = true
        isFocusable = true
        minimumHeight = 48f.dp.toInt()

        // ---- 左：参数名 + i 提示 ----
        leftGroup.orientation = LinearLayout.VERTICAL
        leftGroup.gravity = Gravity.CENTER_VERTICAL
        val leftLp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        leftLp.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        leftGroup.layoutParams = leftLp

        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        labelView.textSize = context.textSizeSp(R.dimen.text_body)
        labelView.setTextColor(context.lc(R.color.lc_ink_primary))
        labelView.typeface = android.graphics.Typeface.create(
            labelView.typeface, android.graphics.Typeface.BOLD
        )
        labelView.includeFontPadding = false
        iconView.apply {
            val size = 20f.dp.toInt()
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = 10f.dp.toInt()
            }
            setColorFilter(context.lc(R.color.lc_ink_secondary))
            isVisible = false
        }
        titleRow.addView(iconView)
        titleRow.addView(labelView)

        // 值胶囊放标题右边（同一行）：
        // 原来它在右组与左组并排，会挤压副标题宽度；移入标题行后副标题独占整行，再长也不被挡。
        valueChip.isVisible = !valueChip.text.isNullOrEmpty()
        val chipLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        chipLp.marginStart = 8f.dp.toInt()
        valueChip.layoutParams = chipLp
        titleRow.addView(valueChip)

        infoView.apply {
            text = "i"
            textSize = context.textSizeSp(R.dimen.text_caption)
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(context.lc(R.color.lc_ink_muted))
            typeface = android.graphics.Typeface.create(typeface, android.graphics.Typeface.BOLD)
            val size = 16f.dp.toInt()
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginStart = 6f.dp.toInt()
            }
            background = com.pisces312.streamclip.ui.squircle.SquircleDrawable(
                context.lc(R.color.lc_inset), 8f.dp
            )
        }
        titleRow.addView(infoView)
        leftGroup.addView(titleRow)

        hintView.apply {
            textSize = context.textSizeSp(R.dimen.text_caption)
            setTextColor(context.lc(R.color.lc_ink_muted))
            includeFontPadding = false
            isVisible = false
            // 与标题的垂直间距：太小时副标题会贴着标题、被右侧值胶囊挤掉
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = 5f.dp.toInt()
            layoutParams = lp
            // 最多两行，超出省略
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        leftGroup.addView(hintView)

        addView(leftGroup)

        // ---- 右：值胶囊 + 箭头 ----
        rightGroup.orientation = LinearLayout.HORIZONTAL
        rightGroup.gravity = Gravity.CENTER_VERTICAL
        val rightLp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        rightLp.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        rightGroup.layoutParams = rightLp
        // 值胶囊已移入标题行，右组只留箭头

        chevron.apply {
            setImageResource(R.drawable.ic_chevron_right)
            // 按主题着色：drawable 里写死白色会在浅色主题下"消失"
            setColorFilter(context.lc(R.color.lc_ink_muted))
            val size = 16f.dp.toInt()
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginStart = 6f.dp.toInt()
            }
        }
        rightGroup.addView(chevron)

        addView(rightGroup)

        // ---- 读取 XML 属性 ----
        context.obtainStyledAttributes(attrs, R.styleable.LcParamRow).use { ta ->
            label = ta.getString(R.styleable.LcParamRow_lcLabel)
            value = ta.getString(R.styleable.LcParamRow_lcValue)
            hint = ta.getString(R.styleable.LcParamRow_lcHint)
            showInfo = ta.getBoolean(R.styleable.LcParamRow_lcShowInfo, false)
            showChevron = ta.getBoolean(R.styleable.LcParamRow_lcShowChevron, true)
            val ic = ta.getResourceId(R.styleable.LcParamRow_lcIcon, 0)
            if (ic != 0) iconRes = ic
        }
    }

    /** 设置 i 提示点击事件。 */
    fun setOnInfoClick(listener: (View) -> Unit) {
        infoView.isClickable = true
        infoView.setOnClickListener(listener)
    }
}
