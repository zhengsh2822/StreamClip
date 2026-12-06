package com.pisces312.streamclip.ui.widget

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatTextView
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.spring.SpringSpec
import com.pisces312.streamclip.ui.spring.SpringValue
import com.pisces312.streamclip.ui.squircle.LcTokens
import com.pisces312.streamclip.ui.squircle.SquircleDrawable
import com.pisces312.streamclip.ui.squircle.applySquircle
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.ui.squircle.hasAttr
import com.pisces312.streamclip.ui.squircle.hasPaddingAttr
import com.pisces312.streamclip.ui.squircle.lc
import com.pisces312.streamclip.ui.squircle.textSizeSp
import com.pisces312.streamclip.ui.theme.ThemeAware

/**
 * 按钮基类：G2 连续圆角 + 按压弹簧反馈。
 *
 * ## 按压手感
 * 按下时用 [SpringSpec.PRESS] 快速缩到 0.965，抬起时用 [SpringSpec.BOUNCY] 带过冲回弹到 1。
 * 动画途中再次按下/抬起会**连续打断**，不会跳变。
 *
 * ## 运行时换肤
 * 背景与文字色都在代码里取 Token，所以实现 [ThemeAware]：
 * 换肤时用新主题的 Context 重新跑一遍 [onApplyBackground] 与 [onApplyTextColor]。
 *
 * ## 图标
 * 使用 compound drawable（`android:drawableStart`）放在文字左侧，
 * 图标颜色通过 `app:drawableTint` 染成与文字同色。
 *
 * ## XML 属性优先级
 * `init` 里的字号 / 最小高度 / 内边距都是**默认值**：XML 显式写了同名属性时以 XML 为准。
 * （历史坑：早期 `init` 无条件赋值，把 XML 的 `android:textSize` / `android:minHeight`
 * 全部覆盖掉，导致布局里写的值看似生效实则无效。）
 */
abstract class LcButtonBase @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatTextView(context, attrs, defStyleAttr), ThemeAware {

    private val pressSpring = SpringValue(1f) { v ->
        scaleX = v
        scaleY = v
    }

    protected val squircle: SquircleDrawable

    init {
        gravity = Gravity.CENTER
        isAllCaps = false
        includeFontPadding = false
        // 图标与文字间距收紧：间距过大时整体居中会显得文字被挤偏
        compoundDrawablePadding = 6f.dp.toInt()
        isClickable = true
        isFocusable = true

        // 以下三项只在 XML 未声明时取默认值，避免覆盖布局里的显式设置。
        if (!attrs.hasAttr("textSize")) textSize = context.textSizeSp(R.dimen.text_section)
        if (!attrs.hasAttr("minHeight")) minHeight = 52f.dp.toInt()
        if (!attrs.hasPaddingAttr()) {
            val h = 20f.dp.toInt()
            setPadding(h, 0, h, 0)
        }

        squircle = onApplyBackground(context)
        onApplyTextColor(context)
    }

    /** 子类提供背景（G2 圆角 + 配色 + 阴影）。换肤时会被重新调用。 */
    protected abstract fun onApplyBackground(ctx: Context): SquircleDrawable

    /** 子类提供文字色。构造与换肤时都会调用。 */
    protected open fun onApplyTextColor(ctx: Context) = Unit

    /** 设置左侧图标。 */
    fun setIcon(drawable: Drawable?) {
        setCompoundDrawablesRelativeWithIntrinsicBounds(drawable, null, null, null)
    }

    override fun onThemeChanged(themedContext: Context) {
        onApplyBackground(themedContext)
        onApplyTextColor(themedContext)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> pressSpring.to(0.965f, SpringSpec.PRESS)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> pressSpring.to(1f, SpringSpec.BOUNCY)
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        pressSpring.stop()
    }
}

/**
 * 主 CTA 按钮：晴空微渐变 + 白色文字 + 蓝色环境阴影。
 *
 * 设计规范：每页最多出现 1 个渐变主 CTA（如"开始压缩"、"执行"）。
 */
class LcPrimaryButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LcButtonBase(context, attrs, defStyleAttr) {

    init {
        typeface = android.graphics.Typeface.create(typeface, android.graphics.Typeface.BOLD)
    }

    override fun onApplyTextColor(ctx: Context) {
        setTextColor(ctx.lc(R.color.lc_ink_on_accent))
    }

    override fun onApplyBackground(ctx: Context): SquircleDrawable = applySquircle(
        radius = LcTokens.RADIUS_BUTTON.dp,
        fillColor = ctx.lc(R.color.lc_blue),
        gradientStart = ctx.lc(R.color.lc_blue),
        gradientEnd = ctx.lc(R.color.lc_sky),
        gradientAngle = 135f,
        shadowColor = LcTokens.SHADOW_CTA_COLOR,
        shadowBlur = LcTokens.SHADOW_CTA_BLUR.dp,
        shadowDy = LcTokens.SHADOW_CTA_DY.dp,
        rippleColor = 0x33FFFFFF
    )
}

/**
 * 次级按钮：卡片底 + 1px 描边 + 极轻阴影 + 深岩文字。
 *
 * 用于"选择视频 / 批量选择"等非核心操作，消除与主 CTA 的视觉冲突。
 */
class LcSecondaryButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LcButtonBase(context, attrs, defStyleAttr) {

    override fun onApplyTextColor(ctx: Context) {
        setTextColor(ctx.lc(R.color.lc_ink_primary))
    }

    override fun onApplyBackground(ctx: Context): SquircleDrawable = applySquircle(
        radius = LcTokens.RADIUS_BUTTON.dp,
        fillColor = ctx.lc(R.color.lc_card),
        strokeColor = ctx.lc(R.color.lc_border_strong),
        strokeWidth = LcTokens.STROKE_HAIRLINE.dp,
        shadowColor = LcTokens.SHADOW_SOFT_COLOR,
        shadowBlur = LcTokens.SHADOW_SOFT_BLUR.dp,
        shadowDy = LcTokens.SHADOW_SOFT_DY.dp,
        rippleColor = ctx.lc(R.color.lc_ripple)
    )
}

/**
 * 幽灵按钮：浅色胶囊底，仅文字（用于卡片内的轻量操作，如"更换视频"）。
 */
class LcGhostButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LcButtonBase(context, attrs, defStyleAttr) {

    init {
        // 同样只在 XML 未声明时取默认值（见 LcButtonBase 的「XML 属性优先级」）。
        if (!attrs.hasAttr("minHeight")) minHeight = 32f.dp.toInt()
        if (!attrs.hasAttr("textSize")) textSize = context.textSizeSp(R.dimen.text_caption)
        if (!attrs.hasPaddingAttr()) {
            val h = 10f.dp.toInt()
            setPadding(h, 0, h, 0)
        }
    }

    override fun onApplyTextColor(ctx: Context) {
        setTextColor(ctx.lc(R.color.lc_blue))
    }

    override fun onApplyBackground(ctx: Context): SquircleDrawable = applySquircle(
        radius = 8f.dp,
        fillColor = ctx.lc(R.color.lc_blue_soft),
        rippleColor = 0x202563EB
    )
}
