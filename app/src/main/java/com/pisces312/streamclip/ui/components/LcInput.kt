package com.pisces312.streamclip.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.clipRect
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

/**
 * 横向细进度条（晴空蓝 / 云絮灰轨道，对应 Material 水平 ProgressBar 的轻量版）。
 *
 * @param indeterminate 总时长未知时显示循环滑块（对齐 Material indeterminate 进度条）
 */
@Composable
fun LcProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    indeterminate: Boolean = false,
) {
    val colors = LcTheme.colors
    val slide = if (indeterminate) {
        val transition = rememberInfiniteTransition(label = "lcProgress")
        val x by transition.animateFloat(
            initialValue = -0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
            label = "lcProgressSlide",
        )
        x
    } else {
        0f
    }
    Canvas(modifier = modifier.fillMaxWidth().height(4.dp)) {
        val r = size.height / 2f
        drawRoundRect(
            color = colors.switchOff,
            size = size,
            cornerRadius = CornerRadius(r, r),
        )
        if (indeterminate) {
            val segW = size.width * 0.35f
            clipRect {
                drawRoundRect(
                    color = colors.blue,
                    topLeft = Offset(size.width * slide, 0f),
                    size = Size(segW, size.height),
                    cornerRadius = CornerRadius(r, r),
                )
            }
        } else {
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
}
