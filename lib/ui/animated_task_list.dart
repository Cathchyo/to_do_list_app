import 'package:flutter/material.dart';

import '../data/task.dart';

/// 对任务列表做差分动画的列表组件,替代原 Kotlin 版的 `Modifier.animateItem()`:
/// - 删除的任务淡出并收起,其余项平滑补位
/// - 新增的任务从底部插入
/// - 通过 [diff] 对比前后两帧,行状态由外部以 ValueKey(task.id) 保持
class AnimatedTaskList extends StatefulWidget {
  const AnimatedTaskList({
    super.key,
    required this.tasks,
    required this.itemBuilder,
    this.scrollController,
  });

  final List<Task> tasks;
  final Widget Function(BuildContext context, Task task) itemBuilder;
  final ScrollController? scrollController;

  @override
  State<AnimatedTaskList> createState() => _AnimatedTaskListState();
}

class _AnimatedTaskListState extends State<AnimatedTaskList> {
  final _listKey = GlobalKey<AnimatedListState>();
  late List<Task> _items = List.of(widget.tasks);

  @override
  void didUpdateWidget(AnimatedTaskList oldWidget) {
    super.didUpdateWidget(oldWidget);
    final listState = _listKey.currentState;
    if (listState == null) {
      _items = List.of(widget.tasks);
      return;
    }

    // 1) 删除:不在新列表中的项,淡出收起并移除
    final newIds = {for (final t in widget.tasks) t.id};
    for (var i = _items.length - 1; i >= 0; i--) {
      if (!newIds.contains(_items[i].id)) {
        final removed = _items.removeAt(i);
        listState.removeItem(
          i,
          (context, animation) => _fadeOut(animation, removed),
          duration: const Duration(milliseconds: 250),
        );
      }
    }

    // 2) 新增/更新:按新列表顺序对齐插入,已存在的行原地刷新内容
    final oldById = {for (final t in _items) t.id: t};
    for (var i = 0; i < widget.tasks.length; i++) {
      final task = widget.tasks[i];
      final old = oldById[task.id];
      if (old == null) {
        _items.insert(i, task);
        listState.insertItem(i, duration: const Duration(milliseconds: 250));
      } else {
        _items[i] = task;
      }
    }
  }

  Widget _fadeOut(Animation<double> animation, Task task) {
    return FadeTransition(
      opacity: animation,
      child: SizeTransition(
        sizeFactor: animation,
        alignment: AlignmentDirectional.topStart,
        child: widget.itemBuilder(context, task),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    return AnimatedList(
      key: _listKey,
      controller: widget.scrollController,
      initialItemCount: _items.length,
      itemBuilder: (context, index, animation) {
        final task = _items[index];
        // 以 id 为 key:任务在列表间移动(勾选)时,行的展开状态得以保留
        return KeyedSubtree(
          key: ValueKey(task.id),
          child: widget.itemBuilder(context, task),
        );
      },
    );
  }
}
