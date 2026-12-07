package com.pisces312.streamclip.fragment

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.pisces312.streamclip.LogActivity
import com.pisces312.streamclip.MainActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.LcToast
import com.pisces312.streamclip.ui.LcAlert
import com.pisces312.streamclip.databinding.FragmentSettingsTabBinding
import com.pisces312.streamclip.ui.TabOrderActivity
import com.pisces312.streamclip.util.LocaleHelper
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.SettingsManager
import com.pisces312.streamclip.util.UpdateChecker
import kotlinx.coroutines.launch

class SettingsTabFragment : Fragment() {

    private var _binding: FragmentSettingsTabBinding? = null
    private val binding get() = _binding!!

    private val pickDir = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                requireContext().contentResolver.takePersistableUriPermission(uri, takeFlags)

                val filePath = uriToFilepath(uri)
                if (filePath != null) {
                    SettingsManager.setCustomOutputPath(requireContext(), filePath)
                    SettingsManager.setUseSourceDir(requireContext(), false)
                    updateUi()
                    LcToast.show(requireContext(), requireContext().getString(R.string.dir_selected))
                } else {
                    LcToast.show(requireContext(), requireContext().getString(R.string.dir_parse_failed))
                }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsTabBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        updateUi()

        // 捐赠
        binding.layoutDonate.setOnClickListener {
            com.pisces312.streamclip.ui.CommonDialogs.showDonate(requireActivity())
        }

        // 功能排序
        binding.layoutTabOrder.setOnClickListener {
            startActivity(Intent(requireContext(), TabOrderActivity::class.java))
        }

        // 使用原视频目录
        binding.rowUseSourceDir.switch.onCheckedChange = { isChecked ->
            SettingsManager.setUseSourceDir(requireContext(), isChecked)
            updateUi()
        }

        // 添加时间戳
        binding.rowAddTimestamp.switch.onCheckedChange = { isChecked ->
            SettingsManager.setAddTimestamp(requireContext(), isChecked)
        }

        // 执行时保持常亮
        binding.rowKeepScreenOn.switch.onCheckedChange = { isChecked ->
            SettingsManager.setKeepScreenOn(requireContext(), isChecked)
        }

        // 选择自定义目录
        binding.btnSelectDir.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            pickDir.launch(intent)
        }

        // 语言设置
        binding.layoutLanguage.setOnClickListener {
            showLanguageDialog()
        }

        // 清除缓存
        binding.layoutClearCache.setOnClickListener {
            showClearCacheDialog()
        }

        // 日志
        binding.layoutLogs.setOnClickListener {
            startActivity(Intent(requireContext(), LogActivity::class.java))
        }

        // 帮助
        binding.layoutHelp.setOnClickListener {
            com.pisces312.streamclip.ui.CommonDialogs.showGuide(requireActivity())
        }

        // 检查更新
        binding.layoutCheckUpdate.setOnClickListener {
            checkForUpdate()
        }

        // 关于
        binding.layoutAbout.setOnClickListener {
            com.pisces312.streamclip.ui.CommonDialogs.showAbout(requireActivity())
        }
    }

    /**
     * 检查更新：请求分支仓库的最新 Release，与当前 versionName 比较。
     *
     * 检查期间把状态写进参数行的 value 位并禁用点击（防连点重复请求）；
     * 结束后恢复可点击。失败只提示"稍后重试"，具体原因写运行日志，
     * 不把 HTTP 状态码这类技术细节抛给用户。
     */
    private fun checkForUpdate() {
        val ctx = requireContext()
        val current = try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()
        } catch (e: Exception) {
            ""
        }
        binding.layoutCheckUpdate.value = getString(R.string.checking_update)
        binding.layoutCheckUpdate.isEnabled = false

        viewLifecycleOwner.lifecycleScope.launch {
            val result = UpdateChecker.check(current)
            val b = _binding ?: return@launch
            b.layoutCheckUpdate.isEnabled = true
            b.layoutCheckUpdate.value = ""

            when (result) {
                is UpdateChecker.Result.Available -> {
                    b.layoutCheckUpdate.value =
                        getString(R.string.update_available_value, result.version)
                    LcAlert.show(
                        context = ctx,
                        title = getString(R.string.update_available_title),
                        message = getString(R.string.update_available_message, current, result.version),
                        positive = getString(R.string.update_download),
                        negative = getString(R.string.update_later),
                        onPositive = {
                            // 有 APK 附件就直链下载，否则回落到 Release 页面
                            UpdateChecker.openUrl(ctx, result.apkUrl ?: result.pageUrl)
                        }
                    )
                }
                UpdateChecker.Result.UpToDate -> {
                    LcToast.show(ctx, getString(R.string.update_up_to_date))
                }
                is UpdateChecker.Result.Failed -> {
                    LogCollector.w("Update", "check failed: ${result.message}")
                    LcToast.show(ctx, getString(R.string.update_check_failed))
                }
            }
        }
    }

    private fun updateUi() {
        val context = requireContext()
        binding.rowUseSourceDir.switch.setChecked(
            SettingsManager.isUseSourceDir(context), animate = false, notify = false
        )
        binding.rowAddTimestamp.switch.setChecked(
            SettingsManager.isAddTimestamp(context), animate = false, notify = false
        )
        binding.rowKeepScreenOn.switch.setChecked(
            SettingsManager.isKeepScreenOn(context), animate = false, notify = false
        )

        val path = when {
            SettingsManager.isUseSourceDir(context) -> getString(R.string.same_as_source)
            else -> SettingsManager.getCustomOutputPath(context) ?: getString(R.string.not_set)
        }
        binding.tvCurrentPath.text = path

        val useSourceDir = SettingsManager.isUseSourceDir(context)
        binding.layoutCustomDir.visibility = if (useSourceDir) View.GONE else View.VISIBLE

        val cacheSize = SettingsManager.getCacheSize(context)
        binding.layoutClearCache.value =
            SettingsManager.formatSize(cacheSize)

        updateLanguageDisplay()
    }

    private fun updateLanguageDisplay() {
        val language = LocaleHelper.getLanguage(requireContext())
        val displayText = when (language) {
            LocaleHelper.LANGUAGE_ZH -> getString(R.string.language_zh)
            LocaleHelper.LANGUAGE_EN -> getString(R.string.language_en)
            else -> getString(R.string.language_follow_system)
        }
        binding.layoutLanguage.value = displayText
    }

    private fun showLanguageDialog() {
        val options = arrayOf(
            getString(R.string.language_follow_system),
            getString(R.string.language_zh),
            getString(R.string.language_en)
        )
        val values = arrayOf(LocaleHelper.FOLLOW_SYSTEM, LocaleHelper.LANGUAGE_ZH, LocaleHelper.LANGUAGE_EN)
        val currentLanguage = LocaleHelper.getLanguage(requireContext())
        val checkedItem = values.indexOf(currentLanguage).coerceAtLeast(0)

        LcAlert.showSingleChoice(
            context = requireContext(),
            title = getString(R.string.language),
            items = options.toList(),
            selectedIndex = checkedItem
        ) { which ->
            val selected = values[which]
            if (selected != LocaleHelper.getLanguage(requireContext())) {
                LocaleHelper.setLanguage(requireContext(), selected)
                requireActivity().recreate()
            }
        }
    }

    private fun showClearCacheDialog() {
        val context = requireContext()
        val cacheSize = SettingsManager.getCacheSize(context)

        LcAlert.show(
            context = requireContext(),
            title = getString(R.string.clear_cache),
            message = getString(R.string.clear_cache_confirm, SettingsManager.formatSize(cacheSize)),
            positive = getString(R.string.clear),
            negative = getString(R.string.cancel),
            onPositive = {
                SettingsManager.clearCache(context)
                updateUi()
                LcToast.show(context, getString(R.string.cache_cleared))
            }
        )
    }

    private fun uriToFilepath(uri: Uri): String? {
        if (uri.scheme == "file") return uri.path
        if (uri.scheme != "content") return null

        if (uri.authority == "com.android.externalstorage.documents") {
            val docId = android.provider.DocumentsContract.getTreeDocumentId(uri)
            val parts = docId.split(":")
            if (parts.isEmpty()) return null
            val storageId = parts[0]
            val subPath = if (parts.size > 1) parts[1] else ""
            val basePath = if (storageId == "primary") "/storage/emulated/0" else "/storage/$storageId"
            return if (subPath.isNotEmpty()) "$basePath/$subPath" else basePath
        }

        return null
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
