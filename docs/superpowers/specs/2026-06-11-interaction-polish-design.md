# 交互优化设计(小组件 + App 主界面)

日期:2026-06-11
范围:只优化现有交互,不新增功能。

## 背景

试用后发现的问题(用户反馈 4 项 + 对比成熟待办 app 补充的若干项):

1. 小组件字体和 checkbox 太小,勾选困难
2. 小组件只有顶部标题能进 app
3. 长文本全文显示,占满空间
4. 新任务排在底部,找不到

## 设计

### 小组件(`TodoWidget.kt` + 新增 drawable)

- **背景**:白色圆角卡片。minSdk 26 而 `GlanceModifier.cornerRadius` 仅支持 Android 12+,因此用圆角矩形 drawable(`res/drawable/widget_bg.xml`,圆角 16dp)通过 `ImageProvider` 设为背景。
- **标题**:`待办 · N`(N = 未完成数),16sp 加粗,点击进 app。
- **每行拆成两个点击区域**:
  - 左侧 checkbox:仍用 "☐" 字形但加大到 18sp,四周加 padding 把可点区域撑大(行高约 40dp),点击触发 `ToggleTaskAction`。
  - 标题文本:16sp,`maxLines = 1` 超出省略,占满剩余宽度,点击进 app。
- **整个小组件其余空白区域**(根 Column)点击进 app。
- **溢出提示**:未完成任务超过 6 条时,末尾显示一行灰色 `还有 N 项…`,点击进 app。
- 空状态保持 `暂无待办 🎉`。
- 已知限制(接受):小组件上勾选后任务立即消失,Glance 无法做停留动画;误触需进 app 取消。

### 排序(`TaskDao.kt`)

两个查询统一改为 `ORDER BY isDone ASC, createdAt DESC`:未完成的最新在前,已完成沉底。小组件取数走同一查询,自动生效。

### App 主界面(`TaskListScreen.kt`、`TaskViewModel.kt`、`TaskRepository.kt`)

- **标题**:页面顶部大标题 `待办 · N`(N = 未完成数;不用 Material3 实验性 TopAppBar,普通 Text 即可)。
- **键盘回车添加**:输入框 `imeAction = Done`,回车即添加并清空输入,不收起键盘,支持连续录入。+ 按钮保留。
- **整行点击切换完成**:行加 `clickable { toggle }`,checkbox 保持原有行为,触控目标变成整行。
- **长文本**:任务标题 `maxLines = 2`,超出省略;已完成任务在划线基础上再置灰。
- **删除可撤销**:点删除后任务移除,底部 Snackbar 显示 `已删除,撤销`;点撤销原样恢复(保留原 id 和 createdAt,位置不变)。Repository 新增 `restore(task)`(`dao.insert` 带原 id);ViewModel 删除前先 `getById` 暂存。
- **空状态**:列表为空时居中显示 `暂无待办 🎉`。

## 不做的事

- 自动总结长文本关键信息 → 记为以后版本(需要接模型,属于新功能)。
- 小组件深色模式适配、滑动删除、任务详情页:本轮不做。

## 测试

- `TaskRepositoryTest` 补充:排序(未完成最新在前、已完成沉底)、`restore` 恢复原 id/createdAt。
- UI 与小组件行为装机手动验证。
