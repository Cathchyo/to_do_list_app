# Flutter Android 构建镜像
# 用途:在容器内编译本项目的 release APK(宿主机无需安装任何工具链)
# 用法:docker build -t todo-flutter -f docker/Dockerfile docker/
#       docker run --rm -v %cd%:/app todo-flutter bash /app/docker/build.sh

FROM ubuntu:24.04

ENV DEBIAN_FRONTEND=noninteractive

# 换国内 apt 源(清华镜像,http 避免容器内证书链问题)并安装 JDK 17 与基础工具
RUN sed -i \
      's@URIs: http://archive.ubuntu.com/ubuntu/@URIs: http://mirrors.tuna.tsinghua.edu.cn/ubuntu/@; \
       s@URIs: http://security.ubuntu.com/ubuntu/@URIs: http://mirrors.tuna.tsinghua.edu.cn/ubuntu/@' \
      /etc/apt/sources.list.d/ubuntu.sources \
    && apt-get update \
    && apt-get install -y --no-install-recommends \
        ca-certificates curl unzip zip xz-utils git openjdk-17-jdk-headless \
    && rm -rf /var/lib/apt/lists/*

# ---- Android SDK ----
ENV ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk
RUN mkdir -p ${ANDROID_HOME}/cmdline-tools \
    && curl -fsSL -o /tmp/cmdline-tools.zip \
       https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip \
    && unzip -q /tmp/cmdline-tools.zip -d ${ANDROID_HOME}/cmdline-tools \
    && mv ${ANDROID_HOME}/cmdline-tools/cmdline-tools ${ANDROID_HOME}/cmdline-tools/latest \
    && yes | ${ANDROID_HOME}/cmdline-tools/latest/bin/sdkmanager --licenses > /dev/null \
    && ${ANDROID_HOME}/cmdline-tools/latest/bin/sdkmanager \
       "platform-tools" "platforms;android-34" "build-tools;34.0.0" > /dev/null \
    && rm /tmp/cmdline-tools.zip

# ---- NDK + CMake ----
# 体积大、在线下载易断,故在宿主机 curl 断点续传下载后 COPY 进来离线安装:
#   curl -fSL -C - -o docker/ndk.zip https://dl.google.com/android/repository/android-ndk-r28c-linux.zip
#   curl -fSL -C - -o docker/cmake.zip https://dl.google.com/android/repository/cmake-3.22.1-linux.zip
# NDK 28.2.13676358(r28c)为 Flutter 3.44 默认 ndkVersion;CMake 3.22.1 为 flutter gradle 插件所需
COPY ndk.zip /tmp/ndk.zip
COPY cmake.zip /tmp/cmake.zip
RUN mkdir -p ${ANDROID_HOME}/ndk ${ANDROID_HOME}/cmake \
    && unzip -q /tmp/ndk.zip -d /tmp/ndk-extract \
    && mv /tmp/ndk-extract/android-ndk-r28c ${ANDROID_HOME}/ndk/28.2.13676358 \
    && unzip -q /tmp/cmake.zip -d ${ANDROID_HOME}/cmake/3.22.1 \
    && rm -rf /tmp/ndk.zip /tmp/cmake.zip /tmp/ndk-extract

# ---- Flutter SDK(版本与 releases_linux.json 中的 stable 对齐)----
# 注意:实测官方 storage.googleapis.com 在国内可达且速度优于 flutter-io.cn 镜像
ENV PATH=/opt/flutter/bin:${PATH}
RUN curl -fsSL -o /tmp/flutter.tar.xz \
      https://storage.googleapis.com/flutter_infra_release/releases/stable/linux/flutter_linux_3.44.9-stable.tar.xz \
    && tar xf /tmp/flutter.tar.xz -C /opt \
    && rm /tmp/flutter.tar.xz \
    && git config --global --add safe.directory /opt/flutter \
    && flutter config --no-analytics \
    && flutter --version

WORKDIR /app
