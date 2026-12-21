package com.pisces312.streamclip.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pisces312.streamclip.ui.theme.LcTheme
import com.pisces312.streamclip.ui.theme.lcShape
import kotlinx.coroutines.delay

internal data class LcAlertSpec(
    val id: Int,
    val title: String,
    val message: String,
    val positive: String,
    val negative: String?,
    val onPositive: (() -> Unit)?,
    val onNegative: (() -> Unit)?,
    val cancelable: Boolean,
    val dismissOnPositive: Boolean,
)

internal data class LcPickerSpec(
    val id: Int,
    val radio: Boolean,
    val title: String,
    val items: List<String>,
    val selectedIndex: Int,
    val onSelect: (Int) -> Unit,
)

internal data class LcToastSpec(
    val id: Int,
    val message: String,
    @DrawableRes val iconRes: Int,
)

internal data class LcInputSpec(
    val id: Int,
    val title: String?,
    val initialText: String,
    val hint: String?,
    val positive: String,
    val negative: String?,
    val errorMessage: String,
    val validate: (String) -> Boolean,
    val onConfirm: (String) -> Unit,
)

internal data class LcResultSpec(
    val id: Int,
    val title: String,
    val fileName: String,
    val filePath: String,
    val actions: List<Pair<String, () -> Unit>>,
    val closeLabel: String,
)

internal data class LcSheetSpec(
    val id: Int,
    val cancelable: Boolean,
    val content: @Composable ColumnScope.() -> Unit,
)

/**
 * 全局弹层宿主状态：对应 View 版的 LcAlert / LcParamPicker.showSheet / LcToast。
 *
 * 由根界面 `rememberLcUiState()` 创建，通过 `LocalLcUi` 下发；
 * 各 Screen 直接 `LocalLcUi.current.alert(...)` / `.picker(...)` / `.toast(...)`。
 * 同一时刻同一类弹层只保留一个（新请求直接顶替旧弹层，避免堆叠卡死）。
 */
@Stable
class LcUiState {
    internal var alertSpec by mutableStateOf<LcAlertSpec?>(null)
    internal var pickerSpec by mutableStateOf<LcPickerSpec?>(null)
    internal var toastSpec by mutableStateOf<LcToastSpec?>(null)
    internal var inputSpec by mutableStateOf<LcInputSpec?>(null)
    internal var resultSpec by mutableStateOf<LcResultSpec?>(null)
    internal var sheetSpec by mutableStateOf<LcSheetSpec?>(null)
    private var sequence = 0
    private fun nextId(): Int = ++sequence

    /** 文本二按钮（或单按钮）弹窗。 */
    fun alert(
        title: String,
        message: String,
        positive: String,
        negative: String? = null,
        onPositive: (() -> Unit)? = null,
        onNegative: (() -> Unit)? = null,
        cancelable: Boolean = true,
        dismissOnPositive: Boolean = true,
    ) {
        alertSpec = LcAlertSpec(
            id = nextId(),
            title = title,
            message = message,
            positive = positive,
            negative = negative,
            onPositive = onPositive,
            onNegative = onNegative,
            cancelable = cancelable,
            dismissOnPositive = dismissOnPositive,
        )
    }

    /** 参数选择面板（对应 LcParamPicker.showSheet）：标题 + 选项列表。 */
    fun picker(
        title: String,
        options: List<String>,
        selectedIndex: Int,
        onPick: (Int) -> Unit,
    ) {
        pickerSpec = LcPickerSpec(
            id = nextId(),
            radio = false,
            title = title,
            items = options,
            selectedIndex = selectedIndex,
            onSelect = onPick,
        )
    }

    /** 单选列表弹窗（对应 LcAlert.showSingleChoice）：标题 + 单选圆点列表。 */
    fun singleChoice(
        title: String,
        items: List<String>,
        selectedIndex: Int,
        onSelect: (Int) -> Unit,
    ) {
        pickerSpec = LcPickerSpec(
            id = nextId(),
            radio = true,
            title = title,
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
        )
    }

    /** 主题化轻提示（替代系统 Toast）。 */
    fun toast(message: String, @DrawableRes iconRes: Int = 0) {
        toastSpec = LcToastSpec(id = nextId(), message = message, iconRes = iconRes)
    }

    /**
     * 带输入框的弹窗（替代原 LcAlert.showCustom + EditText + dismissOnPositive=false）。
     * 主按钮点击先走 [validate]：通过才回调 [onConfirm] 并关闭，不通过显示 [errorMessage]。
     */
    fun input(
        title: String?,
        initialText: String,
        hint: String?,
        positive: String,
        negative: String?,
        errorMessage: String,
        validate: (String) -> Boolean,
        onConfirm: (String) -> Unit,
    ) {
        inputSpec = LcInputSpec(
            id = nextId(),
            title = title,
            initialText = initialText,
            hint = hint,
            positive = positive,
            negative = negative,
            errorMessage = errorMessage,
            validate = validate,
            onConfirm = onConfirm,
        )
    }

    /** 处理完成弹窗（替代原 ResultDialogHelper：文件名 + 绝对路径 + 2×2 操作网格 + 关闭）。 */
    fun result(
        title: String,
        fileName: String,
        filePath: String,
        closeLabel: String,
        actions: List<Pair<String, () -> Unit>>,
    ) {
        resultSpec = LcResultSpec(
            id = nextId(),
            title = title,
            fileName = fileName,
            filePath = filePath,
            actions = actions,
            closeLabel = closeLabel,
        )
    }

    /** 通用自定义底部弹层（用于帮助 / 关于 / 捐赠等富内容弹窗）。 */
    fun showSheet(
        cancelable: Boolean = true,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        sheetSpec = LcSheetSpec(id = nextId(), cancelable = cancelable, content = content)
    }

    /** 立即关闭自定义弹层。 */
    fun dismissSheet() {
        sheetSpec = null
    }
}

@Composable
fun rememberLcUiState(): LcUiState = remember { LcUiState() }

val LocalLcUi = staticCompositionLocalOf<LcUiState> {
    error("LcUiState not provided; wrap content with CompositionLocalProvider(LocalLcUi provides ...)")
}

/** 全局弹层宿主：挂载在根界面最上层，渲染弹窗 / 选择面板 / 轻提示。 */
@Composable
fun LcUiHost(state: LcUiState, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize()) {
        state.alertSpec?.let { spec ->
            key(spec.id) {
                var open by remember { mutableStateOf(true) }
                AlertOverlay(
                    spec = spec,
                    open = open,
                    onRequestClose = { open = false },
                    onHidden = { if (state.alertSpec?.id == spec.id) state.alertSpec = null },
                )
            }
        }
        state.pickerSpec?.let { spec ->
            key(spec.id) {
                var open by remember { mutableStateOf(true) }
                PickerOverlay(
                    spec = spec,
                    open = open,
                    onRequestClose = { open = false },
                    onHidden = { if (state.pickerSpec?.id == spec.id) state.pickerSpec = null },
                )
            }
        }
        state.inputSpec?.let { spec ->
            key(spec.id) {
                var open by remember { mutableStateOf(true) }
                InputOverlay(
                    spec = spec,
                    open = open,
                    onRequestClose = { open = false },
                    onHidden = { if (state.inputSpec?.id == spec.id) state.inputSpec = null },
                )
            }
        }
        state.resultSpec?.let { spec ->
            key(spec.id) {
                var open by remember { mutableStateOf(true) }
                ResultOverlay(
                    spec = spec,
                    open = open,
                    onRequestClose = { open = false },
                    onHidden = { if (state.resultSpec?.id == spec.id) state.resultSpec = null },
                )
            }
        }
        state.sheetSpec?.let { spec ->
            key(spec.id) {
                var open by remember { mutableStateOf(true) }
                LcSheetFrame(
                    open = open,
                    onRequestClose = { open = false },
                    onHidden = { if (state.sheetSpec?.id == spec.id) state.sheetSpec = null },
                    cancelable = spec.cancelable,
                ) {
                    spec.content.invoke(this)
                }
            }
        }
        state.toastSpec?.let { spec ->
            key(spec.id) {
                ToastOverlay(
                    spec = spec,
                    onHidden = { if (state.toastSpec?.id == spec.id) state.toastSpec = null },
                )
            }
        }
    }
}

@Composable
private fun AlertOverlay(
    spec: LcAlertSpec,
    open: Boolean,
    onRequestClose: () -> Unit,
    onHidden: () -> Unit,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val maxH = LocalConfiguration.current.screenHeightDp.dp * 0.55f
    LcSheetFrame(
        open = open,
        onRequestClose = onRequestClose,
        onHidden = onHidden,
        cancelable = spec.cancelable,
    ) {
        LcText(text = spec.title, style = typography.display, color = colors.inkPrimary)
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxH)
                .verticalScroll(rememberScrollState()),
        ) {
            LcText(
                text = spec.message,
                style = typography.body.copy(lineHeight = typography.body.fontSize * 1.45f),
                color = colors.inkSecondary,
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (spec.negative != null) {
                LcSecondaryButton(
                    text = spec.negative,
                    onClick = {
                        spec.onNegative?.invoke()
                        onRequestClose()
                    },
                    modifier = Modifier.weight(1f),
                    height = 48.dp,
                )
            }
            LcPrimaryButton(
                text = spec.positive,
                onClick = {
                    spec.onPositive?.invoke()
                    if (spec.dismissOnPositive) onRequestClose()
                },
                modifier = Modifier.weight(1f),
                height = 48.dp,
            )
        }
    }
}

@Composable
private fun PickerOverlay(
    spec: LcPickerSpec,
    open: Boolean,
    onRequestClose: () -> Unit,
    onHidden: () -> Unit,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    val maxH = LocalConfiguration.current.screenHeightDp.dp * 0.55f
    LcSheetFrame(
        open = open,
        onRequestClose = onRequestClose,
        onHidden = onHidden,
    ) {
        if (spec.radio) {
            LcText(
                text = spec.title,
                style = typography.display,
                color = colors.inkPrimary,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxH)
                    .verticalScroll(rememberScrollState()),
            ) {
                Column {
                    spec.items.forEachIndexed { index, label ->
                        val interaction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .clickable(
                                    interactionSource = interaction,
                                    indication = ripple(color = colors.ripple),
                                    onClick = {
                                        spec.onSelect(index)
                                        onRequestClose()
                                    },
                                )
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioDot(checked = index == spec.selectedIndex)
                            Spacer(Modifier.width(14.dp))
                            LcText(
                                text = label,
                                style = typography.body,
                                color = colors.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        } else {
            LcText(
                text = spec.title,
                style = typography.body,
                color = colors.inkPrimary,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxH)
                    .verticalScroll(rememberScrollState()),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    spec.items.forEachIndexed { index, option ->
                        val active = index == spec.selectedIndex
                        val interaction = remember { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(lcShape(16.dp))
                                .background(if (active) colors.blueSoft else colors.insetSoft)
                                .clickable(
                                    interactionSource = interaction,
                                    indication = ripple(color = colors.ripple),
                                    onClick = {
                                        spec.onSelect(index)
                                        onRequestClose()
                                    },
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            LcText(
                                text = option,
                                style = typography.caption,
                                color = if (active) colors.blue else colors.inkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioDot(checked: Boolean) {
    val colors = LcTheme.colors
    Canvas(modifier = Modifier.size(22.dp)) {
        val r = size.minDimension / 2f
        val stroke = 2.dp.toPx()
        drawCircle(
            color = if (checked) colors.blue else colors.inkMuted,
            radius = r - stroke / 2f,
            style = Stroke(width = stroke),
        )
        if (checked) {
            drawCircle(color = colors.blue, radius = r * 0.48f)
        }
    }
}

@Composable
private fun InputOverlay(
    spec: LcInputSpec,
    open: Boolean,
    onRequestClose: () -> Unit,
    onHidden: () -> Unit,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    var text by remember { mutableStateOf(spec.initialText) }
    var showError by remember { mutableStateOf(false) }
    LcSheetFrame(
        open = open,
        onRequestClose = onRequestClose,
        onHidden = onHidden,
        cancelable = true,
    ) {
        if (!spec.title.isNullOrEmpty()) {
            LcText(
                text = spec.title,
                style = typography.display,
                color = colors.inkPrimary,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        LcInput(
            value = text,
            onValueChange = {
                text = it
                showError = false
            },
            placeholder = spec.hint,
            singleLine = true,
        )
        if (showError) {
            LcText(
                text = spec.errorMessage,
                style = typography.caption,
                color = colors.rose,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (spec.negative != null) {
                LcSecondaryButton(
                    text = spec.negative,
                    onClick = onRequestClose,
                    modifier = Modifier.weight(1f),
                    height = 48.dp,
                )
            }
            LcPrimaryButton(
                text = spec.positive,
                onClick = {
                    if (spec.validate(text)) {
                        spec.onConfirm(text)
                        onRequestClose()
                    } else {
                        showError = true
                    }
                },
                modifier = Modifier.weight(1f),
                height = 48.dp,
            )
        }
    }
}

@Composable
private fun ResultOverlay(
    spec: LcResultSpec,
    open: Boolean,
    onRequestClose: () -> Unit,
    onHidden: () -> Unit,
) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    LcSheetFrame(
        open = open,
        onRequestClose = onRequestClose,
        onHidden = onHidden,
        cancelable = true,
    ) {
        LcText(
            text = spec.title,
            style = typography.section,
            color = colors.inkPrimary,
        )
        LcText(
            text = spec.fileName,
            style = typography.body,
            color = colors.inkPrimary,
            modifier = Modifier.padding(top = 8.dp),
        )
        LcText(
            text = spec.filePath,
            style = typography.caption,
            color = colors.inkMuted,
            modifier = Modifier.padding(top = 4.dp),
        )
        spec.actions.chunked(2).forEachIndexed { rowIndex, rowActions ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = if (rowIndex == 0) 12.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowActions.forEach { (label, action) ->
                    LcSecondaryButton(
                        text = label,
                        onClick = action,
                        height = 44.dp,
                        contentColor = colors.blue,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowActions.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        LcPrimaryButton(
            text = spec.closeLabel,
            onClick = onRequestClose,
            height = 48.dp,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ToastOverlay(spec: LcToastSpec, onHidden: () -> Unit) {
    val colors = LcTheme.colors
    val typography = LcTheme.typography
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        shown = true
        delay(1900)
        shown = false
        delay(200)
        onHidden()
    }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 2 },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 108.dp),
        ) {
            Row(
                modifier = Modifier
                    .shadow(
                        elevation = 4.dp,
                        shape = LcTheme.shapes.pill,
                        clip = false,
                        ambientColor = colors.inkPrimary.copy(alpha = 0.2f),
                        spotColor = colors.inkPrimary.copy(alpha = 0.2f),
                    )
                    .clip(LcTheme.shapes.pill)
                    .background(colors.toastBg)
                    .border(1.dp, colors.cardBorder, LcTheme.shapes.pill)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (spec.iconRes != 0) {
                    LcIcon(
                        res = spec.iconRes,
                        tint = colors.toastText,
                        size = 18.dp,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
                LcText(
                    text = spec.message,
                    style = typography.body,
                    color = colors.toastText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
