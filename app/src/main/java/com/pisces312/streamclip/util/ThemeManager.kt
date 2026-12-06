package com.pisces312.streamclip.util

import android.content.Context
import android.graphics.PointF
import android.view.View
import androidx.appcompat.app.AppCompatDelegate

/**
 * 深浅色主题管理（参考青龙项目的主题切换架构）。
 *
 * ## 设计
 * - 三态：跟随系统 / 浅色 / 深色（[MODE]）
 * - 持久化到 SharedPreferences，重启后保留
 * - 通过 [AppCompatDelegate.setDefaultNightMode] 切换，
 *   系统会自动重建 Activity 并加载 `values-night/` 下的同名资源
 * - 所有颜色都通过 `@color/lc_*` 引用，因此无需逐处改代码即可整体换肤
 *
 * ## 用法
 * ```kotlin
 * // 启动时应用
 * ThemeManager.apply(context)
 * // 右上角按钮切换
 * ThemeManager.toggle(context)
 * ```
 */
object ThemeManager {

    private const val PREFS_NAME = "theme_prefs"
    private const val KEY_MODE = "theme_mode"

    /**
     * 待播放的圆形揭示起点（屏幕坐标）。
     *
     * 主题切换会重建 Activity，按钮本身在重建后就没了，
     * 所以点击时先把按钮中心记下来，由新 Activity 消费并播放揭示动画。
     */
    private var pendingRevealOrigin: PointF? = null

    /** 跟随系统。 */
    const val MODE_SYSTEM = 0

    /** 固定浅色。 */
    const val MODE_LIGHT = 1

    /** 固定深色。 */
    const val MODE_DARK = 2

    /** 读取已保存的模式（默认跟随系统）。 */
    fun getMode(context: Context): Int =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_MODE, MODE_SYSTEM)

    /**
     * 当前是否处于深色。
     *
     * **必须先用 [AppCompatDelegate.getDefaultNightMode] 判断**：
     * 应用层手动切换的夜间模式不会写回 `resources.configuration`
     * （applicationContext 的 configuration 只反映**系统**设置），
     * 早期版本只看 configuration，导致切到浅色后仍被判定为深色，
     * 再点一次又设回深色 —— 表现为"主题切换按钮无效"。
     */
    /**
     * 当前是否处于深色。
     *
     * **以传入 Context 的实际配置为准**，不看 `AppCompatDelegate.getDefaultNightMode()`：
     * 后者是进程级静态状态，在「进程被复用 / 重建时序错位」时可能与真实渲染的主题不一致，
     * 表现为"点一次没反应、要再点一次"（历史踩坑）。
     * 传 Activity 的 Context 即可拿到它真正加载的配置。
     */
    fun isDark(context: Context): Boolean {
        val night = context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK
        return night == android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    /** 启动时应用保存的模式。 */
    fun apply(context: Context) {
        AppCompatDelegate.setDefaultNightMode(toDelegateMode(getMode(context)))
    }

    /**
     * 在浅色 / 深色之间切换（右上角按钮用）。
     *
     * 切换后由系统重建 Activity 并加载对应 `values-night` 资源；
     * 重建后的圆形揭示由 [BaseActivity] 消费 [consumeTransition] 完成。
     */
    fun toggle(context: Context) {
        val next = if (isDark(context)) MODE_LIGHT else MODE_DARK
        // 用 commit 而不是 apply：切换后立刻重建，异步落盘没完成就被杀进程会退回跟随系统
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MODE, next)
            .commit()

        val target = toDelegateMode(next)
        if (AppCompatDelegate.getDefaultNightMode() == target &&
            context is android.app.Activity && !context.isFinishing
        ) {
            // delegate 已是目标值但界面没跟着变（重建被跳过）→ 手动重建，
            // 否则会出现"点一次没反应、必须再点一次"。
            context.recreate()
        } else {
            AppCompatDelegate.setDefaultNightMode(target)
        }
    }

    /** 设为跟随系统。 */
    fun followSystem(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MODE, MODE_SYSTEM)
            .apply()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
    }

    private fun toDelegateMode(mode: Int): Int = when (mode) {
        MODE_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
        MODE_DARK -> AppCompatDelegate.MODE_NIGHT_YES
        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    }

    // ===================== 主题切换圆形揭示 =====================

    /** 记录揭示起点（按钮中心，屏幕坐标）。必须在 [toggle] 之前调用。 */
    fun rememberRevealOrigin(view: View) {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        pendingRevealOrigin = PointF(
            location[0] + view.width / 2f,
            location[1] + view.height / 2f
        )
    }

    /** 取出并清空揭示起点；没有则返回 null（普通启动不播放动画）。 */
    fun consumeRevealOrigin(): PointF? {
        val origin = pendingRevealOrigin
        pendingRevealOrigin = null
        return origin
    }
}
