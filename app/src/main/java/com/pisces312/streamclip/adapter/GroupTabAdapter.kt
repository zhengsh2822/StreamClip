package com.pisces312.streamclip.adapter

import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.pisces312.streamclip.fragment.AudioCompressFragment
import com.pisces312.streamclip.fragment.AudioEditorFragment
import com.pisces312.streamclip.fragment.CompressFragment
import com.pisces312.streamclip.fragment.CustomCommandFragment
import com.pisces312.streamclip.fragment.ExtractFragment
import com.pisces312.streamclip.fragment.MergeFragment
import com.pisces312.streamclip.fragment.MetadataFragment
import com.pisces312.streamclip.fragment.NativeCompressFragment
import com.pisces312.streamclip.fragment.Trim2Fragment
import com.pisces312.streamclip.fragment.TrimSimpleFragment

/**
 * 组内子模块适配器。
 *
 * 与 [MainPagerAdapter] 的区别：这里只承载**单个分组内部**的 2-4 个子模块，
 * 由页面顶部的可拖 tab 驱动切换（内层 ViewPager2 已禁用横向手势）。
 */
class GroupTabAdapter(
    fragment: Fragment,
    private val tabIds: List<String>
) : FragmentStateAdapter(fragment) {

    override fun getItemCount(): Int = tabIds.size

    override fun createFragment(position: Int): Fragment = createTabFragment(tabIds[position])

    companion object {
        /** 按 tab id 创建对应 Fragment（新架构与旧导航共用同一套映射）。 */
        fun createTabFragment(tabId: String): Fragment = when (tabId) {
            "trim" -> TrimSimpleFragment()
            "trim2" -> Trim2Fragment()
            "merge" -> MergeFragment()
            "extract" -> ExtractFragment()
            "compress" -> CompressFragment()
            "native_compress" -> NativeCompressFragment()
            "audio_compress" -> AudioCompressFragment()
            "audio_editor" -> AudioEditorFragment()
            "custom" -> CustomCommandFragment()
            "metadata" -> MetadataFragment()
            else -> throw IllegalArgumentException("Unknown tab: $tabId")
        }
    }
}
