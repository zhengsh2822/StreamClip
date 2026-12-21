package com.pisces312.streamclip.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.ui.squircle.LcTokens
import com.pisces312.streamclip.ui.squircle.SquirclePath
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.ui.theme.lcShape

/** G2 虚线描边（仅用于空状态导入卡）。 */
private fun Modifier.lcDashedBorder(
    color: Color,
    width: Dp,
    radius: Dp,
    dash: Dp,
): Modifier = drawWithCache {
    val inset = width.toPx() / 2f
    val androidPath = android.graphics.Path()
    SquirclePath.build(
        androidPath,
        inset,
        inset,
        (size.width - inset).coerceAtLeast(inset),
        (size.height - inset).coerceAtLeast(inset),
        radius.toPx(),
    )
    val path = androidPath.asComposePath()
    val stroke = Stroke(
        width = width.toPx(),
        cap = StrokeCap.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash.toPx(), dash.toPx())),
    )
    onDrawWithContent {
        drawContent()
        drawPath(path, color, style = stroke)
    }
}

/**
 * Bento 卡片容器：卡片底 + 20dp G2 连续圆角 + 1px 高光描边 + 环境阴影。
 */
@Composable
fun LcCard(
    modifier: Modifier = Modifier,
    shape: Shape = LcTheme.shapes.card,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LcTheme.colors
    Column(
        modifier = modifier
            .shadow(
                elevation = LcTokens.SHADOW_CARD_DY.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(LcTokens.SHADOW_CARD_COLOR),
                spotColor = Color(LcTokens.SHADOW_CARD_COLOR),
            )
            .clip(shape)
            .background(colors.card)
            .border(LcTokens.STROKE_HAIRLINE.dp, colors.cardBorder, shape)
            .padding(contentPadding),
        content = content,
    )
}

/** 内嵌槽容器：云絮浅灰 + 12dp G2 连续圆角。 */
@Composable
fun LcInset(
    modifier: Modifier = Modifier,
    shape: Shape = LcTheme.shapes.inset,
    color: Color = LcTheme.colors.inset,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(color)
            .padding(contentPadding),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/** 虚线导入卡容器：2dp 虚线主色描边 + 浅蓝底 + 20dp G2 圆角。 */
@Composable
fun LcDropZone(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LcTheme.colors
    val shape = LcTheme.shapes.card
    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.blueSoft)
            .lcDashedBorder(
                color = colors.blue,
                width = 2.dp,
                radius = LcTokens.RADIUS_CARD.dp,
                dash = 6.dp,
            )
            .padding(contentPadding),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/** 参数值胶囊：冰川浅蓝底 + 晴空蓝文字 + 8dp G2 圆角，恒 12sp。 */
@Composable
fun LcChip(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LcTheme.colors.blue,
    background: Color = LcTheme.colors.blueSoft,
) {
    Box(
        modifier = modifier
            .clip(lcShape(8.dp))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = color,
            style = LcTheme.typography.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 状态徽章色调（按语义映射，不是按彩虹枚举）。 */
enum class LcBadgeTone { MINT, BLUE, AMBER, ROSE, MUTED }

/** 状态徽章：999px 全圆角，恒 12sp。 */
@Composable
fun LcBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: LcBadgeTone = LcBadgeTone.MINT,
) {
    val colors = LcTheme.colors
    val (fg, bg) = when (tone) {
        LcBadgeTone.MINT -> colors.mint to colors.mintSoft
        LcBadgeTone.BLUE -> colors.blue to colors.blueSoft
        LcBadgeTone.AMBER -> colors.amber to colors.amberSoft
        LcBadgeTone.ROSE -> colors.rose to colors.roseSoft
        LcBadgeTone.MUTED -> colors.inkSecondary to colors.inset
    }
    Box(
        modifier = modifier
            .clip(LcTheme.shapes.pill)
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            style = LcTheme.typography.caption,
            maxLines = 1,
        )
    }
}

/** 极轻分割线：1px。 */
@Composable
fun LcDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(LcTheme.colors.divider),
    )
}
