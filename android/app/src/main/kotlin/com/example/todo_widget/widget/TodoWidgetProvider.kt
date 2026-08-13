package com.example.todo_widget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.os.Bundle
import android.util.Log
import android.widget.RemoteViews
import com.example.todo_widget.MainActivity
import com.example.todo_widget.R
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 桌面小组件(原 Kotlin 版 TodoWidget 的 Flutter 版移植):
 * - 直接读写 App 的 sqflite 数据库(todo.db),与 Flutter 侧共享数据
 * - 显示待办列表,点 ☐ 在桌面直接切换完成状态
 * - 行数按小组件高度自适应(支持拖角调整大小)
 * - App 内数据变更后由 Dart 通过 MethodChannel 触发 [updateAll] 刷新
 * - 桌面勾选完成后通过进程内回调通知 App 刷新
 *   (Android 14+ 会静默丢弃 receiver 上下文发出的自定义隐式广播,故不用广播)
 */
class TodoWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { render(context, appWidgetManager, it) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        // 调整大小时按新尺寸重新计算显示行数
        render(context, appWidgetManager, appWidgetId)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE) {
            val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
            if (taskId >= 0) toggleTask(context, taskId)
        }
    }

    private fun toggleTask(context: Context, taskId: Long) {
        try {
            val db = openDatabase(context)
            db.execSQL("UPDATE tasks SET isDone = 1 - isDone WHERE id = ?", arrayOf(taskId))
            db.close()
        } catch (_: Exception) {
            return
        }
        updateAll(context)
        notifyDataChanged() // 通知打开中的 App 刷新
    }

    /** 渲染当前桌面上的全部小组件实例(App 内数据变更后由 MainActivity 调用)。 */
    fun updateAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(
            ComponentName(context, TodoWidgetProvider::class.java)
        )
        ids.forEach { render(context, manager, it) }
    }

    /** 按小组件当前高度计算可显示行数:标题约 48dp,每行约 34dp。 */
    private fun maxRowsFor(context: Context, manager: AppWidgetManager, widgetId: Int): Int {
        // AppWidget options 中的尺寸本来就是 dp，不可再除以 density。
        val minHeightDp = manager.getAppWidgetOptions(widgetId)
            .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, -1)
        if (minHeightDp <= 0) return MAX_ROWS
        val rows = ((minHeightDp - HEADER_DP) / ROW_DP).toInt()
        return rows.coerceIn(1, MAX_ROWS)
    }

    private fun render(context: Context, manager: AppWidgetManager, widgetId: Int) {
        // 数据库不存在(首次安装未打开过 App)时按空列表渲染,不崩溃;异常记日志便于排查
        val tasks = try {
            getPendingTasks(context)
        } catch (e: Exception) {
            Log.w(TAG, "读取待办失败(按空列表渲染): ${e.message}", e)
            emptyList()
        }
        val shown = tasks.take(maxRowsFor(context, manager, widgetId))
        val remaining = tasks.size - shown.size

        val views = RemoteViews(context.packageName, R.layout.todo_widget)
        // RemoteViews 会被桌面进程重复应用，先清空动态子项，避免旧列表残留或累加。
        views.removeAllViews(R.id.widget_rows)
        val openApp = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, openApp)
        views.setOnClickPendingIntent(R.id.widget_title, openApp)

        views.setTextViewText(
            R.id.widget_title,
            if (tasks.isEmpty()) "待办" else "待办 · ${tasks.size}"
        )
        if (tasks.isEmpty()) {
            views.setViewVisibility(R.id.widget_empty, android.view.View.VISIBLE)
            views.setViewVisibility(R.id.widget_rows, android.view.View.GONE)
        } else {
            views.setViewVisibility(R.id.widget_empty, android.view.View.GONE)
            views.setViewVisibility(R.id.widget_rows, android.view.View.VISIBLE)
            shown.forEach { (id, title) ->
                val row = RemoteViews(context.packageName, R.layout.todo_widget_row)
                row.setTextViewText(R.id.widget_check, "☐")
                row.setTextViewText(R.id.widget_text, title)
                row.setOnClickPendingIntent(
                    R.id.widget_check,
                    PendingIntent.getBroadcast(
                        context, id.toInt(),
                        Intent(context, TodoWidgetProvider::class.java)
                            .setAction(ACTION_TOGGLE)
                            .putExtra(EXTRA_TASK_ID, id),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
                row.setOnClickPendingIntent(R.id.widget_text, openApp)
                views.addView(R.id.widget_rows, row)
            }
            if (remaining > 0) {
                val hint = RemoteViews(context.packageName, R.layout.todo_widget_row)
                hint.setTextViewText(R.id.widget_text, "还有 $remaining 项…")
                hint.setTextViewText(R.id.widget_check, "")
                hint.setOnClickPendingIntent(R.id.widget_text, openApp)
                views.addView(R.id.widget_rows, hint)
            }
        }
        manager.updateAppWidget(widgetId, views)
    }

    private fun openDatabase(context: Context): SQLiteDatabase =
        SQLiteDatabase.openDatabase(
            context.getDatabasePath("todo.db").path, null,
            SQLiteDatabase.OPEN_READWRITE
        ).also { it.execSQL("PRAGMA busy_timeout = 5000") }

    private fun getPendingTasks(context: Context): List<Pair<Long, String>> {
        val db = openDatabase(context)
        return try {
            val result = mutableListOf<Pair<Long, String>>()
            db.query(
                "tasks", arrayOf("id", "title"), "isDone = 0 AND isDeleted = 0",
                null, null, null, "createdAt DESC, id DESC"
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    result += cursor.getLong(0) to cursor.getString(1)
                }
            }
            result
        } finally {
            db.close()
        }
    }

    companion object {
        private const val TAG = "TodoWidget"
        const val ACTION_TOGGLE = "com.example.todo_widget.ACTION_TOGGLE"
        const val EXTRA_TASK_ID = "task_id"
        const val MAX_ROWS = 10

        /** 标题(含内边距)与每行的大约高度,用于按小组件高度计算行数。 */
        private const val HEADER_DP = 48f
        private const val ROW_DP = 34f

        /** 进程内数据变更监听:MainActivity 注册,桌面勾选后同步刷新 App。 */
        private val dataChangedListeners = CopyOnWriteArrayList<() -> Unit>()

        fun addDataChangedListener(listener: () -> Unit) {
            dataChangedListeners += listener
        }

        fun removeDataChangedListener(listener: () -> Unit) {
            dataChangedListeners -= listener
        }

        fun notifyDataChanged() {
            dataChangedListeners.forEach { it() }
        }
    }
}
