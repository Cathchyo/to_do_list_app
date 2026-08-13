# 安装到自己手机

## 构建 APK(推荐,宿主机无需装任何工具链)

用 Docker 一键构建(Windows 在项目根目录执行):

```powershell
docker build -t todo-flutter -f docker/Dockerfile docker/
docker run --rm -v ${PWD}:/app todo-flutter bash /app/docker/build.sh
```

APK 输出在 `build_output/todo-widget-release.apk`。

> 若宿主机已装 Flutter 环境,直接 `flutter build apk --release` 亦可。

## 安装

把 APK 传到手机(微信/数据线/网盘),点开安装(需允许「未知来源」安装)。
开发期可用 USB 调试 + `flutter install`。

## 添加桌面小组件

长按桌面空白处 → 选「小组件 / Widgets」→ 找到「待办」→ 拖到桌面,可拖角调整大小。
小组件上点 ☐ 直接切换完成状态;点击标题/文字进入 App。

## 常见问题

- 装不上 / 提示签名冲突:先卸载手机上的旧版再装
- 小组件不刷新:移除后重新添加一次小组件
- 一加/OPPO(ColorOS)建议:「设置 → 电池」里把本 App 设为「不受限制」,
  避免系统冻结后台影响小组件刷新
