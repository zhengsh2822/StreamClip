package com.pisces312.streamclip

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.viewpager2.widget.ViewPager2
import com.pisces312.streamclip.adapter.GroupPagerAdapter
import com.pisces312.streamclip.databinding.ActivityMainBinding
import com.pisces312.streamclip.model.ModuleGroup
import com.pisces312.streamclip.model.ModuleGroups
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.fragment.GroupPagerFragment
import com.pisces312.streamclip.fragment.GroupTabHost
import com.pisces312.streamclip.ui.widget.FloatingNavInset
import com.pisces312.streamclip.ui.widget.LcCapsuleNav
import com.pisces312.streamclip.ui.widget.applyPressSpring
import com.pisces312.streamclip.util.CrashHandler
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.SessionStore
import com.pisces312.streamclip.util.ThemeManager
import com.pisces312.streamclip.util.showImmersive

/**
 * 主界面。
 *
 * ## 信息架构（三级）
 * - **L1 底部悬浮导航**：视频 / 音频 / 命令 / 元数据（4 大类）
 * - **L2 组内顶部 tab**：每个大类内部的 2-4 个子模块（单模块组自动隐藏）
 * - **L3 内容区**：各子模块自己的参数卡 / 队列 / 表单
 *
 * ## 布局骨架
 * ```
 * FrameLayout
 * ├── 顶栏（动态标题 + 「轻剪辑」徽章 + 设置入口）
 * ├── ViewPager2 × 4 页（paddingBottom 为悬浮导航预留）
 * └── LcCapsuleNav（浮在内容之上；与顶部 tab 同一组件，dragEnabled=false）
 * ```
 */
class MainActivity : BaseActivity(), GroupTabHost {

    /** 主界面有悬浮雾面顶栏，内容需要从状态栏下方穿过。 */
    override val drawsBehindStatusBar: Boolean get() = true

    private lateinit var binding: ActivityMainBinding
    private val groups = ModuleGroups.ALL

    /** 首次创建（非配置变更/主题重建）：只有此时才用操作记忆恢复模块位置。 */
    private var firstCreate = false

    /** 主题切换防重入：重建前连点会叠加多次 setDefaultNightMode。 */
    private var themeSwitching = false

    companion object {
        private const val PERMISSION_REQUEST_CODE = 100
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 初始化日志收集器和崩溃处理器
        LogCollector.init(this)
        CrashHandler(this).install()

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        firstCreate = savedInstanceState == null

        applyNavWindowInsets()
        applyHeaderWindowInsets()
        checkPermissions()
        setupGroups()

        // 检查是否有崩溃日志
        checkCrashLog()
    }

    // ===================== 悬浮导航 =====================

    /**
     * 底部导航跟随系统栏。
     *
     * - 手势导航：系统栏 inset 很小（部分 ROM 为 0），胶囊保持贴近屏幕底，不低于历史 26dp；
     * - 三键导航：inset = 系统导航栏高度（约 48dp），胶囊自动抬高到导航栏之上，不再压住系统按钮。
     *
     * 内容避让**不读这里的数值**，而是由 [FloatingNavInset] 实测导航在屏幕上的位置得出，
     * 所以这里调整 margin 后不需要再通知各页面。
     */
    private fun applyNavWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNav) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val params = view.layoutParams as ViewGroup.MarginLayoutParams
            val margin = maxOf(
                FloatingNavInset.NAV_MARGIN_MIN_DP.dp.toInt(),
                FloatingNavInset.NAV_MARGIN_BOTTOM_DP.dp.toInt() + bars.bottom
            )
            if (params.bottomMargin != margin) {
                params.bottomMargin = margin
                view.layoutParams = params
            }
            insets
        }
    }

    /**
     * 悬浮顶栏跟随状态栏高度。
     *
     * 顶栏是「上实下虚」：状态栏那一段由 headerStatusBg 用纯色铺满（100% 不透明），
     * 保证深色/浅色内容滚过时状态栏图标都清晰；标题行与 tab 才开始往下渐变。
     */
    private fun applyHeaderWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.headerBar) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val statusBg = binding.headerStatusBg
            if (statusBg.layoutParams.height != bars.top) {
                statusBg.layoutParams = statusBg.layoutParams.apply { height = bars.top }
            }
            insets
        }

        // 顶栏高度变化（状态栏高度变化、标题行换行）后，各页面顶部避让需要重算。
        // 监听顶栏底边：paddingTop 变化与内容换行都会让它改变。
        binding.headerBar.addOnLayoutChangeListener { _, _, _, _, bottom, _, _, _, oldBottom ->
            if (bottom != oldBottom) refreshPageInsets()
        }
    }

    /** 让所有已创建页面重新量一次顶部与底部避让（幂等）。 */    private fun refreshPageInsets() {
        val adapter = binding.viewPager.adapter as? GroupPagerAdapter ?: return
        for (position in 0 until groups.size) {
            adapter.groupAt(position)?.refreshChildInsets()
        }
    }

    // ===================== 顶部 tab =====================

    /** 按当前大类刷新顶部 tab（单模块组隐藏）。 */
    private fun setupHeaderTabs(group: ModuleGroup) {
        val strip = binding.headerTabStrip
        if (group.isSingle) {
            strip.visibility = View.GONE
            return
        }
        strip.visibility = View.VISIBLE
        strip.dragEnabled = true
        strip.items = group.tabIds.map { LcCapsuleNav.Item(ModuleGroups.tabTitle(this, it)) }
        strip.onSelected = { index ->
            (binding.viewPager.adapter as? GroupPagerAdapter)
                ?.groupAt(binding.viewPager.currentItem)
                ?.selectTab(index)
        }
        // 冷启动恢复：高亮停在离开时那一页（ViewPager2 的恢复回调早于这里，不能只靠它）
        val saved = SessionStore.tabIndex(this, group.id)
            .coerceIn(0, (group.tabIds.size - 1).coerceAtLeast(0))
        strip.selectSilently(saved)
    }

    /** 组内子页切换后回写高亮；只接受当前大类的通知，避免离屏组串改。 */
    override fun onGroupTabChanged(groupId: String, index: Int) {
        val current = groups.getOrNull(binding.viewPager.currentItem) ?: return
        if (current.id != groupId) return
        if (binding.headerTabStrip.selectedIndex != index) {
            binding.headerTabStrip.selectSilently(index)
        }
    }

    override fun onResume() {
        super.onResume()
        // 重建完成后恢复可点击：万一重建被跳过，标记不能永久卡住（会表现为"点不动"）
        themeSwitching = false
    }

    // ===================== 4 大模块 =====================

    private fun setupGroups() {
        // 操作记忆：**必须在设置 adapter 之前**读出上次模块。
        // ViewPager2 首次布局会回调 onPageSelected(0)，那里会把 moduleIndex 写成 0，
        // 先读后写才不会被初始的 0 覆盖（实测踩坑：晚读永远是 0，恢复失效）。
        val savedModule = if (firstCreate) {
            SessionStore.moduleIndex(this).coerceIn(0, groups.size - 1)
        } else {
            -1
        }

        // 顶部 tab 拖动时不要让外层跟着横向滚动：外层仍允许左右滑动切换大类
        binding.viewPager.adapter = GroupPagerAdapter(this, groups)
        // 全部 4 页常驻，保证组内已选素材、参数在切走后不丢失
        binding.viewPager.offscreenPageLimit = groups.size - 1

        // 底部悬浮导航（与顶部 tab 同一个组件；同样支持按住拖动选择）
        binding.bottomNav.dragEnabled = true
        binding.bottomNav.items = groups.map {
            LcCapsuleNav.Item(getString(it.titleRes), it.iconRes)
        }
        binding.bottomNav.onSelected = { index ->
            binding.viewPager.setCurrentItem(index, true)
        }

        // 关键：不要硬设 0。主题切换会重建 Activity，ViewPager2 会恢复到上次的位置，
        // 若这里先写死 0，随后 onPageSelected 又把滑块弹到恢复位置，看起来就是"胶囊自己跑了一格"。
        // 冷启动（firstCreate）则用操作记忆恢复到上次停留的模块。
        binding.viewPager.post {
            val restored = if (savedModule >= 0) savedModule else binding.viewPager.currentItem
            if (savedModule >= 0 && restored != binding.viewPager.currentItem) {
                binding.viewPager.setCurrentItem(restored, false)
            }
            binding.bottomNav.selectSilently(restored)
            updateHeader(restored)
        }

        // 设置：右上角进入独立页面（不进导航栏）
        binding.btnQuickSettings.setOnClickListener {
            startActivity(Intent(this, com.pisces312.streamclip.ui.SettingsActivity::class.java))
        }

        // 深浅色切换：图标反映"可切换到哪一模式"
        updateThemeToggleIcon()
        binding.btnThemeToggle.applyPressSpring()
        binding.btnQuickSettings.applyPressSpring()
        binding.btnThemeToggle.setOnClickListener { view ->
            // 重建前挡住连点：揭示动画播完（Activity 重建完成）才允许再次点击
            if (themeSwitching) return@setOnClickListener
            themeSwitching = true
            ThemeManager.rememberRevealOrigin(view)
            ThemeManager.toggle(this)
        }

        binding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                // 页面被外部切换时用弹簧动画回写导航（不能用 selectSilently，否则滑块会瞬移跳变）
                binding.bottomNav.animateTo(position)
                updateHeader(position)
                // 操作记忆：记住当前模块，下次冷启动回到这里
                SessionStore.setModuleIndex(this@MainActivity, position)
                // 离屏大类的页面切过来时只是 RecyclerView 滚动，不一定触发 window 级 layout，
                // 常驻 GlobalLayout 补不到量 —— 翻页是确定时机，必须在这里补一次。
                binding.viewPager.post { refreshPageInsets() }
            }
        })

    }

    /** 顶栏标题与组内 tab 随大类切换。 */
    private fun updateHeader(position: Int) {
        val group = groups.getOrNull(position) ?: return
        binding.tvModuleTitle.text = getString(group.titleRes)
        setupHeaderTabs(group)
    }

    /** 切换按钮图标：当前深色显示太阳（点击转浅色），当前浅色显示月亮。 */
    private fun updateThemeToggleIcon() {
        val dark = com.pisces312.streamclip.util.ThemeManager.isDark(this)
        binding.btnThemeToggle.setImageResource(
            if (dark) R.drawable.ic_sun else R.drawable.ic_moon
        )
    }

    // ===================== 弹窗与权限 =====================

    private fun checkCrashLog() {
        if (LogCollector.hasCrashLog(this)) {
            com.pisces312.streamclip.ui.LcAlert.show(
                context = this,
                title = getString(R.string.crash_detected),
                message = getString(R.string.view_crash_log),
                positive = getString(R.string.yes),
                negative = getString(R.string.no),
                onPositive = { startActivity(Intent(this, LogActivity::class.java)) },
                onNegative = { LogCollector.clearCrashLog(this) },
                cancelable = false
            )
        }
    }

    private fun handleMenuItem(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_settings -> {
                startActivity(Intent(this, com.pisces312.streamclip.ui.SettingsActivity::class.java))
                true
            }
            R.id.action_logs -> {
                startActivity(Intent(this, LogActivity::class.java))
                true
            }
            R.id.action_help -> {
                com.pisces312.streamclip.ui.CommonDialogs.showGuide(this)
                true
            }
            R.id.action_about -> {
                com.pisces312.streamclip.ui.CommonDialogs.showAbout(this)
                true
            }
            R.id.action_tab_order -> {
                startActivity(Intent(this, com.pisces312.streamclip.ui.TabOrderActivity::class.java))
                true
            }
            else -> false
        }
    }

    private fun checkPermissions() {
        // Android 11+: request MANAGE_EXTERNAL_STORAGE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                com.pisces312.streamclip.ui.LcAlert.show(
                    context = this,
                    title = getString(R.string.permission_required),
                    message = getString(R.string.permission_storage_desc),
                    positive = getString(R.string.go_to_settings),
                    negative = getString(R.string.cancel),
                    onPositive = {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    },
                    cancelable = false
                )
            }
        }

        val permissions = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.READ_MEDIA_VIDEO)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.READ_MEDIA_AUDIO)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }

        if (permissions.isNotEmpty()) {
            ActivityCompat.requestPermissions(
                this, permissions.toTypedArray(), PERMISSION_REQUEST_CODE
            )
        }
    }
}
