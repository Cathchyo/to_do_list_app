import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

import '../data/task.dart';
import '../data/task_repository.dart';
import '../services/native_bridge.dart';
import 'animated_task_list.dart';

/// 主界面:待办页为主页,已完成页/删除页通过 Navigator 推入(系统返回键天然返回)。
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
    _subscription = widget.repository.observeTasks().listen((tasks) {
      if (mounted) setState(() => _tasks = tasks);
    });
    WidgetsBinding.instance.addObserver(this);
    // 桌面小组件(原生)改动数据后,刷新本页列表
    NativeBridge.listenOnDataChanged(widget.repository.reload);
  }

  @override
  void dispose() {
    _subscription?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    // 回到前台时:重新读取数据(桌面小组件可能直接改过数据库),
    // 并强制刷新小组件(防止它停留在旧的空状态)
    if (state == AppLifecycleState.resumed) {
      widget.repository.reload();
      NativeBridge.refreshWidget();
    }
  }

  @override
  Widget build(BuildContext context) {
    final repo = widget.repository;
    return _PendingScreen(
      repository: repo,
      pending: repo.pending(_tasks),
      completedCount: repo.completed(_tasks).length,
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
  bool _scrollRequested = false;
  int? _lastAddedId;

  @override
  void dispose() {
    _inputController.dispose();
    _scrollController.dispose();
    super.dispose();
  }

  void _submit() {
    // 输入框支持换行显示,提交时去掉换行;空白忽略
    final title = _inputController.text.replaceAll('\n', '');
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

  /// 删除 = 软删除移入删除页;Snackbar 提供单次撤销。
  void _moveToTrash(Task task) {
    widget.repository.moveToTrash(task.id);
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(
        content: const Text('已移到删除页'),
        duration: const Duration(seconds: 4),
        action: SnackBarAction(
          label: '撤销',
          onPressed: () => widget.repository.restoreTask(task),
        ),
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
                crossAxisAlignment: CrossAxisAlignment.center,
                children: [
                  Expanded(
                    child: TextField(
                      controller: _inputController,
                      minLines: 1,
                      maxLines: null, // 超长自动换行显示
                      keyboardType: TextInputType.multiline,
                      textInputAction: TextInputAction.done,
                      decoration: InputDecoration(
                        hintText: '添加待办…',
                        isDense: true,
                        border: const OutlineInputBorder(),
                        suffixIcon: IconButton(
                          icon: const Icon(Icons.send),
                          tooltip: '添加',
                          onPressed: _submit,
                        ),
                      ),
                      onSubmitted: (_) => _submit(),
                    ),
                  ),
                  IconButton(
                    icon: const Icon(Icons.delete_outline),
                    tooltip: '删除页',
                    onPressed: () => Navigator.of(context).push(
                      MaterialPageRoute<void>(
                        builder: (_) =>
                            _TrashScreen(repository: widget.repository),
                      ),
                    ),
                  ),
                  IconButton(
                    icon: const Icon(Icons.check_circle),
                    tooltip: widget.completedCount > 0
                        ? '已完成（${widget.completedCount}）'
                        : '已完成',
                    onPressed: () => Navigator.of(context).push(
                      MaterialPageRoute<void>(
                        builder: (_) => _CompletedScreen(
                          repository: widget.repository,
                        ),
                      ),
                    ),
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
                        onToggle: () =>
                            widget.repository.toggleDone(task.id),
                        onDelete: () => _moveToTrash(task),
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

  @override
  void initState() {
    super.initState();
    _subscription = widget.repository.observeTasks().listen((tasks) {
      if (!mounted) return;
      setState(() => _completed = widget.repository.completed(tasks));
    });
  }

  @override
  void dispose() {
    _subscription?.cancel();
    super.dispose();
  }

  void _moveToTrash(Task task) {
    widget.repository.moveToTrash(task.id);
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(
        content: const Text('已移到删除页'),
        duration: const Duration(seconds: 4),
        action: SnackBarAction(
          label: '撤销',
          onPressed: () => widget.repository.restoreTask(task),
        ),
      ));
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
                        onDelete: () => _moveToTrash(task),
                      ),
                    ),
            ),
          ],
        ),
      ),
    );
  }
}

/// 删除页(软删除的回收站):可恢复、单条永久删除、全部清空。
class _TrashScreen extends StatefulWidget {
  const _TrashScreen({required this.repository});

  final TaskRepository repository;

  @override
  State<_TrashScreen> createState() => _TrashScreenState();
}

class _TrashScreenState extends State<_TrashScreen> {
  StreamSubscription<List<Task>>? _subscription;
  List<Task> _trashed = const [];

  @override
  void initState() {
    super.initState();
    _subscription = widget.repository.observeTasks().listen((tasks) {
      if (!mounted) return;
      setState(() => _trashed = widget.repository.trashed(tasks));
    });
  }

  @override
  void dispose() {
    _subscription?.cancel();
    super.dispose();
  }

  Future<bool> _confirm(String title, String message) async {
    final result = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(title),
        content: Text(message),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(context).pop(false),
            child: const Text('取消'),
          ),
          TextButton(
            onPressed: () => Navigator.of(context).pop(true),
            child: const Text('确认删除'),
          ),
        ],
      ),
    );
    return result ?? false;
  }

  Future<void> _clearAll() async {
    if (await _confirm('全部清空?', '将永久删除删除页中的所有待办,无法恢复。')) {
      await widget.repository.clearTrash();
    }
  }

  Future<void> _deleteForever(Task task) async {
    if (await _confirm('永久删除?', '「${task.title}」将被永久删除,无法恢复。')) {
      await widget.repository.deletePermanently(task.id);
    }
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
                  _trashed.isEmpty ? '删除页' : '删除页 · ${_trashed.length}',
                  style: theme.textTheme.headlineSmall,
                ),
                const Spacer(),
                if (_trashed.isNotEmpty)
                  Padding(
                    padding: const EdgeInsets.only(right: 12),
                    child: TextButton.icon(
                      onPressed: _clearAll,
                      icon: const Icon(Icons.delete_sweep),
                      label: const Text('全部清空'),
                    ),
                  ),
              ],
            ),
            Expanded(
              child: _trashed.isEmpty
                  ? const Center(
                      child: Text(
                        '暂无删除的待办',
                        style: TextStyle(color: Colors.grey),
                      ),
                    )
                  : AnimatedTaskList(
                      tasks: _trashed,
                      itemBuilder: (context, task) => _TrashRow(
                        task: task,
                        onRestore: () => widget.repository.restoreTask(task),
                        onDeleteForever: () => _deleteForever(task),
                      ),
                    ),
            ),
          ],
        ),
      ),
    );
  }
}

class _TrashRow extends StatelessWidget {
  const _TrashRow({
    required this.task,
    required this.onRestore,
    required this.onDeleteForever,
  });

  final Task task;
  final VoidCallback onRestore;
  final VoidCallback onDeleteForever;

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Row(
      children: [
        Expanded(
          child: Padding(
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 12),
            child: Text(
              task.title,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: theme.textTheme.bodyLarge?.copyWith(
                color: theme.colorScheme.onSurfaceVariant,
              ),
            ),
          ),
        ),
        IconButton(
          icon: const Icon(Icons.restore),
          tooltip: '恢复',
          onPressed: onRestore,
        ),
        IconButton(
          icon: const Icon(Icons.delete_forever),
          tooltip: '永久删除',
          onPressed: onDeleteForever,
        ),
      ],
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
                  decoration:
                      task.isDone ? TextDecoration.lineThrough : null,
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
