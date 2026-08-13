package com.example.todo_widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import io.flutter.embedding.android.FlutterActivity
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    private lateinit var channel: MethodChannel

    // 桌面小组件在原生侧改完数据库后,通过广播通知 Flutter 刷新列表
    private val dataChangedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            channel.invokeMethod("onDataChanged", null)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        channel = MethodChannel(
            flutterEngine!!.dartExecutor.binaryMessenger,
            "com.example.todo_widget/data_changed"
        )
        val filter = IntentFilter("com.example.todo_widget.TODO_DATA_CHANGED")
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
}
