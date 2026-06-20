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
