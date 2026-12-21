package com.pisces312.streamclip.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.components.LcFfmpegLogHost
import com.pisces312.streamclip.ui.components.LcFfmpegLogState
import com.pisces312.streamclip.ui.components.LcIconButton
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.components.LcUiHost
import com.pisces312.streamclip.ui.components.LcUiState
import com.pisces312.streamclip.ui.components.LocalLcFfmpegLog
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.components.rememberLcFfmpegLogState
import com.pisces312.streamclip.ui.components.rememberLcUiState
import com.pisces312.streamclip.ui.theme.LcTheme

/**
 * 独立页面（Activity）统一外壳：状态栏纯色 + 标题行（返回 / 标题 / 右侧动作）+ 内容区。
 *
 * 与主界面一样提供 [LocalLcPagePadding]、[LocalLcUi] 与 [LocalLcFfmpegLog]，
 * 内容页直接复用带避让的 LcScreenScroll 即可。
 */
@Composable
fun LcStandaloneScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    ui: LcUiState = rememberLcUiState(),
    logState: LcFfmpegLogState = rememberLcFfmpegLogState(),
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable () -> Unit,
) {
    LcTheme {
        val colors = LcTheme.colors
        val typography = LcTheme.typography
        val density = LocalDensity.current
        val statusTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
        val navBottom = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }

        var barHeightPx by remember { mutableIntStateOf(0) }
        val topPad = with(density) { barHeightPx.toDp() } + 10.dp
        val pagePadding = remember(topPad, navBottom) {
            LcPagePadding(top = topPad, bottom = navBottom)
        }

        CompositionLocalProvider(
            LocalLcUi provides ui,
            LocalLcFfmpegLog provides logState,
            LocalLcPagePadding provides pagePadding,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.canvas),
            ) {
                content()

                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(colors.canvas)
                        .onSizeChanged { barHeightPx = it.height },
                ) {
                    Spacer(Modifier.fillMaxWidth().height(statusTop))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(start = 12.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onBack != null) {
                            LcIconButton(
                                iconRes = R.drawable.ic_back,
                                contentDescription = stringResource(R.string.common_back),
                                onClick = onBack,
                                size = 36.dp,
                                iconSize = 18.dp,
                                tint = colors.inkPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        LcText(
                            text = title,
                            style = typography.title,
                            color = colors.inkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        actions()
                    }
                }

                LcFfmpegLogHost(logState)
                LcUiHost(ui)
            }
        }
    }
}
