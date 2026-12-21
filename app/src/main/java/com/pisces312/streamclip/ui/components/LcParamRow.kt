package com.pisces312.streamclip.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.ui.theme.lcShape

/**
 * 紧凑分组参数行（对应 View 版 LcParamRow）。
 *
 * 标题(16) + 值胶囊(12) 同一行，副标题(12) 独占下一行；右侧箭头。多个参数行放进
 * LcCard，行间用 LcDivider，即构成紧凑分组参数列表。
 */
@Composable
fun LcParamRow(
    label: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    hint: String? = null,
    @DrawableRes iconRes: Int? = null,
    showInfo: Boolean = false,
    showChevron: Boolean = true,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    onInfoClick: (() -> Unit)? = null,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interaction,
            indication = ripple(color = colors.ripple),
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.55f)
            .then(clickModifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (iconRes != null) {
                    LcIcon(
                        res = iconRes,
                        tint = colors.inkSecondary,
                        size = 20.dp,
                        modifier = Modifier.padding(end = 10.dp),
                    )
                }
                LcText(
                    text = label,
                    style = typography.body,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!value.isNullOrEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    LcChip(text = value)
                }
                if (showInfo) {
                    Spacer(Modifier.width(6.dp))
                    val infoInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(LcTheme.shapes.pill)
                            .background(colors.inset)
                            .then(
                                if (onInfoClick != null) {
                                    Modifier.clickable(
                                        interactionSource = infoInteraction,
                                        indication = null,
                                        onClick = onInfoClick,
                                    )
                                } else {
                                    Modifier
                                }
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        LcText(
                            text = "i",
                            style = typography.caption,
                            color = colors.inkMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
            if (!hint.isNullOrEmpty()) {
                LcText(
                    text = hint,
                    style = typography.caption,
                    color = colors.inkMuted,
                    modifier = Modifier.padding(top = 5.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showChevron) {
            LcIcon(
                res = R.drawable.ic_chevron_right,
                tint = colors.inkMuted,
                size = 16.dp,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

/**
 * N 格直选胶囊组（对应 View 版 LcOptionGrid）。
 * 选中项实心晴空蓝，未选中云絮浅灰底 + 雾岩文字。
 */
@Composable
fun LcOptionGrid(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val shape = lcShape(12.dp)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, option ->
            val active = index == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp)
                    .clip(shape)
                    .background(if (active) colors.blue else colors.inset)
                    .clickable(
                        interactionSource = interaction,
                        indication = ripple(color = colors.ripple),
                        role = Role.Button,
                        onClick = { onSelect(index) },
                    )
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                LcText(
                    text = option,
                    style = typography.body,
                    color = if (active) colors.inkOnAccent else colors.inkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
