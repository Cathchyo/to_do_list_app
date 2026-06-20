package com.example.todowidget.ui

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
import androidx.compose.foundation.layout.offset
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
