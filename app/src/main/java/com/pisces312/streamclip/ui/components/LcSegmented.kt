package com.pisces312.streamclip.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.ui.squircle.LcTokens
import com.pisces312.streamclip.ui.theme.LcSpring
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.ui.theme.lcShape
import kotlin.math.roundToInt

/**
 * 浅底分段控制器（对应 View 版 LcSegmented）。
 *
 * 轨道 = 默认态白底 + 1px 描边 + 轻阴影；滑块 = 选中态浅灰；选中文字晴空蓝。
 * 滑块位置由弹簧驱动（SNAPPY），连续切换可打断。
 */
@Composable
fun LcSegmented(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
) {
    if (items.isEmpty()) return
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val trackShape = LcTheme.shapes.inset
    val thumbShape = lcShape((LcTokens.RADIUS_INSET - 2f).dp)
    val pos = remember { Animatable(selectedIndex.toFloat()) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(selectedIndex) {
        if (!initialized) {
            pos.snapTo(selectedIndex.toFloat())
            initialized = true
        } else {
            pos.animateTo(selectedIndex.toFloat(), LcSpring.Snappy)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .shadow(
                elevation = 1.dp,
                shape = trackShape,
                clip = false,
                ambientColor = Color(LcTokens.SHADOW_SOFT_COLOR),
                spotColor = Color(LcTokens.SHADOW_SOFT_COLOR),
            )
            .clip(trackShape)
            .background(colors.segmentTrack)
            .border(1.dp, colors.border, trackShape)
            .padding(4.dp),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val itemWidth = maxWidth / items.size
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset((itemWidth.toPx() * pos.value).roundToInt(), 0)
                    }
                    .width(itemWidth)
                    .fillMaxHeight()
                    .clip(thumbShape)
                    .background(colors.segmentThumb),
            )
            Row(modifier = Modifier.fillMaxSize()) {
                items.forEachIndexed { index, label ->
                    val interaction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(thumbShape)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { onSelect(index) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        LcText(
                            text = label,
                            style = typography.body,
                            color = if (index == selectedIndex) colors.blue else colors.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
