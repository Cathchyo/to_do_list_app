import 'package:flutter/material.dart';

import 'data/task_repository.dart';
import 'services/native_bridge.dart';
import 'ui/task_list_screen.dart';
import 'ui/theme.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  // 数据变更后通知桌面小组件刷新(镜像原版 TaskViewModel.refreshWidget)
  final repository = TaskRepository(onDataChanged: NativeBridge.refreshWidget);
  await repository.init();
  // 启动即刷一次小组件,防止它停留在旧的空状态
  NativeBridge.refreshWidget();
  runApp(TodoApp(repository: repository));
}

class TodoApp extends StatelessWidget {
  const TodoApp({super.key, required this.repository});

  final TaskRepository repository;

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: '待办',
      theme: todoTheme(Brightness.light),
      darkTheme: todoTheme(Brightness.dark),
      home: TaskListScreen(repository: repository),
    );
  }
}
