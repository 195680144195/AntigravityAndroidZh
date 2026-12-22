# AntigravityAndroidZh — 安卓反重力 LSPosed 汉化模块

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](https://www.gnu.org/licenses/gpl-3.0)
[![libxposed API](https://img.shields.io/badge/libxposed-API%20102-brightgreen)](https://github.com/libxposed/api)

专为 **安卓版 Google Antigravity（安卓反重力）** (`com.google.android.apps.antigravity`) 打造的 **LSPosed 简体中文汉化模块**，主打**高兼容性、零闪退与防 App 更新失效**。

每次发布均同时提供两个版本：
- **普通版（`AntigravityAndroidZh-v*.apk`，推荐）**：基于最新 **libxposed Modern API 101 / 102**，无任何旧接口废弃警告，支持 `RemotePreferences` 实时配置同步、API 102 无重启热重载（`autoHotReload`）与自动静态作用域。
- **Legacy 兼容版（`AntigravityAndroidZh-v*-legacy.apk`）**：基于传统 **Xposed API 82 / 93** + `XSharedPreferences`，适用于旧版 LSPosed、EdXposed 或 LSPatch 环境。

## 核心特性与防失效设计

1. **零混淆类 Hook，零硬编码资源 ID**
   - 仅 Hook Android 系统框架层稳定公开 API（`Resources.getText` / `getString` / `getQuantityText` / `getQuantityString`、`TypedArray.getText` / `getString`）。
   - 不依赖任何目标 App 的混淆类名、方法签名或整数资源 ID（`0x7fxxxxxx`），全面兼容 Jetpack Compose `stringResource()` / `pluralStringResource()`、传统 View XML 以及 ICU MessageFormat 复数模板。
2. **不依赖 LSPosed「资源钩子」**
   - 内置词库在编译期直接生成为字节码，无外部资产读取权限与 `InMemoryDexClassLoader` 兼容问题，兼容 **Android 8–17**。
3. **跨包隔离 & 资源类型安全校验**
   - 按 `AssetManager` 实例独立缓存，同时校验资源包名与资源类型（仅处理目标包的 `string` 与 `plurals`），防止 GMS / WebView / OneGoogle 跨包缓存污染，以及防止 `TypedArray.getString()` 读取 `drawable`/`layout`/`font` 路径时发生误替换。
4. **四层弹性匹配机制**
   - **第 1 层**：用户在模块设置中配置的自定义热补丁词典（按资源名匹配）
   - **第 2 层**：内置词库按未混淆资源名匹配（`Resources.getResourceEntryName`，进程内 `O(1)` 缓存）
   - **第 3 层**：用户自定义热补丁词典（按英文原文精确匹配）
   - **第 4 层**：内置词库按英文原文精确回退匹配（即使未来版本重命名或混淆资源名仍可生效，同时避开 AndroidX/ExoPlayer/GMS 等三方库前缀以防误伤）
5. **运行时占位符安全守卫（`FormatGuard`）**
   - 每次返回译文前自动校验 `printf` 占位符（`%1$s` / `%d` / `%%`、索引合法性、标志位兼容、不误判 `"100% done"` 等普通百分数）、ICU MessageFormat 复数块与引号平衡、以及 HTML `<a href=...>` 链接一致性。
   - 若未来 App 更新改动了参数个数或类型，自动回退原文，**绝不导致目标 App 闪退**。
6. **自动尊重官方中文 & 免编译热补丁**
   - 默认优先保留官方译文：若 Google 后续在 `split_config.zh.apk` 中补全了中文，模块自动让位。
   - 模块自带设置界面：支持开关切换、**记录未汉化词条（调试日志）**、**JSON 自定义热补丁覆盖**，普通版（API 102）还支持实时配置生效与模块热重载。

## 词库覆盖范围与已知边界

- 适配基线版本：`2026.12.18.1048586977`
- 内置汉化：**1,490** 条字符串 + **16** 条复数资源（覆盖应用 `resources.arsc` 中全部未汉化的 UI 文案；官方 `split_config.zh.apk` 已包含的 362 条系统/AndroidX 词条自动保留）。
- **已知边界（为保证长期更新稳定性而刻意不侵入）**：
  - 极少数由内嵌 QuickJS 引擎（`assets/jetski_core_bundle.qbc`）动态下发的审批/设备报错文案不经过 Android `Resources` 接口，默认保持英文以避免 Hook 混淆类导致更新失效。
  - 桌面快捷方式与未初始化前的快捷设置磁贴标签由系统桌面 / SystemUI 在目标进程外直接读取 Manifest 静态资源，不在单应用作用域内。

## 安装与使用

1. 前往 GitHub **Releases** 下载对应版本的安装包（二选一，包名相同可直接覆盖升级）：
   - 现代 LSPosed（支持 API 101/102）：下载 `AntigravityAndroidZh-v*.apk`（**推荐**）
   - 旧版 LSPosed / LSPatch / EdXposed：下载 `AntigravityAndroidZh-v*-legacy.apk`
2. 打开 **LSPosed 管理器** → **模块** → 启用 **安卓反重力汉化** → 确认作用域已勾选 **Google Antigravity** (`com.google.android.apps.antigravity`)。
3. 强行停止并重新打开安卓版 Antigravity 即可生效。

## 后续版本维护

当安卓版 Google Antigravity 发布新版本时：

```bash
# 提取新版 APKS/APK 中新增的未汉化词条
python3 scripts/extract_from_apks.py /path/to/Antigravity_new.apks

# 补充到 dict/zh_cn_dict.json 后校验占位符与格式
python3 scripts/validate_dict.py dict/zh_cn_dict.json
```

推送至 GitHub 后，Actions 会自动完成词典校验、双架构单元测试、Modern（API 102）与 Legacy 双版本 APK 编译签名及 Release 发布。

## 开源协议与署名要求

本项目基于 **[GNU General Public License v3.0 (GPL-3.0)](LICENSE)** 协议开源，具体要求详见 [LICENSE](LICENSE) 与 [NOTICE](NOTICE)：

- **必须开源（强 Copyleft）**：任何基于本项目的修改、二次开发、编译分发或衍生作品，**必须同样采用 GPL-3.0（或更新版本）协议公开完整源代码**，禁止闭源分发或集成至闭源软件。
- **必须署名原作者**：任何引用、Fork、重新打包或二次创作，均**必须保留原有版权与协议声明，并在显眼位置署名原作者 `msls1441`**（[https://github.com/195680144195](https://github.com/195680144195)）及原仓库地址。
- **修改须注明**：分发修改版本时，必须在显眼位置说明进行了哪些修改及修改日期。

Copyright (C) 2026 **msls1441** ([https://github.com/195680144195](https://github.com/195680144195))
