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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    private val _editingTaskId = MutableStateFlow<Long?>(null)
    val editingTaskId: StateFlow<Long?> = _editingTaskId.asStateFlow()

    private val _addingNew = MutableStateFlow(false)
    val addingNew: StateFlow<Boolean> = _addingNew.asStateFlow()

    fun startEdit(id: Long) {
        _addingNew.value = false
        _editingTaskId.value = id
    }

    fun saveEdit(id: Long, newTitle: String) = viewModelScope.launch {
        _editingTaskId.value = null
        repository.updateTask(id, newTitle)
        refreshWidget()
    }

    fun startAdd() {
        android.util.Log.d("FAB_DEBUG", "startAdd() called, setting addingNew=true")
        _editingTaskId.value = null
        _addingNew.value = true
        android.util.Log.d("FAB_DEBUG", "addingNew is now ${_addingNew.value}")
    }

    fun confirmAdd(title: String) = viewModelScope.launch {
        _addingNew.value = false
        repository.addTask(title)
        refreshWidget()
    }

    fun cancelEdit() {
        _editingTaskId.value = null
        _addingNew.value = false
    }

    // ColorOS 等厂商系统会冻结后台 WorkManager 会话，导致 Glance updateAll 的刷新
    // 请求被静默搁置；改为在前台进程内直接渲染 RemoteViews 并同步推送。
    @OptIn(ExperimentalGlanceApi::class)
    private suspend fun refreshWidget() {
        try {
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
        } catch (e: IllegalStateException) {
            // Glance 不允许并发 session（Another session has started），跳过本次刷新
            android.util.Log.w("TaskViewModel", "Widget refresh skipped: ${e.message}")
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
