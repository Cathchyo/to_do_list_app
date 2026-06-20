# 桌面小组件美化 — 设计文档

日期：2026-06-20
范围：仅桌面小组件外观（`TodoWidget.kt` 及其资源）
对应子项：A（滑动手势为子项 B，已完成）

## 背景与动机

当前小组件（Glance）外观粗糙：纯黑文字、写死浅色背景（`#F8FFFFFF`）、无深色模式、勾选框是 `☐` 文字符号、间距随意、无视觉层级。用户反馈「太丑」，要美化。

交互在前序讨论已定：**小组件只点勾选框完成，删除留在 App**（小组件无法做滑动手势，属平台限制）。本子项**只改外观，不改交互逻辑**。

## 目标

- 采用 **Material You 动态取色**：用 `GlanceTheme` 包裹，颜色全部取 `GlanceTheme.colors.*`；Android 12+ 跟随系统壁纸主题并自动深/浅色，低版本回退到 Material3 默认配色。
- 建立清晰排版层级：标题 + 数字徽章、扁平任务行 + 圆形勾选框、次要信息弱化。
- 用矢量圆形勾选框替换 `☐` 文字符号。

## 非目标

- 不改完成/删除的交互语义（完成仍是点勾选框 → `toggleDone` → 从列表移除；删除仍只在 App 内）。
- 不在小组件做滑动、长按、删除按钮（平台限制 / 已定）。
- 不改 App 内界面、不改数据层、不改 `ToggleTaskAction` 的行为（仅其触发处图标变化）。
- 不做小组件配置界面、不做主题切换设置。

## 约束（Glance / RemoteViews 能力边界）

- 可用：`ColorProvider`/`GlanceTheme.colors`、文字字号字重、padding、`GlanceModifier.background(colorProvider)`、`cornerRadius(dp)`（实际 API 31+ 生效，低版本忽略为直角，可接受）、`Image` + `ColorFilter.tint(colorProvider)`、Row/Column/Box/Spacer。
- 不可用：自定义字体、Compose 渐变/阴影、动画、`AnnotatedString` 富文本（同一 `Text` 不能混色 → 数字徽章用独立组件）。
- 依赖：项目已含 `androidx.glance.appwidget` 与 `androidx.glance.material3`，无需新增依赖。

## 外观设计

```
┌─────────────────────────────┐
│  待办            ( 3 )       │  ← 标题(onBackground,粗) + 数字胶囊
│                             │
│   ◯  买牛奶                  │  ← 空心圆(primary,点=完成) + 标题(onSurface)
│   ◯  写周报                  │
│   ◯  预约牙医                │
│   还有 2 项…                 │  ← onSurfaceVariant,小字
└─────────────────────────────┘
背景 colors.background，圆角 16dp，内边距 12dp；深浅色随系统
```

**整体容器**
- 根 `Column`：`fillMaxSize().background(GlanceTheme.colors.background).cornerRadius(16.dp).padding(12.dp)`。
- 整个根容器仍可点进 App（`actionStartActivity<MainActivity>()`），行内的勾选框 clickable 覆盖它。

**标题行**（Row，`fillMaxWidth`，垂直居中）
- 左：`Text("待办")`，`GlanceTheme.colors.onBackground`，约 16sp、`FontWeight.Bold`，`defaultWeight()` 占满左侧、点按进 App。
- 右：**数字徽章**——仅当 `pending` 非空时显示：一个 `Box`，`background(GlanceTheme.colors.primaryContainer).cornerRadius(12.dp)`，内 `padding(horizontal=8dp, vertical=2dp)`，`Text(pending.size.toString())` 用 `colors.onPrimaryContainer`、约 13sp、`FontWeight.Medium`。
- 标题行与下方列表间留 `Spacer(height = 8.dp)`。

**任务行**（每个 `shown` 任务，扁平行，Row，`fillMaxWidth`，垂直居中，行间 `Spacer(height = 8.dp)` 或 `padding(vertical=...)`）
- 勾选框：`Image(ImageProvider(R.drawable.ic_check_circle_outline), contentDescription = "完成", colorFilter = ColorFilter.tint(GlanceTheme.colors.primary))`，尺寸约 22dp，外层 `clickable(actionRunCallback<ToggleTaskAction>(actionParametersOf(taskIdKey to task.id)))`，右侧 `padding(end=12dp)`、上下 `padding(vertical=6dp)` 撑大触控区。
- 标题：`Text(task.title)`，`colors.onSurface`，约 15sp，`maxLines = 1`，`defaultWeight()`，`clickable(actionStartActivity<MainActivity>())`。

**溢出提示**：`remaining > 0` 时 `Text("还有 $remaining 项…")`，`colors.onSurfaceVariant`，约 13sp，`padding(top=6dp)`，点按进 App。

**空态**：`shown.isEmpty()` 时 `Text("暂无待办 🎉")`，`colors.onSurfaceVariant`，约 15sp，`padding(top=8dp)`。

## 新增资源

- `app/src/main/res/drawable/ic_check_circle_outline.xml`：一个空心圆矢量（24dp viewport、stroke 风格的环，或 Material「radio_button_unchecked」同款轮廓）。颜色不写死，靠 `ColorFilter.tint` 上色。

## 数据流

不变：`provideGlance` 中 `repository.getTasks().filter { !it.isDone }`，`take(MAX_ROWS)`，`remaining = pending.size - shown.size`。仅 `provideContent { }` 内的 UI 重写为上述外观，并在最外层包 `GlanceTheme { }`。

`MAX_ROWS` 维持 6（如视觉上偏挤可在实现时微调，但非本设计重点）。

## 深色模式 / 动态色

- `GlanceTheme { content }`（无参）默认在 Android 12+ 使用系统动态色、并按系统深浅色切换；低版本使用 Glance 内置的 Material3 默认配色。无需手写两套色值。
- 移除对 `Color.Black/Gray` 与 `R.drawable.widget_bg` 的硬编码依赖（`widget_bg.xml` 可保留作 `previewImage` 或一并更新；预览图非关键）。

## 边界情况

- **低于 API 31**：无动态色 → 用默认 M3 配色；`cornerRadius` 忽略 → 直角背景，可接受。
- **长标题**：`maxLines = 1` + 单行，超出由 Glance 截断（小组件无省略号富控制，截断即可）。
- **空列表**：显示空态文案，不显示数字徽章。
- **深色壁纸**：`onBackground/onSurface` 自动为浅色，保证对比度。

## 测试策略

- 小组件渲染无法 JVM 单测；本子项以**真机手测**为准：
  - 浅色/深色系统主题下各看一遍：背景、文字、勾选框、徽章对比度正常。
  - 点勾选框 → 任务完成并从小组件消失（沿用现有逻辑回归）。
  - 点标题 / 标题行 / 「还有 N 项」/ 空白 → 打开 App。
  - 任务数 > 6 时显示「还有 N 项…」；为空时显示空态、无徽章。
  - 调整小组件尺寸（resizeMode）不崩、布局正常。
- 现有单元测试（数据层/VM）应保持全绿（本子项不碰逻辑）。

## 执行注意

- 分支 `feat/task-editor-overlay` 上继续提交，不 push。
- 构建/装机：`GRADLE_USER_HOME=/c/GradleHome` + `JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"`。
- 小组件改动需重新添加/刷新桌面小组件才能看到效果（卸载重装或长按移除再添加）。
