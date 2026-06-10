package com.example.todowidget.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.todowidget.data.Task
import com.example.todowidget.data.TaskRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TaskViewModel(private val repository: TaskRepository) : ViewModel() {

    val tasks: StateFlow<List<Task>> =
        repository.observeTasks().stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )

    fun add(title: String) = viewModelScope.launch { repository.addTask(title) }
    fun toggle(id: Long) = viewModelScope.launch { repository.toggleDone(id) }
    fun delete(id: Long) = viewModelScope.launch { repository.deleteTask(id) }
}
