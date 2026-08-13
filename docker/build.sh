#!/usr/bin/env bash
# 在容器内构建 release APK,输出到 /app/build_output/todo-widget-release.apk
# 用法:
#   docker volume create todo-pub-cache && docker volume create todo-gradle-cache
#   docker run --rm \
#     -v todo-pub-cache:/root/.pub-cache -v todo-gradle-cache:/root/.gradle \
#     -v $PWD:/app todo-flutter bash /app/docker/build.sh
# 注:pub/gradle 缓存用命名卷持久化,否则每次容器退出缓存即丢失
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
