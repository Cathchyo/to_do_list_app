package com.example.todowidget.data

import kotlinx.coroutines.flow.Flow

class TaskRepository(private val dao: TaskDao) {

    fun observeTasks(): Flow<List<Task>> = dao.observeAll()

    suspend fun getTasks(): List<Task> = dao.getAll()

    /** 返回新任务 id；空白标题忽略，返回 -1。 */
    suspend fun addTask(title: String): Long {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return -1
        return dao.insert(Task(title = trimmed))
    }

    suspend fun toggleDone(id: Long) {
        val task = dao.getById(id) ?: return
        dao.update(task.copy(isDone = !task.isDone))
    }

    /** 恢复一条被删除的任务（保留原 id 与 createdAt，用于撤销删除）。 */
    suspend fun restore(task: Task) {
        dao.insert(task)
    }

    suspend fun deleteTask(id: Long) {
        val task = dao.getById(id) ?: return
        dao.delete(task)
    }

    suspend fun updateTask(id: Long, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        val task = dao.getById(id) ?: return
        dao.update(task.copy(title = trimmed))
    }
}
