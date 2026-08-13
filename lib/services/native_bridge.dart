import 'package:flutter/services.dart';

/// App(Dart)与原生小组件代码之间的双向通道(自实现,替代 home_widget 插件)。
///
/// - Dart → 原生:数据变更后调用 [refreshWidget],请求重新渲染桌面小组件
/// - 原生 → Dart:桌面勾选完成后广播 `onDataChanged`,通知列表刷新
class NativeBridge {
  NativeBridge._();

  static const _channel = MethodChannel('com.example.todo_widget/bridge');

  /// 数据变更后请求原生重新渲染桌面小组件。
  static Future<void> refreshWidget() async {
    try {
      await _channel.invokeMethod('updateWidget');
    } on PlatformException {
      // 小组件刷新失败不影响 App 内操作
    } on MissingPluginException {
      // 测试环境无原生宿主,忽略
    }
  }

  /// 注册原生侧数据变更监听(桌面勾选完成后触发)。
  static void listenOnDataChanged(Future<void> Function() onChanged) {
    _channel.setMethodCallHandler((call) async {
      if (call.method == 'onDataChanged') {
        await onChanged();
      }
    });
  }
}
