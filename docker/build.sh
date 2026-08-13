#!/usr/bin/env bash
# 在容器内构建 release APK,输出到 /app/build_output/todo-widget-release.apk
# 用法:
#   docker volume create todo-pub-cache
#   docker volume create todo-gradle-cache
#   docker volume create todo-android-home
#   docker run --rm \
#     -v todo-pub-cache:/root/.pub-cache \
#     -v todo-gradle-cache:/root/.gradle \
#     -v todo-android-home:/root/.android \
#     -v $PWD:/app todo-flutter bash /app/docker/build.sh
# 注:pub/gradle 缓存 + 签名密钥目录用命名卷持久化,
#     否则每次容器退出后缓存丢失、且 release 包会换签名导致手机无法覆盖安装
set -euo pipefail
cd /app

echo "== pub get =="
flutter pub get

echo "== flutter analyze =="
flutter analyze --no-fatal-infos

echo "== flutter test =="
flutter test

echo "== build apk =="
flutter build apk --release

mkdir -p build_output
cp -f build/app/outputs/flutter-apk/app-release.apk build_output/todo-widget-release.apk
echo "== APK 输出: /app/build_output/todo-widget-release.apk =="
ls -lh build_output/todo-widget-release.apk
