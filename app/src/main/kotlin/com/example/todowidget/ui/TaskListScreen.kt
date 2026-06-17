package com.example.todowidget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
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
import android.widget.Toast
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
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
    var input by remember { mutableStateOf("") }
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val deleteTask = rememberBatchDeleter(snackbarHostState, viewModel)

    // 新增任务后请求滚到顶部；真正滚动要等列表里出现新任务（插入是异步的），
    // 否则会滚到旧的第一项，新任务被顶到可视区域上方反而看不见。
    var scrollToTopRequested by remember { mutableStateOf(false) }
    val topTaskId = tasks.firstOrNull()?.id
    LaunchedEffect(topTaskId, scrollToTopRequested) {
        if (scrollToTopRequested && tasks.isNotEmpty()) {
            listState.animateScrollToItem(0)
            scrollToTopRequested = false
        }
    }

    fun submit() {
        if (input.isBlank()) return
        // singleLine 输入框已剥离换行，一次回车只会新增一条任务
        viewModel.add(input)
        input = ""
        scrollToTopRequested = true
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Text(
                text = if (tasks.isNotEmpty()) "待办 · ${tasks.size}" else "待办",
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
                    // 自定义 onDone 后 IME 不会自动收起，支持连续录入
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )
                IconButton(onClick = { submit() }) {
                    Icon(Icons.Filled.Add, contentDescription = "添加")
                }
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
                        TaskRow(
                            task = task,
                            onToggle = { viewModel.toggle(task.id) },
                            onDelete = { deleteTask(task) }
                        )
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
                        // 取消勾选即移回待办页（行带消除动画）
                        TaskRow(
                            task = task,
                            onToggle = { viewModel.toggle(task.id) },
                            onDelete = { deleteTask(task) }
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LazyItemScope.TaskRow(task: Task, onToggle: () -> Unit, onDelete: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    // 完成状态只由勾选框控制；点文字展开/收起全文，长按复制整条文字
    var expanded by remember { mutableStateOf(false) }
    Row(
        // animateItem：删除/移动时平滑淡出并补位，而不是生硬跳动
        modifier = Modifier.fillMaxWidth().animateItem(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = task.isDone, onCheckedChange = { onToggle() })
        Text(
            text = task.title,
            modifier = Modifier.weight(1f).combinedClickable(
                onClick = { expanded = !expanded },
                onLongClick = {
                    clipboard.setText(AnnotatedString(task.title))
                    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                }
            ),
            maxLines = if (expanded) Int.MAX_VALUE else 1,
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
