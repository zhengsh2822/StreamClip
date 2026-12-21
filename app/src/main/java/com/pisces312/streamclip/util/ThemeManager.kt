package com.pisces312.streamclip.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.pisces312.streamclip.R

/**
 * 深浅色主题管理（应用内状态驱动，主题切换不再重建 Activity）。
 *
 * ## 设计
 * - 三态持久化：跟随系统 / 浅色 / 深色（[MODE]）
 * - 运行时唯一主题状态是 Compose `MutableState<Boolean>`（[darkState]），
 *   `LcTheme` 的调色板随该状态实时切换，因此切换主题可以播放**可打断**的圆形揭示动画；
 * - 冷启动时由 [applyColdStart]（Application）按保存模式设置一次系统资源夜间模式，
 *   保证启动窗口资源配色正确；之后运行期切换不再改系统模式、不重建 Activity；
 * - 颜色仍以 `colors.xml` + `values-night/colors.xml` 的 `lc_*` Token 为唯一来源，
 *   `LcTheme` 通过亮/暗两份 Configuration 的 `createConfigurationContext` 分别解析。
 */
object ThemeManager {

    private const val PREFS_NAME = "theme_prefs"
    private const val KEY_MODE = "theme_mode"

    /** 跟随系统。 */
    const val MODE_SYSTEM = 0

    /** 固定浅色。 */
    const val MODE_LIGHT = 1

    /** 固定深色。 */
    const val MODE_DARK = 2

    /** 当前实际显示的深浅状态（Compose 可观察，LcTheme 依赖它换色）。 */
    private val _darkState = mutableStateOf(false)
    val darkState: State<Boolean> get() = _darkState

    private var initialized = false

    /**
     * 一次可打断的主题圆形揭示状态。
     *
     * 屏幕由两层叠加：圆外是 [snapshot]（旧主题截图，失败时用旧主题画布色），
     * 圆内是实时渲染的 [liveDark] 主题界面；用户再次点击时只在
     * [snapshotDark] 与 [liveDark] 两个目标间翻转，圆半径从当前进度反向/正向继续，
     * 到边界后由 [settleReveal] 结算并清理。
     */
    data class RevealState(
        val id: Int,
        val snapshot: Bitmap?,
        val originX: Float,
        val originY: Float,
        val snapshotDark: Boolean,
        val liveDark: Boolean,
    )

    var revealState by mutableStateOf<RevealState?>(null)
        private set

    /** 揭示目标：true = 展开到实时新主题（半径→1）；false = 收缩回旧主题快照（半径→0）。 */
    var revealTargetLive by mutableStateOf(true)
        private set

    private var revealSequence = 0

    /** 读取已保存的模式（默认跟随系统）。 */
    fun getMode(context: Context): Int =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_MODE, MODE_SYSTEM)

    /**
     * 冷启动时调用一次（Application.onCreate）：把保存的主题应用到系统资源夜间模式，
     * 让启动窗口 / 未组合前的资源底色与保存主题一致。
     * 运行期切换主题不再调用 [AppCompatDelegate.setDefaultNightMode]，避免 Activity 重建。
     */
    fun applyColdStart(context: Context) {
        val mode = getMode(context)
        AppCompatDelegate.setDefaultNightMode(toDelegateMode(mode))
        _darkState.value = resolveDark(context, mode)
        initialized = true
    }

    /** 每个 Activity onCreate 调用：初始化运行时状态，并在跟随系统模式下同步系统变化。 */
    fun ensureInitialized(context: Context) {
        if (!initialized) {
            _darkState.value = resolveDark(context, getMode(context))
            initialized = true
            return
        }
        // 跟随系统模式下系统深浅切换会重建 Activity，此时按新配置同步
        if (getMode(context) == MODE_SYSTEM && revealState == null) {
            val sysDark = systemIsDark(context)
            if (sysDark != _darkState.value) {
                _darkState.value = sysDark
            }
        }
    }

    /** 当前是否深色（优先返回运行时状态，未初始化时按保存模式/系统配置解析）。 */
    fun isDark(context: Context): Boolean =
        if (initialized) _darkState.value else resolveDark(context, getMode(context))

    private fun resolveDark(context: Context, mode: Int): Boolean = when (mode) {
        MODE_DARK -> true
        MODE_LIGHT -> false
        else -> systemIsDark(context)
    }

    private fun systemIsDark(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private fun toDelegateMode(mode: Int): Int = when (mode) {
        MODE_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
        MODE_DARK -> AppCompatDelegate.MODE_NIGHT_YES
        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    }

    private fun persistMode(context: Context, dark: Boolean) {
        val mode = if (dark) MODE_DARK else MODE_LIGHT
        // commit 而非 apply：切换后立即杀进程也不会丢失
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MODE, mode)
            .commit()
    }

    /**
     * 点击主题按钮的统一入口（由 MainActivity 捕获当前界面快照后调用）。
     *
     * - 当前没有揭示动画：记录旧主题快照与点击位置，切换运行时主题并开始展开；
     * - 揭示动画进行中：在「旧主题快照」与「实时新主题」之间翻转目标，
     *   半径从当前进度继续动画（可反向收缩 / 再展开），实现可打断。
     */
    fun onThemeToggleRequested(context: Context, originX: Float, originY: Float, snapshot: Bitmap?) {
        val existing = revealState
        if (existing != null) {
            // 打断：翻转目标，持续动画
            val newTargetLive = !revealTargetLive
            revealTargetLive = newTargetLive
            persistMode(context, if (newTargetLive) existing.liveDark else existing.snapshotDark)
            return
        }
        val oldDark = isDark(context)
        val newDark = !oldDark
        revealSequence += 1
        revealState = RevealState(
            id = revealSequence,
            snapshot = snapshot,
            originX = originX,
            originY = originY,
            snapshotDark = oldDark,
            liveDark = newDark,
        )
        revealTargetLive = true
        persistMode(context, newDark)
        // 动画期间圆外为旧主题，系统栏图标先沿用旧主题明暗；稳定后再切到最终主题
        applySystemBarIcons(context, oldDark)
        _darkState.value = newDark
    }

    /** 无动画即时切换（保留给可能的程序化入口）。 */
    fun toggle(context: Context) {
        val newDark = !isDark(context)
        persistMode(context, newDark)
        revealState = null
        _darkState.value = newDark
        applySystemBarIcons(context, newDark)
    }

    /** 揭示动画到达边界后结算：落到最终主题并清理快照层。 */
    fun settleReveal(context: Context, targetLive: Boolean) {
        val existing = revealState ?: return
        val finalDark = if (targetLive) existing.liveDark else existing.snapshotDark
        _darkState.value = finalDark
        revealState = null
        applySystemBarIcons(context, finalDark)
    }

    /** 设为跟随系统（当前设置页未直接使用，保留指挥统一状态）。 */
    fun followSystem(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MODE, MODE_SYSTEM)
            .apply()
        revealState = null
        val dark = systemIsDark(context)
        _darkState.value = dark
        applySystemBarIcons(context, dark)
    }

    /** 按指定深浅取画布底色（不依赖当前 Activity 资源配置，供揭示兜底底色使用）。 */
    fun canvasColor(context: Context, dark: Boolean): Int {
        val config = Configuration(context.resources.configuration)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        val ctx = context.createConfigurationContext(config)
        return ContextCompat.getColor(ctx, R.color.lc_canvas)
    }

    /** 更新宿主 Activity 的系统栏图标明暗。 */
    fun applySystemBarIcons(context: Context, dark: Boolean) {
        var c: Context? = context
        var activity: Activity? = null
        while (c is ContextWrapper) {
            if (c is Activity) {
                activity = c
                break
            }
            c = c.baseContext
        }
        val act = activity ?: return
        val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
}
