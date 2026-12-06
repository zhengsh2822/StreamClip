package com.pisces312.streamclip.fragment

import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.LcToast
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.pisces312.streamclip.databinding.FragmentExtractBinding
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.util.FileOpener
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.SessionStore
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ExtractFragment : Fragment() {

    private var _binding: FragmentExtractBinding? = null
    private val binding get() = _binding!!
    private var selectedVideoUri: Uri? = null
    private var mediaInfo: com.pisces312.streamclip.model.MediaInfo? = null

    /** 导出格式选项（设计规范：4 格直选胶囊，默认推荐无损直出 AAC）。 */
    private val formatOptions = listOf("AAC", "MP3", "FLAC", "WAV")
    private var selectedFormat = "AAC"

    private companion object {
        const val PAGE = "extract"
        const val KEY_URI = "uri"
        const val KEY_FORMAT = "format"
    }

    private val pickVideo = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                selectedVideoUri = uri
                SettingsManager.setLastVideoDir(requireContext(), uri)
                SessionStore.takeUriPermission(requireContext(), uri)
                applySelection(uri)
                persistState()
            }
        }
    }

    /** 应用一次"已选视频"的界面状态（首次选择与冷启动恢复共用）。 */
    private fun applySelection(uri: Uri) {
        val fileName = getFileName(uri)
        binding.tvFileName.text = fileName
        binding.tvPickHint.text = getString(R.string.extract_pick_hint)
        binding.btnSelectVideo.text = getString(R.string.extract_reselect)
        binding.btnExecute.isEnabled = true
        updateInputStatus(uri)
        probeMediaInfo(uri)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentExtractBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // 导出格式 4 格直选胶囊
        binding.formatGrid.setOptions(formatOptions)
        binding.formatGrid.select(0, notify = false)
        binding.formatGrid.onSelected = { index ->
            selectedFormat = formatOptions[index]
            updateExecuteLabel()
        }
        updateExecuteLabel()

        binding.btnSelectVideo.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "video/*"
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    SettingsManager.getLastVideoDir(requireContext())?.let { uri ->
                        putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, uri)
                    }
                }
            }
            pickVideo.launch(intent)
        }

        binding.btnExecute.setOnClickListener {
            executeExtract()
        }

        // 处理外部传入的视频 URI（通过"用音频提取打开"）
        val externalUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arguments?.getParcelable(com.pisces312.streamclip.ui.ExtractActivity.ARG_EXTERNAL_VIDEO_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            arguments?.getParcelable(com.pisces312.streamclip.ui.ExtractActivity.ARG_EXTERNAL_VIDEO_URI)
        }
        if (externalUri != null) {
            arguments?.remove(com.pisces312.streamclip.ui.ExtractActivity.ARG_EXTERNAL_VIDEO_URI)
            view.post { handleExternalVideo(externalUri) }
        } else {
            restoreState()
        }
    }

    // ===================== 操作记忆 =====================

    private fun restoreState() {
        val ctx = context ?: return
        SessionStore.string(ctx, PAGE, KEY_FORMAT)?.let { fmt ->
            val index = formatOptions.indexOf(fmt)
            if (index >= 0) {
                selectedFormat = fmt
                binding.formatGrid.select(index, notify = false)
                updateExecuteLabel()
            }
        }
        val saved = SessionStore.string(ctx, PAGE, KEY_URI) ?: return
        val uri = Uri.parse(saved)
        if (!SessionStore.isUriReadable(ctx, uri)) {
            SessionStore.clearPage(ctx, PAGE)
            return
        }
        selectedVideoUri = uri
        applySelection(uri)
    }

    private fun persistState() {
        val ctx = context ?: return
        SessionStore.putString(ctx, PAGE, KEY_FORMAT, selectedFormat)
        selectedVideoUri?.let { SessionStore.putString(ctx, PAGE, KEY_URI, it.toString()) }
    }

    override fun onPause() {
        super.onPause()
        persistState()
    }

    /**
     * 处理外部传入的视频（从"用音频提取打开"Intent）
     */
    fun handleExternalVideo(uri: Uri) {
        selectedVideoUri = uri
        SettingsManager.setLastVideoDir(requireContext(), uri)
        SessionStore.takeUriPermission(requireContext(), uri)
        applySelection(uri)
        persistState()
    }

    /** 主按钮动态显示当前导出格式。 */
    private fun updateExecuteLabel() {
        binding.btnExecute.text = getString(R.string.extract_execute, selectedFormat)
    }

    private fun updateInputStatus(uri: Uri) {
        val pathResult = FileUtils.getPathResultFromUri(requireContext(), uri)
        if (pathResult != null) {
            binding.tvStatus.visibility = View.VISIBLE
            if (pathResult.isDirectRead) {
                binding.tvStatus.text = getString(R.string.status_direct_read, pathResult.path)
                binding.tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.lc_mint))
            } else {
                binding.tvStatus.text = getString(R.string.status_cache, java.io.File(pathResult.path).name)
                binding.tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.lc_amber))
            }
        }
    }

    private fun updateOutputStatus(outputFile: java.io.File) {
        binding.tvStatus.text = getString(R.string.status_output, outputFile.absolutePath)
        binding.tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.lc_blue))
        // 输出路径可点击：唤起文件选择器并定位到所在目录（对齐上游）
        binding.tvStatus.setOnClickListener {
            FileOpener.reveal(requireContext(), outputFile.absolutePath)
        }
    }

    /**
     * 用 ffprobe 获取音频信息并显示在「音频轨识别」卡片中
     */
    private fun probeMediaInfo(uri: Uri) {
        viewLifecycleOwner.lifecycleScope.launch {
            val pathResult = FileUtils.getPathResultFromUri(requireContext(), uri) ?: return@launch
            val info = withContext(Dispatchers.IO) {
                FFmpegService.probeMediaInfo(pathResult.path)
            }
            if (info != null) {
                mediaInfo = info
                val audio = info.audio
                if (audio != null) {
                    binding.cardAudioTrack.visibility = View.VISIBLE
                    binding.tvAudioInfo.visibility = View.VISIBLE
                    binding.tvAudioInfo.text =
                        "${audio.codec} · ${info.audioSampleRate}Hz · ${audio.channelLayout}"
                    // 若源编码与所选格式一致，可走无损直出
                    binding.badgeLossless.visibility =
                        if (isSourceMatchingFormat(audio.codec)) View.VISIBLE else View.GONE
                }
            }
        }
    }

    /** 源音频编码是否与所选导出格式一致（一致则无损直出）。 */
    private fun isSourceMatchingFormat(codec: String): Boolean {
        val c = codec.lowercase()
        return when (selectedFormat) {
            "AAC" -> c.contains("aac")
            "MP3" -> c.contains("mp3")
            "FLAC" -> c.contains("flac")
            "WAV" -> c.startsWith("pcm")
            else -> false
        }
    }

    private fun executeExtract() {
        val uri = selectedVideoUri ?: run {
            LcToast.show(requireContext(), getString(R.string.please_select_video))
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            binding.btnExecute.isEnabled = false
            if (SettingsManager.isKeepScreenOn(requireContext())) {
                requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }

            val pathResult = FileUtils.getPathResultFromUri(requireContext(), uri) ?: run {
                withContext(Dispatchers.Main) {
                    LcToast.show(requireContext(), getString(R.string.cannot_read_file))
                    binding.progressBar.visibility = View.GONE
                    binding.btnExecute.isEnabled = true
                    requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                return@launch
            }

            val inputPath = pathResult.path
            val sourceFile = java.io.File(inputPath)

            // 按用户所选导出格式输出；源编码一致时无损直出
            val sourceCodec = mediaInfo?.audio?.codec.orEmpty()
            val directCopy = isSourceMatchingFormat(sourceCodec)
            val extension = if (directCopy) {
                mediaInfo?.audioExtension ?: selectedFormat.lowercase()
            } else {
                selectedFormat.lowercase()
            }
            val ffmpegFormat = if (directCopy) null else selectedFormat

            val outputDir = SettingsManager.getOutputDir(requireContext(), sourceFile, "Extract")
            val outputName = SettingsManager.getOutputFileName(
                requireContext(),
                sourceFile.name,
                "audio",
                extension
            )
            val outputFile = java.io.File(outputDir, outputName)

            val result = FFmpegService.extractAudio(
                requireContext(), inputPath, outputFile.absolutePath, ffmpegFormat
            )

            withContext(Dispatchers.Main) {
                binding.progressBar.visibility = View.GONE
                binding.btnExecute.isEnabled = true
                binding.progressBar.progress = 100
                requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

                if (result.success) {
                    FileUtils.scanFile(requireContext(), outputFile)
                    updateOutputStatus(outputFile)
                    LcToast.show(requireContext(), getString(R.string.extract_complete, outputFile.name))
                } else {
                    LcToast.show(requireContext(), getString(R.string.failed, result.error))
                }
            }
        }
    }

    private fun getFileName(uri: Uri): String {
        var name = "Unknown"
        requireContext().contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) name = cursor.getString(index) ?: name
            }
        }
        return name
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
