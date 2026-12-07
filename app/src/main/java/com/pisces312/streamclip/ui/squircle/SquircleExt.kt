package com.pisces312.streamclip.ui.squircle

import android.content.Context
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Path
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewOutlineProvider
import androidx.annotation.DimenRes
import androidx.core.content.ContextCompat
import com.pisces312.streamclip.R

/**
 * 设计规范集中常量（2026 Light & Airy Neo-Bento）。
 *
 * 所有页面/组件统一从这里取值，避免圆角、阴影、间距在各 XML 里散落成魔法数字。
 * 数值来源：`lightclip_design_spec_2026.pdf` 第三章 + 交互原型。
 */
object LcTokens {

    // ---- 圆角体系（Squircle / G2 连续） ----
    /** Bento 卡片 */
    const val RADIUS_CARD = 20f
    /** 主/次按钮 */
    const val RADIUS_BUTTON = 16f
    /** 内嵌滑块槽 / 分段器 / 队列项 */
    const val RADIUS_INSET = 12f
    /** 底部弹出面板 */
    const val RADIUS_SHEET = 24f
    /** 标签徽章（视觉上为全圆角） */
    const val RADIUS_CHIP = 999f

    // ---- 描边 ----
    /** 1px 极轻描边 */
    const val STROKE_HAIRLINE = 1f

    // ---- 阴影：0 4px 18px rgba(15,23,42,0.035) ----
    const val SHADOW_CARD_DY = 4f
    const val SHADOW_CARD_BLUR = 18f
    /** rgba(15,23,42,0.075) —— 浅灰卡面需要更实的阴影才浮得起来 */
    const val SHADOW_CARD_COLOR = 0x130F172A

    // ---- 高光卡片：顶部高光带 / 底部内发光的高度 ----
    const val GLOW_SIZE = 8f

    /** 主 CTA 阴影：0 8px 20px -6px rgba(37,99,235,0.42) */
    const val SHADOW_CTA_DY = 8f
    const val SHADOW_CTA_BLUR = 14f
    /** rgba(37,99,235,0.42) */
    const val SHADOW_CTA_COLOR = 0x6B2563EB

    /** 次级按钮阴影：0 2px 8px rgba(15,23,42,0.03) */
    const val SHADOW_SOFT_DY = 2f
    const val SHADOW_SOFT_BLUR = 8f
    const val SHADOW_SOFT_COLOR = 0x080F172A

    // ---- 间距 ----
    const val SPACE_PAGE = 16f
    const val SPACE_CARD = 16f
    const val SPACE_ROW = 12f
    const val SPACE_TIGHT = 8f
}

// ===================== dp 工具 =====================

/** dp → px（Float）。 */
val Float.dp: Float
    get() = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, this, Resources.getSystem().displayMetrics
    )

/** dp → px（Int）。 */
val Int.dp: Int get() = toFloat().dp.toInt()

/** dp → px（基于指定 Context，字体缩放无关）。 */
fun Float.dp(context: Context): Float = TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_DIP, this, context.resources.displayMetrics
)

// ===================== View 扩展 =====================

/**
 * 给 View 设置 G2 连续圆角背景。
 *
 * @param radius       圆角半径（px）。用 `20f.dp` 之类的写法
 * @param fillColor    填充色
 * @param strokeColor  描边色，默认透明
 * @param strokeWidth  描边宽度（px）
 * @param gradientStart/gradientEnd 渐变两端色；都为透明时使用纯色填充
 * @param gradientAngle 渐变角度，默认 135（左上→右下）
 * @param shadowColor  环境阴影色（API 28+ 生效）
 * @param shadowBlur   阴影模糊半径（px）。仅用于判断是否启用阴影
 * @param shadowDy     阴影纵向偏移（px），同时作为 elevation 值
 * @param rippleColor  水波纹色；透明时不加 ripple
 * @param dashInterval 虚线间隔（px）；0 为实线
 * @param clipChildren 是否把子 View 裁剪到圆角内
 * @return 创建的 [SquircleDrawable]，便于后续动态改色
 *
 * ## 关于阴影
 * 阴影**不在 Drawable 内自绘**：Drawable 只能在自己的 bounds 内绘制，
 * 偏移 + 模糊后的阴影会被裁成矩形边界（表现为"方形影子"）。
 * 这里改为 `View.elevation` + G2 [android.view.ViewOutlineProvider]，
 * 阴影形状跟随 G2 圆角；API 28+ 用 `outlineSpotShadowColor` / `outlineAmbientShadowColor` 指定颜色。
 */
fun View.applySquircle(
    radius: Float,
    fillColor: Int,
    strokeColor: Int = Color.TRANSPARENT,
    strokeWidth: Float = 0f,
    gradientStart: Int = Color.TRANSPARENT,
    gradientEnd: Int = Color.TRANSPARENT,
    gradientAngle: Float = 135f,
    shadowColor: Int = Color.TRANSPARENT,
    shadowBlur: Float = 0f,
    shadowDy: Float = 0f,
    glowTopColor: Int = Color.TRANSPARENT,
    glowBottomColor: Int = Color.TRANSPARENT,
    glowSize: Float = 0f,
    strokeTopColor: Int = Color.TRANSPARENT,
    strokeBottomColor: Int = Color.TRANSPARENT,
    rippleColor: Int = Color.TRANSPARENT,
    dashInterval: Float = 0f,
    clipChildren: Boolean = false
): SquircleDrawable {
    val drawable = SquircleDrawable(fillColor, radius).apply {
        this.strokeColor = strokeColor
        this.strokeWidth = strokeWidth
        this.gradientStart = gradientStart
        this.gradientEnd = gradientEnd
        this.gradientAngle = gradientAngle
        this.dashInterval = dashInterval
        this.glowTopColor = glowTopColor
        this.glowBottomColor = glowBottomColor
        this.glowSize = glowSize
        this.strokeTopColor = strokeTopColor
        this.strokeBottomColor = strokeBottomColor
    }

    background = if (rippleColor != Color.TRANSPARENT) {
        RippleDrawable(
            android.content.res.ColorStateList.valueOf(rippleColor),
            drawable,
            drawable
        )
    } else {
        drawable
    }

    // outline 供 clipToOutline 与 elevation 阴影使用，形状为 G2 连续圆角
    applySquircleOutline(radius)
    if (clipChildren) clipToOutline = true

    // 移除 Material 主题默认的按压 elevation 动画（会产生方形阴影）
    stateListAnimator = null

    // 环境阴影：elevation + 自定义颜色（API 28+）
    //
    // 注意：elevation 不接受负值，所以这里取 shadowDy 的绝对值。
    // 早期版本用 `shadowDy > 0f` 做判定，调用方一旦传负数（曾有"向上投影"的想法）
    // 阴影就会被**静默置 0**，表现为弹窗/卡片完全没有层次感。
    if (shadowColor != Color.TRANSPARENT && shadowBlur > 0f &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    ) {
        elevation = kotlin.math.abs(shadowDy)
        outlineSpotShadowColor = shadowColor
        outlineAmbientShadowColor = shadowColor
    } else {
        elevation = 0f
    }

    return drawable
}

/**
 * 仅设置 G2 连续圆角的 outline（不换背景）。
 * 适用于需要 [View.setClipToOutline] 裁剪子内容的场景。
 */
fun View.applySquircleOutline(radius: Float) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val w = view.width
            val h = view.height
            if (w <= 0 || h <= 0) {
                outline.setEmpty()
                return
            }
            val p = Path()
            SquirclePath.build(p, 0f, 0f, w.toFloat(), h.toFloat(), radius)
            outline.setPath(p)
        }
    }
    invalidateOutline()
}

/**
 * 仅设置 G2 连续圆角 outline，并裁剪子 View。radius 为 0 时取消裁剪。
 */
fun View.clipToSquircle(radius: Float) {
    if (radius <= 0f) {
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = false
        return
    }
    applySquircleOutline(radius)
    clipToOutline = true
}

/**
 * 把 View 抬到指定 elevation 之上，但**不绘制自身阴影**。
 *
 * 用于「滑块在下、文字在上」的叠放结构（胶囊导航、分段控制器）：
 * 滑块因为带环境阴影而拥有 elevation，若上层文字容器的 elevation 更低，
 * ViewGroup 会按 elevation 排序绘制，导致**滑块盖住文字**。
 * 这里给文字容器一个略高的 elevation，同时用空 outline 抑制它自己的阴影。
 *
 * @param elevationPx 目标 elevation（px），需大于下层滑块的 elevation
 */
fun View.raiseAbove(elevationPx: Float) {
    elevation = elevationPx
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setEmpty()
        }
    }
}

// ===================== 设计规范快捷取色 =====================

/** 便捷取色：`context.lc(R.color.lc_canvas)`。 */
fun Context.lc(colorRes: Int): Int = ContextCompat.getColor(this, colorRes)

// ===================== 字号 Token 读取 =====================

/**
 * 读取字号 Token（`@dimen/text_*`）并换算为 **sp 值**，供 `TextView.textSize` 使用。
 *
 * ## 为什么需要
 * `resources.getDimension()` 返回的是 **px**（已乘 scaledDensity），
 * 直接赋给 `textSize` 会被再当成 sp 放大一次。这里除掉 scaledDensity 还原成 sp。
 *
 * ## 为什么不在代码里写字号
 * 字号唯一来源是 `res/values/dimens.xml` 的 5 档 Token。
 * 组件默认值、弹窗、Canvas 绘制都必须走这里，否则同一语义会出现 16/18 两种字号
 * （历史问题：元数据「选择视频」18sp 与音频「选择文件」16sp 并排不一致）。
 */
fun Context.textSizeSp(@DimenRes dimenRes: Int): Float =
    resources.getDimension(dimenRes) / resources.displayMetrics.scaledDensity

/** 读取字号 Token 并返回 **px**，供 `Paint.textSize`（Canvas 绘制）使用。 */
fun Context.textSizePx(@DimenRes dimenRes: Int): Float =
    resources.getDimension(dimenRes)

/** [android.content.res.TypedArray] 的 use 扩展，避免手动 recycle。 */
inline fun <R> android.content.res.TypedArray.use(
    block: (android.content.res.TypedArray) -> R
): R = try {
    block(this)
} finally {
    recycle()
}

// ===================== XML 属性探测（自定义组件用） =====================

/**
 * XML 里是否**显式声明**了某个属性。
 *
 * 自定义组件的 `init` 块在构造函数里执行，**晚于 XML 属性解析**，
 * 因此 `init` 里无条件赋值会把布局里的同名属性覆盖掉（历史坑：
 * `LcButton` 曾把 `android:textSize` / `android:minHeight` 全部覆盖）。
 * 用本函数判断「XML 是否写过」，只在没写过时才设默认值。
 *
 * 只认 XML 标签上直接写的属性，不解析 `style` 引用。
 *
 * ⚠️ 必须用 `getAttributeValue(namespace, name)`：**不能**用 `getAttributeValue(int)`，
 * 那个重载的 int 是「属性名索引」而非资源 id，传入 `android.R.attr.*` 会抛
 * `IndexOutOfBoundsException`（已实测踩坑）。
 *
 * @param name 属性名，如 `android.R.attr.textSize` 对应的 `"textSize"`
 */
fun android.util.AttributeSet?.hasAttr(name: String): Boolean =
    this != null && getAttributeValue(ANDROID_NS, name) != null

/** XML 里是否显式声明了任意一种 padding 属性（含相对边距与水平简写）。 */
fun android.util.AttributeSet?.hasPaddingAttr(): Boolean {
    if (this == null) return false
    return getAttributeValue(ANDROID_NS, "padding") != null ||
        getAttributeValue(ANDROID_NS, "paddingLeft") != null ||
        getAttributeValue(ANDROID_NS, "paddingRight") != null ||
        getAttributeValue(ANDROID_NS, "paddingStart") != null ||
        getAttributeValue(ANDROID_NS, "paddingEnd") != null ||
        getAttributeValue(ANDROID_NS, "paddingHorizontal") != null
}

private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
