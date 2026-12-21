# StreamClip 上游同步手册（Compose 版）

> **一句话**：业务逻辑跟上游，界面归本地。
> 上游 `pisces312/StreamClip` 只作为**业务逻辑**参考；本仓库的 UI（全量 Jetpack Compose）、导航、设计系统与状态架构是本地定制，任何情况下不得被上游文件覆盖。
>
> 设计细则见 [UI_DESIGN_SPEC.md](UI_DESIGN_SPEC.md)，构建与环境见 [CLAUDE.md](CLAUDE.md)，迁移方案见 [COMPOSE_MIGRATION_PLAN.md](COMPOSE_MIGRATION_PLAN.md)。

---

## 0. 为什么不能直接 merge 上游

上游与本地**包名相同**（`com.pisces312.streamclip`）、文件名大量同名。`git merge` 或整目录拷贝会静默替换本地文件，编译也许还能通过，但界面会退回旧 View / Material 默认样式，且没有错误提示。

| 维度 | 上游 | 本地（定制） |
|---|---|---|
| 架构 | Activity + Fragment + ViewPager2 + XML | 单 Activity + **全量 Jetpack Compose**（`LcAppRoot` 根布局） |
| 导航 | TabLayout / Material | 4 组底部**液态玻璃导航**（`LcGlassTabBar`，原版 `LiquidBottomTabs`）+ 组内顶部胶囊 tab（`LcCapsuleTabs`） |
| 界面组织 | Fragment / Binding | `ui/theme`（LcTheme/LcSpring）+ `ui/components`（Lc*）+ `ui/screens` + `ui/state` |
| 弹窗 | `AlertDialog` / `Toast` | `LcUiState`（alert / picker / singleChoice / input / result / showSheet / toast）+ `LcSheetFrame` + `FfmpegLogHost` |
| 字号 | 分散硬编码 | 5 档 `@dimen/text_*` Token（`LcTheme.typography`）+ `checkTypography` 守卫 |
| 颜色 | 分散硬编码 | 57 个 `lc_*` Token（`values` + `values-night`，`LcTheme.colors`）+ `checkColors` 守卫 |
| 主题 | 跟随系统 | `ThemeManager` 三态 + 顶栏按钮切换 + 重建圆形揭示 |
| 字体 | 系统字体 | MiSans Demibold 单字重（`LcFontFamily`） |
| 文案 | 中文硬编码 | `strings.xml` + `values-en` + `checkI18n` 守卫 |

---

## 1. 三条红线

1. **不覆盖 UI 资产**：`ui/theme/**`、`ui/components/**`、`ui/app/**`、`ui/glass/**`、`ui/screens/**`、`ui/state/**`、`com/kyant/backdrop/**`、`res/values/{colors,dimens,themes}.xml`、`res/values-night/**`、`res/font/**`、`res/drawable/ic_*` 一律不动。
2. **不引入禁用写法**：`AlertDialog`、`Toast.makeText`、系统 `Dialog`、`fontSize = 16.sp` 字面量、`Color(0x...)` 字面量、硬编码中文、第二个字重字体文件，以及把主界面拆成多 Activity / 退回 Fragment。
3. **不破坏状态保活**：页面状态必须放 `ui/state/*State` 并由 `LcScreenStates` 保活（切 tab 不丢素材与参数）；长任务用状态类 `scope` 而非 `rememberCoroutineScope`。

---

## 2. 文件分级

### 2.1 A 类 — 绝对不可覆盖（本地独有 UI 资产）

```
app/src/main/res/values/colors.xml            lc_* 颜色 Token
app/src/main/res/values-night/colors.xml       深色 Token
app/src/main/res/values/dimens.xml             text_title/display/section/body/caption
app/src/main/res/values/themes.xml             Theme.StreamClip
app/src/main/res/font/**                       MiSans Demibold
app/src/main/res/drawable/ic_*                 自绘图标
app/src/main/java/com/kyant/backdrop/**        AndroidLiquidGlass 原版（勿改）
app/src/main/java/com/pisces312/streamclip/
  MainActivity.kt                              setContent { LcTheme { LcAppRoot } }
  BaseActivity.kt                              Edge-to-edge / 系统栏 / 主题揭示
  LogActivity.kt / ui/BatchTaskActivity.kt     独立页 Compose 外壳
  ui/TabOrderActivity.kt / ui/SettingsActivity.kt / ui/AudioEditorActivity.kt
  ui/TrimActivity.kt / CompressActivity / ExtractActivity / MetadataActivity
  ui/theme/**                                  LcTheme / LcTypography / LcShapes / LcSpring
  ui/glass/**                                  LcGlassTabBar
  ui/components/**                             Lc* Compose 组件 + LcUiHost + LcSheetFrame
  ui/app/**                                    LcAppRoot / LcTopBar / LcStandaloneScaffold /
                                               LcScreenLayout / LcScreens 分发
  ui/screens/**                                各功能页 Compose Screen
  ui/state/**                                  各页状态类（LcScreenStates 保活）
  ui/squircle/SquirclePath.kt                  G2 连续圆角算法（LcSquircleShape 复用）
  model/ModuleGroup.kt                         4 组 / 10 模块定义
  util/ThemeManager.kt                         三态主题 + 揭示起点
  util/LocaleHelper.kt                         语言切换
  util/SessionStore.kt                         操作记忆 / 草稿
```

如果上游在这些位置提供了新功能逻辑，只把**业务逻辑**移植进现有 `ui/state` / `ui/screens` 结构，不要整文件替换。

### 2.2 B 类 — 可参考/移植（纯逻辑，无 UI 框架依赖）

```
service/FFmpegService.kt        ⚠ 保留本地延迟参数 / 日志回调 / 取消等扩展
service/TaskQueueManager.kt
service/BatchTaskService.kt
service/BatchNotificationManager.kt
service/MetadataService.kt
util/Mp4MetadataUtils.kt / Mp4RotationUtils.kt
util/FileUtils.kt / FileOpener.kt / SettingsManager.kt / LogCollector.kt /
CrashHandler.kt / OssComponents.kt / TabOrderManager.kt / UpdateChecker.kt
audio/**（AudioEncoder / AudioDecoder / AudioPlayer / WaveformProcessor /
         FastWaveformLoader / FFmpegWaveformLoader / WaveformView）
model/**（MediaInfo / CompressConfig / TaskConfig / TaskType / TaskStatus /
         BatchTaskItem / VideoMetadata）
videocompressor/NativeVideoCompressor.kt
```

例外：`audio/WaveformView.kt` 是自绘波形（被 `AudioEditorScreen` 用 `AndroidView` 包装），配色若引用 `lc_*` 则按 A 类处理，不要被上游旧样式覆盖。

### 2.3 C 类 — 已删除的旧 View 文件（上游若出现，不要恢复）

```
fragment/**, adapter/**, ui/widget/**, ui/spring/**,
ui/LcAlert.kt, ui/LcToast.kt, ui/FfmpegLogSheet.kt, ui/TrimSeekBar.kt,
ui/CommonDialogs.kt, ui/theme/ThemeRuntime.kt, util/ResultDialogHelper.kt,
util/DialogExt.kt, res/layout/**, res/menu/**, res/values/attrs.xml
```

对应功能已在 Compose 中重做：

| 旧文件 | 新位置 |
|---|---|
| `fragment/*` | `ui/app/LcScreens.kt` → `ui/screens/**/*Screen` + `ui/state/*State` |
| `adapter/*` | `LazyColumn` + `ui/components`（无需 Adapter） |
| `ui/widget/*` | `ui/components/*`（`LcButton/LcContainers/LcSwitch/LcSegmented/LcParamRow/LcCapsuleTabs`） |
| `ui/spring/*` | `ui/theme/LcSpring.kt` + Compose `Animatable` |
| `ui/LcAlert.kt` / `LcToast.kt` | `ui/components/LcUiHost.kt`（`LocalLcUi.current.*`） |
| `ui/FfmpegLogSheet.kt` | `ui/components/FfmpegLogSheet.kt`（根层 `LcFfmpegLogHost`） |
| `ui/CommonDialogs.kt` | `ui/screens/settings/InfoDialogs.kt`（`ui.showSheet`） |
| `ui/TrimSeekBar.kt` | `ui/components/LcTrimSeekBar.kt` |
| `util/ResultDialogHelper.kt` | `LcUiState.result(...)` |

---

## 3. 同步前构建守卫

`preBuild` 自动执行（`app/build.gradle.kts`）：

- `checkI18n`：中英 `strings.xml` 键集合一致；`java/**/*.kt` 字符串字面量禁中文（白名单 `LogCollector.kt`；注释已剥离）—— 新增文案需同步 `values/strings.xml` 与 `values-en/strings.xml`。
- `checkTypography`：禁止 `textSize = 数字` / `setTextSize(…数字f)` / Compose `fontSize = N.sp` —— 用 `LcTheme.typography.*`。
- `checkColors`：禁止 `Color(0x...)`（排除 `com/kyant/`）—— 用 `LcTheme.colors.*`。

## 4. 常用移植映射（上游 View → 本地 Compose）

| 上游常见写法 | 本地做法 |
|---|---|
| `AlertDialog.Builder` | `LocalLcUi.current.alert(...)` |
| `Toast.makeText` | `LocalLcUi.current.toast(...)` |
| `LcParamPicker.bindSpinner` | `LcParamRow(onClick=…) { ui.picker(...) }` |
| `FfmpegLogSheet.show` | `LocalLcFfmpegLog.current.show(...)` + `LcFfmpegLogHost`（根层已挂） |
| `lifecycleScope.launch` | 状态类 `scope.launch`（保活，切 tab 不取消） |
| `registerForActivityResult` | `rememberLauncherForActivityResult(...)` |
| `onPause` 持久化 | `LcPersistOnPause { state.persist(context) }` |
| `LcCard` 等 XML 控件 | `ui/components` 同名 `Lc*` Compose 组件 |
| `View.VISIBLE/GONE` | 条件组合 / `AnimatedVisibility` |
| `LcAlert.showSingleChoice` | `ui.singleChoice(...)` |
| `ResultDialogHelper.show` | `ui.result(...)` |

## 5. 踩坑记录

- 增删文案两处一起改：`values/strings.xml` 与 `values-en/strings.xml` 键必须一致，否则 `checkI18n` 中断构建。
- Compose 字符串内不要出现中文（含 `contentDescription`、示例文本）；技术示例（FFmpeg 命令）为 ASCII 可直接写。
- 上游也有同名 `CompressConfig.toFFmpegCommand`：保留本地已按 v2.3.0 移除色彩参数的版本，不要回退。
- 上游 `audio/WaveformView.kt` 若改动接口，需同步 `ui/state/AudioEditorState.kt` 的 `WaveformListener` 实现与 `ui/screens/audioeditor/AudioEditorScreen.kt` 的 `AndroidView` 包装。
