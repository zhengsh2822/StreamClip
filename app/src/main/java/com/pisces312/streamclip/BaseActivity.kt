package com.pisces312.streamclip

import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.ViewAnimationUtils
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import com.pisces312.streamclip.util.LocaleHelper
import com.pisces312.streamclip.util.ThemeManager
import kotlin.math.hypot
import kotlin.math.max

/**
 * 所有 Activity 的基类。
 *
 * ## 底部导航小白条 / 状态栏沉浸（按金标联盟《导航条适配公告》规范）
 * - Android 15+：调用 Jetpack `WindowCompat.enableEdgeToEdge()`；
 *   低版本由该 API 向后兼容地走「布局延伸 → 系统栏透明 → 内容 padding 避让」三步。
 * - 内容 View 用**加法** padding 避让系统栏（保留布局原有 padding），并**返回 insets**（不消费），
 *   保证子 View（RecyclerView 等）仍能拿到 insets。
 * - 键盘（IME）与导航条取较大值，避免输入框被顶到屏幕中间。
 * - 窗口背景延伸铺满系统栏区域，让小白条透明浮在内容之上，消除色差割裂。
 * - 浅色（晨雾）主题：系统栏使用深色图标。
 */
abstract class BaseActivity : AppCompatActivity() {

    /**
     * 是否让内容画到状态栏后面。
     *
     * 默认 `false`：内容区从状态栏下方开始（其余页面保持现状）。
     * 主界面覆写为 `true` —— 它有一个悬浮雾面顶栏（`bg_header_fade`），
     * 页面内容需要能从状态栏下方穿过并被顶栏淡出；顶部避让由 `FloatingHeaderInset` 承担。
     */
    protected open val drawsBehindStatusBar: Boolean get() = false


    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.applyLanguage(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // 在 super 之前应用保存的主题，保证首帧就是正确配色
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        applyImmersiveSystemBars()
        playThemeRevealIfNeeded()
    }

    /**
     * 主题切换后的圆形揭示（单向，不支持反向）。
     *
     * `setDefaultNightMode` 会重建 Activity，动画无法跨重建播放，
     * 所以改成「重建完成后，新界面从上次点击的按钮位置圆形展开」：
     * 展开的是真实新界面，因此能看到内容。
     *
     * 起点由 [ThemeManager.rememberRevealOrigin] 记录；没有记录时直接返回，普通启动不受影响。
     */
    private fun playThemeRevealIfNeeded() {
        val origin = ThemeManager.consumeRevealOrigin() ?: return
        val decor = window.decorView
        decor.visibility = View.INVISIBLE

        // 兜底：万一 preDraw 没来（极端时序），不能让界面一直不可见
        decor.postDelayed({ decor.visibility = View.VISIBLE }, 600)

        decor.doOnPreDraw {
            val location = IntArray(2)
            decor.getLocationOnScreen(location)
            val cx = (origin.x - location[0]).toInt()
            val cy = (origin.y - location[1]).toInt()
            val radius = hypot(
                max(cx, decor.width - cx).toFloat(),
                max(cy, decor.height - cy).toFloat()
            )

            decor.visibility = View.VISIBLE
            ViewAnimationUtils.createCircularReveal(decor, cx, cy, 0f, radius).apply {
                duration = 420L
                interpolator = android.view.animation.AnimationUtils.loadInterpolator(
                    this@BaseActivity, android.R.interpolator.fast_out_slow_in
                )
            }.start()
        }
    }

    private fun applyImmersiveSystemBars() {
        // 真正的 Edge-to-edge：内容绘制到系统栏背后
        // （金标联盟规范：Android 15+ 用 enableEdgeToEdge；低版本由该 API 向后兼容）
        WindowCompat.enableEdgeToEdge(window)

        val content: View = findViewById(android.R.id.content)
        // 让窗口背景铺满系统栏区域：小白条透明浮在晨雾底上，不再出现白色/灰色割裂条
        content.setBackgroundColor(ContextCompat.getColor(this, R.color.lc_canvas))

        // 关键：必须基于「初始 padding」叠加，不能用「当前 padding + insets」。
        // OnApplyWindowInsetsListener 会在每次 insets 变化时回调（切 tab、键盘弹起、转屏），
        // 用当前 padding 累加会导致 padding 越叠越多、内容区域越来越小。
        val basePadding = android.graphics.Rect(
            content.paddingLeft, content.paddingTop, content.paddingRight, content.paddingBottom
        )

        ViewCompat.setOnApplyWindowInsetsListener(content) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            // 底部不加系统栏 padding：让内容延伸到手势条/导航栏之下，
            // 底部悬浮导航（LcCapsuleNav）直接覆盖在内容之上，实现"真悬浮"。
            // 各页面的滚动容器需设 clipToPadding=false，让内容能滚出导航栏区域。
            // 键盘（IME）仍不能算进 padding，否则悬浮导航会被顶到键盘上方。
            v.setPadding(
                basePadding.left + bars.left,
                basePadding.top + if (drawsBehindStatusBar) 0 else bars.top,
                basePadding.right + bars.right,
                basePadding.bottom
            )
            // 返回 insets 而非 CONSUMED：子 View 仍能拿到 insets（RecyclerView 底部留白等）
            insets
        }

        // 系统栏图标颜色跟随深浅色：浅色主题用深色图标，深色主题用浅色图标
        val dark = ThemeManager.isDark(this)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }

    companion object {
        /**
         * Dialog / BottomSheetDialog / PopupWindow 各自持有独立 Window，
         * 需要各自设置一遍，否则弹窗底部按钮仍会被导航条压住。
         */
        @JvmStatic
        fun applyEdgeToEdge(window: android.view.Window?) {
            window ?: return
            WindowCompat.enableEdgeToEdge(window)
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = true
            controller.isAppearanceLightNavigationBars = true
        }
    }
}
