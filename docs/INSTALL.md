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

## 本机环境注意（中文用户名的坑）
本机 Windows 用户目录含中文（`C:\Users\王圣杰`），会导致 Gradle 测试进程启动失败
（`ClassNotFoundException: GradleWorkerMain`）。已通过以下设置解决，新环境重装时需要重做：

- 用户环境变量 `GRADLE_USER_HOME=C:\GradleHome`（避开中文路径）
- `C:\GradleHome\gradle.properties` 里设 `org.gradle.java.home` 指向 Android Studio 自带 JDK
- 命令行跑 gradlew 前先设：
  ```powershell
  $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
  $env:GRADLE_USER_HOME = 'C:\GradleHome'
  ```

## 常见问题
- 装不上 / 提示签名冲突：先卸载手机上的旧版再装
- 小组件不刷新：移除后重新添加一次小组件
- 一加/OPPO（ColorOS）建议：「设置 → 电池」里把本 App 设为「不受限制」，
  避免系统冻结后台影响小组件刷新
- 构建报版本无法解析：把 `gradle/libs.versions.toml` 里对应库升到最新稳定版
