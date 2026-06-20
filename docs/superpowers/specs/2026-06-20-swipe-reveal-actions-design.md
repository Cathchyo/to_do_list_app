# App 内左右滑动手势重做 — 设计文档

日期：2026-06-20
范围：仅「待办列表 / 已完成列表」行的左右滑动交互（`SwipeableTaskRow`）
对应子项：B（小组件相关为独立子项 A，另行设计）

## 背景与动机

当前 `SwipeableTaskRow` 用 `AnchoredDraggableState` + 双锚点（Resting / Left=-40%宽 / Right=+40%宽）：拖过「锚点距离的一半」（约屏宽 20%）就**自动触发**完成/删除并回弹。问题：

- 太灵敏，轻轻一拖就误触发完成或删除。
- 是「吸附跳到锚点」的两段跳，不跟手。

用户希望改成**市面成熟 App 的 iOS 露按钮模式**：轻滑露出动作按钮、点按钮确认；不想点就一路滑到底直接提交。消除误触、更可控。

## 目标

- 左右滑改为「露按钮 + 点确认 + 全滑直提交」三档模型（见下）。
- 行跟手指移动，无吸附跳变。
- 待办页与已完成页一致（镜像）。
- 不破坏现有：标题点击进编辑/展开、长按复制、删除撤销 Snackbar、编辑浮层期间禁用滑动。

## 非目标

- 不做一侧多动作的分级滑动（Todoist 式）——每方向只有一个动作，YAGNI。
- 不引入第三方滑动库（如 SwipeableActionsBox）——用现有 Compose Foundation 手写。
- 不改小组件（属子项 A）、不改数据模型、不改编辑浮层逻辑。

## 交互模型

每行可左右拖，行跟手指移动，后面露出动作按钮。**松手时按拖动距离落到三档：**

| 松手时拖动距离 | 结果 |
|---|---|
| 小（< 约半个按钮宽） | 弹回原位，无动作 |
| 中（约按钮宽 ~ 屏宽一半） | **停在「露按钮」状态（peek）**，等待点按钮确认 |
| 大（> 约 55–60% 宽）或快速甩动 | **直接提交动作**，行滑出 |

方向与按钮：
- **右滑** → 行右移，左侧露**绿色「完成」**按钮（✓ 图标在上、「完成」文字在下）。
- **左滑** → 行左移，右侧露**红色「删除」**按钮（✗ 图标在上、「删除」文字在下）。
- 按钮宽约 **80dp**，高度撑满行高，图标 + 文字纵向居中。

peek 打开后的操作：
- **点按钮** → 执行该动作。
- **点标题/正文**（行处于打开态时）→ 收起回原位（**不**进入编辑）。
- **滚动列表** → 收起。
- **再次滑动 / 滑回** → 收起或切换方向。

**一次只开一行**：打开某行时，已打开的其它行自动收起。

## 已完成页（镜像）

同一模型，仅标签/动作不同：
- **右滑** → 左侧露**「恢复」**按钮（↩︎ 图标 + 「恢复」），点击 = `toggle` 移回待办页。
- **左滑** → 右侧露**红色「删除」**按钮，点击 = 删除。

## 视觉布局

```
原位：
┌──────────────────────────────┐
│  买牛奶                        │
└──────────────────────────────┘

右滑露「完成」：              左滑露「删除」：
┌──────┬───────────────┐     ┌───────────────┬──────┐
│  ✓   │ 买牛奶         │     │ 买牛奶         │  ✗   │
│ 完成 │               │     │               │ 删除 │
└──────┴───────────────┘     └───────────────┴──────┘
```

- 完成按钮底色 `0xFF388E3C`（绿，沿用现有），删除 `0xFFD32F2F`（红，沿用现有），按钮文字/图标白色。
- 按钮始终铺在行下层；行内容（可拖层）盖在其上，靠 `offset` 跟手位移露出按钮。

## 组件架构

改写 `SwipeableTaskRow`（`TaskListScreen.kt`），核心仍用 `AnchoredDraggableState`，但改为 **5 锚点**：

```
DeleteCommit(-rowWidth) · DeleteReveal(-buttonWidthPx) · Rest(0) · CompleteReveal(+buttonWidthPx) · CompleteCommit(+rowWidth)
```

（offset 约定：正 = 行右移露左侧「完成」；负 = 行左移露右侧「删除」。）

- `positionalThreshold = { d -> d * 0.5f }`：拖动需越过相邻锚点间距的一半才落到下一档。于是：小拖→Rest，中拖→Reveal（peek），大拖→Commit；配合 `velocityThreshold` 让快速甩动直接到 Commit。
- 锚点在尺寸已知后用 `updateAnchors` 设置（需 `rowWidth` 与 `buttonWidthPx`）。
- `LaunchedEffect(state.settledValue)`（落定值）触发：
  - `CompleteCommit` → `onComplete()`；`DeleteCommit` → `onDelete()`。
  - `CompleteReveal` / `DeleteReveal` → 标记本行为「打开」（上报 `onOpened(taskId)`）。
  - `Rest` → 标记关闭。
- 行内容层用 `offset { IntOffset(state.requireOffset().roundToInt(), 0) }` 跟手。

**纯逻辑抽取（便于单测）：** 把「落定锚点 → 应执行的动作」抽成一个纯函数
`fun actionForAnchor(anchor: SwipeAnchor): SwipeAction?`（返回 `Complete` / `Delete` / `null`），在行内调用；单测覆盖映射表。

**一次只开一行：** 由调用方（`PendingScreen` / `CompletedScreen`）持有 `openRowId: Long?`：
- 行落定到 Reveal → 调 `onOpened(id)` 设置 `openRowId = id`。
- 行落定到 Rest 且自己是当前打开行 → `onOpened(null)`。
- 每行 `LaunchedEffect(openRowId)`：若 `openRowId != task.id` 且本行处于打开态 → `state.animateTo(Rest)`。
- 列表滚动时收起：`LaunchedEffect(listState.isScrollInProgress)`，滚动开始即 `openRowId = null`。

**按钮点击：** 露出的按钮 `clickable { onComplete() / onDelete() }`；执行后行随数据变化由 `animateItem` 移出，无需手动回弹。

**标题点击（状态感知）：** `combinedClickable.onClick`：
```
if (state.settledValue != Rest) { scope.launch { state.animateTo(Rest) } }   // 打开态 → 收起
else { 现有逻辑：hasOverflow && !expanded → 展开；否则 onEdit() }
```
长按复制保持不变。

**与编辑浮层衔接：** 保留 `swipeEnabled = editingTaskId == null && !addingNew`；`swipeEnabled` 为 false 时不挂 `anchoredDraggable`，且打开浮层时把 `openRowId` 置 null（收起所有 peek）。

## 边界情况

- **快速连续滑两行**：第二行打开时第一行经 `openRowId` 变化自动收起。
- **滑到一半放手正好在阈值附近**：由 `positionalThreshold` + `velocityThreshold` 决定，落到最近合理档；不会卡在锚点之间。
- **行宽未知（首帧）**：`requireOffset` 在锚点未初始化前可能抛异常 → 用 `state.offset.takeIf { !it.isNaN() } ?: 0f` 兜底（沿用现有写法），锚点未就绪时不可拖。
- **完成/删除后行消失**：`animateItem` 负责移出动画；删除额外触发现有批量撤销 Snackbar。
- **已完成页右滑「恢复」**：`toggle` 后该任务离开已完成列表、回到待办页，行移出。

## 测试策略

- **单元测试（纯逻辑）：** `actionForAnchor` 映射（5 个锚点 → 对应动作/null）。这是唯一适合 JVM 单测的部分。
- **手势 / UI 行为：** 靠真机手测清单（手势、动画、跟手、阈值手感无法可靠自动化）：
  - 轻滑放手 → 弹回，无动作。
  - 中滑放手 → 停在露按钮；点按钮 → 执行；点标题 → 收起。
  - 大滑 / 快速甩 → 直接提交，行滑出。
  - 打开 A 行再滑 B 行 → A 自动收起。
  - 滚动列表 → 打开的行收起。
  - 待办页：右滑完成、左滑删除（带撤销）。
  - 已完成页：右滑恢复回待办、左滑删除。
  - 编辑/新增浮层打开时无法滑动；打开浮层时已打开的 peek 收起。
  - 长文本：行关闭时点一次展开、再点进编辑；长按复制正常。

## 执行注意

- 在当前分支 `feat/task-editor-overlay` 上继续（编辑器修复尚未提交，属同一轮交互打磨；本子项可作为后续提交）。
- 构建环境：`GRADLE_USER_HOME=/c/GradleHome` + 显式 `JAVA_HOME`（JDK 17，Android Studio jbr）。
- 实现交由 Sonnet 逐任务执行；质量不达标则回退重做。
