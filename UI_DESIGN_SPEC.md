# StreamClip UI 设计架构规则

> **用途**：新增功能、同步上游代码时**必须遵守**的契约。
> **风格**：中文 + 单字重 + 四档字号 + Token 化配色 + 弹簧物理交互。
> **禁止**：自行引入新字号、新配色、新组件形态、英文 UI 文案。

---

## 1. 色彩系统（Token）

### 1.1 颜色一律通过 `lc_*` Token 获取，禁止写死

```kotlin
// ✅ 正确
view.setTextColor(context.lc(R.color.lc_ink_primary))
drawable.fillColor = context.lc(R.color.lc_card)

// ❌ 错误：写死颜色导致另一套主题下隐形
view.setTextColor(Color.WHITE)
```

### 1.2 核心 Token（浅色 / 深色自动切换）

| Token | 浅色 | 深色 | 用途 |
|---|---|---|---|
| `lc_canvas` | `#F7F7F7` | `#12151B` | 页面背景 |
| `lc_card` | `#FFFFFF` | `#1B2029` | 卡片 / 弹窗面板 |
| `lc_inset` | `#E7EBEF` | `#2A2E36` | 分隔 / 凹陷区 |
| `lc_ink_primary` | `#0F172A` | `#F1F5F9` | 主文字 |
| `lc_ink_secondary` | `#5B6472` | `#AEB6C2` | 副标题 / 图标 |
| `lc_ink_muted` | `#8A93A3` | `#697180` | 提示 / 辅助 |
| `lc_blue` | `#2D6CFF` | `#3B82F6` | 选中 / 主色 |
| `lc_blue_soft` | `#EEF4FF` | `#182234` | 选中底 |
| `lc_border` | `#D6DCE2` | `#2A2E36` | 分割线 / 描边 |
| `lc_scrim` | `#400F172A` | `#99000000` | 弹窗遮罩 |

### 1.3 强调色按语义映射（不是按彩虹枚举）

| 语义 | Token | 典型场景 |
|---|---|---|
| 成功 / 选中 | `lc_blue` | 主开关、选中项、主按钮 |
| 警告 / 高负载 | `lc_amber` | GPU 显存 >90%、繁忙 |
| 错误 / 限速 | `lc_rose` | 失败、限购 |
| 中性 | `lc_ink_*` | 正文、禁用 |

---

## 2. 字体系统

### 2.1 四档字号，相邻至少差 4sp

| 层级 | 字号 | 用途 | 样式类 |
|---|---|---|---|
| **L1** | 24sp | 页面大标题 | `Text.Lc.Title` |
| **L2** | 18sp | 卡片标题、按钮、数值 | `Text.Lc.Section` |
| **L4** | 16sp | 顶部 tab、正文、参数行 | `Text.Lc.Body` |
| **L5** | 12sp | 辅助说明、值胶囊、徽标、导航文字 | `Text.Lc.BodySecondary` / `Text.Lc.Subtitle` |

**规则**：
- 新增文案必须归入这四档之一，**禁止出现 13/15/17/20 这类中间值**。
- 左右并排时，左（标题）与右（值）必须相差 ≥4sp（如 16 / 12）。
- 用样式类（`style="@style/Text.Lc.Body"`），**不要在布局里写 `android:textSize`**。

### 2.2 单字重 700

- 全项目**只有 MiSans Demibold**（`res/font/misans_demibold.ttf`）。
- `font_misans.xml` 把 400 / 500 / 700 全部映射到 demibold。
- **禁止**引入第二个字重文件（已清理 regular/medium）。
- 层级只靠**字号 + 颜色**，不靠字重。

---

## 3. 圆角与阴影

### 3.1 G2 圆角（`LcTokens`）

| 常量 | 值 | 用途 |
|---|---|---|
| `RADIUS_CARD` | 12dp | 卡片 |
| `RADIUS_SHEET` | 24dp | 弹窗面板 |
| `RADIUS_PILL` | 999dp | 胶囊（按钮、滑块、值胶囊） |

```kotlin
view.applySquircle(radius = LcTokens.RADIUS_CARD.dp, fillColor = ...)
```

### 3.2 阴影

- `shadowBlur = 12~22f.dp`、`shadowDy = 4~6f.dp`、`shadowColor = 0x33000000`。
- 只在"需要浮起"的元素上用（卡片可选、弹窗面板、悬浮导航、Toast）。

### 3.3 裁剪

- 圆角容器加 `clipToOutline = true`（配合 `applySquircle` 的 `outlineProvider`）。
- **必须成对**：`clipToOutline` 依赖 `applySquircle` 设置的 outline，缺一不可。

---

## 4. 组件体系

| 组件 | 用途 | 关键点 |
|---|---|---|
| `LcPrimaryButton` | 主 CTA | 渐变蓝，按压 0.965 + 弹簧回弹 |
| `LcSecondaryButton` | 次按钮 | 灰底、变色强调 |
| `LcGhostButton` | 文字按钮 | 无底、点击处水波纹 |
| `LcCard` | 卡片 | `clipToOutline` + G2 |
| `LcInset` | 凹陷卡 | 同上 |
| `LcParamRow` | 键值行 | 标题(16sp) + 值胶囊(12sp) + 箭头 |
| `LcSwitchRow` | 开关行 | 标题 + 副标题 + `LcSwitch` |
| `LcSegmented` | 分段 | 选中态填充 |
| `LcChip` | 值胶囊 | **恒 12sp**，辅助信息 |
| `LcBadge` | 徽标 | 12sp，四语义 Tone |
| `LcCapsuleNav` | 顶部 tab + 底部导航 | 同一组件，两种形态 |

**新增控件**：
- 必须走 `Lc*` 前缀 + `lc*` 自定义属性（`values/attrs.xml`）。
- 字号必须是四档之一。
- 配色必须走 Token。

---

## 5. 布局与系统栏

### 5.1 单 Activity 架构

```
MainActivity
└── Fragment（共 8 个，按底部导航组）
```

禁止再造 Activity。

### 5.2 系统栏适配规则

| 场景 | 处理 |
|---|---|
| **页面内容（一般页面）** | `BaseActivity` 给 `content` 加 `systemBars` padding（**不含 IME**） |
| **页面内容（主界面）** | `MainActivity` 覆写 `drawsBehindStatusBar = true`，顶部 padding 归 0；内容从状态栏下方穿过，由悬浮顶栏淡出 |
| **底部导航** | 不随键盘上移；固定在屏幕底部 |
| **弹窗（SpringSheet）** | 用 `max(systemBars, ime)` bottom margin；input 时上移到键盘上方 |
| **遮罩 / scrim** | 挂 `decorView`（不是 `content`），才能覆盖状态栏 |

**红线**：
```kotlin
// ❌ 错误：content 把 IME 高度算进 padding → 导航被键盘顶上去
basePadding.bottom + maxOf(bars.bottom, ime.bottom)

// ✅ 正确
basePadding.bottom + bars.bottom
```

### 5.3 间距约定

| 项 | 值 |
|---|---|
| 卡片内边距 | 16dp |
| 区块间 | 8dp |
| 组间 | 12dp |
| 弹窗左右边距 | 14dp（不铺满屏） |
| 底部导航 | 高 60dp、底部 margin 跟随系统栏动态计算（`MainActivity#applyNavWindowInsets`）、图标↔文字 gap 4dp |
| 顶部 tab | 高 55dp、innerPad 3dp |

### 5.4 悬浮避让（顶部 + 底部，同一套机制）

**通用规则**

- 页面容器**不做**上下 padding，内容一路画到屏幕边（含状态栏、手势条区域）。
- 只有**滚动容器**加避让 padding 且 `clipToPadding = false`：滚动途中内容从悬浮层下方穿过，滚到最末才停在悬浮层外侧。
- 避让值由组件**实测**悬浮层在屏幕上的位置得出，不是常量；手势 / 三键 / 分屏 / 折叠屏自动正确。
- 新增页面**不要手写** `paddingTop` / `paddingBottom` 避让：`GroupPagerFragment` 已通过 Fragment 生命周期回调统一套用。

**底部（`FloatingNavInset`）**

- 值 = `页面底边 - 导航顶边 + 10dp`。
- 导航底边距由 `MainActivity#applyNavWindowInsets` 按 `navigationBars` 动态设置（手势 26dp 下限 / 三键 = 6dp + 系统栏）。

**顶部（`FloatingHeaderInset`）—— 上实下虚**

- 顶栏分两段：`headerStatusBg`（状态栏，**纯色 100% 不透明**）+ 渐变区 `bg_header_fade`（标题行 + tab，从实到虚）。
- 渐变三段：`lc_canvas` → `lc_canvas_fade_mid`（约 70%）→ `lc_canvas_fade`（0%）。
  终点必须用与 `lc_canvas` **同色**的透明值，不能用 `@android:color/transparent`（透明黑会让浅色主题拖出灰边）。
- 状态栏整段全实是为了保证状态栏图标在任何内容滚过时都可读；标题行与 tab 才开始透出内容。
- 避让值 = `headerBar 底边 - 页面顶边 + 10dp`（含渐变区），第一张卡片停在完全透明处，静止时不发虚。
- 顶栏高度变化（状态栏高度、标题行换行）由 `MainActivity` 的 `OnLayoutChangeListener` 触发全页重算。

**顶部 tab 的归属（重要）**

- 组内 tab 已上提到 `MainActivity` 的悬浮顶栏（`activity_main` 的 `headerTabStrip`），
  由 `GroupPagerAdapter.groupAt()` + `GroupTabHost` 接口与各 `GroupPagerFragment` 通信。
- **不能**把 tab 放回 `fragment_group_pager.xml` 占位：那样它会被悬浮顶栏整个盖住（历史踩坑）。

---

## 6. 交互物理感

### 6.1 弹簧规格（`SpringSpec`）

| 名称 | 用途 |
|---|---|
| `SNAPPY` | 轻切换（不回弹） |
| `BOUNCY` | 默认切换（轻微过冲） |
| `PRESS` | 按压 |

### 6.2 触摸交互契约

| 场景 | 行为 |
|---|---|
| 弹窗点面板内 | **不关闭**（`panel.isClickable = true` 防穿透） |
| 弹窗点遮罩空白 | 关闭（`scrim.setOnClickListener`） |
| 弹窗按住标题下拉 | 跟手 + 松手归位 / 关闭 |
| 导航拖拽 | 滑块跟手（磁性吸附 <0.18 格）+ 大胶囊 6dp 跟随 + 回中弹簧 |
| 按钮按压 | `scale(0.965)` → `BOUNCY` 回弹 |
| 开关 | 点击切换 + **水平拖拽**；垂直方向让回父容器滚动 |

**红线**：
- 自定义 View 一旦消费 `DOWN`，必须自己处理「垂直方向让位」（`requestDisallowInterceptTouchEvent`），否则整页滑不动。
- 位移/形变用 **View 属性**（`translationX`），不要 `canvas.translate`（会被裁剪）。
- 切换 tab / 弹窗时**不得改变 ViewPager 的 currentItem**（单向数据流）。

### 6.3 主题切换动画

- **形态**：`setDefaultNightMode` 重建 Activity 后，新界面从点击的按钮位置圆形展开
  （`ViewAnimationUtils.createCircularReveal`，420ms，`fast_out_slow_in`）。
  展开的是**真实新界面**，所以能看到内容。
- **单向**：不做反向收回。`themeSwitching` 标记挡住重建前的连点，**播完才能再点**。
- **实现**：起点由 `ThemeManager.rememberRevealOrigin()` 记录 → `toggle()` 重建 →
  `BaseActivity` 在 `doOnPreDraw` 里播放；`decor` 先置 `INVISIBLE`，并有 600ms 兜底恢复可见。
- **禁止**：纯色遮罩（圆内看不到新界面，观感像色块）、
  反射替换 `LayoutInflater.mFactory2` 做运行时换肤（不崩溃但会让顶栏按钮**彻底失去触摸**）。

---

## 7. 弹窗体系

### 7.1 三种弹窗

| 组件 | 用途 | 入口 API |
|---|---|---|
| `LcAlert` | 文本 / 自定义 / 单选 | `show()` / `showCustom()` / `showSingleChoice()` |
| `SpringSheet` | 长内容 / 输入框 | 通过 `LcAlert.showCustom` 调用 |
| `LcToast` | 轻提示 | `LcToast.show(context, msg)` |

### 7.2 规则

- **禁止**使用 `AlertDialog` / `Toast.makeText`（系统弹窗不跟随主题、不支持物理交互）。
- 弹窗挂 `window.decorView`（不是 `android.R.id.content`）。
- 关闭后必须 `removeView`（否则堆叠导致假死）。
- 长文本用 `ScrollView` 包裹 + 限高（45~55% 屏高）。
- 输入框场景用 `dismissOnPositive = false` + `setOnPositiveClick` 拦截。

```kotlin
// ✅ 标准用法
LcAlert.show(
    context = this,
    title = "...",
    message = "...",
    positive = "确定",
    negative = "取消",
    onPositive = { ... }
)
```

---

## 8. 中文文案

- 全部 UI 文案用简体中文。
- 单位加空格：`12.5 Mbps`、`1200 MB`、`4K`。
- 软件名统一 StreamClip（不加引号）。
- 避免营销话术（"秒杀"、"逆天"）。

---

## 9. 同步上游代码时的检查清单

> 完整的同步流程（文件分级 A/B/C/D、路径原样清单、取上游方式、已知踩坑）见 [UPSTREAM_SYNC_GUIDE.md](UPSTREAM_SYNC_GUIDE.md)。
> 本节只列**视觉契约**层面的核对项。

同步外部仓库 / 拉取新功能时，**逐项核对**：

- [ ] 字号是否属于 {24, 18, 16, 12}？（发现 13/15/17/20 → 改到最近档）
- [ ] 颜色是否走 `lc_*` Token？（写死 → 改 Token）
- [ ] 弹窗是否用 `LcAlert`/`SpringSheet`？（`AlertDialog`/`Toast` → 替换）
- [ ] 圆角是否走 `LcTokens`？
- [ ] 自定义 View 是否有 `lc*` attrs？（硬编码尺寸 → 提为属性）
- [ ] 系统栏适配是否符合 5.2 表？（导航随键盘 → 修）
- [ ] 是否引入了第二字重字体？（→ 删除）
- [ ] 中文文案是否符合第 8 节？
- [ ] 交互是否是"弹簧 + 水波纹"？（`PressEffect`/`EnterEffect` → 用 `LcButtonBase`）
- [ ] 触摸是否有垂直让位（第 6.2 节红线）？

---

## 10. 教训（避免重蹈覆辙）

| 坑 | 教训 |
|---|---|
| canvas 平移滑块被裁 | **位移类效果用 View 属性**，canvas.translate 会被 bounds 裁剪 |
| ScrollView 子 View 崩溃 | **换父容器必须换 LayoutParams 类型** |
| 批量改字号误伤 | **按语义分类核对**：标题 L2、值 L5、徽标 L5 |
| ProGuard 整包 keep | **不要 `-keep class androidx.** { *; }`**，R8 自带 consumer rules |
| 弹窗关闭只设 GONE | **必须 removeView**，否则堆叠假死 |
| 切主题 ViewPager 跳项 | **禁止改动 currentItem**，单向数据流 |
| 开关双触发 toggle | View clickable 时不要手动 `performClick()` |

---

## 11. 文件位置速查

| 内容 | 路径 |
|---|---|
| 颜色 Token | `res/values/colors.xml` + `res/values-night/colors.xml` |
| 字体样式 | `res/values/themes.xml`（`Text.Lc.*`） |
| 圆角常量 | `ui/squircle/SquircleExt.kt`（`LcTokens`） |
| 弹窗 | `ui/LcAlert.kt` / `ui/spring/SpringSheet.kt` / `ui/LcToast.kt` |
| 按钮 | `ui/widget/LcButton.kt` |
| 导航 | `ui/widget/LcCapsuleNav.kt` |
| 系统栏 | `BaseActivity.kt` |
| 设计预览 | `ui-preview.html` |
