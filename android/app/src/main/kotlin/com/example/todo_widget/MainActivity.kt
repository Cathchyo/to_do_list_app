package com.example.todo_widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import com.example.todo_widget.widget.TodoWidgetProvider
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

/**
 * Dart 与原生小组件之间的双向通道(替代 home_widget 插件):
 * - Dart 调 `updateWidget` → 重新渲染桌面小组件
 * - 桌面勾选完成后 provider 发广播 → 原生回调 Dart 的 `onDataChanged`
 */
class MainActivity : FlutterActivity() {
    private var channel: MethodChannel? = null

    private val dataChangedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            channel?.invokeMethod("onDataChanged", null)
        }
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
                        // 后台线程渲染,避免阻塞 UI
                        Thread { TodoWidgetProvider().updateAll(applicationContext) }.start()
                        result.success(null)
                    }
                    else -> result.notImplemented()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = IntentFilter(TodoWidgetProvider.ACTION_DATA_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(dataChangedReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(dataChangedReceiver, filter)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(dataChangedReceiver)
    }

    companion object {
        private const val CHANNEL_NAME = "com.example.todo_widget/bridge"
    }
}
