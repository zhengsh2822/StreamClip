package com.pisces312.streamclip.ui.state

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pisces312.streamclip.R
import com.pisces312.streamclip.util.LogCollector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 日志页状态：异步读取崩溃/文件/内存日志并按行输出，清空后同步。 */
@Stable
class LogState {
    var logText by mutableStateOf("")
    var lines by mutableStateOf<List<String>>(emptyList())
    var loaded by mutableStateOf(false)

    /** 异步读取日志（IO 线程读文件，避免大日志阻塞主线程）。 */
    suspend fun load(ctx: Context) {
        val (text, parsedLines) = withContext(Dispatchers.IO) {
            val text = readLogs(ctx)
            text to if (text.isEmpty()) emptyList() else text.lines()
        }
        logText = text
        lines = parsedLines
        loaded = true
    }

    /** 异步清空日志，完成后刷新界面。 */
    suspend fun clear(ctx: Context) {
        loaded = false
        withContext(Dispatchers.IO) { LogCollector.clearLogs(ctx) }
        logText = ""
        lines = emptyList()
        loaded = true
    }

    private fun readLogs(ctx: Context): String = buildString {
        val crashLogs = LogCollector.getCrashLogs(ctx)
        if (crashLogs.isNotEmpty()) {
            appendLine(ctx.getString(R.string.log_section_crash))
            appendLine(crashLogs)
            appendLine("\n" + ctx.getString(R.string.log_section_app))
        }
        val fileLogs = LogCollector.getFileLogs(ctx)
        if (fileLogs.isNotEmpty()) {
            append(fileLogs)
        } else {
            LogCollector.getMemoryLogs().forEach { appendLine(it.format()) }
        }
    }
}
