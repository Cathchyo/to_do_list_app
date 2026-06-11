# 交互优化实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 按 `docs/superpowers/specs/2026-06-11-interaction-polish-design.md` 优化小组件和主界面交互:小组件加大字体/点击区域/圆角背景/溢出提示,任务最新在前,app 内回车添加、整行点击、删除可撤销、空状态、标题计数、长文本截断。

**Architecture:** 数据层只改排序 SQL 和新增 `restore`;小组件重写 `TodoWidget.kt` 的布局;主界面重写 `TaskListScreen.kt`。无新依赖、无 schema 变更(Task 表结构不变,无需迁移)。

**Tech Stack:** Kotlin, Jetpack Compose (Material3), Glance AppWidget, Room, JUnit4。

**构建环境(本机必须):** 每条 gradlew 命令前设
`$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'; $env:GRADLE_USER_HOME = 'C:\GradleHome'`
(中文用户名导致测试 worker 崩溃,见 memory)。

---

### Task 1: 排序改为最新在前(未完成新→旧,已完成沉底)

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/data/TaskDao.kt:12-16`
- Modify: `app/src/test/kotlin/com/example/todowidget/data/FakeTaskDao.kt:11-12`
- Test: `app/src/test/kotlin/com/example/todowidget/data/TaskRepositoryTest.kt`

- [ ] **Step 1: 写失败测试**

在 `TaskRepositoryTest.kt` 末尾(类内)添加。注意:不能用两次 `repo.addTask()` 测时间排序——同一毫秒内 `createdAt` 会相同,必须通过 dao 显式指定 `createdAt`:

```kotlin
@Test
fun observeTasks_newestFirst() = runTest {
    val dao = FakeTaskDao()
    val repo = TaskRepository(dao)
    dao.insert(Task(title = "旧", createdAt = 1000))
    dao.insert(Task(title = "新", createdAt = 2000))
    val tasks = repo.observeTasks().first()
    assertEquals("新", tasks[0].title)
    assertEquals("旧", tasks[1].title)
}

@Test
fun observeTasks_sameCreatedAt_laterInsertFirst() = runTest {
    val dao = FakeTaskDao()
    val repo = TaskRepository(dao)
    dao.insert(Task(title = "先", createdAt = 1000))
    dao.insert(Task(title = "后", createdAt = 1000))
    assertEquals("后", repo.observeTasks().first()[0].title)
}
```

- [ ] **Step 2: 跑测试确认失败**

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'; $env:GRADLE_USER_HOME = 'C:\GradleHome'; .\gradlew.bat testDebugUnitTest --tests "com.example.todowidget.data.TaskRepositoryTest"
```

预期:`observeTasks_newestFirst` 和 `observeTasks_sameCreatedAt_laterInsertFirst` FAIL(当前升序)。

- [ ] **Step 3: 改实现**

`TaskDao.kt` 两个查询改为(`id DESC` 作同毫秒插入的次级排序):

```kotlin
@Query("SELECT * FROM tasks ORDER BY isDone ASC, createdAt DESC, id DESC")
fun observeAll(): Flow<List<Task>>

@Query("SELECT * FROM tasks ORDER BY isDone ASC, createdAt DESC, id DESC")
suspend fun getAll(): List<Task>
```

`FakeTaskDao.kt` 的 `sorted` 同步改为:

```kotlin
private fun sorted(list: List<Task>): List<Task> =
    list.sortedWith(
        compareBy<Task> { it.isDone }
            .thenByDescending { it.createdAt }
            .thenByDescending { it.id }
    )
```

- [ ] **Step 4: 跑测试确认全过**

同 Step 2 命令。预期:全部 PASS(已有的 `observeTasks_incompleteBeforeComplete` 也应仍然通过——已完成依旧沉底)。

- [ ] **Step 5: Commit**

```powershell
git add app/src/main/kotlin/com/example/todowidget/data/TaskDao.kt app/src/test/kotlin/com/example/todowidget/data/FakeTaskDao.kt app/src/test/kotlin/com/example/todowidget/data/TaskRepositoryTest.kt
git commit -m "feat: sort tasks newest first, completed sink to bottom"
```

---

### Task 2: Repository 支持恢复已删任务(撤销删除的数据层)

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/data/TaskRepository.kt`
- Modify: `app/src/test/kotlin/com/example/todowidget/data/FakeTaskDao.kt:20-24`
- Test: `app/src/test/kotlin/com/example/todowidget/data/TaskRepositoryTest.kt`

- [ ] **Step 1: 写失败测试**

```kotlin
@Test
fun restore_bringsBackTaskWithOriginalIdAndCreatedAt() = runTest {
    val dao = FakeTaskDao()
    val repo = TaskRepository(dao)
    val id = repo.addTask("误删")
    val task = dao.getById(id)!!
    repo.deleteTask(id)
    repo.restore(task)
    val restored = repo.observeTasks().first().single()
    assertEquals(id, restored.id)
    assertEquals(task.createdAt, restored.createdAt)
    assertEquals("误删", restored.title)
}
```

- [ ] **Step 2: 跑测试确认编译失败**

同 Task 1 Step 2 命令。预期:编译错误 `unresolved reference: restore`。

- [ ] **Step 3: 改实现**

`TaskRepository.kt` 添加:

```kotlin
/** 恢复一条被删除的任务(保留原 id 与 createdAt,用于撤销删除)。 */
suspend fun restore(task: Task) {
    dao.insert(task)
}
```

`FakeTaskDao.insert` 需对齐 Room 真实行为(显式 id 非 0 时按原 id 插入,0 才自增):

```kotlin
override suspend fun insert(task: Task): Long {
    val id = if (task.id != 0L) task.id else nextId++
    state.value = state.value + task.copy(id = id)
    return id
}
```

- [ ] **Step 4: 跑测试确认全过**

同 Task 1 Step 2 命令。预期:全部 PASS。

- [ ] **Step 5: Commit**

```powershell
git add app/src/main/kotlin/com/example/todowidget/data/TaskRepository.kt app/src/test/kotlin/com/example/todowidget/data/FakeTaskDao.kt app/src/test/kotlin/com/example/todowidget/data/TaskRepositoryTest.kt
git commit -m "feat: add TaskRepository.restore for undo delete"
```

---

### Task 3: 小组件改版(背景/字号/点击区域/计数/溢出提示)

无单元测试(Glance UI),以编译通过 + 装机手动验证为准。

**Files:**
- Create: `app/src/main/res/drawable/widget_bg.xml`
- Modify: `app/src/main/kotlin/com/example/todowidget/widget/TodoWidget.kt`(整文件重写)

- [ ] **Step 1: 新建圆角背景 drawable**

`app/src/main/res/drawable/widget_bg.xml`(minSdk 26 不能用 `GlanceModifier.cornerRadius`,该 API 仅 Android 12+,用 shape drawable 全版本兼容):

```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="#F8FFFFFF" />
    <corners android:radius="16dp" />
</shape>
```

- [ ] **Step 2: 重写 TodoWidget.kt**

要点:根 Column 设背景并整体可点进 app;每行拆成"☐"(18sp,clickable 在 padding 外层使触控区含 padding)和标题(16sp,单行省略,点进 app);标题显示未完成数;超 6 条加"还有 N 项…"。

```kotlin
package com.example.todowidget.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.todowidget.MainActivity
import com.example.todowidget.R
import com.example.todowidget.TodoApp

private const val MAX_ROWS = 6

class TodoWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repository = (context.applicationContext as TodoApp).repository
        val pending = repository.getTasks().filter { !it.isDone }
        val shown = pending.take(MAX_ROWS)
        val remaining = pending.size - shown.size

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(ImageProvider(R.drawable.widget_bg))
                    .clickable(actionStartActivity<MainActivity>())
                    .padding(12.dp)
            ) {
                Text(
                    text = if (pending.isEmpty()) "待办" else "待办 · ${pending.size}",
                    style = TextStyle(
                        color = ColorProvider(Color.Black),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(actionStartActivity<MainActivity>())
                )
                if (shown.isEmpty()) {
                    Text(
                        text = "暂无待办 🎉",
                        style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 16.sp),
                        modifier = GlanceModifier.padding(top = 8.dp)
                    )
                } else {
                    shown.forEach { task ->
                        Row(
                            modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "☐",
                                style = TextStyle(
                                    color = ColorProvider(Color.Black),
                                    fontSize = 18.sp
                                ),
                                modifier = GlanceModifier
                                    .clickable(
                                        actionRunCallback<ToggleTaskAction>(
                                            actionParametersOf(taskIdKey to task.id)
                                        )
                                    )
                                    .padding(end = 12.dp, top = 6.dp, bottom = 6.dp)
                            )
                            Text(
                                text = task.title,
                                style = TextStyle(
                                    color = ColorProvider(Color.Black),
                                    fontSize = 16.sp
                                ),
                                maxLines = 1,
                                modifier = GlanceModifier
                                    .defaultWeight()
                                    .clickable(actionStartActivity<MainActivity>())
                            )
                        }
                    }
                    if (remaining > 0) {
                        Text(
                            text = "还有 $remaining 项…",
                            style = TextStyle(color = ColorProvider(Color.Gray), fontSize = 14.sp),
                            modifier = GlanceModifier
                                .padding(top = 6.dp)
                                .clickable(actionStartActivity<MainActivity>())
                        )
                    }
                }
            }
        }
    }
}
```

- [ ] **Step 3: 编译验证**

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'; $env:GRADLE_USER_HOME = 'C:\GradleHome'; .\gradlew.bat assembleDebug
```

预期:BUILD SUCCESSFUL。

- [ ] **Step 4: Commit**

```powershell
git add app/src/main/res/drawable/widget_bg.xml app/src/main/kotlin/com/example/todowidget/widget/TodoWidget.kt
git commit -m "feat: widget rounded card, bigger text/touch targets, count and overflow hint"
```

---

### Task 4: 主界面改版(标题计数/回车添加/整行点击/截断/撤销/空状态)

无单元测试(Compose UI),以编译通过 + 装机手动验证为准。

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt`(加 `restore`)
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt`(整文件重写)

- [ ] **Step 1: TaskViewModel 加 restore**

在 `delete` 方法后添加(与其他方法一样要刷新小组件):

```kotlin
fun restore(task: Task) = viewModelScope.launch {
    repository.restore(task)
    refreshWidget()
}
```

- [ ] **Step 2: 重写 TaskListScreen.kt**

要点:标题"待办 · N";输入框 `ImeAction.Done` 回车添加(提供自定义 `KeyboardActions` 后 IME 不会自动收起,天然支持连续录入);整行 `clickable` 切换完成;标题 `maxLines = 2` 省略,完成态置灰;删除后 Snackbar 撤销(撤销用删除前持有的 `task` 对象原样恢复);空列表居中提示。

```kotlin
package com.example.todowidget.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.todowidget.data.Task
import kotlinx.coroutines.launch

@Composable
fun TaskListScreen(viewModel: TaskViewModel) {
    val tasks by viewModel.tasks.collectAsState()
    var input by remember { mutableStateOf("") }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val pendingCount = tasks.count { !it.isDone }

    fun submit() {
        viewModel.add(input)
        input = ""
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text(
                text = if (pendingCount > 0) "待办 · $pendingCount" else "待办",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("添加待办…") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )
                IconButton(onClick = { submit() }) {
                    Icon(Icons.Filled.Add, contentDescription = "添加")
                }
            }
            if (tasks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无待办 🎉", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(tasks, key = { it.id }) { task ->
                        TaskRow(
                            task = task,
                            onToggle = { viewModel.toggle(task.id) },
                            onDelete = {
                                viewModel.delete(task.id)
                                scope.launch {
                                    val result = snackbarHostState.showSnackbar(
                                        message = "已删除",
                                        actionLabel = "撤销",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        viewModel.restore(task)
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskRow(task: Task, onToggle: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onToggle() },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = task.isDone, onCheckedChange = { onToggle() })
        Text(
            text = task.title,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textDecoration = if (task.isDone) TextDecoration.LineThrough else null,
            color = if (task.isDone) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface
        )
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = "删除")
        }
    }
}
```

- [ ] **Step 3: 跑全部测试 + 编译**

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'; $env:GRADLE_USER_HOME = 'C:\GradleHome'; .\gradlew.bat testDebugUnitTest assembleDebug
```

预期:tests PASS,BUILD SUCCESSFUL。

- [ ] **Step 4: Commit**

```powershell
git add app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt
git commit -m "feat: app polish - enter to add, row tap toggle, undo delete, empty state, title count"
```

---

### Task 5: 装机手动验证清单

- [ ] `adb install -r app/build/outputs/apk/debug/app-debug.apk`(或把 APK 给用户安装)
- [ ] 小组件:白色圆角卡片背景;标题"待办 · N";字大;点 ☐ 勾选顺手;点标题文字/空白处进 app;长标题单行省略;>6 条时显示"还有 N 项…"
- [ ] App:新增任务出现在顶部;键盘回车直接添加且键盘不收起;点整行切换完成;完成的灰色划线沉底;长文本两行省略;删除后可撤销且位置不变;清空后显示"暂无待办 🎉"
- [ ] 小组件与 app 数据双向同步仍正常(app 改 → 小组件刷新;小组件勾选 → app 刷新)
