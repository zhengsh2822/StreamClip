package com.pisces312.streamclip.ui.spring

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.squircle.LcTokens
import com.pisces312.streamclip.ui.squircle.applySquircle
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.ui.squircle.lc
import kotlin.math.abs

/**
 * 底部弹出面板（Bottom Sheet），G2 连续圆角 + 可连续打断弹簧。
 *
 * ## 交互
 * - [show] / [dismiss] 均由弹簧驱动，**动画途中随时可再次调用打断**（位置、速度连续）；
 * - 面板顶部区域可**跟手向下拖拽**，松手时按当前位置与速度决定展开/回收；
 * - 拖拽可打断正在播放的展开/回收动画；
 * - 点击遮罩回收。
 *
 * ## 用法
 * ```kotlin
 * val sheet = SpringSheet(context).apply {
 *     setContent(myContentView)
 *     onDismiss = { /* 回收后回调 */ }
 * }
 * root.addView(sheet)
 * sheet.show()
 * ```
 */
class SpringSheet @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val scrim = View(context)
    private val panel = FrameLayout(context)
    private val handleBar = View(context)
    private val contentHolder = FrameLayout(context)

    private val spring = SpringValue(0f) { v -> applyOffset(v) }
    private var velocityTracker: VelocityTracker? = null

    private var dragging = false
    private var lastTouchY = 0f
    private var panelHeight = 0
    private var dismissed = true

    /**
     * 是否正处于「回收动画」中。
     *
     * `dismissed` 表示**已收尾**，这里表示**正在滑出**：两者之间隔着整段动画。
     * 用来让 [applyOffset] 在面板完全滑出屏幕的瞬间立即收尾（见那里的注释）。
     */
    private var dismissing = false

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    // 拖拽热区：覆盖指示条 + 标题行（原来 64dp 只有细窄一条，很难按住）
    private val dragZoneHeight = 120f.dp.toInt()
    private val minFlingVelocity = ViewConfiguration.get(context).scaledMinimumFlingVelocity

    /** 面板完全回收后的回调。 */
    var onDismiss: (() -> Unit)? = null

    /** 是否允许点击遮罩 / 下拉关闭（不可取消的场景设为 false）。 */
    var isCancelable: Boolean = true

    /** 主按钮点击拦截器：返回 true 才关闭（输入校验等场景用）。 */
    private var positiveInterceptor: (() -> Boolean)? = null

    /** 设置主按钮点击拦截；返回 true 表示允许关闭。 */
    fun setOnPositiveClick(block: () -> Boolean) {
        positiveInterceptor = block
    }

    /** 内部调用：主按钮是否允许关闭。 */
    fun shouldCloseOnPositive(): Boolean = positiveInterceptor?.invoke() ?: true

    /** 是否处于显示状态（含动画进行中）。 */
    val isShowing: Boolean get() = visibility == VISIBLE && !dismissed

    init {
        isClickable = true
        isFocusable = true
        visibility = GONE

        // ---- 遮罩 ----
        scrim.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        scrim.setBackgroundColor(context.lc(R.color.lc_scrim))
        scrim.setOnClickListener { if (isCancelable) dismiss() }
        addView(scrim)

        // ---- 面板主体：纯白 + 顶部 G2 圆角 + 轻阴影 ----
        val panelLp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        panelLp.gravity = Gravity.BOTTOM
        // 左右留出边距：铺满屏宽会失去"浮层"感，且与圆角不协调
        panelLp.marginStart = 14f.dp.toInt()
        panelLp.marginEnd = 14f.dp.toInt()
        panel.layoutParams = panelLp
        // 面板自身消费触摸：未被内容子 View 接住的事件不会穿透到遮罩，
        // 从而彻底避免「点面板内任何位置都被当成点遮罩而关闭」。
        panel.isClickable = true
        panel.clipChildren = true
        panel.clipToPadding = true
        panel.applySquircle(
            radius = LcTokens.RADIUS_SHEET.dp,
            // 面板必须用比卡片更亮的 lc_sheet：深色下若与画布同色，
            // 面板容器会"隐形"、只剩文字可见 → 表现为"内容先出现、弹窗后出现"的重影。
            fillColor = context.lc(R.color.lc_sheet),
            // 1px 描边：保证面板上边缘在任何主题下都有明确边界，不依赖阴影
            strokeColor = context.lc(R.color.lc_sheet_border),
            strokeWidth = 1f.dp,
            shadowColor = 0x290F172A,
            shadowBlur = 22f.dp,
            // 必须为正值：applySquircle 内部按 shadowDy > 0 判定是否启用阴影，
            // 传负数（曾想"向上投影"）会让 elevation 被置 0、阴影整个失效。
            shadowDy = 4f.dp
        )
        addView(panel)

        // ---- 拖拽指示条 ----
        val handleLp = LayoutParams(36f.dp.toInt(), 4f.dp.toInt())
        handleLp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        handleLp.topMargin = 10f.dp.toInt()
        handleBar.layoutParams = handleLp
        handleBar.applySquircle(radius = 2f.dp, fillColor = context.lc(R.color.lc_switch_off))
        panel.addView(handleBar)

        // ---- 内容容器 ----
        val holderLp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        holderLp.topMargin = 22f.dp.toInt()
        contentHolder.layoutParams = holderLp
        contentHolder.setPadding(
            20f.dp.toInt(), 0, 20f.dp.toInt(), 28f.dp.toInt()
        )
        panel.addView(contentHolder)

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            // 弹窗需要避让键盘（否则输入时按钮被键盘盖住），
            // 与页面不同：页面里的悬浮导航不能随键盘上移，弹窗则可以。
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars()
            ).bottom
            val ime = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.ime()
            ).bottom
            navInset = maxOf(bars, ime)
            applyBottomInset()
            insets
        }


    }

    /** 设置面板内容。 */
    fun setContent(view: View) {
        contentHolder.removeAllViews()
        // 尊重调用方已设置的高度（限高后的滚动容器会用固定高度）：
        // 一律写成 WRAP_CONTENT 会让"限高"失效，长内容又会把面板撑满。
        val h = view.layoutParams?.height ?: LayoutParams.WRAP_CONTENT
        contentHolder.addView(view, LayoutParams(LayoutParams.MATCH_PARENT, h))
    }

    /**
     * 兜底限高：任何弹窗都不得超过「屏幕可用高度 × 82%」。
     *
     * 为什么放在这里而不是各处调用点：弹窗内容由不同入口构造
     * （LcAlert 三种形态、LcParamPicker 选项列表、音频编辑器操作菜单），
     * 只要有一处漏限高，就会表现为"弹窗撑满整屏"。统一在面板层夹一次，
     * 超长内容由内容自身的滚动容器负责滚动（见 `LcAlert.wrapScrollable` /
     * `LcParamPicker.showSheet`）。
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val available = (measuredHeight - bottomInsetPx()).coerceAtLeast(1)
        // 上限从 82% 提到 92%：实时日志这类"高信息密度"弹窗需要接近全屏的高度
        // （上游原版的日志弹窗就占屏幕约九成），82% 会把底部按钮裁掉。
        val limit = (available * 0.92f).toInt().coerceAtLeast(1)
        if (panel.measuredHeight > limit) {
            panel.measure(
                View.MeasureSpec.makeMeasureSpec(panel.measuredWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(limit, View.MeasureSpec.EXACTLY)
            )
        }
    }

    /** 弹簧值 → 位移与遮罩透明度。 */
    private fun applyOffset(value: Float) {
        panel.translationY = value
        val ratio = if (panelHeight > 0) (value / panelHeight).coerceIn(0f, 1f) else 0f
        scrim.alpha = 1f - ratio

        // 面板完全滑出屏幕的瞬间就收尾，不等弹簧"速度归零"。
        //
        // 弹簧的收敛是指数衰减：SNAPPY（ζ=0.82, ω₀=30）从 0 到 panelHeight，
        // 前 90% 约 94ms，最后 10% 要再花 195ms，直到 |velocity| 衰减到
        // `minVisibleChange × 0.005 = 0.005 px/s` 才算结束 —— 全程约 **634ms**。
        // 而面板在 ratio=1 时已经整个移出屏幕，视觉上"消失"早已完成，
        // 后面那段时间只是在等一个看不见的数字收敛，表现为**面板出屏后停顿一下才被移除**。
        //
        // 这里在 ratio 到达 1 时就主动收尾：此时面板不可见、遮罩 alpha=0，
        // removeView 不会产生任何视觉跳变，动画从触发到消失全程连贯。
        if (dismissing && ratio >= 1f) {
            dismissing = false
            // post 一帧再收尾：避免在 SpringAnimation 的 onUpdate 回调里直接 removeView
            post { if (visibility == VISIBLE && !dismissed) finishDismiss() }
        }
    }

    /**
     * 展开。展开途中调用会打断当前动画并继续展开。
     *
     * ## 首帧必须在屏幕外（否则会"闪现一次再弹入"）
     * 早期实现是「先 `visibility = VISIBLE`，再 `panel.post { 测量 → spring.set(panelHeight) }`」。
     * 但 `post` 要等**下一帧**才执行，而这一帧里：
     * - `panel.translationY` 还是初始的 0 → 面板**以最终位置完整绘制一次**；
     * - `scrim.alpha` 还是 View 默认的 1.0 → 遮罩**先全黑一下**。
     * 下一帧才被 `spring.set(panelHeight)` 瞬移出屏、再由 `spring.to(0f)` 滑入。
     * 用户看到的就是「先单独渲染出标题/卡片 → 消失 → 再从底部弹出」的时序错乱。
     *
     * 所以必须在 `VISIBLE` **之前**就把面板摆到屏幕外、遮罩置透明，
     * 让首帧即处于动画起点。
     */
    fun show() {
        dismissed = false
        // 重新展开时取消上一次可能还没走完的回收流程，避免残留的收尾逻辑把新弹窗关掉
        dismissing = false
        // 停掉可能仍在运行的动画，避免它覆盖下面手动设置的初始位置
        spring.stop()
        // 面板高度已知（重新展开）用实测值；首次展开还没测量，用屏幕高度兜底
        // —— 宁可多推出去一点，也不能让首帧露出内容。
        val offscreen = if (panelHeight > 0) {
            panelHeight.toFloat()
        } else {
            resources.displayMetrics.heightPixels.toFloat()
        }
        panel.translationY = offscreen
        // 遮罩同理：首帧必须全透明，不能先黑一下再淡入
        scrim.alpha = 0f

        visibility = VISIBLE
        setSystemBarIcons(light = false)
        registerBackGuard()
        // 重新展开时取消上一次关闭留下的兜底回收
        removeCallbacks(forceFinishRunnable)
        panel.post {
            if (!isAttachedToWindow) return@post
            panelHeight = panel.height.takeIf { it > 0 } ?: panel.measuredHeight
            if (panelHeight <= 0) {
                // 尚未完成测量：下一帧重试（视图若已被移除则不再重试，避免无限 post）
                panel.post { show() }
                return@post
            }
            // 此时 panelHeight 已有值，applyOffset 才能算出正确的遮罩透明度
            spring.set(panelHeight.toFloat())
            spring.to(0f, SpringSpec.SNAPPY)
        }
    }

    /**
     * 回收。回收途中调用会打断当前动画并继续回收。
     *
     * @param startVelocity 注入初速度（px/s），跟手松手时传入实现速度继承
     */
    fun dismiss(startVelocity: Float = Float.NaN) {
        if (visibility != VISIBLE || dismissed) return
        if (panelHeight <= 0) {
            finishDismiss()
            return
        }
        // 已经在关闭位置（上一次 dismiss 的动画已走完，但 EndListener 因重复调用被替换/未触发）：
        // 直接收尾。否则会留下一个"面板已滑出、遮罩 alpha=0、但仍 VISIBLE 的全屏 View"，
        // 它会吞掉之后所有触摸 —— 表现为整个页面卡死（连底部导航都点不动）。
        if (spring.value >= panelHeight - 1f) {
            finishDismiss()
            return
        }
        dismissing = true
        spring.to(panelHeight.toFloat(), SpringSpec.SNAPPY, startVelocity) {
            finishDismiss()
        }
        // 兜底：弹簧回调万一丢失（动画被打断/停在终点）时强制收尾。
        //
        // 必须**大于弹簧的自然时长**，否则会抢在动画结束前把面板强行移除。
        // SNAPPY 从满屏位移收敛到静止约 634ms（见 applyOffset 的推导），
        // 早期这里写 450ms，结果是动画走到约 90% 时被掐断、面板瞬间消失
        // —— 用户感知为「末段停顿一下然后丢掉」。取 1200ms 留足余量；
        // 正常情况下走不到这里，因为 ratio 到 1 时 applyOffset 已经主动收尾。
        removeCallbacks(forceFinishRunnable)
        postDelayed(forceFinishRunnable, 1200)
    }

    /**
     * 立即回收（不做动画）。用于"新面板要顶掉旧面板"或兜底清理：
     * 之前连续快速开关选择器，会在 decorView 里留下不可见但可点击的全屏遮罩，
     * 页面看起来正常、实际所有点击都被吞掉。
     */
    fun dismissNow() {
        removeCallbacks(forceFinishRunnable)
        if (visibility == VISIBLE && !dismissed) finishDismiss() else if (parent != null) {
            (parent as? android.view.ViewGroup)?.removeView(this)
        }
    }

    private val forceFinishRunnable = Runnable {
        if (visibility == VISIBLE && !dismissed) finishDismiss()
    }

    private fun finishDismiss() {
        dismissed = true
        dismissing = false
        removeCallbacks(forceFinishRunnable)
        // 恢复系统栏图标颜色（按当前主题）
        setSystemBarIcons(light = !com.pisces312.streamclip.util.ThemeManager.isDark(context))
        visibility = GONE
        unregisterBackGuard()
        onDismiss?.invoke()
        // 关键：关闭后必须从父容器移除。
        // 之前只设 GONE，View 仍留在 decorView 里；连续开三次弹窗就叠了三个全屏 View，
        // 触摸分发被层层拦截 → 页面卡死、后续交互全部无响应。
        (parent as? android.view.ViewGroup)?.removeView(this)
    }

    // ===================== 返回键 =====================
    //
    // SpringSheet 是 View 而不是 Dialog，不注册的话按返回键会直接退出 Activity，
    // 表现为"弹窗只能点按钮关，返回键关不掉"。

    private var backCallback: androidx.activity.OnBackPressedCallback? = null

    private fun registerBackGuard() {
        if (!isCancelable || backCallback != null) return
        val activity = context as? androidx.activity.ComponentActivity ?: return
        val callback = object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                dismiss()
            }
        }
        backCallback = callback
        activity.onBackPressedDispatcher.addCallback(callback)
    }

    private fun unregisterBackGuard() {
        backCallback?.remove()
        backCallback = null
    }

    // ===================== 跟手拖拽 =====================

    // ===================== 跟手拖拽（拦截式） =====================
    //
    // 为什么用 onInterceptTouchEvent 而不是 panel.setOnTouchListener：
    //  1) Listener 在 DOWN 返回 false 时，事件会穿透到下层遮罩，触发"点哪都关闭"；
    //  2) 返回 false 也拿不到后续 MOVE，拖拽永远起不来（"按不住"）。
    // 拦截模式：DOWN 先放行给子 View（按钮可正常点），横向/下拉超过 slop 才接管。

    private var downY = 0f
    private var downInDragZone = false

    /**
     * 拖拽期间手指的**原始累加位移**（未加阻尼）。
     *
     * 为什么要单独记一份：向上拖时显示值要乘阻尼（橡皮筋手感），
     * 如果直接拿 `spring.value` 累加，阻尼会被反复叠加，拖起来一顿一顿；
     * 用原始位移算阻尼、显示值只做映射，回拉时才是平滑的。
     */
    private var dragOffset = 0f

    /** 向上拖拽的阻尼系数：越往上越难拉，松手弹回。 */
    private val upwardDamping = 0.35f

    /** 判定落点是否在「面板顶部拖拽区」（标题 + 指示条一带）。 */
    private fun isInDragZone(y: Float): Boolean {
        val top = panel.top.toFloat()
        return y >= top && y <= top + dragZoneHeight
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!isCancelable) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = ev.y
                downInDragZone = isInDragZone(ev.y)
                dragging = false
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && downInDragZone) {
                    // 双向：向上拖同样接管。
                    // 早期只判 `ev.y - downY > touchSlop`，向上拖永远起不来，
                    // 面板只能往下拉、不能往上推。
                    if (abs(ev.y - downY) > touchSlop) {
                        dragging = true
                        if (spring.isRunning) spring.stop()
                        lastTouchY = ev.y
                        dragOffset = spring.value
                        velocityTracker?.recycle()
                        velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                        // 子 View 会收到 CANCEL，不会误触发点击
                        return true
                    }
                }
                return dragging
            }
            else -> return dragging
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return true
                velocityTracker?.addMovement(event)
                dragOffset += event.y - lastTouchY
                // 向下（正值）跟手；向上（负值）乘阻尼，呈现橡皮筋手感
                spring.set(if (dragOffset < 0f) dragOffset * upwardDamping else dragOffset)
                lastTouchY = event.y
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (!dragging) {
                    velocityTracker?.recycle()
                    velocityTracker = null
                    // 关闭逻辑交给遮罩自身的点击监听，这里不再按坐标猜
                    return true
                }
                dragging = false
                var velocity = 0f
                velocityTracker?.let {
                    it.computeCurrentVelocity(1000)
                    velocity = it.yVelocity
                    it.recycle()
                }
                velocityTracker = null

                val offset = spring.value
                val shouldDismiss = velocity > minFlingVelocity * 1.5f ||
                    (velocity > -minFlingVelocity && offset > panelHeight * 0.35f)
                if (shouldDismiss) {
                    dismiss(startVelocity = velocity)
                } else {
                    spring.to(0f, SpringSpec.SNAPPY, startVelocity = velocity)
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                velocityTracker?.recycle()
                velocityTracker = null
                spring.to(0f, SpringSpec.SNAPPY)
                return true
            }
        }
        return true
    }

    /** 切换系统栏图标明暗（弹窗期间遮罩变暗，需要浅色图标）。 */
    private fun setSystemBarIcons(light: Boolean) {
        val act = context as? android.app.Activity ?: return
        val c = androidx.core.view.WindowCompat.getInsetsController(act.window, act.window.decorView)
        c.isAppearanceLightStatusBars = light
        c.isAppearanceLightNavigationBars = light
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // 关键：后 addView 的 View 收不到已分发过的 insets，必须主动请求
        androidx.core.view.ViewCompat.requestApplyInsets(this)
        applyBottomInset()
    }

    /**
     * 导航条（小白条）避让。
     *
     * 不用 WindowInsets 监听：SpringSheet 是后 `addView` 的，收不到已分发过的 insets
     * （实测弹窗底部会压住手势条）。直接读系统 `navigation_bar_height` 更可靠。
     * 若父容器已经避让过（paddingBottom > 0），则不重复加，避免悬空。
     */
    /** 系统栏底部 inset（导航条 / 手势条高度），由 insets 回调填充。 */
    private var navInset = 0

    /**
     * 底部需要让出的高度（px）。
     * 兜底：本机 `systemBars().bottom` 返回 0（手势导航 + ROM 差异），
     * 手势条触摸区约 24dp，再加安全余量；实测 24dp 仍会压住指示条，取 40dp。
     */
    private fun bottomInsetPx(): Int {
        val fallback = (40f * resources.displayMetrics.density).toInt()
        return if (navInset > 0) navInset else fallback
    }

    private fun applyBottomInset() {
        // 必须作用在 **面板自身** 的 marginBottom 上：
        // 只给内容加 padding 的话，面板背景仍会铺到屏幕最底、压住小白条。
        val lp = panel.layoutParams as? android.view.ViewGroup.MarginLayoutParams ?: return
        lp.bottomMargin = bottomInsetPx()
        panel.layoutParams = lp
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        velocityTracker?.recycle()
        velocityTracker = null
        // 视图被移除即视为已关闭：停掉弹簧、注销返回键回调，避免残留
        removeCallbacks(forceFinishRunnable)
        spring.stop()
        dismissed = true
        unregisterBackGuard()
    }
}
