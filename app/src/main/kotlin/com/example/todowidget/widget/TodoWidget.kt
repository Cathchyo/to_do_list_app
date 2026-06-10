package com.example.todowidget.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.todowidget.MainActivity
import com.example.todowidget.TodoApp

class TodoWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repository = (context.applicationContext as TodoApp).repository
        val tasks = repository.getTasks().filter { !it.isDone }.take(6)

        provideContent {
            Column(modifier = GlanceModifier.fillMaxSize().padding(8.dp)) {
                Text(
                    text = "待办",
                    style = TextStyle(color = ColorProvider(Color.Black)),
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(actionStartActivity<MainActivity>())
                )
                if (tasks.isEmpty()) {
                    Text(
                        text = "暂无待办 🎉",
                        style = TextStyle(color = ColorProvider(Color.Gray))
                    )
                } else {
                    tasks.forEach { task ->
                        Row(modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp)) {
                            Text(
                                text = "☐ ${task.title}",
                                style = TextStyle(color = ColorProvider(Color.Black)),
                                modifier = GlanceModifier.clickable(
                                    actionRunCallback<ToggleTaskAction>(
                                        actionParametersOf(taskIdKey to task.id)
                                    )
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}
