package com.pisces312.streamclip.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.ui.squircle.LcTokens
import com.pisces312.streamclip.ui.theme.LcSpring
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.ui.theme.lcShape

/**
 * 按压弹簧反馈：按下用 PRESS 快速缩到 0.965，抬起用 BOUNCY 带过冲回弹。
 * 动画途中可连续打断（animateFloatAsState 天然可打断）。
 */
@Composable
fun Modifier.lcPressScale(
    interaction: MutableInteractionSource,
    enabled: Boolean = true,
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.965f else 1f,
        animationSpec = if (pressed) LcSpring.Press else LcSpring.Bouncy,
        label = "lcPressScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** 主 CTA 按钮：晴空微渐变 + 白色文字 + 蓝色环境阴影（每页最多 1 个）。 */
@Composable
fun LcPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 52.dp,
    @DrawableRes iconRes: Int? = null,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val shape = LcTheme.shapes.button
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.55f)
            .lcPressScale(interaction, enabled)
            .shadow(
                elevation = LcTokens.SHADOW_CTA_DY.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(LcTokens.SHADOW_CTA_COLOR),
                spotColor = Color(LcTokens.SHADOW_CTA_COLOR),
            )
            .clip(shape)
            .background(Brush.linearGradient(listOf(colors.blue, colors.sky)))
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = Color.White.copy(alpha = 0.2f)),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = colors.inkOnAccent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = colors.inkOnAccent,
                style = typography.section,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 次级按钮：卡片底 + 1px 描边 + 极轻阴影 + 深岩文字。 */
@Composable
fun LcSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 52.dp,
    @DrawableRes iconRes: Int? = null,
    contentColor: Color = LcTheme.colors.inkPrimary,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val shape = LcTheme.shapes.button
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.55f)
            .lcPressScale(interaction, enabled)
            .shadow(
                elevation = LcTokens.SHADOW_SOFT_DY.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(LcTokens.SHADOW_SOFT_COLOR),
                spotColor = Color(LcTokens.SHADOW_SOFT_COLOR),
            )
            .clip(shape)
            .background(colors.card)
            .border(LcTokens.STROKE_HAIRLINE.dp, colors.borderStrong, shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = colors.ripple),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                color = contentColor,
                style = typography.section,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 幽灵按钮：浅蓝胶囊底，仅文字（卡片内轻量操作）。 */
@Composable
fun LcGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val shape = lcShape(8.dp)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(32.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .lcPressScale(interaction, enabled)
            .clip(shape)
            .background(colors.blueSoft)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = colors.blue.copy(alpha = 0.12f)),
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.blue,
            style = typography.caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 圆形图标按钮（顶栏主题切换 / 设置入口等）：白卡片底 + 轻阴影 + 按压弹簧。 */
@Composable
fun LcIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    tint: Color = LcTheme.colors.inkSecondary,
    background: Color = LcTheme.colors.card,
    borderColor: Color = LcTheme.colors.cardBorder,
) {
    val shape = LcTheme.shapes.pill
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .lcPressScale(interaction)
            .shadow(
                elevation = LcTokens.SHADOW_SOFT_DY.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(LcTokens.SHADOW_SOFT_COLOR),
                spotColor = Color(LcTokens.SHADOW_SOFT_COLOR),
            )
            .clip(shape)
            .background(background)
            .border(LcTokens.STROKE_HAIRLINE.dp, borderColor, shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = LcTheme.colors.ripple, bounded = true),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** 圆形图标按钮（矢量图标版，用于日志页顶栏复制 / 分享 / 清空等操作）。 */
@Composable
fun LcVectorIconButton(
    imageVector: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    tint: Color = LcTheme.colors.inkSecondary,
) {
    val shape = LcTheme.shapes.pill
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .lcPressScale(interaction)
            .shadow(
                elevation = LcTokens.SHADOW_SOFT_DY.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(LcTokens.SHADOW_SOFT_COLOR),
                spotColor = Color(LcTokens.SHADOW_SOFT_COLOR),
            )
            .clip(shape)
            .background(LcTheme.colors.card)
            .border(LcTokens.STROKE_HAIRLINE.dp, LcTheme.colors.cardBorder, shape)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = LcTheme.colors.ripple, bounded = true),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}
