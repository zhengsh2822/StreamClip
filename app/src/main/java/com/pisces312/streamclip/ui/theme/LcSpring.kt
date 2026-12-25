package com.pisces312.streamclip.ui.theme

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

/**
 * Compose 弹簧手感预设。
 *
 * 参数与 View 版 `ui/spring/SpringSpec.kt` 一一对应：
 * stiffness / dampingRatio 物理量相同，观感一致。
 */
object LcSpring {
    /** 干脆利落，几乎不回弹 —— 分段滑块 / 轻量状态切换（对应 SpringSpec.SNAPPY）。 */
    val Snappy: SpringSpec<Float> = spring(dampingRatio = 0.82f, stiffness = 900f)

    /** 底部弹层专用：优雅柔和回弹（ζ=0.86、k=280），舒缓收尾、不砸落。 */
    val Sheet: SpringSpec<Float> = spring(dampingRatio = 0.86f, stiffness = 280f)

    /** 轻微过冲，手感"活" —— 开关滑动 / 按钮回弹（对应 SpringSpec.BOUNCY）。 */
    val Bouncy: SpringSpec<Float> = spring(dampingRatio = 0.62f, stiffness = 520f)

    /** 柔和舒缓 —— 淡入 / 位移微调（对应 SpringSpec.GENTLE）。 */
    val Gentle: SpringSpec<Float> = spring(dampingRatio = 0.90f, stiffness = 300f)

    /** 极快 —— 按压回弹（对应 SpringSpec.PRESS）。 */
    val Press: SpringSpec<Float> = spring(dampingRatio = 0.70f, stiffness = 1400f)

    /** 胶囊导航 / 顶部 tab 滑块专用（对应 SpringFrac 默认：ζ=0.74、k=300）。 */
    val Tab: SpringSpec<Float> = spring(dampingRatio = 0.74f, stiffness = 300f)
}
