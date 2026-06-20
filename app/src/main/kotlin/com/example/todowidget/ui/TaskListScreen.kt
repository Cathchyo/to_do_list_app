package com.example.todowidget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.snapTo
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
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import android.graphics.Rect as AndroidRect
import android.os.Build
import android.widget.Toast
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.todowidget.data.Task
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private enum class TodoScreen { Pending, Completed }

private enum class SwipeAnchor { Resting, Left, Right }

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
            val view = LocalView.current
            FloatingActionButton(
                onClick = {
                    android.util.Log.d("FAB_DEBUG", "onClick fired — touch reached app")
                    viewModel.startAdd()
                },
                modifier = Modifier.onGloballyPositioned { coords ->
                    val b = coords.boundsInRoot()
                    android.util.Log.d("FAB_DEBUG", "FAB bounds in root: ${b.left.toInt()},${b.top.toInt()} → ${b.right.toInt()},${b.bottom.toInt()}")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        view.systemGestureExclusionRects = listOf(
                            AndroidRect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
                        )
                        android.util.Log.d("FAB_DEBUG", "systemGestureExclusionRects registered")
                    }
                }
            ) {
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
                                onSave = { title -> viewModel.saveNewTask(title) },
                                onCancel = { viewModel.discardEditor() }
                            )
                        }
                    }

                    items(tasks, key = { it.id }) { task ->
                        if (task.id == editingTaskId) {
                            EditingCard(
                                initialText = task.title,
                                onSave = { newTitle -> viewModel.saveEditedTask(task.id, newTitle) },
                                onCancel = { viewModel.discardEditor() }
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
}

@Composable
private fun CompletedScreen(
    tasks: List<Task>,
    viewModel: TaskViewModel,
    onBack: () -> Unit
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val deleteTask = rememberBatchDeleter(snackbarHostState, viewModel)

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
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(tasks, key = { it.id }) { task ->
                        // 右滑即移回待办页（行带消除动画）
                        SwipeableTaskRow(
                            task = task,
                            onToggle = { viewModel.toggle(task.id) },
                            onDelete = { deleteTask(task) },
                            onEdit = {},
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

@Composable
private fun EditingCard(
    initialText: String,
    onSave: (String) -> Unit,
    onCancel: () -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    val focusRequester = remember { FocusRequester() }
    var isCancelling by remember { mutableStateOf(false) }
    var wasFocused by remember { mutableStateOf(false) }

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
                    if (focusState.isFocused) {
                        wasFocused = true
                    } else if (wasFocused && !isCancelling) {
                        // 只有卡片曾经真正获焦后再失焦才保存，
                        // 避免 Compose 初始化时的 clearFocus 误触发
                        onSave(text)
                    }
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
            snapAnimationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            decayAnimationSpec = exponentialDecay()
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
