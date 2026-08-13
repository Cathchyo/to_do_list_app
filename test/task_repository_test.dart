import 'package:flutter_test/flutter_test.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';
import 'package:todo_widget/data/task.dart';
import 'package:todo_widget/data/task_repository.dart';

/// 原 Kotlin 版 TaskRepositoryTest 的移植:同一组业务规则,
/// 用 ffi 内存数据库在纯 Dart 环境运行。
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

  test('deleteTask_removesIt', () async {
    final id = (await repo.addTask('删我'))!;
    await repo.deleteTask(id);
    expect((await allTasks()).length, 0);
  });

  test('restore_bringsBackTaskWithOriginalIdAndCreatedAt', () async {
    final id = (await repo.addTask('误删'))!;
    final task = (await allTasks()).single;
    await repo.deleteTask(id);
    await repo.restore(task);
    final restored = (await allTasks()).single;
    expect(restored.id, id);
    expect(restored.createdAt, task.createdAt);
    expect(restored.title, '误删');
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
}
