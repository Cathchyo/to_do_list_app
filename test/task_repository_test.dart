import 'package:flutter_test/flutter_test.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:todo_widget/data/task.dart';
import 'package:todo_widget/data/task_repository.dart';

/// 原 Kotlin 版 TaskRepositoryTest 的移植与扩展:同一组业务规则,
/// 用 ffi 内存数据库在纯 Dart 环境运行;v2 起覆盖软删除(删除页)。
void main() {
  late Database database;
  late TaskRepository repo;

  setUp(() async {
    sqfliteFfiInit();
    database = await databaseFactoryFfi.openDatabase(inMemoryDatabasePath);
    await database.execute(TaskRepository.createTableSql);
    repo = TaskRepository(database: database);
  });

  tearDown(() {
    database.close();
  });

  Future<List<Task>> allTasks() => repo.observeTasks().first;

  test('addTask_appearsInList', () async {
    final id = await repo.addTask('买牛奶');
    expect(id, isNotNull);
    final tasks = await allTasks();
    expect(tasks.length, 1);
    expect(tasks[0].title, '买牛奶');
    expect(tasks[0].isDone, isFalse);
    expect(tasks[0].isDeleted, isFalse);
  });

  test('addTask_blankTitle_isIgnored', () async {
    expect(await repo.addTask('   '), isNull);
    expect((await allTasks()).length, 0);
  });

  test('toggleDone_flipsIsDone', () async {
    final id = (await repo.addTask('写代码'))!;
    await repo.toggleDone(id);
    expect((await allTasks()).firstWhere((t) => t.id == id).isDone, isTrue);
    await repo.toggleDone(id);
    expect((await allTasks()).firstWhere((t) => t.id == id).isDone, isFalse);
  });

  test('moveToTrash_marksDeletedAndHidesFromPending', () async {
    final id = (await repo.addTask('删我'))!;
    await repo.moveToTrash(id);
    final tasks = await allTasks();
    expect(repo.pending(tasks), isEmpty);
    expect(repo.completed(tasks), isEmpty);
    expect(repo.trashed(tasks).length, 1);
    expect(repo.trashed(tasks).first.title, '删我');
    expect(repo.trashed(tasks).first.deletedAt, isNotNull);
  });

  test('restoreTask_bringsBackTaskWithOriginalIdAndCreatedAt', () async {
    final id = (await repo.addTask('误删'))!;
    final task = (await allTasks()).single;
    await repo.moveToTrash(id);
    await repo.restoreTask(task);
    final tasks = await allTasks();
    expect(repo.pending(tasks).length, 1);
    final restored = repo.pending(tasks).single;
    expect(restored.id, id);
    expect(restored.createdAt, task.createdAt);
    expect(restored.isDeleted, isFalse);
    expect(restored.deletedAt, isNull);
  });

  test('trashed_newestDeletedFirst', () async {
    final a = (await repo.addTask('A'))!;
    final b = (await repo.addTask('B'))!;
    await repo.moveToTrash(a);
    await repo.moveToTrash(b); // B 后删,应排前面
    final trashed = repo.trashed(await allTasks());
    expect(trashed[0].title, 'B');
    expect(trashed[1].title, 'A');
  });

  test('deletePermanently_removesSingle', () async {
    final a = (await repo.addTask('A'))!;
    final b = (await repo.addTask('B'))!;
    await repo.moveToTrash(a);
    await repo.moveToTrash(b);
    await repo.deletePermanently(a);
    final trashed = repo.trashed(await allTasks());
    expect(trashed.length, 1);
    expect(trashed.single.title, 'B');
  });

  test('clearTrash_removesAllTrashed', () async {
    final a = (await repo.addTask('A'))!;
    final b = (await repo.addTask('B'))!;
    await repo.moveToTrash(a);
    await repo.moveToTrash(b);
    await repo.clearTrash();
    expect(await allTasks(), isEmpty);
  });

  test('observeTasks_newestFirst', () async {
    final db = database;
    await db.insert('tasks', Task(id: 0, title: '旧', createdAt: 1000).toMap());
    await db.insert('tasks', Task(id: 0, title: '新', createdAt: 2000).toMap());
    final tasks = await allTasks();
    expect(tasks[0].title, '新');
    expect(tasks[1].title, '旧');
  });

  test('observeTasks_sameCreatedAt_laterInsertFirst', () async {
    final db = database;
    await db.insert('tasks', Task(id: 0, title: '先', createdAt: 1000).toMap());
    await db.insert('tasks', Task(id: 0, title: '后', createdAt: 1000).toMap());
    final tasks = await allTasks();
    expect(tasks[0].title, '后');
    expect(tasks[1].title, '先');
  });

  test('observeTasks_incompleteBeforeComplete', () async {
    await repo.addTask('A');
    await repo.addTask('B');
    final aId = (await allTasks()).firstWhere((t) => t.title == 'A').id;
    await repo.toggleDone(aId); // A 变完成,应排到后面
    final tasks = await allTasks();
    expect(tasks[0].title, 'B');
    expect(tasks[1].title, 'A');
  });

  test('migrateV1toV2_preservesDataAndAddsSoftDeleteColumns', () async {
    // 模拟 v1 库:旧表结构 + 一条旧数据
    // (ffi 实现中 ':memory:' 是共享的,用唯一路径开独立库)
    final v1Db = await databaseFactoryFfi.openDatabase(
      'migration_v1_${DateTime.now().microsecondsSinceEpoch}.db',
    );
    await v1Db.execute('''
      CREATE TABLE tasks (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        title TEXT NOT NULL,
        isDone INTEGER NOT NULL DEFAULT 0,
        createdAt INTEGER NOT NULL
      )
    ''');
    // v1 表没有软删除字段,按旧结构插入原始数据
    await v1Db.insert('tasks', {
      'title': '旧数据',
      'isDone': 0,
      'createdAt': 1000,
    });
    // 执行迁移
    for (final statement in TaskRepository.migrateV1toV2) {
      await v1Db.execute(statement);
    }
    // 旧数据保留且新字段取默认值
    final migrated = (await v1Db.query('tasks')).map(Task.fromMap).toList();
    expect(migrated.single.title, '旧数据');
    expect(migrated.single.isDeleted, isFalse);
    expect(migrated.single.deletedAt, isNull);
    // 新字段可用:软删除/恢复
    final migratedRepo = TaskRepository(database: v1Db);
    await migratedRepo.moveToTrash(migrated.single.id);
    expect(migratedRepo.trashed(await migratedRepo.observeTasks().first).length, 1);
    await v1Db.close();
  });
}
