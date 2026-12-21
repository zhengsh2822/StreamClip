package com.pisces312.streamclip.ui.state

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import com.pisces312.streamclip.R
import com.pisces312.streamclip.util.TabOrderManager

data class TabOrderEntry(val id: String, val title: String, val iconRes: Int)

/** 功能排序页状态。 */
@Stable
class TabOrderState {
    val items = mutableStateListOf<TabOrderEntry>()
    private var loaded = false

    fun load(ctx: Context, currentTabs: Array<String>?) {
        if (loaded) return
        loaded = true
        val titles = mapOf(
            "trim" to R.string.title_trim,
            "trim2" to R.string.title_trim2,
            "merge" to R.string.title_merge,
            "extract" to R.string.title_extract,
            "compress" to R.string.title_compress,
            "native_compress" to R.string.title_native_compress,
            "audio_compress" to R.string.title_audio_compress,
            "audio_editor" to R.string.title_audio_editor,
            "custom" to R.string.title_custom,
            "metadata" to R.string.title_metadata,
        )
        if (currentTabs != null) {
            currentTabs.mapNotNull { title ->
                val id = titles.entries.find { ctx.getString(it.value) == title }?.key ?: return@mapNotNull null
                val iconRes = TabOrderManager.TAB_ICONS[id] ?: return@mapNotNull null
                TabOrderEntry(id, title, iconRes)
            }.let { items.addAll(it) }
        } else {
            TabOrderManager.getOrder(ctx).mapNotNull { id ->
                val titleRes = titles[id] ?: return@mapNotNull null
                val iconRes = TabOrderManager.TAB_ICONS[id] ?: return@mapNotNull null
                TabOrderEntry(id, ctx.getString(titleRes), iconRes)
            }.let { items.addAll(it) }
        }
    }

    fun reload(ctx: Context) {
        loaded = false
        items.clear()
        load(ctx, null)
    }

    fun move(from: Int, to: Int) {
        if (from !in items.indices || to !in items.indices || from == to) return
        val item = items.removeAt(from)
        items.add(to, item)
    }

    fun currentOrder(): List<String> = items.map { it.id }
}
