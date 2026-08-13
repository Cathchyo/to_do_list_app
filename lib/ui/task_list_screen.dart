import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../data/task.dart';
import '../data/task_repository.dart';
import 'animated_task_list.dart';

/// 桌面小组件(原生)改动数据后通过该 channel 通知本页刷新。
const _widgetChannel = MethodChannel('com.example.todo_widget/data_changed');
const _widgetChangedAction = 'onDataChanged';

/// 主界面:待办页为主页,已完成页通过 Navigator 推入(系统返回键天然返回)。
class TaskListScreen extends StatefulWidget {
  const TaskListScreen({super.key, required this.repository});

  final TaskRepository repository;

  @override
  State<TaskListScreen> createState() => _TaskListScreenState();
}

class _TaskListScreenState extends State<TaskListScreen>
    with WidgetsBindingObserver {
  StreamSubscription<List<Task>>? _subscription;
  List<Task> _tasks = const [];

  @override
  void initState() {
    super.initState();
    // 镜像原版 Room Flow:订阅即加载,之后每次变更重新广播
    _subscription =
        widget.repository.observeTasks().listen((tasks) {
      if (mounted) setState(() => _tasks = tasks);
    });
    WidgetsBinding.instance.addObserver(this);
    _widgetChannel.setMethodCallHandler((call) async {
      if (call.method == _widgetChangedAction) {
        await widget.repository.reload();
      }
    });
  }

  @override
  void dispose() {
    _subscription?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    _widgetChannel.setMethodCallHandler(null);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    // 回到前台时重新读取:期间桌面小组件可能直接改过数据库
    if (state == AppLifecycleState.resumed) {
      widget.repository.reload();
    }
  }

  @override
  Widget build(BuildContext context) {
    final pending = _tasks.where((t) => !t.isDone).toList();
    final completed = _tasks.where((t) => t.isDone).toList();
    return _PendingScreen(
      repository: widget.repository,
      pending: pending,
      completedCount: completed.length,
    );
  }
}

class _PendingScreen extends StatefulWidget {
  const _PendingScreen({
    required this.repository,
    required this.pending,
    required this.completedCount,
  });

  final TaskRepository repository;
  final List<Task> pending;
  final int completedCount;

  @override
  State<_PendingScreen> createState() => _PendingScreenState();
}

class _PendingScreenState extends State<_PendingScreen> {
  final _inputController = TextEditingController();
  final _scrollController = ScrollController();
  final _deleteUndo = _DeleteUndoer();
  bool _scrollRequested = false;
  int? _lastAddedId;

  @override
  void dispose() {
    _inputController.dispose();
    _scrollController.dispose();
    _deleteUndo.dispose();
    super.dispose();
  }

  void _submit() {
    final title = _inputController.text;
    if (title.trim().isEmpty) return;
    // 不清除焦点:键盘保持打开,支持连续录入(镜像原版行为)
    widget.repository.addTask(title).then((id) {
      if (id == null) return;
      _scrollRequested = true;
      _lastAddedId = id;
    });
    _inputController.clear();
  }

  @override
  void didUpdateWidget(_PendingScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    // 新增是异步的:等新任务真正出现在列表顶部再滚动,否则会滚到旧的第一项
    if (_scrollRequested &&
        widget.pending.isNotEmpty &&
        widget.pending.first.id == _lastAddedId) {
      _scrollRequested = false;
      WidgetsBinding.instance.addPostFrameCallback((_) {
        if (_scrollController.hasClients) {
          _scrollController.animateTo(
            0,
            duration: const Duration(milliseconds: 300),
            curve: Curves.easeOut,
          );
        }
      });
    }
  }

  void _openCompleted() {
    Navigator.of(context).push(MaterialPageRoute<void>(
      builder: (_) =>
          _CompletedScreen(repository: widget.repository),
    ));
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final pending = widget.pending;
    return Scaffold(
      body: SafeArea(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(16, 16, 16, 0),
              child: Text(
                pending.isEmpty ? '待办' : '待办 · ${pending.length}',
                style: theme.textTheme.headlineSmall,
              ),
            ),
            Padding(
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
              child: Row(
                children: [
                  Expanded(
                    child: TextField(
                      controller: _inputController,
                      decoration: const InputDecoration(
                        hintText: '添加待办…',
                        isDense: true,
                        border: OutlineInputBorder(),
                      ),
                      textInputAction: TextInputAction.done,
                      onSubmitted: (_) => _submit(),
                    ),
                  ),
                  IconButton(
                    icon: const Icon(Icons.add),
                    tooltip: '添加',
                    onPressed: _submit,
                  ),
                  IconButton(
                    icon: const Icon(Icons.check_circle),
                    tooltip: widget.completedCount > 0
                        ? '已完成（${widget.completedCount}）'
                        : '已完成',
                    onPressed: _openCompleted,
                  ),
                ],
              ),
            ),
            Expanded(
              child: pending.isEmpty
                  ? const Center(
                      child: Text(
                        '暂无待办 🎉',
                        style: TextStyle(color: Colors.grey),
                      ),
                    )
                  : AnimatedTaskList(
                      tasks: pending,
                      scrollController: _scrollController,
                      itemBuilder: (context, task) => _TaskRow(
                        task: task,
                        onToggle: () => widget.repository.toggleDone(task.id),
                        onDelete: () =>
                            _deleteUndo.delete(context, task, widget.repository),
                      ),
                    ),
            ),
          ],
        ),
      ),
    );
  }
}

class _CompletedScreen extends StatefulWidget {
  const _CompletedScreen({required this.repository});

  final TaskRepository repository;

  @override
  State<_CompletedScreen> createState() => _CompletedScreenState();
}

class _CompletedScreenState extends State<_CompletedScreen> {
  StreamSubscription<List<Task>>? _subscription;
  List<Task> _completed = const [];
  final _deleteUndo = _DeleteUndoer();

  @override
  void initState() {
    super.initState();
    _subscription = widget.repository.observeTasks().listen((tasks) {
      if (!mounted) return;
      setState(() => _completed = tasks.where((t) => t.isDone).toList());
    });
  }

  @override
  void dispose() {
    _subscription?.cancel();
    _deleteUndo.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      body: SafeArea(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                IconButton(
                  icon: const Icon(Icons.arrow_back),
                  tooltip: '返回',
                  onPressed: () => Navigator.of(context).pop(),
                ),
                Text(
                  _completed.isEmpty ? '已完成' : '已完成 · ${_completed.length}',
                  style: theme.textTheme.headlineSmall,
                ),
              ],
            ),
            Expanded(
              child: _completed.isEmpty
                  ? const Center(
                      child: Text(
                        '还没有已完成的待办',
                        style: TextStyle(color: Colors.grey),
                      ),
                    )
                  : AnimatedTaskList(
                      tasks: _completed,
                      itemBuilder: (context, task) => _TaskRow(
                        task: task,
                        onToggle: () => widget.repository.toggleDone(task.id),
                        onDelete: () => _deleteUndo
                            .delete(context, task, widget.repository),
                      ),
                    ),
            ),
          ],
        ),
      ),
    );
  }
}

/// 任务行:勾选框切换完成;点文字展开/收起全文,长按复制整条文字。
class _TaskRow extends StatefulWidget {
  const _TaskRow({
    required this.task,
    required this.onToggle,
    required this.onDelete,
  });

  final Task task;
  final VoidCallback onToggle;
  final VoidCallback onDelete;

  @override
  State<_TaskRow> createState() => _TaskRowState();
}

class _TaskRowState extends State<_TaskRow> {
  bool _expanded = false;

  Future<void> _copy() async {
    await Clipboard.setData(ClipboardData(text: widget.task.title));
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(const SnackBar(
        content: Text('已复制'),
        duration: Duration(seconds: 1),
      ));
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final task = widget.task;
    return Row(
      children: [
        Checkbox(value: task.isDone, onChanged: (_) => widget.onToggle()),
        Expanded(
          child: GestureDetector(
            behavior: HitTestBehavior.opaque,
            onTap: () => setState(() => _expanded = !_expanded),
            onLongPress: _copy,
            child: Padding(
              padding: const EdgeInsets.symmetric(vertical: 12),
              child: Text(
                task.title,
                maxLines: _expanded ? null : 1,
                overflow: _expanded ? null : TextOverflow.ellipsis,
                style: theme.textTheme.bodyLarge?.copyWith(
                  decoration: task.isDone
                      ? TextDecoration.lineThrough
                      : null,
                  color: task.isDone
                      ? theme.colorScheme.onSurfaceVariant
                      : theme.colorScheme.onSurface,
                ),
              ),
            ),
          ),
        ),
        IconButton(
          icon: const Icon(Icons.delete_outline),
          tooltip: '删除',
          onPressed: widget.onDelete,
        ),
      ],
    );
  }
}

/// 批处理撤销删除(镜像原版 rememberBatchDeleter):
/// 连续删除会合并进同一个「已删除 N 项」提示,撤销时一次性按反序全部恢复。
class _DeleteUndoer {
  final List<Task> _pendingDeleted = [];
  Timer? _clearTimer;

  void delete(BuildContext context, Task task, TaskRepository repository) {
    repository.deleteTask(task.id);
    _pendingDeleted.add(task);
    _clearTimer?.cancel();
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(
        content: Text(_pendingDeleted.length == 1
            ? '已删除'
            : '已删除 ${_pendingDeleted.length} 项'),
        duration: const Duration(seconds: 4),
        action: SnackBarAction(
          label: '撤销',
          onPressed: () {
            _clearTimer?.cancel();
            for (final t in _pendingDeleted.reversed) {
              repository.restore(t);
            }
            _pendingDeleted.clear();
          },
        ),
      ));
    // 提示消失后清空累积;期间再次删除会重新计时并合并计数
    _clearTimer = Timer(const Duration(seconds: 5), _pendingDeleted.clear);
  }

  void dispose() => _clearTimer?.cancel();
}
