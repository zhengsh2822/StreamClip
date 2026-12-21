package com.pisces312.streamclip.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.ui.theme.LcTheme

/** 统一文字组件：默认 L4 正文 + 主文字色，字号只来自 LcTheme.typography 的 Token。 */
@Composable
fun LcText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LcTheme.typography.body,
    color: Color = LcTheme.colors.inkPrimary,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    textAlign: TextAlign? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        style = style,
        maxLines = maxLines,
        overflow = overflow,
        textAlign = textAlign,
    )
}

/** 统一图标组件：复用 res/drawable 矢量图，按 Token 上色。 */
@Composable
fun LcIcon(
    @DrawableRes res: Int,
    modifier: Modifier = Modifier,
    tint: Color = LcTheme.colors.inkSecondary,
    size: Dp = 20.dp,
    contentDescription: String? = null,
) {
    Icon(
        painter = painterResource(res),
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.size(size),
    )
}
