/// 待办任务,对应 SQLite 的 tasks 表。
///
/// v2 起支持软删除:[isDeleted] 标记进入删除页,[deletedAt] 记录删除时间(删除页按此倒序)。
class Task {
  final int id;
  final String title;
  final bool isDone;
  final int createdAt; // 毫秒时间戳
  final bool isDeleted;
  final int? deletedAt; // 软删除时间(毫秒);未删除/已恢复时为 null

  const Task({
    this.id = 0,
    required this.title,
    this.isDone = false,
    required this.createdAt,
    this.isDeleted = false,
    this.deletedAt,
  });

  /// 新建任务时使用当前时间;恢复(撤销删除)时由调用方传回原始 createdAt。
  factory Task.now({int id = 0, required String title, bool isDone = false}) =>
      Task(
        id: id,
        title: title,
        isDone: isDone,
        createdAt: DateTime.now().millisecondsSinceEpoch,
      );

  Task copyWith({
    int? id,
    String? title,
    bool? isDone,
    int? createdAt,
    bool? isDeleted,
    int? deletedAt,
  }) =>
      Task(
        id: id ?? this.id,
        title: title ?? this.title,
        isDone: isDone ?? this.isDone,
        createdAt: createdAt ?? this.createdAt,
        isDeleted: isDeleted ?? this.isDeleted,
        deletedAt: deletedAt ?? this.deletedAt,
      );

  Map<String, Object?> toMap() => {
        if (id != 0) 'id': id, // sqflite 插入时省略主键即可自增
        'title': title,
        'isDone': isDone ? 1 : 0,
        'createdAt': createdAt,
        'isDeleted': isDeleted ? 1 : 0,
        'deletedAt': deletedAt,
      };

  factory Task.fromMap(Map<String, Object?> map) => Task(
        id: map['id'] as int,
        title: map['title'] as String,
        isDone: (map['isDone'] as int) == 1,
        createdAt: map['createdAt'] as int,
        isDeleted: ((map['isDeleted'] as int?) ?? 0) == 1,
        deletedAt: map['deletedAt'] as int?,
      );
}
