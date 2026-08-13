import 'dart:async';

import 'package:path/path.dart' as p;
import 'package:sqflite/sqflite.dart';

import 'task.dart';

/// 数据层,镜像原 Kotlin 版 TaskRepository + TaskDao + TodoDatabase:
/// - SQLite 持久化(todo.db),排序规则与原版一致
///   (isDone ASC → createdAt DESC → id DESC,即"未完成在前、新的在前")
/// - 所有变更都会重新查询并广播到 [observeTasks] 流
/// - v2 起支持软删除:删除进入删除页(可恢复),清空才是永久删除
///
/// 桌面小组件(原生代码)会直接读写同一个数据库文件,
/// 因此暴露 [reload],供小组件改完数据后刷新内存视图。
class TaskRepository {
  TaskRepository({Database? database, this._onDataChanged}) : _db = database;

  /// 数据变更后的外部通知(App 里用来刷新桌面小组件);测试环境可不传。
  final Future<void> Function()? _onDataChanged;
  Database? _db;
  Future<Database>? _dbFuture;
  final _controller = StreamController<List<Task>>.broadcast();
  List<Task> _cached = [];

  /// tasks 表结构(v2,含软删除字段);测试用内存数据库时直接执行该语句建表。
  static const createTableSql = '''
    CREATE TABLE tasks (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      title TEXT NOT NULL,
      isDone INTEGER NOT NULL DEFAULT 0,
      createdAt INTEGER NOT NULL,
      isDeleted INTEGER NOT NULL DEFAULT 0,
      deletedAt INTEGER
    )
  ''';

  /// v1 → v2 迁移语句(软删除字段)。用于 [openDatabase] 的 onUpgrade 与迁移测试。
  static const migrateV1toV2 = [
    'ALTER TABLE tasks ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0',
    'ALTER TABLE tasks ADD COLUMN deletedAt INTEGER',
  ];

  /// 打开(或复用)数据库连接。App 启动时调用一次。
  Future<void> init() async {
    _dbFuture ??= _open();
    await _dbFuture;
  }

  Future<Database> _open() async {
    if (_db != null) return _db!;
    final path = p.join(await getDatabasesPath(), 'todo.db');
    _db = await openDatabase(
      path,
      version: 2,
      onCreate: (db, _) => db.execute(createTableSql),
      onUpgrade: (db, oldVersion, _) {
        if (oldVersion < 2) {
          for (final statement in migrateV1toV2) {
            db.execute(statement);
          }
        }
      },
    );
    return _db!;
  }

  Future<Database> get _database async => _db ??= await (_dbFuture ??= _open());

  /// 按原版规则排序的待办流(首帧加载 + 每次变更后重新广播)。
  /// 返回全部任务(含已完成与已删除),用 [pending]/[completed]/[trashed] 过滤。
  Stream<List<Task>> observeTasks() {
    unawaited(reload());
    return _controller.stream;
  }

  /// 当前缓存的列表(UI 直接可读,无需等待流)。
  List<Task> get cached => _cached;

  /// 待办:未完成且未删除。
  List<Task> pending(List<Task> tasks) =>
      tasks.where((t) => !t.isDone && !t.isDeleted).toList();

  /// 已完成:已完成且未删除。
  List<Task> completed(List<Task> tasks) =>
      tasks.where((t) => t.isDone && !t.isDeleted).toList();

  /// 删除页:已软删除,按删除时间倒序(刚删的在前)。
  List<Task> trashed(List<Task> tasks) {
    final list = tasks.where((t) => t.isDeleted).toList();
    list.sort((a, b) {
      final at = a.deletedAt ?? a.createdAt;
      final bt = b.deletedAt ?? b.createdAt;
      final c = bt.compareTo(at);
      return c != 0 ? c : b.id.compareTo(a.id);
    });
    return list;
  }

  /// 从数据库重读全部任务并广播;初始加载或外部数据变更后调用。
  Future<void> reload() async {
    final db = await _database;
    final rows = await db.query('tasks',
        orderBy: 'isDone ASC, createdAt DESC, id DESC');
    _cached = rows.map(Task.fromMap).toList();
    if (!_controller.isClosed) _controller.add(_cached);
  }

  /// 新增任务;返回新任务 id,空白标题忽略并返回 null(镜像原版返回 -1 的语义)。
  Future<int?> addTask(String title) async {
    final trimmed = title.trim();
    if (trimmed.isEmpty) return null;
    final db = await _database;
    final id = await db.insert('tasks', Task.now(title: trimmed).toMap());
    await _changed();
    return id;
  }

  Future<Task?> _getById(int id) async {
    final db = await _database;
    final rows = await db.query('tasks', where: 'id = ?', whereArgs: [id]);
    return rows.isEmpty ? null : Task.fromMap(rows.first);
  }

  Future<void> toggleDone(int id) async {
    final task = await _getById(id);
    if (task == null) return;
    final db = await _database;
    await db.update('tasks', {'isDone': task.isDone ? 0 : 1},
        where: 'id = ?', whereArgs: [id]);
    await _changed();
  }

  /// 软删除:移入删除页(不是物理删除)。
  Future<void> moveToTrash(int id) async {
    final db = await _database;
    await db.update(
      'tasks',
      {
        'isDeleted': 1,
        'deletedAt': DateTime.now().millisecondsSinceEpoch,
      },
      where: 'id = ?',
      whereArgs: [id],
    );
    await _changed();
  }

  /// 从删除页恢复(保留原 id 与 createdAt)。
  Future<void> restoreTask(Task task) async {
    final db = await _database;
    await db.update('tasks', {'isDeleted': 0, 'deletedAt': null},
        where: 'id = ?', whereArgs: [task.id]);
    await _changed();
  }

  /// 永久删除单条(删除页内操作)。
  Future<void> deletePermanently(int id) async {
    final db = await _database;
    await db.delete('tasks', where: 'id = ?', whereArgs: [id]);
    await _changed();
  }

  /// 清空删除页:永久删除全部已软删除的任务。
  Future<void> clearTrash() async {
    final db = await _database;
    await db.delete('tasks', where: 'isDeleted = 1');
    await _changed();
  }

  /// 数据库变更后:重读广播 + 通知外部(刷新桌面小组件)。
  Future<void> _changed() async {
    await reload();
    try {
      await _onDataChanged?.call();
    } catch (_) {
      // 小组件刷新失败不影响 App 内操作
    }
  }

  Future<void> dispose() async {
    await _controller.close();
    await _db?.close();
  }
}
