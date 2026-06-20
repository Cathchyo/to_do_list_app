package com.example.todowidget.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.compose
import com.example.todowidget.widget.TodoWidget
import com.example.todowidget.widget.TodoWidgetReceiver

/**
 * 返回一个挂起 lambda：在前台进程内直接渲染 RemoteViews 并同步推送，绕开被厂商系统
 * 冻结的后台 WorkManager 会话（ColorOS 等）。抽成工厂函数后，TaskViewModel 不再直接
 * 依赖 Context，便于单元测试注入空实现。
 */
@OptIn(ExperimentalGlanceApi::class)
fun widgetRefresher(appContext: Context): suspend () -> Unit = refresh@{
    try {
        val widgetManager = AppWidgetManager.getInstance(appContext)
        val widgetIds = widgetManager.getAppWidgetIds(
            ComponentName(appContext, TodoWidgetReceiver::class.java)
        )
        if (widgetIds.isEmpty()) return@refresh
        val glanceManager = GlanceAppWidgetManager(appContext)
        val widget = TodoWidget()
        widgetIds.forEach { widgetId ->
            val glanceId = glanceManager.getGlanceIdBy(widgetId)
            widgetManager.updateAppWidget(widgetId, widget.compose(appContext, glanceId))
        }
    } catch (e: IllegalStateException) {
        // Glance 不允许并发 session（Another session has started），跳过本次刷新
        android.util.Log.w("WidgetRefresher", "Widget refresh skipped: ${e.message}")
    }
}
