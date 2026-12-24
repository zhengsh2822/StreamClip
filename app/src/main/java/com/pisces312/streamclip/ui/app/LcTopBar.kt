package com.pisces312.streamclip.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.R
import com.pisces312.streamclip.model.ModuleGroup
import com.pisces312.streamclip.model.ModuleGroups
import com.pisces312.streamclip.ui.components.LcBadge
import com.pisces312.streamclip.ui.components.LcBadgeTone
import com.pisces312.streamclip.ui.components.LcCapsuleTabs
import com.pisces312.streamclip.ui.components.LcIconButton
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.theme.LcTheme

/**
 * 主界面内容的悬浮避让（实测页眉底边 / 悬浮导航顶边得出，见 LcAppRoot）。
 *
 * - top：页眉高度 + 10dp；内容滚动容器只加内容 padding（不裁视口），
 *   滚动途中内容从顶栏下方穿过；
 * - bottom：悬浮导航顶部到屏幕底 + 10dp；同样只作为内容 padding。
 */
@Immutable
data class LcPagePadding(
    val top: Dp,
    val bottom: Dp,
    val horizontal: Dp = 16.dp,
)

val LocalLcPagePadding = staticCompositionLocalOf { LcPagePadding(top = 0.dp, bottom = 0.dp) }

/**
 * 悬浮顶栏（上实下虚）：
 * 1. 状态栏整段纯色铺满（100% 不透明），保证图标在任何内容滚过时都可读；
 * 2. 渐变区覆盖标题行与组内 tab，从实到虚（lc_canvas → 70% → 同色全透明）；
 * 3. 标题 +「轻剪辑」徽章 + 主题切换 + 设置入口；
 * 4. 组内 tab 归属顶栏（单模块组隐藏）。
 */
@Composable
fun LcTopBar(
    group: ModuleGroup,
    tabIndex: Int,
    onTabSelect: (Int) -> Unit,
    dark: Boolean,
    onToggleTheme: (LayoutCoordinates) -> Unit,
    onOpenTaskQueue: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val density = LocalDensity.current
    val statusTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }

    Column(modifier = modifier.fillMaxWidth()) {
        // 状态栏实底
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(statusTop)
                .background(colors.canvas),
        )
        // 渐变区：标题行 + 组内 tab
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to colors.canvas,
                            0.5f to colors.canvasFadeMid,
                            1f to colors.canvasFade,
                        ),
                    ),
                )
                .padding(bottom = 10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LcText(
                        text = stringResource(group.titleRes),
                        style = typography.title,
                        color = colors.inkPrimary,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(8.dp))
                    LcBadge(
                        text = stringResource(R.string.app_badge),
                        tone = LcBadgeTone.BLUE,
                    )
                }
                var themeCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
                LcIconButton(
                    iconRes = if (dark) R.drawable.ic_sun else R.drawable.ic_moon,
                    contentDescription = stringResource(R.string.theme_toggle),
                    onClick = { themeCoordinates?.let(onToggleTheme) },
                    modifier = Modifier.onGloballyPositioned { themeCoordinates = it },
                )
                Spacer(Modifier.width(8.dp))
                LcIconButton(
                    iconRes = R.drawable.ic_queue,
                    contentDescription = stringResource(R.string.batch_tasks),
                    onClick = onOpenTaskQueue,
                )
                Spacer(Modifier.width(8.dp))
                LcIconButton(
                    iconRes = R.drawable.ic_tab_settings,
                    contentDescription = stringResource(R.string.title_menu),
                    onClick = onOpenSettings,
                )
            }
            if (!group.isSingle) {
                val titles = group.tabIds.map { ModuleGroups.tabTitle(context, it) }
                LcCapsuleTabs(
                    items = titles,
                    selectedIndex = tabIndex,
                    onSelect = onTabSelect,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 15.dp, end = 15.dp, top = 6.dp),
                )
            }
        }
    }
}
