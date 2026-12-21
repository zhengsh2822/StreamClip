package com.pisces312.streamclip.ui.state

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pisces312.streamclip.R
import com.pisces312.streamclip.util.LocaleHelper
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** 设置页状态：从 SettingsManager / LocaleHelper 读取，写操作后 refresh 同步。 */
@Stable
class SettingsState {

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var useSourceDir by mutableStateOf(false)
    var addTimestamp by mutableStateOf(false)
    var keepScreenOn by mutableStateOf(false)
    var currentPath by mutableStateOf("")
    var cacheSizeText by mutableStateOf("")
    var languageText by mutableStateOf("")
    var checkingUpdate by mutableStateOf(false)
    var updateValue by mutableStateOf("")

    fun refresh(ctx: Context) {
        useSourceDir = SettingsManager.isUseSourceDir(ctx)
        addTimestamp = SettingsManager.isAddTimestamp(ctx)
        keepScreenOn = SettingsManager.isKeepScreenOn(ctx)
        currentPath = if (useSourceDir) {
            ctx.getString(R.string.same_as_source)
        } else {
            SettingsManager.getCustomOutputPath(ctx) ?: ctx.getString(R.string.not_set)
        }
        cacheSizeText = SettingsManager.formatSize(SettingsManager.getCacheSize(ctx))
        languageText = when (LocaleHelper.getLanguage(ctx)) {
            LocaleHelper.LANGUAGE_ZH -> ctx.getString(R.string.language_zh)
            LocaleHelper.LANGUAGE_EN -> ctx.getString(R.string.language_en)
            else -> ctx.getString(R.string.language_follow_system)
        }
    }

    fun dispose() {
        scope.cancel()
    }
}
