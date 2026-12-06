package com.pisces312.streamclip.ui

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.squircle.applySquircle
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.ui.squircle.lc
import com.pisces312.streamclip.ui.squircle.textSizeSp

/**
 * 主题化轻提示（替代系统 Toast）。
 *
 * ## 为什么不用系统 Toast
 * `Toast.makeText()` 的胶囊底色由**系统**主题决定，App 切到深色后它仍是浅色胶囊，
 * 与页面割裂；且无法加图标、无法控制与底部悬浮导航的相对位置。
 *
 * ## 行为
 * - 圆角胶囊 + 可选图标 + 文字，配色走 `lc_*` Token（自动跟随深浅色）
 * - 出现在底部悬浮导航上方，淡入 + 轻微上浮，2 秒后淡出
 * - 同一时刻只保留一个，重复调用会直接替换
 *
 * 用法：`LcToast.show(context, "请先选择视频", R.drawable.ic_play)`
 */
object LcToast {

    private var currentView: View? = null
    private var pendingDismiss: Runnable? = null

    /** 显示一条提示。 */
    @JvmStatic
    @JvmOverloads
    fun show(context: Context, message: CharSequence, iconRes: Int = 0) {
        val activity = context as? Activity ?: return
        val root = activity.window?.decorView as? ViewGroup ?: return
        if (activity.isFinishing || activity.isDestroyed) return

        dismissNow()

        val view = buildView(activity, message, iconRes)
        val lp = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM
            // 悬浮在底部导航（60dp + 10dp 边距）之上；再加手势条余量
            bottomMargin = 108f.dp.toInt()
            // 左右留边用 margin（MATCH_PARENT + margin 一定生效）
            marginStart = 16f.dp.toInt()
            marginEnd = 16f.dp.toInt()
        }

        root.addView(view, lp)
        currentView = view

        view.alpha = 0f
        view.translationY = 16f.dp
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(180)
            .start()

        val dismiss = Runnable { hide(view) }
        pendingDismiss = dismiss
        view.postDelayed(dismiss, 1900)
    }

    private fun buildView(context: Context, message: CharSequence, iconRes: Int): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(18f.dp.toInt(), 12f.dp.toInt(), 18f.dp.toInt(), 12f.dp.toInt())
            // 走主题 Token：浅色为深墨胶囊 + 白字，深色为浅灰胶囊 + 深字（见 colors 定义）
            applySquircle(
                radius = 22f.dp,
                fillColor = context.lc(R.color.lc_toast_bg),
                strokeColor = context.lc(R.color.lc_card_border),
                strokeWidth = 1f.dp,
                shadowColor = 0x33000000,
                shadowBlur = 12f.dp,
                shadowDy = 4f.dp
            )
        }

        if (iconRes != 0) {
            val icon = ImageView(context).apply {
                setImageResource(iconRes)
                setColorFilter(context.lc(R.color.lc_toast_text))
                val size = 18f.dp.toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = 8f.dp.toInt()
                }
            }
            row.addView(icon)
        }

        val text = TextView(context).apply {
            this.text = message
            textSize = context.textSizeSp(R.dimen.text_body)
            includeFontPadding = false
            setTextColor(context.lc(R.color.lc_toast_text))
            typeface = ResourcesCompat.getFont(context, R.font.font_misans)
                ?: Typeface.DEFAULT
        }
        row.addView(text)
        return row
    }

    private fun hide(view: View) {
        view.animate()
            .alpha(0f)
            .translationY(10f.dp)
            .setDuration(160)
            .withEndAction {
                (view.parent as? ViewGroup)?.removeView(view)
                if (currentView === view) currentView = null
            }
            .start()
    }

    private fun dismissNow() {
        pendingDismiss?.let { currentView?.removeCallbacks(it) }
        pendingDismiss = null
        currentView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        currentView = null
    }
}
