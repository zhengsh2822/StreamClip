package com.pisces312.streamclip.util

import androidx.appcompat.app.AlertDialog
import com.pisces312.streamclip.BaseActivity

/**
 * Dialog 沉浸式适配。
 *
 * Dialog / BottomSheetDialog / PopupWindow 各自持有**独立 Window**，
 * Activity 里调用的 enableEdgeToEdge 对它们完全无效，需要各自设置一遍，
 * 否则弹窗底部按钮会被导航条（小白条）压住。
 *
 * ## 用法
 * ```kotlin
 * AlertDialog.Builder(context)
 *     .setTitle(...)
 *     .setPositiveButton(...)
 *     .showImmersive()
 * ```
 */
fun AlertDialog.Builder.showImmersive(): AlertDialog {
    val dialog = create()
    dialog.setOnShowListener {
        BaseActivity.applyEdgeToEdge(dialog.window)
    }
    dialog.show()
    return dialog
}
