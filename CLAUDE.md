# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

StreamClip（轻剪辑）— Android 视频处理工具，基于 FFmpeg 实现视频裁剪、音频提取、视频合并、视频压缩、自定义 FFmpeg 命令等功能。单模块 Kotlin 项目，**全量 Jetpack Compose UI**（对齐 BandPilot 的 theme / components / screens 架构 + 液态玻璃底部导航），版本 2.4.1（versionCode 19，已同步上游 v2.4.1 的非 UI 修复与功能）。

## Build & Run

```bash
# Standard Gradle build
./gradlew assembleRelease

# Debug build
./gradlew assembleDebug

# Full build with signing (arm64 only)
./build.sh

# Debug build via script
./build.sh debug
```

**Signing** is configured externally via `build.sh` (not in Gradle). Keystore: `D:\nili\my-git-projects\my-backup\backup-settings\my-android-release.keystore`, alias `pisces312`, password via `KEY_STORE_PASSWORD` env var. 本地发布构建读取 `local.properties` 的 `STREAMCLIP_STORE_PASSWORD` + `keystore/streamclip-release.keystore`。

**No test infrastructure exists** — no JUnit, no Espresso, no test directories.

## Architecture

**单 Activity + Compose 根布局**，无 Fragment、无 ViewPager、无 XML 布局（旧 View 体系已在 Compose 迁移中全部移除）。业务层（service / audio / videocompressor / util / model）保持原样。

### Key Layers

- **Activity**：`MainActivity`（`setContent { LcTheme { LcAppRoot(activity, uiState) } }`，只做权限检查 / 崩溃日志提示 / 主题切换防重入）、`SettingsActivity`、`LogActivity`、`BatchTaskActivity`、`TabOrderActivity`、`AudioEditorActivity`、`TrimActivity` / `CompressActivity` / `ExtractActivity` / `MetadataActivity`（外部「用 xx 打开」入口，均复用 `LcStandaloneScaffold`）
- **`ui/theme`**：`LcTheme.kt`（`LcColors` 映射 `@color/lc_*`、`LcTypography` 读 `@dimen/text_*`、`LcShapes` G2 连续圆角）；`LcSpring.kt`（弹簧预设）
- **`ui/glass`**：`LcGlassTabBar.kt`（底部液态玻璃导航，接入 BandPilot 拷入的 `com.kyant.backdrop` 原版 `LiquidBottomTabs`）
- **`ui/components`**：通用 Compose 组件（`LcButton` / `LcContainers` / `LcSwitch` / `LcSegmented` / `LcParamRow` / `LcCapsuleTabs` / `LcSheet` / `LcUiHost` / `FfmpegLogSheet` / `LcInput` / `LcSlider` / `LcTrimSeekBar`）
- **`ui/app`**：`LcAppRoot.kt`（根 Box：layerBackdrop 内容层 + 顶栏 + 顶部胶囊 tab + 底部玻璃导航 + 弹层宿主）、`LcTopBar.kt`、`LcScreenLayout.kt`（`LcPagePadding` 实测避让 / `LcScreenScroll`）、`LcStandaloneScaffold.kt`、`LcScreens.kt`（tabId → Screen 分发）
- **`ui/screens`**：按模块拆分（`video/` Trim/Merge/Compress/NativeCompress、`audio/` Extract/AudioCompress/AudioEditorEntry、`command/` CustomCommand、`metadata/` Metadata、`settings/` Settings/InfoDialogs、`log/` Log/BatchTask/TabOrder、`audioeditor/` AudioEditorScreen）
- **`ui/state`**：每页状态类（`CompressState` 等，含持久化 `scope`、SessionStore 草稿、业务逻辑）；`LcScreenStates` 在 `LcAppRoot` 中 `remember` 保活，切 tab 不丢素材与参数（等价旧 ViewPager offscreen 常驻）
- **`com/kyant/backdrop`**：BandPilot / AndroidLiquidGlass 原版源码（36 文件，勿改）
- **Service**：`FFmpegService`（singleton，核心 FFmpeg 封装）、`BatchTaskService`（前台服务）、`TaskQueueManager`（StateFlow 任务队列）
- **Model**：`TaskType`、`TaskStatus`、`TaskConfig`、`CompressConfig`、`BatchTaskItem`、`MediaInfo`、`ModuleGroup`（4 大类 / 组内 tab）
- **Utility**：`FileUtils`、`FileOpener`、`SettingsManager`、`SessionStore`、`LogCollector`、`CrashHandler`、`LocaleHelper`、`ThemeManager`（应用内主题状态 + 可打断圆形揭示控制器）、`StreamClipApp`（冷启动应用一次保存主题）

### FFmpeg Integration

FFmpeg via **ffmpeg-kit-next 9.0.2**（local AAR at `app/libs/ffmpeg-kit-next-9.0.2-arm64.aar` + smart-exception-java 0.2.1）。All operations use `FFmpegKit.executeAsync()` with Kotlin coroutines（`suspendCancellableCoroutine`）。Probe via `FFprobeKit.execute()`。日志弹层由根层 `LcFfmpegLogHost` 承载，切 tab 不中断。

Patterns:
- Trim: `-c copy` (lossless)
- Merge: concat demuxer
- Extract Audio: `-c:a copy` (lossless)
- Compress: 单任务与批量统一走 `FFmpegService.executeCompression()`（临时文件 + 原子替换；8-bit 4:2:0 硬编先 `yuv420p`，MediaCodec configure 失败自动重试 `nv12`；其余输入 `-pix_fmt +源格式` 防静默降级；按视频流序号 `-map` 并保留全部音轨），保留本地「硬编不可用自动降级软编」；rotation（`Mp4RotationUtils`）、色彩/相机元数据移植（`Mp4MetadataUtils`）
- Custom Command: user-provided arguments

### File Picking

Uses SAF via Compose `rememberLauncherForActivityResult(ActivityResultContracts.*)`（`OpenDocument` / `StartActivityForResult` / `GetContent` / `OpenDocumentTree`）。`FileUtils` 负责 URI → 路径（直读 / 缓存复制）。

### Localization

- 默认：简体中文；英文：`app/src/main/res/values-en/strings.xml`
- Compose 文案一律 `stringResource(R.string.*)` / `context.getString(...)`
- 语言切换：`LocaleHelper` + `AppCompatDelegate.setApplicationLocales()` / `createConfigurationContext()`，设置页切换后 `recreate()`

## Build Configuration

- AGP 9.5.1 + Kotlin Gradle Plugin 2.4.21 + Compose 编译器插件 2.4.21（`android.builtInKotlin=false` / `android.newDsl=false`）
- Compose BOM 对齐版本：`androidx.compose.*` 1.8.3、`material3` 1.3.2、`material-icons-extended` 1.7.8、`activity-compose` 1.13.0、`lifecycle-*-compose` 2.10.0、`coroutines-android` 1.10.2
- compileSdk 36, targetSdk 36, minSdk 26；Java/Kotlin target JVM 17
- `buildFeatures { compose = true; buildConfig = true }`（**viewBinding 已移除**，无 XML layout）
- Core library desugaring enabled
- arm64 only
- 签名：`keystore/streamclip-release.keystore`，密码来自 `local.properties` 的 `STREAMCLIP_STORE_PASSWORD`

### Gradle 构建守卫（preBuild 依赖）

- `checkI18n`：中英 `strings.xml` 键集合必须一致；`java/**/*.kt` 字符串字面量禁止中文（白名单 `LogCollector.kt`；注释已剥离）
- `checkTypography`：禁止布局数字字号 + Kotlin `textSize = 数字` / `setTextSize(...数字f)` + Compose `fontSize = N.sp` 字面量；必须走 `LcTheme.typography.*`
- `checkColors`：禁止 `Color(0x...)` 字面量（排除 `com/kyant/`）；必须走 `LcTheme.colors.*`

## Key Dependencies

| Dependency | Purpose |
|---|---|
| FFmpeg-kit-next 9.0.2 (local AAR) | FFmpeg execution |
| Jetpack Compose（ui/foundation/animation/material3） | 全部界面 |
| `com.kyant.backdrop`（BandPilot 源码拷入） | 底部液态玻璃导航 |
| Media3 ExoPlayer 1.6.1 | 视频预览（TrimScreen AndroidView PlayerView） |
| Legacy `audio/WaveformView.kt`（AndroidView 包装） | 音频编辑器波形与选区手势 |
| DocumentFile 1.0.1 / isoparser / smart-exception | 文件与封装依赖 |
| Material Design 3（View 仅用于 Theme.StreamClip 兜底） | — |

## Coding Conventions

- 服务/管理器用 Kotlin `object` 单例
- 协程处理异步（状态类持有 `SupervisorJob() + Dispatchers.Main.immediate` 的 `scope`，根销毁时统一 cancel）
- 无 MVVM 框架：`@Stable` 状态类 + `mutableStateOf` / `mutableStateListOf`，由 `LcScreenStates` 保活
- 单 Activity 内的页面切换：`LcGroupContent` 按 `tabId` 分发；滚动页统一 `LcScreenScroll` + `LocalLcPagePadding`
- 图标：优先复用 `res/drawable/ic_*`（`LcIcon` / `painterResource`），顶栏操作可用 Material Icons（`LcVectorIconButton`）
- 所有可复用 UI/交互先查 `ui/components` 是否已有，禁止重复造轮子

## Known Issues

### 色彩元数据（已按上游 v2.3.0 调整）

**现象**：部分视频的 MOV 容器 nclx box 与 HEVC bitstream VUI 中的色彩信息不一致（如 nclx=BT.601 但 VUI=BT.709）。

**当前做法**（上游 v2.3.0 起）：
- `FFmpegService.probeMediaInfo()` 读 ffprobe 的 `color_primaries` / `color_transfer` / **`color_space`**（旧代码写成 `colorspace` 已修正）。
- 压缩命令**不再**写 `-color_primaries` / `-color_trc` / `-colorspace` / `-color_range tv`。
- 容器 `colr` 标签改由压缩完成后 `Mp4MetadataUtils.copyColorTag()` 把源文件原样移植进输出，厂商 `moov/meta`（mdta 相机/镜头键）由 `copyCameraMetadata()` 移植。

**相关文件**：
- `service/FFmpegService.kt` — `probeMediaInfo()`（含内嵌封面 `attached_pic` 识别）
- `model/CompressConfig.kt` — `toFFmpegCommand()`（已移除色彩参数）
- `util/Mp4MetadataUtils.kt` — `copyColorTag()` / `copyCameraMetadata()` / `readMdtaTags()`

### UI 迁移说明

- 设计细则见 [UI_DESIGN_SPEC.md](UI_DESIGN_SPEC.md)，迁移方案见 [COMPOSE_MIGRATION_PLAN.md](COMPOSE_MIGRATION_PLAN.md)，同步上游见 [UPSTREAM_SYNC_GUIDE.md](UPSTREAM_SYNC_GUIDE.md)。
- 遗留 `ui/squircle/SquircleExt.kt` 中 View 扩展仅作 `SquirclePath` / `LcTokens` 载体保留（Compose `LcSquircleShape` 复用同一算法）。
