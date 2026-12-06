package com.pisces312.streamclip.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.Gravity
import android.widget.FrameLayout
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.squircle.LcTokens
import com.pisces312.streamclip.ui.squircle.SquircleDrawable
import com.pisces312.streamclip.ui.squircle.applySquircle
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.ui.squircle.hasAttr
import com.pisces312.streamclip.ui.squircle.hasPaddingAttr
import com.pisces312.streamclip.ui.squircle.lc
import com.pisces312.streamclip.ui.squircle.use
import com.pisces312.streamclip.ui.squircle.textSizeSp
import com.pisces312.streamclip.ui.theme.ThemeAware

/**
 * Bento 卡片容器：纯白 + 20dp G2 连续圆角 + 1px 极轻描边 + 环境阴影。
 *
 * 全项目所有"卡片"统一使用本组件，避免各处重复写 background / cornerRadius / elevation。
 * 设计稿：`.bento-card { background:#FFF; border:1px solid rgba(15,23,42,.07);
 * border-radius:20px; box-shadow:0 4px 18px rgba(15,23,42,.035) }`
 *
 * 实现 [ThemeAware]：颜色是代码里取的，运行时换肤时需要自己重新取一遍。
 */
class LcCard @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr), ThemeAware {

    init {
        // 按 G2 轮廓裁剪子 View，避免文字下划线 / 分隔线溢出圆角
        clipToOutline = true
        applyThemeColors(context)
    }

    private fun applyThemeColors(ctx: Context) {
        // 高光卡片（对齐青龙 CapsuleGlowCard 的最朴素做法）：
        //   卡面比背景暗一档 + 1px 高光边框 + 柔和外阴影。
        applySquircle(
            radius = LcTokens.RADIUS_CARD.dp,
            fillColor = ctx.lc(R.color.lc_card),
            strokeColor = ctx.lc(R.color.lc_card_border),
            strokeWidth = LcTokens.STROKE_HAIRLINE.dp,
            shadowColor = LcTokens.SHADOW_CARD_COLOR,
            shadowBlur = LcTokens.SHADOW_CARD_BLUR.dp,
            shadowDy = LcTokens.SHADOW_CARD_DY.dp
        )
    }

    override fun onThemeChanged(themedContext: Context) = applyThemeColors(themedContext)
}

/**
 * 内嵌槽容器：云絮浅灰 + 12dp G2 连续圆角。
 * 用于分段器底槽、队列项、起止时间格等次级容器。
 */
class LcInset @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr), ThemeAware {

    init {
        clipToOutline = true
        applyThemeColors(context)
    }

    private fun applyThemeColors(ctx: Context) {
        applySquircle(
            radius = LcTokens.RADIUS_INSET.dp,
            fillColor = ctx.lc(R.color.lc_inset),
            // 裁剪子 View 到 G2 圆角内：播放器/图片等直角内容不会溢出圆角
            clipChildren = true
        )
    }

    override fun onThemeChanged(themedContext: Context) = applyThemeColors(themedContext)
}

/**
 * 虚线导入卡容器：2dp dashed 主色描边 + 浅蓝半透明底 + 20dp G2 圆角。
 * 用于"未载入媒体"的空状态引导。
 */
class LcDropZone @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr), ThemeAware {

    init {
        applyThemeColors(context)
    }

    private fun applyThemeColors(ctx: Context) {
        applySquircle(
            radius = LcTokens.RADIUS_CARD.dp,
            // 走主题 Token：浅色为冰川浅蓝、深色为深蓝灰，避免深色下出现一块亮色补丁
            fillColor = ctx.lc(R.color.lc_blue_soft),
            strokeColor = ctx.lc(R.color.lc_blue),
            strokeWidth = 2f.dp,
            dashInterval = 6f.dp
        )
    }

    override fun onThemeChanged(themedContext: Context) = applyThemeColors(themedContext)
}

/**
 * 参数值胶囊：冰川浅蓝底 + 晴空蓝文字 + 12dp G2 圆角。
 * 设计稿：`.text-xs.text-blue-600.bg-blue-50/80.px-2.5.py-0.5.rounded-lg`
 */
class LcChip @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatTextView(context, attrs, defStyleAttr), ThemeAware {

    init {
        gravity = Gravity.CENTER
        includeFontPadding = false
        // 只在 XML 未声明时取默认值，避免覆盖布局里的显式设置。
        if (!attrs.hasAttr("textSize")) textSize = context.textSizeSp(R.dimen.text_caption)
        if (!attrs.hasPaddingAttr()) {
            val h = 10f.dp.toInt()
            val v = 3f.dp.toInt()
            setPadding(h, v, h, v)
        }
        applyThemeColors(context)
    }

    private fun applyThemeColors(ctx: Context) {
        setTextColor(ctx.lc(R.color.lc_blue))
        applySquircle(radius = 8f.dp, fillColor = ctx.lc(R.color.lc_blue_soft))
    }

    override fun onThemeChanged(themedContext: Context) = applyThemeColors(themedContext)
}

/**
 * 状态徽章（薄荷绿 / 琥珀 / 晴空），999px 全圆角。
 */
class LcBadge @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatTextView(context, attrs, defStyleAttr), ThemeAware {

    /** 徽章色调。 */
    enum class Tone { MINT, BLUE, AMBER, ROSE, MUTED }

    var tone: Tone = Tone.MINT
        set(value) {
            field = value
            applyTone(context)
        }

    init {
        gravity = Gravity.CENTER
        includeFontPadding = false
        // 只在 XML 未声明时取默认值，避免覆盖布局里的显式设置。
        if (!attrs.hasAttr("textSize")) textSize = context.textSizeSp(R.dimen.text_caption)
        if (!attrs.hasPaddingAttr()) {
            setPadding(8f.dp.toInt(), 2f.dp.toInt(), 8f.dp.toInt(), 2f.dp.toInt())
        }
        context.obtainStyledAttributes(attrs, R.styleable.LcBadge).use { ta ->
            tone = Tone.entries.getOrElse(ta.getInt(R.styleable.LcBadge_lcTone, 0)) { Tone.MINT }
        }
        applyTone(context)
    }

    private fun applyTone(ctx: Context) {
        val (fg, bg) = when (tone) {
            Tone.MINT -> ctx.lc(R.color.lc_mint) to ctx.lc(R.color.lc_mint_soft)
            Tone.BLUE -> ctx.lc(R.color.lc_blue) to ctx.lc(R.color.lc_blue_soft)
            Tone.AMBER -> ctx.lc(R.color.lc_amber) to ctx.lc(R.color.lc_amber_soft)
            Tone.ROSE -> ctx.lc(R.color.lc_rose) to ctx.lc(R.color.lc_rose_soft)
            Tone.MUTED -> ctx.lc(R.color.lc_ink_secondary) to ctx.lc(R.color.lc_inset)
        }
        setTextColor(fg)
        applySquircle(radius = LcTokens.RADIUS_CHIP.dp, fillColor = bg)
    }

    override fun onThemeChanged(themedContext: Context) = applyTone(themedContext)
}

/**
 * 极轻分割线：1px。用于 Bento 列表行之间。
 */
class LcDivider @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : android.view.View(context, attrs, defStyleAttr), ThemeAware {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.lc(R.color.lc_divider)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(0, widthMeasureSpec),
            resolveSize(1f.dp.toInt().coerceAtLeast(1), heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, width.toFloat(), h, paint)
    }

    override fun onThemeChanged(themedContext: Context) {
        paint.color = themedContext.lc(R.color.lc_divider)
        invalidate()
    }
}
