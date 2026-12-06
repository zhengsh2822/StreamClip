package com.pisces312.streamclip.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.viewpager2.widget.ViewPager2
import com.pisces312.streamclip.adapter.GroupTabAdapter
import com.pisces312.streamclip.databinding.FragmentGroupPagerBinding
import com.pisces312.streamclip.model.ModuleGroup
import com.pisces312.streamclip.model.ModuleGroups
import com.pisces312.streamclip.ui.widget.applyFloatingHeaderInset
import com.pisces312.streamclip.ui.widget.applyFloatingNavInset
import com.pisces312.streamclip.util.SessionStore

/**
 * 顶部 tab 的回写契约。
 *
 * 顶部 tab 现在由主界面的悬浮顶栏持有（见 activity_main 的 headerTabStrip），
 * 组容器只负责切页，切完通过这个接口把高亮同步回去。
 */
interface GroupTabHost {

    /** 组内子页发生切换时调用（冷启动恢复、点击 tab、外部切换都会走到）。 */
    fun onGroupTabChanged(groupId: String, index: Int)
}

/**
 * 一级分组容器：只承载组内子页面。
 *
 * ## 为什么没有顶部 tab
 * 顶部 tab 必须和标题栏一起浮在内容之上，才能做到「内容从 tab 下方穿过、被顶栏雾面吃掉」。
 * 它已上提到 [com.pisces312.streamclip.MainActivity] 的悬浮顶栏；
 * 若留在这里占位，悬浮顶栏会把它整个盖住（历史踩坑）。
 *
 * ## 为什么内层用 ViewPager2 而不是 replace
 * ViewPager2 + FragmentStateAdapter 会保留已加载 Fragment 的状态
 * （例如无损截取页已选好的视频，切到合并页再回来仍在）；
 * 同时禁用横向手势，既不会与外层 ViewPager2 争夺滑动，也不影响顶部 tab 拖动。
 */
class GroupPagerFragment : Fragment() {

    private var _binding: FragmentGroupPagerBinding? = null
    private val binding get() = _binding!!

    private lateinit var group: ModuleGroup

    /** 所属分组 id：供 [com.pisces312.streamclip.adapter.GroupPagerAdapter] 在重建后从 FragmentManager 反查。 */
    val groupId: String get() = group.id

    /** 悬浮避让回调：随视图创建注册、随视图销毁注销，避免重复注册叠加。 */
    private val insetCallback = object : FragmentManager.FragmentLifecycleCallbacks() {
        override fun onFragmentViewCreated(
            fm: FragmentManager,
            f: Fragment,
            v: View,
            savedInstanceState: Bundle?
        ) {
            v.applyFloatingNavInset()
            v.applyFloatingHeaderInset()
        }
    }

    /** 上次分发的系统导航栏高度（px）：用于过滤无关的 insets 变化。 */
    private var lastNavInsetBottom = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val groupId = requireArguments().getString(ARG_GROUP_ID).orEmpty()
        group = ModuleGroups.ALL.firstOrNull { it.id == groupId } ?: ModuleGroups.ALL[0]
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentGroupPagerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // 悬浮避让：只在本容器（主界面 ViewPager2 内）里加，
        // 独立 Activity 复用同一批 Fragment 时没有悬浮顶栏/导航，不能加。
        childFragmentManager.registerFragmentLifecycleCallbacks(insetCallback, true)
        // 主题重建时子 Fragment 由 FragmentManager 直接恢复，其视图可能**早于**这里创建，
        // 生命周期回调补不到它们 —— 立即对已存在的子视图补注册一次。
        refreshChildInsets()

        // 系统栏高度变化（切手势/三键导航、分屏、折叠屏展开）时避让值会变，
        // 已创建的子页面需要重新量一次；只在 navigationBars 真的变了才刷新，
        // 避免键盘等无关 insets 抖动引发反复 relayout。
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            if (navBottom != lastNavInsetBottom) {
                lastNavInsetBottom = navBottom
                refreshChildInsets()
            }
            insets
        }

        val adapter = GroupTabAdapter(this, group.tabIds)
        binding.innerPager.adapter = adapter
        // 禁用手势：切换只由顶部 tab 驱动，避免与外层 ViewPager2 抢滑动
        binding.innerPager.isUserInputEnabled = false
        binding.innerPager.offscreenPageLimit = 1

        // 操作记忆：恢复该模块组上次停留的子页（冷启动后直接回到离开时的页面）
        val savedTab = SessionStore.tabIndex(requireContext(), group.id)
            .coerceIn(0, (group.tabIds.size - 1).coerceAtLeast(0))
        if (savedTab > 0) {
            binding.innerPager.setCurrentItem(savedTab, false)
        }

        // 子页面被其他入口切换时，回写顶部 tab 高亮
        binding.innerPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                (activity as? GroupTabHost)?.onGroupTabChanged(group.id, position)
                // 操作记忆：记住该模块组停留的子页
                SessionStore.setTabIndex(requireContext(), group.id, position)
                // 离屏页面切过来时只是 RecyclerView 滚动，不一定触发 window 级 layout，
                // 常驻 GlobalLayout 补不到量 —— 翻页是确定时机，必须在这里补一次。
                binding.innerPager.post { refreshChildInsets() }
            }
        })
    }

    /** 顶部 tab 点击后由主界面转发过来。 */
    fun selectTab(index: Int) {
        if (_binding == null || index !in group.tabIds.indices) return
        binding.innerPager.setCurrentItem(index, true)
    }

    /** 重新量一次所有已创建子页面的顶部与底部避让（幂等）。 */
    fun refreshChildInsets() {
        childFragmentManager.fragments.forEach {
            it.view?.applyFloatingNavInset()
            it.view?.applyFloatingHeaderInset()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        childFragmentManager.unregisterFragmentLifecycleCallbacks(insetCallback)
        binding.innerPager.adapter = null
        _binding = null
    }

    companion object {
        private const val ARG_GROUP_ID = "group_id"

        fun newInstance(groupId: String): GroupPagerFragment = GroupPagerFragment().apply {
            arguments = Bundle().apply { putString(ARG_GROUP_ID, groupId) }
        }
    }
}
