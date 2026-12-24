package com.pisces312.streamclip.ui.screens.log

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.app.LocalLcPagePadding
import com.pisces312.streamclip.ui.components.LcCard
import com.pisces312.streamclip.ui.components.LcSecondaryButton
import com.pisces312.streamclip.ui.components.LcText
import com.pisces312.streamclip.ui.state.LogState
import com.pisces312.streamclip.ui.theme.LcTheme
import kotlinx.coroutines.launch

/** 日志查看页（Compose 版，对齐上游 2.4.1 异步读取与逐行显示）。 */
@Composable
fun LogScreen(
    state: LogState,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val page = LocalLcPagePadding.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { state.load(context) }
    LaunchedEffect(state.lines) {
        if (state.lines.isNotEmpty()) {
            listState.scrollToItem(state.lines.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = page.top, bottom = page.bottom),
    ) {
        if (!state.loaded) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = colors.blue)
            }
        } else {
            LcCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                contentPadding = PaddingValues(12.dp),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.lines) { line ->
                        LcText(
                            text = line,
                            style = typography.caption.copy(
                                fontFamily = FontFamily.Monospace,
                                lineHeight = typography.caption.fontSize * 1.3f,
                            ),
                            color = colors.inkSecondary,
                        )
                    }
                }
            }
        }
        LcSecondaryButton(
            text = stringResource(R.string.scroll_to_bottom),
            iconRes = R.drawable.ic_arrow_downward,
            enabled = state.loaded,
            onClick = {
                scope.launch {
                    if (state.lines.isNotEmpty()) {
                        listState.animateScrollToItem(state.lines.lastIndex)
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        )
    }
}
