package com.example.todo_widget

import android.os.Bundle
import com.example.todo_widget.widget.TodoWidgetProvider
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.util.concurrent.Executors

/**
 * Dart 与原生小组件之间的双向通道(替代 home_widget 插件):
 * - Dart 调 `updateWidget` → 重新渲染桌面小组件
 * - 桌面勾选完成后 provider 通过进程内回调通知 Dart 的 `onDataChanged`
 */
class MainActivity : FlutterActivity() {
    private var channel: MethodChannel? = null
    private val widgetExecutor = Executors.newSingleThreadExecutor()

    private val onWidgetDataChanged: () -> Unit = {
        channel?.invokeMethod("onDataChanged", null)
        Unit
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        channel = MethodChannel(
            flutterEngine.dartExecutor.binaryMessenger,
            CHANNEL_NAME
        ).also {
            it.setMethodCallHandler { call, result ->
                when (call.method) {
                    "updateWidget" -> {
                        // 等数据库事务提交后在固定后台线程读取并渲染。只有真正完成后
                        // 才向 Dart 返回成功，避免之前“线程刚启动就报告成功”的假同步。
                        widgetExecutor.execute {
                            try {
                                TodoWidgetProvider().updateAll(applicationContext)
                                runOnUiThread { result.success(null) }
                            } catch (e: Exception) {
                                runOnUiThread {
                                    result.error("WIDGET_UPDATE_FAILED", e.message, null)
                                }
                            }
                        }
                    }
                    else -> result.notImplemented()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TodoWidgetProvider.addDataChangedListener(onWidgetDataChanged)
    }

    override fun onDestroy() {
        TodoWidgetProvider.removeDataChangedListener(onWidgetDataChanged)
        widgetExecutor.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_NAME = "com.example.todo_widget/bridge"
    }
}
