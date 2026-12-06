package com.pisces312.streamclip.fragment

import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.LcAlert
import com.pisces312.streamclip.ui.LcToast
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.pisces312.streamclip.databinding.FragmentTrimSimpleBinding
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.ResultDialogHelper
import com.pisces312.streamclip.util.SessionStore
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 无损截取 — 自定义进度条 + 点击播放/暂停
 * 精确到秒，支持输入框和拖动两种方式设置范围
 */
@UnstableApi
class TrimSimpleFragment : Fragment() {

    private var _binding: FragmentTrimSimpleBinding? = null
    private val binding get() = _binding!!
    private var player: ExoPlayer? = null
    private var selectedVideoUri: Uri? = null
    private var videoDurationMs: Long = 0
    private var sourceFileTimes: Pair<java.nio.file.attribute.FileTime?, java.nio.file.attribute.FileTime?>? = null

    // 当前截取范围（秒）
    private var startSec: Int = 0
    private var endSec: Int = 0

    /** 操作记忆：冷启动恢复的区间，等播放器就绪拿到真实时长后再应用。 */
    private var pendingRange: Pair<Int, Int>? = null

    private companion object {
        const val PAGE = "trim"
        const val KEY_URI = "uri"
        const val KEY_START = "start"
        const val KEY_END = "end"
    }

    private val pickVideo = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                selectedVideoUri = uri
                SettingsManager.setLastVideoDir(requireContext(), uri)
                // 升级为持久授权，否则下次启动读不到这个 URI
                SessionStore.takeUriPermission(requireContext(), uri)
                loadVideo(uri)
                updateInputStatus(uri)
                persistState()
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentTrimSimpleBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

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

        // 点击视频画面播放/暂停
        binding.videoContainer.setOnClickListener {
            togglePlayPause()
        }

        // 自定义进度条回调
        binding.trimSeekBar.setOnRangeChangeListener(object : com.pisces312.streamclip.ui.TrimSeekBar.OnRangeChangeListener {
            override fun onRangeChanged(start: Int, end: Int, fromUser: Boolean, draggingEnd: Boolean) {
                startSec = start
                endSec = end
                updateTimeButtons()
                if (fromUser) {
                    // 拖动时画面联动：拖结束标记跳转到结束位置，否则跳转到开始位置
                    player?.seekTo((if (draggingEnd) endSec else startSec) * 1000L)
                }
            }
        })

        // 开始时间按钮
        binding.btnStartTime.setOnClickListener {
            showTimeInputDialog(true)
        }

        // 结束时间按钮
        binding.btnEndTime.setOnClickListener {
            showTimeInputDialog(false)
        }

        binding.btnExecute.setOnClickListener {
            executeTrim()
        }

        // 处理外部传入的视频 URI（通过"用视频剪辑打开"）
        arguments?.getParcelable<Uri>(com.pisces312.streamclip.ui.TrimActivity.ARG_EXTERNAL_VIDEO_URI)?.let { uri ->
            arguments?.remove(com.pisces312.streamclip.ui.TrimActivity.ARG_EXTERNAL_VIDEO_URI)
            view.post {
                handleExternalVideo(uri)
            }
        } ?: restoreState()
    }

    // ===================== 操作记忆 =====================

    /** 冷启动恢复上次选择：媒体可读才恢复，否则清掉草稿回到初始态。 */
    private fun restoreState() {
        val ctx = context ?: return
        val saved = SessionStore.string(ctx, PAGE, KEY_URI) ?: return
        val uri = Uri.parse(saved)
        if (!SessionStore.isUriReadable(ctx, uri)) {
            // 授权失效 / 文件被删：清掉，避免每次启动都尝试一个坏 URI
            SessionStore.clearPage(ctx, PAGE)
            return
        }
        pendingRange = SessionStore.int(ctx, PAGE, KEY_START, -1)
            .takeIf { it >= 0 }
            ?.let { s -> s to SessionStore.int(ctx, PAGE, KEY_END, s) }
        selectedVideoUri = uri
        loadVideo(uri)
        updateInputStatus(uri)
    }

    /** 落盘当前页状态（退出/切后台时调用）。 */
    private fun persistState() {
        val ctx = context ?: return
        val uri = selectedVideoUri ?: return
        SessionStore.putString(ctx, PAGE, KEY_URI, uri.toString())
        SessionStore.putInt(ctx, PAGE, KEY_START, startSec)
        SessionStore.putInt(ctx, PAGE, KEY_END, endSec)
    }

    override fun onPause() {
        super.onPause()
        persistState()
    }

    /**
     * 处理外部传入的视频（从"用视频剪辑打开"Intent）
     */
    fun handleExternalVideo(uri: Uri) {
        selectedVideoUri = uri
        SettingsManager.setLastVideoDir(requireContext(), uri)
        SessionStore.takeUriPermission(requireContext(), uri)
        loadVideo(uri)
        updateInputStatus(uri)
        persistState()
    }

    private fun togglePlayPause() {
        player?.let { p ->
            if (p.isPlaying) {
                p.pause()
                binding.ivPlayIndicator.visibility = View.VISIBLE
            } else {
                p.play()
                binding.ivPlayIndicator.visibility = View.GONE
            }
        }
    }

    private fun showTimeInputDialog(isStart: Boolean) {
        val currentSec = if (isStart) startSec else endSec
        val currentText = formatTime(currentSec)

        val input = android.widget.EditText(requireContext()).apply {
            setText(currentText)
            hint = "MM:SS"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                    android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setSelection(currentText.length)
        }

        // 输入框校验：确认按钮先校验，合法才关闭（dismissOnPositive=false）
        val sheet = LcAlert.showCustom(
            context = requireContext(),
            content = input,
            positive = getString(R.string.ok),
            negative = getString(R.string.cancel),
            cancelable = true,
            dismissOnPositive = false
        )
        sheet.setOnPositiveClick {
            val text = input.text.toString()
            val sec = parseTimeInput(text)
            if (sec != null && sec >= 0 && sec <= videoDurationMs / 1000) {
                if (isStart) {
                    startSec = sec.coerceAtMost(endSec - 1)
                } else {
                    endSec = sec.coerceAtLeast(startSec + 1)
                }
                updateTimeButtons()
                binding.trimSeekBar.setRange(startSec, endSec)
                player?.seekTo(startSec * 1000L)
                true
            } else {
                input.error = getString(R.string.trim_format_error)
                false
            }
        }
    }

    private fun parseTimeInput(text: String): Int? {
        val parts = text.split(":")
        return when (parts.size) {
            2 -> {
                val mins = parts[0].toIntOrNull() ?: return null
                val secs = parts[1].toIntOrNull() ?: return null
                mins * 60 + secs
            }
            1 -> parts[0].toIntOrNull()
            else -> null
        }
    }

    private fun updateTimeButtons() {
        binding.btnStartTime.text = formatTime(startSec)
        binding.btnEndTime.text = formatTime(endSec)
        // 实时计算并展示绿色「截取时长」徽章
        val dur = (endSec - startSec).coerceAtLeast(0)
        binding.tvTrimDuration.text = getString(R.string.trim_duration, formatTime(dur))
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
            sourceFileTimes = FileUtils.readFileTimes(pathResult.path)
        }
    }

    private fun updateOutputStatus(outputFile: java.io.File) {
        binding.tvStatus.visibility = View.VISIBLE
        binding.tvStatus.text = getString(R.string.status_output, outputFile.absolutePath)
        binding.tvStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.lc_blue))
    }

    private fun loadVideo(uri: Uri) {
        player?.release()

        // 换视频必须先清空上一个视频的状态：
        // onPlaybackStateChanged 用 `videoDurationMs == 0L` 做"首次就绪"判据，
        // 若不清零，换视频后新时长永远写不进进度条，界面会一直显示上一个视频的轨道与范围。
        videoDurationMs = 0
        startSec = 0
        endSec = 0
        binding.trimSeekBar.durationSec = 0
        binding.trimSeekBar.setRange(0, 0)
        binding.tvDuration.visibility = View.GONE
        updateTimeButtons()

        player = ExoPlayer.Builder(requireContext()).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            binding.playerView.player = this
            playWhenReady = false

            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY && videoDurationMs == 0L) {
                        videoDurationMs = duration
                        val durationSec = (duration / 1000).toInt()

                        startSec = 0
                        endSec = durationSec

                        binding.trimSeekBar.durationSec = durationSec
                        binding.trimSeekBar.setRange(0, durationSec)
                        binding.tvDuration.visibility = View.VISIBLE
                        binding.tvDuration.text = formatDuration(duration)
                        updateTimeButtons()

                        // 操作记忆：恢复上次的截取区间（时长已知后才能安全钳位）
                        pendingRange?.let { (s, e) ->
                            pendingRange = null
                            startSec = s.coerceIn(0, durationSec)
                            endSec = e.coerceIn(startSec, durationSec)
                            binding.trimSeekBar.setRange(startSec, endSec)
                            updateTimeButtons()
                        }

                        // 限制播放范围
                        updateClippingRange()
                    }
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int
                ) {
                    // 播放超出范围时回到开始
                    if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                        if (currentPosition >= endSec * 1000L) {
                            seekTo(startSec * 1000L)
                            if (playWhenReady) {
                                play()
                            }
                        }
                    }
                }
            })
        }

        val fileName = getFileName(uri)
        binding.tvFileName.text = fileName

        // 载入后隐藏虚线空状态，显示播放器
        binding.emptyPreview.visibility = View.GONE
        binding.playerView.visibility = View.VISIBLE
    }

    private fun updateClippingRange() {
        selectedVideoUri?.let { uri ->
            val clippingConfig = androidx.media3.common.MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(startSec * 1000L)
                .setEndPositionMs(endSec * 1000L)
                .build()
            val mediaItem = androidx.media3.common.MediaItem.Builder()
                .setUri(uri)
                .setClippingConfiguration(clippingConfig)
                .build()
            player?.setMediaItem(mediaItem)
            player?.prepare()
        }
    }

    private fun executeTrim() {
        val uri = selectedVideoUri ?: run {
            LcToast.show(requireContext(), getString(R.string.please_select_video))
            return
        }

        if (endSec - startSec < 1) {
            LcToast.show(requireContext(), getString(R.string.trim_duration_at_least_1s))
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
            val outputDir = SettingsManager.getOutputDir(requireContext(), sourceFile, "Trim")
            val outputName = SettingsManager.getOutputFileName(
                requireContext(),
                sourceFile.name,
                "trimmed",
                "mp4"
            )
            val outputFile = java.io.File(outputDir, outputName)

            val result = FFmpegService.trimVideo(
                requireContext(),
                inputPath,
                outputFile.absolutePath,
                startSec.toDouble(),
                (endSec - startSec).toDouble()
            )

            withContext(Dispatchers.Main) {
                binding.progressBar.visibility = View.GONE
                binding.btnExecute.isEnabled = true
                requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

                if (result.success) {
                    FileUtils.scanFile(requireContext(), outputFile)
                    sourceFileTimes?.let { (creation, modified) ->
                        FileUtils.applyFileTimes(outputFile.absolutePath, creation, modified)
                    }
                    updateOutputStatus(outputFile)
                    ResultDialogHelper.show(
                        requireContext(),
                        getString(R.string.result_dialog_title),
                        outputFile
                    )
                } else {
                    val errorMsg = result.error ?: getString(R.string.trim_unknown_error)
                    android.util.Log.e("TrimSimpleFragment", "Trim failed: $errorMsg")
                    LcToast.show(requireContext(), getString(R.string.failed, errorMsg))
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

    private fun formatDuration(ms: Long): String {
        val seconds = ms / 1000
        val mins = seconds / 60
        val secs = seconds % 60
        return String.format("%02d:%02d", mins, secs)
    }

    private fun formatTime(sec: Int): String {
        val mins = sec / 60
        val secs = sec % 60
        return String.format("%02d:%02d", mins, secs)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        player?.release()
        player = null
        _binding = null
    }
}
