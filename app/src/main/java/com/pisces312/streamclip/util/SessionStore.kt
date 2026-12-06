package com.pisces312.streamclip.util

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 操作记忆（跨进程重启的轻量状态存储）。
 *
 * ## 解决什么问题
 * 页面状态原本只活在内存里（ViewPager2 的 `offscreenPageLimit` 常驻），
 * 用户退出 App 或被系统回收后，**导航位置与已选媒体/参数全部丢失**，回到了首屏初始态。
 *
 * ## 存什么（不做队列）
 * - 导航：底部模块 index、各模块组内 tab index；
 * - 输入：各页面已选媒体 URI 与关键参数（截取区间、压缩配置、音频格式、命令文本、元数据表单）。
 * - **不存**：合并队列 / 批量待处理列表（属于任务数据，恢复语义复杂，等需要再做）。
 *
 * ## 为什么不用 DataStore / JSON
 * 字段都是零散基础类型，SharedPreferences 按 `page.key` 平铺最稳：
 * 单字段写入失败不会污染其他字段（JSON 整体序列化一旦结构变化就要迁移）。
 *
 * ## URI 可读性
 * SAF 授权在重启后可能失效，恢复前必须用 [isUriReadable] 探测；
 * 选择文件后调用 [takeUriPermission] 把授权持久化，否则重启必然读不到。
 */
object SessionStore {

    private const val PREFS = "streamclip_session"
    private const val KEY_MODULE = "nav.module"
    private const val KEY_TAB_PREFIX = "nav.tab."

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ===================== 导航 =====================

    /** 记住底部导航选中的模块。 */
    fun setModuleIndex(context: Context, index: Int) {
        prefs(context).edit().putInt(KEY_MODULE, index).apply()
    }

    /** 上次停留的模块（默认 0）。 */
    fun moduleIndex(context: Context): Int = prefs(context).getInt(KEY_MODULE, 0)

    /** 记住某个模块组内选中的子页。 */
    fun setTabIndex(context: Context, groupId: String, index: Int) {
        prefs(context).edit().putInt(KEY_TAB_PREFIX + groupId, index).apply()
    }

    /** 某个模块组上次停留的子页（默认 0）。 */
    fun tabIndex(context: Context, groupId: String): Int =
        prefs(context).getInt(KEY_TAB_PREFIX + groupId, 0)

    // ===================== 页面输入 =====================

    private fun pageKey(page: String, key: String) = "page.$page.$key"

    fun putString(context: Context, page: String, key: String, value: String?) {
        prefs(context).edit().putString(pageKey(page, key), value).apply()
    }

    fun string(context: Context, page: String, key: String, def: String? = null): String? =
        prefs(context).getString(pageKey(page, key), def)

    fun putInt(context: Context, page: String, key: String, value: Int) {
        prefs(context).edit().putInt(pageKey(page, key), value).apply()
    }

    fun int(context: Context, page: String, key: String, def: Int = 0): Int =
        prefs(context).getInt(pageKey(page, key), def)

    fun putBoolean(context: Context, page: String, key: String, value: Boolean) {
        prefs(context).edit().putBoolean(pageKey(page, key), value).apply()
    }

    fun boolean(context: Context, page: String, key: String, def: Boolean = false): Boolean =
        prefs(context).getBoolean(pageKey(page, key), def)

    /** 清空某页草稿（媒体不可用 / 用户清空内容时）。 */
    fun clearPage(context: Context, page: String) {
        val p = prefs(context)
        val prefix = "page.$page."
        p.edit().apply {
            p.all.keys.filter { it.startsWith(prefix) }.forEach { remove(it) }
        }.apply()
    }

    // ===================== SAF URI =====================

    /** 把一次性读授权升级为持久授权，保证 App 重启后仍能读同一个 URI。 */
    fun takeUriPermission(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    /** 持久化 URI 当前是否仍可读（授权失效 / 文件被删都会返回 false）。 */
    fun isUriReadable(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.openInputStream(uri)?.use { true } ?: false
    }.getOrDefault(false)
}
