package com.pisces312.streamclip.ui.spring

import android.view.View
import android.view.ViewGroup
import com.pisces312.streamclip.ui.squircle.dp
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 内容切换器：多个面板叠放在同一容器内，切换时**交叉淡化 + 容器高度单次弹簧过渡**。
 *
 * ## 为什么不用高度伸缩（SpringCollapse）
 * 早期版本让每个面板各自做高度弹簧动画（一个展开、一个收起），实测有三个严重问题：
 * 1. **内容被挤压**：高度动画会压缩子 View，文字挤成一团；
 * 2. **布局跳动**：两个面板高度叠加变化，下方元素（主按钮）位置剧烈跳动；
 * 3. **中间态空白**：两个面板都接近 0 高度时，页面出现大片空白。
 *
 * ## 本方案
 * - 所有面板**保持自然高度**重叠在容器里，容器高度由**单个弹簧**过渡到目标面板高度；
 * - 面板之间用 alpha + 轻微位移做交叉淡化，内容不挤压、不重排；
 * - 下方元素只跟随一次容器高度变化，位置平滑；
 * - 动画途中再次切换会**连续打断**（弹簧从当前值与速度继续）。
 *
 * ## 用法
 * ```kotlin
 * val switcher = SpringSwitcher(container, listOf(panelHw, panelSw))
 * switcher.show(0, animate = false)
 * segmented.onSelected = { switcher.show(it) }
 * ```
 */
class SpringSwitcher(
    private val container: ViewGroup,
    private val panels: List<View>,
    initialIndex: Int = 0
) {

    /** 容器高度弹簧。 */
    private val heightSpring = SpringValue(0f) { v ->
        val lp = container.layoutParams ?: return@SpringValue
        // 用 roundToInt 而非 toInt：截断会让高度在两个整数值之间"粘"更久，
        // 表现为归位末段一顿一顿。
        val h = v.roundToInt().coerceAtLeast(0)
        if (lp.height != h) {
            lp.height = h
            container.layoutParams = lp
        }
    }

    /** 交叉淡化进度：0 = 旧面板完全显示，1 = 新面板完全显示。 */
    private val fadeSpring = SpringValue(1f) { p -> applyFade(p) }

    private var current = -1
    private var fadingOut: List<View> = emptyList()
    private var fadingIn: View? = null

    /** 当前显示的面板索引。 */
    val currentIndex: Int get() = current

    // ===================== 缓动函数 =====================
    //
    // 弹簧只负责"进度 p 从 0 走到 1"，它本身不是位移/透明度的最终曲线。
    // 直接把 p 线性映射到属性，会让内容前半段几乎看不见（alpha 低）、
    // 末段又突然停住（没有减速感），这就是"归位生硬"的来源。
    // 所以属性各自套一层缓动：透明度要"早出现"，位移要"带一点回弹"。

    /** 快速显现、平滑收尾：用于透明度。 */
    private fun easeOutCubic(t: Float): Float = 1f - (1f - t).pow(3)

    /** 带轻微过冲的归位：用于位移与缩放，落位时有一点弹性。 */
    private fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        return 1f + c3 * (t - 1f).pow(3) + c1 * (t - 1f).pow(2)
    }

    /** 归位位移量（dp）：太小会看不出"归位"，太大又会抢戏。 */
    private val shiftPx get() = 10f.dp

    /** 归位起始缩放：与位移同步轻微放大回 1。 */
    private val startScale = 0.965f

    init {
        // 所有面板保持自然高度，叠放在容器内
        panels.forEachIndexed { i, panel ->
            val lp = panel.layoutParams
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            panel.layoutParams = lp
            panel.visibility = if (i == initialIndex) View.VISIBLE else View.GONE
            panel.alpha = if (i == initialIndex) 1f else 0f
        }
        // 容器高度由弹簧驱动，初始取首个面板的自然高度
        container.post {
            val h = measurePanel(panels.getOrNull(initialIndex))
            heightSpring.set(h.toFloat())
            current = initialIndex
            // 初始态也让容器包裹内容：否则固定高度会把面板内动态展开的区块裁掉
            wrapContentHeight()
        }
    }

    /** 测量面板自然高度。 */
    private fun measurePanel(panel: View?): Int {
        if (panel == null) return 0
        val parent = container.parent as? ViewGroup
        val width = when {
            container.width > 0 -> container.width
            parent != null && parent.width > 0 -> parent.width
            else -> 0
        }
        val wSpec = if (width > 0) {
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
        } else {
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        }
        val hSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        panel.measure(wSpec, hSpec)
        return panel.measuredHeight.coerceAtLeast(0)
    }

    /** 容器恢复包裹内容高度：面板内容动态增减时不会被固定高度裁掉。 */
    private fun wrapContentHeight() {
        val lp = container.layoutParams ?: return
        if (lp.height == ViewGroup.LayoutParams.WRAP_CONTENT) return
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        container.layoutParams = lp
    }

    /**
     * 把弹簧进度映射到各属性。
     *
     * 位置 / 缩放 / 透明度**共用同一个进度 p**，但各自套不同缓动：
     * - 透明度 `easeOutCubic`：内容尽早可读，不会在前半段"空着"；
     * - 位移与缩放 `easeOutBack`：落位带一点回弹，归位更有物理感。
     * 三者同步推进，不会出现"容器已经撑开、内容还没出来"的错位。
     */
    private fun applyFade(p: Float) {
        val t = p.coerceIn(0f, 1f)
        val fade = easeOutCubic(t)
        val move = easeOutBack(t)
        val dy = shiftPx

        // 旧面板：淡出 + 轻微上移
        fadingOut.forEach { v ->
            v.alpha = 1f - fade
            v.translationY = -dy * fade
        }
        // 新面板：淡入 + 从下方上移归位 + 轻微放大回 1
        fadingIn?.let { v ->
            v.alpha = fade
            v.translationY = dy * (1f - move)
            val s = startScale + (1f - startScale) * move
            v.scaleX = s
            v.scaleY = s
        }
    }

    /**
     * 切换到指定面板。
     *
     * @param animate  是否播放动画；动画途中再次调用会连续打断
     */
    fun show(index: Int, animate: Boolean = true, spec: SpringSpec = SpringSpec.SNAPPY) {
        if (index !in panels.indices || index == current) return

        val next = panels[index]
        // 正在显示的所有面板（含动画进行中的）都作为淡出对象
        val prevs = panels.filterIndexed { i, v -> i != index && v.visibility == View.VISIBLE }

        // 新面板立即可见（alpha 由弹簧驱动）
        next.visibility = View.VISIBLE
        fadingOut = prevs
        fadingIn = next

        val targetH = measurePanel(next)

        if (animate && current >= 0) {
            // 高度弹簧与淡入弹簧用**同一档 spec**：
            // 之前高度用 SNAPPY（快）、淡入用 GENTLE（慢），容器先撑开、内容后出现，
            // 视觉上就是"先空一下再出内容"。统一后两者同步到位。
            // 容器当前是 wrap_content，先把弹簧值对齐到实际高度，避免第一帧跳变
            heightSpring.set(container.height.toFloat())
            // 高度动画结束后恢复 wrap_content：面板内容会动态增减（如音频详细选项展开/收起），
            // 容器若一直固定高度就会把新增内容裁掉（clipChildren），表现为"动画在跑但界面没变化"
            heightSpring.to(targetH.toFloat(), spec) { wrapContentHeight() }
            // 从"新面板不可见"开始推进到 1
            fadeSpring.set(0f)
            fadeSpring.to(1f, spec) {
                // 动画自然结束：隐藏旧面板并归位（此时旧面板 alpha 已为 0，属性重置不可见）
                fadingOut.forEach { v ->
                    v.visibility = View.GONE
                    v.alpha = 0f
                    v.translationY = 0f
                    v.scaleX = 1f
                    v.scaleY = 1f
                }
                fadingOut = emptyList()
                fadingIn = null
            }
        } else {
            heightSpring.set(targetH.toFloat())
            // 无动画切换：直接让容器包裹内容，避免固定高度裁掉面板
            wrapContentHeight()
            fadeSpring.set(1f)
            panels.forEachIndexed { i, v ->
                v.visibility = if (i == index) View.VISIBLE else View.GONE
                v.alpha = if (i == index) 1f else 0f
                v.translationY = 0f
                v.scaleX = 1f
                v.scaleY = 1f
            }
            fadingOut = emptyList()
            fadingIn = null
        }

        current = index
    }

    /** 内容变化后刷新当前面板高度（下次切换生效）。 */
    fun invalidate() {
        val panel = panels.getOrNull(current) ?: return
        container.post {
            heightSpring.to(measurePanel(panel).toFloat(), SpringSpec.GENTLE)
        }
    }
}
