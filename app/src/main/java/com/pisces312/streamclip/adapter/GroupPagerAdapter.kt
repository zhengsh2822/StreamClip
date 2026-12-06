package com.pisces312.streamclip.adapter

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.pisces312.streamclip.fragment.GroupPagerFragment
import com.pisces312.streamclip.model.ModuleGroup

/**
 * 一级分组适配器：底部悬浮导航的 4 个大类页面。
 *
 * 每页是 [GroupPagerFragment]，内部再承载组内的 2-4 个子模块。
 */
class GroupPagerAdapter(
    private val activity: FragmentActivity,
    private val groups: List<ModuleGroup>
) : FragmentStateAdapter(activity) {

    /** position → 已创建的组页面。顶部 tab 的点击需要转发给当前组。 */
    private val created = HashMap<Int, GroupPagerFragment>()

    override fun getItemCount(): Int = groups.size

    override fun createFragment(position: Int): Fragment =
        GroupPagerFragment.newInstance(groups[position].id).also { created[position] = it }

    /**
     * 已创建的组页面；外层 ViewPager2 会常驻全部页面，通常都非空。
     *
     * **重建后必须兜底**：Activity 重建（主题切换）时 FragmentStateAdapter 走 `restoreState()`，
     * 从 FragmentManager 把原 Fragment 恢复回来，**不会再调用 [createFragment]**，
     * 于是 `created` 是空的。不回退到 FragmentManager 查找的话，
     * 顶部 tab 的点击转发不到组容器 —— 表现为「tab 高亮动了、内容却不切换」。
     */
    fun groupAt(position: Int): GroupPagerFragment? {
        created[position]?.let { return it }
        val groupId = groups.getOrNull(position)?.id ?: return null
        return activity.supportFragmentManager.fragments
            .filterIsInstance<GroupPagerFragment>()
            .firstOrNull { it.groupId == groupId }
    }
}
