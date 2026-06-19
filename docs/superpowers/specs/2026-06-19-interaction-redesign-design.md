# 交互重设计 — 设计文档

**日期：** 2026-06-19  
**范围：** TaskListScreen 及 TaskViewModel 的交互层全面升级

---

## 背景

当前 app 存在六个交互问题：

1. 返回键行为不稳定（键盘弹出后需多次返回才能退出）
2. 任务无编辑功能
3. 删除按钮常驻，占用行空间且容易误触
4. 完成任务只能点 Checkbox，缺乏手势
5. 添加任务输入框固定在顶部，只显示单行
6. 顶部输入行位置偏僻，点击不便

---

## 交互变更总览

| 功能 | 改前 | 改后 |
|------|------|------|
| 添加任务 | 顶部输入行 + 加号按钮 | 右下角 FAB，点击在列表顶部插入空白编辑卡片 |
| 完成任务 | 点 Checkbox | 右滑，绿色背景 + ✓ 图标，弹回后行移入已完成 |
| 删除任务 | 点删除图标 | 左滑，红色背景 + 🗑 图标，弹回后行淡出（保留撤销 Snackbar）|
| 编辑任务 | 无 | 单击行 → 卡片展开编辑（截断文本先展开再点编辑）|
| 确认编辑 | 无 | 点卡片外空白处自动保存并收缩 |
| 返回键 | 行为不稳定 | 键盘开着时第一次返回关键盘，第二次退出编辑状态 |

---

## 详细设计

### 1. FAB 替代顶部输入行

- 移除 `PendingScreen` 顶部的 `OutlinedTextField` + 加号 `IconButton` 整行
- 在 `Scaffold` 的 `floatingActionButton` 槽位放置 `FloatingActionButton`，图标为 `Icons.Filled.Add`
- 点击 FAB → 调用 `viewModel.startAdd()`，列表顶部插入一个空白 `EditingCard`（key = `"new"`）

### 2. 编辑卡片（EditingCard）

**触发条件：**
- 点击文字未被截断的任务行 → 直接进入编辑
- 点击文字被截断的任务行 → 第一次点击展开全文（`expanded = true`），展开后再点击进入编辑
- 点击 FAB → 列表顶部插入空白编辑卡片

**卡片形态：**
```
┌─────────────────────────────────────┐
│  ┌───────────────────────────────┐  │
│  │ 任务文字（多行 TextField）     │  │
│  │ 光标在末尾，支持继续输入       │  │
│  └───────────────────────────────┘  │
└─────────────────────────────────────┘
[ 其他任务以正常行形态显示在卡片下方 ]
              ↑ 键盘
```

**动画：**
- `AnimatedContent` 在 `TaskRow`（普通行）和 `EditingCard`（卡片）之间切换
- `animateContentSize()` 驱动高度过渡，圆角随展开放大
- `WindowInsets.ime` 驱动列表底部 padding，卡片随键盘弹起自动上移

**确认保存：**
- 点击卡片外任意空白处 → `FocusManager.clearFocus()` → 失焦触发保存回调 → `viewModel.saveEdit()` → 卡片收缩回普通行
- 标题为空时取消保存（新增任务则丢弃，编辑任务则还原原文）

**返回键行为：**
- 键盘弹出时，系统返回键优先收起键盘（Android 默认行为，无需额外处理）
- 键盘收起后，`BackHandler(enabled = isEditing)` 接管，调用 `viewModel.cancelEdit()` 退出编辑状态

### 3. 滑动手势（AnchoredDraggable）

**锚点定义：**
```
LEFT_DISMISS(-screenWidth × 0.4f)  ←——  CENTER(0f)  ——→  RIGHT_DISMISS(+screenWidth × 0.4f)
        左滑删除                         默认位置               右滑完成
```

**触发条件（满足其一即触发）：**
- 拖动偏移量绝对值 > 屏幕宽度 40%
- 滑动速度 > 1000 dp/s

**触发后行为：**
- 右滑触发 → 调用 `viewModel.toggle(id)`，行移入已完成列表（带 `animateItem` 淡出）
- 左滑触发 → 调用 `viewModel.delete(id)`，行淡出，底部弹出撤销 Snackbar

**未触发时：** 弹回 CENTER

**拖动中视觉反馈：**
- 左滑：行背景渐变至红色，右侧显示 🗑 图标，透明度随拖动距离 0→1
- 右滑：行背景渐变至绿色，左侧显示 ✓ 图标，透明度随拖动距离 0→1

**与编辑卡片的互斥：** 当前有任务处于编辑状态时，其他行的滑动手势禁用（`enabled = editingTaskId == null`）

### 4. ViewModel 状态变更

**新增 StateFlow：**
```kotlin
val editingTaskId: StateFlow<Long?>   // null 表示无编辑状态
val addingNew: StateFlow<Boolean>     // true 表示正在新增
```

**新增方法：**
```kotlin
fun startEdit(id: Long)
fun saveEdit(id: Long, newTitle: String)
fun startAdd()
fun confirmAdd(title: String)
fun cancelEdit()   // 同时处理 editingTaskId 和 addingNew
```

**现有方法保持不变：** `add / delete / toggle / restore`

---

## 文件变更范围

| 文件 | 变更类型 |
|------|---------|
| `ui/TaskListScreen.kt` | 大幅重写：移除顶部输入行，新增 FAB、EditingCard、滑动手势 |
| `ui/TaskViewModel.kt` | 新增编辑相关 State 和方法 |
| `build.gradle`（app） | 确认 `compose-foundation` 版本包含 `AnchoredDraggable`（1.6+）|

---

## 不在本次范围内

- 已完成页的交互（暂不改动）
- Widget 交互
- 任务排序逻辑
- 长按复制（保留现有行为，但需确认与编辑单击的兼容性）
