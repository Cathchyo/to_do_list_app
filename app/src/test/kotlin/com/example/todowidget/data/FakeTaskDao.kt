package com.example.todowidget.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeTaskDao : TaskDao {
    private val state = MutableStateFlow<List<Task>>(emptyList())
    private var nextId = 1L

    private fun sorted(list: List<Task>): List<Task> =
        list.sortedWith(
            compareBy<Task> { it.isDone }
                .thenByDescending { it.createdAt }
                .thenByDescending { it.id }
        )

    override fun observeAll(): Flow<List<Task>> = state.map { sorted(it) }

    override suspend fun getAll(): List<Task> = sorted(state.value)

    override suspend fun getById(id: Long): Task? = state.value.find { it.id == id }

    override suspend fun insert(task: Task): Long {
        // 对齐 Room 行为：显式 id 非 0 时按原 id 插入，0 才自增
        val id = if (task.id != 0L) task.id else nextId++
        state.value = state.value + task.copy(id = id)
        return id
    }

    override suspend fun update(task: Task) {
        state.value = state.value.map { if (it.id == task.id) task else it }
    }

    override suspend fun delete(task: Task) {
        state.value = state.value.filterNot { it.id == task.id }
    }
}
