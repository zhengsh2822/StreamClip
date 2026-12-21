package com.pisces312.streamclip

import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.pisces312.streamclip.util.LocaleHelper
import com.pisces312.streamclip.util.ThemeManager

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
        // 初始化运行时主题状态（不触发 Activity 重建；冷启动模式已由 StreamClipApp 应用）
        ThemeManager.ensureInitialized(this)
        super.onCreate(savedInstanceState)
        applyImmersiveSystemBars()
    }

    private fun applyImmersiveSystemBars() {
        // 真正的 Edge-to-edge：内容绘制到系统栏背后
        // （金标联盟规范：Android 15+ 用 enableEdgeToEdge；低版本由该 API 向后兼容）
        WindowCompat.enableEdgeToEdge(window)
        // 显式保证状态栏 / 导航栏（小白条）透明且不加对比度遮罩，
        // 主题圆形揭示才能整屏延伸到系统栏后方
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val content: View = findViewById(android.R.id.content)
        // 让窗口背景铺满系统栏区域：小白条透明浮在画布底上，不再出现色差割裂条。
        // 颜色取当前运行时主题的 lc_canvas（应用内主题切换不重建 Activity，不能用旧资源色）
        val canvasColor = ThemeManager.canvasColor(this, ThemeManager.isDark(this))
        content.setBackgroundColor(canvasColor)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(canvasColor))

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

        // 系统栏图标颜色跟随运行时主题深浅：浅色主题深色图标，深色主题浅色图标。
        // 应用内主题揭示期间由 ThemeManager 维持圆外旧主题明暗，结算时切到最终主题。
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
