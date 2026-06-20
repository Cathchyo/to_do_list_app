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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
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

    // 同步计算当前会话快照：浮层一变可见就立即拿到正确的初始文本（编辑时即任务原文），
    // 不用 LaunchedEffect 延迟一帧——否则编辑卡片初次显示会是上一次的空白快照。
    val currentSession: EditorSession? = when {
        addingNew -> EditorSession(null, "")
        editingTask != null -> EditorSession(editingTask.id, editingTask.title)
        else -> null
    }
    // 关闭后保留上一次快照，供退出动画期间稳定显示。
    var lastSession by remember { mutableStateOf<EditorSession?>(null) }
    if (currentSession != null && currentSession != lastSession) {
        lastSession = currentSession
    }

    // 每次「打开」都自增的会话序号。用作 key 强制重建编辑器：上一次会话的退出动画
    // 未结束时若马上再打开，AnimatedVisibility 会复用旧实例并带着残留状态（已输入文本、
    // finished 标志）。换 key 后每个新会话都是全新实例，文本归零、可正常关闭。
    var openEpoch by remember { mutableIntStateOf(0) }
    var prevVisible by remember { mutableStateOf(false) }
    if (visible != prevVisible) {
        if (visible) openEpoch++
        prevVisible = visible
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        val s = currentSession ?: lastSession ?: return@AnimatedVisibility
        key(openEpoch) {
            EditorScrimAndCard(
                initialText = s.initialText,
                onSave = { text ->
                    if (s.editId == null) onSaveNew(text) else onSaveEdit(s.editId, text)
                },
                onDiscard = onDiscard
            )
        }
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun AnimatedVisibilityScope.EditorScrimAndCard(
    initialText: String,
    onSave: (String) -> Unit,
    onDiscard: () -> Unit
) {
    // 用 TextFieldValue 并把光标置于文本末尾；按 initialText 作 key，
    // 保证每次打开（尤其编辑已有任务）都重置为正确的原文与末尾光标。
    var value by remember(initialText) {
        mutableStateOf(TextFieldValue(initialText, TextRange(initialText.length)))
    }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current

    // 单一出口：无论保存还是丢弃，都先立刻收起键盘、再通知 VM 关闭，且只触发一次。
    // 立即 hide 键盘可让键盘与卡片「同时」退场，而不是卡片先消失、键盘后落下。
    var finished by remember { mutableStateOf(false) }
    fun finish(action: () -> Unit) {
        if (finished) return
        finished = true
        keyboard?.hide()
        action()
    }

    // 自动获焦弹键盘
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    // 返回键：键盘未弹起时由此兜底（键盘弹起时系统会先吞掉返回键去收键盘，
    // 此 BackHandler 收不到，改由下方 IME 监听处理）。
    // enabled = !finished：一旦开始关闭就停止拦截返回键，避免退出动画期间它继续
    // 「吃掉」返回键做空操作，导致用户要多按几次才能退出。
    BackHandler(enabled = !finished) { finish { onSave(value.text) } }

    // 监听键盘下落：按返回键收键盘时系统消费了返回事件、BackHandler 不触发，
    // 只能通过 IME inset 开始回落来感知「用户收起了键盘」，于此触发与点击空白处完全
    // 一致的保存+关闭，使返回键效果等同于点空白处。
    val imeBottom = WindowInsets.ime.getBottom(density)
    var imePeak by remember { mutableIntStateOf(0) }
    LaunchedEffect(imeBottom) {
        if (imeBottom > imePeak) imePeak = imeBottom
        // 键盘充分弹起后又明显回落（降到峰值 70% 以下）→ 视作用户收起键盘，保存并关闭。
        // 用阈值而非「==0」可在键盘刚开始下落时就触发，贴近「同时退场」。
        if (imePeak > 0 && imeBottom < imePeak * 0.7f) {
            finish { onSave(value.text) }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // scrim：点击 = 保存 + 关闭
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .pointerInput(Unit) { detectTapGestures { finish { onSave(value.text) } } }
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
                    value = value,
                    onValueChange = { value = it },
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
                    keyboardActions = KeyboardActions(onDone = { finish { onSave(value.text) } }),
                    decorationBox = { innerTextField ->
                        if (value.text.isEmpty()) {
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
                IconButton(onClick = { finish { onDiscard() } }) {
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
