package com.pisces312.streamclip.ui.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 滚动型功能页骨架：内容延伸至屏幕边缘，通过内容 padding 避让悬浮顶栏 / 底部导航。
 *
 * 关键：`verticalScroll` 写在 `padding` 之前 —— 视口保持全屏、内容带 padding 滚动，
 * 滚动途中内容从悬浮层下方穿过（等价于旧版 clipToPadding=false）。
 */
@Composable
fun LcScreenScroll(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val page = LocalLcPagePadding.current
    val scroll = rememberScrollState()
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(
                start = page.horizontal,
                end = page.horizontal,
                top = page.top + 4.dp,
                bottom = page.bottom + 16.dp,
            ),
        content = content,
    )
}
