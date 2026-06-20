# 任务编辑器浮层重做 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把内联编辑卡片替换为一个独立的 Compose 浮层编辑器：靠顶卡片 + scrim 压暗背景 + 滑入淡入动画，保存/丢弃语义明确，支持长文本自动折行。

**Architecture:** 纯 Compose 手写浮层（与列表同一 Compose 树，用 `AnimatedVisibility` 做进出动画）。`TaskViewModel` 持有 `addingNew` / `editingTaskId` 两个互斥状态决定浮层显隐；保存/丢弃逻辑集中在 VM 并做成可单元测试（把 widget 刷新抽成可注入 lambda，解除对 `Context` 的依赖）。

**Tech Stack:** Kotlin, Jetpack Compose (Material3, BOM), Compose Animation, ViewModel + StateFlow, JUnit4 + kotlinx-coroutines-test。

对应设计文档：`docs/superpowers/specs/2026-06-20-task-editor-overlay-design.md`

## Global Constraints

- 构建环境（中文用户名坑）：所有 gradle 命令必须带 `GRADLE_USER_HOME=/c/GradleHome` 且显式 `JAVA_HOME` 指向 JDK 17（如 Android Studio 自带 jbr），否则测试 worker 崩溃。
- 不新增第三方依赖；只用已在 `app/build.gradle.kts` 中的库（Compose BOM、material3、lifecycle-viewmodel-compose、kotlinx-coroutines-test）。
- `minSdk = 26`，`targetSdk = 34`，`jvmTarget = "17"`。
- 不改动数据模型（`Task`）、Room、widget、滑动手势、已完成页的其它行为。
- 从干净的 `main` 起**新分支**实现，分支名 `feat/task-editor-overlay`。
- 单元测试命令（Git Bash，仓库根目录）：
  `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="<JDK17路径>" ./gradlew :app:testDebugUnitTest`
- 编译检查命令：
  `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="<JDK17路径>" ./gradlew :app:assembleDebug`

---

## 文件结构

- **新增** `app/src/main/kotlin/com/example/todowidget/ui/WidgetRefresher.kt` — 把原 `TaskViewModel.refreshWidget()` 的 Glance 刷新逻辑抽成一个返回 `suspend () -> Unit` 的工厂函数，解除 VM 对 `Context` 的硬依赖。
- **改写** `app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt` — 注入 `refreshWidget` lambda；新增 `saveNewTask` / `saveEditedTask` / `discardEditor`；删除 `confirmAdd` / `saveEdit` / `cancelEdit` / 死方法 `add` / 私有 `refreshWidget`。
- **改写** `app/src/main/kotlin/com/example/todowidget/MainActivity.kt` — 工厂里改为传入 `widgetRefresher(applicationContext)`。
- **新增** `app/src/test/kotlin/com/example/todowidget/ui/TaskViewModelTest.kt` — VM 保存/丢弃/状态互斥的单元测试。
- **新增** `app/src/main/kotlin/com/example/todowidget/ui/TaskEditor.kt` — `TaskEditorHost` 浮层 + 内部卡片内容 + `@Preview`。
- **改写** `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt` — 移除内联 `EditingCard` 及其使用；编辑期间隐藏 FAB；在 Scaffold 内容之上叠加 `TaskEditorHost`。

---

### Task 1: TaskViewModel 保存/丢弃语义 + 可测性重构

**Files:**
- Create: `app/src/main/kotlin/com/example/todowidget/ui/WidgetRefresher.kt`
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt`
- Modify: `app/src/main/kotlin/com/example/todowidget/MainActivity.kt:19-25`
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt:207-218`（仅改方法名以保持编译；内联卡片在 Task 3 移除）
- Test: `app/src/test/kotlin/com/example/todowidget/ui/TaskViewModelTest.kt`

**Interfaces:**
- Produces:
  - `fun widgetRefresher(appContext: Context): suspend () -> Unit`
  - `class TaskViewModel(repository: TaskRepository, refreshWidget: suspend () -> Unit = {})`
  - `fun TaskViewModel.startAdd()`
  - `fun TaskViewModel.startEdit(id: Long)`
  - `fun TaskViewModel.saveNewTask(title: String): Job` — trim 后非空才创建；空则仅关闭浮层
  - `fun TaskViewModel.saveEditedTask(id: Long, title: String): Job` — trim 后空则删除该任务，非空则更新标题
  - `fun TaskViewModel.discardEditor()` — 复位 `addingNew`/`editingTaskId`，不写库
  - 保留：`tasks: StateFlow<List<Task>>`、`editingTaskId: StateFlow<Long?>`、`addingNew: StateFlow<Boolean>`、`toggle/delete/restore`

- [ ] **Step 1: 写失败测试** — 新建 `app/src/test/kotlin/com/example/todowidget/ui/TaskViewModelTest.kt`

```kotlin
package com.example.todowidget.ui

import com.example.todowidget.data.FakeTaskDao
import com.example.todowidget.data.TaskRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModelTest {

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun newVm(): Pair<TaskViewModel, TaskRepository> {
        val repo = TaskRepository(FakeTaskDao())
        return TaskViewModel(repo) to repo
    }

    @Test
    fun saveNewTask_nonEmpty_createsTask_andClosesEditor() = runTest {
        val (vm, repo) = newVm()
        vm.startAdd()
        vm.saveNewTask("买牛奶")
        val tasks = repo.getTasks()
        assertEquals(1, tasks.size)
        assertEquals("买牛奶", tasks[0].title)
        assertFalse(vm.addingNew.value)
    }

    @Test
    fun saveNewTask_blank_createsNothing() = runTest {
        val (vm, repo) = newVm()
        vm.startAdd()
        vm.saveNewTask("   ")
        assertEquals(0, repo.getTasks().size)
        assertFalse(vm.addingNew.value)
    }

    @Test
    fun saveEditedTask_nonEmpty_updatesTitle() = runTest {
        val (vm, repo) = newVm()
        vm.saveNewTask("旧标题")
        val id = repo.getTasks().single().id
        vm.startEdit(id)
        vm.saveEditedTask(id, "新标题")
        val task = repo.getTasks().single()
        assertEquals("新标题", task.title)
        assertNull(vm.editingTaskId.value)
    }

    @Test
    fun saveEditedTask_blank_deletesTask() = runTest {
        val (vm, repo) = newVm()
        vm.saveNewTask("删我")
        val id = repo.getTasks().single().id
        vm.startEdit(id)
        vm.saveEditedTask(id, "  ")
        assertEquals(0, repo.getTasks().size)
        assertNull(vm.editingTaskId.value)
    }

    @Test
    fun discardEditor_afterEdit_keepsTaskUnchanged() = runTest {
        val (vm, repo) = newVm()
        vm.saveNewTask("原文")
        val id = repo.getTasks().single().id
        vm.startEdit(id)
        vm.discardEditor()
        assertEquals("原文", repo.getTasks().single().title)
        assertNull(vm.editingTaskId.value)
        assertFalse(vm.addingNew.value)
    }

    @Test
    fun discardEditor_afterAdd_createsNothing() = runTest {
        val (vm, repo) = newVm()
        vm.startAdd()
        vm.discardEditor()
        assertEquals(0, repo.getTasks().size)
        assertFalse(vm.addingNew.value)
    }

    @Test
    fun startAdd_clearsEditingId() = runTest {
        val (vm, _) = newVm()
        vm.startEdit(5L)
        vm.startAdd()
        assertNull(vm.editingTaskId.value)
        assertTrue(vm.addingNew.value)
    }

    @Test
    fun startEdit_clearsAddingNew() = runTest {
        val (vm, _) = newVm()
        vm.startAdd()
        vm.startEdit(3L)
        assertFalse(vm.addingNew.value)
        assertEquals(3L, vm.editingTaskId.value)
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="<JDK17路径>" ./gradlew :app:testDebugUnitTest`
Expected: 编译失败 / FAIL，因为 `saveNewTask`、`saveEditedTask`、`discardEditor` 尚不存在。

- [ ] **Step 3: 抽出 widget 刷新工厂** — 新建 `app/src/main/kotlin/com/example/todowidget/ui/WidgetRefresher.kt`

```kotlin
package com.example.todowidget.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.compose
import com.example.todowidget.widget.TodoWidget
import com.example.todowidget.widget.TodoWidgetReceiver

/**
 * 返回一个挂起 lambda：在前台进程内直接渲染 RemoteViews 并同步推送，绕开被厂商系统
 * 冻结的后台 WorkManager 会话（ColorOS 等）。抽成工厂函数后，TaskViewModel 不再直接
 * 依赖 Context，便于单元测试注入空实现。
 */
@OptIn(ExperimentalGlanceApi::class)
fun widgetRefresher(appContext: Context): suspend () -> Unit = refresh@{
    try {
        val widgetManager = AppWidgetManager.getInstance(appContext)
        val widgetIds = widgetManager.getAppWidgetIds(
            ComponentName(appContext, TodoWidgetReceiver::class.java)
        )
        if (widgetIds.isEmpty()) return@refresh
        val glanceManager = GlanceAppWidgetManager(appContext)
        val widget = TodoWidget()
        widgetIds.forEach { widgetId ->
            val glanceId = glanceManager.getGlanceIdBy(widgetId)
            widgetManager.updateAppWidget(widgetId, widget.compose(appContext, glanceId))
        }
    } catch (e: IllegalStateException) {
        // Glance 不允许并发 session（Another session has started），跳过本次刷新
        android.util.Log.w("WidgetRefresher", "Widget refresh skipped: ${e.message}")
    }
}
```

- [ ] **Step 4: 改写 TaskViewModel** — 用以下完整内容替换 `app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt`

```kotlin
package com.example.todowidget.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.todowidget.data.Task
import com.example.todowidget.data.TaskRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TaskViewModel(
    private val repository: TaskRepository,
    private val refreshWidget: suspend () -> Unit = {}
) : ViewModel() {

    val tasks: StateFlow<List<Task>> =
        repository.observeTasks().stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )

    private val _editingTaskId = MutableStateFlow<Long?>(null)
    val editingTaskId: StateFlow<Long?> = _editingTaskId.asStateFlow()

    private val _addingNew = MutableStateFlow(false)
    val addingNew: StateFlow<Boolean> = _addingNew.asStateFlow()

    fun startAdd() {
        _editingTaskId.value = null
        _addingNew.value = true
    }

    fun startEdit(id: Long) {
        _addingNew.value = false
        _editingTaskId.value = id
    }

    /** 保存新任务：trim 后非空才创建；空则仅关闭浮层。 */
    fun saveNewTask(title: String) = viewModelScope.launch {
        _addingNew.value = false
        if (title.trim().isNotEmpty()) {
            repository.addTask(title)
            refreshWidget()
        }
    }

    /** 保存编辑：trim 后空 → 删除该任务；非空 → 更新标题。 */
    fun saveEditedTask(id: Long, title: String) = viewModelScope.launch {
        _editingTaskId.value = null
        if (title.trim().isEmpty()) {
            repository.deleteTask(id)
        } else {
            repository.updateTask(id, title)
        }
        refreshWidget()
    }

    /** 丢弃：不写库，仅关闭浮层（新增=不创建；编辑=保留原任务）。 */
    fun discardEditor() {
        _editingTaskId.value = null
        _addingNew.value = false
    }

    fun toggle(id: Long) = viewModelScope.launch {
        repository.toggleDone(id)
        refreshWidget()
    }

    fun delete(id: Long) = viewModelScope.launch {
        repository.deleteTask(id)
        refreshWidget()
    }

    fun restore(task: Task) = viewModelScope.launch {
        repository.restore(task)
        refreshWidget()
    }
}
```

- [ ] **Step 5: 更新 MainActivity 工厂** — 修改 `app/src/main/kotlin/com/example/todowidget/MainActivity.kt`

把构造调用从
```kotlin
TaskViewModel(repository, applicationContext) as T
```
改为
```kotlin
TaskViewModel(repository, com.example.todowidget.ui.widgetRefresher(applicationContext)) as T
```

- [ ] **Step 6: 保持 TaskListScreen 编译（仅改方法名）** — 修改 `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt`

第 207-208 行（新增卡片）：
```kotlin
                                onSave = { title -> viewModel.saveNewTask(title) },
                                onCancel = { viewModel.discardEditor() }
```
第 217-218 行（编辑卡片）：
```kotlin
                                onSave = { newTitle -> viewModel.saveEditedTask(task.id, newTitle) },
                                onCancel = { viewModel.discardEditor() }
```
（此处内联 `EditingCard` 仍在，Task 3 才整体移除；本步只为保证编译。）

- [ ] **Step 7: 跑测试确认通过**

Run: `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="<JDK17路径>" ./gradlew :app:testDebugUnitTest`
Expected: PASS（含原有 `TaskRepositoryTest` 与新增 8 个 `TaskViewModelTest`）。

- [ ] **Step 8: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/ui/WidgetRefresher.kt \
        app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt \
        app/src/main/kotlin/com/example/todowidget/MainActivity.kt \
        app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt \
        app/src/test/kotlin/com/example/todowidget/ui/TaskViewModelTest.kt
git commit -m "feat: VM save/discard semantics + injectable widget refresh"
```

---

### Task 2: TaskEditorHost 浮层组件

**Files:**
- Create: `app/src/main/kotlin/com/example/todowidget/ui/TaskEditor.kt`

**Interfaces:**
- Consumes: 无（独立 UI 组件，回调由调用方提供）
- Produces:
  - `@Composable fun TaskEditorHost(addingNew: Boolean, editingTask: Task?, onSaveNew: (String) -> Unit, onSaveEdit: (Long, String) -> Unit, onDiscard: () -> Unit)`
    - 当 `addingNew || editingTask != null` 时显示浮层；scrim 点击 / 返回键 / 键盘回车 = 保存；红色 ✗ = 丢弃。

- [ ] **Step 1: 创建浮层组件文件** — 新建 `app/src/main/kotlin/com/example/todowidget/ui/TaskEditor.kt`

```kotlin
package com.example.todowidget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.todowidget.data.Task

/** 一次编辑会话的快照：editId 为 null 表示新增。 */
private data class EditorSession(val editId: Long?, val initialText: String)

@OptIn(ExperimentalAnimationApi::class)
@Composable
fun TaskEditorHost(
    addingNew: Boolean,
    editingTask: Task?,
    onSaveNew: (String) -> Unit,
    onSaveEdit: (Long, String) -> Unit,
    onDiscard: () -> Unit
) {
    val visible = addingNew || editingTask != null

    // 仅在「打开」时更新会话快照；关闭时保留旧快照，供退出动画期间稳定显示。
    var session by remember { mutableStateOf<EditorSession?>(null) }
    LaunchedEffect(addingNew, editingTask?.id, editingTask?.title) {
        when {
            addingNew -> session = EditorSession(null, "")
            editingTask != null -> session = EditorSession(editingTask.id, editingTask.title)
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        val s = session ?: return@AnimatedVisibility
        EditorScrimAndCard(
            initialText = s.initialText,
            onSave = { text ->
                if (s.editId == null) onSaveNew(text) else onSaveEdit(s.editId, text)
            },
            onDiscard = onDiscard
        )
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun AnimatedVisibilityScope.EditorScrimAndCard(
    initialText: String,
    onSave: (String) -> Unit,
    onDiscard: () -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    val focusRequester = remember { FocusRequester() }

    // 自动获焦弹键盘
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    // 返回键 = 保存
    BackHandler { onSave(text) }

    Box(modifier = Modifier.fillMaxSize()) {
        // scrim：点击 = 保存 + 关闭
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .pointerInput(Unit) { detectTapGestures { onSave(text) } }
        )

        // 卡片：靠顶，滑入 + 淡入
        Card(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 24.dp)
                .animateEnterExit(
                    enter = slideInVertically(initialOffsetY = { -it / 3 }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { -it / 3 }) + fadeOut()
                )
                // 消费卡片区域的点击，避免穿透到 scrim 触发保存
                .pointerInput(Unit) { detectTapGestures { } },
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .weight(1f)
                        .padding(8.dp)
                        .focusRequester(focusRequester),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    singleLine = false,
                    maxLines = Int.MAX_VALUE,
                    // 回车键 = 保存（多行靠自动折行，不支持手动换行）
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSave(text) }),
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
                // 红色 ✗ = 丢弃
                IconButton(onClick = onDiscard) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "丢弃",
                        tint = Color(0xFFD32F2F)
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TaskEditorHostPreview() {
    TaskEditorHost(
        addingNew = true,
        editingTask = null,
        onSaveNew = {},
        onSaveEdit = { _, _ -> },
        onDiscard = {}
    )
}
```

- [ ] **Step 2: 编译确认通过**

Run: `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="<JDK17路径>" ./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL（此时浮层尚未接入界面，App 行为不变）。

- [ ] **Step 3: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/ui/TaskEditor.kt
git commit -m "feat: add TaskEditorHost overlay composable"
```

---

### Task 3: 把浮层接入 PendingScreen，移除内联 EditingCard

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt`

**Interfaces:**
- Consumes: `TaskEditorHost(...)`（Task 2）；`viewModel.saveNewTask/saveEditedTask/discardEditor/startAdd/startEdit`（Task 1）

- [ ] **Step 1: FAB 在编辑期间隐藏** — 修改 `PendingScreen` 的 `Scaffold(floatingActionButton = { ... })`

把 `floatingActionButton` 的 lambda 体用条件包裹，仅在非编辑态显示：
```kotlin
        floatingActionButton = {
            if (!addingNew && editingTaskId == null) {
                val view = LocalView.current
                FloatingActionButton(
                    onClick = { viewModel.startAdd() },
                    modifier = Modifier.onGloballyPositioned { coords ->
                        val b = coords.boundsInRoot()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            view.systemGestureExclusionRects = listOf(
                                AndroidRect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                            )
                        }
                    }
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "添加任务")
                }
            }
        }
```
（顺便移除原 `FAB_DEBUG` 日志；崩溃问题已修复，清理噪音。）

- [ ] **Step 2: 内容区包一层 Box 并叠加浮层；移除内联新增卡片** — 修改 Scaffold 的 content lambda

把原来的
```kotlin
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .windowInsetsPadding(WindowInsets.ime)
        ) {
            ... 标题 Row ...
            if (tasks.isEmpty() && !addingNew) {
                ... 空态 ...
            } else {
                LazyColumn(...) {
                    if (addingNew) {
                        item(key = "new_task_card") {
                            EditingCard( ... )
                        }
                    }
                    items(tasks, key = { it.id }) { task ->
                        if (task.id == editingTaskId) {
                            EditingCard( ... )
                        } else {
                            SwipeableTaskRow( ... )
                        }
                    }
                }
            }
        }
    }
```
替换为（用 `Box` 包裹列表与浮层；列表里删掉所有 `EditingCard` 分支；空态条件去掉 `&& !addingNew`）：
```kotlin
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp)
                    .windowInsetsPadding(WindowInsets.ime)
            ) {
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
                if (tasks.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("暂无待办 🎉", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(tasks, key = { it.id }) { task ->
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

            TaskEditorHost(
                addingNew = addingNew,
                editingTask = tasks.firstOrNull { it.id == editingTaskId },
                onSaveNew = { viewModel.saveNewTask(it) },
                onSaveEdit = { id, title -> viewModel.saveEditedTask(id, title) },
                onDiscard = { viewModel.discardEditor() }
            )
        }
    }
```

- [ ] **Step 3: 删除 `EditingCard` composable** — 移除 `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt` 中整个 `private fun EditingCard(...)`（约 315-376 行）及其不再使用的 import（如 `BasicTextField`、`onFocusChanged`、`KeyboardOptions`、`ImeAction`、`focusRequester`、`FocusRequester` 若别处未用）。

> 注：删 import 后由编译器报「unused」/「unresolved」反推；以 `assembleDebug` 通过为准，不要保留未使用 import。

- [ ] **Step 4: 编译确认通过**

Run: `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="<JDK17路径>" ./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 5: 真机手测清单**（装到设备：`./gradlew :app:installDebug`）

- [ ] 点 FAB → 浮层从顶部滑入 + 淡入、背景压暗、键盘自动弹起。
- [ ] 输入文字 → 回车 → 任务出现在列表顶部，浮层退出动画。
- [ ] 点 FAB → 不输入 → 点空白处 → 不创建任务、浮层关闭。
- [ ] 点 FAB → 输入文字 → 点红色 ✗ → 不创建任务、浮层关闭。
- [ ] 点短任务 → 浮层带原文打开 → 改文字 → 点空白 → 标题更新。
- [ ] 编辑时清空文字 → 点空白/回车 → 该任务被删除。
- [ ] 编辑时改了文字 → 点红色 ✗ → 原任务保持不变。
- [ ] 长任务：第一次点击展开全文，第二次点击才进浮层。
- [ ] 长文本输入 → 卡片随行数自动变高。
- [ ] 返回键：保存并关闭浮层（留意键盘弹起时可能需先收键盘再退浮层的两段式，记录实际表现）。
- [ ] 已完成页点任务 → 不进入编辑。
- [ ] 编辑期间 FAB 隐藏、列表滑动手势不可用。

- [ ] **Step 6: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt
git commit -m "feat: route add/edit through TaskEditorHost overlay; drop inline card"
```

---

## Self-Review（规划者自查）

- **Spec 覆盖**：
  - 浮层 + scrim + 靠顶卡片 + 滑入淡入 → Task 2 + Task 3 Step 2。
  - 保存三等价（回车/点空白/返回键）→ Task 2 `keyboardActions onDone` / scrim `detectTapGestures` / `BackHandler`，全部调用 `onSave(text)`。
  - 新增空→不创建、编辑空→删除、✗ 不写库 → Task 1 `saveNewTask`/`saveEditedTask`/`discardEditor` + 单测覆盖。
  - 多行自动折行、回车保存 → Task 2 `singleLine=false` + `ImeAction.Done`。
  - 编辑入口（短任务/长任务两段式）→ 沿用 `SwipeableTaskRow` 现有 `combinedClickable`，`onEdit` 接 `startEdit`（Task 3 Step 2 保留该 Row 不变）。
  - 已完成页不可编辑 → `CompletedScreen` 的 `onEdit = {}` 未改动。
  - 不引入数据模型/依赖变更 → 满足 Global Constraints。
- **占位符扫描**：无 TBD/TODO；除 `<JDK17路径>`（环境相关，由执行者按 memory 填）外，命令与代码均完整。
- **类型一致性**：`saveNewTask`/`saveEditedTask`/`discardEditor`/`startAdd`/`startEdit` 在 Task 1 定义、Task 3 调用，签名一致；`TaskEditorHost` 参数在 Task 2 定义、Task 3 调用一致；`widgetRefresher` 在 Task 1 定义并由 MainActivity 使用。

## 执行注意（流程）

- 从干净 `main` 起新分支 `feat/task-editor-overlay` 后再执行。
- 本次实现交由 **Sonnet** 执行（非 Opus）。若质量不达标 → 丢弃该分支，改用 Opus 重做。
