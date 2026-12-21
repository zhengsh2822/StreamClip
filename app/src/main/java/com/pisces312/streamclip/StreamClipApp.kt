package com.pisces312.streamclip

import android.app.Application
import com.pisces312.streamclip.util.ThemeManager

/** 应用入口：冷启动按保存的主题模式应用一次系统夜间资源（运行期切换主题不再重建 Activity）。 */
class StreamClipApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ThemeManager.applyColdStart(this)
    }
}
