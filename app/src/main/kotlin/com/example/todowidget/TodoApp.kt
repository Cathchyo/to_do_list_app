package com.example.todowidget

import android.app.Application
import com.example.todowidget.data.TaskRepository
import com.example.todowidget.data.TodoDatabase

class TodoApp : Application() {
    val repository: TaskRepository by lazy {
        TaskRepository(TodoDatabase.get(this).taskDao())
    }

    companion object {
        lateinit var instance: TodoApp
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }
}
