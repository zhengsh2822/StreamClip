package com.pisces312.streamclip.fragment

import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.LcAlert
import com.pisces312.streamclip.ui.LcToast
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.pisces312.streamclip.databinding.FragmentCustomCommandBinding
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.SessionStore
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CustomCommandFragment : Fragment() {

    enum class CommandType(val displayName: String) {
        FFMPEG("FFmpeg"),
        FFPROBE("FFprobe")
    }

    private var _binding: FragmentCustomCommandBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCustomCommandBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupCommandTypeSpinner()
        // 命令类型参数行 ↔ 隐藏 Spinner 绑定
        com.pisces312.streamclip.ui.widget.LcParamPicker.bindSpinner(
            binding.rowCommandType, binding.spinnerCommandType, requireActivity()
        )

        binding.btnExecute.setOnClickListener {
            executeCustomCommand()
        }

        restoreState()
    }

    // ===================== 操作记忆 =====================

    private fun restoreState() {
        val ctx = context ?: return
        val text = SessionStore.string(ctx, PAGE, KEY_TEXT).orEmpty()
        if (text.isNotEmpty()) binding.etCommand.setText(text)
        val typeIndex = SessionStore.int(ctx, PAGE, KEY_TYPE, -1)
        if (typeIndex in CommandType.entries.indices) {
            binding.spinnerCommandType.setSelection(typeIndex, false)
        }
    }

    private fun persistState() {
        val ctx = context ?: return
        SessionStore.putString(ctx, PAGE, KEY_TEXT, binding.etCommand.text.toString())
        SessionStore.putInt(ctx, PAGE, KEY_TYPE, binding.spinnerCommandType.selectedItemPosition)
    }

    override fun onPause() {
        super.onPause()
        persistState()
    }

    private companion object {
        const val PAGE = "custom"
        const val KEY_TEXT = "text"
        const val KEY_TYPE = "type"
    }

    private fun setupCommandTypeSpinner() {
        val adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CommandType.entries.map { it.displayName }
        )
        binding.spinnerCommandType.adapter = adapter
        binding.spinnerCommandType.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: View?,
                    position: Int,
                    id: Long
                ) {
                    val type = CommandType.entries[position]
                    val hint = when (type) {
                        CommandType.FFMPEG -> getString(R.string.hint_ffmpeg)
                        CommandType.FFPROBE -> getString(R.string.hint_ffprobe)
                    }
                    // 参数行副标题放长提示，输入区小标题只放短标签（避免同一句话出现两次）
                    binding.rowCommandType.hint = hint
                    binding.tvCommandHint.text = when (type) {
                        CommandType.FFMPEG -> getString(R.string.ffmpeg_params)
                        CommandType.FFPROBE -> getString(R.string.ffprobe_params)
                    }

                    // 填入示例命令
                    when (type) {
                        CommandType.FFPROBE -> binding.etCommand.setText("-v quiet -print_format json -show_format -show_streams /sdcard/DCIM/Camera/video.mp4")
                        CommandType.FFMPEG -> binding.etCommand.setText("-y -i /storage/emulated/0/DCIM/Camera/VID_20260511_121703.mp4 -c:v libx264 -c:a copy /storage/emulated/0/DCIM/Camera/VID_20260511_121703_compressed_1778686459108.mp4")
                    }
                }

                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            }
    }

    private fun executeCustomCommand() {
        val command = binding.etCommand.text.toString().trim()
        if (command.isEmpty()) {
            LcToast.show(requireContext(), getString(R.string.enter_ffmpeg_command))
            return
        }

        binding.progressBar.visibility = View.VISIBLE
        binding.tvProgress.visibility = View.VISIBLE
        binding.tvProgress.text = getString(R.string.executing)
        binding.btnExecute.isEnabled = false
        if (SettingsManager.isKeepScreenOn(requireContext())) {
            requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        val commandType = CommandType.entries[binding.spinnerCommandType.selectedItemPosition]
        val inputPath = parseInputPath(command)
        val outputPath = if (commandType == CommandType.FFMPEG) parseOutputPath(command) else null

        val logDialog = com.pisces312.streamclip.ui.FfmpegLogSheet.show(
            requireContext(),
            "${commandType.displayName}: $command",
            titleRes = when (commandType) {
                CommandType.FFMPEG -> R.string.ffmpeg_command_title
                CommandType.FFPROBE -> R.string.ffprobe_command_title
            }
        )

        val job = viewLifecycleOwner.lifecycleScope.launch {
            val totalTimeMs = if (inputPath != null && commandType == CommandType.FFMPEG) {
                FFmpegService.probeMediaInfo(inputPath)?.durationMs ?: -1L
            } else -1L

            if (commandType == CommandType.FFMPEG) {
                logDialog.updateProgress(FFmpegService.Progress(percent = 0, totalTimeMs = totalTimeMs))
            }

            LogCollector.d("CustomCommand", "Type=$commandType, Command: $command")

            logDialog.onCancel = {
                FFmpegService.cancelCurrentSession()
            }

            val result = when (commandType) {
                CommandType.FFMPEG -> FFmpegService.executeCommand(
                    command,
                    outputPath = outputPath,
                    totalTimeMs = totalTimeMs,
                    onProgress = { progress ->
                        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
                            if (_binding == null) return@launch
                            val percent = if (progress.percent >= 0) progress.percent else 0
                            binding.progressBar.progress = percent
                            binding.tvProgress.text = if (progress.percent >= 0) {
                                "${progress.percent}% - ${progress.message}"
                            } else {
                                progress.message
                            }
                            logDialog.updateProgress(progress)
                        }
                    },
                    onLog = { logLine ->
                        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
                            if (_binding == null) return@launch
                            logDialog.addLog(logLine)
                        }
                    }
                )
                CommandType.FFPROBE -> withContext(Dispatchers.IO) {
                    val session = FFprobeKit.execute(command)
                    val success = ReturnCode.isSuccess(session.getReturnCode())
                    val output = session.getOutput()
                    val logs = session.getAllLogsAsString()

                    withContext(Dispatchers.Main) {
                        logDialog.addLog(FFmpegService.LogLine("ReturnCode: ${session.getReturnCode()}"))
                        if (output.isNotEmpty()) {
                            logDialog.addLog(FFmpegService.LogLine("=== OUTPUT ==="))
                            output.lines().forEach { logDialog.addLog(FFmpegService.LogLine(it)) }
                        }
                        if (logs.isNotEmpty() && logs != output) {
                            logDialog.addLog(FFmpegService.LogLine("=== LOGS ==="))
                            logs.lines().forEach { logDialog.addLog(FFmpegService.LogLine(it)) }
                        }
                    }

                    FFmpegService.Result(
                        success = success,
                        outputPath = null,
                        error = if (!success) (logs.ifEmpty { "FFprobe failed" }) else null
                    )
                }
            }

            withContext(Dispatchers.Main) {
                binding.progressBar.visibility = View.GONE
                binding.tvProgress.visibility = View.GONE
                binding.btnExecute.isEnabled = true
                binding.progressBar.progress = 100
                requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                // FFprobe 没有进度概念，但结束后也应显示 100%，否则停在 0% 像是没跑完
                logDialog.updateProgress(
                    FFmpegService.Progress(
                        percent = 100,
                        processedTimeMs = totalTimeMs.coerceAtLeast(0),
                        totalTimeMs = totalTimeMs,
                        outputSizeBytes = if (outputPath != null) java.io.File(outputPath).length() else 0L
                    )
                )
                logDialog.onComplete(result.success)

                if (result.success) {
                    LcToast.show(requireContext(), getString(R.string.command_complete))
                } else {
                    LcToast.show(requireContext(), getString(R.string.command_failed, result.error))
                }
            }
        }

        logDialog.onCancel = {
            FFmpegService.cancelCurrentSession()
            LcToast.show(requireContext(), requireContext().getString(R.string.cancelled))
        }
    }

    private fun parseInputPath(command: String): String? {
        val regex = "-i\\s+\"?([^\"\\s]+)\"?".toRegex()
        return regex.find(command)?.groupValues?.get(1)
    }

    private fun parseOutputPath(command: String): String? {
        val trimmed = command.trim()
        val lastQuote = trimmed.lastIndexOf('"')
        return if (lastQuote > 0 && trimmed.count { it == '"' } % 2 == 0) {
            val start = trimmed.lastIndexOf('"', lastQuote - 1)
            trimmed.substring(start + 1, lastQuote)
        } else {
            trimmed.substringAfterLast(' ').takeIf { it.isNotEmpty() && !it.startsWith("-") }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
