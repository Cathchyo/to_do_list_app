# App 内滑动手势重做（露按钮+点确认）Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把列表行的左右滑动从「拖过阈值自动触发」改为 iOS 式「露按钮 + 点确认 + 全滑直提交」三档模型。

**Architecture:** 用 `AnchoredDraggableState` 的 **5 锚点**（删除提交 / 删除露按钮 / 原位 / 完成露按钮 / 完成提交）实现三档落定；行跟手指移动，露出的按钮可点确认，快速甩/大滑落到提交档直接执行。把「锚点→动作」抽成纯函数 `actionForAnchor` 做单测；行组件与一次只开一行的协调拆分到独立文件 `SwipeReveal.kt`。

**Tech Stack:** Kotlin, Jetpack Compose (Foundation `AnchoredDraggable`, Material3), JUnit4。

对应设计文档：`docs/superpowers/specs/2026-06-20-swipe-reveal-actions-design.md`

## Global Constraints

- 构建环境（中文用户名坑）：所有 gradle 命令必须带 `GRADLE_USER_HOME=/c/GradleHome` 且显式 `JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"`（JDK 17），否则测试 worker 崩溃。
- 不新增第三方依赖；只用 `app/build.gradle.kts` 已有的库；不改 `build.gradle.kts`。
- 图标仅用 material-icons-core 已有的（项目现用 `Add/Check/CheckCircle/Delete` 与 AutoMirrored `ArrowBack`）。
- `minSdk = 26`、`jvmTarget = "17"`。
- 不改数据模型、编辑浮层、桌面小组件。
- 在当前分支 `feat/task-editor-overlay` 上继续提交，不 push。
- 单元测试命令：
  `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:testDebugUnitTest`
- 编译命令：
  `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:assembleDebug`
- 装机命令：
  `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:installDebug`

## 文件结构

- **新增** `app/src/main/kotlin/com/example/todowidget/ui/SwipeReveal.kt` — 拥有全部滑动相关：`RevealAnchor` 枚举、`SwipeRevealAction` 枚举、纯函数 `actionForAnchor`、可复用行组件 `SwipeRevealRow`。
- **新增** `app/src/test/kotlin/com/example/todowidget/ui/SwipeRevealTest.kt` — `actionForAnchor` 单测。
- **改写** `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt` — `PendingScreen`/`CompletedScreen` 改用 `SwipeRevealRow` + 一次只开一行状态；删除旧 `SwipeableTaskRow` 与旧 `enum SwipeAnchor`。

---

### Task 1: 滑动核心枚举与动作映射（纯逻辑 + 单测）

**Files:**
- Create: `app/src/main/kotlin/com/example/todowidget/ui/SwipeReveal.kt`
- Test: `app/src/test/kotlin/com/example/todowidget/ui/SwipeRevealTest.kt`

**Interfaces:**
- Produces:
  - `internal enum class RevealAnchor { DeleteCommit, DeleteReveal, Rest, CompleteReveal, CompleteCommit }`
  - `internal enum class SwipeRevealAction { Leading, Delete }`
  - `internal fun actionForAnchor(anchor: RevealAnchor): SwipeRevealAction?`

- [ ] **Step 1: 写失败测试** — 新建 `app/src/test/kotlin/com/example/todowidget/ui/SwipeRevealTest.kt`

```kotlin
package com.example.todowidget.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SwipeRevealTest {

    @Test
    fun completeCommit_mapsToLeading() {
        assertEquals(SwipeRevealAction.Leading, actionForAnchor(RevealAnchor.CompleteCommit))
    }

    @Test
    fun deleteCommit_mapsToDelete() {
        assertEquals(SwipeRevealAction.Delete, actionForAnchor(RevealAnchor.DeleteCommit))
    }

    @Test
    fun completeReveal_mapsToNull() {
        assertNull(actionForAnchor(RevealAnchor.CompleteReveal))
    }

    @Test
    fun deleteReveal_mapsToNull() {
        assertNull(actionForAnchor(RevealAnchor.DeleteReveal))
    }

    @Test
    fun rest_mapsToNull() {
        assertNull(actionForAnchor(RevealAnchor.Rest))
    }
}
```

- [ ] **Step 2: 跑测试确认失败**

Run: `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:testDebugUnitTest`
Expected: 编译失败/FAIL —— `RevealAnchor`、`SwipeRevealAction`、`actionForAnchor` 尚不存在。

- [ ] **Step 3: 写实现** — 新建 `app/src/main/kotlin/com/example/todowidget/ui/SwipeReveal.kt`

```kotlin
package com.example.todowidget.ui

/**
 * 行可拖到的 5 个锚点（offset 约定：正 = 行右移露左侧「完成」；负 = 行左移露右侧「删除」）：
 * 提交档（DeleteCommit/CompleteCommit）= 直接执行动作；露按钮档（*Reveal）= 停住等点击；Rest = 关闭。
 */
internal enum class RevealAnchor { DeleteCommit, DeleteReveal, Rest, CompleteReveal, CompleteCommit }

/** 落定到提交档时应执行的动作。Leading = 完成/恢复（toggle）；Delete = 删除。 */
internal enum class SwipeRevealAction { Leading, Delete }

/** 落定锚点 → 应执行的动作；露按钮档与原位返回 null（不直接执行）。 */
internal fun actionForAnchor(anchor: RevealAnchor): SwipeRevealAction? = when (anchor) {
    RevealAnchor.CompleteCommit -> SwipeRevealAction.Leading
    RevealAnchor.DeleteCommit -> SwipeRevealAction.Delete
    RevealAnchor.CompleteReveal, RevealAnchor.DeleteReveal, RevealAnchor.Rest -> null
}
```

- [ ] **Step 4: 跑测试确认通过**

Run: `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:testDebugUnitTest`
Expected: PASS（含原有测试 + 5 个 `SwipeRevealTest`）。

- [ ] **Step 5: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/ui/SwipeReveal.kt \
        app/src/test/kotlin/com/example/todowidget/ui/SwipeRevealTest.kt
git commit -m "feat: swipe reveal anchors + action mapping (tested)"
```

---

### Task 2: `SwipeRevealRow` 行组件

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/SwipeReveal.kt`（追加组件）

**Interfaces:**
- Consumes: `RevealAnchor`、`SwipeRevealAction`、`actionForAnchor`（Task 1）
- Produces:
  - `@Composable internal fun LazyItemScope.SwipeRevealRow(task: Task, leadingLabel: String, leadingIcon: ImageVector, leadingColor: Color, onLeadingAction: () -> Unit, onDelete: () -> Unit, onEdit: () -> Unit, isOpen: Boolean, onOpenChange: (Boolean) -> Unit, swipeEnabled: Boolean)`

- [ ] **Step 1: 追加组件代码** — 在 `app/src/main/kotlin/com/example/todowidget/ui/SwipeReveal.kt` 顶部补 import、文件末尾加组件

文件顶部 `package` 行下方加入这些 import：

```kotlin
import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.todowidget.data.Task
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
```

文件末尾追加组件：

```kotlin
private val DeleteColor = Color(0xFFD32F2F)
private val ButtonWidth = 80.dp

/**
 * 露按钮式可滑动行：右滑露左侧 leading 按钮（完成/恢复），左滑露右侧删除按钮。
 * 松手按拖动距离落到 Rest / Reveal（停住等点击）/ Commit（直接执行）三档。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LazyItemScope.SwipeRevealRow(
    task: Task,
    leadingLabel: String,
    leadingIcon: ImageVector,
    leadingColor: Color,
    onLeadingAction: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    isOpen: Boolean,
    onOpenChange: (Boolean) -> Unit,
    swipeEnabled: Boolean
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val state = remember {
        AnchoredDraggableState(
            initialValue = RevealAnchor.Rest,
            positionalThreshold = { totalDistance -> totalDistance * 0.5f },
            velocityThreshold = { with(density) { 1000.dp.toPx() } },
            snapAnimationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            decayAnimationSpec = exponentialDecay()
        )
    }

    var rowWidth by remember { mutableFloatStateOf(0f) }
    val buttonPx = with(density) { ButtonWidth.toPx() }

    // 尺寸已知后设置 5 锚点
    LaunchedEffect(rowWidth, buttonPx) {
        if (rowWidth > 0f) {
            state.updateAnchors(DraggableAnchors {
                RevealAnchor.DeleteCommit at -rowWidth
                RevealAnchor.DeleteReveal at -buttonPx
                RevealAnchor.Rest at 0f
                RevealAnchor.CompleteReveal at buttonPx
                RevealAnchor.CompleteCommit at rowWidth
            })
        }
    }

    // 落定到提交档 → 执行动作并回正；落定到露按钮/原位 → 上报开合状态
    LaunchedEffect(state.currentValue) {
        when (actionForAnchor(state.currentValue)) {
            SwipeRevealAction.Leading -> { onLeadingAction(); state.snapTo(RevealAnchor.Rest) }
            SwipeRevealAction.Delete -> { onDelete(); state.snapTo(RevealAnchor.Rest) }
            null -> onOpenChange(
                state.currentValue == RevealAnchor.CompleteReveal ||
                    state.currentValue == RevealAnchor.DeleteReveal
            )
        }
    }

    // 外部要求收起（别的行打开 / 列表滚动 / 打开编辑浮层）
    LaunchedEffect(isOpen) {
        if (!isOpen &&
            (state.currentValue == RevealAnchor.CompleteReveal ||
                state.currentValue == RevealAnchor.DeleteReveal)
        ) {
            state.animateTo(RevealAnchor.Rest)
        }
    }

    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var hasOverflow by remember { mutableStateOf(false) }

    val rawOffset = if (state.offset.isNaN()) 0f else state.offset

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .animateItem()
            .onSizeChanged { rowWidth = it.width.toFloat() }
    ) {
        // 左侧 leading 按钮（右滑露出）
        if (rawOffset > 0f) {
            Box(modifier = Modifier.matchParentSize(), contentAlignment = Alignment.CenterStart) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(ButtonWidth)
                        .background(leadingColor)
                        .clickable { onLeadingAction() },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(leadingIcon, contentDescription = leadingLabel, tint = Color.White)
                    Text(leadingLabel, color = Color.White, fontSize = 12.sp)
                }
            }
        }

        // 右侧删除按钮（左滑露出）
        if (rawOffset < 0f) {
            Box(modifier = Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(ButtonWidth)
                        .background(DeleteColor)
                        .clickable { onDelete() },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = "删除", tint = Color.White)
                    Text("删除", color = Color.White, fontSize = 12.sp)
                }
            }
        }

        // 行内容（可拖层），不透明背景遮住未露出侧
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(rawOffset.roundToInt(), 0) }
                .background(MaterialTheme.colorScheme.surface)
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
                                state.currentValue != RevealAnchor.Rest ->
                                    scope.launch { state.animateTo(RevealAnchor.Rest) }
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

- [ ] **Step 2: 编译确认通过**

Run: `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL（组件尚未接入，App 行为不变）。
若 `androidx.compose.foundation.gestures.animateTo` 报找不到：删除该 import，改在调用处用 `state.anchoredDrag { ... }` 不便——实际 `animateTo` 为 `AnchoredDraggableState` 扩展，正常存在；如仍失败说明版本差异，改用 `state.snapTo(RevealAnchor.Rest)`（去掉平滑、直接回正）。

- [ ] **Step 3: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/ui/SwipeReveal.kt
git commit -m "feat: add SwipeRevealRow composable"
```

---

### Task 3: 接入 PendingScreen（待办页）

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt`

**Interfaces:**
- Consumes: `SwipeRevealRow`（Task 2）

- [ ] **Step 1: 加「一次只开一行」状态与收起触发** — 在 `PendingScreen` 的 `rememberBatchDeleter(...)` 那一行之后插入

```kotlin
    var openRowId by remember { mutableStateOf<Long?>(null) }

    // 列表滚动时收起已打开的行
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) openRowId = null
    }
    // 打开编辑/新增浮层时收起所有露出的按钮
    LaunchedEffect(addingNew, editingTaskId) {
        if (addingNew || editingTaskId != null) openRowId = null
    }
```

- [ ] **Step 2: 替换列表项为 SwipeRevealRow** — 把 `PendingScreen` 里 `items(tasks, key = { it.id }) { task -> SwipeableTaskRow(...) }` 整块替换为

```kotlin
                        items(tasks, key = { it.id }) { task ->
                            SwipeRevealRow(
                                task = task,
                                leadingLabel = "完成",
                                leadingIcon = Icons.Filled.Check,
                                leadingColor = Color(0xFF388E3C),
                                onLeadingAction = { viewModel.toggle(task.id) },
                                onDelete = { deleteTask(task) },
                                onEdit = { viewModel.startEdit(task.id) },
                                isOpen = openRowId == task.id,
                                onOpenChange = { open ->
                                    openRowId = if (open) task.id
                                    else if (openRowId == task.id) null else openRowId
                                },
                                swipeEnabled = editingTaskId == null && !addingNew
                            )
                        }
```

- [ ] **Step 3: 编译确认通过**

Run: `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL（`CompletedScreen` 仍用旧 `SwipeableTaskRow`，故旧组件暂不删除）。

- [ ] **Step 4: 真机手测（待办页）** — 装机：`installDebug`

- [ ] 轻滑放手 → 弹回，无动作。
- [ ] 右滑到露出「完成」放手 → 停住；点「完成」按钮 → 任务完成离开待办页。
- [ ] 左滑到露出「删除」放手 → 停住；点「删除」按钮 → 删除 + 撤销 Snackbar。
- [ ] 大幅右滑 / 快速右甩 → 直接完成，行滑出。
- [ ] 大幅左滑 / 快速左甩 → 直接删除。
- [ ] 打开 A 行的按钮后去滑 B 行 → A 自动收起。
- [ ] 行打开时点标题 → 收起（不进编辑）。
- [ ] 滚动列表 → 已打开的行收起。
- [ ] 长文本：行关闭时点一次展开、再点进编辑；长按复制正常。
- [ ] 点 FAB 新建/点任务编辑时无法滑动；打开浮层时已露出的按钮收起。

- [ ] **Step 5: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt
git commit -m "feat: route pending list through SwipeRevealRow"
```

---

### Task 4: 接入 CompletedScreen + 移除旧实现

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt`

**Interfaces:**
- Consumes: `SwipeRevealRow`（Task 2）

- [ ] **Step 1: CompletedScreen 加 listState 与开合状态** — 把 `CompletedScreen` 开头

```kotlin
    val snackbarHostState = remember { SnackbarHostState() }
    val deleteTask = rememberBatchDeleter(snackbarHostState, viewModel)
```
替换为
```kotlin
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val deleteTask = rememberBatchDeleter(snackbarHostState, viewModel)
    var openRowId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) openRowId = null
    }
```

- [ ] **Step 2: 给 CompletedScreen 的 LazyColumn 接 listState 并换行组件** — 把其 `LazyColumn(modifier = ...) { items(...) { SwipeableTaskRow(...) } }` 整块替换为

```kotlin
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(tasks, key = { it.id }) { task ->
                        SwipeRevealRow(
                            task = task,
                            leadingLabel = "恢复",
                            leadingIcon = Icons.Filled.Refresh,
                            leadingColor = Color(0xFF1976D2),
                            onLeadingAction = { viewModel.toggle(task.id) },
                            onDelete = { deleteTask(task) },
                            onEdit = {},
                            isOpen = openRowId == task.id,
                            onOpenChange = { open ->
                                openRowId = if (open) task.id
                                else if (openRowId == task.id) null else openRowId
                            },
                            swipeEnabled = true
                        )
                    }
                }
```

注：`Icons.Filled.Refresh` 属 material-icons-core；若编译报找不到该图标，改用 `Icons.AutoMirrored.Filled.ArrowBack`（语义：移回待办），并相应加/留其 import。

- [ ] **Step 3: 删除旧实现** — 删除 `TaskListScreen.kt` 中整个 `private fun LazyItemScope.SwipeableTaskRow(...)` 函数，以及顶部 `private enum class SwipeAnchor { Resting, Left, Right }`。

- [ ] **Step 4: 加缺失 import、删未使用 import** — 确保 `TaskListScreen.kt` 含 `import androidx.compose.material.icons.filled.Refresh`（若用 Refresh）；并删除仅旧 `SwipeableTaskRow` 用到、现已无引用的 import（由编译器 unused/unresolved 反推，例如 `AnchoredDraggableState`、`DraggableAnchors`、`anchoredDraggable`、`snapTo`、`Orientation`、`exponentialDecay`、`spring`、`Spring`、`combinedClickable`、`mutableFloatStateOf`、`onSizeChanged`、`AnnotatedString`、`TextDecoration`、`TextOverflow`、`IntOffset`、`roundToInt`、`LocalClipboardManager`、`background`、`Toast`、`ExperimentalFoundationApi`、`LazyItemScope` 等——以 `assembleDebug` 通过且无未使用 import 为准）。

- [ ] **Step 5: 编译确认通过**

Run: `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL。

- [ ] **Step 6: 真机手测（已完成页）** — 装机：`installDebug`

- [ ] 已完成页右滑露「恢复」→ 点击 → 任务移回待办页。
- [ ] 已完成页左滑露「删除」→ 点击 → 删除 + 撤销。
- [ ] 大滑/快速甩 → 恢复或删除直接执行。
- [ ] 一次只开一行、滚动收起，行为与待办页一致。
- [ ] 待办页功能回归正常（与 Task 3 清单一致）。

- [ ] **Step 7: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt
git commit -m "feat: route completed list through SwipeRevealRow; remove old swipe row"
```

---

## Self-Review（规划者自查）

- **Spec 覆盖：**
  - 三档模型（小/中/大滑）→ Task 2 的 5 锚点 + `positionalThreshold`/`velocityThreshold` + `actionForAnchor`（Task 1 单测）。
  - 露按钮 + 点确认 → Task 2 的两个 `clickable` 按钮。
  - 点标题收起 / 滚动收起 / 一次只开一行 → Task 2 的标题 `onClick` + Task 3/4 的 `openRowId` + `isScrollInProgress`。
  - 已完成页镜像（恢复/删除）→ Task 4。
  - 与编辑浮层衔接（禁用滑动、打开浮层收起）→ `swipeEnabled` 透传 + Task 3 的 `LaunchedEffect(addingNew, editingTaskId)`。
  - 长按复制 / 长文本展开后编辑 → Task 2 的 `combinedClickable` 保留原逻辑。
  - 删除撤销 Snackbar、`animateItem` 移出 → 复用 `rememberBatchDeleter` + `animateItem`。
- **占位符扫描：** 无 TBD/TODO；除 `Refresh` 图标的明确小回退说明外，代码与命令均完整。
- **类型一致性：** `RevealAnchor`/`SwipeRevealAction`/`actionForAnchor`（Task 1）→ Task 2 使用；`SwipeRevealRow` 签名（Task 2）→ Task 3/4 调用参数一致（`leadingLabel/leadingIcon/leadingColor/onLeadingAction/onDelete/onEdit/isOpen/onOpenChange/swipeEnabled`）。

## 执行注意

- 分支 `feat/task-editor-overlay`，逐任务提交、不 push。
- Task 3/4 的手测由用户在真机执行；Sonnet 只做到编译通过 + 提交，不声称手测通过。
