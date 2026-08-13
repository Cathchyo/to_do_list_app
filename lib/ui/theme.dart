import 'package:flutter/material.dart';

/// Material 3 主题,明暗跟随系统(镜像原 Compose 版的 light/darkColorScheme)。
/// seed 取 Material 3 默认基调色 #6750A4,与原版观感一致。
ThemeData todoTheme(Brightness brightness) => ThemeData(
      colorScheme: ColorScheme.fromSeed(
        seedColor: const Color(0xFF6750A4),
        brightness: brightness,
      ),
    );
