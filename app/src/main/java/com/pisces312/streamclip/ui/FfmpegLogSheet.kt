package com.pisces312.streamclip.ui

import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.pisces312.streamclip.R
import com.pisces312.streamclip.service.FFmpegService

/** FFmpeg 执行日志弹窗的能力（压缩 / 音频压缩 / 自定义命令共用）。 */
interface FfmpegLogDialog {
    fun addLog(log: FFmpegService.LogLine)
    fun onComplete(success: Boolean)
    fun updateProgress(progress: FFmpegService.Progress)
    var onCancel: (() -> Unit)?
}

/**
 * 实时日志弹窗（**统一组件**）。
 *
 * 之前压缩、音频压缩、自定义命令各写了一份几乎相同的实现，问题也各修一遍，
 * 这里收敛成唯一实现：
 * - 面板高度固定为屏幕高约 80%（对齐上游原版），日志区 weight 填满剩余空间，
 *   日志为空不会把面板撑长/塌缩，日志很多只在日志区内部滚动；
 * - 点遮罩、按返回键都能关闭（任务继续跑），不再"只能点完成才关"；
 * - 弹窗关闭后所有回调直接忽略，避免无用更新；
 * - 运行中主按钮为「取消」，完成/失败后变为「完成/关闭」。
 */
object FfmpegLogSheet {

    fun show(
        context: Context,
        command: String,
        totalTimeMs: Long = -1,
        titleRes: Int? = null
    ): FfmpegLogDialog {
        val inflater = LayoutInflater.from(context)
        val dialogView = inflater.inflate(R.layout.dialog_ffmpeg_log, null)
        val tvCommand = dialogView.findViewById<TextView>(R.id.tvCommand)
        val tvLogs = dialogView.findViewById<TextView>(R.id.tvLogs)
        val btnCopy = dialogView.findViewById<TextView>(R.id.btnCopy)
        val btnCancel = dialogView.findViewById<TextView>(R.id.btnCancel)
        val progressBar = dialogView.findViewById<ProgressBar>(R.id.progressBar)
        val tvPercent = dialogView.findViewById<TextView>(R.id.tvPercent)
        val tvTimeInfo = dialogView.findViewById<TextView>(R.id.tvTimeInfo)
        val tvOutputSize = dialogView.findViewById<TextView>(R.id.tvOutputSize)

        tvCommand.text = command
        titleRes?.let { dialogView.findViewById<TextView>(R.id.tvTitle).setText(it) }

        // 给内容预设高度后 LcAlert 不会再套外层 ScrollView，weight 才能正常分配空间。
        // 84% 屏高 + 按钮行 ≤ SpringSheet 的 92% 上限（留出底部导航条 inset），
        // 否则面板会被裁掉一截、底部按钮看不见。
        val targetHeight = (context.resources.displayMetrics.heightPixels * 0.84f).toInt()
        dialogView.layoutParams = android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
            targetHeight
        )

        val sheet = LcAlert.showCustom(
            context = context,
            content = dialogView,
            cancelable = true,
            maxHeightPx = targetHeight
        )

        val startTime = System.currentTimeMillis()
        val logBuilder = StringBuilder()
        var onCancelCallback: (() -> Unit)? = null
        val cancelHandler = Handler(Looper.getMainLooper())

        btnCopy.setOnClickListener {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("FFmpeg Log", "Command:\n$command\n\nLogs:\n$logBuilder")
            clipboard.setPrimaryClip(clip)
            LcToast.show(context, context.getString(R.string.copied_to_clipboard))
        }

        btnCancel.setOnClickListener {
            val callback = onCancelCallback
            if (callback != null) {
                callback()
                onCancelCallback = null
                btnCancel.isEnabled = false
                btnCancel.text = context.getString(R.string.cancelling)
                cancelHandler.postDelayed({
                    if (sheet.isShowing) {
                        btnCancel.isEnabled = true
                        btnCancel.text = context.getString(R.string.close)
                    }
                }, 500)
            } else {
                sheet.dismiss()
            }
        }

        return object : FfmpegLogDialog {
            override fun addLog(log: FFmpegService.LogLine) {
                if (!sheet.isShowing) return
                logBuilder.append(log.text).append("\n")
                tvLogs.text = logBuilder.toString()
                (tvLogs.parent as? ScrollView)?.post {
                    (tvLogs.parent as? ScrollView)?.fullScroll(android.view.View.FOCUS_DOWN)
                }
            }

            override fun onComplete(success: Boolean) {
                onCancelCallback = null
                if (!sheet.isShowing) return
                btnCancel.isEnabled = true
                btnCancel.text = context.getString(
                    if (success) R.string.done else R.string.close
                )
            }

            override var onCancel: (() -> Unit)?
                get() = onCancelCallback
                set(value) { onCancelCallback = value }

            override fun updateProgress(progress: FFmpegService.Progress) {
                if (!sheet.isShowing) return
                if (progress.percent >= 0) {
                    progressBar.progress = progress.percent
                    tvPercent.text = "${progress.percent}%"
                } else {
                    progressBar.progress = 0
                    tvPercent.text = "--%"
                }

                val elapsedMs = System.currentTimeMillis() - startTime
                val elapsedStr = formatTime(elapsedMs / 1000)
                val remainingStr = if (progress.percent > 0 && progress.percent < 100) {
                    formatTime((elapsedMs / progress.percent.toDouble() * (100 - progress.percent) / 1000).toLong())
                } else {
                    "--:--"
                }
                tvTimeInfo.text = "${context.getString(R.string.progress_elapsed)}: $elapsedStr" +
                    " | ${context.getString(R.string.progress_remaining)}: $remainingStr"

                val sizeMB = progress.outputSizeBytes / (1024.0 * 1024.0)
                tvOutputSize.text = "${context.getString(R.string.progress_output)}: %.1f MB".format(sizeMB)
            }
        }
    }

    private fun formatTime(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }
}
