package com.example.todowidget.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskRepositoryTest {

    private fun repo() = TaskRepository(FakeTaskDao())

    @Test
    fun addTask_appearsInList() = runTest {
        val repo = repo()
        repo.addTask("买牛奶")
        val tasks = repo.observeTasks().first()
        assertEquals(1, tasks.size)
        assertEquals("买牛奶", tasks[0].title)
        assertFalse(tasks[0].isDone)
    }

    @Test
    fun addTask_blankTitle_isIgnored() = runTest {
        val repo = repo()
        repo.addTask("   ")
        assertEquals(0, repo.observeTasks().first().size)
    }

    @Test
    fun toggleDone_flipsIsDone() = runTest {
        val repo = repo()
        val id = repo.addTask("写代码")
        repo.toggleDone(id)
        assertTrue(repo.observeTasks().first().first { it.id == id }.isDone)
        repo.toggleDone(id)
        assertFalse(repo.observeTasks().first().first { it.id == id }.isDone)
    }

    @Test
    fun deleteTask_removesIt() = runTest {
        val repo = repo()
        val id = repo.addTask("删我")
        repo.deleteTask(id)
        assertEquals(0, repo.observeTasks().first().size)
    }

    @Test
    fun restore_bringsBackTaskWithOriginalIdAndCreatedAt() = runTest {
        val dao = FakeTaskDao()
        val repo = TaskRepository(dao)
        val id = repo.addTask("误删")
        val task = dao.getById(id)!!
        repo.deleteTask(id)
        repo.restore(task)
        val restored = repo.observeTasks().first().single()
        assertEquals(id, restored.id)
        assertEquals(task.createdAt, restored.createdAt)
        assertEquals("误删", restored.title)
    }

    @Test
    fun observeTasks_newestFirst() = runTest {
        val dao = FakeTaskDao()
        val repo = TaskRepository(dao)
        dao.insert(Task(title = "旧", createdAt = 1000))
        dao.insert(Task(title = "新", createdAt = 2000))
        val tasks = repo.observeTasks().first()
        assertEquals("新", tasks[0].title)
        assertEquals("旧", tasks[1].title)
    }

    @Test
    fun observeTasks_sameCreatedAt_laterInsertFirst() = runTest {
        val dao = FakeTaskDao()
        val repo = TaskRepository(dao)
        dao.insert(Task(title = "先", createdAt = 1000))
        dao.insert(Task(title = "后", createdAt = 1000))
        assertEquals("后", repo.observeTasks().first()[0].title)
    }

    @Test
    fun observeTasks_incompleteBeforeComplete() = runTest {
        val repo = repo()
        val a = repo.addTask("A")
        repo.addTask("B")
        repo.toggleDone(a) // A 变完成，应排到后面
        val tasks = repo.observeTasks().first()
        assertEquals("B", tasks[0].title)
        assertEquals("A", tasks[1].title)
    }

    @Test
    fun updateTask_changesTitle() = runTest {
        val repo = repo()
        val id = repo.addTask("旧标题")
        repo.updateTask(id, "新标题")
        val task = repo.observeTasks().first().single()
        assertEquals("新标题", task.title)
        assertFalse(task.isDone) // isDone 不变
    }

    @Test
    fun updateTask_blankTitle_isIgnored() = runTest {
        val repo = repo()
        val id = repo.addTask("原文")
        repo.updateTask(id, "   ")
        assertEquals("原文", repo.observeTasks().first().single().title)
    }

    @Test
    fun updateTask_nonExistentId_doesNothing() = runTest {
        val repo = repo()
        repo.updateTask(999L, "幽灵")
        assertEquals(0, repo.observeTasks().first().size)
    }
}
