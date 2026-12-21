package com.pisces312.streamclip.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.ui.theme.lcShape

/**
 * 浅色输入框（对齐 bg_input：云絮浅灰 + 1px 描边 + 12dp G2 圆角 + 12dp 内边距）。
 * 文本走 L4 正文 Token，提示走雾岩灰；支持单行 / 多行。
 */
@Composable
fun LcInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    enabled: Boolean = true,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val shape = lcShape(12.dp)
    val interaction = remember { MutableInteractionSource() }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        maxLines = if (singleLine) 1 else maxLines,
        textStyle = typography.body.copy(color = colors.inkPrimary),
        cursorBrush = SolidColor(colors.blue),
        interactionSource = interaction,
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.inset)
                    .border(1.dp, colors.border, shape)
                    .padding(12.dp),
            ) {
                if (value.isEmpty() && placeholder != null) {
                    LcText(
                        text = placeholder,
                        style = typography.body,
                        color = colors.inkMuted,
                    )
                }
                innerTextField()
            }
        },
    )
}

/** 横向细进度条（晴空蓝 / 云絮灰轨道，对应 Material 水平 ProgressBar 的轻量版）。 */
@Composable
fun LcProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val colors = LcTheme.colors
    Canvas(modifier = modifier.fillMaxWidth().height(4.dp)) {
        val r = size.height / 2f
        drawRoundRect(
            color = colors.switchOff,
            size = size,
            cornerRadius = CornerRadius(r, r),
        )
        val w = size.width * progress.coerceIn(0f, 1f)
        if (w > 0f) {
            drawRoundRect(
                color = colors.blue,
                size = Size(w.coerceAtLeast(size.height), size.height),
                cornerRadius = CornerRadius(r, r),
            )
        }
    }
}
