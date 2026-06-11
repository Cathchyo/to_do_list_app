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
            // 根 Column 整体可点进 app；行内的 checkbox / 标题各自的 clickable 会覆盖它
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
                            // padding 在 clickable 同一视图上，触控区随之撑大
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
