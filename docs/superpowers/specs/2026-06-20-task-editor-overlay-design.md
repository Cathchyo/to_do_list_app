# 任务编辑器浮层重做 — 设计文档

日期：2026-06-20
范围：仅「任务添加 / 编辑」交互模块

## 背景与动机

当前编辑卡片（`EditingCard`）是**内联**在 `LazyColumn` 里的：新增时插在列表顶部，编辑时替换对应行。保存靠**失焦**触发，没有显式保存/丢弃按钮，不支持多行，且经过多次零散修改后逻辑已变得混乱。

本次重做：把内联编辑卡片替换为一个**独立的 Compose 浮层（overlay）编辑器**——卡片浮在最上层、背景压暗、有进出动画、支持自动多行、保存/丢弃语义明确。

> 注：codex 在 `codex/main-editor-swipe-fixes` 分支/worktree 里的半成品（`EditorSession`、`ImeDismissSession`、`SwipeReveal`、`TaskMutationRunner` 等）**不采用**，本次从干净的 `main` 起新分支重做。

## 目标

- 点 FAB → 弹出浮层编辑器（卡片 + 键盘），背景压暗，有滑入+淡入动画。
- 编辑已有任务时复用同一个浮层编辑器。
- 保存与丢弃语义清晰、一致、可单元测试。
- 支持长文本自动折行（卡片随内容变高）。

## 非目标

- 不做长文本自动总结 / 提炼（属于后续版本，见 memory `future-auto-summarize-titles`）。
- 不改动滑动手势、widget、已完成页的其它行为（除把编辑入口接到新浮层外）。
- 不引入持久化字段或数据模型变更。

## 架构方案

**采用：纯 Compose 手写浮层**（与列表处于同一 Compose 树）。

权衡记录：`Dialog` / `ModalBottomSheet` 等组件能自带 scrim、点外关闭、返回关闭，少写样板代码；但它们是**独立窗口**，弹出/消失是瞬时的，加平滑进出动画很别扭。本次明确要求进出动画，且卡片固定在屏幕上半部、不需要跟踪键盘高度（BottomSheet 最痛的点在此场景不存在），所以手写浮层用 `AnimatedVisibility` 做动画更顺滑、也更贴合需求。省下的样板代码（scrim、点外/返回关闭）本就只有几行。

### 组件划分

- **`TaskEditorOverlay`（新增 composable，单一职责）**
  - 入参：`initialText: String`、`onSave: (String) -> Unit`、`onDiscard: () -> Unit`。
  - 内部负责：全屏 scrim、靠顶卡片、`BasicTextField`（自动获焦、弹键盘、自动折行）、红色 ✗ 丢弃按钮、`AnimatedVisibility` 进出动画、`BackHandler`、scrim 点击。
  - 不感知 add/edit 的差别——差别由调用方通过传入的 `onSave` / `initialText` 决定。
- **`PendingScreen`（改造）**
  - 当 `addingNew || editingTaskId != null` 时，在列表之上叠加 `TaskEditorOverlay`。
  - 移除内联 `EditingCard` 的使用；列表行恢复为普通 `SwipeableTaskRow`。
- **`EditingCard`（删除）** —— 由浮层内部的输入区取代，避免重复实现。
- **`TaskViewModel`（扩展保存/丢弃语义，见下）**

### 状态来源

继续复用现有状态，不新增状态机：

- `addingNew: Boolean` —— 新增模式开。
- `editingTaskId: Long?` —— 编辑模式开，值为被编辑任务 id。

浮层是否显示 = `addingNew || editingTaskId != null`。
`initialText` = 新增时为 `""`；编辑时从 `tasks` 列表按 `editingTaskId` 取 `title`。

## 交互行为规格

### 入口

- **新增**：点 FAB → `startAdd()` → `addingNew = true` → 浮层打开，`initialText = ""`。
- **编辑（短任务）**：点任务行 → 直接 `startEdit(id)` → 浮层打开，`initialText = 原标题`。
- **编辑（长任务，文字溢出）**：第一下点击 = 展开全文（`expanded = true`）；第二下点击 = `startEdit(id)` 进浮层。（沿用现有 `combinedClickable` 中 `hasOverflow && !expanded` 的两段逻辑，仅把 `onEdit` 接到新浮层。）
- **已完成页**：不提供编辑入口（`onEdit` 保持空实现）。

### 多行

自动折行：`BasicTextField` 不限制单行，文字超长自动换行、卡片随之变高。回车键专用于「保存」，因此**不支持手动插入换行符**。

### 保存与丢弃（核心语义）

**保存触发器**（三者等价）：
1. 软键盘回车键（`ImeAction.Done`）
2. 点击卡片 + 键盘外的 scrim 空白区
3. 系统返回键

**丢弃触发器**：卡片右上角的**红色 ✗ 按钮**。

| 模式 | 保存（回车 / 点空白 / 返回键） | ✗ 丢弃 |
|------|--------------------------------|--------|
| 新增 | 有文字 → 创建任务；空 → 不创建 | 不创建，关闭 |
| 编辑 | 有文字 → 更新标题；**清空 → 删除该任务** | 放弃修改，**保留原任务不变**，关闭 |

说明：
- 文本一律 `trim()` 后判断是否为空。
- ✗ 丢弃在两种模式下都**不写数据库**（新增=不创建；编辑=不改原任务）。
- 编辑模式下「清空后保存」=删除，是有意为之的快捷删除路径。

### ViewModel API（目标形态）

```
fun startAdd()                 // addingNew = true, editingTaskId = null
fun startEdit(id: Long)        // editingTaskId = id, addingNew = false
fun saveNewTask(title: String) // trim：空→仅关闭；非空→addTask
fun saveEditedTask(id, title)  // trim：空→deleteTask(id)；非空→updateTask
fun discardEditor()            // 重置 addingNew/editingTaskId，不写库
```

浮层的三个保存触发器都调用 `saveNewTask` / `saveEditedTask`（按当前模式）；✗ 调用 `discardEditor`。所有方法负责把 `addingNew` / `editingTaskId` 复位以关闭浮层。

## 视觉与动画

```
┌─────────────────────────┐
│ ┌─────────────────────┐ │  ← 卡片靠顶（状态栏下方留边距）
│ │ 输入任务内容…    [✗]│ │     ✗ = 红色丢弃
│ └─────────────────────┘ │
│                         │
│   (压暗 scrim 区域)      │  ← 点这片空白 = 保存 + 关闭
│                         │
├─────────────────────────┤
│   软键盘（回车=保存）     │
└─────────────────────────┘
```

- **卡片位置**：靠顶，状态栏下方留边距；左右与列表卡片同样的水平内边距。
- **scrim**：全屏半透明黑（约 40–50% 不透明度），覆盖背景列表；可点击，点击=保存+关闭。
- **进出动画**：`AnimatedVisibility`，进入 = 卡片从顶部轻微下滑（`slideInVertically`，初始偏移为负）+ 淡入，scrim 淡入；退出 = 反向。
- 卡片靠顶、与键盘分离，**不依赖 IME inset / 键盘高度**，规避了 `windowSoftInputMode` 与 edge-to-edge 未配置带来的不确定性。

## 边界情况与已知风险

- **返回键与软键盘的先后**：Android 上键盘弹起时，第一次返回常被系统用于「收起键盘」，`BackHandler` 可能在键盘收起后才触发。目标是「返回键 = 保存 + 关闭」；若出现「先收键盘、再退浮层」的两段式，属可接受降级。需在真机验证并在测试/手测清单中记录。
- **空文本新增后点 ✗ 与点空白**：两者都不创建任务，行为一致。
- **编辑期间任务被 widget/外部改动**：本应用为单用户单设备，编辑期间不考虑并发冲突。
- **多浮层并发**：`addingNew` 与 `editingTaskId` 互斥（`startAdd` 清 editingTaskId，`startEdit` 清 addingNew），不会同时打开两个编辑器。

## 测试策略

- **ViewModel 单元测试**（纯逻辑、最高价值，用 `FakeTaskDao` / FakeRepository）：
  - `saveNewTask` 非空 → 新增一条；空 → 不新增。
  - `saveEditedTask` 非空 → 标题更新；空 → 任务被删除。
  - `discardEditor` → 不写库，状态复位。
  - `startAdd` / `startEdit` 互斥，正确复位另一状态。
- **UI / androidTest（可选，参考已有 `EditingCardTest` 风格）**：浮层打开后自动获焦、回车保存、点 ✗ 丢弃、点 scrim 保存。
- **手测清单**：进出动画顺滑；长文本折行卡片变高；返回键行为（含与键盘的两段式）；已完成页无编辑入口。

## 执行注意（流程）

- 从干净的 `main` 起**新分支**实现。
- 本次实现交由 **Sonnet** 执行（非 Opus）。若质量不达标则丢弃该分支，改用 Opus 重做。
- 构建环境坑：`GRADLE_USER_HOME=C:\GradleHome` + 显式 `JAVA_HOME`（见 memory `gradle-env-chinese-username`）。
