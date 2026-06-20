package com.example.todowidget.ui

import com.example.todowidget.data.FakeTaskDao
import com.example.todowidget.data.TaskRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModelTest {

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun newVm(): Pair<TaskViewModel, TaskRepository> {
        val repo = TaskRepository(FakeTaskDao())
        return TaskViewModel(repo) to repo
    }

    @Test
    fun saveNewTask_nonEmpty_createsTask_andClosesEditor() = runTest {
        val (vm, repo) = newVm()
        vm.startAdd()
        vm.saveNewTask("买牛奶")
        val tasks = repo.getTasks()
        assertEquals(1, tasks.size)
        assertEquals("买牛奶", tasks[0].title)
        assertFalse(vm.addingNew.value)
    }

    @Test
    fun saveNewTask_blank_createsNothing() = runTest {
        val (vm, repo) = newVm()
        vm.startAdd()
        vm.saveNewTask("   ")
        assertEquals(0, repo.getTasks().size)
        assertFalse(vm.addingNew.value)
    }

    @Test
    fun saveEditedTask_nonEmpty_updatesTitle() = runTest {
        val (vm, repo) = newVm()
        vm.saveNewTask("旧标题")
        val id = repo.getTasks().single().id
        vm.startEdit(id)
        vm.saveEditedTask(id, "新标题")
        val task = repo.getTasks().single()
        assertEquals("新标题", task.title)
        assertNull(vm.editingTaskId.value)
    }

    @Test
    fun saveEditedTask_blank_deletesTask() = runTest {
        val (vm, repo) = newVm()
        vm.saveNewTask("删我")
        val id = repo.getTasks().single().id
        vm.startEdit(id)
        vm.saveEditedTask(id, "  ")
        assertEquals(0, repo.getTasks().size)
        assertNull(vm.editingTaskId.value)
    }

    @Test
    fun discardEditor_afterEdit_keepsTaskUnchanged() = runTest {
        val (vm, repo) = newVm()
        vm.saveNewTask("原文")
        val id = repo.getTasks().single().id
        vm.startEdit(id)
        vm.discardEditor()
        assertEquals("原文", repo.getTasks().single().title)
        assertNull(vm.editingTaskId.value)
        assertFalse(vm.addingNew.value)
    }

    @Test
    fun discardEditor_afterAdd_createsNothing() = runTest {
        val (vm, repo) = newVm()
        vm.startAdd()
        vm.discardEditor()
        assertEquals(0, repo.getTasks().size)
        assertFalse(vm.addingNew.value)
    }

    @Test
    fun startAdd_clearsEditingId() = runTest {
        val (vm, _) = newVm()
        vm.startEdit(5L)
        vm.startAdd()
        assertNull(vm.editingTaskId.value)
        assertTrue(vm.addingNew.value)
    }

    @Test
    fun startEdit_clearsAddingNew() = runTest {
        val (vm, _) = newVm()
        vm.startAdd()
        vm.startEdit(3L)
        assertFalse(vm.addingNew.value)
        assertEquals(3L, vm.editingTaskId.value)
    }
}
