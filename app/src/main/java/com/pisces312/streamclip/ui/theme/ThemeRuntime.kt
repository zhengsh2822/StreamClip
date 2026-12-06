package com.pisces312.streamclip.ui.theme

import android.content.Context

/**
 * 主题变化感知。
 *
 * 仅为 `Lc*` 组件保留的能力入口：它们的颜色是代码里取的（不经 XML 属性），
 * 若将来引入运行时换肤，需要由组件自己用新主题的 Context 重新取色。
 *
 * **当前没有调用方**：主题切换走 `setDefaultNightMode` 重建 Activity，
 * XML 与代码都会按新资源重新求值，不需要这套机制。
 */
interface ThemeAware {

    /** 主题已变：用 [themedContext] 重新读 Token 并刷新自身绘制。 */
    fun onThemeChanged(themedContext: Context)
}
