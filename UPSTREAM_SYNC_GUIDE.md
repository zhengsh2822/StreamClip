# StreamClip 上游同步手册

> **一句话**：功能跟上游，界面归本地。
> 上游 `pisces312/StreamClip` 只提供**业务逻辑**，本仓库的 **UI / 布局 / 导航 / 设计系统** 是自研定制，任何情况下不得被上游文件覆盖。
>
> 本文是操作手册。设计细则见 [UI_DESIGN_SPEC.md](UI_DESIGN_SPEC.md)，构建与环境见 [CLAUDE.md](CLAUDE.md)，历史决策见 [SESSION_MEMORY.md](SESSION_MEMORY.md)。

---

## 0. 为什么不能直接 merge 上游

上游与本地**包名相同**（`com.pisces312.streamclip`）、**文件名大量同名**。这意味着 `git merge` 或整目录拷贝会静默替换本地 UI 文件，编译还能通过，但界面会退回上游样式（TabLayout 平铺、Material 默认控件、系统字体），且没有编译错误提示。**这是本项目头号风险**。

| 维度 | 上游 | 本地（定制） |
|---|---|---|
| 导航 | `MainActivity` + `TabLayout` + ViewPager2（6 个 tab 平铺） | `GroupPagerFragment` + `LcCapsuleNav`（4 组底部悬浮导航 + 组内可拖顶部 tab） |
| 模块数量 | 6 | 10 个页面：`trim` / `trim2` / `merge` / `extract` / `compress` / `native_compress`(Debug) / `audio_compress` / `audio_editor` / `custom` / `metadata` |
| 控件 | Material / AppCompat 原生 | `Lc*` 自研组件（G2 连续圆角 + 弹簧动效 + 水波纹） |
| 弹窗 | `AlertDialog` / `Toast` | `LcAlert` / `SpringSheet` / `LcToast` |
| 字号 | 分散硬编码 | 5 档 `@dimen/text_*` Token + Gradle 守卫 |
| 颜色 | 分散硬编码 | `lc_*` Token（`values` + `values-night`） |
| 主题 | 跟随系统 | `ThemeManager` 三态（跟随 / 浅色 / 深色）+ 右上角切换 |
| 字体 | 系统字体 | MiSans Demibold 单字重 |
| 文案 | 中文硬编码 | 全量 `strings.xml` + `values-en` + Gradle 守卫 |

---

## 1. 三条红线

违反任意一条，必须回滚重做：

1. **不覆盖 UI 资产**：`res/layout/**`、`res/values/{colors,dimens,themes,attrs}.xml`、`res/values-night/**`、`res/font/**`、`ui/**`（组件与动效）一律不动。
2. **不引入禁用 API**：`AlertDialog`、`Toast.makeText`、`android:textSize="18sp"`、`textSize = 18f`、硬编码中文、第二个字重字体文件。
3. **不重建导航**：不新增承载主界面的 Activity，不改 `MainActivity` / `GroupPagerFragment` / `ModuleGroups` 的层级结构。

> 守卫（第 5 节）只能拦住第 2 条里的一部分。第 1、3 条完全靠本手册自觉执行。

---

## 2. 文件分级

同步前先给每个改动文件定级，再决定处理方式。

### 2.1 A 类 — 绝对不可覆盖（本地独有，上游没有或形态完全不同）

```
app/src/main/res/layout/**                     全部 24 个布局
app/src/main/res/values/colors.xml              lc_* 颜色 Token
app/src/main/res/values/dimens.xml              text_title/display/section/body/caption
app/src/main/res/values/themes.xml              Text.Lc.* 样式、Theme.StreamClip
app/src/main/res/values/attrs.xml               Lc* 自定义属性
app/src/main/res/values-night/colors.xml        深色 Token
app/src/main/res/font/**                        MiSans Demibold
app/src/main/res/drawable/ic_*                  自绘图标

java/.../MainActivity.kt                        入口 + 顶栏 + 主题切换
java/.../BaseActivity.kt                        Edge-to-edge 与系统栏适配
java/.../fragment/GroupPagerFragment.kt         顶部 tab + 底部导航联动
java/.../model/ModuleGroup.kt                   4 组 / 10 模块定义
java/.../adapter/GroupPagerAdapter.kt           组内 ViewPager
java/.../adapter/GroupTabAdapter.kt             顶部 tab 渲染
java/.../ui/widget/**                           LcButton / LcCapsuleNav / LcContainers /
                                                LcOptionGrid / LcParamRow / LcParamPicker /
                                                LcSegmented / LcSwitch / LcSwitchRow /
                                                FloatingNavInset / FloatingHeaderInset
java/.../fragment/GroupTabHost 接口            顶部 tab 由主界面持有，组容器只负责切页
java/.../ui/spring/**                           SpringSheet / SpringValue / SpringFrac /
                                                SpringSwitcher / SpringCollapse / FrameTicker
java/.../ui/squircle/**                         SquircleExt(LcTokens) / SquircleDrawable /
                                                SquirclePath
java/.../ui/LcAlert.kt                          统一弹窗
java/.../ui/LcToast.kt                          统一轻提示
java/.../ui/CommonDialogs.kt                    帮助 / 捐赠 / 关于 / 许可
java/.../ui/FfmpegLogSheet.kt                   统一 FFmpeg 日志面板
java/.../ui/TrimSeekBar.kt                      裁剪轴
java/.../ui/SettingsActivity.kt                 设置页壳
java/.../ui/TabOrderActivity.kt                 tab 排序页
java/.../util/ThemeManager.kt                   三态主题
java/.../util/LocaleHelper.kt                   语言切换
```

**如果上游改了这些位置的业务逻辑**（例如 `MainActivity` 里新增了权限申请、`SpringSheet` 的关闭条件），只允许把那段**逻辑**搬进来，包在现有结构里，不要替换整个文件。

### 2.2 B 类 — 可整文件覆盖（纯逻辑，无 UI）

```
java/.../service/FFmpegService.kt        ⚠ 覆盖后须回填本地扩展（见 2.2.1）
java/.../service/TaskQueueManager.kt
java/.../service/BatchTaskService.kt
java/.../service/BatchNotificationManager.kt
java/.../service/MetadataService.kt
java/.../util/Mp4MetadataUtils.kt
java/.../util/Mp4RotationUtils.kt
java/.../util/FileUtils.kt
java/.../util/SettingsManager.kt
java/.../util/SessionStore.kt
java/.../util/LogCollector.kt
java/.../util/CrashHandler.kt
java/.../util/DialogExt.kt
java/.../util/OssComponents.kt
java/.../util/TabOrderManager.kt
java/.../audio/**                       AudioEncoder / AudioDecoder / AudioPlayer /
                                        WaveformProcessor / FastWaveformLoader /
                                        FFmpegWaveformLoader / WaveformView(⚠ 见下)
java/.../model/MediaInfo.kt
java/.../model/CompressConfig.kt
java/.../model/TaskConfig.kt
java/.../model/TaskType.kt
java/.../model/TaskStatus.kt
java/.../model/BatchTaskItem.kt
java/.../model/VideoMetadata.kt
java/.../videocompressor/NativeVideoCompressor.kt
java/.../adapter/VideoListAdapter.kt
java/.../adapter/BatchVideoListAdapter.kt
java/.../adapter/BatchTaskAdapter.kt
java/.../adapter/FfmpegLogAdapter.kt
java/.../adapter/TabOrderAdapter.kt
```

例外：`audio/WaveformView.kt` 是自绘波形，配色若引用 `lc_*` 则不能被上游覆盖，按 A 类处理。

#### 2.2.1 `FFmpegService.kt` 覆盖后必须回填的本地扩展

上游版本没有下列成员，漏掉会编译失败或退化：

| 成员 | 作用 | 缺失后果 |
|---|---|---|
| `activeSessions: ConcurrentHashMap<Long, Long>` | 记录运行中会话 | 无法取消 |
| `cancelCurrentSession()` | 取消最近会话 | 取消按钮失效 |
| `executeTrackedSync(command, onSessionStarted)` | 同步执行 + CountDownLatch | 元数据 / remux 报错 |
| `probeMediaInfo()` 中 `disposition.attached_pic` 跳过 | 内嵌封面不被当视频流 | 封面视频探针异常 |
| `color_space` 键（不是 `colorspace`） | 色彩矩阵 | 色彩信息恒为空 |
| `mdtaTags = Mp4MetadataUtils.readMdtaTags(path)` | 相机/镜头元数据 | 信息卡缺字段 |
| `MediaInfo.coverStreamIndex / coverCodec / hasEmbeddedCover / normalizedRotation` | 封面与旋转 | 元数据页封面卡失效 |

对照办法：覆盖前先 `git diff` 或搜索这些符号，覆盖后逐个确认存在。

### 2.3 C 类 — 必须手工移植（业务 + UI 混合）

这些文件**既是业务入口又是页面骨架**，上游改动只能读、不能贴。

| 文件 | 移植时保留什么 | 通常要改什么 |
|---|---|---|
| `fragment/CompressFragment.kt` | 卡片结构、`lastOutputPath`、`isCompressing` 防重入、`setupOutputActionButtons()` 的按卡绑定、`FfmpegLogSheet` 调用 | 新的编码参数 → 加 `LcParamRow` / `LcParamPicker` |
| `fragment/ExtractFragment.kt` | `LcOptionGrid` 四格格式、`applySelection()` 单一状态入口 | 新格式 → 改 `formatOptions` |
| `fragment/MergeFragment.kt` | 队列卡、拖拽排序、`ResultDialogHelper` 收尾 | 新校验规则 → 放 service 层 |
| `fragment/TrimSimpleFragment.kt` / `Trim2Fragment.kt` | `TrimSeekBar`、ExoPlayer 预览、`ResultDialogHelper` | 新裁剪模式 → 复用现有轴 |
| `fragment/AudioCompressFragment.kt` | `LcSegmented` 硬/软切换、bitrate 选择器 | 新编码器 → 加选项 |
| `fragment/AudioEditorFragment.kt` | `WaveformView` + 播放器联动 | 新效果 → 加按钮 |
| `fragment/CustomCommandFragment.kt` | 命令输入 + `FfmpegLogSheet` | 命令模板 |
| `fragment/MetadataFragment.kt` | 内嵌封面卡（`tvCoverStatus` / `btnRemoveCover` / `btnRefreshThumbnail`） | 新元数据项 → 加行 |
| `fragment/SettingsTabFragment.kt` | 分组卡结构 | 新开关 → `LcSwitchRow` |
| `fragment/NativeCompressFragment.kt` | Debug 专用，Release 不显示 | — |
| `util/FileOpener.kt` | 行为契约：`ACTION_OPEN_DOCUMENT + EXTRA_INITIAL_URI` 定位目录；失败复制路径 + `LcToast` | 若上游 `FileOpenHelper` 改了策略，只搬策略不搬 UI |
| `util/ResultDialogHelper.kt` | 2×2 按钮网格、`LcSecondaryButton` | 新增动作 → 追加到 `actions` 列表 |
| `ui/*Activity.kt`（`CompressActivity` / `TrimActivity` / `ExtractActivity` / `MetadataActivity`） | **只是壳**：`BaseActivity` + 挂载本地 Fragment + 接收 `ACTION_VIEW` | 上游同名 Activity 通常自带整套布局，**禁止整文件替换**，只允许搬 intent 解析逻辑 |

**C 类通用做法**：把上游 diff 读成"要做什么"，然后在本地文件里用本地组件实现"同样的事"。不要试图让本地文件兼容上游代码风格。

### 2.4 D 类 — 可整段替换（非 UI 资源与配置）

| 文件 | 规则 |
|---|---|
| `app/src/main/assets/CHANGELOG.md` | 可整文件替换为上游最新版本 |
| `app/src/main/res/values/strings.xml` | **只能增量加键**，禁止整文件覆盖（本地键远多于上游） |
| `app/src/main/res/values-en/strings.xml` | 同上，键集合必须与中文完全一致 |
| `app/src/main/AndroidManifest.xml` | 谨慎：保留本地 `exported=true` 的外部打开入口与 `TabOrderActivity` / `SettingsActivity` |
| `app/build.gradle.kts` | 版本号、依赖可跟上游；**flavor / ABI / 签名 / 守卫任务不得删** |
| `app/proguard-rules.pro` | 可跟上游，但不得整包 keep `androidx.**` |

---

## 3. 标准同步流程

### Step 1 — 取上游差异

本机 shell **无法访问 GitHub**（git / curl TLS 均失败），只能用 `WebFetch` 读：

```
https://api.github.com/repos/pisces312/StreamClip/releases         版本与发布说明
https://api.github.com/repos/pisces312/StreamClip/git/trees/main?recursive=1   文件树
https://raw.githubusercontent.com/pisces312/StreamClip/main/<path>  单文件原文
```

注意：`WebFetch` 输出约 **16KB 截断**，大文件分段读（先读函数签名区，再读具体函数）。

### Step 2 — 生成差异清单并定级

产出一张表，每一行都必须有级别（A/B/C/D）：

| 上游改动 | 涉及文件 | 级别 | 处理 |
|---|---|---|---|
| 例：探针读 `color_space` | `service/FFmpegService.kt` | B | 整文件覆盖 + 回填 2.2.1 扩展 |
| 例：新增"移除封面"按钮 | `fragment_metadata.xml` + `MetadataFragment.kt` | C | 逻辑搬入，按钮用 `LcSecondaryButton` |
| 例：更新更新日志 | `assets/CHANGELOG.md` | D | 整文件替换 |

**级别判断口诀**：文件里出现 `findViewById` / `setContentView` / `Lc*` / `R.layout` / 中文文案 → C；纯函数/数据类 → B；布局与 Token → A。

### Step 3 — 先做 B 类，再做 C 类

先覆盖纯逻辑（编译能过、UI 不受影响），再逐个移植 C 类。A 类**永远不做**。

### Step 4 — C 类用本地组件重画

对照 [UI_DESIGN_SPEC.md](UI_DESIGN_SPEC.md) 第 4 节选组件：

| 上游用的 | 本地改成 |
|---|---|
| `Button` / `MaterialButton` | `LcPrimaryButton` / `LcSecondaryButton` / `LcGhostButton` |
| `CardView` / `MaterialCardView` | `LcCard` / `LcInset` |
| `Switch` / `SwitchCompat` | `LcSwitchRow` |
| `RadioGroup` / `ChipGroup` | `LcSegmented` / `LcOptionGrid` |
| 手写 `LinearLayout` 键值行 | `LcParamRow` |
| 下拉/选择弹窗 | `LcParamPicker` |
| `AlertDialog` | `LcAlert` |
| `Toast` | `LcToast` |
| `BottomSheetDialog` / `BottomSheetDialogFragment` | `SpringSheet` |
| 处理中日志弹窗 | `FfmpegLogSheet.show(context, command)` |

### Step 5 — 文案同步

1. 中文键写进 `values/strings.xml`（前缀：`common_` / `module_` / `tab_` / `功能名_` / `dialog_` / `status_` / `error_` / `toast_` / `settings_`）；
2. 同名英文键写进 `values-en/strings.xml`，键集合必须完全一致；
3. 布局用 `@string/xxx`，代码用 `getString(R.string.xxx, args)`；
4. 纯内部日志文件若必须含中文，加入 `checkI18n` 的 `allowList`（目前只有 `LogCollector.kt`）。

### Step 6 — 构建（守卫会自动拦截）

```powershell
.\gradlew.bat assembleFullRelease -PbuildAbi=arm64-v8a --console=plain
```

产物：`app\build\outputs\apk\full\release\app-full-release.apk`

守卫失败就是同步出错，**按报错改，不要绕过**：

| 守卫 | 拦截内容 | 修法 |
|---|---|---|
| `checkI18n` | 中英键不一致 / 布局含中文 / Kotlin 含中文字面量 | 补资源或改 `getString` |
| `checkTypography` | 布局 `textSize="18sp"` / 代码 `textSize = 18f` | 改 `@dimen/text_*` / `context.textSizeSp(R.dimen.*)` |

### Step 7 — 真机验证

至少跑通：冷启动 → 切 4 组导航 → 组内切 tab → 选视频 → 执行一次处理 → 打开结果弹窗 → 切主题 → 切语言 → 返回键关闭弹窗。

---

## 4. 接到上游改动时的决策树

```
上游改了这个文件？
├─ 是 res/layout、values(Token)、ui/widget、ui/spring、ui/squircle
│    → 只读其意图，在本地对应布局/组件里等价实现（A 类，禁止覆盖）
├─ 是 Fragment / Activity / FileOpener / ResultDialogHelper
│    → 搬业务逻辑，UI 用 Lc* 重画（C 类）
├─ 是 service / model / util / audio（且不含 UI 调用）
│    → 可整文件覆盖，覆盖后跑 2.2.1 回填检查（B 类）
└─ 是 CHANGELOG / 依赖 / 版本号
     → 直接替换，但保留 flavor、ABI、签名、守卫（D 类）
```

拿不准时：**先按 A 类处理**（只移植逻辑），代价只是多花一点时间；按 B/C 类误判的代价是整页 UI 退回上游。

---

## 5. 提交前验收清单

- [ ] 没有 `res/layout/**` 被上游覆盖（`git diff --stat` 逐个确认来源）
- [ ] 没有新增 `AlertDialog` / `Toast.makeText` / `BottomSheetDialog`
- [ ] 没有数字字号（`checkTypography` 通过）
- [ ] 中英键集合一致、无硬编码中文（`checkI18n` 通过）
- [ ] 没有引入第二个字重字体
- [ ] `FFmpegService` 的 `activeSessions` / `executeTrackedSync` / `attached_pic` / `color_space` / `mdtaTags` 都在
- [ ] `FileOpener.reveal()` 仍是「文件选择器定位目录」语义，不是只弹路径
- [ ] 弹窗仍能被返回键关闭，且关闭后 `removeView`
- [ ] 导航 4 组、组内 tab 数正确，冷启动高亮与内容一致
- [ ] 深浅两套主题下都没有"看不见的文字"（Token 生效）
- [ ] 真机跑过一次完整处理链路
- [ ] 版本号只在用户明确指令时改动
- [ ] 已把本轮结论追加到 `SESSION_MEMORY.md`

> 更细的视觉契约（字号档位、颜色语义、圆角、触摸让位）见 [UI_DESIGN_SPEC.md](UI_DESIGN_SPEC.md) 第 9 节，本清单不重复。

---

## 6. 已知踩坑（真实发生过）

| 坑 | 现象 | 正确做法 |
|---|---|---|
| 上游同名文件直接贴 | 编译通过，界面变回 Material 默认样式 | 先定级，A/C 类只搬逻辑 |
| `SpringSheet` 重复 `dismiss()` | 面板滑出后遮罩仍占满全屏，全应用点不动 | `dismiss()` 必须兜底调 `finishDismiss()` + 定时强制 `removeView`；同类选择器要 `WeakHashMap` 互斥 |
| 弹窗只设 `GONE` | 多次打开后触摸被吞 | `finishDismiss()` 里 `removeView` |
| `ScrollView` 内用 `layout_weight` | 日志区被裁成 0 高 | 外层固定高度容器 + 内层 `wrap_content` |
| 信息卡按钮共用固定 Handler | 输入/输出按钮都指向同一个路径 | 按卡绑定，输入卡用 `videoPath`，输出卡用 `lastOutputPath` |
| 探针读 `colorspace` | 字段恒为空 | 键名是 `color_space` |
| 压缩命令写 `-colorspace` | 容器与码流色彩不一致 | 移除色彩参数，改由 `Mp4MetadataUtils.copyColorTag()` 后置移植 |
| `ACTION_VIEW` + 目录 document URI | 大多数设备抛 `SecurityException`，`adb am start` 却是成功的（假阳性） | 用 `ACTION_OPEN_DOCUMENT + EXTRA_INITIAL_URI`；失败复制路径 + `LcToast` |
| 桌面 shell 抓图 | `adb exec-out screencap > x.png` 破坏二进制 | `adb shell screencap -p /sdcard/x.png` 后 `adb pull` |
| 冷启动 tab 高亮错位 | 顶部高亮第 1 个，内容停在上次 | 恢复 `savedTab` 后调 `selectSilently(savedTab)` |
| Kotlin 里写中文调试日志 | `checkI18n` 直接中断构建 | 内部日志改英文，或进白名单 |
| 误删 `values-night` | 深色主题一片白 | 颜色只加 Token，不改结构 |
| 悬浮导航避让用常量 `96dp` | 三键导航下胶囊压住系统按钮、内容被遮 | 已改为 `FloatingNavInset` 实测导航位置；`bottomNav` 的 margin 由 `MainActivity#applyNavWindowInsets` 按系统栏动态设置，不要再写死 |
| 给页面根容器手写 `paddingBottom` 避让 | 与统一避让叠加成双倍留白 | 交给 `GroupPagerFragment` 的生命周期回调统一套用 |
| 把顶部 tab 放回 `fragment_group_pager.xml` 占位 | 悬浮顶栏把 tab 整个盖住（"tab 被改没了"） | tab 必须放在 `activity_main` 的 `headerBar` 内，组容器通过 `GroupTabHost` 只做切页 |
| 顶栏渐变终点用 `@android:color/transparent` | 浅色主题下淡出带发灰（向透明黑插值） | 用与 `lc_canvas` 同色的 `lc_canvas_fade` / `lc_canvas_fade_mid` |

---

## 7. 常用命令

```powershell
# 构建（arm64 Release）
.\gradlew.bat assembleFullRelease -PbuildAbi=arm64-v8a --console=plain

# 只跑守卫
.\gradlew.bat checkI18n checkTypography

# 安装与启动
adb install -r app\build\outputs\apk\full\release\app-full-release.apk
adb shell am start -n com.pisces312.streamclip/.MainActivity

# 截图（先落盘再 pull，勿用重定向）
adb shell screencap -p /sdcard/shot.png
adb pull /sdcard/shot.png

# 查残留弹层（数值应为 0）
adb shell dumpsys activity top | Select-String "SpringSheet"

# 当前前台页面
adb shell dumpsys activity activities | Select-String "topResumedActivity"

# 日志
adb logcat -s StreamClip:* AndroidRuntime:E
```

---

## 8. 相关文档

| 文档 | 内容 |
|---|---|
| [UI_DESIGN_SPEC.md](UI_DESIGN_SPEC.md) | 设计契约：Token、字号、圆角、组件、系统栏、交互、同步检查清单 |
| [CLAUDE.md](CLAUDE.md) | 架构总览、构建、Known Issues（色彩元数据等） |
| [SESSION_MEMORY.md](SESSION_MEMORY.md) | 逐轮决策与踩坑记录 |
| [README.md](README.md) | 用户向功能说明 |

---

**记住**：上游负责"能做什么"，本仓库负责"长什么样"。两者冲突时，界面向本地设计系统让步。
