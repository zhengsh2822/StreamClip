package com.pisces312.streamclip.ui.state

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pisces312.streamclip.R
import com.pisces312.streamclip.util.LogCollector

/** 日志页状态：读取崩溃/文件/内存日志，清空后同步。 */
@Stable
class LogState {
    var logText by mutableStateOf("")

    fun load(ctx: Context) {
        val logs = StringBuilder()
        val crashLogs = LogCollector.getCrashLogs(ctx)
        if (crashLogs.isNotEmpty()) {
            logs.appendLine(ctx.getString(R.string.log_section_crash))
            logs.appendLine(crashLogs)
            logs.appendLine("\n" + ctx.getString(R.string.log_section_app))
        }
        val fileLogs = LogCollector.getFileLogs(ctx)
        if (fileLogs.isNotEmpty()) {
            logs.append(fileLogs)
        } else {
            LogCollector.getMemoryLogs().forEach { logs.appendLine(it.format()) }
        }
        logText = logs.toString()
    }

    fun clear(ctx: Context) {
        LogCollector.clearLogs(ctx)
        logText = ""
    }
}
