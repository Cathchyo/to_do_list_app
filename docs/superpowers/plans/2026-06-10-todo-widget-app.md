# 待办清单 App（带桌面小组件）实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 用原生 Kotlin 做一个安卓待办清单 App，带可交互桌面小组件（显示待办、桌面勾选完成、点击进 App），数据本地存储。

**Architecture:** 单模块 App。App 界面（Jetpack Compose）与桌面小组件（Jetpack Glance）共用同一个 Room 数据库；数据逻辑集中在 Repository，可在纯 JVM 上做 TDD 单元测试。任何一边改数据，另一边刷新。

**Tech Stack:** Kotlin · Jetpack Compose (Material 3) · Jetpack Glance · Room (SQLite) · Gradle (Kotlin DSL) · JUnit + kotlinx-coroutines-test。

---

## 前置条件（执行前确认）

- 已安装 Android Studio（含 Android SDK、Gradle、JDK 17）。
- 有一台可用设备：真机（开启「开发者选项 → USB 调试」并 USB 连接）或 Android Studio 内置模拟器。
- 命令行能运行 `gradlew`（Windows 用 `.\gradlew.bat`）。
- 包名统一用 `com.example.todowidget`；应用显示名「待办」。
- minSdk = 26，targetSdk = 34，compileSdk = 34。

> 版本号说明：下文固定了一组在 2026 年初可用的稳定版本。若某个版本在你的环境无法解析，升到该库的最新稳定版即可（不影响代码结构）。

## 文件结构

```
to_do_list_app/
├── settings.gradle.kts                 项目设置、模块、依赖仓库
├── build.gradle.kts                    根构建脚本（插件声明）
├── gradle.properties                   Gradle/AndroidX 开关
├── gradle/libs.versions.toml           版本目录（统一管理依赖版本）
├── app/
│   ├── build.gradle.kts                app 模块构建脚本、依赖
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml     声明 Activity、Application、Widget
│       │   ├── kotlin/com/example/todowidget/
│       │   │   ├── TodoApp.kt          Application：提供全局数据库/Repository
│       │   │   ├── MainActivity.kt     入口 Activity，承载 Compose
│       │   │   ├── data/
│       │   │   │   ├── Task.kt         Room 实体
│       │   │   │   ├── TaskDao.kt      DAO 接口
│       │   │   │   ├── TodoDatabase.kt Room 数据库
│       │   │   │   └── TaskRepository.kt  业务逻辑（增/删/勾选/排序）
│       │   │   ├── ui/
│       │   │   │   ├── TaskViewModel.kt   状态 + 调用 Repository
│       │   │   │   ├── TaskListScreen.kt  主屏幕 Compose
│       │   │   │   └── theme/Theme.kt     Compose 主题
│       │   │   └── widget/
│       │   │       ├── TodoWidget.kt        GlanceAppWidget：小组件 UI
│       │   │       ├── TodoWidgetReceiver.kt 小组件 Receiver
│       │   │       └── ToggleTaskAction.kt   桌面勾选回调
│       │   └── res/
│       │       ├── values/strings.xml
│       │       ├── xml/todo_widget_info.xml  小组件元数据
│       │       └── drawable/widget_preview.xml
│       └── test/kotlin/com/example/todowidget/data/
│           ├── FakeTaskDao.kt          内存假实现，供 Repository 测试
│           └── TaskRepositoryTest.kt   TDD 核心：业务逻辑单元测试
```

**核心思路：** `TaskRepository` 依赖 `TaskDao` 接口；用一个纯内存的 `FakeTaskDao` 在 JVM 上测试 Repository 的所有业务逻辑（无需真机、秒级运行）。Room/DAO 的真实实现与 UI、小组件通过"在设备上观察行为"来验证。

---

## Task 1: 项目脚手架（Gradle + 清单 + Application）

**Files:**
- Create: `settings.gradle.kts`
- Create: `build.gradle.kts`
- Create: `gradle.properties`
- Create: `gradle/libs.versions.toml`
- Create: `app/build.gradle.kts`
- Create: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/res/values/strings.xml`
- Create: `app/src/main/kotlin/com/example/todowidget/TodoApp.kt`

- [ ] **Step 1: 创建 `gradle/libs.versions.toml`（版本目录）**

```toml
[versions]
agp = "8.5.2"
kotlin = "2.0.20"
ksp = "2.0.20-1.0.25"
coreKtx = "1.13.1"
lifecycle = "2.8.4"
activityCompose = "1.9.1"
composeBom = "2024.09.00"
room = "2.6.1"
glance = "1.1.0"
junit = "4.13.2"
coroutinesTest = "1.8.1"

[libraries]
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
androidx-lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-ui-graphics = { group = "androidx.compose.ui", name = "ui-graphics" }
androidx-ui-tooling = { group = "androidx.compose.ui", name = "ui-tooling" }
androidx-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
androidx-material3 = { group = "androidx.compose.material3", name = "material3" }
androidx-room-runtime = { group = "androidx.room", name = "room-runtime", version.ref = "room" }
androidx-room-ktx = { group = "androidx.room", name = "room-ktx", version.ref = "room" }
androidx-room-compiler = { group = "androidx.room", name = "room-compiler", version.ref = "room" }
androidx-glance-appwidget = { group = "androidx.glance", name = "glance-appwidget", version.ref = "glance" }
androidx-glance-material3 = { group = "androidx.glance", name = "glance-material3", version.ref = "glance" }
junit = { group = "junit", name = "junit", version.ref = "junit" }
kotlinx-coroutines-test = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-test", version.ref = "coroutinesTest" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
```

- [ ] **Step 2: 创建 `settings.gradle.kts`**

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "TodoWidget"
include(":app")
```

- [ ] **Step 3: 创建根 `build.gradle.kts`**

```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
```

- [ ] **Step 4: 创建 `gradle.properties`**

```properties
org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
```

- [ ] **Step 5: 创建 `app/build.gradle.kts`**

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.example.todowidget"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.todowidget"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }
    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    sourceSets["main"].kotlin.srcDir("src/main/kotlin")
    sourceSets["test"].kotlin.srcDir("src/test/kotlin")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    debugImplementation(libs.androidx.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
```

- [ ] **Step 6: 创建 `app/src/main/res/values/strings.xml`**

```xml
<resources>
    <string name="app_name">待办</string>
    <string name="widget_description">待办清单小组件</string>
</resources>
```

- [ ] **Step 7: 创建 `app/src/main/kotlin/com/example/todowidget/TodoApp.kt`**

> 先建一个占位 Application；`database`/`repository` 在后续 Task 接入。现在只放最小骨架，保证清单能引用到它。

```kotlin
package com.example.todowidget

import android.app.Application

class TodoApp : Application()
```

- [ ] **Step 8: 创建 `app/src/main/AndroidManifest.xml`**

> MainActivity 与 Widget 的声明在后续 Task 补全。先放最小可编译版本（仅 Application）。

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application
        android:name=".TodoApp"
        android:label="@string/app_name"
        android:icon="@android:drawable/ic_menu_agenda"
        android:theme="@android:style/Theme.Material.Light.NoActionBar">
    </application>
</manifest>
```

- [ ] **Step 9: 生成 Gradle Wrapper（若仓库尚无 wrapper）**

在项目根目录运行（需本机已装 Gradle，或用 Android Studio 打开项目时自动生成）：

Run: `gradle wrapper --gradle-version 8.9`
Expected: 生成 `gradlew`、`gradlew.bat`、`gradle/wrapper/` 文件

> 若本机未装独立 Gradle：用 Android Studio「Open」打开本项目目录，IDE 会自动下载 wrapper 与依赖。

- [ ] **Step 10: 验证项目可编译**

Run: `.\gradlew.bat :app:assembleDebug`
Expected: BUILD SUCCESSFUL（首次会下载依赖，耗时较长）

- [ ] **Step 11: 提交**

```bash
git add settings.gradle.kts build.gradle.kts gradle.properties gradle/ app/build.gradle.kts app/src/main/AndroidManifest.xml app/src/main/res/values/strings.xml app/src/main/kotlin/com/example/todowidget/TodoApp.kt gradlew gradlew.bat
git commit -m "chore: scaffold android project (gradle, manifest, application)"
```

---

## Task 2: 数据实体与 DAO 接口

**Files:**
- Create: `app/src/main/kotlin/com/example/todowidget/data/Task.kt`
- Create: `app/src/main/kotlin/com/example/todowidget/data/TaskDao.kt`

- [ ] **Step 1: 创建 `Task.kt`（Room 实体）**

```kotlin
package com.example.todowidget.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tasks")
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val isDone: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)
```

- [ ] **Step 2: 创建 `TaskDao.kt`（DAO 接口）**

> 返回 `Flow` 让 UI 与小组件能观察变化；排序在查询里做：未完成在上，再按创建时间升序。

```kotlin
package com.example.todowidget.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY isDone ASC, createdAt ASC")
    fun observeAll(): Flow<List<Task>>

    @Query("SELECT * FROM tasks ORDER BY isDone ASC, createdAt ASC")
    suspend fun getAll(): List<Task>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getById(id: Long): Task?

    @Insert
    suspend fun insert(task: Task): Long

    @Update
    suspend fun update(task: Task)

    @Delete
    suspend fun delete(task: Task)
}
```

- [ ] **Step 3: 验证可编译**

Run: `.\gradlew.bat :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 4: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/data/Task.kt app/src/main/kotlin/com/example/todowidget/data/TaskDao.kt
git commit -m "feat: add Task entity and TaskDao"
```

---

## Task 3: Repository 业务逻辑（TDD 核心）

**Files:**
- Create: `app/src/test/kotlin/com/example/todowidget/data/FakeTaskDao.kt`
- Create: `app/src/test/kotlin/com/example/todowidget/data/TaskRepositoryTest.kt`
- Create: `app/src/main/kotlin/com/example/todowidget/data/TaskRepository.kt`

- [ ] **Step 1: 创建 `FakeTaskDao.kt`（内存假实现）**

```kotlin
package com.example.todowidget.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeTaskDao : TaskDao {
    private val state = MutableStateFlow<List<Task>>(emptyList())
    private var nextId = 1L

    private fun sorted(list: List<Task>): List<Task> =
        list.sortedWith(compareBy({ it.isDone }, { it.createdAt }))

    override fun observeAll(): Flow<List<Task>> = state.map { sorted(it) }

    override suspend fun getAll(): List<Task> = sorted(state.value)

    override suspend fun getById(id: Long): Task? = state.value.find { it.id == id }

    override suspend fun insert(task: Task): Long {
        val id = nextId++
        state.value = state.value + task.copy(id = id)
        return id
    }

    override suspend fun update(task: Task) {
        state.value = state.value.map { if (it.id == task.id) task else it }
    }

    override suspend fun delete(task: Task) {
        state.value = state.value.filterNot { it.id == task.id }
    }
}
```

- [ ] **Step 2: 写失败的测试 `TaskRepositoryTest.kt`**

```kotlin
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
    fun observeTasks_incompleteBeforeComplete() = runTest {
        val repo = repo()
        val a = repo.addTask("A")
        repo.addTask("B")
        repo.toggleDone(a) // A 变完成，应排到后面
        val tasks = repo.observeTasks().first()
        assertEquals("B", tasks[0].title)
        assertEquals("A", tasks[1].title)
    }
}
```

- [ ] **Step 3: 运行测试，确认失败**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.example.todowidget.data.TaskRepositoryTest"`
Expected: 编译失败 / 测试失败，提示 `TaskRepository` 未定义

- [ ] **Step 4: 写最小实现 `TaskRepository.kt`**

```kotlin
package com.example.todowidget.data

import kotlinx.coroutines.flow.Flow

class TaskRepository(private val dao: TaskDao) {

    fun observeTasks(): Flow<List<Task>> = dao.observeAll()

    suspend fun getTasks(): List<Task> = dao.getAll()

    /** 返回新任务 id；空白标题忽略，返回 -1。 */
    suspend fun addTask(title: String): Long {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return -1
        return dao.insert(Task(title = trimmed))
    }

    suspend fun toggleDone(id: Long) {
        val task = dao.getById(id) ?: return
        dao.update(task.copy(isDone = !task.isDone))
    }

    suspend fun deleteTask(id: Long) {
        val task = dao.getById(id) ?: return
        dao.delete(task)
    }
}
```

- [ ] **Step 5: 运行测试，确认通过**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "com.example.todowidget.data.TaskRepositoryTest"`
Expected: BUILD SUCCESSFUL，5 个测试全部 PASS

- [ ] **Step 6: 提交**

```bash
git add app/src/test/kotlin/com/example/todowidget/data/ app/src/main/kotlin/com/example/todowidget/data/TaskRepository.kt
git commit -m "feat: add TaskRepository with TDD unit tests"
```

---

## Task 4: Room 数据库 + 全局接入（Application）

**Files:**
- Create: `app/src/main/kotlin/com/example/todowidget/data/TodoDatabase.kt`
- Modify: `app/src/main/kotlin/com/example/todowidget/TodoApp.kt`

- [ ] **Step 1: 创建 `TodoDatabase.kt`**

```kotlin
package com.example.todowidget.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [Task::class], version = 1, exportSchema = false)
abstract class TodoDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao

    companion object {
        @Volatile private var instance: TodoDatabase? = null

        fun get(context: Context): TodoDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TodoDatabase::class.java,
                    "todo.db"
                ).build().also { instance = it }
            }
    }
}
```

- [ ] **Step 2: 修改 `TodoApp.kt`，暴露全局 Repository**

```kotlin
package com.example.todowidget

import android.app.Application
import com.example.todowidget.data.TaskRepository
import com.example.todowidget.data.TodoDatabase

class TodoApp : Application() {
    val repository: TaskRepository by lazy {
        TaskRepository(TodoDatabase.get(this).taskDao())
    }

    companion object {
        lateinit var instance: TodoApp
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }
}
```

- [ ] **Step 3: 验证可编译**

Run: `.\gradlew.bat :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL（Room 注解处理生成 DAO 实现）

- [ ] **Step 4: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/data/TodoDatabase.kt app/src/main/kotlin/com/example/todowidget/TodoApp.kt
git commit -m "feat: add Room database and expose global repository"
```

---

## Task 5: App 主屏幕（Compose UI）

**Files:**
- Create: `app/src/main/kotlin/com/example/todowidget/ui/theme/Theme.kt`
- Create: `app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt`
- Create: `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt`
- Create: `app/src/main/kotlin/com/example/todowidget/MainActivity.kt`
- Modify: `app/src/main/AndroidManifest.xml`

- [ ] **Step 1: 创建 `ui/theme/Theme.kt`（最小主题）**

```kotlin
package com.example.todowidget.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

@Composable
fun TodoTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = colors, content = content)
}
```

- [ ] **Step 2: 创建 `ui/TaskViewModel.kt`**

> 本步的 ViewModel 先不引用小组件，保持纯净；Task 8 才会加入"改数据后刷新小组件"的调用（届时会整文件替换本文件）。

```kotlin
package com.example.todowidget.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.todowidget.data.Task
import com.example.todowidget.data.TaskRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TaskViewModel(private val repository: TaskRepository) : ViewModel() {

    val tasks: StateFlow<List<Task>> =
        repository.observeTasks().stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )

    fun add(title: String) = viewModelScope.launch { repository.addTask(title) }
    fun toggle(id: Long) = viewModelScope.launch { repository.toggleDone(id) }
    fun delete(id: Long) = viewModelScope.launch { repository.deleteTask(id) }
}
```

- [ ] **Step 3: 创建 `ui/TaskListScreen.kt`**

```kotlin
package com.example.todowidget.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.todowidget.data.Task

@Composable
fun TaskListScreen(viewModel: TaskViewModel) {
    val tasks by viewModel.tasks.collectAsState()
    var input by remember { mutableStateOf("") }

    Scaffold { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("添加待办…") },
                    singleLine = true
                )
                IconButton(onClick = {
                    viewModel.add(input)
                    input = ""
                }) {
                    Icon(Icons.Filled.Add, contentDescription = "添加")
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(tasks, key = { it.id }) { task ->
                    TaskRow(
                        task = task,
                        onToggle = { viewModel.toggle(task.id) },
                        onDelete = { viewModel.delete(task.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskRow(task: Task, onToggle: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = task.isDone, onCheckedChange = { onToggle() })
        Text(
            text = task.title,
            modifier = Modifier.weight(1f),
            textDecoration = if (task.isDone) TextDecoration.LineThrough else null
        )
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = "删除")
        }
    }
}
```

- [ ] **Step 4: 创建 `MainActivity.kt`**

```kotlin
package com.example.todowidget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.todowidget.ui.TaskListScreen
import com.example.todowidget.ui.TaskViewModel
import com.example.todowidget.ui.theme.TodoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = (application as TodoApp).repository
        setContent {
            TodoTheme {
                val vm: TaskViewModel = viewModel(
                    factory = object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T =
                            TaskViewModel(repository) as T
                    }
                )
                TaskListScreen(vm)
            }
        }
    }
}
```

- [ ] **Step 5: 修改 `AndroidManifest.xml`，注册 MainActivity**

将 `<application>` 内容替换为：

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application
        android:name=".TodoApp"
        android:label="@string/app_name"
        android:icon="@android:drawable/ic_menu_agenda"
        android:theme="@android:style/Theme.Material.Light.NoActionBar">
        <activity
            android:name=".MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```

- [ ] **Step 6: 在设备/模拟器上运行验证**

Run: `.\gradlew.bat :app:installDebug`（先连真机或启动模拟器）
Expected: BUILD SUCCESSFUL；手机出现「待办」App

手动验证：
- 输入文字点「+」→ 列表新增一条
- 勾选 → 文字加删除线并排到下方
- 点删除图标 → 该条消失
- 杀掉 App 重开 → 数据还在（Room 持久化生效）

- [ ] **Step 7: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/ui/ app/src/main/kotlin/com/example/todowidget/MainActivity.kt app/src/main/AndroidManifest.xml
git commit -m "feat: add task list screen (compose UI)"
```

---

## Task 6: 桌面小组件——只读显示（Glance）

**Files:**
- Create: `app/src/main/kotlin/com/example/todowidget/widget/TodoWidget.kt`
- Create: `app/src/main/kotlin/com/example/todowidget/widget/TodoWidgetReceiver.kt`
- Create: `app/src/main/res/xml/todo_widget_info.xml`
- Create: `app/src/main/res/drawable/widget_preview.xml`
- Modify: `app/src/main/AndroidManifest.xml`

- [ ] **Step 1: 创建 `widget/TodoWidget.kt`（先只显示列表）**

> 小组件在自己的渲染上下文里直接读数据库（同进程、共用 Room）。最多显示 6 条未完成项。

```kotlin
package com.example.todowidget.widget

import android.content.Context
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.todowidget.TodoApp

class TodoWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: androidx.glance.GlanceId) {
        val repository = (context.applicationContext as TodoApp).repository
        val tasks = repository.getTasks().filter { !it.isDone }.take(6)

        provideContent {
            Column(modifier = GlanceModifier.fillMaxSize().padding(8.dp)) {
                Text(
                    text = "待办",
                    style = TextStyle(color = ColorProvider(Color.Black))
                )
                if (tasks.isEmpty()) {
                    Text(
                        text = "暂无待办 🎉",
                        style = TextStyle(color = ColorProvider(Color.Gray))
                    )
                } else {
                    tasks.forEach { task ->
                        Text(
                            text = "• ${task.title}",
                            style = TextStyle(color = ColorProvider(Color.Black))
                        )
                    }
                }
            }
        }
    }
}
```

- [ ] **Step 2: 创建 `widget/TodoWidgetReceiver.kt`**

```kotlin
package com.example.todowidget.widget

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

class TodoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodoWidget()
}
```

- [ ] **Step 3: 创建 `res/drawable/widget_preview.xml`（占位预览图）**

```xml
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android"
    android:shape="rectangle">
    <solid android:color="#FFFFFF" />
    <corners android:radius="8dp" />
</shape>
```

- [ ] **Step 4: 创建 `res/xml/todo_widget_info.xml`（小组件元数据）**

```xml
<?xml version="1.0" encoding="utf-8"?>
<appwidget-provider xmlns:android="http://schemas.android.com/apk/res/android"
    android:minWidth="180dp"
    android:minHeight="110dp"
    android:targetCellWidth="3"
    android:targetCellHeight="2"
    android:resizeMode="horizontal|vertical"
    android:widgetCategory="home_screen"
    android:description="@string/widget_description"
    android:previewImage="@drawable/widget_preview"
    android:initialLayout="@android:layout/simple_list_item_1" />
```

- [ ] **Step 5: 修改 `AndroidManifest.xml`，注册小组件 Receiver**

在 `<application>` 内、`</application>` 之前加入：

```xml
        <receiver
            android:name=".widget.TodoWidgetReceiver"
            android:exported="true">
            <intent-filter>
                <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
            </intent-filter>
            <meta-data
                android:name="android.appwidget.provider"
                android:resource="@xml/todo_widget_info" />
        </receiver>
```

- [ ] **Step 6: 在设备上运行并验证**

Run: `.\gradlew.bat :app:installDebug`
Expected: BUILD SUCCESSFUL

手动验证：
- 长按桌面 → 添加小组件 → 找到「待办」→ 拖到桌面
- 小组件显示当前未完成待办（最多 6 条）；无待办时显示「暂无待办 🎉」
- 在 App 里加一条后，小组件可能需手动刷新（Task 8 实现自动刷新）

- [ ] **Step 7: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/widget/ app/src/main/res/xml/todo_widget_info.xml app/src/main/res/drawable/widget_preview.xml app/src/main/AndroidManifest.xml
git commit -m "feat: add read-only home screen widget (glance)"
```

---

## Task 7: 小组件交互——桌面勾选 + 点击进 App

**Files:**
- Create: `app/src/main/kotlin/com/example/todowidget/widget/ToggleTaskAction.kt`
- Modify: `app/src/main/kotlin/com/example/todowidget/widget/TodoWidget.kt`

- [ ] **Step 1: 创建 `widget/ToggleTaskAction.kt`（勾选回调）**

> 点击小组件里的某条 → 该回调在后台把它标记完成 → 刷新小组件。`taskIdKey` 用于把被点的任务 id 传给回调。

```kotlin
package com.example.todowidget.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.example.todowidget.TodoApp

val taskIdKey = ActionParameters.Key<Long>("task_id")

class ToggleTaskAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val id = parameters[taskIdKey] ?: return
        val repository = (context.applicationContext as TodoApp).repository
        repository.toggleDone(id)
        TodoWidget().update(context, glanceId)
    }
}
```

- [ ] **Step 2: 修改 `TodoWidget.kt`——每条可点击勾选，标题点击进 App**

整个文件替换为：

```kotlin
package com.example.todowidget.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.todowidget.MainActivity
import com.example.todowidget.TodoApp

class TodoWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repository = (context.applicationContext as TodoApp).repository
        val tasks = repository.getTasks().filter { !it.isDone }.take(6)

        provideContent {
            Column(modifier = GlanceModifier.fillMaxSize().padding(8.dp)) {
                Text(
                    text = "待办",
                    style = TextStyle(color = ColorProvider(Color.Black)),
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(actionStartActivity<MainActivity>())
                )
                if (tasks.isEmpty()) {
                    Text(
                        text = "暂无待办 🎉",
                        style = TextStyle(color = ColorProvider(Color.Gray))
                    )
                } else {
                    tasks.forEach { task ->
                        Row(modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp)) {
                            Text(
                                text = "☐ ${task.title}",
                                style = TextStyle(color = ColorProvider(Color.Black)),
                                modifier = GlanceModifier.clickable(
                                    actionRunCallback<ToggleTaskAction>(
                                        actionParametersOf(taskIdKey to task.id)
                                    )
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}
```

- [ ] **Step 3: 在设备上运行并验证**

Run: `.\gradlew.bat :app:installDebug`
Expected: BUILD SUCCESSFUL

手动验证：
- 桌面小组件点某条前面的「☐ 文字」→ 该条标记完成、从小组件消失（被过滤掉）
- 点小组件标题「待办」→ 打开 App
- 回到 App，刚才桌面勾选的那条显示为已完成

- [ ] **Step 4: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/widget/
git commit -m "feat: widget checkbox toggle and tap-to-open app"
```

---

## Task 8: App 改数据时自动刷新小组件

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt`

- [ ] **Step 1: 修改 `TaskViewModel.kt`，每次改动后刷新小组件**

> `TodoWidget().updateAll(context)` 会刷新桌面上所有该小组件实例。需要 Application 的 Context。

整个文件替换为：

```kotlin
package com.example.todowidget.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.todowidget.data.Task
import com.example.todowidget.data.TaskRepository
import com.example.todowidget.widget.TodoWidget
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TaskViewModel(
    private val repository: TaskRepository,
    private val appContext: Context
) : ViewModel() {

    val tasks: StateFlow<List<Task>> =
        repository.observeTasks().stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList()
        )

    private fun refreshWidget() = viewModelScope.launch {
        TodoWidget().updateAll(appContext)
    }

    fun add(title: String) = viewModelScope.launch {
        repository.addTask(title)
        refreshWidget()
    }

    fun toggle(id: Long) = viewModelScope.launch {
        repository.toggleDone(id)
        refreshWidget()
    }

    fun delete(id: Long) = viewModelScope.launch {
        repository.deleteTask(id)
        refreshWidget()
    }
}
```

- [ ] **Step 2: 修改 `MainActivity.kt` 的 ViewModel 工厂，传入 appContext**

将 `MainActivity.kt` 里创建 `TaskViewModel(repository)` 的那行改为：

```kotlin
                            TaskViewModel(repository, applicationContext) as T
```

- [ ] **Step 3: 在设备上运行并验证**

Run: `.\gradlew.bat :app:installDebug`
Expected: BUILD SUCCESSFUL

手动验证：
- App 里新增一条 → **不手动刷新**，桌面小组件自动出现该条
- App 里勾选完成一条 → 桌面小组件自动移除该条
- 桌面勾选一条 → App 在前台时通过 Flow 自动更新（Task 7 已验证回调侧刷新）

- [ ] **Step 4: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt app/src/main/kotlin/com/example/todowidget/MainActivity.kt
git commit -m "feat: auto-refresh widget when app changes data"
```

---

## Task 9: 打包与装机说明文档

**Files:**
- Create: `docs/INSTALL.md`

- [ ] **Step 1: 创建 `docs/INSTALL.md`**

````markdown
# 安装到自己手机

## 开发期（最快，推荐）
1. 手机开启「开发者选项 → USB 调试」，USB 连电脑
2. 项目根目录运行：`.\gradlew.bat installDebug`
   （或在 Android Studio 点绿色 Run 按钮）
3. 手机出现「待办」App，改完代码重复此步即可一键更新

## 添加桌面小组件
长按桌面空白处 → 选「小组件 / Widgets」→ 找到「待办」→ 拖到桌面，可拖角调整大小

## 生成独立安装包（APK）
个人自用直接装 debug 包即可：
```
.\gradlew.bat assembleDebug
```
生成位置：`app/build/outputs/apk/debug/app-debug.apk`
把这个文件传到手机（微信/数据线/网盘），点开安装（需允许「未知来源」安装）。

## 常见问题
- 装不上 / 提示签名冲突：先卸载手机上的旧版再装
- 小组件不刷新：移除后重新添加一次小组件
- 构建报版本无法解析：把 `gradle/libs.versions.toml` 里对应库升到最新稳定版
````

- [ ] **Step 2: 提交**

```bash
git add docs/INSTALL.md
git commit -m "docs: add install and packaging guide"
```

---

## 完成标准（验收清单）

- [ ] App 能添加、删除、勾选完成待办，数据重启后仍在
- [ ] 桌面小组件显示未完成待办
- [ ] 桌面点小组件某条可标记完成并消失
- [ ] 桌面点小组件标题可打开 App
- [ ] App 改数据后小组件自动刷新
- [ ] `:app:testDebugUnitTest` 全部通过（Repository 5 个测试）
- [ ] `docs/INSTALL.md` 说明可照着把 App 装进手机

## 后续（V2，不在本计划内）
截止日期/到点通知提醒 · 分类/标签 · 优先级/手动排序 · 重复任务。每个特性走独立的 spec → plan → 实施循环。
