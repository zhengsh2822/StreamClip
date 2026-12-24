package com.pisces312.streamclip.ui.app

import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.pisces312.streamclip.MainActivity
import com.pisces312.streamclip.model.ModuleGroups
import com.pisces312.streamclip.ui.BatchTaskActivity
import com.pisces312.streamclip.ui.SettingsActivity
import com.pisces312.streamclip.ui.components.LcFfmpegLogHost
import com.pisces312.streamclip.ui.components.LcThemeReveal
import com.pisces312.streamclip.ui.components.LcUiHost
import com.pisces312.streamclip.ui.components.LcUiState
import com.pisces312.streamclip.ui.components.LocalLcFfmpegLog
import com.pisces312.streamclip.ui.components.LocalLcUi
import com.pisces312.streamclip.ui.components.rememberLcFfmpegLogState
import com.pisces312.streamclip.ui.glass.LcGlassTabBar
import com.pisces312.streamclip.ui.glass.LcGlassTabItem
import com.pisces312.streamclip.ui.state.LcScreenStates
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.util.SessionStore

/**
 * 主界面根布局（对齐 BandPilot 的 BandPilotRoot 结构）：
 *
 * ```
 * Box（画布底层）
 * ├── layerBackdrop 内容层（横向滑动切换 4 大类，底部玻璃实时采样）
 * ├── 悬浮顶栏 LcTopBar（上实下虚：状态栏纯色 + 渐变区标题行 + 组内胶囊 tab）
 * ├── 底部液态玻璃导航 LcGlassTabBar（LiquidBottomTabs + 放大镜选中态）
 * └── LcUiHost（弹窗 / 选择面板 / Toast）
 * ```
 *
 * 内容避让由实测页眉高度与悬浮导航顶边得出（[LocalLcPagePadding]），
 * 内容一路画到屏幕底，扫码容器只加内容 padding、不裁视口。
 */
@Composable
fun LcAppRoot(activity: MainActivity, ui: LcUiState) {
    val groups = ModuleGroups.ALL
    val colors = LcTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current

    var groupIndex by rememberSaveable {
        mutableIntStateOf(SessionStore.moduleIndex(context).coerceIn(0, groups.size - 1))
    }
    val tabIndices = remember {
        mutableStateListOf<Int>().apply {
            groups.forEach { g ->
                add(SessionStore.tabIndex(context, g.id).coerceIn(0, (g.tabIds.size - 1).coerceAtLeast(0)))
            }
        }
    }
    val safeGroupIndex = groupIndex.coerceIn(0, groups.size - 1)
    val group = groups[safeGroupIndex]

    // 实测页眉底边与悬浮导航顶边 → 内容内容 padding
    var headerHeightPx by remember { mutableIntStateOf(0) }
    var rootHeightPx by remember { mutableIntStateOf(0) }
    var navTopPx by remember { mutableFloatStateOf(-1f) }
    val navBarBottomDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val topPad = with(density) { headerHeightPx.toDp() } + 10.dp
    val bottomPad = if (navTopPx >= 0f && rootHeightPx > 0) {
        with(density) { (rootHeightPx - navTopPx).toDp() } + 10.dp
    } else {
        90.dp + navBarBottomDp
    }
    val pagePadding = remember(topPad, bottomPad) {
        LcPagePadding(top = topPad, bottom = bottomPad)
    }

    val bg = colors.canvas
    val backdropOnDraw: ContentDrawScope.() -> Unit = remember(bg) {
        {
            drawRect(bg)
            drawContent()
        }
    }
    val backdrop = rememberLayerBackdrop(onDraw = backdropOnDraw)

    val states = remember { LcScreenStates() }
    val logState = rememberLcFfmpegLogState()
    DisposableEffect(Unit) {
        onDispose { states.dispose() }
    }

    LcThemeReveal {
    CompositionLocalProvider(
        LocalLcUi provides ui,
        LocalLcFfmpegLog provides logState,
        LocalLcPagePadding provides pagePadding,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .onSizeChanged { rootHeightPx = it.height },
        ) {
            // 内容层：layerBackdrop 记录页面背景与内容，供底部液态玻璃实时采样
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop),
            ) {
                AnimatedContent(
                    targetState = safeGroupIndex,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        val easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
                        slideInHorizontally(tween(300, easing = easing)) { dir * it } togetherWith
                            slideOutHorizontally(tween(300, easing = easing)) { -dir * it }
                    },
                    label = "group",
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    val currentGroup = groups.getOrNull(page)
                    if (currentGroup != null) {
                        LcGroupContent(
                            group = currentGroup,
                            tabIndex = tabIndices.getOrElse(page) { 0 },
                            onTabIndexChange = { idx ->
                                if (page in tabIndices.indices) {
                                    tabIndices[page] = idx
                                    SessionStore.setTabIndex(context, currentGroup.id, idx)
                                }
                            },
                            states = states,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            // 顶栏：浮在页面之上（上实下虚）
            LcTopBar(
                group = group,
                tabIndex = tabIndices.getOrElse(safeGroupIndex) { 0 },
                onTabSelect = { idx ->
                    if (safeGroupIndex in tabIndices.indices) {
                        tabIndices[safeGroupIndex] = idx
                        SessionStore.setTabIndex(context, group.id, idx)
                    }
                },
                dark = colors.dark,
                onToggleTheme = { coords ->
                    val decor = activity.window.decorView
                    val loc = IntArray(2)
                    decor.getLocationOnScreen(loc)
                    val win = coords.localToWindow(Offset.Zero)
                    val cx = loc[0] + win.x + coords.size.width / 2f
                    val cy = loc[1] + win.y + coords.size.height / 2f
                    activity.requestThemeToggle(cx, cy)
                },
                onOpenTaskQueue = {
                    context.startActivity(Intent(context, BatchTaskActivity::class.java))
                },
                onOpenSettings = {
                    context.startActivity(Intent(context, SettingsActivity::class.java))
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onSizeChanged { headerHeightPx = it.height },
            )

            // 底部悬浮液态玻璃导航（Kyant0/AndroidLiquidGlass 原版 LiquidBottomTabs）
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onGloballyPositioned { navTopPx = it.positionInWindow().y },
            ) {
                val navItems = groups.map {
                    LcGlassTabItem(label = stringResource(it.titleRes), iconRes = it.iconRes)
                }
                LcGlassTabBar(
                    items = navItems,
                    selectedIndex = safeGroupIndex,
                    onChanged = { idx ->
                        if (idx != safeGroupIndex) {
                            groupIndex = idx
                            SessionStore.setModuleIndex(context, idx)
                        }
                    },
                    colors = colors,
                    backdrop = backdrop,
                )
            }

            // FFmpeg 实时日志弹层（挂在根层：切 tab 不中断任务与日志）
            LcFfmpegLogHost(logState)

            // 弹窗 / 选择面板 / 轻提示
            LcUiHost(ui)
        }
    }
    }
}
