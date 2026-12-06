package com.pisces312.streamclip.fragment

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.pisces312.streamclip.R
import com.pisces312.streamclip.databinding.FragmentAudioEditorBinding
import com.pisces312.streamclip.ui.AudioEditorActivity
import com.pisces312.streamclip.ui.LcToast
import com.pisces312.streamclip.util.SessionStore

/**
 * 音频编辑 Tab 入口页。
 * 选择音频文件或开始录音，然后跳转到编辑界面。
 */
class AudioEditorFragment : Fragment() {

    private var _binding: FragmentAudioEditorBinding? = null
    private val binding get() = _binding!!

    private var selectedLoadMode = AudioEditorActivity.LOAD_MODE_C

    /** 解码模式选中项（操作记忆用，需跨 onViewCreated 存活）。 */
    private var loadModeIndex = 0

    private companion object {
        const val PAGE = "audio_editor"
        const val KEY_LOAD_MODE = "load_mode"
    }

    private val pickAudioFile = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val intent = Intent(requireContext(), AudioEditorActivity::class.java).apply {
                putExtra(AudioEditorActivity.EXTRA_AUDIO_URI, uri.toString())
                putExtra(AudioEditorActivity.EXTRA_MODE, AudioEditorActivity.MODE_EDIT)
                putExtra(AudioEditorActivity.EXTRA_LOAD_MODE, selectedLoadMode)
            }
            startActivity(intent)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAudioEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Setup load mode dropdown
        val loadModes = listOf(
            getString(R.string.ae_load_mode_c),
            getString(R.string.ae_load_mode_b),
            getString(R.string.ae_load_mode_d),
            getString(R.string.ae_load_mode_a)
        )
        val loadModeAdapter = android.widget.ArrayAdapter(
            requireContext(),
            android.R.layout.simple_spinner_dropdown_item,
            loadModes
        )
        binding.spinnerLoadMode.setAdapter(loadModeAdapter)
        // 操作记忆：恢复上次的解码模式
        loadModeIndex = SessionStore.int(requireContext(), PAGE, KEY_LOAD_MODE, 0)
            .coerceIn(0, loadModes.lastIndex)
        binding.spinnerLoadMode.setText(loadModes[loadModeIndex], false)
        selectedLoadMode = when (loadModeIndex) {
            1 -> AudioEditorActivity.LOAD_MODE_B
            2 -> AudioEditorActivity.LOAD_MODE_D
            3 -> AudioEditorActivity.LOAD_MODE_A
            else -> AudioEditorActivity.LOAD_MODE_C
        }

        // 解码模式参数行 ↔ 选项列表绑定（点击弹出底部弹簧选择面板）
        com.pisces312.streamclip.ui.widget.LcParamPicker.bindOptions(
            row = binding.rowLoadMode,
            options = loadModes,
            selectedIndex = { loadModeIndex },
            activity = requireActivity()
        ) { index ->
            loadModeIndex = index
            binding.spinnerLoadMode.setText(loadModes[index], false)
            selectedLoadMode = when (index) {
                0 -> AudioEditorActivity.LOAD_MODE_C
                1 -> AudioEditorActivity.LOAD_MODE_B
                2 -> AudioEditorActivity.LOAD_MODE_D
                3 -> AudioEditorActivity.LOAD_MODE_A
                else -> AudioEditorActivity.LOAD_MODE_C
            }
        }

        binding.spinnerLoadMode.setOnItemClickListener { _, _, position, _ ->
            selectedLoadMode = when (position) {
                0 -> AudioEditorActivity.LOAD_MODE_C
                1 -> AudioEditorActivity.LOAD_MODE_B
                2 -> AudioEditorActivity.LOAD_MODE_D
                3 -> AudioEditorActivity.LOAD_MODE_A
                else -> AudioEditorActivity.LOAD_MODE_C
            }
        }

        // Material3 + inputType="none" 时首次点击 AutoCompleteTextView 不一定弹 dropdown，显式触发
        binding.spinnerLoadMode.setOnClickListener {
            binding.spinnerLoadMode.showDropDown()
        }

        binding.btnSelectAudio.setOnClickListener {
            pickAudioFile.launch("audio/*")
        }

        binding.btnRecordAudio.setOnClickListener {
            // 录音功能尚未实现（等上游同步），这里**不跳转**、直接在本页提示。
            // 不能跳到 AudioEditorActivity 再提示：LcToast 挂在当前 Activity 的 decorView 上，
            // 而录音分支在 onCreate 里立刻 finish()，窗口还没绘制就被销毁 → 提示永远看不见。
            LcToast.show(requireContext(), getString(R.string.ae_recording_dev))
        }
    }

    override fun onPause() {
        super.onPause()
        context?.let { SessionStore.putInt(it, PAGE, KEY_LOAD_MODE, loadModeIndex) }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
