# 交互重设计 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将待办列表的操作方式从按钮驱动改为手势驱动，并新增任务编辑功能和 FAB 添加入口。

**Architecture:** ViewModel 新增编辑状态（`editingTaskId` / `addingNew`）；TaskListScreen 移除顶部输入行，改为右下角 FAB；TaskRow 替换为支持左右滑动的 `SwipeableTaskRow`；编辑时原地展开 `EditingCard` 卡片覆盖对应行。

**Tech Stack:** Kotlin, Jetpack Compose (Foundation 1.7.x, BOM 2024.09.00), Material3, Room, Coroutines/Flow, `AnchoredDraggable` (ExperimentalFoundationApi)

## Global Constraints

- `minSdk = 26`, `compileSdk = 34`
- Compose BOM `2024.09.00`（Foundation ≥ 1.7）
- 所有挂起函数在 `viewModelScope` 内调用
- 现有 `add / delete / toggle / restore` 方法签名不变
- 编辑卡片失焦 → 保存；BackHandler → 取消（不保存）
- 空标题：新建任务丢弃，编辑任务还原原文

---

## File Map

| 文件 | 操作 | 说明 |
|------|------|------|
| `data/TaskRepository.kt` | 修改 | 新增 `updateTask(id, newTitle)` |
| `ui/TaskViewModel.kt` | 修改 | 新增编辑 State 和 5 个方法 |
| `ui/TaskListScreen.kt` | 大幅重写 | SwipeableTaskRow + EditingCard + FAB |
| `test/.../TaskRepositoryTest.kt` | 修改 | 新增 `updateTask` 单元测试 |

> `data/TaskDao.kt` 和 `FakeTaskDao.kt` 已有 `update(task)` 实现，**无需修改**。

---

## Task 1: Repository — 新增 updateTask

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/data/TaskRepository.kt`
- Modify: `app/src/test/kotlin/com/example/todowidget/data/TaskRepositoryTest.kt`

**Interfaces:**
- Produces: `suspend fun updateTask(id: Long, newTitle: String)` — 空白标题忽略，原文不变

- [ ] **Step 1: 在 `TaskRepositoryTest.kt` 末尾写失败测试**

```kotlin
@Test
fun updateTask_changesTitle() = runTest {
    val repo = repo()
    val id = repo.addTask("旧标题")
    repo.updateTask(id, "新标题")
    val task = repo.observeTasks().first().single()
    assertEquals("新标题", task.title)
    assertFalse(task.isDone) // isDone 不变
}

@Test
fun updateTask_blankTitle_isIgnored() = runTest {
    val repo = repo()
    val id = repo.addTask("原文")
    repo.updateTask(id, "   ")
    assertEquals("原文", repo.observeTasks().first().single().title)
}

@Test
fun updateTask_nonExistentId_doesNothing() = runTest {
    val repo = repo()
    repo.updateTask(999L, "幽灵")
    assertEquals(0, repo.observeTasks().first().size)
}
```

- [ ] **Step 2: 运行测试，确认失败**

```
.\gradlew :app:test --tests "com.example.todowidget.data.TaskRepositoryTest.updateTask*" -i
```

期望：`updateTask_changesTitle` 报 `Unresolved reference: updateTask`

- [ ] **Step 3: 在 `TaskRepository.kt` 中实现 `updateTask`**

在 `deleteTask` 方法之后添加：

```kotlin
suspend fun updateTask(id: Long, newTitle: String) {
    val trimmed = newTitle.trim()
    if (trimmed.isEmpty()) return
    val task = dao.getById(id) ?: return
    dao.update(task.copy(title = trimmed))
}
```

- [ ] **Step 4: 运行测试，确认全部通过**

```
.\gradlew :app:test --tests "com.example.todowidget.data.TaskRepositoryTest" -i
```

期望：所有测试 PASS（含原有 6 个 + 新增 3 个）

- [ ] **Step 5: Commit**

```
git add app/src/main/kotlin/com/example/todowidget/data/TaskRepository.kt
git add app/src/test/kotlin/com/example/todowidget/data/TaskRepositoryTest.kt
git commit -m "feat: add updateTask to repository"
```

---

## Task 2: ViewModel — 编辑状态

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt`

**Interfaces:**
- Consumes: `TaskRepository.updateTask(id, newTitle)` (from Task 1)
- Produces:
  - `val editingTaskId: StateFlow<Long?>` — null 表示无编辑
  - `val addingNew: StateFlow<Boolean>`
  - `fun startEdit(id: Long)`
  - `fun saveEdit(id: Long, newTitle: String)`
  - `fun startAdd()`
  - `fun confirmAdd(title: String)`
  - `fun cancelEdit()`

- [ ] **Step 1: 在 `TaskViewModel.kt` 中添加编辑状态和方法**

在 `tasks` StateFlow 声明后，`refreshWidget()` 前，添加：

```kotlin
private val _editingTaskId = MutableStateFlow<Long?>(null)
val editingTaskId: StateFlow<Long?> = _editingTaskId.asStateFlow()

private val _addingNew = MutableStateFlow(false)
val addingNew: StateFlow<Boolean> = _addingNew.asStateFlow()

fun startEdit(id: Long) {
    _addingNew.value = false
    _editingTaskId.value = id
}

fun saveEdit(id: Long, newTitle: String) = viewModelScope.launch {
    _editingTaskId.value = null
    repository.updateTask(id, newTitle)
    refreshWidget()
}

fun startAdd() {
    _editingTaskId.value = null
    _addingNew.value = true
}

fun confirmAdd(title: String) = viewModelScope.launch {
    _addingNew.value = false
    repository.addTask(title)
    refreshWidget()
}

fun cancelEdit() {
    _editingTaskId.value = null
    _addingNew.value = false
}
```

在文件顶部 import 区补充：

```kotlin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
```

- [ ] **Step 2: 编译确认无报错**

```
.\gradlew :app:compileDebugKotlin
```

期望：BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```
git add app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt
git commit -m "feat: add editing state to TaskViewModel"
```

---

## Task 3: UI — SwipeableTaskRow（滑动手势）

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt`

**Interfaces:**
- Consumes: `TaskViewModel.toggle(id)`, `TaskViewModel.delete(id)`, `TaskViewModel.startEdit(id)`
- Produces: `SwipeableTaskRow(task, onToggle, onDelete, onEdit, swipeEnabled)` private composable

**说明：** 此 Task 将现有 `TaskRow` 的 Checkbox 和删除按钮移除，改由左右滑动触发。点击文字触发编辑（含展开逻辑）。手动在模拟器/真机上验证手势。

- [ ] **Step 1: 在文件顶部添加必要的 import**

在 `TaskListScreen.kt` 的 import 区，追加以下（保留已有的，只加缺少的）：

```kotlin
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.material.icons.filled.Check
import kotlin.math.roundToInt
```

- [ ] **Step 2: 定义滑动锚点枚举**

在文件顶层（`private enum class TodoScreen` 下方）添加：

```kotlin
private enum class SwipeAnchor { Resting, Left, Right }
```

- [ ] **Step 3: 实现 `SwipeableTaskRow` 替换旧 `TaskRow`**

删除现有 `TaskRow` 函数，整体替换为以下实现：

```kotlin
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LazyItemScope.SwipeableTaskRow(
    task: Task,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    swipeEnabled: Boolean
) {
    val density = LocalDensity.current
    val state = remember {
        AnchoredDraggableState(
            initialValue = SwipeAnchor.Resting,
            positionalThreshold = { totalDistance -> totalDistance * 0.5f },
            velocityThreshold = { with(density) { 1000.dp.toPx() } },
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
        )
    }

    var itemWidth by remember { mutableFloatStateOf(0f) }
    val swipeThreshold = itemWidth * 0.4f

    // 更新锚点（等尺寸已知）
    LaunchedEffect(itemWidth) {
        if (itemWidth > 0f) {
            state.updateAnchors(DraggableAnchors {
                SwipeAnchor.Resting at 0f
                SwipeAnchor.Left at -swipeThreshold
                SwipeAnchor.Right at swipeThreshold
            })
        }
    }

    // 触发动作
    LaunchedEffect(state.currentValue) {
        when (state.currentValue) {
            SwipeAnchor.Left -> { onDelete(); state.snapTo(SwipeAnchor.Resting) }
            SwipeAnchor.Right -> { onToggle(); state.snapTo(SwipeAnchor.Resting) }
            SwipeAnchor.Resting -> Unit
        }
    }

    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var hasOverflow by remember { mutableStateOf(false) }

    val rawOffset = if (state.offset.isNaN()) 0f else state.offset
    val progress = if (swipeThreshold > 0f) (rawOffset / swipeThreshold).coerceIn(-1f, 1f) else 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .animateItem()
            .onSizeChanged { itemWidth = it.width.toFloat() }
    ) {
        // 左滑背景（红色 + 删除图标）
        if (progress < 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFD32F2F).copy(alpha = (-progress).coerceIn(0f, 1f))),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = (-progress).coerceIn(0f, 1f)),
                    modifier = Modifier.padding(end = 16.dp)
                )
            }
        }

        // 右滑背景（绿色 + 完成图标）
        if (progress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF388E3C).copy(alpha = progress.coerceIn(0f, 1f))),
                contentAlignment = Alignment.CenterStart
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = progress.coerceIn(0f, 1f)),
                    modifier = Modifier.padding(start = 16.dp)
                )
            }
        }

        // 任务行内容（可拖动层）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(rawOffset.roundToInt(), 0) }
                .then(
                    if (swipeEnabled) Modifier.anchoredDraggable(state, Orientation.Horizontal)
                    else Modifier
                )
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = task.title,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp, horizontal = 8.dp)
                    .combinedClickable(
                        onClick = {
                            when {
                                hasOverflow && !expanded -> expanded = true
                                else -> onEdit()
                            }
                        },
                        onLongClick = {
                            clipboard.setText(AnnotatedString(task.title))
                            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                        }
                    ),
                maxLines = if (expanded) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result -> hasOverflow = result.hasVisualOverflow },
                textDecoration = if (task.isDone) TextDecoration.LineThrough else null,
                color = if (task.isDone) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
```

在顶部 import 补充缺少的：

```kotlin
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
```

- [ ] **Step 4: 在 `PendingScreen` 和 `CompletedScreen` 的 `items` 块中，将 `TaskRow(...)` 替换为 `SwipeableTaskRow(...)`**

`PendingScreen` 中找到：
```kotlin
TaskRow(
    task = task,
    onToggle = { viewModel.toggle(task.id) },
    onDelete = { deleteTask(task) }
)
```
替换为：
```kotlin
SwipeableTaskRow(
    task = task,
    onToggle = { viewModel.toggle(task.id) },
    onDelete = { deleteTask(task) },
    onEdit = { viewModel.startEdit(task.id) },
    swipeEnabled = true
)
```

`CompletedScreen` 中同样替换（`swipeEnabled = true`）。

- [ ] **Step 5: 编译确认无报错**

```
.\gradlew :app:compileDebugKotlin
```

期望：BUILD SUCCESSFUL

- [ ] **Step 6: 在模拟器/真机上手动验证**

安装并运行：`.\gradlew :app:installDebug`

验证清单：
- [ ] 右滑任务到 40% 以上 → 任务移入「已完成」
- [ ] 左滑任务到 40% 以上 → 任务删除，底部弹出「撤销」
- [ ] 快速甩动（不需要超 40%）→ 也能触发
- [ ] 滑动不够 → 弹回原位
- [ ] 拖动中：左滑显示红色背景+🗑，右滑显示绿色背景+✓
- [ ] 长按任务 → 复制成功，弹出「已复制」Toast
- [ ] 点击长文本（被截断）→ 展开全文；再点 → 进入编辑（编辑 Task 4 实现后验证）

- [ ] **Step 7: Commit**

```
git add app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt
git commit -m "feat: replace TaskRow with SwipeableTaskRow (swipe to complete/delete)"
```

---

## Task 4: UI — EditingCard + FAB + BackHandler

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt`

**Interfaces:**
- Consumes: `TaskViewModel.editingTaskId`, `TaskViewModel.addingNew`, `TaskViewModel.startEdit`, `TaskViewModel.saveEdit`, `TaskViewModel.startAdd`, `TaskViewModel.confirmAdd`, `TaskViewModel.cancelEdit`
- Produces: `EditingCard(initialText, onSave, onCancel)` private composable

- [ ] **Step 1: 添加 `EditingCard` 私有 Composable**

在 `SwipeableTaskRow` 之后（文件末尾前）添加：

```kotlin
@Composable
private fun EditingCard(
    initialText: String,
    onSave: (String) -> Unit,
    onCancel: () -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var isCancelling by remember { mutableStateOf(false) }

    // BackHandler 在卡片内部处理：先标记取消，再取消编辑
    BackHandler {
        isCancelling = true
        onCancel()
    }

    // 自动获焦，键盘弹起
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .focusRequester(focusRequester)
                .onFocusChanged { focusState ->
                    if (!focusState.isFocused && !isCancelling) {
                        onSave(text)
                    }
                    // 每次焦点变化后重置，防止下次失焦误跳过保存
                    if (!focusState.isFocused) isCancelling = false
                },
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.onSurface
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
            decorationBox = { innerTextField ->
                if (text.isEmpty()) {
                    Text(
                        text = "输入任务内容…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                innerTextField()
            }
        )
    }
}
```

在文件顶部 import 补充：

```kotlin
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.material3.FloatingActionButton
```

- [ ] **Step 2: 更新 `PendingScreen` 函数签名，从 ViewModel 收取编辑状态**

找到现有 `PendingScreen`：

```kotlin
@Composable
private fun PendingScreen(
    tasks: List<Task>,
    completedCount: Int,
    viewModel: TaskViewModel,
    onOpenCompleted: () -> Unit
) {
```

在函数体顶部，`var input` 那行之前，添加：

```kotlin
val editingTaskId by viewModel.editingTaskId.collectAsState()
val addingNew by viewModel.addingNew.collectAsState()
```

同时删除这三行（不再需要顶部输入框的状态）：

```kotlin
var input by remember { mutableStateOf("") }
// ...（删除 scrollToTopRequested 相关的也在 Step 3 中处理）
```

- [ ] **Step 3: 改写 `PendingScreen` 的 Scaffold 和内容区**

将整个 `Scaffold { ... }` 块替换为以下实现：

```kotlin
Scaffold(
    snackbarHost = { SnackbarHost(snackbarHostState) },
    floatingActionButton = {
        FloatingActionButton(onClick = { viewModel.startAdd() }) {
            Icon(Icons.Filled.Add, contentDescription = "添加任务")
        }
    }
) { padding ->
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(horizontal = 16.dp)
            .windowInsetsPadding(WindowInsets.ime)
    ) {
        Text(
            text = if (tasks.isNotEmpty()) "待办 · ${tasks.size}" else "待办",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        if (tasks.isEmpty() && !addingNew) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("暂无待办 🎉", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 新增任务卡片（FAB 触发）
                if (addingNew) {
                    item(key = "new_task_card") {
                        EditingCard(
                            initialText = "",
                            onSave = { title -> viewModel.confirmAdd(title) },
                            onCancel = { viewModel.cancelEdit() }
                        )
                    }
                }

                items(tasks, key = { it.id }) { task ->
                    if (task.id == editingTaskId) {
                        EditingCard(
                            initialText = task.title,
                            onSave = { newTitle -> viewModel.saveEdit(task.id, newTitle) },
                            onCancel = { viewModel.cancelEdit() }
                        )
                    } else {
                        SwipeableTaskRow(
                            task = task,
                            onToggle = { viewModel.toggle(task.id) },
                            onDelete = { deleteTask(task) },
                            onEdit = { viewModel.startEdit(task.id) },
                            swipeEnabled = editingTaskId == null && !addingNew
                        )
                    }
                }
            }
        }
    }
}
```

在文件顶部 import 补充：

```kotlin
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsPadding
```

同时删除已不需要的 `Row` 输入框相关代码（`submit()` 函数、`scrollToTopRequested` 状态、`LaunchedEffect(topTaskId, ...)` 块）。

- [ ] **Step 4: 删除 `PendingScreen` 里已无用的 CheckCircle 已完成跳转按钮和对应 import**

现有顶部输入行中有 `IconButton(onClick = onOpenCompleted)` 跳转到已完成。这个按钮随输入行一起被移除了。
确认已完成页入口：若需要保留，可在标题行右侧添加一个小按钮，或暂时通过已完成任务右滑回待办的逻辑间接访问。

**建议：** 在标题行右侧添加一个 `IconButton`：

```kotlin
Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.padding(vertical = 12.dp)
) {
    Text(
        text = if (tasks.isNotEmpty()) "待办 · ${tasks.size}" else "待办",
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.weight(1f)
    )
    IconButton(onClick = onOpenCompleted) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = if (completedCount > 0) "已完成（$completedCount）" else "已完成"
        )
    }
}
```

- [ ] **Step 5: 编译确认无报错**

```
.\gradlew :app:compileDebugKotlin
```

期望：BUILD SUCCESSFUL

- [ ] **Step 6: 运行全量单元测试**

```
.\gradlew :app:test
```

期望：所有测试 PASS

- [ ] **Step 7: 在模拟器/真机上手动验证全部场景**

安装并运行：`.\gradlew :app:installDebug`

验证清单：
- [ ] **FAB 添加：** 点击右下角 [＋] → 列表顶部出现空白卡片，键盘弹起 → 输入内容 → 点卡片外空白 → 任务保存出现在列表顶部
- [ ] **FAB 取消：** 点击 [＋] → 键盘弹起 → 第一次返回收起键盘 → 第二次返回退出编辑（卡片消失，无任务新增）
- [ ] **编辑短文本：** 点击普通任务行 → 卡片展开，文字在 TextField 里，光标在末尾 → 修改 → 点外部 → 保存
- [ ] **编辑长文本：** 点击被截断的任务 → 展开全文（不进编辑）→ 再点 → 进入编辑卡片
- [ ] **编辑取消：** 进入编辑 → 修改内容 → 按返回关键盘 → 再按返回 → 卡片收缩，原文不变
- [ ] **空标题：** 编辑任务后清空内容，点卡片外 → 原文还原；FAB 添加后不输入，点外 → 无新任务
- [ ] **同时只能编辑一个：** 编辑中其他任务行滑动手势禁用
- [ ] 右滑/左滑手势（Task 3 验证过的功能）仍然正常

- [ ] **Step 8: Commit**

```
git add app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt
git commit -m "feat: add EditingCard, FAB, BackHandler - complete interaction redesign"
```
