package com.example.todowidget.widget

import android.content.Context
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.todowidget.TodoApp

class TodoWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: androidx.glance.GlanceId) {
        val repository = (context.applicationContext as TodoApp).repository
        val tasks = repository.getTasks().filter { !it.isDone }.take(6)

        provideContent {
            Column(modifier = GlanceModifier.fillMaxSize().padding(8.dp)) {
                Text(
                    text = "待办",
                    style = TextStyle(color = ColorProvider(Color.Black))
                )
                if (tasks.isEmpty()) {
                    Text(
                        text = "暂无待办 🎉",
                        style = TextStyle(color = ColorProvider(Color.Gray))
                    )
                } else {
                    tasks.forEach { task ->
                        Text(
                            text = "• ${task.title}",
                            style = TextStyle(color = ColorProvider(Color.Black))
                        )
                    }
                }
            }
        }
    }
}
