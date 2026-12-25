# StreamClip UI 设计架构规则（Compose 版）

> **用途**：新增功能、同步上游代码时**必须遵守**的契约。
> **架构**：全量 Jetpack Compose（对齐 BandPilot 的 theme / components / screens 架构 + 液态玻璃底部导航）。
> **风格**：中文 + 单字重 + 四档字号 + Token 化配色 + 弹簧物理交互。
> **禁止**：自行引入新字号、新配色、新组件形态、英文 UI 文案。

---

## 1. 色彩系统（Token）

### 1.1 颜色唯一来源是 `lc_*` 资源，Compose 通过 `LcTheme.colors` 读取

```kotlin
// ✅ 正确（Compose）
val colors = LcTheme.colors
Modifier.background(colors.card)
Text(color = colors.inkPrimary)

// ❌ 错误：写死颜色导致另一套主题下隐形（checkColors 守卫会拦截 Color(0x...)）
Color(0xFF0F172A)
```

- Token 定义：`app/src/main/res/values/colors.xml` + `values-night/colors.xml`
- Compose 映射：`ui/theme/LcTheme.kt` 的 `LcColors`（跟随 `ThemeManager.darkState`，用亮/暗两份 Configuration 的 `createConfigurationContext` 解析 `@color/lc_*`，应用内切换即时换色）
- 构建守卫 `checkColors` 禁止除 `com/kyant/`（原样拷入的液态玻璃底座）以外的 Kotlin 文件出现 `Color(0x...)` 字面量

### 1.2 核心 Token（浅色 / 深色自动切换）

| Token | 浅色 | 深色 | 用途 |
|---|---|---|---|
| `lc_canvas` | `#F4F4F4` | `#0F1115` | 页面背景 |
| `lc_card` | `#F7F7F7` | `#1A1D23` | 卡片 |
| `lc_sheet` | `#FFFFFF` | `#262A33` | 弹层 / 弹窗面板（必须比卡片更亮） |
| `lc_inset` | `#EEF2F8` | `#23262E` | 内嵌槽 / 分割 / 输入框底 |
| `lc_ink_primary` | `#0F172A` | `#F1F5F9` | 主文字 |
| `lc_ink_secondary` | `#64748B` | `#A8B3C4` | 副标题 / 图标 |
| `lc_ink_muted` | `#94A3B8` | `#6B7688` | 提示 / 辅助 |
| `lc_blue` | `#399EEE` | `#399EEE` | 选中 / 主色 |
| `lc_sky` | `#0EA5E9` | `#38BDF8` | 主渐变终点 |
| `lc_blue_soft` | `#EFF7FD` | `#1E2F40` | 选中底 / 空状态导入卡 |
| `lc_mint` / `lc_amber` / `lc_rose` | 成功 / 警告 / 错误 | 同语义 | 语义状态色 |
| `lc_border` / `lc_divider` | 极轻描边 / 分割线 | 低透明白 | 边界 |

### 1.3 强调色按语义映射（不是按彩虹枚举）

| 语义 | Token | 典型场景 |
|---|---|---|
| 成功 / 选中 | `lc_blue` / `lc_mint` | 主按钮、主开关、完成徽章 |
| 警告 / 高负载 | `lc_amber` | 缓存文件提示、取消态 |
| 错误 / 失败 | `lc_rose` | 失败状态、删除图标 |
| 中性 | `lc_ink_*` | 正文、禁用、提示 |

---

## 2. 字体系统

### 2.1 四档字号（共 5 个 Token），相邻至少差 4sp

| 层级 | 字号 Token | 字面值 | 用途 | Compose 样式 |
|---|---|---|---|---|
| **L1** | `text_title` | 24sp | 页面大标题 / 独立页顶栏标题 | `LcTheme.typography.title` |
| **L2** | `text_display` | 20sp | 数值强调（等宽数字）/ 弹窗标题 | `LcTheme.typography.display` |
| **L3** | `text_section` | 18sp | 卡片标题 / 主次按钮 | `LcTheme.typography.section` |
| **L4** | `text_body` | 16sp | 正文 / 参数行 / 顶部 tab / 输入框 | `LcTheme.typography.body` |
| **L5** | `text_caption` | 12sp | 辅助说明 / 值胶囊 / 徽章 / 底部导航 | `LcTheme.typography.caption` |

**规则**：
- 字号唯一来源是 `res/values/dimens.xml`；`LcTypography` 通过 `resources.getDimension` 换算为 `TextUnit`。
- **禁止**在 Compose 写 `fontSize = 16.sp` 这类数字字面量（构建守卫 `checkTypography` 拦截）。
- 文字统一走 `LcText` 组件或显式传 `LcTheme.typography.*`。

### 2.2 单字重

- 全项目只有 `MiSans Demibold`（`res/font/misans_demibold.ttf`），`LcFontFamily` 映射为 `FontWeight.Normal`。
- 层级只靠**字号 + 颜色**；所有 TextStyle 的 `fontWeight` 都是 Normal（不再叠加粗体，避免合成加粗跑偏）。

---

## 3. 圆角与形状

### 3.1 G2 连续圆角（`LcShapes` / `lcShape`）

| 常量（`LcTokens`） | 值 | 用途 | Compose |
|---|---|---|---|
| `RADIUS_CARD` | 20dp | 卡片 / 虚线导入卡 | `LcTheme.shapes.card` |
| `RADIUS_BUTTON` | 16dp | 主/次按钮 | `LcTheme.shapes.button` |
| `RADIUS_INSET` | 12dp | 内嵌槽 / 分段器 / 选项格 / 输入框 | `LcTheme.shapes.inset` |
| `RADIUS_SHEET` | 24dp | 底部弹层 | `LcTheme.shapes.sheet` |
| `RADIUS_CHIP` | 999dp | 胶囊 / 徽章 / 导航 | `LcTheme.shapes.pill` |

- Compose 侧 `LcSquircleShape` 直接复用 `SquirclePath`（`ui/squircle/SquirclePath.kt`，L_RATIO=1.528665），与旧 View 版同一套连续曲率算法。
- 其他圆角（如值胶囊 8dp、选项格 16dp）用 `lcShape(radius.dp)` 临时缓存。

### 3.2 阴影

- 组件阴影统一用 `LcTokens.SHADOW_*` 常量（卡片 `SHADOW_CARD_*`、主 CTA `SHADOW_CTA_*`、次级 `SHADOW_SOFT_*`）。
- Compose 用 `Modifier.shadow(elevation, shape, ambientColor, spotColor)`。

---

## 4. 组件体系（`ui/components`）

| 组件 | 用途 | 关键点 |
|---|---|---|
| `LcText` / `LcIcon` | 文字 / 图标 | 默认 L4 正文 + 主文字色；图标走 `painterResource` + Token 着色 |
| `LcPrimaryButton` | 主 CTA | 蓝→天蓝渐变、G2 16dp、按压 0.965 弹簧回弹（`lcPressScale`）、每页最多 1 个 |
| `LcSecondaryButton` | 次按钮 | 卡片底 + 1px 描边、可按需传 `contentColor`（如蓝色） |
| `LcGhostButton` | 轻量文字按钮 | 蓝软底 8dp 圆角、12sp |
| `LcIconButton` / `LcVectorIconButton` | 圆形图标按钮 | 顶栏主题/任务队列/设置、日志页操作 |
| `LcCard` / `LcInset` / `LcDropZone` | 容器 | 阴影+G2 圆角；导入卡虚线描边 |
| `LcChip` / `LcBadge` | 值胶囊 / 状态徽章 | 恒 12sp；徽章四语义 Tone |
| `LcDivider` | 1px 分割线 | `colors.divider` |
| `LcSwitch` / `LcSwitchRow` | 渐变开关 / 开关行 | 46×26、弹簧 BOUNCY、水平拖拽 + 垂直让位 |
| `LcSegmented` | 分段控制器 | 白底轨道 + 浅灰滑块 + 蓝字，滑块弹簧 SNAPPY |
| `LcOptionGrid` | N 格直选 | 选中实心蓝，未选云絮灰 |
| `LcParamRow` | 参数行 | 标题(16) + 值胶囊(12) + i 提示 + 箭头；支持 `enabled` |
| `LcInput` | 输入框 | 12dp G2、云絮底 + 1px 描边、12dp 内边距 |
| `LcSlider` / `LcFloatSlider` | 滑块 | 蓝轨 + 圆形滑块；垂直让位父容器滚动 |
| `LcTrimSeekBar` | 截取区间条 | Canvas 双圆形手柄 + 拖拽/点轨道 |
| `LcCapsuleTabs` | 顶部组内胶囊 tab | 白色胶囊 + 选中滑块 + 文字连续插值 + 拖动跟手/磁性吸附/弹簧 |
| `LcGlassTabBar` | 底部液态玻璃导航 | `com.kyant.backdrop` 原版 `LiquidBottomTabs`（实时采样、折射透镜、拖动跟手、果冻拉伸、弹簧吸附）；API<31 回退静态半透明玻璃 |
| `LcUiHost` | 全局弹层宿主 | `LcUiState`：alert / picker / singleChoice / input / result / showSheet / toast |
| `FfmpegLogHost` | FFmpeg 实时日志弹层 | 81% 屏高、命令区 100dp、进度区、日志自动滚底、复制/取消/完成 |
| `LcSheetFrame` | 底部弹层骨架 | 青龙同款弹簧：展开 `SheetOpen` 230/0.78、收起 `SheetClose` 290/0.73 + 遮罩 ease-out-cubic（面板不做缩放，避免拖动重影）；顶部 120dp 按住拖动（展开位内 1:1、越界向上橡皮筋 12%）、展开/收起途中可按住接住、松手只继承朝目标方向的小幅速度、按住横条加宽变蓝反馈；返回键、IME/导航栏避让、点面板不穿透 |
| `LcLifecycle.LcPersistOnPause` | 草稿持久化钩子 | ON_PAUSE + 离开组合时写 SessionStore |

**新增控件**：
- 必须走 `Lc*` 前缀，放在 `ui/components/`。
- 颜色走 `LcTheme.colors`，字号走 `LcTheme.typography`，圆角走 `LcTheme.shapes` / `lcShape`。
- 可复用行为不要复制多份（如按钮按压统一 `lcPressScale`、弹层统一 `LcSheetFrame`）。

---

## 5. 布局与系统栏

### 5.1 单 Activity + Compose 根布局

```
MainActivity（BaseActivity）
└── setContent { LcTheme { LcAppRoot(activity, uiState) } }
    └── Box
        ├── layerBackdrop 内容层：AnimatedContent 4 大类（视频/音频/命令/元数据）
        │     └── LcGroupContent → Screen（状态由 LcScreenStates 保活）
        ├── LcTopBar（上实下虚：状态栏纯色 + 渐变区标题行 + 组内 LcCapsuleTabs）
        ├── LcGlassTabBar（底部液态玻璃导航，浮在内容之上）
        ├── FfmpegLogHost
        └── LcUiHost
```

独立页面（设置 / 日志 / 批处理任务 / 功能排序 / 音频编辑 / 4 个外部入口）复用 `LcStandaloneScaffold`：
状态栏纯色 + 56dp 标题行（返回/标题/右侧动作）+ 内容区，内部同样提供 `LocalLcUi`、`LocalLcFfmpegLog`、`LocalLcPagePadding`。

### 5.2 系统栏适配规则

| 场景 | 处理 |
|---|---|
| **主界面内容** | `MainActivity.drawsBehindStatusBar=true`；内容从状态栏下方穿过；避让由实测页眉高度 / 悬浮导航顶边得出（`LocalLcPagePadding`），滚动容器只加**内容 padding**、不裁视口（`LcScreenScroll`） |
| **独立页面** | `BaseActivity` edge-to-edge；`BaseActivity.drawsBehindStatusBar=true` 由 `LcStandaloneScaffold` 自己画状态栏实底与顶部避让 |
| **底部导航** | 不随键盘上移；固定在屏幕底部；`navigationBarsPadding` 避让系统栏 |
| **弹层（LcSheetFrame）** | 底部避让 = `max(systemBars.bottom, ime.bottom)`，无 inset 时 40dp 兜底；面板高度上限 92% 屏高；横向 margin 14dp |
| **遮罩** | 根 Box 全屏覆盖（含状态栏区域）；弹层期间系统栏图标切浅色，销毁时按 ThemeManager 恢复 |
| **系统栏图标** | 明暗跟随 `ThemeManager.isDark`（严禁硬编码），`isAppearanceLightStatusBars/NavigationBars` |

**红线**：主界面内容容器不要加底部 padding 压缩视口；滚动页用 `LcScreenScroll`（内部 `verticalScroll` 在 `padding` 之前），让内容从悬浮层下方穿过。

### 5.3 间距约定

| 项 | 值 |
|---|---|
| 页面左右边距 | 16dp |
| 卡片内边距 | 12 / 14 / 16 / 20dp（按信息密度） |
| 区块间 | 8dp |
| 卡片间 | 12dp |
| 组间 | 16dp |
| 弹窗左右边距 | 14dp（不铺满屏） |
| 底部导航 | 高 60dp + 上下 10dp + 导航栏 inset；图标 24dp；文字 caption 12sp |
| 顶部 tab | 高 43dp、innerPad 3dp |

---

## 6. 交互物理感

### 6.1 弹簧规格（`LcSpring`，参数对齐旧 `SpringSpec`）

| 名称 | 参数（stiffness / dampingRatio） | 用途 |
|---|---|---|
| `Snappy` | 900 / 0.82 | 分段滑块、轻量状态切换 |
| `SheetOpen` | 230 / 0.78 | 底部弹层展开与回弹归位（对齐青龙实测曲线，约 2.5% 轻过冲、长缓收尾） |
| `SheetClose` | 290 / 0.73 | 底部弹层收起（对齐青龙实测曲线，起步利落约 190ms） |
| `Bouncy` | 520 / 0.62 | 开关滑动、按钮回弹 |
| `Gentle` | 300 / 0.90 | 淡入、位移微调 |
| `Press` | 1400 / 0.70 | 按钮按压收缩 |
| `Tab` | 300 / 0.74 | 顶部胶囊 tab 滑块（约 3% 过冲） |

### 6.2 触摸交互契约

| 场景 | 行为 |
|---|---|
| 按钮按压 | `lcPressScale`：按下 0.965（PRESS）→ 抬起 1.0（BOUNCY） |
| 弹层点面板内 | 不关闭（面板 `clickable` 消费点击） |
| 弹层点遮罩空白 | 关闭（可取消时） |
| 弹层按住顶部 120dp 拖动 | 展开位内 1:1 跟手；向上越界走渐近橡皮筋（上限约 12% 行程）；展开/收起途中按住可立即接住面板（保留当前位置）；松手继承最近 90ms 速度并限幅（±2800dp/s），向下甩 >560dp/s 或位移 >0.35 收起，其余用 `Sheet` 弹簧归位；按住拖动时指示条 36→46dp、变主色 `colors.blue`、scaleY 1.25 |
| 顶部胶囊 tab | 水平拖动跟手（磁性吸附 <0.18 格）+ 松手按速度跨项 + `Tab` 弹簧归位；垂直滑动让父容器滚动 |
| 开关 / 滑块 | 水平拖拽；垂直方向超 slop 不消费事件，让父容器滚动 |
| 底部液态玻璃导航 | 原版 `LiquidBottomTabs`：拖动跟手、果冻拉伸、弹簧吸附、选中胶囊放大镜折射 |
| 列表拖拽排序（功能排序） | 长按拖动，跨半项高度即换位（状态列表按 id key） |

### 6.3 主题切换动画（应用内可打断）

- 主题为**应用内状态**：`ThemeManager.darkState`（Compose `MutableState<Boolean>`）驱动 `LcColors` 动态换色，切换主题**不重建 Activity**；仅冷启动时由 `StreamClipApp` 按保存模式应用一次系统夜间资源。
- 圆形揭示由根层 `LcThemeReveal` 实现：切换前用 `PixelCopy` 抓当前窗口快照作为圆外旧主题底，圆内是实时新主题界面，整屏椭圆裁剪（含状态栏与小白条/手势条后方）。
- 动画用 `Animatable` + **丝滑缓出**（550ms，`CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)`，ease-out-cubic，从按钮位置自然放大、无首帧猛撑）驱动半径：每次新揭示以独立 `Animatable(0f)` 起步；展开途中再次点击主题按钮会翻转目标（`revealTargetLive`），圆从当前进度反向收缩/再次展开并按剩余距离等比缩短时长（最短 110ms），实现**可打断**；到达边界后 `ThemeManager.settleReveal` 结算最终主题与系统栏图标明暗。
- 揭示期间系统栏图标沿用圆外旧主题明暗，结算后切到最终主题；无实色条遮挡系统栏区域。
- 禁止 `ViewAnimationUtils.createCircularReveal`（与 Compose 硬件渲染层叠加会花屏）、禁止纯色遮罩、禁止反射替换 `LayoutInflater.mFactory2`。

---

## 7. 弹窗体系

### 7.1 统一入口 `LocalLcUi.current`（`LcUiState`）

| 能力 | API | 形态 |
|---|---|---|
| 文本弹窗 | `ui.alert(title, message, positive, negative, onPositive, onNegative, cancelable, dismissOnPositive)` | 底部弹簧面板：标题(20sp) + 可滚动正文（≤55% 屏高）+ 左次右主按钮 |
| 参数选择 | `ui.picker(title, options, selectedIndex, onPick)` | 标题(16sp) + 可滚动选项列表（16dp 圆角，选中蓝软底蓝字，≤55% 屏高） |
| 单选列表 | `ui.singleChoice(title, items, selectedIndex, onSelect)` | 标题(20sp) + 单选圆点行 54dp |
| 输入弹窗 | `ui.input(title, initialText, hint, positive, negative, errorMessage, validate, onConfirm)` | 校验不通过时内联报错不关闭 |
| 处理完成 | `ui.result(title, fileName, filePath, closeLabel, actions)` | 2×2 操作网格 + 关闭 |
| 富内容弹层 | `ui.showSheet { ... }` / `ui.dismissSheet()` | 帮助 / 关于 / 捐赠 / 开源许可 |
| 轻提示 | `ui.toast(message, iconRes)` | 底部胶囊（导航上方 108dp），2 秒自动消失 |
| FFmpeg 日志 | `LocalLcFfmpegLog.current.show(...)` + 根层 `LcFfmpegLogHost` | 切 tab 不中断任务与日志显示 |

### 7.2 规则

- **禁止**使用 `AlertDialog` / `Toast.makeText` / `Dialog` 等系统弹窗。
- 同一类弹层同一时刻只保留一个（新请求顶替旧弹层，`key(spec.id)` 重建）。
- 弹层挂在根 Box 最上层（覆盖状态栏 / 导航栏），不走 `Window`。
- 退出时先动画再 `onHidden` 清理状态；`LcSheetFrame` 消费面板内点击，避免穿透关闭。
- 长内容内部 `verticalScroll` 并限高，避免面板撑满屏。

---

## 8. 中文文案

- 全部 UI 文案用简体中文；Compose 一律 `stringResource(R.string.*)` / `context.getString(...)`。
- `checkI18n` 守卫：中英 `strings.xml` 键集合一致；Kotlin 文件字符串字面量禁中文（注释除外，白名单仅 `LogCollector.kt`）。
- 单位加空格：`12.5 Mbps`、`1200 MB`、`4K`；软件名统一 StreamClip。
- 避免营销话术（"秒杀"、"逆天"）。

---

## 9. 同步上游代码时的检查清单

> 同步流程与文件分级见 [UPSTREAM_SYNC_GUIDE.md](UPSTREAM_SYNC_GUIDE.md)。

- [ ] 颜色是否走 `LcTheme.colors`（`@color/lc_*`）？（`Color(0x...)` → 拦截）
- [ ] 字号是否走 `LcTheme.typography`（只允许 24/20/18/16/12）？（`.sp` 数字字面量 → 拦截）
- [ ] 弹窗 / Toast 是否走 `LocalLcUi` / `LcFfmpegLog`？（`AlertDialog`/`Toast` → 替换）
- [ ] 圆角是否走 `LcTheme.shapes` / `lcShape`？
- [ ] 中文文案是否走 `stringResource` + 补齐 `values-en`？
- [ ] 按钮是否走 `LcPrimaryButton/LcSecondaryButton/LcGhostButton`（按压弹簧）？
- [ ] 系统栏 / 底部避让是否符合第 5 节？（内容裁视口 → 修）
- [ ] 是否引入了第二字重字体？（→ 删除）
- [ ] 状态是否放在 `ui/state/*State` 由 `LcScreenStates` 保活，避免切 tab 丢失？

---

## 10. 教训（避免重蹈覆辙）

| 坑 | 教训 |
|---|---|
| 弹层返回键失效 | Compose 弹层没有独立 Window，必须 `BackHandler` 拦截返回关闭而非退出页面 |
| 弹层面板点空白穿透关闭 | 面板必须消费点击（`clickable` 无涟漪）防止事件落到遮罩 |
| 滚动页视口被裁 | `LcScreenScroll` 先 `verticalScroll` 后 `padding`；主界面内容不做底部 padding 压缩 |
| 底部导航被键盘顶起 | 导航避让只看 `navigationBars`，不要用 `ime`；`LcSheetFrame` 才取 `max(bars, ime)` |
| 弹层首帧闪现 | 初始 `frac=1f`（面板在屏幕外），进入动画从 1→0；高度未知时用屏高兜底 |
| Restricted suspending 报错 | `awaitEachGesture` 内不能直接 `suspend` 调 `Animatable.snapTo/stop`，用 `scope.launch {}` |
| 开关双触发 | Compose 控件由外部 `checked` 状态单向驱动，手势内只在抬起/松手时回调一次 |
| 切 tab 状态丢失 | 页面状态放 `ui/state` 并 `remember` 在 `LcAppRoot`；页面通过 `remember` 组合重建后从状态类恢复 |
| 切 tab 时协程被取消 | 长任务用状态类里的 `scope`（不要用 `rememberCoroutineScope`），状态类在根 dispose 时统一 cancel |
| 硬编码中文 | 一律走资源；`checkI18n` 会中断构建 |
| ProGuard 整包 keep | 不要 `-keep class androidx.** { *; }`，Compose 自带 consumer rules |
| 主题切换按钮无响应 | `ThemeManager.isDark` 读传入 Context 配置；重建前 `themeSwitching` 防连点，`onResume` 复位 |
| 底部导航实时采样发黑 | 根背景必须先 `drawRect(page)` 再 `drawContent()` 注册到 `layerBackdrop` |

---

## 11. 文件位置速查

| 内容 | 路径 |
|---|---|
| 颜色 Token | `app/src/main/res/values/colors.xml` + `values-night/colors.xml` |
| 字号 Token | `app/src/main/res/values/dimens.xml` |
| Compose 主题（颜色/字体/形状） | `ui/theme/LcTheme.kt` |
| 弹簧规格 | `ui/theme/LcSpring.kt` |
| 液态玻璃导航 | `ui/glass/LcGlassTabBar.kt` + `com/kyant/backdrop/**` |
| 通用组件 | `ui/components/**` |
| 主界面根 | `ui/app/LcAppRoot.kt` / `LcTopBar.kt` / `LcScreenLayout.kt` |
| 独立页外壳 | `ui/app/LcStandaloneScaffold.kt` |
| 功能页 | `ui/screens/**`（video / audio / command / metadata / settings / log / audioeditor） |
| 页面状态 | `ui/state/**`（`LcScreenStates` 保活 + SessionStore 草稿） |
| 系统栏 / 主题揭示 | `BaseActivity.kt` / `util/ThemeManager.kt` |
| 构建守卫 | `app/build.gradle.kts`（`checkI18n` / `checkTypography` / `checkColors`） |
| 旧设计文档/迁移方案 | `COMPOSE_MIGRATION_PLAN.md` |
