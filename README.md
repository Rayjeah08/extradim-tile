# 极暗模式 · ExtraDim Tile

一个十几 KB 的小工具，把 Android 系统自带的**极暗模式**（Extra dim / Reduce bright colors）做成一键开关，并附带快捷设置磁贴。

- 下拉控制中心，点一下磁贴就能开/关，再点一下关闭，不需要每次都进「设置 → 无障碍 → 极暗模式」
- 应用内可以调强度（0–100%）、设置重启后是否保持
- 不需要 root，只需要一次性授予 `WRITE_SECURE_SETTINGS`（adb 或 root 均可）

| 图标 | 主界面 |
| --- | --- |
| ![icon](icon_preview.png) | 见下 |

## 原理

Android 10 起系统提供「降低亮色」能力，由三个 `Settings.Secure` 键控制，系统设置里的「极暗模式」开关改的就是它们：

| 键 | 含义 |
| --- | --- |
| `reduce_bright_colors_activated` | 0/1，是否开启 |
| `reduce_bright_colors_level` | 0–100，强度 |
| `reduce_bright_colors_persist_across_reboots` | 0/1，重启后是否保持 |

本应用直接写这三个键（需要 `WRITE_SECURE_SETTINGS`），磁贴通过 `TileService` 暴露给控制中心。

> 注意：Android 12+ 起，这类 `@hide` 的 Secure 键**不允许普通应用读取**，即使已经拿到 `WRITE_SECURE_SETTINGS` 也一样（会抛 `SecurityException: Settings key: ... is not readable`）。所以本应用在写入真实键的同时，会额外写一份可读的镜像键 `extradim_activated` / `extradim_level`，并配合 `SharedPreferences` 记忆自己的状态。若你在系统设置里手动改过，可用主界面的「从系统同步真实状态（需 Root）」按钮对齐。

## 安装

下载 [Releases](../../releases) 里的 APK，或者自行构建，然后：

```bash
adb install -r ExtraDimTile.apk

# 关键一步：授予修改系统设置的权限（否则点了没反应）
adb shell pm grant com.github.rayjeah.extradim android.permission.WRITE_SECURE_SETTINGS
```

有 root 的话也可以直接：

```bash
adb shell su -c "pm grant com.github.rayjeah.extradim android.permission.WRITE_SECURE_SETTINGS"
```

### 添加磁贴

- 手动：下拉控制中心 → 编辑按钮 → 找到「极暗模式」→ 拖到常用区域
- 命令行：`adb shell cmd statusbar add-tile com.github.rayjeah.extradim/.ExtraDimTileService`

## 使用

| 位置 | 功能 |
| --- | --- |
| 磁贴 | 单击切换开关，图标高亮表示已开启 |
| 主界面开关 | 与磁贴等效 |
| 强度滑块 | 调整 `reduce_bright_colors_level`，默认 50% |
| 重启后保持 | 调整 `reduce_bright_colors_persist_across_reboots` |
| 从系统同步真实状态 | 用 root 读回真实键值，覆盖本地状态 |

## 自行构建

不需要 Gradle，`build.sh` 用 `aapt2 + javac + d8 + zipalign + apksigner` 一步步来。

依赖：

- JDK 17（`javac --release 8`、`keytool`、`java`）
- Android SDK：`platforms/android-33`（`android.jar`）+ 任一 `build-tools`
- [R8](https://dl.google.com/dl/android/maven2/com/android/tools/r8/9.5.21/r8-9.5.21.jar) 的 jar，放到 `tools/r8-9.5.21.jar`

```bash
# 可选：本机路径覆盖，local.env 已在 .gitignore 里
cat > local.env <<'EOF'
SDK=$HOME/android-sdk
EOF

sh build.sh          # 产物 build/ExtraDimTile.apk
```

脚本会识别 `SDK` / `BUILD_TOOLS` / `ANDROID_JAR` / `AAPT2` / `ZIPALIGN` / `APKSIGNER` / `R8JAR` / `KEYSTORE` 环境变量（也可以写进 `local.env`）。首次构建会自动生成 `debug.keystore` 用于签名，**不要把它提交到仓库**。

版本号通过 `VERSION_CODE` / `VERSION_NAME` 传入：

```bash
VERSION_CODE=2 VERSION_NAME=1.1 sh build.sh
```

推送 tag（`v*`）时，GitHub Actions 会自动构建并创建 Release 附上 APK。

**CI 签名（重要）**：workflow 默认会用临时生成的 keystore 签名，这样每次构建的签名都不一样，用户无法覆盖安装。把固定 keystore 的 base64 存进仓库 *Settings → Secrets and variables → Actions*，名字 `KEYSTORE_BASE64`，workflow 会在构建前自动还原；口令若不是 `android`，再设一个 `KEYSTORE_PASS`（对应 `KS_PASS`）。

```bash
base64 -w0 debug.keystore        # 复制输出，粘到 KEYSTORE_BASE64
```

## 目录结构

```
AndroidManifest.xml          权限、Activity、磁贴 Service
build.sh                     无 Gradle 构建脚本
java/com/github/rayjeah/extradim/
  ExtraDim.java              读写系统键、镜像键、prefs，root 同步
  ExtraDimTileService.java   快捷设置磁贴
  MainActivity.java          主界面
res/
  drawable/ic_extra_dim.xml       磁贴图标（白色字形，系统会着色）
  drawable/ic_extra_dim_fg.xml    启动图标前景（自适应图标）
  drawable/ic_extra_dim_mono.xml  主题图标（Monochrome）
  mipmap-anydpi-v26/              自适应启动图标
tools/preview_icon.py        图标预览渲染（纯 Python，无第三方库）
```

## 已知限制

- 必须保留 `WRITE_SECURE_SETTINGS` 授权；重装/升级后可能需要重新 `pm grant`。
- 在系统设置里手动改动极暗模式时，本应用界面不会自动同步（受上面提到的读取限制），需要点「从系统同步真实状态」。
- 极暗模式是系统能力，实际效果取决于机型和系统版本；部分 OEM 把「极暗」和它自己的「护眼/夜间」做了联动，可能出现重复调暗。
- 只在 OnePlus / Android 17 上实测过，其他机型理论通用但未验证。

## License

MIT
