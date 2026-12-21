# StreamClip 全量 Compose 化迁移方案（对齐 BandPilot UI 架构）

> 状态：**已实施完成（Phase 0–6 全部完成；旧 View UI 已清理，全量 Jetpack Compose）**
> 参考基线：`F:\mimo\BandPilot`（<https://github.com/zhengsh2822/BandPilot>）
> 构建范本：`F:\mimo\qinglong_app_Android`（同一套 AGP/Kotlin/Compose 版本组合，本机已验证可构建）

---

## 1. 目标与边界

### 1.1 目标

把 StreamClip 的界面层（View / Fragment / XML / 自绘 View 组件）**整体迁移为 Jetpack Compose**，架构对齐 BandPilot：

- **单 Activity + Compose 根布局**：`MainActivity.setContent { LcAppRoot() }`
- **FlClash Surface 分层 + 液态玻璃底部导航**：引入 BandPilot 内置的 Kyant0 `AndroidLiquidGlass` 源码（`com.kyant.backdrop`，36 个文件，无第三方依赖），底部导航使用原版 `LiquidBottomTabs / LiquidBottomTab`（与 BandPilot `LiquidGlassTabBar` 同一实现：实时采样页面、折射透镜、色散、高光、拖动跟手、果冻拉伸、弹簧吸附；API<31 或采样不可用时回退静态半透明玻璃）
- **UI 组织方式对齐 BandPilot**：`ui/theme`（调色盘/字体/形状）、`ui/components`（通用 Compose 组件）、`ui/screens`（按页面拆分）、根界面负责顶栏 + 导航 + 页面切换
- **保留现有信息架构**：L1 底部导航 4 大类（视频 / 音频 / 命令 / 元数据）+ L2 组内顶部胶囊 tab + L3 内容区；设置仍由右上角齿轮进入独立页面；单模块组隐藏顶部 tab

### 1.2 保留不变（红线）

| 项 | 说明 |
|---|---|
| 业务逻辑层 | `FFmpegService` / `TaskQueueManager` / `BatchTaskService` / `MetadataService` / `UpdateChecker`、`audio/*` 编解码与波形、`videocompress/*` 原生压缩、`Mp4MetadataUtils` / `Mp4RotationUtils`、`FileUtils` / `FileOpener`、`SessionStore`、`SettingsManager`、`LocaleHelper`、`LogCollector`、`CrashHandler` 等**全部保留**，只做调用方式适配 |
| 配色规范 | `res/values/colors.xml` + `res/values-night/colors.xml` 的 57 个 `lc_*` Token 仍是**唯一色源**（晨雾浅底 / 深色 + `lc_blue` 主色），不改成 BandPilot 的绿色 |
| 字体与字号 | 单一字重 `MiSans Demibold`（`res/font/misans_demibold.ttf`）；四档字号 Token 仍是唯一来源：`text_title 24` / `text_display 20` / `text_section 18` / `text_body 16` / `text_caption 12`（`res/values/dimens.xml`） |
| 圆角 | G2 连续曲率（`SquirclePath` / `LcTokens.RADIUS_*`）：卡片 20 / 按钮 16 / 凹陷 12 / 弹层 24 / 胶囊 999 |
| 交互物理感 | 弹簧规格（SNAPPY / BOUNCY / PRESS）、按压回弹、弹层下拉跟手与归位、开关水平拖拽、弹窗点遮罩关闭、点击面板不穿透 |
| 主题切换 | `ThemeManager` 三态 + `AppCompatDelegate.setDefaultNightMode` 重建 + `BaseActivity` 圆形揭示（420ms，`fast_out_slow_in`，单向，600ms 兜底）保留 |
| i18n | `strings.xml` 共 480 个键、中英键集合一致；Compose 文案一律 `stringResource(R.string.*)`，`checkI18n` 继续拦截硬编码中文 |
| 沉浸式 | Edge-to-Edge、小白条透明、`isNavigationBarContrastEnforced=false`、刘海 shortEdges、图标明暗跟随主题、主界面内容必须延伸到底部（内容容器不做底部 padding 压缩视口） |
| 发布配置 | 包名 `com.zhengsh2822.streamclip`、namespace、签名、flavors（full/github/store）、arm64、R8 混淆全部不动；**不改 versionCode / versionName**（仍 16 / 2.3.1） |
| 页面行为 | 操作记忆（`SessionStore` 模块/子页恢复）、切 tab 已选素材与参数不丢失、任务队列与后台服务、外部「用 xx 打开」入口 |

### 1.3 被替换的历史约束（需同步更新记忆）

- 旧硬约束「主界面悬浮导航必须纯色不透明背景」→ **由液态玻璃底部导航替代**（新需求优先）。
- 旧硬约束「主界面顶部 tab 必须归属 MainActivity 悬浮顶栏层」→ 在 Compose 中仍然成立（顶栏就是根界面的一层），实现形态从 View 变为 Composable，语义保留。
- 旧 UI 规范中的 View 专属条款（`Lc*` 自定义属性、`clipToOutline`、`ViewPager2 currentItem` 等）→ 在本次迁移完成后改写为 Compose 版本规范。

---

## 2. 技术选型与构建配置变更

### 2.1 版本组合（与 BandPilot / qinglong_app_Android 完全一致，本机已缓存可离线构建）

| 项 | 当前 StreamClip | 迁移后 |
|---|---|---|
| Gradle | 9.9.1 | 9.9.1（不变） |
| AGP | 9.5.1 | 9.5.1（不变） |
| Kotlin | AGP 9 内置 Kotlin | `org.jetbrains.kotlin.android` **2.4.21**（KGP） |
| Compose 编译器 | 无 | `org.jetbrains.kotlin.plugin.compose` **2.4.21** |
| Compose | 无 | `androidx.compose.*` **1.8.3**（ui / ui-graphics / ui-tooling-preview / foundation / animation） |
| Material3 | 无（仅 Material View 1.13.0） | `androidx.compose.material3:material3` **1.3.2** + `material-icons-extended` **1.7.8** |
| Activity Compose | 无 | `androidx.activity:activity-compose` **1.13.0** |
| Lifecycle Compose | 无 | `lifecycle-runtime-compose` / `lifecycle-viewmodel-compose` **2.10.0**（对齐现有 lifecycle 2.10.0） |
| Coroutines | 传递依赖 | 显式 `kotlinx-coroutines-android` **1.10.2** |
| 液态玻璃 | 无 | BandPilot `com/kyant/backdrop` 源码 36 文件直接拷入 `app/src/main/java/com/kyant/backdrop/`（无外部依赖，不引第三方 Maven） |
| 保留 | media3 1.6.1、ffmpeg-kit AAR、smart-exception、desugar、documentfile、isoparser 等 | 全部保留 |

### 2.2 构建文件改动清单

1. `gradle.properties` 新增（KGP 2.4.x 与 AGP 9 兼容必需）：
   ```properties
   android.builtInKotlin=false
   android.newDsl=false
   ```
2. `build.gradle.kts`（根）：声明 `org.jetbrains.kotlin.android` 2.4.21 与 `org.jetbrains.kotlin.plugin.compose` 2.4.21（`apply false`）。
3. `app/build.gradle.kts`：
   - `plugins` 加 `id("org.jetbrains.kotlin.android")`、`id("org.jetbrains.kotlin.plugin.compose")`
   - `buildFeatures` 加 `compose = true`（过渡期保留 `viewBinding = true`，Phase 5 清理后移除）
   - `kotlin { compilerOptions { jvmTarget = JVM_17 } }` 从 `android {}` 内移到顶层（KGP 写法，BandPilot 同款）
   - `dependencies` 增加 2.1 表内依赖
4. `proguard-rules.pro`：Compose 自带 consumer rules，不整包 keep（沿用现有教训）；仅确认 keep 业务模型。
5. 守卫任务扩展：
   - `checkI18n`：规则不变（已扫描 `java/**/*.kt` 全部字符串字面量，Compose 文件天然覆盖）
   - `checkTypography`：新增 Compose 拦截——禁止 `fontSize = 12.sp` 等数字字号字面量、禁止 `TextStyle(... fontSize = ...)` 直接写数字；必须用 `LcTheme.typography.*`（其内部 `dimensionResource(R.dimen.text_*)`）
   - 新增 `checkColors`（可选，Phase 1 落地）：禁止 Compose 中 `Color(0x...)` 字面量，必须走 `LcTheme.colors.*`（与现有「颜色一律走 `lc_*`」一致）

---

## 3. 目标架构

### 3.1 目录结构

```text
app/src/main/java/
├── com/kyant/backdrop/                 # 原样拷贝 BandPilot（36 文件，液态玻璃底座）
└── com/pisces312/streamclip/
    ├── MainActivity.kt                 # 仅：权限检查、崩溃日志提示、setContent { LcAppRoot() }
    ├── BaseActivity.kt                 # 保留：主题应用、edge-to-edge、主题圆形揭示
    ├── ui/
    │   ├── theme/
    │   │   └── LcTheme.kt              # LcColors(@color/lc_* 57 Token) / LcTypography(MiSans 四档) / LcShapes(G2)
    │   ├── glass/
    │   │   ├── LcGlassTabBar.kt        # 对齐 BandPilot LiquidGlassTabBar（原版 LiquidBottomTabs + 放大镜选中态）
    │   │   └── LcBackdropHost.kt       # layerBackdrop 注册（页面层采样）
    │   ├── components/                 # Lc* Compose 组件（一一对应现有 View 组件）
    │   │   ├── LcButton.kt             # LcPrimaryButton / LcSecondaryButton / LcGhostButton（按压弹簧）
    │   │   ├── LcChip.kt / LcBadge.kt / LcCard.kt / LcInset.kt / LcDivider.kt
    │   │   ├── LcSwitch.kt / LcSwitchRow.kt / LcSegmented.kt
    │   │   ├── LcParamRow.kt / LcParamPicker.kt / LcOptionGrid.kt
    │   │   ├── LcCapsuleTabs.kt        # 顶部组内胶囊 tab（拖拽跟手 + 磁性吸附 + 弹簧归位）
    │   │   ├── LcAlert.kt              # Compose 弹窗（文本/自定义/单选，挂根层覆盖遮罩）
    │   │   ├── LcToast.kt              # 全局 Overlay Host（协程 show）
    │   │   ├── LcSheet.kt              # SpringSheet 的 Compose 版（遮罩/下拉跟手/弹簧/输入避让 IME）
    │   │   ├── FfmpegLogSheet.kt       # 日志弹层（进度/标题/复制/结束态）
    │   │   ├── LcTrimSeekBar.kt        # 现有 TrimSeekBar 改 Compose Canvas
    │   │   └── LcIcons.kt              # 复用 res/drawable 矢量图（painterResource），新增图标再补充
    │   ├── app/
    │   │   ├── LcAppRoot.kt            # 根：背景 + layerBackdrop 内容层 + 悬浮顶栏(上实下虚) + 顶部胶囊 tab + 底部玻璃导航 + 页面容器 + 弹窗/Toast Host
    │   │   └── LcTopBar.kt             # 状态栏纯色层 + 渐变区 + 标题/徽章/主题/设置按钮
    │   ├── screens/
    │   │   ├── video/                  # TrimScreen / MergeScreen / CompressScreen / NativeCompressScreen
    │   │   ├── audio/                  # ExtractScreen / AudioCompressScreen / AudioEditorEntryScreen
    │   │   ├── command/                # CustomCommandScreen
    │   │   ├── metadata/               # MetadataScreen
    │   │   ├── settings/               # SettingsScreen
    │   │   ├── log/                    # LogScreen / BatchTaskScreen / TabOrderScreen
    │   │   └── audioeditor/            # AudioEditorScreen（波形 AndroidView 包装 WaveformView）
    │   └── state/                      # 每屏 UiState 持有者（activity 作用域，切 tab 不丢状态）
    ├── audio/ videocompress/ service/ model/ util/   # 原样保留
    └── (删除) fragment/*、adapter/*、ui/widget 旧 View 组件、ui/spring View 引擎、ui/squircle View 扩展、ui/LcAlert.kt(旧) 等
```

### 3.2 BandPilot 架构 → StreamClip 对应关系

| BandPilot | StreamClip 迁移后 |
|---|---|
| `MainActivity : AppCompatActivity` + `setContent { BandPilotRoot(activity) }`，Activity 持有 `mutableStateOf` 状态 + 业务对象 | `MainActivity : BaseActivity` + `setContent { LcAppRoot() }`；每屏状态放 `ui/state/*ScreenState`（activity 作用域），业务单例不变 |
| `FlTheme.kt`：`Palette → FlColors`，`Theme.of(ctx)` | `LcTheme.kt`：`@color/lc_* → LcColors`（`colorResource` 读取，CompositionLocal 下发），浅/深色随资源自动切换 |
| `FlComponents.kt`：`FlCard/FlChip/FlButton/FlRoundIconButton/FlSegmentedControl/FlProgressBar/FlScoreRing/SquircleShape` | `ui/components/Lc*.kt`：按现有 `Lc*` 组件语义 1:1 重做（`LcCard/LcChip/LcButton/LcSwitch/LcParamRow/...`），G2 形状用移植的 `SquirclePath` → Compose `Shape` |
| `FlScreens.kt`：`BandPilotRoot` + 4 页 + 顶栏 + 弹窗 | `ui/app/LcAppRoot.kt` + `ui/screens/**`（10 模块 + 独立页）；顶栏沿用现有「状态栏纯色 + 标题行/tab 渐变」上实下虚方案 |
| `LiquidGlassTabBar.kt` + `com.kyant.backdrop` | 原样拷贝 + 主题色改接 `LcColors` + 图标用现有 `ic_video/ic_audio/ic_terminal/ic_info`（转 ImageVector 或 painterResource） |
| 页面切换 `AnimatedContent`（滑动 + 缓动） | 底部 4 大类切换用横向滑动 `AnimatedContent`；组内顶部 tab 切换保持现有弹簧/胶囊动效，状态由 `ScreenState` 保留（替代 `offscreenPageLimit` 常驻） |
| 根 `Box { layerBackdrop 内容层; 顶栏; LiquidGlassTabBar; Dialog }` | 同结构；主界面硬约束保留：内容延伸到屏幕底部、滚动容器仅用内容 padding 避让（不裁视口） |

### 3.3 状态与业务桥接

- **不用 MVVM 框架**：延续项目约定，`ScreenState` 为普通 Kotlin 类（持有 `mutableStateOf` 字段 + 协程调用 `FFmpegService` / `TaskQueueManager`），由 `MainActivity` 以 `remember { ... }`/`ViewModelStore` 方式保活（切 tab 不重建，行为等价于原 `offscreenPageLimit = groups.size - 1`；配置变更/主题重建后行为与现 Fragment 恢复一致：素材与参数不要求跨重建保留的仍按现状）。
- 任务队列/批量任务：`TaskQueueManager` 的 `StateFlow` 在 Compose 里用 `collectAsStateWithLifecycle()` 订阅。
- 文件选择：`rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument / OpenMultipleDocuments / ...)`，`FileUtils` 逻辑不变。
- 弹窗/Toast：根层提供 `LocalLcAlert / LocalLcToast / LocalLcSheet`（`LcUiHost`），各 Screen 通过 host 触发，保留「同一 Activity 仅一个 LcParamPicker 实例」的互斥约束。
- 独立 Activity 入口保持：`SettingsActivity / LogActivity / BatchTaskActivity / TabOrderActivity / AudioEditorActivity / TrimActivity / CompressActivity / ExtractActivity / MetadataActivity` 类名与 Manifest 不变，内部改为 `setContent { XxxScreen(...) }`。

---

## 4. 设计系统保留映射

| 现有规范 | View 实现 | Compose 迁移后 |
|---|---|---|
| 颜色 Token 57 个 `lc_*` | `@color/lc_*` + `values-night` | `LcColors` data class：每个字段 `colorResource(R.color.lc_*)`，`LocalLcColors` 注入；**不新增色值**，深浅色仍由 `values-night` 切换 |
| 字体单一字重 | `font_misans.xml` + `Text.Lc.*` 样式 | `LcTypography`：`FontFamily(Font(R.font.misans_demibold, FontWeight.Normal))`，全局唯一字重；`LcText` 基础组件统一套用 |
| 四档字号（实际 5 个 Token：24/20/18/16/12） | `dimens.xml text_*` | `LcTypography` 的 `title/display/section/body/caption` 用 `dimensionResource(R.dimen.text_*)` 读取；`checkTypography` 拦截 `.sp` 字面量 |
| G2 圆角 | `applySquircle` + `SquirclePath`（iOS 连续圆角 1.528665R） | `LcShapes`：把 `SquirclePath` 核心算法移植到 Compose `Shape`（`Outline.Generic`），保持 `N`/`L_RATIO` 参数与胶囊退化；`LcCard/LcButton/LcSheet` 等统一使用 |
| 阴影参数 | `LcTokens.SHADOW_*` + outlineSpot/Ambient | `LcTokens` 常量保留；Compose `Modifier.lcShadow(...)` 用 `graphicsLayer { shadowElevation; spotShadowColor; ambientShadowColor }` 或自绘等效，参数同源 |
| 弹簧规格 | `SpringSpec`（SNAPPY/BOUNCY/PRESS）+ 自研 `SpringValue/FrameTicker` | 常量参数就近映射到 `androidx.compose.animation.core.spring(dampingRatio, stiffness)` / `Animatable`；交互契约（按压 0.965、归位、跟手）逐项对齐 |
| 弹窗体系 | `LcAlert / SpringSheet / LcToast / FfmpegLogSheet` | Compose `Dialog`/根层 Overlay 重做（同一视觉与交互：遮罩点关闭、面板不穿透、下拉跟手、长文限高 45~55%、输入避让 IME、单实例） |
| 顶部胶囊 tab / 底部导航 | `LcCapsuleNav` | 顶部：Compose `LcCapsuleTabs`（保留拖拽、磁性吸附 <0.18 格、大胶囊跟随 6dp、弹簧回中）；底部：**Kyant 原版 `LiquidBottomTabs`**（禁止自研替代，透镜折射自身图标层 + 页面采样，严格对齐 BandPilot） |
| 沉浸/避让 | `BaseActivity` + `FloatingNavInset` / `FloatingHeaderInset` 动态测量 | Compose `WindowInsets` + 布局结构：主界面内容层铺满全屏（含导航栏后方）、顶栏 `statusBars` 实底 + 渐变、滚动内容 `contentPadding` 按顶栏/导航实际高度动态计算（等价现有动态避让，不写死 dp）；独立页面保留 `systemBars` 避让 |
| 主题切换揭示 | `BaseActivity` `createCircularReveal(decor, ...)` | 保留（对 `ComposeView` 所在 decorView 同样生效）；Compose 背景色取自 `lc_canvas`，避免首帧闪白 |
| 图标 | 40 个 vector drawable | 保留复用（`painterResource`），玻璃导航与顶栏图标同源；不引入新的图标库依赖（仅 material-icons-extended 若确实需要再按需用） |

---

## 5. 页面迁移范围与复杂度

| # | 页面 / 入口 | 现有实现 | 规模 | 迁移要点 |
|---|---|---|---|---|
| 1 | 主界面壳 | `MainActivity` 374 + `activity_main.xml` + `GroupPagerFragment` + `LcCapsuleNav` | 高 | 悬浮顶栏上实下虚、顶部胶囊 tab、底部液态玻璃导航、4 页切换、操作记忆、权限/崩溃提示、主题按钮与揭示、层级遮罩/弹层 Host |
| 2 | 命令 | `CustomCommandFragment` 278 + 布局 3.4KB | 低 | FFmpeg/FFprobe 类型联动、命令输入、示例、日志弹层标题区分 |
| 3 | 元数据 | `MetadataFragment` 351 + 布局 13.4KB | 中 | 视频信息/封面/元数据字段编辑、复制、文件操作入口 |
| 4 | 音频提取 | `ExtractFragment` 313 + 布局 8KB | 中 | 文件选择、格式/码率参数、任务执行、结果操作 |
| 5 | 音频压缩 | `AudioCompressFragment` 416 + 布局 9KB | 中 | 参数联动、进度、降级提示 |
| 6 | 音频编辑入口 | `AudioEditorFragment` 140 + 布局 4.5KB | 低 | 选文件 → 跳 `AudioEditorActivity` |
| 7 | 无损截取 | `TrimSimpleFragment` 476 + 布局 12.9KB | 中高 | **ExoPlayer/PlayerView 用 `AndroidView` 包装**；`TrimSeekBar` 改 Compose Canvas；预览/进度/精确参数/导出 |
| 8 | 视频合并 | `MergeFragment` 295 + 布局 5.5KB | 中 | 多选列表、**拖拽排序**用 Compose 手势实现、concat 任务 |
| 9 | 视频压缩 | `CompressFragment` 1002 + 布局 31.6KB | 高 | 全项目最重页面：编码器选择（硬/软）、码率/CRF、缩放/分辨率、音频选项联动面板展开（原 `SpringSwitcher/SpringCollapse`）、硬编失败降级重试提示、进度与日志弹层 |
| 10 | 原生压缩（Debug） | `NativeCompressFragment` 374 + 布局 11.8KB | 高 | MediaCodec 原生压缩流程、进度、输出 |
| 11 | 设置 | `SettingsTabFragment` 278 + 布局 10.2KB | 中 | 主题三态、语言、默认输出、更新检查、关于/捐赠/引导等 |
| 12 | 日志 | `LogActivity` 131 + 布局 2.1KB | 低 | 日志列表、复制、清空 |
| 13 | 批量任务 | `BatchTaskActivity` 89 + 布局 + Adapter | 中 | `TaskQueueManager` StateFlow 列表、进度、取消/删除、打开文件 |
| 14 | 模块排序 | `TabOrderActivity` 108 + 布局 + Adapter | 低 | 拖拽排序 + `TabOrderManager` 持久化 |
| 15 | 音频编辑器 | `AudioEditorActivity` 1434 + 布局 28KB + `WaveformView`（自绘 17.7KB） | 高 | **波形先 `AndroidView` 包装现有 `WaveformView`**，其余控件 Compose 重写（播放控制、选区操作、缩放、导出格式/采样率/码率/淡入淡出滑块、撤销、进度、导出） |
| 16 | 外部打开入口 | `TrimActivity / CompressActivity / ExtractActivity / MetadataActivity`（各 36 行转发壳） | 低 | 保留 Activity + Manifest Intent Filter，`setContent` 对应 Screen 并传入外部 URI |
| 17 | 公共弹窗/工具 UI | `CommonDialogs` 335、`ResultDialogHelper`、`FileOpener`、`DialogExt` | 中 | 引导/关于/捐赠弹窗 Compose 化；结果弹窗与文件操作按钮改 Compose host；`FileOpener` 纯逻辑保留 |

---

## 6. 分阶段实施步骤（每阶段可编译、可回归）

### Phase 0 — 基线备份与构建接入
1. 备份：`F:\mimo\StreamClip_backup_20261222_pre_compose\`（源码 + 文档 + 当前 release APK），git 打 tag/保留提交基线。
2. 改构建配置（2.2 节全部内容），**暂不删旧 UI**，保证 `assembleFullRelease`（full/arm64）与 `checkI18n` / `checkTypography` 通过。
3. 拷入 `com/kyant/backdrop` 36 文件（来源 BandPilot），确认可编译（API 26 分支编译通过，低版本走静态回退）。

### Phase 1 — 设计系统与基础设施
1. `ui/theme/LcTheme.kt`：`LcColors`、`LcTypography`、`LcShapes`、`LocalLc*`。
2. `SquirclePath` → Compose `Shape`（保留算法参数）；`LcShadow` 等效实现。
3. 弹簧参数映射 `LcSpring.kt`（SNAPPY/BOUNCY/PRESS 数值对齐现有 `SpringSpec`）。
4. `ui/glass/LcGlassTabBar.kt` + `LcBackdropHost.kt`（对齐 BandPilot，主题色接 `LcColors`，图标接 `ic_video/ic_audio/ic_terminal/ic_info`）。
5. `ui/components/*`：按钮/Chip/Badge/Card/Inset/Switch/SwitchRow/Segmented/ParamRow/OptionGrid/ParamPicker/CapsuleTabs/Alert/Toast/Sheet/TrimSeekBar/FfmpegLogSheet。
6. 守卫扩展：`checkTypography`（Compose `.sp` 字面量拦截）、`checkColors`（可选）。

### Phase 2 — 主界面壳 Compose 化
1. `LcAppRoot`（根 Box：内容层 `layerBackdrop` + 顶栏上实下虚 + 顶部胶囊 tab + 底部液态玻璃导航 + 弹窗/Toast Host）。
2. 4 大组 / 10 模块路由与页面切换动效；`ScreenState` 保活（切 tab 不丢状态）。
3. `MainActivity` 切换 `setContent`，保留权限、崩溃提示、操作记忆、主题切换按钮/揭示；移除 ViewPager2 相关逻辑。
4. 旧 Fragment 通过临时占位/`AndroidView` 承接（仅作为 Phase 2–3 之间的过渡形态，Phase 3 逐个替换）。

### Phase 3 — 主界面 10 个模块迁移（顺序：低→高复杂度）
`CustomCommand → Metadata → Extract → AudioCompress → AudioEditorEntry → Trim → Merge → Compress → NativeCompress → Settings`
- 每完成 1~2 页：编译 + 真机安装 + 该页交互回归（选文件、参数、执行、进度、结果、日志、取消）。
- 每页完成后删除对应旧 Fragment 与布局（不再保留双实现）。

### Phase 4 — 独立页面迁移
`LogActivity → BatchTaskActivity → TabOrderActivity → AudioEditorActivity` + 4 个外部入口 Activity。
- AudioEditor：`WaveformView` 以 `AndroidView` 包装（默认方案），其余 Compose；导出链路保持现有逻辑。
- 所有 Activity 保留原类名与 Manifest 配置。

### Phase 5 — 清理与文档
1. 删除：`fragment/*`、`adapter/*`（GroupPager/MainPager/GroupTab/VideoList/BatchVideoList/FfmpegLog/BatchTaskAdapter 等 View 版）、`res/layout/*`（保留 Compose 不再需要的全部删除）、`ui/widget/*` 旧 View 组件、`ui/spring/*` View 引擎、`ui/squircle/SquircleDrawable.kt` / `SquircleExt.kt`（保留 `SquirclePath` 移植后的等价算法）、旧 `ui/LcAlert.kt` / `LcToast.kt` / `FfmpegLogSheet.kt` / `ui/AudioEditorActivity` 旧绑定、无用 `attrs.xml` / `themes.xml` 中 View 专属样式 / `color/` 选择器若不再使用。
2. `app/build.gradle.kts` 移除 `viewBinding = true`（若确无残留）；依赖清理（dynamicanimation 若不再使用则移除，media3 保留）。
3. 文档更新：`UI_DESIGN_SPEC.md`（改 Compose 版规范）、`CLAUDE.md`（架构/构建/命令）、`UPSTREAM_SYNC_GUIDE.md`（UI 层不再同步上游，仅同步逻辑层）、`SESSION_MEMORY.md`。

### Phase 6 — 验证与交付
1. `gradlew :app:assembleFullRelease`（含 `checkI18n` / `checkTypography`）通过，确认产物 arm64、R8 开启。
2. 真机（Redmi Note 12 Turbo / Android 15）安装覆盖旧版，回归清单：
   - 主界面：4 大类切换、顶部 tab 拖拽/点击、液态玻璃导航（采样、折射、选中放大镜、拖动跟手）、顶栏上实下虚、状态栏/小白条沉浸、主题切换圆形揭示、语言切换。
   - 10 模块功能逐项：剪/合/压（硬编+降级）/提/音频压缩/音频编辑/命令/元数据/设置。
   - 独立页：日志、批量任务、模块排序、外部打开入口。
   - 操作记忆（杀进程冷启动恢复模块/子页）、切 tab 素材与参数保留。
3. 性能检查：主界面滚动、列表滑动、液态玻璃帧率、APK 体积对比（当前 35.5MB）。
4. 产物：`apk_output\StreamClip_v2.3.1_release.apk`（不改版本号），保存 `SESSION_MEMORY.md`（追加）。

---

## 7. 风险与对策

| 风险 | 影响 | 对策 |
|---|---|---|
| 切 tab 状态保留不等价于 `offscreenPageLimit` 常驻 | 用户已选视频/参数丢失 | `ScreenState` 提升到 activity 作用域常驻；每页迁移后逐项验证「选素材→切走→切回」 |
| 主题重建在 Compose 下首帧闪白/揭示时序 | 视觉回归 | Compose 根背景取 `lc_canvas`；沿用 BaseActivity `doOnPreDraw` + 600ms 兜底，真机验证双向切换 |
| API 26~30 液态玻璃回退 | 旧机体验 | 采用 BandPilot 的 `useOfficial = backdrop != null && isRenderEffectSupported() && ...` 判断，低版本静态半透明玻璃；真机/模拟器验证回退路径 |
| Compose 字号/颜色规范失控 | 违反「唯一来源」约定 | 扩展 `checkTypography`（拦截 `.sp` 字面量）、新增 `checkColors`（拦截 `Color(0x...)`） |
| AudioEditor 大改造回归多 | 编辑/导出链路出错 | 波形保留 `WaveformView`（AndroidView）；拆出「UI 外壳 → 播放/选区 → 导出参数 → 导出执行」逐块迁移并逐块回归 |
| ExoPlayer 预览在 Compose 中的生命周期 | 播放/释放异常 | `AndroidView` + `DisposableEffect` 对齐现 Fragment 的 release 时机 |
| KGP 2.4.21 切换后 AGP 9 兼容 | 构建失败 | 直接套用 BandPilot/qinglong 已验证组合（`builtInKotlin=false`、`newDsl=false`、顶层 `kotlin {}`）；Phase 0 先验证空 Compose 构建 |
| 上游同步指南失效 | 后续维护混乱 | 迁移完成即重写 `UPSTREAM_SYNC_GUIDE.md`：UI 层不再合并上游，逻辑层按文件同步 |
| 液态玻璃导航实时采样性能 | 主界面卡顿 | 仅底部导航区域采样（BandPilot 原版机制）；避免整页不必要重组；真机验收帧率 |
| 旧导航硬约束冲突 | 规范冲突 | 本次需求明确替代旧约束，完成后同步更新 `project_memory` 与 UI 规范 |

---

## 8. 待你确认的默认决策

以下 3 点方案里已按推荐写死，如无异议确认即可执行：

1. **AudioEditor 波形**：先保留现有 `WaveformView`（`AndroidView` 包装），其余 UI Compose 化；不一次性重写波形自绘。
2. **主题切换**：保留现有「重建 + 圆形揭示」机制（不做 Compose 无重建过渡）。
3. **执行节奏**：按 Phase 0 → 6 顺序连续执行；每个 Phase 结束后汇报进度，不中途停下来等确认（遇到阻塞或偏差才停）。

---

## 9. 验收标准

- [ ] 全项目不再有 Fragment / ViewPager2 / XML 布局驱动的界面（清理完成）
- [ ] 主界面 = Compose 根布局 + 顶栏上实下虚 + 顶部胶囊 tab + Kyant 原版液态玻璃底部导航
- [ ] 57 个 `lc_*` Token、MiSans 单字重、四档字号、G2 圆角全部保留且为唯一来源
- [ ] `checkI18n` / `checkTypography`（含 Compose 扩展）通过
- [ ] 10 个模块 + 5 个独立页面 + 4 个外部入口功能回归通过
- [ ] 沉淀状态、主题切换揭示、沉浸式（状态栏/小白条）、语言切换回归通过
- [ ] `assembleFullRelease` 产出 arm64 release APK（版本号 2.3.1 / 16 不变），真机安装验证通过
- [ ] 文档（UI_DESIGN_SPEC / CLAUDE / UPSTREAM_SYNC_GUIDE / SESSION_MEMORY）更新完成
