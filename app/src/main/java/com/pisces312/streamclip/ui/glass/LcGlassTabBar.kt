package com.pisces312.streamclip.ui.glass

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.catalog.components.LiquidBottomTab
import com.kyant.backdrop.catalog.components.LiquidBottomTabs
import com.kyant.backdrop.catalog.components.LocalLiquidBottomTabsGlassProgress
import com.kyant.backdrop.catalog.components.LocalLiquidBottomTabsLiveIndex
import com.kyant.backdrop.catalog.components.LocalLiquidBottomTabsUnderGlass
import com.kyant.backdrop.isRenderEffectSupported
import com.pisces312.streamclip.ui.theme.LcColors
import com.pisces312.streamclip.ui.theme.LcTheme

/** 底部液态玻璃导航项。 */
data class LcGlassTabItem(
    val label: String,
    @DrawableRes val iconRes: Int,
)

/** Robolectric JVM 环境下 AGSL 编译不可用（真实设备不受影响），走静态回退。 */
private val isRobolectricRuntime: Boolean by lazy {
    runCatching { Class.forName("org.robolectric.Robolectric") }.isSuccess
}

/**
 * 底部液态玻璃导航（对齐 BandPilot 的 LiquidGlassTabBar）。
 *
 * 直接使用 BandPilot 拷入的 Kyant0/AndroidLiquidGlass 原版
 * `LiquidBottomTabs / LiquidBottomTab`（实时采样页面 + 折射透镜 + 色散 + 高光 +
 * 拖动跟手 + 果冻拉伸 + 弹簧吸附），仅做主题适配（颜色跟随 LcColors、字号走
 * caption Token）与业务回调；API<31 或未提供 backdrop 时回退静态半透明玻璃。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LcGlassTabBar(
    items: List<LcGlassTabItem>,
    selectedIndex: Int,
    onChanged: (Int) -> Unit,
    colors: LcColors,
    modifier: Modifier = Modifier,
    backdrop: LayerBackdrop? = null,
) {
    val count = items.size.coerceAtLeast(1)
    val safeSelected = selectedIndex.coerceIn(0, count - 1)

    val isDark = colors.dark
    val activeColor = colors.blue
    val inactiveColor = colors.inkMuted
    val currentSelected = rememberUpdatedState(safeSelected)
    val currentOnChanged = rememberUpdatedState(onChanged)
    // 稳定 lambda：官方 LiquidBottomTabs 内部用 remember(selectedTabIndex) 保存 currentIndex，
    // 每次重组传入新 lambda 会重置内部状态导致胶囊不跟手；记住一个闭包读取 rememberUpdatedState。
    val selectedIndexProvider: () -> Int = remember(currentSelected) { { currentSelected.value } }
    val labelSize = LcTheme.typography.caption.fontSize

    val useOfficial = backdrop != null && isRenderEffectSupported() && !isRobolectricRuntime
    if (useOfficial) {
        val containerColor = if (isDark) {
            colors.canvas.copy(alpha = 0.4f)
        } else {
            colors.card.copy(alpha = 0.4f)
        }
        LiquidBottomTabs(
            selectedTabIndex = selectedIndexProvider,
            onTabSelected = { idx ->
                if (idx != currentSelected.value) currentOnChanged.value(idx)
            },
            backdrop = backdrop,
            tabsCount = count,
            isLightTheme = !isDark,
            containerColor = containerColor,
            onSelectedTabTap = {
                currentOnChanged.value(currentSelected.value)
            },
            modifier = modifier
                .testTag("bottom_nav")
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            // 放大镜选中态：可见层静止时显示当前选中项；隐藏采样层全部按选中态渲染，
            // 被选中胶囊采样并随透镜折射，图标随玻璃进度 24→26dp 放大。
            val liveIndex = LocalLiquidBottomTabsLiveIndex.current
            val underGlass = LocalLiquidBottomTabsUnderGlass.current
            val glassProgress = LocalLiquidBottomTabsGlassProgress.current().coerceIn(0f, 1f)
            val iconSize = if (underGlass) (24f + 2f * glassProgress).dp else 24.dp
            items.forEachIndexed { index, item ->
                val atRest = glassProgress < 0.02f
                val selected = if (underGlass) true else (atRest && liveIndex == index)
                val tint = if (selected) activeColor else inactiveColor
                LiquidBottomTab(
                    onClick = { currentOnChanged.value(index) },
                    modifier = Modifier
                        .testTag("tab_$index")
                        .semantics { this.selected = liveIndex == index },
                ) {
                    Icon(
                        painter = painterResource(item.iconRes),
                        contentDescription = item.label,
                        tint = tint,
                        modifier = Modifier.size(iconSize),
                    )
                    Text(
                        text = item.label,
                        color = tint,
                        fontSize = labelSize,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    } else {
        // API<31 或未提供 backdrop：静态半透明玻璃回退
        val barShape = RoundedCornerShape(percent = 50)
        val bgColor = colors.glass
        val shadowColor = Color.Black.copy(alpha = 0.22f)
        Row(
            modifier = modifier
                .testTag("bottom_nav")
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .height(60.dp)
                .shadow(
                    elevation = 9.dp,
                    shape = barShape,
                    clip = false,
                    ambientColor = shadowColor,
                    spotColor = shadowColor,
                )
                .background(bgColor, barShape)
                .border(1.dp, colors.glassBorder, barShape)
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val selected = safeSelected == index
                val tint = if (selected) activeColor else inactiveColor
                val interaction = remember { MutableInteractionSource() }
                val tabShape = RoundedCornerShape(percent = 50)
                Column(
                    modifier = Modifier
                        .testTag("tab_$index")
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(tabShape)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Tab,
                            onClick = { onChanged(index) },
                        ),
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        painter = painterResource(item.iconRes),
                        contentDescription = item.label,
                        tint = tint,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.label,
                        color = tint,
                        fontSize = labelSize,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
