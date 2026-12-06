package com.pisces312.streamclip.ui.widget

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ScrollView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.squircle.dp

/**
 * 底部悬浮导航避让（**统一组件**）。
 *
 * ## 为什么需要
 * 主界面底部导航是**浮在内容之上**的（[LcCapsuleNav]），内容容器必须自己让出这段高度，
 * 否则最后一张卡片 / 主 CTA 会被导航压住，或被容器底边硬切成一条"色块"。
 *
 * ## 语义：真悬浮（内容可滚到导航后方）
 * - 页面容器**不**做底部 padding（内容一路画到屏幕底，含手势条区域）；
 * - 只给**滚动容器**加底部 padding，并 `clipToPadding = false`：
 *   滚动途中内容从导航胶囊下方滚过（被导航背景遮住），滚到最末时最后一项停在导航上方。
 * - 非滚动页面（整页固定布局）直接给根容器加底部 padding，让底部 CTA 落在导航上方。
 *
 * 导航胶囊为**纯色不透明**（`lc_nav_bg`），滚动途中内容只是被遮住，不会透出。
 *
 * ## 避让值是"量"出来的，不是算出来的
 * 早期用常量 `60 + 26 + 10 = 96dp` 硬绑定 [com.pisces312.streamclip.R.layout.activity_main]
 * 里的导航尺寸，结果三键导航（系统栏 48dp）下胶囊压到系统导航栏、内容也被压住。
 * 现在改为运行时读取 `bottomNav` 的**真实屏幕位置**：
 * `页面底边 - 导航顶边 + 视觉缓冲`。
 * 因此导航高度、底边距、系统栏模式（手势 / 三键）、分屏、折叠屏都自动正确，
 * 改 activity_main 的导航尺寸时**不再需要同步改这里**。
 */
object FloatingNavInset {

    /** 滚到最末时，最后一项与导航顶边的视觉留白（dp）。 */
    const val BUFFER_DP = 10f

    /** 导航胶囊高度（dp）：仅用于首帧兜底推算。 */
    private const val NAV_HEIGHT_DP = 60f

    /**
     * 导航底边距下限（dp）。
     *
     * 部分 ROM 在手势导航下 `navigationBars.bottom` 返回 0（手势条不算导航栏），
     * 此时沿用历史上的 26dp，保证胶囊与手势条之间仍有呼吸位。
     */
    const val NAV_MARGIN_MIN_DP = 26f

    /** 导航距系统栏的呼吸位（dp），与系统栏高度相加得到实际底边距。 */
    const val NAV_MARGIN_BOTTOM_DP = 6f

    /**
     * 首帧兜底避让高度（dp）。
     *
     * 导航比页面晚 layout 时先按这套历史值留白（手势导航下与实测值几乎相同），
     * 量到真实位置后会被 [applyNavBottomInset] 覆盖。
     */
    const val DP = NAV_HEIGHT_DP + NAV_MARGIN_MIN_DP + BUFFER_DP
}

/**
 * 每个容器的原始 paddingBottom。
 *
 * 动态避让会随系统栏模式变大或变小，必须记住基线才能正确回落，
 * 否则从三键切回手势时底部会多留一截空白。
 */
private val basePaddingBottom = java.util.WeakHashMap<View, Int>()

/** 已注册需要避让的页面：页面根视图 → 实际承载 padding 的容器。弱引用，不阻止页面销毁。 */
private val registeredNavRoots = java.util.WeakHashMap<View, View>()

/** 已经挂过常驻监听器的导航（避免重复注册叠加）。 */
private val watchedNavs = java.util.WeakHashMap<View, Boolean>()

/** 已经挂过 attach 监听的页面根视图（避免重复注册叠加）。 */
private val navAttachWatched = java.util.WeakHashMap<View, Boolean>()

/**
 * 给当前页面加悬浮导航底部避让。
 *
 * 目标容器选取规则（保证各页面行为一致）：
 * 1. 根容器本身就是滚动容器 → 直接作用于根；
 * 2. 根容器的**直接子级**里有滚动容器 → 作用于它（页面级滚动）；
 * 3. 都没有（整页固定布局）→ 作用于根容器。
 */
fun View.applyFloatingNavInset() {
    val target = findScrollContainer(this) ?: this
    val fallback = FloatingNavInset.DP.dp.toInt()

    // 首帧兜底：导航还没量到真实位置时先按历史常量留白。
    applyNavBottomInset(target, measureNavInset() ?: fallback)

    val nav = (context as? Activity)?.findViewById<View>(R.id.bottomNav) ?: return
    registeredNavRoots[this] = target
    ensureNavWatcher(nav)
    ensureNavAttachWatcher(this, nav)
}

/**
 * 挂一次常驻布局监听：每次布局后重新量所有已注册页面。
 *
 * 与 [com.pisces312.streamclip.ui.widget.applyFloatingHeaderInset] 同因：
 * 一次性时机对离屏页面会全部落空（视图创建时还没 layout），必须常驻补量。
 * 写入幂等（值不变不 `setPadding`），不会死循环。
 */
private fun ensureNavWatcher(nav: View) {
    if (watchedNavs.put(nav, true) != null) return
    val observer = nav.viewTreeObserver
    if (!observer.isAlive) return

    observer.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
        override fun onGlobalLayout() {
            if (!nav.isAttachedToWindow) return
            for ((root, target) in registeredNavRoots.entries.toList()) {
                val inset = root.measureNavInset() ?: continue
                applyNavBottomInset(target, inset)
            }
        }
    })
}

/**
 * 页面根视图被 attach 到窗口时补量。
 *
 * 与顶部避让同因：内层 ViewPager2 的离屏页面切过来时只是 RecyclerView 滚动，
 * 不一定触发 window 级 layout pass，只有 attach 是确定时机。
 */
private fun ensureNavAttachWatcher(root: View, nav: View) {
    if (navAttachWatched.put(root, true) != null) return
    root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            val target = registeredNavRoots[v] ?: v
            v.measureNavInset()?.let { applyNavBottomInset(target, it) }
            v.post { v.measureNavInset()?.let { applyNavBottomInset(registeredNavRoots[v] ?: target, it) } }
            v.postDelayed({
                v.measureNavInset()?.let { applyNavBottomInset(registeredNavRoots[v] ?: target, it) }
            }, 120)
        }

        override fun onViewDetachedFromWindow(v: View) = Unit
    })
}

/** 是否为页面级滚动容器。 */
internal fun isScrollContainer(view: View): Boolean =
    view is ScrollView || view is NestedScrollView || view is RecyclerView

/** 根容器自身或其直接子级中的页面级滚动容器。 */
internal fun findScrollContainer(root: View): View? {
    if (isScrollContainer(root)) return root
    if (root !is ViewGroup) return null
    for (i in 0 until root.childCount) {
        val child = root.getChildAt(i)
        if (isScrollContainer(child)) return child
    }
    return null
}

/**
 * 量出导航在屏幕上的真实占位：`页面底边 - 导航顶边 + 缓冲`。
 *
 * 导航尚未测量完成（首帧）或不在同一窗口时返回 null，由调用方用兜底常量。
 */
private fun View.measureNavInset(): Int? {
    val nav = (context as? Activity)?.findViewById<View>(R.id.bottomNav) ?: return null
    if (nav.height == 0 || !nav.isAttachedToWindow) return null
    if (!isAttachedToWindow || height == 0) return null

    val navY = IntArray(2).also { nav.getLocationOnScreen(it) }[1]
    val selfY = IntArray(2).also { getLocationOnScreen(it) }[1]
    val occupied = selfY + height - navY
    if (occupied <= 0) return null

    return occupied + FloatingNavInset.BUFFER_DP.dp.toInt()
}

/**
 * 写入避让值。
 *
 * 取「布局原有 padding 与当前避让值的较大者」而不是累加：重复调用安全，
 * 且导航遮挡变小时（三键 → 手势）能回落到基线，不会越积越高。
 */
private fun applyNavBottomInset(target: View, insetPx: Int) {
    val base = basePaddingBottom.getOrPut(target) { target.paddingBottom }
    val bottom = maxOf(base, insetPx)
    if (target.paddingBottom != bottom) {
        target.setPadding(target.paddingLeft, target.paddingTop, target.paddingRight, bottom)
    }
    // 只有滚动容器需要 clipToPadding=false：让内容在滚动途中能画进 padding 区域（导航下方）。
    if (isScrollContainer(target)) {
        (target as ViewGroup).clipToPadding = false
    }
}
