package com.pisces312.streamclip.fragment

import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.LcAlert
import com.pisces312.streamclip.ui.LcToast
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.pisces312.streamclip.databinding.FragmentCompressBinding
import com.pisces312.streamclip.model.CompressConfig
import com.pisces312.streamclip.model.toTaskConfig
import com.pisces312.streamclip.service.FFmpegService
import com.pisces312.streamclip.adapter.FfmpegLogAdapter
import com.pisces312.streamclip.util.FileOpener
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.Mp4RotationUtils
import com.pisces312.streamclip.util.SessionStore
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.pisces312.streamclip.ui.spring.SpringCollapse
import com.pisces312.streamclip.ui.spring.SpringSwitcher
import com.pisces312.streamclip.ui.widget.LcParamPicker
import com.pisces312.streamclip.ui.widget.LcParamRow


class CompressFragment : Fragment() {

    private var _binding: FragmentCompressBinding? = null
    private val binding get() = _binding!!
    private var videoPath: String? = null
    private var originalVideoInfo: com.pisces312.streamclip.model.MediaInfo? = null
    private var isHardwareTab = true
    /** 单文件压缩进行中：用于防重入（连点开始压缩会启动多个会话导致卡死）。 */
    private var isCompressing = false
    private var panelSwitcher: SpringSwitcher? = null

    private val batchVideoUris = mutableListOf<Uri>()
    private var batchVideoAdapter: com.pisces312.streamclip.adapter.BatchVideoListAdapter? = null
    private var pathResultCache: List<com.pisces312.streamclip.util.FileUtils.PathResult>? = null

    private fun getPresetName(key: String): String = when (key) {
        "original" -> getString(R.string.preset_original)
        "copy" -> getString(R.string.preset_copy)
        "ultrafast" -> getString(R.string.preset_ultrafast)
        "superfast" -> getString(R.string.preset_superfast)
        "veryfast" -> getString(R.string.preset_veryfast)
        "faster" -> getString(R.string.preset_faster)
        "fast" -> getString(R.string.preset_fast)
        "medium" -> getString(R.string.preset_medium)
        "slow" -> getString(R.string.preset_slow)
        "slower" -> getString(R.string.preset_slower)
        "veryslow" -> getString(R.string.preset_veryslow)
        else -> key
    }

    private val pickVideo = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                handleVideoSelected(uri)
            }
        }
    }

    private val pickMultipleVideos = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            // Clear previous selection and info when starting new batch
            videoPath = null
            originalVideoInfo = null
            binding.cardOriginalInfo.visibility = View.GONE
            binding.cardOutputInfo.visibility = View.GONE
            // Show all resolution options for batch (multiple videos may have different resolutions)
            updateResolutionOptions(null)
            // Reset rotation to "保持不变" for batch
            binding.spinnerRotationHw.setSelection(0)
            binding.spinnerRotationSw.setSelection(0)
            result.data?.clipData?.let { clipData ->
                for (i in 0 until clipData.itemCount) {
                    val uri = clipData.getItemAt(i).uri
                    batchVideoUris.add(uri)
                    if (i == 0) {
                        SettingsManager.setLastVideoDir(requireContext(), uri)
                    }
                }
                updateBatchUi()
            } ?: result.data?.data?.let { uri ->
                batchVideoUris.add(uri)
                SettingsManager.setLastVideoDir(requireContext(), uri)
                updateBatchUi()
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentCompressBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupTabLayout()
        setupHardwarePanel()
        setupSoftwarePanel()
        setupParamRows()
        setupButtons()
        setupHelpButtons()
        setupBatchRecyclerView()

        // 处理外部传入的视频 URI（通过"用视频压缩打开"）
        val externalUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arguments?.getParcelable(com.pisces312.streamclip.ui.CompressActivity.ARG_EXTERNAL_VIDEO_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            arguments?.getParcelable<Uri>(com.pisces312.streamclip.ui.CompressActivity.ARG_EXTERNAL_VIDEO_URI)
        }
        externalUri?.let { uri ->
            arguments?.remove(com.pisces312.streamclip.ui.CompressActivity.ARG_EXTERNAL_VIDEO_URI)
            view.post {
                handleExternalVideo(uri)
            }
        } ?: restoreState()
    }

    /**
     * 处理外部传入的视频（从"用视频压缩打开"Intent）
     */
    fun handleExternalVideo(uri: Uri) {
        // 清除批量选择状态，确保单文件模式
        batchVideoUris.clear()
        pathResultCache = null
        updateBatchUi()
        handleVideoSelected(uri)
    }

    private fun setupTabLayout() {
        // 浅底分段控制器：硬编码 / 软编码
        binding.segmentedEncode.setItems(
            listOf(getString(R.string.compress_hw), getString(R.string.compress_sw))
        )
        binding.segmentedEncode.select(0, animate = false, notify = false)
        binding.segmentedEncode.onSelected = { pos -> switchEncodeMode(pos) }

        isHardwareTab = true
        // 面板切换：交叉淡化 + 容器高度弹簧过渡（内容不挤压、下方元素不跳动）
        panelSwitcher = SpringSwitcher(
            binding.panelSwitchContainer,
            listOf(binding.panelHardware, binding.panelSoftware),
            initialIndex = 0
        )
    }

    /** 切换硬/软编码面板。 */
    private fun switchEncodeMode(pos: Int) {
        isHardwareTab = pos == 0
        panelSwitcher?.show(pos)
    }

    private fun setupHardwarePanel() {
        // Encoder (default H.265)
        binding.spinnerEncoderHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.HW_ENCODERS.map { getString(it.second) }
        )
        binding.spinnerEncoderHw.setSelection(1) // H.265 default

        // Bitrate
        binding.spinnerBitrate.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.BITRATES.map { getString(it.second) }
        )
        binding.spinnerBitrate.setSelection(2) // 2 Mbps default

        // Frame Rate
        binding.spinnerFrameRateHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.FRAME_RATES.map { getString(it.second) }
        )
        binding.spinnerFrameRateHw.setSelection(0) // original

        // Resolution (will be updated when video selected)
        binding.spinnerResolutionHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            listOf(getString(R.string.resolution_copy))
        )

        // Audio
        binding.spinnerAudioHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_ENCODERS.map { getString(it.second) }
        )
        binding.spinnerAudioHw.setSelection(1) // copy default (index 0 = none)

        // Audio Bitrate
        binding.spinnerAudioBitrateHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_BITRATES.map { getString(it.second) }
        )
        binding.spinnerAudioBitrateHw.setSelection(3) // 128k

        // Audio Sample Rate
        binding.spinnerAudioSampleRateHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_SAMPLE_RATES.map { getString(it.second) }
        )
        binding.spinnerAudioSampleRateHw.setSelection(0) // copy default

        // Rotation
        binding.spinnerRotationHw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.ROTATIONS.map { getString(it.second) }
        )
        binding.spinnerRotationHw.setSelection(0) // 保持不变 default

        setupAudioVisibilityListener(binding.spinnerAudioHw, binding.panelAudioOptionsHw)
    }

    private fun setupSoftwarePanel() {
        // Encoder (default H.265)
        binding.spinnerEncoderSw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.SW_ENCODERS.map { getString(it.second) }
        )
        binding.spinnerEncoderSw.setSelection(1) // H.265 default

        // CRF SeekBar
        binding.seekBarCrf.max = 51
        binding.seekBarCrf.progress = 23
        binding.seekBarCrf.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                binding.tvCrfValue.text = progress.toString()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // Preset
        binding.spinnerPresetSw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.PRESETS.map { getPresetName(it.first) }
        )
        binding.spinnerPresetSw.setSelection(5) // medium

        // Frame Rate
        binding.spinnerFrameRateSw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.FRAME_RATES.map { getString(it.second) }
        )
        binding.spinnerFrameRateSw.setSelection(0) // original

        // Resolution (will be updated when video selected)
        binding.spinnerResolutionSw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            listOf(getString(R.string.resolution_copy))
        )

        // Audio
        binding.spinnerAudioSw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_ENCODERS.map { getString(it.second) }
        )
        binding.spinnerAudioSw.setSelection(1) // copy default (index 0 = none)

        // Audio Bitrate
        binding.spinnerAudioBitrateSw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_BITRATES.map { getString(it.second) }
        )
        binding.spinnerAudioBitrateSw.setSelection(3) // 128k

        // Audio Sample Rate
        binding.spinnerAudioSampleRateSw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.AUDIO_SAMPLE_RATES.map { getString(it.second) }
        )
        binding.spinnerAudioSampleRateSw.setSelection(0) // copy default

        // Rotation
        binding.spinnerRotationSw.adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            CompressConfig.ROTATIONS.map { getString(it.second) }
        )
        binding.spinnerRotationSw.setSelection(0) // 保持不变 default

        setupAudioVisibilityListener(binding.spinnerAudioSw, binding.panelAudioOptionsSw)
    }

    private fun setupAudioVisibilityListener(spinner: android.widget.Spinner, panel: android.view.View) {
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                val encoder = CompressConfig.AUDIO_ENCODERS[position].first
                // 音频详细选项：可打断弹簧展开/收起
                if (encoder == "copy" || encoder == "none") {
                    SpringCollapse.collapse(panel)
                } else {
                    SpringCollapse.expand(panel)
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        // Initial state: copy default (index 1), so panel hidden
        panel.visibility = View.GONE
    }

    // ===================== 参数行 ↔ Spinner 绑定 =====================

    /**
     * 把隐藏的 Spinner（数据载体）与可见的 [LcParamRow] 绑定：
     * - 点击参数行 → 弹出底部弹簧选择面板（可跟手拖拽、可连续打断）；
     * - 选中后写回 Spinner（保持 buildConfig 逻辑不变）并刷新行内值胶囊。
     */
    private fun setupParamRows() {
        val activity = requireActivity()
        LcParamPicker.bindSpinner(binding.rowEncoderHw, binding.spinnerEncoderHw, activity)
        LcParamPicker.bindSpinner(binding.rowBitrate, binding.spinnerBitrate, activity)
        LcParamPicker.bindSpinner(binding.rowFrameRateHw, binding.spinnerFrameRateHw, activity)
        LcParamPicker.bindSpinner(binding.rowResolutionHw, binding.spinnerResolutionHw, activity)
        LcParamPicker.bindSpinner(binding.rowRotationHw, binding.spinnerRotationHw, activity)
        LcParamPicker.bindSpinner(binding.rowAudioHw, binding.spinnerAudioHw, activity)
        LcParamPicker.bindSpinner(binding.rowAudioBitrateHw, binding.spinnerAudioBitrateHw, activity)
        LcParamPicker.bindSpinner(binding.rowAudioSampleRateHw, binding.spinnerAudioSampleRateHw, activity)

        LcParamPicker.bindSpinner(binding.rowEncoderSw, binding.spinnerEncoderSw, activity)
        LcParamPicker.bindSpinner(binding.rowPresetSw, binding.spinnerPresetSw, activity)
        LcParamPicker.bindSpinner(binding.rowFrameRateSw, binding.spinnerFrameRateSw, activity)
        LcParamPicker.bindSpinner(binding.rowResolutionSw, binding.spinnerResolutionSw, activity)
        LcParamPicker.bindSpinner(binding.rowRotationSw, binding.spinnerRotationSw, activity)
        LcParamPicker.bindSpinner(binding.rowAudioSw, binding.spinnerAudioSw, activity)
        LcParamPicker.bindSpinner(binding.rowAudioBitrateSw, binding.spinnerAudioBitrateSw, activity)
        LcParamPicker.bindSpinner(binding.rowAudioSampleRateSw, binding.spinnerAudioSampleRateSw, activity)
    }

    private fun setupHelpButtons() {
        // 参数行左侧的 i 提示圆点
        val helpMap = mapOf(
            binding.rowEncoderHw to "encoder",
            binding.rowEncoderSw to "encoder",
            binding.rowBitrate to "bitrate",
            binding.rowPresetSw to "preset",
            binding.rowFrameRateHw to "framerate",
            binding.rowFrameRateSw to "framerate",
            binding.rowResolutionHw to "resolution",
            binding.rowResolutionSw to "resolution",
            binding.rowAudioHw to "audio",
            binding.rowAudioSw to "audio",
            binding.rowAudioBitrateHw to "audioBitrate",
            binding.rowAudioBitrateSw to "audioBitrate",
            binding.rowAudioSampleRateHw to "audioSampleRate",
            binding.rowAudioSampleRateSw to "audioSampleRate",
            binding.rowRotationHw to "rotation",
            binding.rowRotationSw to "rotation"
        )

        helpMap.forEach { (row, key) ->
            row.setOnInfoClick { showHelpDialog(key) }
        }
    }

    private fun showHelpDialog(key: String) {
        val title = when (key) {
            "encoder" -> getString(R.string.cfg_encoder)
            "bitrate" -> getString(R.string.cfg_bitrate)
            "crf" -> "CRF"
            "preset" -> getString(R.string.cfg_preset)
            "framerate" -> getString(R.string.cfg_framerate)
            "resolution" -> getString(R.string.cfg_resolution)
            "audio" -> getString(R.string.cfg_audio)
            "audioBitrate" -> getString(R.string.cfg_audio_bitrate)
            "audioSampleRate" -> getString(R.string.cfg_audio_sample_rate)
            "rotation" -> getString(R.string.cfg_rotation)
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

    private var sourceFileTimes: Pair<java.nio.file.attribute.FileTime?, java.nio.file.attribute.FileTime?>? = null
    private var lastOutputPath: String? = null

    private companion object {
        const val PAGE = "compress"
        const val KEY_PATH = "path"
        const val KEY_POSITIONS = "positions"
        const val KEY_CRF = "crf"
    }

    /** 参与操作记忆的隐藏数据载体（顺序即存储顺序，不要随意调整）。 */
    private fun stateSpinners() = listOf(
        binding.spinnerEncoderHw, binding.spinnerBitrate, binding.spinnerFrameRateHw,
        binding.spinnerResolutionHw, binding.spinnerRotationHw, binding.spinnerAudioHw,
        binding.spinnerAudioBitrateHw, binding.spinnerAudioSampleRateHw,
        binding.spinnerEncoderSw, binding.spinnerPresetSw, binding.spinnerFrameRateSw,
        binding.spinnerResolutionSw, binding.spinnerRotationSw, binding.spinnerAudioSw,
        binding.spinnerAudioBitrateSw, binding.spinnerAudioSampleRateSw
    )

    private fun persistState() {
        val ctx = context ?: return
        SessionStore.putString(ctx, PAGE, KEY_PATH, videoPath)
        SessionStore.putInt(ctx, PAGE, KEY_CRF, binding.seekBarCrf.progress)
        SessionStore.putString(
            ctx, PAGE, KEY_POSITIONS,
            stateSpinners().joinToString(",") { it.selectedItemPosition.toString() }
        )
    }

    private fun restoreState() {
        val ctx = context ?: return
        view?.post {
            SessionStore.string(ctx, PAGE, KEY_POSITIONS)
                ?.split(",")
                ?.mapNotNull { it.toIntOrNull() }
                ?.let { saved ->
                    stateSpinners().forEachIndexed { index, spinner ->
                        val pos = saved.getOrNull(index) ?: return@forEachIndexed
                        val count = spinner.adapter?.count ?: 0
                        if (pos in 0 until count) spinner.setSelection(pos, false)
                    }
                }
            binding.seekBarCrf.progress = SessionStore.int(ctx, PAGE, KEY_CRF, binding.seekBarCrf.progress)
            SessionStore.string(ctx, PAGE, KEY_PATH)?.let { path ->
                if (java.io.File(path).exists()) applySelectedPath(path) else SessionStore.clearPage(ctx, PAGE)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        persistState()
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

    /** 应用"已选单个视频"的界面状态（首次选择与冷启动恢复共用）。 */
    private fun applySelectedPath(path: String) {
        videoPath = path
        binding.cardOutputInfo.visibility = View.GONE
        sourceFileTimes = FileUtils.readFileTimes(path)

        // 选择卡反馈
        binding.tvSingleFileName.text = java.io.File(path).name
        binding.badgeSingleCount.text = getString(R.string.compress_selected_one)
        binding.badgeSingleCount.tone =
            com.pisces312.streamclip.ui.widget.LcBadge.Tone.MINT

        // Probe and display original video info
        lifecycleScope.launch(Dispatchers.IO) {
            val info = FFmpegService.probeMediaInfo(path)
            withContext(Dispatchers.Main) {
                if (info != null) {
                    originalVideoInfo = info
                    showVideoInfoCard(
                        card = binding.cardOriginalInfo,
                        title = binding.tvOriginalInfoTitle,
                        infoView = binding.tvOriginalInfo,
                        info = info
                    )
                    // Update resolution spinners based on source video
                    updateResolutionOptions(info)
                }
            }
        }
    }

    private fun updateResolutionOptions(info: com.pisces312.streamclip.model.MediaInfo? = null) {
        val options = mutableListOf<String>()
        options.add(getString(R.string.resolution_copy))

        if (info != null) {
            // 单文件：显示计算后的最终分辨率
            val w = info.displayWidth
            val h = info.displayHeight
            options.addAll(CompressConfig.SCALE_FACTORS.map { sf ->
                val finalW = ((w / sf.factor) / 2).toInt() * 2
                val finalH = ((h / sf.factor) / 2).toInt() * 2
                "${finalW}×${finalH} (${getString(sf.labelRes)})"
            })
        } else {
            // 多文件：只显示倍率
            options.addAll(CompressConfig.SCALE_FACTORS.map { sf ->
                val percent = (100.0 / sf.factor).toInt()
                getString(R.string.scale_option_approx, getString(sf.labelRes), percent)
            })
        }

        // Update hardware panel
        val hwAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            options
        )
        binding.spinnerResolutionHw.adapter = hwAdapter
        binding.spinnerResolutionHw.setSelection(0)

        // Update software panel
        val swAdapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            options
        )
        binding.spinnerResolutionSw.adapter = swAdapter
        binding.spinnerResolutionSw.setSelection(0)
    }



    private fun showVideoInfoCard(
        card: android.view.View,
        title: android.widget.TextView,
        infoView: android.widget.TextView,
        info: com.pisces312.streamclip.model.MediaInfo
    ) {
        val fileSizeMB = java.io.File(info.path).let { f -> if (f.exists()) "%.1f MB".format(f.length() / (1024.0 * 1024.0)) else "N/A" }
        val lines = mutableListOf<String>()
        lines.add("${getString(R.string.info_path)}: ${info.path}")
        lines.add("${getString(R.string.info_size)}: $fileSizeMB")
        lines.add("${getString(R.string.info_video)}: ${info.videoCodec} ${info.resolution} ${info.frameRate} ${info.videoBitrateKbps}${info.hdrTag}")
        lines.add(getString(R.string.info_rotation_value, info.rotation))
        if (info.audioCodec.isNotEmpty()) lines.add("${getString(R.string.info_audio)}: ${info.audioCodec} ${info.audioSampleRateStr} ${info.audioBitrateKbps}")
        if (info.colorSpace.isNotEmpty()) lines.add("${getString(R.string.info_color_space)}: ${info.colorSpace}")
        if (info.colorPrimaries.isNotEmpty()) lines.add("${getString(R.string.info_color_primaries)}: ${info.colorPrimaries}")
        if (info.colorTransfer.isNotEmpty()) lines.add("${getString(R.string.info_color_transfer)}: ${info.colorTransfer}")
        if (info.creationTime.isNotEmpty()) lines.add("${getString(R.string.info_creation_time)}: ${info.creationTime}")
        if (info.fileCreationTime.isNotEmpty()) lines.add("${getString(R.string.info_file_creation_time)}: ${info.fileCreationTime}")
        if (info.location.isNotEmpty()) lines.add("${getString(R.string.info_location)}: ${info.location}")
        if (info.hasEmbeddedCover) {
            lines.add("${getString(R.string.metadata_cover_section)}: ${info.coverCodec}")
        }
        // 第二类元数据：直接读 moov/meta 的 mdta keys/ilst，ffprobe 只能给出其中一部分
        info.mdtaTags.forEach { (key, value) -> lines.add("$key: $value") }
        infoView.text = lines.joinToString("\n")
        card.visibility = android.view.View.VISIBLE
    }

    private fun setupButtons() {
        setupOutputActionButtons()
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

        binding.btnSelectMultiple.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "video/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    SettingsManager.getLastVideoDir(requireContext())?.let { uri ->
                        putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, uri)
                    }
                }
            }
            pickMultipleVideos.launch(intent)
        }

        binding.btnCompress.setOnClickListener {
            when {
                batchVideoUris.isNotEmpty() -> showBatchConfirmDialog()
                videoPath != null -> executeSingleCompress()
                else -> LcToast.show(requireContext(), getString(R.string.please_select_video))
            }
        }
    }

    private fun setupBatchRecyclerView() {
        batchVideoAdapter = com.pisces312.streamclip.adapter.BatchVideoListAdapter { position ->
            batchVideoUris.removeAt(position)
            batchVideoAdapter?.removeAt(position)
            pathResultCache = null
            updateBatchUi()
        }
        binding.recyclerSelectedVideos.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerSelectedVideos.adapter = batchVideoAdapter
    }

    private fun updateBatchUi() {
        binding.recyclerSelectedVideos.isVisible = batchVideoUris.isNotEmpty()
        binding.tvBatchStatus.isVisible = batchVideoUris.isNotEmpty()

        // 批量选择卡徽章
        val hasBatch = batchVideoUris.isNotEmpty()
        binding.badgeBatchCount.text = if (hasBatch) {
            getString(R.string.compress_selected_n, batchVideoUris.size)
        } else {
            getString(R.string.compress_batch_idle)
        }
        binding.badgeBatchCount.tone = if (hasBatch) {
            com.pisces312.streamclip.ui.widget.LcBadge.Tone.BLUE
        } else {
            com.pisces312.streamclip.ui.widget.LcBadge.Tone.MUTED
        }

        batchVideoAdapter?.setItems(ArrayList(batchVideoUris))

        if (pathResultCache == null || pathResultCache?.size != batchVideoUris.size) {
            pathResultCache = batchVideoUris.mapNotNull { uri ->
                FileUtils.getPathResultFromUri(requireContext(), uri)
            }
        }
        val results = pathResultCache ?: emptyList()
        var directCount = 0
        var cacheCount = 0
        for (result in results) {
            if (result.isDirectRead) directCount++ else cacheCount++
        }
        val parts = mutableListOf<String>()
        if (directCount > 0) parts.add(getString(R.string.batch_direct_read, directCount))
        if (cacheCount > 0) parts.add(getString(R.string.batch_cached, cacheCount))
        if (cacheCount > 0) {
            binding.tvBatchStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.lc_amber))
        } else {
            binding.tvBatchStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.lc_mint))
        }
        // Show full filenames with extension
        val fileNames = results.joinToString(", ") { java.io.File(it.path).name }
        binding.tvBatchStatus.text = getString(R.string.batch_selected_count, batchVideoUris.size, parts.joinToString(", ")) + "\n" + fileNames
    }

    private fun showBatchConfirmDialog() {
        if (batchVideoUris.isEmpty()) return

        val config = buildConfig()

        val pathResults = pathResultCache ?: batchVideoUris.mapNotNull { uri ->
            FileUtils.getPathResultFromUri(requireContext(), uri)
        }

        if (pathResults.isEmpty()) {
            LcToast.show(requireContext(), getString(R.string.cannot_read_videos))
            return
        }

        val message = getString(R.string.batch_confirm_message, pathResults.size) + "\n\n"
        LcAlert.show(
            context = requireContext(),
            title = getString(R.string.batch_confirm_title),
            message = message + pathResults.joinToString("\n") { "• ${java.io.File(it.path).name}" },
            positive = getString(R.string.start_batch_compress),
            negative = getString(R.string.cancel),
            onPositive = {
                val tasks = pathResults.map { pathResult ->
                    val sourceFile = java.io.File(pathResult.path)
                    val outputDir = SettingsManager.getOutputDir(requireContext(), sourceFile, "Compress")
                    val outputName = SettingsManager.getOutputFileName(
                        requireContext(), sourceFile.name, "compressed", "mp4"
                    )
                    com.pisces312.streamclip.model.BatchTaskItem(
                        type = com.pisces312.streamclip.model.TaskType.COMPRESS,
                        inputPath = pathResult.path,
                        outputPath = java.io.File(outputDir, outputName).absolutePath,
                        config = config.toTaskConfig()
                    )
                }
                com.pisces312.streamclip.service.BatchTaskService.start(requireContext(), tasks)
                batchVideoUris.clear()
                pathResultCache = null
                updateBatchUi()
                startActivity(Intent(requireContext(), com.pisces312.streamclip.ui.BatchTaskActivity::class.java))
            }
        )
    }

    private fun executeSingleCompress() {
        val path = videoPath ?: return
        // 防重入：连点「开始压缩」会启动多个 FFmpeg 会话 + 叠多个日志弹窗 → 页面卡死
        if (isCompressing) return
        isCompressing = true

        val config = buildConfig()
        val sourceFile = java.io.File(path)
        val outputDir = SettingsManager.getOutputDir(requireContext(), sourceFile, "Compress")
        val outputName = SettingsManager.getOutputFileName(
            requireContext(),
            sourceFile.name,
            "compressed",
            "mp4"
        )
        val outPath = java.io.File(outputDir, outputName).absolutePath

        binding.progressBar.visibility = View.VISIBLE
        binding.tvProgress.visibility = View.VISIBLE
        binding.tvProgress.text = getString(R.string.compressing)
        binding.btnCompress.isEnabled = false

        if (SettingsManager.isKeepScreenOn(requireContext())) {
            requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        val colorArgs = originalVideoInfo?.let {
            Triple(it.colorSpace, it.colorPrimaries, it.colorTransfer)
        } ?: Triple("", "", "")
        val sourceW = originalVideoInfo?.displayWidth ?: 1920
        val sourceH = originalVideoInfo?.displayHeight ?: 1080
        val logDialog = com.pisces312.streamclip.ui.FfmpegLogSheet.show(
            requireContext(),
            config.toFFmpegCommand(path, outPath, sourceW, sourceH, colorArgs.first, colorArgs.second, colorArgs.third)
        )

        val compressJob = viewLifecycleOwner.lifecycleScope.launch {
            val totalTimeMs = originalVideoInfo?.durationMs ?: -1L

            logDialog.onCancel = {
                FFmpegService.cancelCurrentSession()
            }

            // 用指定配置跑一遍（失败重试时复用）
            suspend fun runCompress(cfg: com.pisces312.streamclip.model.CompressConfig): FFmpegService.Result {
                val cmd = cfg.toFFmpegCommand(
                    path, outPath, sourceW, sourceH,
                    colorArgs.first, colorArgs.second, colorArgs.third
                )
                LogCollector.d("Compress", "Command: $cmd")
                return FFmpegService.executeCommand(
                    command = cmd,
                    outputPath = outPath,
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
            }

            var usedConfig = config
            var result = runCompress(usedConfig)

            // 硬件编码器不可用时自动降级软编码重试一次。
            //
            // 上游 issue #6：部分机型的 MediaCodec 只接受 nv12 输入，默认 yuv420p 在
            // configure() 阶段就抛 CodecException（Error 0xffffffc3），任务直接失败。
            // 命令里已加 -pix_fmt nv12 兜底，但厂商实现差异不止这一种，
            // 所以再兜一层：识别出是硬编能力问题就换软编重跑，而不是让用户面对"压缩失败"。
            if (!result.success && usedConfig.isHardware &&
                com.pisces312.streamclip.model.CompressConfig.isHardwareEncoderFailure(result.error)
            ) {
                LogCollector.w("Compress", "Hardware encoder unavailable, falling back to software: ${result.error}")
                logDialog.addLog(
                    FFmpegService.LogLine(getString(R.string.compress_fallback_sw))
                )
                usedConfig = usedConfig.softwareFallback
                result = runCompress(usedConfig)
            }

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
                    // Apply rotation by modifying MP4 tkhd display matrix (ffmpeg 6.0 can't do this via CLI)
                    // With -noautorotate, source rotation is preserved in output tkhd.
                    // config.rotation >= 0 means user explicitly chose a rotation — overwrite tkhd.
                    // config.rotation == -1 ("保持不变") means keep source rotation — no touch needed.
                    if (config.rotation >= 0) {
                        val rotationApplied = Mp4RotationUtils.setRotation(outPath, config.rotation)
                        if (!rotationApplied) {
                            LogCollector.w("Compress", "Failed to apply rotation ${config.rotation}°")
                        }
                    }
                    // 上游 v2.3.0 修复：容器色彩标签 + 相机/镜头元数据移植
                    // （ffmpeg mov 封装器只写 4cc 白名单，-map_metadata 无法带出 mdta 键）
                    // 解决 issue #5（剪切后机型丢失）
                    try {
                        val colorCopied = com.pisces312.streamclip.util.Mp4MetadataUtils.copyColorTag(path, outPath)
                        if (!colorCopied) {
                            com.pisces312.streamclip.util.LogCollector.w("Compress", "Failed to preserve colour tags")
                        }
                        val metaCopied = com.pisces312.streamclip.util.Mp4MetadataUtils.copyCameraMetadata(path, outPath)
                        if (!metaCopied) {
                            com.pisces312.streamclip.util.LogCollector.w("Compress", "Failed to preserve camera metadata")
                        }
                    } catch (e: Throwable) {
                        com.pisces312.streamclip.util.LogCollector.w("Compress", "Metadata transplant failed: ${e.message}")
                    }
                    lastOutputPath = outPath
                    val outFileName = outPath.substring(outPath.lastIndexOf('/') + 1)
                    FileUtils.scanFile(requireContext(), java.io.File(outPath))
                    val shootingDate = originalVideoInfo?.creationTime.orEmpty()
                    if (shootingDate.isNotEmpty()) {
                        FileUtils.applyShootingDate(outPath, shootingDate)
                    } else {
                        sourceFileTimes?.let { (creation, modified) ->
                            FileUtils.applyFileTimes(outPath, creation, modified)
                        }
                    }

                    // Probe and display output video info
                    lifecycleScope.launch(Dispatchers.IO) {
                        val outputInfo = FFmpegService.probeMediaInfo(outPath)
                        withContext(Dispatchers.Main) {
                            if (outputInfo != null) {
                                showVideoInfoCard(
                                    card = binding.cardOutputInfo,
                                    title = binding.tvOutputInfoTitle,
                                    infoView = binding.tvOutputInfo,
                                    info = outputInfo
                                )
                            }
                        }
                    }

                    LcToast.show(requireContext(), getString(R.string.compress_complete, outFileName))
                } else {
                    LcToast.show(requireContext(), getString(R.string.compress_failed, result.error))
                }
                isCompressing = false
            }
        }
    }

    /**
     * 信息卡内的操作按钮：**按钮跟着卡片走**（对齐上游）。
     * - 输入卡：打开视频 / 所在位置 → 作用域是输入文件
     * - 输出卡：打开视频 / 所在位置 / 复制路径 / 分享 → 作用域是输出文件
     */
    private fun setupOutputActionButtons() {
        binding.btnOpenInputVideo.setOnClickListener {
            videoPath?.let { path ->
                if (!FileOpener.openFile(requireContext(), path, "video/*")) {
                    LcToast.show(requireContext(), getString(R.string.cannot_open_file))
                }
            }
        }
        binding.btnOpenInputLocation.setOnClickListener {
            videoPath?.let { path ->
                FileOpener.reveal(requireContext(), path)
            }
        }

        binding.btnOpenOutputVideo.setOnClickListener {
            lastOutputPath?.let { path ->
                if (!FileOpener.openFile(requireContext(), path, "video/*")) {
                    LcToast.show(requireContext(), getString(R.string.cannot_open_file))
                }
            }
        }
        binding.btnOpenOutputLocation.setOnClickListener {
            lastOutputPath?.let { path ->
                FileOpener.reveal(requireContext(), path)
            }
        }
        binding.btnCopyPath.setOnClickListener {
            lastOutputPath?.let { path ->
                FileOpener.copyPath(requireContext(), path)
                LcToast.show(requireContext(), getString(R.string.copied_to_clipboard))
            }
        }
        binding.btnShare.setOnClickListener {
            lastOutputPath?.let { path ->
                if (!FileOpener.share(
                        requireContext(), path, "video/*", getString(R.string.share)
                    )
                ) {
                    LcToast.show(requireContext(), getString(R.string.cannot_open_file))
                }
            }
        }
    }

    private fun buildConfig(): CompressConfig {
        // Get resolution from spinner (index 0 = "复制", index 1+ = actual resolution)
        val resPositionHw = binding.spinnerResolutionHw.selectedItemPosition
        val resPositionSw = binding.spinnerResolutionSw.selectedItemPosition

        val resolutionHw = if (resPositionHw == 0) "original" else {
            CompressConfig.SCALE_FACTORS.getOrNull(resPositionHw - 1)?.id ?: "original"
        }

        val resolutionSw = if (resPositionSw == 0) "original" else {
            CompressConfig.SCALE_FACTORS.getOrNull(resPositionSw - 1)?.id ?: "original"
        }

        return if (isHardwareTab) {
            CompressConfig(
                encoder = CompressConfig.HW_ENCODERS[binding.spinnerEncoderHw.selectedItemPosition].first,
                bitrate = CompressConfig.BITRATES[binding.spinnerBitrate.selectedItemPosition].first,
                resolution = resolutionHw,
                frameRate = CompressConfig.FRAME_RATES[binding.spinnerFrameRateHw.selectedItemPosition].first,
                audioEncoder = CompressConfig.AUDIO_ENCODERS[binding.spinnerAudioHw.selectedItemPosition].first,
                audioBitrate = CompressConfig.AUDIO_BITRATES[binding.spinnerAudioBitrateHw.selectedItemPosition].first,
                audioSampleRate = CompressConfig.AUDIO_SAMPLE_RATES[binding.spinnerAudioSampleRateHw.selectedItemPosition].first,
                rotation = CompressConfig.ROTATIONS[binding.spinnerRotationHw.selectedItemPosition].first,
                isHardware = true
            )
        } else {
            CompressConfig(
                encoder = CompressConfig.SW_ENCODERS[binding.spinnerEncoderSw.selectedItemPosition].first,
                crf = binding.seekBarCrf.progress,
                resolution = resolutionSw,
                preset = CompressConfig.PRESETS[binding.spinnerPresetSw.selectedItemPosition].first,
                frameRate = CompressConfig.FRAME_RATES[binding.spinnerFrameRateSw.selectedItemPosition].first,
                audioEncoder = CompressConfig.AUDIO_ENCODERS[binding.spinnerAudioSw.selectedItemPosition].first,
                audioBitrate = CompressConfig.AUDIO_BITRATES[binding.spinnerAudioBitrateSw.selectedItemPosition].first,
                audioSampleRate = CompressConfig.AUDIO_SAMPLE_RATES[binding.spinnerAudioSampleRateSw.selectedItemPosition].first,
                rotation = CompressConfig.ROTATIONS[binding.spinnerRotationSw.selectedItemPosition].first,
                isHardware = false
            )
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

}
