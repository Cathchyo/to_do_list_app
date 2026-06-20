package com.example.todowidget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.todowidget.ui.TaskListScreen
import com.example.todowidget.ui.TaskViewModel
import com.example.todowidget.ui.theme.TodoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = (application as TodoApp).repository
        setContent {
            TodoTheme {
                val vm: TaskViewModel = viewModel(
                    factory = object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T =
                            TaskViewModel(repository, com.example.todowidget.ui.widgetRefresher(applicationContext)) as T
                    }
                )
                TaskListScreen(vm)
            }
        }
    }
}
