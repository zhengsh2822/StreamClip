package com.pisces312.streamclip.fragment

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.LcToast
import com.pisces312.streamclip.databinding.FragmentMetadataBinding
import com.pisces312.streamclip.model.VideoMetadata
import com.pisces312.streamclip.service.MetadataService
import com.pisces312.streamclip.util.FileUtils
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.SessionStore
import com.pisces312.streamclip.util.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MetadataFragment : Fragment() {

    private var _binding: FragmentMetadataBinding? = null
    private val binding get() = _binding!!

    private var originalMetadata: VideoMetadata = VideoMetadata()
    private var videoPath: String? = null

    /** 当前文件探针结果（含内嵌封面信息）。 */
    private var mediaInfo: com.pisces312.streamclip.model.MediaInfo? = null

    /** 冷启动恢复：元数据读出后需要用上次未保存的编辑覆盖表单。 */
    private var pendingFormRestore = false

    private val videoPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { handleSelectedVideo(it) }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMetadataBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.etVideoPath.setOnClickListener { pickVideo() }
        binding.btnSelectVideo.setOnClickListener { pickVideo() }

        binding.btnSave.setOnClickListener { saveMetadata() }
        binding.btnReset.setOnClickListener { resetFields() }
        binding.btnRemoveCover.setOnClickListener { removeCover() }
        binding.btnRefreshThumbnail.setOnClickListener { refreshThumbnail() }

        setupFieldListeners()

        // 处理外部传入的视频 URI（通过"用元数据编辑打开"）
        val externalUri = arguments?.getParcelable<Uri>(com.pisces312.streamclip.ui.MetadataActivity.ARG_EXTERNAL_VIDEO_URI)
        if (externalUri != null) {
            arguments?.remove(com.pisces312.streamclip.ui.MetadataActivity.ARG_EXTERNAL_VIDEO_URI)
            view.post { handleExternalVideo(externalUri) }
        } else {
            restoreState()
        }
    }

    /**
     * 处理外部传入的视频（从"用元数据编辑打开"Intent）
     */
    fun handleExternalVideo(uri: Uri) {
        handleSelectedVideo(uri)
    }

    private fun pickVideo() {
        try {
            videoPicker.launch(arrayOf("video/*"))
        } catch (e: Exception) {
            LogCollector.e("MetadataFragment", "Failed to open picker: ${e.message}")
            LcToast.show(requireContext(), requireContext().getString(R.string.cannot_open_file))
        }
    }

    private fun handleSelectedVideo(uri: Uri) {
        val path = resolvePath(uri)
        if (path == null) {
            LcToast.show(requireContext(), requireContext().getString(R.string.cannot_get_path))
            return
        }
        loadPath(path)
    }

    /** 载入指定路径（首次选择与冷启动恢复共用）。 */
    private fun loadPath(path: String) {
        videoPath = path
        binding.etVideoPath.setText(path)

        setLoading(true)
        val job = viewLifecycleOwner.lifecycleScope.launch {
            val result = MetadataService.readMediaInfo(path)
            withContext(Dispatchers.Main) {
                if (_binding == null) return@withContext
                setLoading(false)
                if (result.success && result.data != null) {
                    val info = result.data
                    mediaInfo = info
                    originalMetadata = info.toVideoMetadata()
                    populateFields(originalMetadata)
                    updateCoverSection(info)
                    // 冷启动恢复：读到的元数据先铺一遍，再覆盖成用户上次未保存的编辑
                    if (pendingFormRestore) {
                        pendingFormRestore = false
                        applySavedForm()
                    }
                    updateSaveButton()
                } else {
                    LcToast.show(requireContext(), getString(R.string.metadata_read_failed, result.error))
                }
            }
        }
    }

    // ===================== 操作记忆 =====================

    private fun restoreState() {
        val ctx = context ?: return
        val path = SessionStore.string(ctx, PAGE, KEY_PATH) ?: return
        if (!java.io.File(path).exists()) {
            SessionStore.clearPage(ctx, PAGE)
            return
        }
        pendingFormRestore = true
        loadPath(path)
    }

    /** 覆盖为上次未保存的表单编辑（异步读完元数据后调用）。 */
    private fun applySavedForm() {
        val ctx = context ?: return
        SessionStore.string(ctx, PAGE, KEY_TITLE)?.let { binding.etTitle.setText(it) }
        SessionStore.string(ctx, PAGE, KEY_ARTIST)?.let { binding.etArtist.setText(it) }
        SessionStore.string(ctx, PAGE, KEY_TIME)?.let { binding.etCreationTime.setText(it) }
        SessionStore.string(ctx, PAGE, KEY_LOCATION)?.let { binding.etLocation.setText(it) }
        SessionStore.string(ctx, PAGE, KEY_COMMENT)?.let { binding.etComment.setText(it) }
    }

    private fun persistState() {
        val ctx = context ?: return
        SessionStore.putString(ctx, PAGE, KEY_PATH, videoPath)
        SessionStore.putString(ctx, PAGE, KEY_TITLE, binding.etTitle.text.toString())
        SessionStore.putString(ctx, PAGE, KEY_ARTIST, binding.etArtist.text.toString())
        SessionStore.putString(ctx, PAGE, KEY_TIME, binding.etCreationTime.text.toString())
        SessionStore.putString(ctx, PAGE, KEY_LOCATION, binding.etLocation.text.toString())
        SessionStore.putString(ctx, PAGE, KEY_COMMENT, binding.etComment.text.toString())
    }

    override fun onPause() {
        super.onPause()
        persistState()
    }

    private companion object {
        const val PAGE = "metadata"
        const val KEY_PATH = "path"
        const val KEY_TITLE = "title"
        const val KEY_ARTIST = "artist"
        const val KEY_TIME = "time"
        const val KEY_LOCATION = "location"
        const val KEY_COMMENT = "comment"
    }

    private fun resolvePath(uri: Uri): String? {
        return FileUtils.getPathFromUri(requireContext(), uri)
    }

    private fun populateFields(metadata: VideoMetadata) {
        binding.etTitle.setText(metadata.title)
        binding.etArtist.setText(metadata.artist)
        binding.etCreationTime.setText(metadata.creationTime)
        binding.etLocation.setText(metadata.location)
        binding.etComment.setText(metadata.comment)
    }

    private fun getCurrentMetadata(): VideoMetadata {
        return VideoMetadata(
            title = binding.etTitle.text.toString().trim(),
            artist = binding.etArtist.text.toString().trim(),
            creationTime = binding.etCreationTime.text.toString().trim(),
            location = binding.etLocation.text.toString().trim(),
            comment = binding.etComment.text.toString().trim()
        )
    }

    private fun setupFieldListeners() {
        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                updateSaveButton()
            }
        }
        binding.etTitle.addTextChangedListener(watcher)
        binding.etArtist.addTextChangedListener(watcher)
        binding.etCreationTime.addTextChangedListener(watcher)
        binding.etLocation.addTextChangedListener(watcher)
        binding.etComment.addTextChangedListener(watcher)
    }

    private fun updateSaveButton() {
        val current = getCurrentMetadata()
        val hasChanges = current.isDifferentFrom(originalMetadata)
        binding.btnSave.isEnabled = hasChanges
        binding.btnReset.isEnabled = hasChanges
    }

    private fun resetFields() {
        populateFields(originalMetadata)
    }

    // ===================== 内嵌封面 =====================

    /** 更新封面卡状态（有封面才允许移除）。 */
    private fun updateCoverSection(info: com.pisces312.streamclip.model.MediaInfo) {
        binding.cardCover.visibility = View.VISIBLE
        if (info.hasEmbeddedCover) {
            binding.tvCoverStatus.text = getString(
                R.string.metadata_cover_present,
                info.coverCodec.ifEmpty { "cover" }
            )
            binding.btnRemoveCover.isEnabled = true
        } else {
            binding.tvCoverStatus.text = getString(R.string.metadata_cover_absent)
            binding.btnRemoveCover.isEnabled = false
        }
        binding.btnRefreshThumbnail.isEnabled = true
    }

    /** 移除内嵌封面并另存（其余流原样复制）。 */
    private fun removeCover() {
        val path = videoPath
        val info = mediaInfo
        if (path == null || info == null || !info.hasEmbeddedCover) {
            LcToast.show(requireContext(), getString(R.string.please_select_video))
            return
        }
        val outputPath = MetadataService.generateOutputPath(path, "_nocover")

        setLoading(true)
        if (SettingsManager.isKeepScreenOn(requireContext())) {
            requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val result = MetadataService.removeCover(path, outputPath, info.coverStreamIndex)
            withContext(Dispatchers.Main) {
                if (_binding == null) return@withContext
                setLoading(false)
                requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (result.success) {
                    FileUtils.scanFile(requireContext(), java.io.File(outputPath))
                    LcToast.show(
                        requireContext(),
                        getString(R.string.metadata_remove_cover_success, outputPath)
                    )
                } else {
                    LcToast.show(
                        requireContext(),
                        getString(R.string.metadata_remove_cover_failed, result.error)
                    )
                }
            }
        }
    }

    /** 让系统重新扫描文件，缩略图会按当前内容重算。 */
    private fun refreshThumbnail() {
        val path = videoPath ?: return
        FileUtils.scanFile(requireContext(), java.io.File(path))
        LcToast.show(requireContext(), getString(R.string.metadata_refresh_thumbnail_done))
    }

    private fun saveMetadata() {
        val path = videoPath
        if (path == null) {
            LcToast.show(requireContext(), requireContext().getString(R.string.please_select_video))
            return
        }

        val current = getCurrentMetadata()
        if (!current.isDifferentFrom(originalMetadata)) {
            LcToast.show(requireContext(), requireContext().getString(R.string.metadata_no_changes))
            return
        }

        val outputPath = MetadataService.generateOutputPath(path)

        setLoading(true)
        if (SettingsManager.isKeepScreenOn(requireContext())) {
            requireActivity().window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val result = MetadataService.saveMetadata(path, outputPath, current, originalMetadata)
            withContext(Dispatchers.Main) {
                if (_binding == null) return@withContext
                setLoading(false)
                requireActivity().window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

                if (result.success) {
                    FileUtils.scanFile(requireContext(), java.io.File(outputPath))
                    LcToast.show(requireContext(), getString(R.string.metadata_save_success, outputPath))
                    // Update original to reflect saved state
                    originalMetadata = current
                    updateSaveButton()
                } else {
                    LcToast.show(requireContext(), getString(R.string.metadata_save_failed, result.error))
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.progressBar.visibility = if (loading) View.VISIBLE else View.GONE
        binding.tvStatus.visibility = if (loading) View.VISIBLE else View.GONE
        binding.tvStatus.text = if (loading) getString(R.string.processing) else ""
        binding.btnSave.isEnabled = false
        binding.btnReset.isEnabled = false
        binding.btnRemoveCover.isEnabled = false
        binding.btnRefreshThumbnail.isEnabled = false
        if (!loading) {
            updateSaveButton()
            mediaInfo?.let { updateCoverSection(it) }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
