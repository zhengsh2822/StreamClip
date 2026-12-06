package com.pisces312.streamclip.fragment

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.LcAlert
import com.pisces312.streamclip.ui.LcToast
import com.pisces312.streamclip.databinding.FragmentAudioCompressBinding
import com.pisces312.streamclip.model.CompressConfig
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.SessionStore
import com.pisces312.streamclip.util.SettingsManager
import com.pisces312.streamclip.ui.widget.LcParamPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AudioCompressFragment : Fragment() {

    private var _binding: FragmentAudioCompressBinding? = null
    private val binding get() = _binding!!
    private var videoPath: String? = null
    private var originalMediaInfo: com.pisces312.streamclip.model.MediaInfo? = null
    private var isAudioOnlyInput: Boolean = false
    private var sourceFileTimes: Pair<java.nio.file.attribute.FileTime?, java.nio.file.attribute.FileTime?>? = null

    private val pickVideo = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                handleVideoSelected(uri)
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAudioCompressBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupSpinners()
        setupButtons()
        setupHelpButtons()
    }

    private fun setupSpinners() {
        // Audio Encoder
        binding.spinnerAudioEncoder.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_ENCODERS.map { getString(it.second) }
        )
        binding.spinnerAudioEncoder.setSelection(2) // AAC default (index 0=none, 1=copy)

        // Audio Bitrate
        binding.spinnerAudioBitrate.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_BITRATES.map { getString(it.second) }
        )
        binding.spinnerAudioBitrate.setSelection(3) // 128k

        // Audio Sample Rate
        binding.spinnerAudioSampleRate.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_SAMPLE_RATES.map { getString(it.second) }
        )
        binding.spinnerAudioSampleRate.setSelection(0) // copy default

        setupAudioVisibilityListener()
    }

    private fun setupAudioVisibilityListener() {
        binding.spinnerAudioEncoder.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val encoder = CompressConfig.AUDIO_ENCODERS[position].first
                // 音频详细选项：可打断弹簧展开/收起
                if (encoder == "copy" || encoder == "none") {
                    com.pisces312.streamclip.ui.spring.SpringCollapse.collapse(binding.panelAudioOptions)
                } else {
                    com.pisces312.streamclip.ui.spring.SpringCollapse.expand(binding.panelAudioOptions)
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        binding.panelAudioOptions.visibility = View.VISIBLE // AAC default (index 2)
    }

    private fun setupHelpButtons() {
        // 参数行左侧的 i 提示圆点
        binding.rowAudioEncoder.setOnInfoClick { showHelpDialog("audio") }
        binding.rowAudioBitrate.setOnInfoClick { showHelpDialog("audioBitrate") }
        binding.rowAudioSampleRate.setOnInfoClick { showHelpDialog("audioSampleRate") }

        // 参数行 ↔ 隐藏 Spinner 绑定（点击弹出底部弹簧选择面板）
        val activity = requireActivity()
        LcParamPicker.bindSpinner(binding.rowAudioEncoder, binding.spinnerAudioEncoder, activity)
        LcParamPicker.bindSpinner(binding.rowAudioBitrate, binding.spinnerAudioBitrate, activity)
        LcParamPicker.bindSpinner(binding.rowAudioSampleRate, binding.spinnerAudioSampleRate, activity)
    }

    private fun showHelpDialog(key: String) {
        val title = when (key) {
            "audio" -> getString(R.string.cfg_audio)
            "audioBitrate" -> getString(R.string.cfg_audio_bitrate)
            "audioSampleRate" -> getString(R.string.cfg_audio_sample_rate)
            else -> getString(R.string.info_help)
        }
        val messageRes = CompressConfig.HELP_TEXTS[key]
        val message = if (messageRes != null) {
            try { getString(resources.getIdentifier(messageRes, "string", requireContext().packageName)) } catch (e: Exception) { getString(R.string.info_no_help) }
        } else getString(R.string.info_no_help)
        LcAlert.show(
            context = requireContext(),
            title = title,
            message = message,
            positive = getString(R.string.ok)
        )
    }

    private fun setupButtons() {
        binding.btnSelectVideo.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    SettingsManager.getLastVideoDir(requireContext())?.let { uri ->
                        putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, uri)
                    }
                }
            }
            // Also allow video files
            intent.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("video/*", "audio/*"))
            pickVideo.launch(intent)
        }

        binding.btnCompress.setOnClickListener {
            if (videoPath != null) {
                executeCompress()
            } else {
                LcToast.show(requireContext(), getString(R.string.please_select_video))
            }
        }

        binding.btnCompress.text = getString(R.string.start_audio_compress)

        restoreState()
    }

    private fun handleVideoSelected(uri: Uri) {
        val path = FileUtils.getPathFromUri(requireContext(), uri)
        if (path != null) {
            SettingsManager.setLastVideoDir(requireContext(), uri)
            SessionStore.takeUriPermission(requireContext(), uri)
            applySelectedPath(path)
            persistState()
        } else {
            LcToast.show(requireContext(), getString(R.string.cannot_get_path))
        }
    }

    /** 应用"已选文件"的界面状态（首次选择与冷启动恢复共用）。 */
    private fun applySelectedPath(path: String) {
        videoPath = path
        binding.cardOutputInfo.visibility = View.GONE
        sourceFileTimes = FileUtils.readFileTimes(path)
        isAudioOnlyInput = false
        originalMediaInfo = null

        lifecycleScope.launch(Dispatchers.IO) {
            val info = FFmpegService.probeMediaInfo(path)
            withContext(Dispatchers.Main) {
                if (info != null) {
                    originalMediaInfo = info
                    isAudioOnlyInput = info.video == null
                    if (info.video != null) {
                        showVideoInfo()
                    } else if (info.audio != null) {
                        showAudioInfo(path, info)
                    } else {
                        LcToast.show(requireContext(), requireContext().getString(R.string.info_format_error))
                    }
                }
            }
        }
    }

    // ===================== 操作记忆 =====================

    private fun persistState() {
        val ctx = context ?: return
        SessionStore.putString(ctx, PAGE, KEY_PATH, videoPath)
        val positions = listOf(
            binding.spinnerAudioEncoder.selectedItemPosition,
            binding.spinnerAudioBitrate.selectedItemPosition,
            binding.spinnerAudioSampleRate.selectedItemPosition
        ).joinToString(",")
        SessionStore.putString(ctx, PAGE, KEY_POSITIONS, positions)
    }

    private fun restoreState() {
        val ctx = context ?: return
        view?.post {
            SessionStore.string(ctx, PAGE, KEY_POSITIONS)
                ?.split(",")
                ?.mapNotNull { it.toIntOrNull() }
                ?.let { saved ->
                    listOf(
                        binding.spinnerAudioEncoder,
                        binding.spinnerAudioBitrate,
                        binding.spinnerAudioSampleRate
                    ).forEachIndexed { index, spinner ->
                        val pos = saved.getOrNull(index) ?: return@forEachIndexed
                        val count = spinner.adapter?.count ?: 0
                        if (pos in 0 until count) spinner.setSelection(pos, false)
                    }
                }
            SessionStore.string(ctx, PAGE, KEY_PATH)?.let { path ->
                if (java.io.File(path).exists()) applySelectedPath(path) else SessionStore.clearPage(ctx, PAGE)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        persistState()
    }

    private companion object {
        const val PAGE = "audio_compress"
        const val KEY_PATH = "path"
        const val KEY_POSITIONS = "positions"
    }

    private fun showAudioInfo(path: String, info: com.pisces312.streamclip.model.MediaInfo) {
        binding.tvOriginalPath.text = path
        val fileSizeMB = java.io.File(path).let { f -> if (f.exists()) "%.1f MB".format(f.length() / (1024.0 * 1024.0)) else "N/A" }
        val lines = mutableListOf<String>()
        lines.add("${getString(R.string.info_size)}: $fileSizeMB")
        val audio = info.audio
        lines.add("${getString(R.string.info_audio)}: ${audio?.codec ?: ""} ${info.audioSampleRate}Hz ${audio?.channelLayout ?: ""}")
        if (info.creationTime.isNotEmpty()) lines.add("${getString(R.string.info_creation_time)}: ${info.creationTime}")
        binding.tvOriginalInfo.text = lines.joinToString("\n")
        binding.cardOriginalInfo.visibility = View.VISIBLE
    }

    private fun showVideoInfo() {
        val info = originalMediaInfo ?: return
        binding.tvOriginalPath.text = info.path
        val fileSizeMB = java.io.File(info.path).let { f -> if (f.exists()) "%.1f MB".format(f.length() / (1024.0 * 1024.0)) else "N/A" }
        val lines = mutableListOf<String>()
        lines.add("${getString(R.string.info_size)}: $fileSizeMB")
        lines.add("${getString(R.string.info_video)}: ${info.videoCodec} ${info.resolution} ${info.frameRate}")
        if (info.audioCodec.isNotEmpty()) lines.add("${getString(R.string.info_audio)}: ${info.audioCodec} ${info.audioSampleRateStr} ${info.audioBitrateKbps}")
        binding.tvOriginalInfo.text = lines.joinToString("\n")
        binding.cardOriginalInfo.visibility = View.VISIBLE
    }

    private fun executeCompress() {
        val path = videoPath ?: return

        val audioEncoder = CompressConfig.AUDIO_ENCODERS[binding.spinnerAudioEncoder.selectedItemPosition].first
        val audioBitrate = CompressConfig.AUDIO_BITRATES[binding.spinnerAudioBitrate.selectedItemPosition].first
        val audioSampleRate = CompressConfig.AUDIO_SAMPLE_RATES[binding.spinnerAudioSampleRate.selectedItemPosition].first

        val sourceFile = java.io.File(path)
        val outputDir = SettingsManager.getOutputDir(requireContext(), sourceFile, "AudioCompress")

        // Determine output extension based on input type and encoder
        val outputExt = if (isAudioOnlyInput) {
            when (audioEncoder) {
                "aac" -> "m4a"
                "libmp3lame" -> "mp3"
                "flac" -> "flac"
                "libopus" -> "opus"
                else -> originalMediaInfo?.audioExtension ?: "m4a"
            }
        } else {
            "mp4"
        }

        val outputName = SettingsManager.getOutputFileName(
            requireContext(), sourceFile.name, "audio_compressed", outputExt
        )
        val outPath = java.io.File(outputDir, outputName).absolutePath

        val cmd = buildString {
            append("-y -i \"$path\" ")
            if (!isAudioOnlyInput) {
                append("-c:v copy ")
            }
            if (audioEncoder == "none") {
                append("-an ")
            } else {
                append("-c:a $audioEncoder ")
                if (audioEncoder != "copy") {
                    if (audioBitrate != "copy") {
                        append("-b:a ${audioBitrate}k ")
                    }
                    if (audioSampleRate != "copy") {
                        append("-ar $audioSampleRate ")
                    }
                }
            }
            if (isAudioOnlyInput) {
                append("-vn ")
            }
            append("\"$outPath\"")
        }

        binding.progressBar.visibility = View.VISIBLE
        binding.tvProgress.visibility = View.VISIBLE
        binding.tvProgress.text = getString(R.string.compressing)
        binding.btnCompress.isEnabled = false

        if (SettingsManager.isKeepScreenOn(requireContext())) {
            requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        val logDialog = com.pisces312.streamclip.ui.FfmpegLogSheet.show(requireContext(), cmd)

        val compressJob = viewLifecycleOwner.lifecycleScope.launch {
            val totalTimeMs = originalMediaInfo?.durationMs ?: -1L
            LogCollector.d("AudioCompress", "Command: $cmd")

            logDialog.onCancel = {
                FFmpegService.cancelCurrentSession()
            }

            val result = FFmpegService.executeCommand(
                cmd,
                outPath,
                totalTimeMs = totalTimeMs,
                onProgress = { progress ->
                    viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Main) {
                        if (_binding == null) return@launch
                        binding.progressBar.progress = progress.percent
                        binding.tvProgress.text = "${progress.percent}%"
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

            withContext(Dispatchers.Main) {
                binding.progressBar.visibility = View.GONE
                binding.tvProgress.visibility = View.GONE
                binding.btnCompress.isEnabled = true
                binding.progressBar.progress = 100
                requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                logDialog.updateProgress(
                    FFmpegService.Progress(
                        percent = 100,
                        processedTimeMs = totalTimeMs.coerceAtLeast(0),
                        totalTimeMs = totalTimeMs,
                        outputSizeBytes = java.io.File(outPath).length()
                    )
                )
                logDialog.onComplete(result.success)

                if (result.success) {
                    val outFileName = outPath.substring(outPath.lastIndexOf('/') + 1)
                    FileUtils.scanFile(requireContext(), java.io.File(outPath))
                    val shootingDate = originalMediaInfo?.creationTime.orEmpty()
                    if (shootingDate.isNotEmpty()) {
                        FileUtils.applyShootingDate(outPath, shootingDate)
                    } else {
                        sourceFileTimes?.let { (creation, modified) ->
                            FileUtils.applyFileTimes(outPath, creation, modified)
                        }
                    }
                    LcToast.show(requireContext(), getString(R.string.compress_complete, outFileName))
                } else {
                    LcToast.show(requireContext(), getString(R.string.compress_failed, result.error))
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
