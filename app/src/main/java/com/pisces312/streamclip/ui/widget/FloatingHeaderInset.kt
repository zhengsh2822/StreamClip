package com.pisces312.streamclip.ui.widget

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.squircle.dp

/**
 * 顶部悬浮顶栏避让（[FloatingNavInset] 的镜像组件）。
 *
 * ## 为什么需要
 * 顶部标题栏 + 组内 tab 改成**浮在内容之上**的雾面层后（背景见 `bg_header_fade.xml`），
 * 页面内容从状态栏下方一路画上来。若不避让，第一张卡片会被顶栏压住。
 *
 * ## 语义：与底部一致
 * - 页面容器不做顶部 padding，滚动容器自己加 `paddingTop`；
 * - `clipToPadding = false`：滚动途中内容能画进顶栏后面，被渐变雾化淡出；
 * - 滚到最顶时，第一张卡片正好停在淡出带下方。
 *
 * ## 测量方式
 * 量的是 `headerBar` 的**底边**（含标题行、tab 与 26dp 淡出带）：
 * 第一张卡片要停在淡出带下方，静止时才不会发虚；滚动时才会被渐变逐渐"吃掉"。
 *
 * ## 为什么用常驻 GlobalLayout 监听，而不是 doOnLayout / post
 * 一次性时机（`doOnLayout`、`post`、`postDelayed`）都只触发一次，而
 * **离屏页面的视图创建时往往还没 layout**（内层 ViewPager2 的相邻 tab、其它大类的页面），
 * 顶栏与页面两端布局完成的时刻还会交错 —— 一次性时机全部落空后，
 * 之后切到该页面时再也没有机会补量，表现为「部分页面内容上移被 tab 挡住」。
 *
 * 所以改为：注册一次常驻 `OnGlobalLayoutListener`，**每次布局后对所有已注册页面重新量一遍**。
 * 写入是幂等的（值不变就不 `setPadding`），因此不会死循环。
 *
 * ## 没有悬浮顶栏时不做任何事
 * 独立 Activity（压缩/截取/提取/元数据薄壳）复用同一批 Fragment 但没有顶栏，
 * 不能凭空加顶部留白 —— 找不到 `headerBar` 就直接返回。
 */
object FloatingHeaderInset {

    /** 内容起始位置与顶栏底边的视觉留白（dp），与底部避让的缓冲保持一致。 */
    const val BUFFER_DP = 10f
}

/** 每个容器的原始 paddingTop：动态值回落时的基线。 */
private val basePaddingTop = java.util.WeakHashMap<View, Int>()

/** 已注册需要避让的页面：页面根视图 → 实际承载 padding 的容器。弱引用，不阻止页面销毁。 */
private val registeredRoots = java.util.WeakHashMap<View, View>()

/** 已经挂过常驻监听器的顶栏（避免重复注册叠加）。 */
private val watchedHeaders = java.util.WeakHashMap<View, Boolean>()

/** 已经挂过 attach 监听的页面根视图（避免重复注册叠加）。 */
private val attachWatched = java.util.WeakHashMap<View, Boolean>()

/**
 * 给当前页面加顶部悬浮顶栏避让。
 *
 * 目标容器选取规则与 [applyFloatingNavInset] 完全一致（根 / 根的直接子级 / 根自身）。
 */
fun View.applyFloatingHeaderInset() {
    val header = (context as? Activity)?.findViewById<View>(R.id.headerBar) ?: return
    val target = findScrollContainer(this) ?: this

    registeredRoots[this] = target
    ensureHeaderWatcher(header)
    ensureAttachWatcher(this, header)

    // 立即量一次：视图已 layout 时不必等下一次布局。
    applyForRoot(this, target, header)
}

/** 挂一次常驻布局监听：每次布局后重新量所有已注册页面（幂等，值不变不会触发重排）。 */
private fun ensureHeaderWatcher(header: View) {
    if (watchedHeaders.put(header, true) != null) return
    val observer = header.viewTreeObserver
    if (!observer.isAlive) return

    observer.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
        override fun onGlobalLayout() {
            // 顶栏随 Activity 一起销毁后，监听器与 ViewTreeObserver 一并失效，无需手动移除。
            if (!header.isAttachedToWindow) return
            // 快照后再遍历：apply 内部会 setPadding 触发后续布局。
            for ((root, target) in registeredRoots.entries.toList()) {
                applyForRoot(root, target, header)
            }
        }
    })
}

/**
 * 页面根视图被 attach 到窗口时补量。
 *
 * 内层 ViewPager2 的离屏页面在重建后只有「fragment 已恢复、视图已创建、但还没绑定到
 * ViewHolder」的状态（`attach=false / height=0`），此时所有量测都拿不到值；
 * 而切到该 tab 只是 RecyclerView 滚动，**不一定会触发 window 级 layout pass**，
 * 常驻 GlobalLayout 也就补不到 —— 表现为「切过去后内容上移被 tab 挡住」。
 * attach 是这个场景下唯一确定的时机，所以必须单独监听。
 */
private fun ensureAttachWatcher(root: View, header: View) {
    if (attachWatched.put(root, true) != null) return
    root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            val target = registeredRoots[v] ?: v
            applyForRoot(v, target, header)
            // attach 后可能还没完成测量，再补两次（覆盖「先 attach 后 layout」的时序）。
            v.post { applyForRoot(v, registeredRoots[v] ?: target, header) }
            v.postDelayed({ applyForRoot(v, registeredRoots[v] ?: target, header) }, 120)
        }

        override fun onViewDetachedFromWindow(v: View) = Unit
    })
}

private fun applyForRoot(root: View, target: View, header: View) {
    val inset = root.measureHeaderInset(header) ?: return
    applyHeaderInset(target, inset)
}

/**
 * 量出顶栏占用的高度：`顶栏底边 - 页面顶边 + 缓冲`（含淡出带）。
 *
 * 顶栏或页面尚未测量完成、不在同一窗口时返回 null（本次不写，等下次布局再量）。
 */
private fun View.measureHeaderInset(header: View): Int? {
    if (header.height == 0 || !header.isAttachedToWindow) return null
    if (!isAttachedToWindow || height == 0) return null

    val headerLocation = IntArray(2).also { header.getLocationOnScreen(it) }
    val selfLocation = IntArray(2).also { getLocationOnScreen(it) }
    val occupied = headerLocation[1] + header.height - selfLocation[1]
    if (occupied <= 0) return null

    return occupied + FloatingHeaderInset.BUFFER_DP.dp.toInt()
}

/** 写入顶部避让值；语义与 `applyNavBottomInset` 相同（取基线/避让的较大者，可回落）。 */
private fun applyHeaderInset(target: View, insetPx: Int) {
    val base = basePaddingTop.getOrPut(target) { target.paddingTop }
    val top = maxOf(base, insetPx)
    if (target.paddingTop != top) {
        target.setPadding(target.paddingLeft, top, target.paddingRight, target.paddingBottom)
    }
    // 滚动容器必须允许内容画进 padding 区域（顶栏后面），否则顶栏下方会出现硬边。
    if (isScrollContainer(target)) {
        (target as ViewGroup).clipToPadding = false
    }
}
