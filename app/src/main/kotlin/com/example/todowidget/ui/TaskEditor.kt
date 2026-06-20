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
