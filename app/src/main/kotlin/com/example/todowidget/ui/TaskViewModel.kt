package com.example.todowidget.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.todowidget.data.Task
import com.example.todowidget.data.TaskRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TaskViewModel(
    private val repository: TaskRepository,
    private val refreshWidget: suspend () -> Unit = {}
) : ViewModel() {

    val tasks: StateFlow<List<Task>> =
        repository.observeTasks().stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )

    private val _editingTaskId = MutableStateFlow<Long?>(null)
    val editingTaskId: StateFlow<Long?> = _editingTaskId.asStateFlow()

    private val _addingNew = MutableStateFlow(false)
    val addingNew: StateFlow<Boolean> = _addingNew.asStateFlow()

    fun startAdd() {
        _editingTaskId.value = null
        _addingNew.value = true
    }

    fun startEdit(id: Long) {
        _addingNew.value = false
        _editingTaskId.value = id
    }

    /** 保存新任务：trim 后非空才创建；空则仅关闭浮层。 */
    fun saveNewTask(title: String) = viewModelScope.launch {
        _addingNew.value = false
        if (title.trim().isNotEmpty()) {
            repository.addTask(title)
            refreshWidget()
        }
    }

    /** 保存编辑：trim 后空 → 删除该任务；非空 → 更新标题。 */
    fun saveEditedTask(id: Long, title: String) = viewModelScope.launch {
        _editingTaskId.value = null
        if (title.trim().isEmpty()) {
            repository.deleteTask(id)
        } else {
            repository.updateTask(id, title)
        }
        refreshWidget()
    }

    /** 丢弃：不写库，仅关闭浮层（新增=不创建；编辑=保留原任务）。 */
    fun discardEditor() {
        _editingTaskId.value = null
        _addingNew.value = false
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
