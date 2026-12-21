package com.pisces312.streamclip.ui.screens.log

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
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

/** 日志查看页（Compose 版，对齐原 LogActivity）。 */
@Composable
fun LogScreen(
    state: LogState,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val context = LocalContext.current
    val page = LocalLcPagePadding.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { state.load(context) }
    LaunchedEffect(state.logText) {
        scroll.scrollTo(scroll.maxValue)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = page.top, bottom = page.bottom),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scroll)
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            LcCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
            ) {
                SelectionContainer {
                    LcText(
                        text = state.logText,
                        style = typography.caption.copy(
                            fontFamily = FontFamily.Monospace,
                            lineHeight = typography.caption.fontSize * 1.3f,
                        ),
                        color = colors.inkSecondary,
                    )
                }
            }
        }
        LcSecondaryButton(
            text = stringResource(R.string.scroll_to_bottom),
            onClick = {
                scope.launch { scroll.animateScrollTo(scroll.maxValue) }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        )
    }
}
