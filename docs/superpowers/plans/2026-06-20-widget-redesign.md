# 桌面小组件美化（Material You）Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把桌面小组件重做为 Material You 动态取色外观：标题 + 数字徽章、扁平任务行 + 圆形勾选框、自动深浅色。

**Architecture:** 用 `GlanceTheme` 包裹小组件内容，所有颜色取 `GlanceTheme.colors.*`（Android 12+ 动态取色并随系统深浅切换，低版本回退 Material3 默认）。新增一个空心圆矢量图标作勾选框，靠 `ColorFilter.tint` 上色。只改外观，不改交互逻辑。

**Tech Stack:** Kotlin, Jetpack Glance（`glance-appwidget` + `glance-material3`），Android Vector Drawable。

对应设计文档：`docs/superpowers/specs/2026-06-20-widget-redesign-design.md`

## Global Constraints

- 构建环境：所有 gradle 命令带 `GRADLE_USER_HOME=/c/GradleHome` 且 `JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"`（JDK 17）。
- 不新增第三方依赖（已含 `androidx.glance.appwidget` 与 `androidx.glance.material3`）。
- 不改完成/删除交互语义；不改数据层、`ToggleTaskAction` 行为、App 内界面。
- `minSdk = 26`；低于 API 31 无动态色（回退 M3 默认）、`cornerRadius` 忽略为直角，均可接受。
- 在分支 `feat/task-editor-overlay` 上提交，不 push。
- 编译命令：`GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:assembleDebug`
- 装机命令：`GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:installDebug`
- 小组件改动后需在桌面**移除再重新添加**小组件（或等系统刷新）才能看到新外观。

## 文件结构

- **新增** `app/src/main/res/drawable/ic_check_circle_outline.xml` — 空心圆矢量（勾选框图标），颜色不写死、靠 tint 上色。
- **改写** `app/src/main/kotlin/com/example/todowidget/widget/TodoWidget.kt` — `provideContent` 内整体重写为 `GlanceTheme` + 新布局。
- 不动：`ToggleTaskAction.kt`、`TodoWidgetReceiver.kt`、`res/xml/todo_widget_info.xml`、`res/drawable/widget_preview.xml`。`widget_bg.xml` 不再被引用，保留即可（无害）。

---

### Task 1: 新增空心圆勾选框矢量图标

**Files:**
- Create: `app/src/main/res/drawable/ic_check_circle_outline.xml`

**Interfaces:**
- Produces: drawable 资源 `R.drawable.ic_check_circle_outline`（24dp 视口的空心圆，`fillColor` 实色，供 `ColorFilter.tint` 重新上色）。

- [ ] **Step 1: 创建矢量图标** — 新建 `app/src/main/res/drawable/ic_check_circle_outline.xml`

```xml
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="#FF000000"
        android:pathData="M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM12,20c-4.42,0 -8,-3.58 -8,-8s3.58,-8 8,-8 8,3.58 8,8 -3.58,8 -8,8z" />
</vector>
```

- [ ] **Step 2: 编译确认资源有效**

Run: `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL（资源被打包，`R.drawable.ic_check_circle_outline` 可引用；外观尚未变）。

- [ ] **Step 3: 提交**

```bash
git add app/src/main/res/drawable/ic_check_circle_outline.xml
git commit -m "feat: add circle-outline checkbox icon for widget"
```

---

### Task 2: 重写 TodoWidget 为 Material You 外观

**Files:**
- Modify: `app/src/main/kotlin/com/example/todowidget/widget/TodoWidget.kt`（整文件替换）

**Interfaces:**
- Consumes: `R.drawable.ic_check_circle_outline`（Task 1）；现有 `ToggleTaskAction`/`taskIdKey`、`MainActivity`、`TodoApp`。

- [ ] **Step 1: 用以下完整内容替换 `TodoWidget.kt`**

```kotlin
package com.example.todowidget.widget

import android.content.Context
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.todowidget.MainActivity
import com.example.todowidget.R
import com.example.todowidget.TodoApp

private const val MAX_ROWS = 6

class TodoWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repository = (context.applicationContext as TodoApp).repository
        val pending = repository.getTasks().filter { !it.isDone }
        val shown = pending.take(MAX_ROWS)
        val remaining = pending.size - shown.size

        provideContent {
            GlanceTheme {
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(GlanceTheme.colors.background)
                        .cornerRadius(16.dp)
                        .clickable(actionStartActivity<MainActivity>())
                        .padding(12.dp)
                ) {
                    // 标题行：「待办」+ 数字徽章
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "待办",
                            style = TextStyle(
                                color = GlanceTheme.colors.onBackground,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = GlanceModifier
                                .defaultWeight()
                                .clickable(actionStartActivity<MainActivity>())
                        )
                        if (pending.isNotEmpty()) {
                            Box(
                                modifier = GlanceModifier
                                    .background(GlanceTheme.colors.primaryContainer)
                                    .cornerRadius(12.dp)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = pending.size.toString(),
                                    style = TextStyle(
                                        color = GlanceTheme.colors.onPrimaryContainer,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                )
                            }
                        }
                    }

                    Spacer(modifier = GlanceModifier.height(8.dp))

                    if (shown.isEmpty()) {
                        Text(
                            text = "暂无待办 🎉",
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 15.sp
                            ),
                            modifier = GlanceModifier.padding(top = 8.dp)
                        )
                    } else {
                        shown.forEachIndexed { index, task ->
                            if (index > 0) Spacer(modifier = GlanceModifier.height(8.dp))
                            Row(
                                modifier = GlanceModifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 空心圆勾选框：点击 = 完成（撑大触控区）
                                Box(
                                    modifier = GlanceModifier
                                        .clickable(
                                            actionRunCallback<ToggleTaskAction>(
                                                actionParametersOf(taskIdKey to task.id)
                                            )
                                        )
                                        .padding(vertical = 6.dp, end = 12.dp)
                                ) {
                                    Image(
                                        provider = ImageProvider(R.drawable.ic_check_circle_outline),
                                        contentDescription = "完成",
                                        colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                                        modifier = GlanceModifier.size(22.dp)
                                    )
                                }
                                Text(
                                    text = task.title,
                                    style = TextStyle(
                                        color = GlanceTheme.colors.onSurface,
                                        fontSize = 15.sp
                                    ),
                                    maxLines = 1,
                                    modifier = GlanceModifier
                                        .defaultWeight()
                                        .clickable(actionStartActivity<MainActivity>())
                                )
                            }
                        }
                        if (remaining > 0) {
                            Spacer(modifier = GlanceModifier.height(6.dp))
                            Text(
                                text = "还有 $remaining 项…",
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = 13.sp
                                ),
                                modifier = GlanceModifier
                                    .clickable(actionStartActivity<MainActivity>())
                            )
                        }
                    }
                }
            }
        }
    }
}
```

- [ ] **Step 2: 编译确认通过**

Run: `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL。
若 `androidx.glance.GlanceTheme` / `androidx.glance.ColorFilter` 导入报找不到（版本差异）：用 IDE 自动导入修正到实际包路径（`GlanceTheme` 与 `ColorFilter` 一定存在于 glance 依赖中，仅包名可能不同）；不要改依赖。

- [ ] **Step 3: 装机并刷新小组件**

Run: `GRADLE_USER_HOME=/c/GradleHome JAVA_HOME="/c/Program Files/Android/Android Studio/jbr" ./gradlew :app:installDebug`
然后在桌面**移除旧小组件、重新添加**（Glance 缓存旧布局，必须重加才能看到新外观）。

- [ ] **Step 4: 真机手测**

- [ ] 浅色系统主题：背景、标题、勾选框、数字徽章颜色协调、对比度清晰。
- [ ] 切到深色系统主题再看：文字自动变浅、背景变深，仍清晰（动态深浅色生效）。
- [ ] 点空心圆勾选框 → 任务完成并从小组件消失。
- [ ] 点标题文字 / 标题行 / 任务标题 / 「还有 N 项」/ 空白区 → 打开 App。
- [ ] 任务数 > 6：显示「还有 N 项…」；任务为空：显示「暂无待办 🎉」且无数字徽章。
- [ ] 拖动调整小组件尺寸：不崩、布局正常。

- [ ] **Step 5: 提交**

```bash
git add app/src/main/kotlin/com/example/todowidget/widget/TodoWidget.kt
git commit -m "feat: redesign widget with Material You dynamic colors"
```

---

## Self-Review（规划者自查）

- **Spec 覆盖：**
  - Material You 动态取色 + 深浅色 → Task 2 `GlanceTheme {}` + `GlanceTheme.colors.*`。
  - 标题 + 数字徽章 → Task 2 标题 Row + primaryContainer 徽章 Box。
  - 扁平行 + 圆形勾选框（替换 ☐）→ Task 1 矢量图标 + Task 2 `Image` + `ColorFilter.tint`。
  - 溢出/空态弱化 → Task 2 onSurfaceVariant 文案。
  - 交互不变（点圈完成、点别处进 App、删除留 App）→ 沿用 `actionRunCallback<ToggleTaskAction>` 与 `actionStartActivity<MainActivity>`，未加删除入口。
  - 不新增依赖、不改逻辑 → 满足 Global Constraints。
- **占位符扫描：** 无 TBD/TODO；矢量 path、完整 Kotlin、命令均给全。仅 GlanceTheme/ColorFilter 导入有「版本差异时按实际包名修正」的小说明（属可接受的小适配）。
- **类型一致性：** `R.drawable.ic_check_circle_outline`（Task 1）→ Task 2 引用一致；沿用现有 `taskIdKey`/`ToggleTaskAction` 签名不变。

## 执行注意

- 分支 `feat/task-editor-overlay`，逐任务提交、不 push。
- Step 4 真机手测由用户执行；执行者只做到编译通过 + 提交。
