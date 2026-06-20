package com.example.todowidget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import android.graphics.Rect as AndroidRect
import android.os.Build
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.example.todowidget.data.Task
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private enum class TodoScreen { Pending, Completed }

@Composable
fun TaskListScreen(viewModel: TaskViewModel) {
    val tasks by viewModel.tasks.collectAsState()
    var screen by rememberSaveable { mutableStateOf(TodoScreen.Pending) }

    // DAO 已按 createdAt 倒序返回，过滤后仍是「新→旧」
    val pending = tasks.filter { !it.isDone }
    val completed = tasks.filter { it.isDone }

    // 在已完成页按系统返回键回到待办页
    BackHandler(enabled = screen == TodoScreen.Completed) { screen = TodoScreen.Pending }

    when (screen) {
        TodoScreen.Pending -> PendingScreen(
            tasks = pending,
            completedCount = completed.size,
            viewModel = viewModel,
            onOpenCompleted = { screen = TodoScreen.Completed }
        )
        TodoScreen.Completed -> CompletedScreen(
            tasks = completed,
            viewModel = viewModel,
            onBack = { screen = TodoScreen.Pending }
        )
    }
}

@Composable
private fun PendingScreen(
    tasks: List<Task>,
    completedCount: Int,
    viewModel: TaskViewModel,
    onOpenCompleted: () -> Unit
) {
    val editingTaskId by viewModel.editingTaskId.collectAsState()
    val addingNew by viewModel.addingNew.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val deleteTask = rememberBatchDeleter(snackbarHostState, viewModel)

    // 成功新增任务后把列表平滑滚到顶部，让用户看到刚加的任务（新任务排在最前）。
    LaunchedEffect(Unit) {
        viewModel.scrollToTop.collect {
            listState.animateScrollToItem(0)
        }
    }

    // 一次只开一行：记录当前露出按钮的行
    var openRowId by remember { mutableStateOf<Long?>(null) }
    // 列表滚动时收起已打开的行
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) openRowId = null
    }
    // 打开编辑/新增浮层时收起所有露出的按钮
    LaunchedEffect(addingNew, editingTaskId) {
        if (addingNew || editingTaskId != null) openRowId = null
    }

    // ColorOS doesn't honour systemGestureExclusionRects for its proprietary gesture layer
    // above the mandatory zone. Compute a safe bottom inset that lifts the FAB clear of it.
    val density = LocalDensity.current
    val mandatoryPx = WindowInsets.mandatorySystemGestures.getBottom(density)
    val navBarPx = WindowInsets.navigationBars.getBottom(density)
    val safeBottomInset = remember(mandatoryPx, navBarPx, density) {
        val extraPx = with(density) { 64.dp.roundToPx() }
        maxOf(mandatoryPx, navBarPx) + extraPx
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(bottom = safeBottomInset),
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
}

@Composable
private fun CompletedScreen(
    tasks: List<Task>,
    viewModel: TaskViewModel,
    onBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val deleteTask = rememberBatchDeleter(snackbarHostState, viewModel)
    var openRowId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) openRowId = null
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 12.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
                Text(
                    text = if (tasks.isNotEmpty()) "已完成 · ${tasks.size}" else "已完成",
                    style = MaterialTheme.typography.headlineSmall
                )
            }
            if (tasks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("还没有已完成的待办", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(tasks, key = { it.id }) { task ->
                        // 右滑露「恢复」移回待办页，左滑露「删除」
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
            }
        }
    }
}

/**
 * 返回一个删除回调：连续删除会累积到同一个撤销提示里，显示「已删除 N 项」，
 * 撤销时一次性恢复全部，避免逐条弹出多个 Snackbar。
 */
@Composable
private fun rememberBatchDeleter(
    snackbarHostState: SnackbarHostState,
    viewModel: TaskViewModel
): (Task) -> Unit {
    val scope = rememberCoroutineScope()
    val pendingDeleted = remember { mutableStateListOf<Task>() }
    var deleteJob by remember { mutableStateOf<Job?>(null) }
    return { task ->
        viewModel.delete(task.id)
        pendingDeleted.add(task)
        deleteJob?.cancel()
        deleteJob = scope.launch {
            val count = pendingDeleted.size
            val result = snackbarHostState.showSnackbar(
                message = if (count == 1) "已删除" else "已删除 $count 项",
                actionLabel = "撤销",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                pendingDeleted.asReversed().forEach { viewModel.restore(it) }
            }
            pendingDeleted.clear()
        }
    }
}
