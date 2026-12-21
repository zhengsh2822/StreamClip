package com.pisces312.streamclip.ui.theme

import android.content.res.Configuration
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.core.content.ContextCompat
import com.pisces312.streamclip.R
import com.pisces312.streamclip.ui.squircle.LcTokens
import com.pisces312.streamclip.ui.squircle.SquirclePath
import com.pisces312.streamclip.util.ThemeManager

/**
 * Compose 侧设计系统（对齐 BandPilot 的 FlTheme 架构）。
 *
 * ## 唯一来源
 * - 颜色：全部读 `res/values/colors.xml` + `values-night/colors.xml` 的 `lc_*` Token，
 *   深浅色由系统资源自动切换；
 * - 字号：全部读 `res/values/dimens.xml` 的 `text_*` Token（24/20/18/16/12），
 *   不在 Compose 代码里写 `.sp` 数字字面量（构建守卫 checkTypography 拦截）；
 * - 字体：全项目唯一字重 `MiSans Demibold`，所有层级靠字号 + 颜色区分；
 * - 圆角：G2 连续曲率（复用 `SquirclePath`，与 View 版同一套算法）。
 */
@Immutable
data class LcColors(
    val dark: Boolean,
    // 画布与容器
    val canvas: Color,
    val canvasFade: Color,
    val canvasFadeMid: Color,
    val card: Color,
    val cardBorder: Color,
    val sheet: Color,
    val sheetBorder: Color,
    val navBg: Color,
    val navThumb: Color,
    val toastBg: Color,
    val toastText: Color,
    val navShadowSpot: Color,
    val navShadowAmbient: Color,
    val navStroke: Color,
    val inset: Color,
    val insetSoft: Color,
    val segmentTrack: Color,
    val segmentThumb: Color,
    // 文字
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val inkOnAccent: Color,
    // 主色
    val blue: Color,
    val bluePressed: Color,
    val sky: Color,
    val blueSoft: Color,
    val skySoft: Color,
    // 语义状态色
    val mint: Color,
    val mintSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val rose: Color,
    val roseSoft: Color,
    // 描边 / 分割 / 阴影 / 水波纹
    val border: Color,
    val borderStrong: Color,
    val divider: Color,
    val switchOff: Color,
    val ripple: Color,
    // 毛玻璃 / 遮罩
    val glass: Color,
    val glassBorder: Color,
    val scrim: Color,
    // 波形编辑器
    val waveformGrid: Color,
    val waveformSelected: Color,
    val waveformUnselected: Color,
    val waveformUnselectedBg: Color,
    val waveformBorder: Color,
    val waveformPlayback: Color,
    val waveformTimecode: Color,
    val waveformTimecodeShadow: Color,
    val waveformScrollbarTrack: Color,
    val waveformScrollbarThumb: Color,
    val waveformHighlight: Color,
    val waveformHighlightBorder: Color,
    // 基础色
    val white: Color,
    val black: Color,
    val transparent: Color,
)

/** 单一字重：MiSans Demibold（与 XML 全局字体一致）。 */
val LcFontFamily: FontFamily = FontFamily(
    Font(R.font.misans_demibold, FontWeight.Normal)
)

/**
 * 四档字号（实为 5 个 Token，与 `dimens.xml` 一一对应）。
 *
 * 所有 TextStyle 的 fontWeight 都是 Normal —— 字体文件本身就是 Demibold，
 * 再声明 Bold 会触发合成加粗，字重会跑偏。
 */
@Immutable
data class LcTypography(
    /** L1 页面大标题 24 */
    val title: TextStyle,
    /** L2 数值强调 / 弹窗标题 20（等宽数字） */
    val display: TextStyle,
    /** L3 卡片标题 / 主次按钮 18 */
    val section: TextStyle,
    /** L4 正文 / 参数行 / 顶部 tab 16 */
    val body: TextStyle,
    /** L5 辅助说明 / 值胶囊 / 徽章 12 */
    val caption: TextStyle,
    /** 分组小标题 12 + 字距 */
    val groupLabel: TextStyle,
)

/** G2 连续圆角 Shape（复用 View 版 SquirclePath 算法）。 */
class LcSquircleShape(private val radius: Dp) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        if (size.width <= 0f || size.height <= 0f) return Outline.Generic(Path())
        val r = with(density) { radius.toPx() }.coerceAtLeast(0f)
        val path = android.graphics.Path()
        SquirclePath.build(path, 0f, 0f, size.width, size.height, r)
        return Outline.Generic(path.asComposePath())
    }

    override fun equals(other: Any?): Boolean = other is LcSquircleShape && other.radius == radius
    override fun hashCode(): Int = radius.hashCode()
}

/** 缓存一个 G2 圆角 Shape。 */
@Composable
fun lcShape(radius: Dp): Shape = remember(radius) { LcSquircleShape(radius) }

/** G2 圆角体系（对应 LcTokens）。 */
@Immutable
data class LcShapes(
    val card: Shape,
    val button: Shape,
    val inset: Shape,
    val sheet: Shape,
    val pill: Shape,
)

private val LocalLcColors = staticCompositionLocalOf<LcColors> {
    error("LcColors not provided; wrap content with LcTheme { }")
}
private val LocalLcTypography = staticCompositionLocalOf<LcTypography> {
    error("LcTypography not provided; wrap content with LcTheme { }")
}
private val LocalLcShapes = staticCompositionLocalOf<LcShapes> {
    error("LcShapes not provided; wrap content with LcTheme { }")
}

/** 设计系统取值入口（对应 BandPilot `Theme.of(ctx)`，Compose 里走 CompositionLocal）。 */
object LcTheme {
    val colors: LcColors
        @Composable @ReadOnlyComposable get() = LocalLcColors.current
    val typography: LcTypography
        @Composable @ReadOnlyComposable get() = LocalLcTypography.current
    val shapes: LcShapes
        @Composable @ReadOnlyComposable get() = LocalLcShapes.current
}

@Composable
private fun rememberLcColors(): LcColors {
    val context = LocalContext.current
    // 主题切换为应用内状态驱动（不重建 Activity）：读取 ThemeManager.darkState 触发重组换色
    val dark = ThemeManager.darkState.value
    val baseConfig = context.resources.configuration
    val paletteContext = remember(dark, baseConfig) {
        val config = Configuration(baseConfig)
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
        context.createConfigurationContext(config)
    }
    return remember(dark, paletteContext) {
        fun color(resId: Int): Color = Color(ContextCompat.getColor(paletteContext, resId))
        LcColors(
        dark = dark,
        canvas = color(R.color.lc_canvas),
        canvasFade = color(R.color.lc_canvas_fade),
        canvasFadeMid = color(R.color.lc_canvas_fade_mid),
        card = color(R.color.lc_card),
        cardBorder = color(R.color.lc_card_border),
        sheet = color(R.color.lc_sheet),
        sheetBorder = color(R.color.lc_sheet_border),
        navBg = color(R.color.lc_nav_bg),
        navThumb = color(R.color.lc_nav_thumb),
        toastBg = color(R.color.lc_toast_bg),
        toastText = color(R.color.lc_toast_text),
        navShadowSpot = color(R.color.lc_nav_shadow_spot),
        navShadowAmbient = color(R.color.lc_nav_shadow_ambient),
        navStroke = color(R.color.lc_nav_stroke),
        inset = color(R.color.lc_inset),
        insetSoft = color(R.color.lc_inset_soft),
        segmentTrack = color(R.color.lc_segment_track),
        segmentThumb = color(R.color.lc_segment_thumb),
        inkPrimary = color(R.color.lc_ink_primary),
        inkSecondary = color(R.color.lc_ink_secondary),
        inkMuted = color(R.color.lc_ink_muted),
        inkOnAccent = color(R.color.lc_ink_on_accent),
        blue = color(R.color.lc_blue),
        bluePressed = color(R.color.lc_blue_pressed),
        sky = color(R.color.lc_sky),
        blueSoft = color(R.color.lc_blue_soft),
        skySoft = color(R.color.lc_sky_soft),
        mint = color(R.color.lc_mint),
        mintSoft = color(R.color.lc_mint_soft),
        amber = color(R.color.lc_amber),
        amberSoft = color(R.color.lc_amber_soft),
        rose = color(R.color.lc_rose),
        roseSoft = color(R.color.lc_rose_soft),
        border = color(R.color.lc_border),
        borderStrong = color(R.color.lc_border_strong),
        divider = color(R.color.lc_divider),
        switchOff = color(R.color.lc_switch_off),
        ripple = color(R.color.lc_ripple),
        glass = color(R.color.lc_glass),
        glassBorder = color(R.color.lc_glass_border),
        scrim = color(R.color.lc_scrim),
        waveformGrid = color(R.color.waveform_grid),
        waveformSelected = color(R.color.waveform_selected),
        waveformUnselected = color(R.color.waveform_unselected),
        waveformUnselectedBg = color(R.color.waveform_unselected_bkgnd),
        waveformBorder = color(R.color.waveform_border),
        waveformPlayback = color(R.color.waveform_playback),
        waveformTimecode = color(R.color.waveform_timecode),
        waveformTimecodeShadow = color(R.color.waveform_timecode_shadow),
        waveformScrollbarTrack = color(R.color.waveform_scrollbar_track),
        waveformScrollbarThumb = color(R.color.waveform_scrollbar_thumb),
        waveformHighlight = color(R.color.waveform_highlight),
        waveformHighlightBorder = color(R.color.waveform_highlight_border),
        white = color(R.color.white),
        black = color(R.color.black),
        transparent = color(R.color.transparent),
        )
    }
}

@Composable
private fun rememberLcTypography(): LcTypography {
    val density = LocalDensity.current
    val resources = LocalContext.current.resources
    fun token(resId: Int): TextUnit {
        val px = resources.getDimension(resId)
        return TextUnit(px / (density.density * density.fontScale), TextUnitType.Sp)
    }
    val base = TextStyle(fontFamily = LcFontFamily, fontWeight = FontWeight.Normal)
    return LcTypography(
        title = base.copy(fontSize = token(R.dimen.text_title)),
        display = base.copy(
            fontSize = token(R.dimen.text_display),
            fontFeatureSettings = "tnum",
        ),
        section = base.copy(fontSize = token(R.dimen.text_section)),
        body = base.copy(fontSize = token(R.dimen.text_body)),
        caption = base.copy(fontSize = token(R.dimen.text_caption)),
        groupLabel = base.copy(
            fontSize = token(R.dimen.text_caption),
            letterSpacing = 0.04f.em,
        ),
    )
}

@Composable
private fun rememberLcShapes(): LcShapes = remember {
    LcShapes(
        card = LcSquircleShape(LcTokens.RADIUS_CARD.dp),
        button = LcSquircleShape(LcTokens.RADIUS_BUTTON.dp),
        inset = LcSquircleShape(LcTokens.RADIUS_INSET.dp),
        sheet = LcSquircleShape(LcTokens.RADIUS_SHEET.dp),
        pill = RoundedCornerShape(percent = 50),
    )
}

/** 主题入口：颜色 / 字体 / 形状 / Material3 兜底色板。 */
@Composable
fun LcTheme(content: @Composable () -> Unit) {
    val colors = rememberLcColors()
    val typography = rememberLcTypography()
    val shapes = rememberLcShapes()

    val colorScheme = remember(colors) {
        if (colors.dark) {
            darkColorScheme(
                primary = colors.blue,
                onPrimary = colors.inkOnAccent,
                primaryContainer = colors.blueSoft,
                onPrimaryContainer = colors.blue,
                secondary = colors.sky,
                onSecondary = colors.inkOnAccent,
                background = colors.canvas,
                onBackground = colors.inkPrimary,
                surface = colors.card,
                onSurface = colors.inkPrimary,
                surfaceVariant = colors.inset,
                onSurfaceVariant = colors.inkSecondary,
                outline = colors.borderStrong,
                outlineVariant = colors.divider,
                error = colors.rose,
                onError = colors.inkOnAccent,
            )
        } else {
            lightColorScheme(
                primary = colors.blue,
                onPrimary = colors.inkOnAccent,
                primaryContainer = colors.blueSoft,
                onPrimaryContainer = colors.blue,
                secondary = colors.sky,
                onSecondary = colors.inkOnAccent,
                background = colors.canvas,
                onBackground = colors.inkPrimary,
                surface = colors.card,
                onSurface = colors.inkPrimary,
                surfaceVariant = colors.inset,
                onSurfaceVariant = colors.inkSecondary,
                outline = colors.borderStrong,
                outlineVariant = colors.divider,
                error = colors.rose,
                onError = colors.inkOnAccent,
            )
        }
    }

    val materialTypography = remember(typography) {
        Typography(
            titleLarge = typography.title,
            titleMedium = typography.section,
            titleSmall = typography.body,
            bodyLarge = typography.body,
            bodyMedium = typography.body,
            bodySmall = typography.caption,
            labelLarge = typography.body,
            labelMedium = typography.caption,
            labelSmall = typography.caption,
        )
    }

    CompositionLocalProvider(
        LocalLcColors provides colors,
        LocalLcTypography provides typography,
        LocalLcShapes provides shapes,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = materialTypography,
        ) {
            content()
        }
    }
}
