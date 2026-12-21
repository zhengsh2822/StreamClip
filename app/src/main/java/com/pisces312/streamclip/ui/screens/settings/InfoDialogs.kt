package com.pisces312.streamclip.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.BuildConfig
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.components.LcPrimaryButton
import com.pisces312.streamclip.ui.components.LcSecondaryButton
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LcUiState
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.OssComponents
import com.pisces312.streamclip.util.UpdateChecker

/** 帮助 / 关于 / 捐赠 / 开源许可弹窗（Compose 版，替代原 View 版 CommonDialogs）。 */
object InfoDialogs {

    /** 使用帮助。 */
    fun showGuide(ctx: Context, ui: LcUiState) {
        val message = buildString {
            appendLine(ctx.getString(R.string.guide_h264_recommend))
            appendLine(ctx.getString(R.string.guide_h264_archive))
            appendLine(ctx.getString(R.string.guide_h264_balanced))
            appendLine(ctx.getString(R.string.guide_h264_quick))
            appendLine()
            appendLine(ctx.getString(R.string.guide_hevc_recommend))
            appendLine(ctx.getString(R.string.guide_hevc_high))
            appendLine(ctx.getString(R.string.guide_hevc_size))
            appendLine(ctx.getString(R.string.guide_hevc_space))
            appendLine()
            appendLine(ctx.getString(R.string.guide_hw_recommend))
            appendLine(ctx.getString(R.string.guide_hw_1080p))
            appendLine(ctx.getString(R.string.guide_hw_720p))
            appendLine(ctx.getString(R.string.guide_hw_speed))
            appendLine()
            appendLine(ctx.getString(R.string.guide_general_title))
            appendLine(ctx.getString(R.string.guide_general_compat))
            appendLine(ctx.getString(R.string.guide_general_size))
            appendLine(ctx.getString(R.string.guide_general_speed))
            appendLine()
            appendLine(ctx.getString(R.string.guide_merge_tip_title))
            appendLine(ctx.getString(R.string.guide_merge_tip))
        }
        ui.alert(
            title = ctx.getString(R.string.guide_title),
            message = message,
            positive = ctx.getString(R.string.guide_ok),
        )
    }

    /** 捐赠。 */
    fun showDonate(ctx: Context, ui: LcUiState) {
        if (BuildConfig.DISTRIBUTION == "store") {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.REPO_URL)))
            return
        }
        ui.showSheet { DonateSheet(ctx, ui) }
    }

    /** 关于。 */
    fun showAbout(ctx: Context, ui: LcUiState) {
        ui.showSheet { AboutSheet(ctx, ui) }
    }

    private fun showLicenses(ctx: Context, ui: LcUiState) {
        ui.showSheet { LicensesSheet(ctx, ui) }
    }

    @Composable
    private fun DonateSheet(ctx: Context, ui: LcUiState) {
        val colors = LcTheme.colors
        val typography = LcTheme.typography
        val config = LocalConfiguration.current
        var zoomAsset by remember { mutableStateOf<String?>(null) }
        val currentZoom = zoomAsset
        if (currentZoom != null) {
            val side = minOf(config.screenWidthDp.dp * 0.8f, config.screenHeightDp.dp * 0.45f)
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                QrImage(ctx, currentZoom, side) {}
            }
            Spacer(Modifier.height(16.dp))
            LcPrimaryButton(
                text = ctx.getString(R.string.about_close),
                onClick = { zoomAsset = null },
                height = 48.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LcText(
                text = ctx.getString(R.string.donate_support_hint),
                style = typography.display,
                color = colors.inkPrimary,
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QrImage(ctx, "donate-alipay.png", 140.dp) { zoomAsset = "donate-alipay.png" }
                Spacer(Modifier.width(16.dp))
                QrImage(ctx, "donate-wechat.png", 140.dp) { zoomAsset = "donate-wechat.png" }
            }
            Spacer(Modifier.height(16.dp))
            LcText(
                text = ctx.getString(R.string.donate_qrcode_desc),
                style = typography.caption,
                color = colors.inkSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            LcPrimaryButton(
                text = ctx.getString(R.string.about_close),
                onClick = { ui.dismissSheet() },
                height = 48.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    @Composable
    private fun QrImage(ctx: Context, assetName: String, size: Dp, onClick: () -> Unit) {
        val bitmap = remember(assetName) {
            runCatching {
                ctx.assets.open(assetName).use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size).clickable(onClick = onClick),
            )
        }
    }

    @Composable
    private fun AboutSheet(ctx: Context, ui: LcUiState) {
        val colors = LcTheme.colors
        val typography = LcTheme.typography
        val config = LocalConfiguration.current
        val versionName = remember {
            try {
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "Unknown"
            } catch (e: Exception) {
                "Unknown"
            }
        }
        val historyText = remember {
            val changelog = try {
                ctx.assets.open("CHANGELOG.md").bufferedReader().use { it.readText() }
            } catch (e: Exception) {
                null
            }
            if (changelog != null) parseChangelogHistory(changelog) else ctx.getString(R.string.about_changelog_fallback)
        }
        val maxH = config.screenHeightDp.dp * 0.42f

        LcText(
            text = ctx.getString(R.string.title_about),
            style = typography.display,
            color = colors.inkPrimary,
        )
        Spacer(Modifier.height(8.dp))
        LcText(
            text = "GitHub: ${UpdateChecker.REPO_URL}",
            style = typography.body,
            color = colors.blue,
            modifier = Modifier.clickable {
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.REPO_URL)))
                }
            },
        )
        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxH)
                .verticalScroll(rememberScrollState()),
        ) {
            SelectionContainer {
                Column {
                    LcText(
                        text = ctx.getString(R.string.app_name_with_version, versionName),
                        style = typography.body,
                        color = colors.inkPrimary,
                    )
                    Spacer(Modifier.height(8.dp))
                    LcText(
                        text = historyText,
                        style = typography.caption,
                        color = colors.inkSecondary,
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LcSecondaryButton(
                text = ctx.getString(R.string.about_licenses),
                onClick = { showLicenses(ctx, ui) },
                height = 48.dp,
                modifier = Modifier.weight(1f),
            )
            LcPrimaryButton(
                text = ctx.getString(R.string.about_close),
                onClick = { ui.dismissSheet() },
                height = 48.dp,
                modifier = Modifier.weight(1f),
            )
        }
    }

    @Composable
    private fun LicensesSheet(ctx: Context, ui: LcUiState) {
        val colors = LcTheme.colors
        val typography = LcTheme.typography
        val config = LocalConfiguration.current
        LcText(
            text = ctx.getString(R.string.about_licenses),
            style = typography.display,
            color = colors.inkPrimary,
        )
        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = config.screenHeightDp.dp * 0.48f)
                .verticalScroll(rememberScrollState()),
        ) {
            OssComponents.all().forEach { comp ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(comp.url)))
                            }
                        }
                        .padding(vertical = 8.dp),
                ) {
                    LcText(
                        text = comp.label,
                        style = typography.body,
                        color = colors.inkPrimary,
                    )
                    val coord = comp.coordinate
                    if (coord != null) {
                        LcText(
                            text = coord,
                            style = typography.caption,
                            color = colors.inkMuted,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        LcPrimaryButton(
            text = ctx.getString(R.string.about_close),
            onClick = { ui.dismissSheet() },
            height = 48.dp,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    private fun parseChangelogHistory(changelog: String): String {
        val lines = changelog.lines()
        val result = mutableListOf<String>()
        var inVersionSection = false
        var currentVersion = ""
        var currentSummary = mutableListOf<String>()
        for (line in lines) {
            val trimmed = line.trim()
            when {
                trimmed.startsWith("## [") -> {
                    if (currentVersion.isNotEmpty() && currentSummary.isNotEmpty()) {
                        result.add("$currentVersion - ${currentSummary.joinToString(", ")}")
                    }
                    val versionMatch = Regex("""## \[(.+?)\]""").find(trimmed)
                    currentVersion = versionMatch?.groupValues?.get(1) ?: ""
                    currentSummary = mutableListOf()
                    inVersionSection = currentVersion != "Unreleased"
                }

                trimmed.startsWith("### ") && inVersionSection -> {}
                trimmed.startsWith("- ") && inVersionSection && currentVersion.isNotEmpty() -> {
                    val item = trimmed.removePrefix("- ").trim()
                    val boldMatch = Regex("""\*\*(.+?)\*\*""").find(item)
                    val summary = if (boldMatch != null) {
                        boldMatch.groupValues[1]
                    } else {
                        item.take(40) + if (item.length > 40) "…" else ""
                    }
                    if (summary.isNotEmpty() && !currentSummary.contains(summary)) {
                        currentSummary.add(summary)
                    }
                }

                trimmed.isEmpty() -> {}
            }
        }
        if (currentVersion.isNotEmpty() && currentSummary.isNotEmpty()) {
            result.add("$currentVersion - ${currentSummary.joinToString(", ")}")
        }
        return result.joinToString("\n")
    }
}
