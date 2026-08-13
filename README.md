# to_do_list_app

一个给自己用的待办清单 App,带可交互桌面小组件。原为 Kotlin + Jetpack Compose 实现,现重构为 **Flutter**。

## 功能

- 添加待办(输入框多行自动换行、内置发送按钮,新增后自动滚回顶部)
- 点文字展开/收起长文本,长按复制整条文字
- 删除带淡出动画;删除 = 移入删除页(软删除),Snackbar 可撤销
- 三个页面:待办 / 已完成 / 删除页(恢复、单条永久删除、全部清空[二次确认],入口是输入框右侧垃圾桶)
- 桌面小组件:显示待办,点 ☐ 在桌面直接切换完成状态,点击任意位置进 App
- 小组件与 App 数据双向实时同步(进程内回调,规避 Android 14+ 广播限制)
- 小组件支持拖角调整大小,行数按高度自适应(1-10 行)
- 本地 SQLite 持久化(`todo.db`,与小组件共享同一数据库,软删除字段 v2 迁移)
- Material 3 主题,明暗跟随系统

## 目录结构

```
lib/
├── main.dart                     入口:初始化数据库,挂载主题
├── data/
│   ├── task.dart                 Task 模型(与 SQLite tasks 表同构)
│   └── task_repository.dart      Repository:增删改查 + 排序流(未完成在前、新的在前)
├── services/
│   └── native_bridge.dart        Dart ↔ 原生小组件 MethodChannel 桥接(替代 home_widget 插件)
└── ui/
    ├── theme.dart                Material 3 主题(明暗跟随系统)
    ├── task_list_screen.dart     待办/已完成两页、任务行、批处理撤销删除
    └── animated_task_list.dart   删除淡出 + 补位动画的差分列表
android/app/src/main/kotlin/com/example/todowidget/
├── MainActivity.kt               Flutter 入口 + 小组件双向通道(updateWidget / onDataChanged)
└── widget/TodoWidgetProvider.kt  桌面小组件:渲染 RemoteViews、桌面勾选切换
docker/
├── Dockerfile                    一键构建 APK 的容器镜像(Flutter + JDK17 + Android SDK)
└── build.sh                      容器内构建脚本
```

## 构建 APK

宿主机无需安装 Flutter/Android 工具链,用 Docker:

```bash
# 首次:下载 NDK/CMake 大文件(可断点续传,仅需一次)
curl -fSL -C - -o docker/ndk.zip https://dl.google.com/android/repository/android-ndk-r28c-linux.zip
curl -fSL -C - -o docker/cmake.zip https://dl.google.com/android/repository/cmake-3.22.1-linux.zip

docker build -t todo-flutter -f docker/Dockerfile docker/
docker volume create todo-pub-cache
docker volume create todo-gradle-cache
docker volume create todo-android-home
docker run --rm \
  -v todo-pub-cache:/root/.pub-cache \
  -v todo-gradle-cache:/root/.gradle \
  -v todo-android-home:/root/.android \
  -v %cd%:/app todo-flutter bash /app/docker/build.sh
# APK 输出: build_output/todo-widget-release.apk
# (缓存与签名密钥用命名卷持久化:二次构建秒级完成,且手机可覆盖安装)
```

手动构建(装了 Flutter 的环境):

```bash
flutter pub get
flutter test
flutter build apk --release
```

## 安装到手机

- 开发者选项开启 USB 调试,`flutter install` 或直接安装 release APK
- 添加桌面小组件:长按桌面空白处 → 小组件 → 待办
- 一加/OPPO(ColorOS)建议:设置 → 电池 → 将本 App 设为「不受限制」,避免系统冻结后台影响小组件刷新
- 装不上/提示签名冲突:先卸载手机上的旧版再装
