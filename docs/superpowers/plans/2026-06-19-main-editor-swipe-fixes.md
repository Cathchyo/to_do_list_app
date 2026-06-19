# Main Editor and Swipe Fixes Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make inline task editing explicit and reliable, save on the first system-back action, place the initial cursor at the end, and render swipe actions as a correctly aligned reveal layer.

**Architecture:** Add small, pure helpers for edit-session completion, mutation sequencing, and swipe reveal calculation so the behavior can be driven by failing JVM tests. Keep Compose responsible for focus, IME visibility, and rendering; route all completion signals through one guarded action. Preserve the existing Repository and Room schema.

**Tech Stack:** Kotlin 2.0.20, Jetpack Compose/Material 3, AndroidX Activity, Room, JUnit 4, kotlinx-coroutines-test, Compose UI instrumentation tests, Gradle 8.9

---

## File map

- Create `app/src/main/kotlin/com/example/todowidget/ui/EditorSession.kt`: pure editor initialization and one-shot finish decision.
- Create `app/src/test/kotlin/com/example/todowidget/ui/EditorSessionTest.kt`: cursor, trimming, blank, and duplicate-finish tests.
- Create `app/src/main/kotlin/com/example/todowidget/ui/TaskMutationRunner.kt`: ordered persistence/refresh execution with safe failure logging hooks.
- Create `app/src/test/kotlin/com/example/todowidget/ui/TaskMutationRunnerTest.kt`: persistence, refresh, logging, and cancellation tests.
- Modify `app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt`: route add/edit persistence through `TaskMutationRunner`.
- Modify `gradle/libs.versions.toml`: add AndroidX instrumentation and Compose UI test libraries.
- Modify `app/build.gradle.kts`: configure the instrumentation runner and UI test dependencies.
- Create `app/src/androidTest/kotlin/com/example/todowidget/ui/EditingCardTest.kt`: save-button, blank, and back-dispatch UI tests.
- Modify `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt`: replace focus-loss saving, add explicit save, observe IME closure, initialize cursor, and align swipe layers.
- Create `app/src/main/kotlin/com/example/todowidget/ui/SwipeReveal.kt`: pure swipe direction/intensity calculation.
- Create `app/src/test/kotlin/com/example/todowidget/ui/SwipeRevealTest.kt`: direction, progress, clamp, and zero-width tests.

Before editing `TaskListScreen.kt`, preserve the existing unrelated behavior. The current uncommitted `pointerInput` block at lines 173–191 is directly superseded by this specification and is the only pre-existing working-tree change that this plan intentionally removes.

### Task 1: Model one editor session

**Files:**
- Create: `app/src/test/kotlin/com/example/todowidget/ui/EditorSessionTest.kt`
- Create: `app/src/main/kotlin/com/example/todowidget/ui/EditorSession.kt`

- [ ] **Step 1: Write the failing editor-session tests**

```kotlin
package com.example.todowidget.ui

import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class EditorSessionTest {

    @Test
    fun initialEditorValue_placesCursorAtEnd() {
        val value = initialEditorValue("任务内容")

        assertEquals("任务内容", value.text)
        assertEquals(TextRange(value.text.length), value.selection)
    }

    @Test
    fun resolve_trimsOuterWhitespaceButKeepsNewlines() {
        val gate = EditFinishGate()

        assertEquals(
            EditFinishAction.Save("第一行\n第二行"),
            gate.resolve("  第一行\n第二行  ")
        )
    }

    @Test
    fun resolve_blankTextCancels() {
        assertSame(EditFinishAction.Cancel, EditFinishGate().resolve(" \n "))
    }

    @Test
    fun resolve_onlyEmitsOnce() {
        val gate = EditFinishGate()

        assertEquals(EditFinishAction.Save("A"), gate.resolve("A"))
        assertNull(gate.resolve("A"))
    }
}
```

- [ ] **Step 2: Run the focused test and verify RED**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat testDebugUnitTest --tests com.example.todowidget.ui.EditorSessionTest --no-daemon
```

Expected: compilation fails with unresolved references to `initialEditorValue`, `EditFinishGate`, and `EditFinishAction`.

- [ ] **Step 3: Implement the minimal editor-session model**

```kotlin
package com.example.todowidget.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

internal sealed interface EditFinishAction {
    data class Save(val title: String) : EditFinishAction
    data object Cancel : EditFinishAction
}

internal fun initialEditorValue(text: String): TextFieldValue =
    TextFieldValue(
        text = text,
        selection = TextRange(text.length)
    )

internal class EditFinishGate {
    private var finished = false

    fun resolve(text: String): EditFinishAction? {
        if (finished) return null
        finished = true
        val trimmed = text.trim()
        return if (trimmed.isEmpty()) {
            EditFinishAction.Cancel
        } else {
            EditFinishAction.Save(trimmed)
        }
    }
}
```

- [ ] **Step 4: Run the focused test and verify GREEN**

Run the command from Step 2.

Expected: `EditorSessionTest` passes with four tests and Gradle exits 0.

- [ ] **Step 5: Commit the editor-session model**

```powershell
git add -- app/src/main/kotlin/com/example/todowidget/ui/EditorSession.kt app/src/test/kotlin/com/example/todowidget/ui/EditorSessionTest.kt
git commit -m "feat: model one-shot editor completion"
```

### Task 2: Separate persistence from widget refresh failures

**Files:**
- Create: `app/src/test/kotlin/com/example/todowidget/ui/TaskMutationRunnerTest.kt`
- Create: `app/src/main/kotlin/com/example/todowidget/ui/TaskMutationRunner.kt`
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt:22-65`

- [ ] **Step 1: Write the failing mutation-runner tests**

```kotlin
package com.example.todowidget.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TaskMutationRunnerTest {
    private data class Failure(
        val operation: String,
        val taskId: Long?,
        val message: String?
    )

    @Test
    fun run_persistsBeforeRefreshing() = runTest {
        val events = mutableListOf<String>()
        val runner = TaskMutationRunner { _, _, _ -> fail("unexpected failure") }

        runner.run(
            operation = "saveEdit",
            taskId = 7L,
            mutation = { events += "persist" },
            refresh = { events += "refresh" }
        )

        assertEquals(listOf("persist", "refresh"), events)
    }

    @Test
    fun run_mutationFailureSkipsRefreshAndLogsMetadata() = runTest {
        val failures = mutableListOf<Failure>()
        var refreshed = false
        val runner = TaskMutationRunner { operation, taskId, error ->
            failures += Failure(operation, taskId, error.message)
        }

        runner.run(
            operation = "saveEdit",
            taskId = 9L,
            mutation = { error("database unavailable") },
            refresh = { refreshed = true }
        )

        assertFalse(refreshed)
        assertEquals(listOf(Failure("saveEdit", 9L, "database unavailable")), failures)
    }

    @Test
    fun run_refreshFailureDoesNotUndoSuccessfulMutation() = runTest {
        val failures = mutableListOf<Failure>()
        var persisted = false
        val runner = TaskMutationRunner { operation, taskId, error ->
            failures += Failure(operation, taskId, error.message)
        }

        runner.run(
            operation = "confirmAdd",
            taskId = null,
            mutation = { persisted = true },
            refresh = { error("widget unavailable") }
        )

        assertTrue(persisted)
        assertEquals(
            listOf(Failure("confirmAdd.refreshWidget", null, "widget unavailable")),
            failures
        )
    }

    @Test
    fun run_rethrowsCancellation() = runTest {
        val runner = TaskMutationRunner { _, _, _ -> fail("cancellation must not be logged") }

        try {
            runner.run(
                operation = "saveEdit",
                taskId = 1L,
                mutation = { throw CancellationException("cancelled") },
                refresh = {}
            )
            fail("CancellationException expected")
        } catch (error: CancellationException) {
            assertEquals("cancelled", error.message)
        }
    }
}
```

- [ ] **Step 2: Run the focused test and verify RED**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat testDebugUnitTest --tests com.example.todowidget.ui.TaskMutationRunnerTest --no-daemon
```

Expected: compilation fails because `TaskMutationRunner` does not exist.

- [ ] **Step 3: Implement the mutation runner**

```kotlin
package com.example.todowidget.ui

import kotlinx.coroutines.CancellationException

internal class TaskMutationRunner(
    private val onFailure: (operation: String, taskId: Long?, error: Throwable) -> Unit
) {
    suspend fun run(
        operation: String,
        taskId: Long?,
        mutation: suspend () -> Unit,
        refresh: suspend () -> Unit
    ) {
        try {
            mutation()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            onFailure(operation, taskId, error)
            return
        }

        try {
            refresh()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            onFailure("$operation.refreshWidget", taskId, error)
        }
    }
}
```

- [ ] **Step 4: Run the focused test and verify GREEN**

Run the command from Step 2.

Expected: `TaskMutationRunnerTest` passes with four tests and Gradle exits 0.

- [ ] **Step 5: Route editor mutations through the runner**

Add `import android.util.Log` to `TaskViewModel.kt`. Add these members after `addingNew`:

```kotlin
    private val mutationRunner = TaskMutationRunner { operation, taskId, error ->
        val idSuffix = taskId?.let { " taskId=$it" }.orEmpty()
        Log.e("TaskViewModel", "$operation failed$idSuffix", error)
    }

    private fun launchMutation(
        operation: String,
        taskId: Long? = null,
        mutation: suspend () -> Unit
    ) = viewModelScope.launch {
        mutationRunner.run(operation, taskId, mutation, ::refreshWidget)
    }
```

Replace `saveEdit` and `confirmAdd` with:

```kotlin
    fun saveEdit(id: Long, newTitle: String) {
        _editingTaskId.value = null
        launchMutation(operation = "saveEdit", taskId = id) {
            repository.updateTask(id, newTitle)
        }
    }

    fun confirmAdd(title: String) {
        _addingNew.value = false
        launchMutation(operation = "confirmAdd") {
            repository.addTask(title)
        }
    }
```

Do not route toggle, delete, restore, or the legacy `add` method through this helper in this task; their behavior is outside the approved editor scope.

- [ ] **Step 6: Run all JVM tests**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat testDebugUnitTest --no-daemon
```

Expected: existing Repository tests and the eight new UI-domain tests pass; Gradle exits 0.

- [ ] **Step 7: Commit mutation sequencing**

```powershell
git add -- app/src/main/kotlin/com/example/todowidget/ui/TaskMutationRunner.kt app/src/test/kotlin/com/example/todowidget/ui/TaskMutationRunnerTest.kt app/src/main/kotlin/com/example/todowidget/ui/TaskViewModel.kt
git commit -m "fix: separate task writes from widget refresh"
```

### Task 3: Replace focus-loss saving with explicit and back-triggered saving

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `app/build.gradle.kts`
- Create: `app/src/androidTest/kotlin/com/example/todowidget/ui/EditingCardTest.kt`
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt:75-84,172-191,332-393`

- [ ] **Step 1: Add Compose UI test infrastructure**

Add to `[versions]` in `gradle/libs.versions.toml`:

```toml
androidxTestExtJunit = "1.2.1"
androidxTestRunner = "1.6.2"
```

Add to `[libraries]`:

```toml
androidx-test-ext-junit = { group = "androidx.test.ext", name = "junit", version.ref = "androidxTestExtJunit" }
androidx-test-runner = { group = "androidx.test", name = "runner", version.ref = "androidxTestRunner" }
compose-ui-test-junit4 = { group = "androidx.compose.ui", name = "ui-test-junit4" }
compose-ui-test-manifest = { group = "androidx.compose.ui", name = "ui-test-manifest" }
```

Add to `defaultConfig` in `app/build.gradle.kts`:

```kotlin
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
```

Add to `dependencies`:

```kotlin
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
```

- [ ] **Step 2: Write failing EditingCard instrumentation tests**

```kotlin
package com.example.todowidget.ui

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditingCardTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun saveButton_submitsMultilineTextOnce() {
        var saved: String? = null
        var saveCount = 0
        composeRule.setContent {
            MaterialTheme {
                EditingCard(
                    initialText = "第一行\n第二行",
                    onSave = { title -> saved = title; saveCount++ },
                    onCancel = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription("保存任务")
            .assertExists()
            .performClick()
        composeRule.onNodeWithContentDescription("保存任务").performClick()

        composeRule.runOnIdle {
            assertEquals("第一行\n第二行", saved)
            assertEquals(1, saveCount)
        }
    }

    @Test
    fun saveButton_blankTextCancels() {
        var cancelCount = 0
        composeRule.setContent {
            MaterialTheme {
                EditingCard(
                    initialText = "   ",
                    onSave = { error("blank text must not save") },
                    onCancel = { cancelCount++ }
                )
            }
        }

        composeRule.onNodeWithContentDescription("保存任务").performClick()

        composeRule.runOnIdle { assertEquals(1, cancelCount) }
    }

    @Test
    fun backDispatch_submitsOnlyOnce() {
        var saveCount = 0
        composeRule.setContent {
            MaterialTheme {
                EditingCard(
                    initialText = "返回保存",
                    onSave = { saveCount++ },
                    onCancel = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.onNodeWithContentDescription("保存任务").performClick()

        composeRule.runOnIdle { assertEquals(1, saveCount) }
    }
}
```

- [ ] **Step 3: Run the instrumentation test and verify RED**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat connectedDebugAndroidTest --no-daemon
```

Expected: `EditingCardTest` fails to compile because `EditingCard` is private.

- [ ] **Step 4: Remove the superseded outside-tap saver**

In `TaskListScreen.kt`:

- Remove imports `PointerEventPass`, `changedToDown`, `pointerInput`, and `onFocusChanged`.
- Remove `val focusManager = LocalFocusManager.current` from `PendingScreen`.
- Remove the complete `.pointerInput(Unit) { ... }` modifier block at current lines 180–191.
- Keep `.windowInsetsPadding(WindowInsets.ime)` as the final `Column` modifier.

Add imports:

```kotlin
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
```


- [ ] **Step 5: Replace EditingCard with the guarded explicit-save implementation**

```kotlin
@Composable
internal fun EditingCard(
    initialText: String,
    onSave: (String) -> Unit,
    onCancel: () -> Unit
) {
    var value by remember(initialText) { mutableStateOf(initialEditorValue(initialText)) }
    val finishGate = remember(initialText) { EditFinishGate() }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    var hasSeenIme by remember { mutableStateOf(false) }

    val finishEditing: () -> Unit = {
        when (val action = finishGate.resolve(value.text)) {
            null -> Unit
            EditFinishAction.Cancel -> {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
                onCancel()
            }
            is EditFinishAction.Save -> {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
                onSave(action.title)
            }
        }
    }

    BackHandler(onBack = finishEditing)

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    LaunchedEffect(imeVisible) {
        if (imeVisible) {
            hasSeenIme = true
        } else if (hasSeenIme) {
            finishEditing()
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = value,
                onValueChange = { value = it },
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 8.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                decorationBox = { innerTextField ->
                    if (value.text.isEmpty()) {
                        Text(
                            text = "输入任务内容…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    innerTextField()
                }
            )
            IconButton(
                onClick = finishEditing,
                modifier = Modifier.padding(end = 4.dp)
            ) {
                Icon(Icons.Filled.Check, contentDescription = "保存任务")
            }
        }
    }
}
```

- [ ] **Step 6: Run EditingCard instrumentation tests and verify GREEN**

Run the command from Step 3.

Expected: all three `EditingCardTest` cases pass on `PLG110`; Gradle exits 0.

- [ ] **Step 7: Run JVM regression tests**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat testDebugUnitTest --no-daemon
```

Expected: all JVM tests pass.

- [ ] **Step 8: Commit explicit editor saving**

```powershell
git add -- gradle/libs.versions.toml app/build.gradle.kts app/src/androidTest/kotlin/com/example/todowidget/ui/EditingCardTest.kt app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt
git commit -m "fix: save inline edits explicitly and on back"
```

### Task 4: Make swipe visuals a shared rounded reveal layer

**Files:**
- Create: `app/src/test/kotlin/com/example/todowidget/ui/SwipeRevealTest.kt`
- Create: `app/src/main/kotlin/com/example/todowidget/ui/SwipeReveal.kt`
- Modify: `app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt:443-523`

- [ ] **Step 1: Write the failing swipe-reveal tests**

```kotlin
package com.example.todowidget.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SwipeRevealTest {

    @Test
    fun calculate_negativeOffsetRevealsDelete() {
        assertEquals(
            SwipeRevealVisual(SwipeRevealDirection.Delete, 0.5f),
            calculateSwipeReveal(offset = -20f, threshold = 40f)
        )
    }

    @Test
    fun calculate_positiveOffsetRevealsComplete() {
        assertEquals(
            SwipeRevealVisual(SwipeRevealDirection.Complete, 0.25f),
            calculateSwipeReveal(offset = 10f, threshold = 40f)
        )
    }

    @Test
    fun calculate_clampsIntensity() {
        assertEquals(
            SwipeRevealVisual(SwipeRevealDirection.Complete, 1f),
            calculateSwipeReveal(offset = 80f, threshold = 40f)
        )
    }

    @Test
    fun calculate_zeroThresholdIsResting() {
        assertEquals(
            SwipeRevealVisual(SwipeRevealDirection.Resting, 0f),
            calculateSwipeReveal(offset = 10f, threshold = 0f)
        )
    }
}
```

- [ ] **Step 2: Run the focused test and verify RED**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat testDebugUnitTest --tests com.example.todowidget.ui.SwipeRevealTest --no-daemon
```

Expected: compilation fails because the swipe reveal types and function do not exist.

- [ ] **Step 3: Implement swipe reveal calculation**

```kotlin
package com.example.todowidget.ui

import kotlin.math.abs

internal enum class SwipeRevealDirection { Delete, Resting, Complete }

internal data class SwipeRevealVisual(
    val direction: SwipeRevealDirection,
    val intensity: Float
)

internal fun calculateSwipeReveal(offset: Float, threshold: Float): SwipeRevealVisual {
    if (threshold <= 0f || offset == 0f) {
        return SwipeRevealVisual(SwipeRevealDirection.Resting, 0f)
    }
    val progress = (offset / threshold).coerceIn(-1f, 1f)
    val direction = if (progress < 0f) {
        SwipeRevealDirection.Delete
    } else {
        SwipeRevealDirection.Complete
    }
    return SwipeRevealVisual(direction, abs(progress))
}
```

- [ ] **Step 4: Run the focused test and verify GREEN**

Run the command from Step 2.

Expected: all four `SwipeRevealTest` cases pass.

- [ ] **Step 5: Render both swipe layers inside one clipped geometry**

Add imports to `TaskListScreen.kt`:

```kotlin
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
```

Replace the current `progress` calculation and the outer swipe `Box` body with:

```kotlin
    val rawOffset = if (state.offset.isNaN()) 0f else state.offset
    val reveal = calculateSwipeReveal(rawOffset, swipeThreshold)
    val rowShape = RoundedCornerShape(12.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .animateItem()
            .clip(rowShape)
            .onSizeChanged { itemWidth = it.width.toFloat() }
    ) {
        if (reveal.direction == SwipeRevealDirection.Delete) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color(0xFFD32F2F).copy(alpha = reveal.intensity)),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = reveal.intensity),
                    modifier = Modifier.padding(end = 16.dp)
                )
            }
        }

        if (reveal.direction == SwipeRevealDirection.Complete) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color(0xFF388E3C).copy(alpha = reveal.intensity)),
                contentAlignment = Alignment.CenterStart
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = reveal.intensity),
                    modifier = Modifier.padding(start = 16.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(rawOffset.roundToInt(), 0) }
                .clip(rowShape)
                .background(MaterialTheme.colorScheme.surface)
                .then(
                    if (swipeEnabled) Modifier.anchoredDraggable(state, Orientation.Horizontal)
                    else Modifier
                )
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = task.title,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp, horizontal = 8.dp)
                    .combinedClickable(
                        onClick = {
                            when {
                                hasOverflow && !expanded -> expanded = true
                                else -> onEdit()
                            }
                        },
                        onLongClick = {
                            clipboard.setText(AnnotatedString(task.title))
                            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                        }
                    ),
                maxLines = if (expanded) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result -> hasOverflow = result.hasVisualOverflow },
                textDecoration = if (task.isDone) TextDecoration.LineThrough else null,
                color = if (task.isDone) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
```

This keeps the existing anchors and action callbacks unchanged. `matchParentSize()` ensures the action layer follows the measured foreground height without influencing measurement; the outer and foreground clips use the same `rowShape`.

- [ ] **Step 6: Run all JVM and instrumentation tests**

Run:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat testDebugUnitTest connectedDebugAndroidTest --no-daemon
```

Expected: all JVM tests and all three `EditingCardTest` cases pass.

- [ ] **Step 7: Commit aligned swipe visuals**

```powershell
git add -- app/src/main/kotlin/com/example/todowidget/ui/SwipeReveal.kt app/src/test/kotlin/com/example/todowidget/ui/SwipeRevealTest.kt app/src/main/kotlin/com/example/todowidget/ui/TaskListScreen.kt
git commit -m "fix: align swipe action reveal layers"
```

### Task 5: Build and verify on the connected phone

**Files:**
- Verify: all files listed in this plan
- Device: `PLG110`, package `com.example.todowidget`

- [ ] **Step 1: Run the complete automated verification**

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat testDebugUnitTest connectedDebugAndroidTest assembleDebug --no-daemon
```

Expected: `BUILD SUCCESSFUL`; zero failing unit or instrumentation tests; `app/build/outputs/apk/debug/app-debug.apk` exists.

- [ ] **Step 2: Confirm the target device and preserve its task database checksum**

```powershell
$adb='C:\Users\Jiie\AppData\Local\Android\Sdk\platform-tools\adb.exe'
& $adb devices -l
& $adb shell run-as com.example.todowidget sha256sum databases/todo.db databases/todo.db-wal
```

Expected: device `3B161X006S600000` is `device`; the command prints checksums without copying personal task data into the repository.

- [ ] **Step 3: Install the verified APK without clearing app data**

```powershell
$adb='C:\Users\Jiie\AppData\Local\Android\Sdk\platform-tools\adb.exe'
& $adb install -r app\build\outputs\apk\debug\app-debug.apk
& $adb shell am force-stop com.example.todowidget
& $adb shell am start -n com.example.todowidget/.MainActivity
```

Expected: install reports `Success`; the app opens with the existing task list intact.

- [ ] **Step 4: Verify editing behavior on PLG110**

Perform these exact scenarios:

1. Tap FAB, enter `第一行`, press Enter, enter `第二行`, tap `✓`; verify one two-line task is created and the keyboard closes.
2. Tap that task; verify the cursor starts after `第二行`. Tap between two characters, type `X`, and verify insertion occurs at the tapped position.
3. Add text and use the system back gesture once; verify the edit saves and the keyboard closes in that single gesture.
4. Start another edit and tap blank page space; verify the editor remains open and no save occurs.
5. Clear a pre-existing task and tap `✓`; verify the original text remains.

Expected: all five scenarios match the approved specification.

- [ ] **Step 5: Verify swipe visuals and behavior on PLG110**

Perform these exact scenarios:

1. Slowly drag a pending task left without crossing the threshold; verify a clipped red layer and fixed right-side delete icon appear, then the row rebounds.
2. Slowly drag a pending task right without crossing the threshold; verify the symmetric green layer and fixed left-side check icon.
3. Complete a right swipe; verify the task moves to Completed.
4. Complete a left swipe; verify the task disappears and the grouped Undo snackbar still works.

Expected: no square color leaks, gaps, or mismatched heights; action semantics are unchanged.

- [ ] **Step 6: Check runtime errors without exposing task text**

```powershell
$adb='C:\Users\Jiie\AppData\Local\Android\Sdk\platform-tools\adb.exe'
& $adb logcat -d -s AndroidRuntime:E TaskViewModel:E
```

Expected: no `FATAL EXCEPTION`; any mutation error log contains an operation and optional task ID, never the task title.

- [ ] **Step 7: Re-run the final verification and inspect scope**

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat testDebugUnitTest connectedDebugAndroidTest assembleDebug --no-daemon
git diff --check
git status --short
git log -5 --oneline
```

Expected: the full Gradle command exits 0; `git diff --check` is clean; unrelated pre-existing screenshots and UI assets remain uncommitted and untouched.
