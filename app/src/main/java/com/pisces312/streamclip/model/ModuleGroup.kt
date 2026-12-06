package com.pisces312.streamclip.model

import androidx.annotation.StringRes
import com.pisces312.streamclip.BuildConfig
import com.pisces312.streamclip.R

/**
 * 一级模块分组。
 *
 * 把原本平铺在导航栏里的 9 个功能收敛为 4 大类，底部悬浮导航只承载这 4 项，
 * 组内子模块由页面顶部的可拖 tab 切换（[tabIds]）。
 *
 * 信息层级：
 * - L1 底部导航 = 4 大类
 * - L2 顶部 tab   = 组内子模块（单模块组自动隐藏）
 * - L3 内容区     = 参数卡 / 队列 / 表单
 *
 * ## 文案必须走资源
 * 模块标题/副标题一律用 `@StringRes`，由使用处 `getString()` 取文案。
 * （历史坑：这里曾直接写死中文字符串，导致底部导航与顶栏标题**永远不跟随语言切换**。）
 */
data class ModuleGroup(
    /** 分组标识。 */
    val id: String,
    /** 底部导航标题（字符串资源）。 */
    @StringRes val titleRes: Int,
    /** 顶栏副标题（字符串资源）。 */
    @StringRes val subtitleRes: Int,
    /** 底部导航图标。 */
    val iconRes: Int,
    /** 组内子模块 id 列表，对应 [com.pisces312.streamclip.adapter.MainPagerAdapter] 的 tab id。 */
    val tabIds: List<String>
) {
    /** 是否只有一个子模块（此时隐藏顶部 tab）。 */
    val isSingle: Boolean get() = tabIds.size <= 1
}

/**
 * 4 大类模块定义。
 *
 * 注意：`native_compress`（视频压缩·原生，MediaCodec 方案）仅 Debug 包可见，
 * 追加到视频组末尾；Release 包自动隐藏。
 */
object ModuleGroups {

    private val videoTabs: List<String> = if (BuildConfig.DEBUG) {
        listOf("trim", "merge", "compress", "native_compress")
    } else {
        listOf("trim", "merge", "compress")
    }

    val ALL: List<ModuleGroup> = listOf(
        ModuleGroup(
            id = "video",
            titleRes = R.string.module_video_title,
            subtitleRes = R.string.module_video_subtitle,
            iconRes = R.drawable.ic_video,
            tabIds = videoTabs
        ),
        ModuleGroup(
            id = "audio",
            titleRes = R.string.module_audio_title,
            subtitleRes = R.string.module_audio_subtitle,
            iconRes = R.drawable.ic_audio,
            tabIds = listOf("extract", "audio_compress", "audio_editor")
        ),
        ModuleGroup(
            id = "command",
            titleRes = R.string.module_command_title,
            subtitleRes = R.string.module_command_subtitle,
            iconRes = R.drawable.ic_terminal,
            tabIds = listOf("custom")
        ),
        ModuleGroup(
            id = "metadata",
            titleRes = R.string.module_metadata_title,
            subtitleRes = R.string.module_metadata_subtitle,
            iconRes = R.drawable.ic_info,
            tabIds = listOf("metadata")
        )
    )

    /** 所有子模块 tab id（用于渲染顶部 tab 标题）。 */
    val ALL_TAB_IDS: List<String> = ALL.flatMap { it.tabIds }.distinct()

    /** 组内 tab 标题。 */
    fun tabTitle(context: android.content.Context, tabId: String): String = when (tabId) {
        "trim" -> context.getString(R.string.title_trim)
        "trim2" -> context.getString(R.string.title_trim2)
        "merge" -> context.getString(R.string.title_merge)
        "extract" -> context.getString(R.string.title_extract)
        "compress" -> context.getString(R.string.title_compress)
        "native_compress" -> context.getString(R.string.title_native_compress)
        "audio_compress" -> context.getString(R.string.title_audio_compress)
        "audio_editor" -> context.getString(R.string.title_audio_editor)
        "custom" -> context.getString(R.string.title_custom)
        "metadata" -> context.getString(R.string.title_metadata)
        else -> ""
    }
}
