package com.pisces312.streamclip.util

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatTextView
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.LcAlert
import com.pisces312.streamclip.ui.LcToast
import com.pisces312.streamclip.ui.squircle.dp
import com.pisces312.streamclip.ui.squircle.textSizeSp
import com.pisces312.streamclip.ui.widget.LcSecondaryButton
import java.io.File

/**
 * 处理完成弹窗：标题 + 文件名 + 绝对路径 + 「打开视频 / 所在位置 / 复制路径 / 分享」。
 *
 * 与压缩页的输出操作卡是同一组动作，只是无损截取/合并这两个模块没有结果卡，
 * 所以在完成后弹一次，让用户马上能打开、定位或分享产物。
 * 弹窗不自动关闭：分享或定位返回后还能接着操作。
 */
object ResultDialogHelper {

    fun show(context: Context, title: String, file: File) {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
            setPadding(20f.dp.toInt(), 6f.dp.toInt(), 20f.dp.toInt(), 2f.dp.toInt())
        }

        column.addView(
            label(context, title, R.dimen.text_section, R.color.lc_ink_primary, bold = true)
        )
        column.addView(
            label(context, file.name, R.dimen.text_body, R.color.lc_ink_primary, topDp = 8f)
        )
        column.addView(
            label(context, file.absolutePath, R.dimen.text_caption, R.color.lc_ink_muted, topDp = 4f)
        )

        val actions = listOf(
            R.string.open_video to {
                if (!FileOpener.openFile(context, file.absolutePath, "video/*")) {
                    LcToast.show(context, context.getString(R.string.cannot_open_file))
                }
            },
            R.string.open_location to {
                FileOpener.reveal(context, file.absolutePath)
            },
            R.string.copy_path to {
                FileOpener.copyPath(context, file.absolutePath)
                LcToast.show(context, context.getString(R.string.copied_to_clipboard))
            },
            R.string.share to {
                if (!FileOpener.share(
                        context, file.absolutePath, "video/*", context.getString(R.string.share)
                    )
                ) {
                    LcToast.show(context, context.getString(R.string.cannot_open_file))
                }
            }
        )

        // 2×2 网格：与压缩页输出操作卡同一排布
        actions.chunked(2).forEachIndexed { rowIndex, rowActions ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                if (rowIndex > 0) setPadding(0, 8f.dp.toInt(), 0, 0)
            }
            rowActions.forEachIndexed { index, (textRes, action) ->
                val button = LcSecondaryButton(context).apply {
                    text = context.getString(textRes)
                    minHeight = 44f.dp.toInt()
                    setTextColor(context.getColor(R.color.lc_blue))
                    setOnClickListener { action() }
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                if (index > 0) {
                    row.addView(android.view.View(context).apply {
                        layoutParams = LinearLayout.LayoutParams(8f.dp.toInt(), 1)
                    })
                }
                row.addView(button)
            }
            // 奇数个动作时补一个空位，保证两个按钮等宽
            if (rowActions.size == 1) {
                row.addView(android.view.View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                })
            }
            column.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 12f.dp.toInt() })
        }

        LcAlert.showCustom(
            context = context,
            content = column,
            positive = context.getString(R.string.close)
        )
    }

    private fun label(
        context: Context,
        text: String,
        dimenRes: Int,
        colorRes: Int,
        bold: Boolean = false,
        topDp: Float = 0f
    ): AppCompatTextView = AppCompatTextView(context).apply {
        this.text = text
        textSize = context.textSizeSp(dimenRes)
        setTextColor(context.getColor(colorRes))
        includeFontPadding = false
        if (bold) typeface = Typeface.create(typeface, Typeface.BOLD)
        if (topDp > 0f) {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = topDp.dp.toInt() }
        }
    }
}
