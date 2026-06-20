package com.example.todowidget.widget

import android.content.Context
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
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
            GlanceTheme {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(GlanceTheme.colors.background)
                        .cornerRadius(16.dp)
                        .clickable(actionStartActivity<MainActivity>())
                        .padding(12.dp)
                ) {
                    // 标题行：「待办」+ 数字徽章
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "待办",
                            style = TextStyle(
                                color = GlanceTheme.colors.onBackground,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = GlanceModifier
                                .defaultWeight()
                                .clickable(actionStartActivity<MainActivity>())
                        )
                        if (pending.isNotEmpty()) {
                            Box(
                                modifier = GlanceModifier
                                    .background(GlanceTheme.colors.primaryContainer)
                                    .cornerRadius(12.dp)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = pending.size.toString(),
                                    style = TextStyle(
                                        color = GlanceTheme.colors.onPrimaryContainer,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                            }
                        }
                    }

                    Spacer(modifier = GlanceModifier.height(8.dp))

                    if (shown.isEmpty()) {
                        Text(
                            text = "暂无待办 🎉",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 15.sp
                            ),
                            modifier = GlanceModifier.padding(top = 8.dp)
                        )
                    } else {
                        shown.forEachIndexed { index, task ->
                            if (index > 0) Spacer(modifier = GlanceModifier.height(8.dp))
                            Row(
                                modifier = GlanceModifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 空心圆勾选框：点击 = 完成（撑大触控区）
                                Box(
                                    modifier = GlanceModifier
                                        .clickable(
                                            actionRunCallback<ToggleTaskAction>(
                                                actionParametersOf(taskIdKey to task.id)
                                            )
                                        )
                                        .padding(top = 6.dp, bottom = 6.dp, end = 12.dp)
                                ) {
                                    Image(
                                        provider = ImageProvider(R.drawable.ic_check_circle_outline),
                                        contentDescription = "完成",
                                        colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                                        modifier = GlanceModifier.size(22.dp)
                                    )
                                }
                                Text(
                                    text = task.title,
                                    style = TextStyle(
                                        color = GlanceTheme.colors.onSurface,
                                        fontSize = 15.sp
                                    ),
                                    maxLines = 1,
                                    modifier = GlanceModifier
                                        .defaultWeight()
                                        .clickable(actionStartActivity<MainActivity>())
                                )
                            }
                        }
                        if (remaining > 0) {
                            Spacer(modifier = GlanceModifier.height(6.dp))
                            Text(
                                text = "还有 $remaining 项…",
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = 13.sp
                                ),
                                modifier = GlanceModifier
                                    .clickable(actionStartActivity<MainActivity>())
                            )
                        }
                    }
                }
            }
        }
    }
}
