package com.pisces312.streamclip.ui.screens.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.LogActivity
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.TabOrderActivity
import com.pisces312.streamclip.ui.app.LcScreenScroll
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcDivider
import com.pisces312.streamclip.ui.components.LcParamRow
import com.pisces312.streamclip.ui.components.LcSecondaryButton
import com.pisces312.streamclip.ui.components.LcSwitchRow
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.components.findActivity
import com.pisces312.streamclip.ui.state.SettingsState
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.LocaleHelper
import com.pisces312.streamclip.util.LogCollector
import com.pisces312.streamclip.util.SettingsManager
import com.pisces312.streamclip.util.UpdateChecker
import kotlinx.coroutines.launch

/** 设置页（Compose 版，对齐原 SettingsTabFragment）。 */
@Composable
fun SettingsScreen(
    state: SettingsState,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val ui = LocalLcUi.current
    val activity = context.findActivity()

    LaunchedEffect(Unit) { state.refresh(context) }

    val pickDir = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, takeFlags)
                val filePath = uriToFilepath(uri)
                if (filePath != null) {
                    SettingsManager.setCustomOutputPath(context, filePath)
                    SettingsManager.setUseSourceDir(context, false)
                    state.refresh(context)
                    ui.toast(context.getString(R.string.dir_selected))
                } else {
                    ui.toast(context.getString(R.string.dir_parse_failed))
                }
            }
        }
    }
    val openDirPicker = {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        pickDir.launch(intent)
    }

    fun showLanguageDialog() {
        val options = listOf(
            context.getString(R.string.language_follow_system),
            context.getString(R.string.language_zh),
            context.getString(R.string.language_en),
        )
        val values = listOf(
            LocaleHelper.FOLLOW_SYSTEM,
            LocaleHelper.LANGUAGE_ZH,
            LocaleHelper.LANGUAGE_EN,
        )
        val currentLanguage = LocaleHelper.getLanguage(context)
        val checkedItem = values.indexOf(currentLanguage).coerceAtLeast(0)
        ui.singleChoice(
            title = context.getString(R.string.language),
            items = options,
            selectedIndex = checkedItem,
        ) { which ->
            val selected = values.getOrElse(which) { LocaleHelper.FOLLOW_SYSTEM }
            if (selected != LocaleHelper.getLanguage(context)) {
                LocaleHelper.setLanguage(context, selected)
                activity?.recreate()
            }
        }
    }

    fun showClearCacheDialog() {
        val cacheSize = SettingsManager.getCacheSize(context)
        ui.alert(
            title = context.getString(R.string.clear_cache),
            message = context.getString(R.string.clear_cache_confirm, SettingsManager.formatSize(cacheSize)),
            positive = context.getString(R.string.clear),
            negative = context.getString(R.string.cancel),
            onPositive = {
                SettingsManager.clearCache(context)
                state.refresh(context)
                ui.toast(context.getString(R.string.cache_cleared))
            },
        )
    }

    fun checkForUpdate() {
        if (state.checkingUpdate) return
        val current = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        } catch (e: Exception) {
            ""
        }
        state.checkingUpdate = true
        state.updateValue = context.getString(R.string.checking_update)
        state.scope.launch {
            val result = UpdateChecker.check(current)
            state.checkingUpdate = false
            state.updateValue = ""
            when (result) {
                is UpdateChecker.Result.Available -> {
                    state.updateValue = context.getString(R.string.update_available_value, result.version)
                    ui.alert(
                        title = context.getString(R.string.update_available_title),
                        message = context.getString(
                            R.string.update_available_message,
                            current,
                            result.version,
                        ),
                        positive = context.getString(R.string.update_download),
                        negative = context.getString(R.string.update_later),
                        onPositive = {
                            UpdateChecker.openUrl(context, result.apkUrl ?: result.pageUrl)
                        },
                    )
                }

                UpdateChecker.Result.UpToDate -> {
                    ui.toast(context.getString(R.string.update_up_to_date))
                }

                is UpdateChecker.Result.Failed -> {
                    LogCollector.w("Update", "check failed: ${result.message}")
                    ui.toast(context.getString(R.string.update_check_failed))
                }
            }
        }
    }

    LcScreenScroll(modifier = modifier) {
        LcText(
            text = stringResource(R.string.settings_group_output),
            style = typography.groupLabel,
            color = colors.inkMuted,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        LcCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                LcSwitchRow(
                    title = stringResource(R.string.use_source_dir),
                    description = stringResource(R.string.use_source_dir_desc),
                    checked = state.useSourceDir,
                    onCheckedChange = { checked ->
                        SettingsManager.setUseSourceDir(context, checked)
                        state.refresh(context)
                    },
                )
                LcDivider()
                LcSwitchRow(
                    title = stringResource(R.string.add_timestamp),
                    description = stringResource(R.string.add_timestamp_desc),
                    checked = state.addTimestamp,
                    onCheckedChange = { checked ->
                        SettingsManager.setAddTimestamp(context, checked)
                        state.refresh(context)
                    },
                )
                LcDivider()
                LcSwitchRow(
                    title = stringResource(R.string.keep_screen_on),
                    description = stringResource(R.string.keep_screen_on_desc),
                    checked = state.keepScreenOn,
                    onCheckedChange = { checked ->
                        SettingsManager.setKeepScreenOn(context, checked)
                        state.refresh(context)
                    },
                )
                if (!state.useSourceDir) {
                    LcDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
                    ) {
                        LcText(
                            text = stringResource(R.string.custom_output_dir),
                            style = typography.section,
                            color = colors.inkPrimary,
                        )
                        LcText(
                            text = state.currentPath,
                            style = typography.caption,
                            color = colors.inkMuted,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        LcSecondaryButton(
                            text = stringResource(R.string.select_dir),
                            onClick = openDirPicker,
                            height = 44.dp,
                            contentColor = colors.blue,
                        )
                    }
                }
            }
        }

        LcText(
            text = stringResource(R.string.settings_group_system),
            style = typography.groupLabel,
            color = colors.inkMuted,
            modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp),
        )
        LcCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                LcParamRow(
                    label = stringResource(R.string.clear_cache),
                    value = state.cacheSizeText,
                    onClick = { showClearCacheDialog() },
                )
                LcDivider()
                LcParamRow(
                    label = stringResource(R.string.language),
                    value = state.languageText,
                    onClick = { showLanguageDialog() },
                )
                LcDivider()
                LcParamRow(
                    label = stringResource(R.string.title_tab_order),
                    iconRes = R.drawable.ic_sort,
                    onClick = {
                        context.startActivity(Intent(context, TabOrderActivity::class.java))
                    },
                )
                LcDivider()
                LcParamRow(
                    label = stringResource(R.string.title_logs),
                    iconRes = R.drawable.ic_log,
                    onClick = {
                        context.startActivity(Intent(context, LogActivity::class.java))
                    },
                )
                LcDivider()
                LcParamRow(
                    label = stringResource(R.string.title_help),
                    iconRes = R.drawable.ic_help,
                    onClick = { InfoDialogs.showGuide(context, ui) },
                )
                LcDivider()
                LcParamRow(
                    label = stringResource(R.string.check_update),
                    iconRes = R.drawable.ic_update,
                    value = state.updateValue,
                    enabled = !state.checkingUpdate,
                    onClick = { checkForUpdate() },
                )
                LcDivider()
                LcParamRow(
                    label = stringResource(R.string.title_about),
                    iconRes = R.drawable.ic_about,
                    onClick = { InfoDialogs.showAbout(context, ui) },
                )
                LcDivider()
                LcParamRow(
                    label = stringResource(R.string.title_donate),
                    iconRes = R.drawable.ic_donate,
                    onClick = { InfoDialogs.showDonate(context, ui) },
                )
            }
        }
    }
}

private fun uriToFilepath(uri: Uri): String? {
    if (uri.scheme == "file") return uri.path
    if (uri.scheme != "content") return null
    if (uri.authority == "com.android.externalstorage.documents") {
        val docId = DocumentsContract.getTreeDocumentId(uri)
        val parts = docId.split(":")
        if (parts.isEmpty()) return null
        val storageId = parts[0]
        val subPath = if (parts.size > 1) parts[1] else ""
        val basePath = if (storageId == "primary") "/storage/emulated/0" else "/storage/$storageId"
        return if (subPath.isNotEmpty()) "$basePath/$subPath" else basePath
    }
    return null
}
