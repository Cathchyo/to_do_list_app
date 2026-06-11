package com.example.todowidget.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.compose
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.todowidget.data.Task
import com.example.todowidget.data.TaskRepository
import com.example.todowidget.widget.TodoWidget
import com.example.todowidget.widget.TodoWidgetReceiver
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TaskViewModel(
    private val repository: TaskRepository,
    private val appContext: Context
) : ViewModel() {

    val tasks: StateFlow<List<Task>> =
        repository.observeTasks().stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )

    // ColorOS 等厂商系统会冻结后台 WorkManager 会话，导致 Glance updateAll 的刷新
    // 请求被静默搁置；改为在前台进程内直接渲染 RemoteViews 并同步推送。
    @OptIn(ExperimentalGlanceApi::class)
    private suspend fun refreshWidget() {
        val widgetManager = AppWidgetManager.getInstance(appContext)
        val widgetIds = widgetManager.getAppWidgetIds(
            ComponentName(appContext, TodoWidgetReceiver::class.java)
        )
        if (widgetIds.isEmpty()) return
        val glanceManager = GlanceAppWidgetManager(appContext)
        val widget = TodoWidget()
        widgetIds.forEach { widgetId ->
            val glanceId = glanceManager.getGlanceIdBy(widgetId)
            widgetManager.updateAppWidget(widgetId, widget.compose(appContext, glanceId))
        }
    }

    fun add(title: String) = viewModelScope.launch {
        repository.addTask(title)
        refreshWidget()
    }

    fun toggle(id: Long) = viewModelScope.launch {
        repository.toggleDone(id)
        refreshWidget()
    }

    fun delete(id: Long) = viewModelScope.launch {
        repository.deleteTask(id)
        refreshWidget()
    }

    fun restore(task: Task) = viewModelScope.launch {
        repository.restore(task)
        refreshWidget()
    }
}
